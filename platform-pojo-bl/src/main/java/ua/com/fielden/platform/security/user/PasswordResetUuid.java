package ua.com.fielden.platform.security.user;

import ua.com.fielden.platform.cypher.LogReference;

import java.util.Date;

/// A password reset UUID that has just been assigned to the user of `secret` by [IUser#assignPasswordResetUuid(User, Date)].
///
/// The UUID is available only from this record, as `secret` has, and the database stores, only its hash.
/// Whoever knows the UUID can set a password for the user, so it should only be sent to the user, as a part of a link.
///
/// @param value   the password reset UUID, which has the form described in [UserSecretCo]
/// @param secret  the saved secret of the user, with the hash of `value`
///
public record PasswordResetUuid(String value, UserSecret secret) {

    /// Represents the UUID with a [LogReference], so that it is not disclosed if this record is logged.
    ///
    @Override
    public String toString() {
        return "PasswordResetUuid[value=%s, user=%s]".formatted(LogReference.of(value), secret.getKey());
    }

}
