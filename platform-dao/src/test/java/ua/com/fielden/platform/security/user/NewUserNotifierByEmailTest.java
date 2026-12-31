package ua.com.fielden.platform.security.user;

import com.google.inject.Inject;
import org.junit.Test;
import ua.com.fielden.platform.dao.session.TransactionalExecution;
import ua.com.fielden.platform.test.ioc.NewUserNotifierForTesting;
import ua.com.fielden.platform.test_config.AbstractDaoTestCase;
import ua.com.fielden.platform.utils.IUniversalConstants;
import ua.com.fielden.platform.web.annotations.AppUri;

import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;

import static java.util.concurrent.TimeUnit.MILLISECONDS;
import static java.util.concurrent.TimeUnit.SECONDS;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/// Tests for the email that is sent by [NewUserNotifierByEmail], and when it is sent.
///
public class NewUserNotifierByEmailTest extends AbstractDaoTestCase {

    private final NotifierWithRecordedEmails notifierByEmail = getInstance(NotifierWithRecordedEmails.class);

    @Test
    public void email_is_sent_by_another_thread_once_the_outermost_transaction_has_been_committed() throws Exception {
        final PasswordResetUuid resetUuid = getInstance(TransactionalExecution.class).exec(() -> {
            final PasswordResetUuid newResetUuid = saveNewUser();
            notifierByEmail.notify(newResetUuid);
            assertNoEmailIsSent();
            return newResetUuid;
        });

        final Email email = notifierByEmail.emails.poll(10, SECONDS);
        assertThat(email).isNotNull();
        assertThat(email.address()).isEqualTo("NEW_USER@company.com");
        assertThat(email.body()).contains(resetUuid.value());
        assertThat(email.sentBy()).isNotSameAs(Thread.currentThread());
        assertNoEmailIsSent();
    }

    @Test
    public void email_is_sent_if_there_is_no_outer_transaction() throws Exception {
        notifierByEmail.notify(saveNewUser());
        assertThat(notifierByEmail.emails.poll(10, SECONDS)).isNotNull();
    }

    @Test
    public void email_is_not_sent_if_the_transaction_is_rolled_back() {
        final var tx = getInstance(TransactionalExecution.class);
        assertThatThrownBy(() -> tx.exec(() -> {
            // The user is saved within the transaction, so that there are changes to roll back.
            notifierByEmail.notify(saveNewUser());
            throw new IllegalStateException("Failure after the notification.");
        })).hasMessage("Failure after the notification.");

        assertThat(co(User.class).findByKeyOptional("NEW_USER")).isEmpty();
        assertNoEmailIsSent();
    }

    @Test
    public void email_to_a_new_user_states_the_username_and_has_the_link_with_the_reset_UUID_rather_than_its_hash_and_states_for_how_long_it_is_valid() {
        final PasswordResetUuid resetUuid = saveNewUser();
        assertThat(NewUserNotifierByEmail.makePasswordResetEmail("TG Test", "https://tgdev.com/", resetUuid))
                .contains("a new user of TG Test, with username NEW_USER.")
                .contains("within 24 hours")
                .contains("https://tgdev.com/forgotten\n")
                .containsPattern("https://tgdev\\.com/reset_password/NEW_USER-[0-9a-z]+-[0-9]+\\R")
                .contains(resetUuid.value())
                .doesNotContain(resetUuid.secret().getResetUuid());
    }

    /// Saves a new active user, and returns the password reset UUID that the notifier for testing was called with.
    ///
    private PasswordResetUuid saveNewUser() {
        co$(User.class).save(new_(User.class, "NEW_USER").setBase(true).setEmail("NEW_USER@company.com").setActive(true));
        final var notifier = (NewUserNotifierForTesting) getInstance(INewUserNotifier.class);
        return notifier.resetUuidOf("NEW_USER").orElseThrow();
    }

    /// Asserts that no email is sent within the time that is ample for another thread to send one.
    ///
    private void assertNoEmailIsSent() {
        try {
            assertThat(notifierByEmail.emails.poll(500, MILLISECONDS)).isNull();
        } catch (final InterruptedException ex) {
            throw new IllegalStateException(ex);
        }
    }

    record Email(String address, String body, Thread sentBy) {}

    /// Records emails instead of sending them.
    ///
    static class NotifierWithRecordedEmails extends NewUserNotifierByEmail {
        final BlockingQueue<Email> emails = new LinkedBlockingQueue<>();

        @Inject
        NotifierWithRecordedEmails(final IUserProvider up, final IUniversalConstants constants, final @AppUri String appUri) {
            super(up, constants, appUri);
        }

        @Override
        void sendEmail(final String emailAddress, final String emailBody) {
            emails.add(new Email(emailAddress, emailBody, Thread.currentThread()));
        }
    }

}
