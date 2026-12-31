package ua.com.fielden.platform.security.user;

import ua.com.fielden.platform.companion.ISaveWithFetch;
import ua.com.fielden.platform.cypher.PasswordHasher;
import ua.com.fielden.platform.dao.IEntityDao;
import ua.com.fielden.platform.security.exceptions.PasswordHasherBusyException;

import java.util.Date;
import java.util.Optional;

/// A companion for [UserSecret], which holds the authentication secrets of a user: the hash of their password with its salt, and the hash of a password reset UUID.
///
/// A password reset UUID has the form `<username>-<random identifier>-<expiration time>`, with the expiration time in epoch milliseconds by the server clock.
/// The username is there only to make the UUID recognisable: all its characters other than Latin letters, digits, `.` and `_` are replaced with `_`, so that a reset UUID can be a part of links and pages without being escaped.
/// Usernames cannot contain the separator, [UserSecret#SECRET_RESET_UUID_SEPERATOR] (see [User#USER_NAME_REGEX]), and no other part can, so that the expiration time can be recovered.
/// The same reset UUIDs serve as password reset links and as activation links of new users, which differ in how long they remain valid.
///
/// Only the hash of a reset UUID is stored, as property `resetUuid` of [UserSecret], so that a link cannot be obtained from the database or its backup.
/// The reset UUID itself is available only when it is assigned, as [PasswordResetUuid], and from the link that is sent to the user.
///
public interface UserSecretCo extends IEntityDao<UserSecret>, ISaveWithFetch<UserSecret> {

    /// The number of minutes for which a password reset link remains valid.
    ///
    int RESET_UUID_EXPIRATION_IN_MINUTES = 15;

    /// The number of minutes for which the activation link of a new user remains valid.
    ///
    int INITIAL_USER_UUID_EXPIRATION_IN_MINUTES = 60 * 24;

    /// Returns the expiration time encoded in `resetUuid`, or an empty value if `resetUuid` is empty or malformed.
    ///
    static Optional<Date> resetUuidExpirationTime(final String resetUuid) {
        if (resetUuid == null || resetUuid.isEmpty()) {
            return Optional.empty();
        }
        final String[] uuidParts = resetUuid.split(UserSecret.SECRET_RESET_UUID_SEPERATOR);
        if (uuidParts.length != 3) {
            return Optional.empty();
        }
        try {
            return Optional.of(new Date(Long.parseLong(uuidParts[2])));
        } catch (final NumberFormatException ex) {
            return Optional.empty();
        }
    }

    /// Returns the secret of the user with `username`, or an empty value if that user has no secret.
    ///
    Optional<UserSecret> findByUsername(String username);

    /// Returns the hash of `passwd` with `salt`, which is stored as the password of a user.
    ///
    /// @throws PasswordHasherBusyException  if too many passwords are being hashed at the moment
    /// @see PasswordHasher#hash(String, String)
    ///
    String hashPasswd(String passwd, String salt);

    /// Tells whether `passwd` is the password of the user with `secret`.
    /// It is not if the user has no password, or if its hash was computed by an earlier version of the platform, in which case the user needs to reset their password.
    ///
    /// @throws PasswordHasherBusyException  if too many passwords are being hashed at the moment
    /// @see PasswordHasher#verify(String, String, String)
    ///
    boolean verifyPasswd(String passwd, UserSecret secret);

    /// Returns a new random salt for hashing a password.
    ///
    String newSalt();

}
