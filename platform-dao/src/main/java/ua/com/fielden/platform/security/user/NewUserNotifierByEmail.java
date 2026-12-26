package ua.com.fielden.platform.security.user;

import static java.lang.String.format;
import static javax.transaction.Status.STATUS_COMMITTED;
import static org.apache.commons.lang3.StringUtils.isEmpty;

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

    static String makePasswordResetEmail(final String appName, final String appUri, final PasswordResetUuid resetUuid) {
        final StringBuilder builder = new StringBuilder();
        builder.append(format("You have been registered as a new user in %s.%n%n", appName));
        builder.append("In order to log into the system you need to use the following link within the next day to setup your password:\n\n");
        builder.append(format("%sreset_password/%s%n%n", appUri, resetUuid.value()));
        builder.append(format("If you don’t use this link within 24 hours, it will expire. To get a new password setup link, visit %sforgotten%n%n", appUri));
        builder.append("Thanks,\n");
        builder.append("Your support team");

        return builder.toString();
    }

}
