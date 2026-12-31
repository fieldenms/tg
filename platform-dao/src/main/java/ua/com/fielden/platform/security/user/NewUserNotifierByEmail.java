package ua.com.fielden.platform.security.user;

import static java.lang.String.format;
import static javax.transaction.Status.STATUS_COMMITTED;
import static org.apache.commons.lang3.StringUtils.isEmpty;
import static ua.com.fielden.platform.security.user.UserSecretCo.INITIAL_USER_UUID_EXPIRATION_IN_MINUTES;

import com.google.inject.Inject;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import javax.transaction.Synchronization;

import ua.com.fielden.platform.dao.annotations.SessionRequired;
import ua.com.fielden.platform.dao.session.WithTransaction;
import ua.com.fielden.platform.mail.SmtpEmailSender;
import ua.com.fielden.platform.utils.IUniversalConstants;
import ua.com.fielden.platform.web.annotations.AppUri;

/// A notifier that notifies newly created users via an email.
///
/// The email is sent asynchronously, on a thread of its own, once the transaction that saves the user has been committed.
/// If the user is saved as a part of a wider transaction, this is the wider transaction.
/// Therefore, the transaction does not wait for the mail server, and users whose saving is rolled back are not notified.
///
/// If the email cannot be sent, the failure is logged, and the user remains saved.
/// Such a user can request a link to set their password as users who forgot their password do.
///
public class NewUserNotifierByEmail extends WithTransaction implements INewUserNotifier {

    private static final Logger LOGGER = LogManager.getLogger(NewUserNotifierByEmail.class);

    private final IUserProvider up;
    private final IUniversalConstants constants;
    private final String appUri;
    
    @Inject
    public NewUserNotifierByEmail(
            final IUserProvider up,
            final IUniversalConstants constants,
            final @AppUri String applicationUri) {
        this.up = up;
        this.constants = constants;
        this.appUri = applicationUri;
    }
    
    @Override
    @SessionRequired
    public void notify(final PasswordResetUuid resetUuid) {
        // let's perform some basic assertions
        if (resetUuid == null || resetUuid.secret() == null || resetUuid.secret().getKey() == null) {
            throw new SecurityException("No user was provided to notify of their registration as a new application user.");
        }
        
        final UserSecret secret = resetUuid.secret();
        final User user = secret.getKey();
        if (!user.isPersisted()) {
            throw new SecurityException(format("New user [%s] cannot be notified if their information if not persisted.", user.getKey()));
        } else if (!isEmpty(secret.getPassword())) {
            throw new SecurityException(format("New user [%s] cannot be notified if their password has a value.", user.getKey()));
        } else if (isEmpty(resetUuid.value())) {
            throw new SecurityException(format("New user [%s] cannot be notified if their reset UUID has not been assigned.", user.getKey()));
        } else if (isEmpty(user.getEmail())) {
            throw new SecurityException(format("New user [%s] cannot be notified if their email address has not been assigned.", user.getKey()));
        } 
        
        final String username = user.getKey();
        final String emailAddress = user.getEmail();
        final String emailBody = makePasswordResetEmail(constants.appName(), appUri, resetUuid);
        getSession().getTransaction().registerSynchronization(new Synchronization() {
            @Override
            public void beforeCompletion() {}

            @Override
            public void afterCompletion(final int status) {
                if (status == STATUS_COMMITTED) {
                    Thread.ofVirtual().name("new-user-notifier").start(() -> {
                        try {
                            sendEmail(emailAddress, emailBody);
                        } catch (final Exception ex) {
                            LOGGER.error(() -> "Could not notify new user [%s].".formatted(username), ex);
                        }
                    });
                }
            }
        });
    }

    /// Sends an email with `emailBody` to a new user at `emailAddress`.
    ///
    void sendEmail(final String emailAddress, final String emailBody) {
        new SmtpEmailSender(constants.smtpServer()).sendPlainMessage(
                constants.fromEmailAddress(),
                emailAddress,
                format("[%s] You have been registered as a new user", constants.appName()),
                emailBody);
    }

    @Override
    public User getUser() {
        return up.getUser();
    }

    /// Composes the text of an email with a link for a new user to set their password.
    ///
    static String makePasswordResetEmail(final String appName, final String appUri, final PasswordResetUuid resetUuid) {
        return """
                You have been registered as a new user of %s, with username %s.

                Use the following link within %s hours to set your password:

                %sreset_password/%s

                The link can be used only once, and stops working when a newer link for the same username is sent to you.
                Don’t forward this email, as anyone with the link can set your password.

                To get a new link, visit %sforgotten

                Thanks,
                Your support team"""
                .formatted(appName, resetUuid.secret().getKey().getKey(), INITIAL_USER_UUID_EXPIRATION_IN_MINUTES / 60, appUri, resetUuid.value(), appUri);
    }

}
