package ua.com.fielden.platform.security.session;

import org.apache.commons.lang3.StringUtils;
import org.joda.time.DateTime;
import ua.com.fielden.platform.cypher.LogReference;
import ua.com.fielden.platform.entity.exceptions.InvalidArgumentException;
import ua.com.fielden.platform.utils.EntityUtils;

import java.util.Arrays;
import java.util.Date;
import java.util.Optional;
import java.util.Set;

import static java.util.stream.Collectors.toUnmodifiableSet;

/// This is a convenient abstraction for representing a user session authenticator.
///
public final class Authenticator {
    public static final String AUTHENTICATOR_SEPARATOR = "::";
    /// Precedes the ID of each replaced session in a series ID (see [#mkSeriesId(String, long...)]).
    private static final char REPLACED_SESSION_SEPARATOR = '.';
    public static final String
            ERR_TOKEN_ARGUMENTS_ARE_INVALID = "Token arguments are invalid.",
            ERR_AUTHENTICATOR_ARGUMENTS_ARE_INVALID = "Authenticator arguments are invalid.",
            ERR_INVALID_TOKEN_STRUCTURE = "Invalid token structure.",
            ERR_EMPTY_STRING_FOR_AN_AUTHENTICATOR = "Cannot construct an authenticator from an empty string.",
            ERR_STRING_IS_NOT_A_VALID_AUTHENTICATOR = "The provided string does not represent a valid authenticator.";

    public final String username;
    public final String seriesId;
    public final Optional<Date> expiryTime;
    public final long version;
    public final String hash;

    public final String token;
    private final String value;

    public Authenticator(final String token, final String hash) {
        this(Optional.empty(), token, hash);
    }

    public Authenticator(
            final Optional<Date> expiryTime,
            final String token,
            final String hash)
    {
        if (StringUtils.isEmpty(token) || StringUtils.isEmpty(hash)) {
            throw new InvalidArgumentException(ERR_AUTHENTICATOR_ARGUMENTS_ARE_INVALID);
        }

        final String[] tokenParts = token.split(AUTHENTICATOR_SEPARATOR);
        if (tokenParts.length != 3) {
            throw new InvalidArgumentException(ERR_INVALID_TOKEN_STRUCTURE);
        }

        this.username = tokenParts[0];
        this.seriesId = tokenParts[1];
        this.version = Long.parseLong(tokenParts[2]);
        this.hash = hash;
        this.expiryTime = expiryTime;

        this.token = token;

        this.value = new StringBuilder()
            .append(token).append(AUTHENTICATOR_SEPARATOR)
            .append(hash).toString();
 
    }

    
    /// Constructs a token, which is the part of an authenticator that its hash is computed for.
    ///
    /// @param version  the version of the session, which is 0 when the session is established
    ///
    public static String mkToken(
            final String username,
            final String seriesId,
            final long version)
    {
        if (StringUtils.isEmpty(username) ||
            StringUtils.isEmpty(seriesId) ||
            version < 0) {
                throw new InvalidArgumentException(ERR_TOKEN_ARGUMENTS_ARE_INVALID);
            }

        return new StringBuilder()
            .append(username).append(AUTHENTICATOR_SEPARATOR)
            .append(seriesId).append(AUTHENTICATOR_SEPARATOR)
            .append(version).toString();

    }

    /// Makes a series ID for a session that replaces those with IDs `replacedSessionIds` (see [#replacedSessionIds()]).
    ///
    /// @param uniqueId  a cryptographically strong identifier, which on its own is the series ID of a session that does not replace another one
    /// @param replacedSessionIds  the last one is the ID of the session that represents all replaced ones (see [#replacedSessionId()])
    ///
    public static String mkSeriesId(final String uniqueId, final long... replacedSessionIds) {
        final var seriesId = new StringBuilder(uniqueId);
        for (final long id : replacedSessionIds) {
            seriesId.append(REPLACED_SESSION_SEPARATOR).append(id);
        }
        return seriesId.toString();
    }

    /// The IDs of all sessions that were replaced with the session of this authenticator, or an empty result if no session was replaced, as upon login.
    /// There is more than one if a replaced session is represented by another one, whose ID is the last (see [#replacedSessionId()]).
    /// The values can be relied upon only if the authenticator has been verified by its hash.
    ///
    public Set<Long> replacedSessionIds() {
        return Arrays.stream(StringUtils.split(seriesId, REPLACED_SESSION_SEPARATOR)).skip(1).map(Long::valueOf).collect(toUnmodifiableSet());
    }

    /// The ID of the session that was replaced with the session of this authenticator, or of the one that represents it, or an empty result if no session was replaced, as upon login.
    /// A session is represented by another one if both have replaced the same session, and the other one was used first.
    /// The value can be relied upon only if the authenticator has been verified by its hash.
    ///
    public Optional<Long> replacedSessionId() {
        final int index = seriesId.lastIndexOf(REPLACED_SESSION_SEPARATOR);
        return index < 0 ? Optional.empty() : Optional.of(Long.parseLong(seriesId, index + 1, seriesId.length(), 10));
    }

    /// Reconstructs an authenticator from its string representation.
    ///
    public static Authenticator fromString(final String authenticator) {
        if (StringUtils.isEmpty(authenticator)) {
            throw new InvalidArgumentException(ERR_EMPTY_STRING_FOR_AN_AUTHENTICATOR);
        }

        final String[] parts = authenticator.split(AUTHENTICATOR_SEPARATOR);
        if (parts.length != 4) {
            throw new InvalidArgumentException(ERR_STRING_IS_NOT_A_VALID_AUTHENTICATOR);
        }

        final long version;
        try {
            version = Long.parseLong(parts[2]);
        } catch (final NumberFormatException e) {
            throw new InvalidArgumentException(ERR_STRING_IS_NOT_A_VALID_AUTHENTICATOR);
        }

        final String token = mkToken(parts[0], parts[1], version);

        return new Authenticator(token, parts[3]);
    }

    /// The expiry time of the session, or an empty result if this authenticator was reconstructed from a string, which does not include it.
    ///
    public Optional<DateTime> getExpiryTime() {
        return expiryTime.map(DateTime::new);
    }

    @Override
    public int hashCode() {
        return value.hashCode();
    }

    @Override
    public boolean equals(final Object obj) {
        if (this == obj) {
            return true;
        }
        if (!(obj instanceof Authenticator)) {
            return false;
        }

        final Authenticator that = (Authenticator) obj;
        return EntityUtils.equalsEx(this.value, that.value);
    }

    /// The string representation of this authenticator, which is the value of the authenticating cookie.
    /// It must not be written to logs; use [#logRef()] instead.
    ///
    @Override
    public String toString() {
        return value;
    }

    /// A reference to this authenticator for use in logs: its username, and a reference to its value ([LogReference]).
    /// It identifies the same authenticator across log messages, without disclosing the series ID or the hash.
    ///
    public String logRef() {
        return "%s%s%s".formatted(username, AUTHENTICATOR_SEPARATOR, LogReference.of(value));
    }

}
