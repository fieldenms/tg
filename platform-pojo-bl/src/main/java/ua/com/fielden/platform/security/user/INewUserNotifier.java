package ua.com.fielden.platform.security.user;

/**
 * A contract to notify newly created users of their registration as application users.
 * <p>
 * This contract is required to support application specific customization as well as the ability to provide test and production specific variations. 
 * 
 * @author TG Team
 *
 */
public interface INewUserNotifier {
    
    /// Notifies a new user, or a user without a password who has been activated, of their registration as an application user.
    ///
    /// @param resetUuid  the password reset UUID that has been assigned to the user;
    ///                   its value is to be sent to the user as a part of the link to set their password
    ///
    void notify(final PasswordResetUuid resetUuid);
    
}
