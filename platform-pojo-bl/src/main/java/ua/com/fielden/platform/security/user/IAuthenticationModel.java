package ua.com.fielden.platform.security.user;

import ua.com.fielden.platform.error.Result;
import ua.com.fielden.platform.security.exceptions.PasswordHasherBusyException;

/**
 * This contract provides an abstraction for user authentication process based on <code>username</code> and <code>password</code>.
 * It can be bound to an application specific implementation in the IoC module and provides a way to support LDAP driven or other customer specific authentication models.
 *
 * @author TG Team
 */
public interface IAuthenticationModel {

    /**
     * This method should return successful {@link Result} with respective {@link User} set as instance<br>
     * OR<br>
     * unsuccessful {@link Result} with null set as instance and error description set as message.
     * <p>
     * An unsuccessful result counts as a failed login attempt.
     * If the credentials could not be checked because too many passwords are being hashed, {@link PasswordHasherBusyException} should be thrown instead.
     *
     * @param username
     * @param password
     * @return
     */
    Result authenticate(final String username, final String password);

}
