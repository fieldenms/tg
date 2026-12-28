package ua.com.fielden.platform.web.resources.webui;

import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import ua.com.fielden.platform.entity.factory.ICompanionObjectFinder;
import ua.com.fielden.platform.mail.SmtpEmailSender;
import ua.com.fielden.platform.security.user.IUser;
import ua.com.fielden.platform.security.user.IUserProvider;
import ua.com.fielden.platform.security.user.PasswordResetUuid;
import ua.com.fielden.platform.security.user.User;
import ua.com.fielden.platform.security.user.UserSecretCo;
import ua.com.fielden.platform.utils.IUniversalConstants;
import ua.com.fielden.platform.web.annotations.AppUri;

import java.util.Date;
import java.util.concurrent.Executor;
import java.util.function.Consumer;

import static java.util.concurrent.Executors.newThreadPerTaskExecutor;
import static org.apache.commons.lang3.StringUtils.isEmpty;
import static ua.com.fielden.platform.security.user.UserSecretCo.RESET_UUID_EXPIRATION_IN_MINUTES;

/// Initiates password resets for users who forgot their password, on behalf of [LoginInitiateResetResource].
///
/// The requesting thread only looks up the user, which takes place whether or not there is such a user.
/// If several users have the email address that was entered, which is possible for base users, the password of each of them is reset separately, and each is sent a link of their own.
/// The reset itself, which assigns a new reset link to the user and emails it, is performed asynchronously, on a thread of its own.
/// Otherwise, the time that it takes, or an error if the email cannot be sent, would disclose that the user exists.
///
/// A password reset is initiated at most once per user within the cooldown of [PasswordResetCooldown].
/// Each reset sends a new link, which replaces the one sent before, as only the hash of a link is stored, and so the same link cannot be sent again.
/// The cooldown thus also ensures that another request does not replace a link for at least [PasswordResetCooldown#COOLDOWN_IN_MINUTES] minutes.
///
/// If a reset fails, e.g., because the mail server is not available, the failure is logged and the cooldown ends, so that the user can request another reset at once.
/// A reset that is in progress when the application server stops might not be completed.
///
@Singleton
public class PasswordResetInitiator {
    private static final Logger LOGGER = LogManager.getLogger(PasswordResetInitiator.class);

    private final ICompanionObjectFinder coFinder;
    private final IUserProvider up;
    private final IUniversalConstants constants;
    private final PasswordResetCooldown cooldown;
    private final Consumer<PasswordResetUuid> emailSender;
    private final Executor executor;

    @Inject
    public PasswordResetInitiator(
            final ICompanionObjectFinder coFinder,
            final IUserProvider up,
            final IUniversalConstants constants,
            final PasswordResetCooldown cooldown,
            final @AppUri String appUri)
    {
        this(coFinder, up, constants, cooldown,
             resetUuid -> sendPasswordResetEmail(constants, appUri, resetUuid),
             // The cooldown limits the number of threads, as at most one reset per user is started within it.
             newThreadPerTaskExecutor(Thread.ofVirtual().name("password-reset-", 0).factory()));
    }

    /// Creates an instance that emails reset links with `emailSender` and performs resets with `executor`, which facilitates testing.
    ///
    PasswordResetInitiator(
            final ICompanionObjectFinder coFinder,
            final IUserProvider up,
            final IUniversalConstants constants,
            final PasswordResetCooldown cooldown,
            final Consumer<PasswordResetUuid> emailSender,
            final Executor executor)
    {
        this.coFinder = coFinder;
        this.up = up;
        this.constants = constants;
        this.cooldown = cooldown;
        this.emailSender = emailSender;
        this.executor = executor;
    }

    /// Initiates a password reset for each user identified by `usernameOrEmail` who can reset their password, and is not in cooldown.
    /// A reset is performed asynchronously, and its failure is not reported to the caller.
    ///
    public void initiate(final String usernameOrEmail) {
        coFinder.<IUser, User>find(User.class, true).findUsersForPasswordReset(usernameOrEmail).stream()
                .filter(user -> !isEmpty(user.getEmail()))
                .filter(cooldown::tryStart)
                .forEach(user -> executor.execute(() -> {
                    try {
                        emailSender.accept(assignPasswordResetUuid(user));
                    } catch (final Exception ex) {
                        LOGGER.error(() -> "Could not reset the password of user [%s].".formatted(user), ex);
                        cooldown.end(user);
                    }
                }));
    }

    /// Assigns a new password reset UUID to `user`.
    /// The UUID is valid for [UserSecretCo#RESET_UUID_EXPIRATION_IN_MINUTES], and replaces the one assigned before, such as that of the activation link for a new user.
    ///
    /// The current time is taken from the server clock, `constants.serverNow()`, against which [LoginCompleteResetResource] validates reset links.
    /// [IUniversalConstants#now()] is not used, as in the independent time-zone mode it shifts the instant by the offset of the request time-zone.
    ///
    /// The user requesting a password reset is not logged in, and assigning a UUID saves the secret of the user.
    /// Therefore, SU is used as the current user, also for auditing purposes.
    /// The current user is cleared afterwards, so that the thread does not retain it.
    ///
    private PasswordResetUuid assignPasswordResetUuid(final User user) {
        final IUser co$User = coFinder.find(User.class, false);
        up.setUsername(User.system_users.SU.name(), co$User);
        try {
            final Date expirationTime = constants.serverNow().plusMinutes(RESET_UUID_EXPIRATION_IN_MINUTES).toDate();
            return co$User.assignPasswordResetUuid(user, expirationTime);
        } finally {
            up.clearUser();
        }
    }

    /// Emails a password reset link with `resetUuid` to its user.
    ///
    private static void sendPasswordResetEmail(final IUniversalConstants constants, final String appUri, final PasswordResetUuid resetUuid) {
        new SmtpEmailSender(constants.smtpServer()).sendPlainMessage(
                constants.fromEmailAddress(),
                resetUuid.secret().getKey().getEmail(),
                "[%s] Password reset request".formatted(constants.appName()),
                makePasswordResetEmail(constants.appName(), appUri, resetUuid));
    }

    /// Makes the text of an email with a password reset link.
    /// Anyone can request a password reset for a user, so the text does not assume that its recipient did.
    ///
    static String makePasswordResetEmail(final String appName, final String appUri, final PasswordResetUuid resetUuid) {
        return """
                A password reset was requested for your %s account with username %s.

                If you requested it, use the following link within %s minutes to set a new password:

                %sreset_password/%s

                The link can be used only once, and stops working when a newer link for the same username is sent to you.
                Setting a new password logs you out on all devices.

                If you didn’t request it, ignore this email, and your password will stay the same.
                Don’t forward this email, as anyone with the link can set your password.

                To get a new link, visit %sforgotten

                Thanks,
                Your support team"""
                .formatted(appName, resetUuid.secret().getKey().getKey(), RESET_UUID_EXPIRATION_IN_MINUTES, appUri, resetUuid.value(), appUri);
    }

}
