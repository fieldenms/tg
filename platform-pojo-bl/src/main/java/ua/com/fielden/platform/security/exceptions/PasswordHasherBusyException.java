package ua.com.fielden.platform.security.exceptions;

import ua.com.fielden.platform.cypher.PasswordHasher;

/// Indicates that [PasswordHasher] refused to hash or verify a password, because too many others are waiting for it.
/// This says nothing about the password, and the same request can be repeated later.
///
public class PasswordHasherBusyException extends SecurityException {

    public PasswordHasherBusyException(final String msg) {
        super(msg);
    }

}
