package ua.com.fielden.platform.cypher;

import jakarta.annotation.Nullable;
import jakarta.inject.Singleton;
import org.apache.logging.log4j.Logger;
import org.bouncycastle.crypto.generators.Argon2BytesGenerator;
import org.bouncycastle.crypto.params.Argon2Parameters;
import ua.com.fielden.platform.security.exceptions.PasswordHasherBusyException;

import java.security.MessageDigest;
import java.util.Base64;
import java.util.Optional;
import java.util.concurrent.Semaphore;
import java.util.regex.Pattern;

import static java.lang.Integer.parseInt;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.apache.logging.log4j.LogManager.getLogger;

/// Hashes passwords with Argon2id ([RFC 9106](https://www.rfc-editor.org/rfc/rfc9106.html)), and verifies passwords against their hashes.
///
/// Argon2id needs a set amount of memory to compute each hash.
/// This limits how many passwords can be tried at the same time by those who obtained the hashes, including with graphics cards and other specialised hardware.
///
/// A hash is represented together with the parameters that it was computed with, for example:
/// ```
/// $argon2id$v=19$m=65536,t=3,p=4$S1pwLyyWpne9nZWcPKclV5E0L6dry7MV6EBdJWA1o04
/// ```
/// Passwords are verified with the parameters of their hashes, so [#MEMORY_IN_KIB], [#PASSES] and [#LANES] can be changed without invalidating the existing ones.
/// This is the usual representation of Argon2 hashes, but without the salt, which is stored separately.
///
/// At most [#MAX_CONCURRENT] hashes are computed at the same time, which limits the memory that is used for them.
/// At most [#MAX_WAITING] more requests wait for their turn, and others are refused with [PasswordHasherBusyException].
/// Anyone can attempt to log in, and without these limits numerous attempts could take up the memory of the server, or all threads that process requests.
///
@Singleton
public class PasswordHasher {

    /// The parameters for new hashes, which are the second recommended option in section 4 of RFC 9106, for environments with less memory.
    ///
    /// Hashes with other parameters take a different time to verify.
    /// If these are changed, response times can tell the users whose passwords have the former parameters, until they change their passwords.
    ///
    public static final int
            MEMORY_IN_KIB = 64 * 1024,
            PASSES = 3,
            LANES = 4;

    /// The limits for the parameters of the hashes that passwords are verified against, which the parameters for new hashes must not exceed.
    ///
    /// They leave room for changing those parameters.
    /// At the same time, a hash that was altered in the database cannot take up the memory or the processors of the server at each attempt to log in.
    ///
    public static final int
            MAX_MEMORY_IN_KIB = 256 * 1024,
            MAX_PASSES = 12;

    public static final int
            MAX_CONCURRENT = 4,
            MAX_WAITING = 40;

    public static final String
            ERR_BUSY = "The server is busy. Please try again.",
            WARN_UNRECOGNISED_HASH = "A password could not be verified, as its hash was not computed with Argon2id, or has parameters above the limits. The user needs to reset their password.";

    private static final Logger LOGGER = getLogger(PasswordHasher.class);

    private static final int HASH_LENGTH_IN_BYTES = 32;
    private static final Pattern HASH_PATTERN = Pattern.compile("\\$argon2id\\$v=19\\$m=(\\d{1,8}),t=(\\d{1,4}),p=(\\d{1,4})\\$([A-Za-z0-9+/]{43})");
    /// The salt for passwords that have nothing to be verified against.
    private static final String SUBSTITUTE_SALT = "substitute salt";

    private final Semaphore computing = new Semaphore(MAX_CONCURRENT, true);
    private final Semaphore computingOrWaiting = new Semaphore(MAX_CONCURRENT + MAX_WAITING);

    /// Returns the hash of `password` with `salt`, which includes the parameters that it was computed with.
    ///
    /// @throws PasswordHasherBusyException  if too many requests are waiting
    ///
    public String hash(final String password, final String salt) {
        final var parameters = new Parameters(MEMORY_IN_KIB, PASSES, LANES);
        return "$argon2id$v=19$m=%s,t=%s,p=%s$%s".formatted(
                parameters.memoryInKib, parameters.passes, parameters.lanes,
                Base64.getEncoder().withoutPadding().encodeToString(computeInTurn(password, salt, parameters)));
    }

    /// Tells whether `hash` is the hash of `password` with `salt`, as [#hash(String, String)] computes it.
    ///
    /// If there is no `salt` or `hash`, which is so for users who have not set their password yet, or if `hash` was not computed with Argon2id, or has parameters above [#MAX_MEMORY_IN_KIB] or [#MAX_PASSES], then `password` is not verified.
    /// This takes the same time as verifying a password, so that response times do not disclose the state of a user account.
    ///
    /// @throws PasswordHasherBusyException  if too many requests are waiting
    ///
    public boolean verify(final String password, final @Nullable String salt, final @Nullable String hash) {
        final Optional<ParsedHash> maybeParsedHash = parse(hash);
        if (salt == null || maybeParsedHash.isEmpty()) {
            computeInTurn(password, SUBSTITUTE_SALT, new Parameters(MEMORY_IN_KIB, PASSES, LANES));
            if (hash != null && maybeParsedHash.isEmpty()) {
                LOGGER.warn(WARN_UNRECOGNISED_HASH);
            }
            return false;
        }
        final ParsedHash parsedHash = maybeParsedHash.get();
        return MessageDigest.isEqual(parsedHash.value, computeInTurn(password, salt, parsedHash.parameters));
    }

    /// Computes a hash when it is the turn of this request, or refuses to if too many requests are waiting.
    ///
    private byte[] computeInTurn(final String password, final String salt, final Parameters parameters) {
        if (!computingOrWaiting.tryAcquire()) {
            throw new PasswordHasherBusyException(ERR_BUSY);
        }
        try {
            computing.acquireUninterruptibly();
            try {
                return compute(password, salt, parameters);
            } finally {
                computing.release();
            }
        } finally {
            computingOrWaiting.release();
        }
    }

    /// Computes a hash; can be overridden by tests to observe computations.
    ///
    byte[] compute(final String password, final String salt, final Parameters parameters) {
        final var generator = new Argon2BytesGenerator();
        generator.init(new Argon2Parameters.Builder(Argon2Parameters.ARGON2_id)
                               .withVersion(Argon2Parameters.ARGON2_VERSION_13)
                               .withMemoryAsKB(parameters.memoryInKib)
                               .withIterations(parameters.passes)
                               .withParallelism(parameters.lanes)
                               .withSalt(salt.getBytes(UTF_8))
                               .build());
        final byte[] hash = new byte[HASH_LENGTH_IN_BYTES];
        generator.generateBytes(password.getBytes(UTF_8), hash);
        return hash;
    }

    private static Optional<ParsedHash> parse(final @Nullable String hash) {
        if (hash == null) {
            return Optional.empty();
        }
        final var matcher = HASH_PATTERN.matcher(hash);
        if (!matcher.matches()) {
            return Optional.empty();
        }
        final var parameters = new Parameters(parseInt(matcher.group(1)), parseInt(matcher.group(2)), parseInt(matcher.group(3)));
        return parameters.memoryInKib <= MAX_MEMORY_IN_KIB && parameters.passes <= MAX_PASSES
               ? Optional.of(new ParsedHash(parameters, Base64.getDecoder().decode(matcher.group(4))))
               : Optional.empty();
    }

    record Parameters(int memoryInKib, int passes, int lanes) {}

    private record ParsedHash(Parameters parameters, byte[] value) {}

}
