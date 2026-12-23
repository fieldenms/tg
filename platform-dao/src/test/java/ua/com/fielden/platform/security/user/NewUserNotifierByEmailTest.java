package ua.com.fielden.platform.security.user;

import org.junit.Test;
import ua.com.fielden.platform.test.ioc.NewUserNotifierForTesting;
import ua.com.fielden.platform.test_config.AbstractDaoTestCase;

import static org.assertj.core.api.Assertions.assertThat;

/// Tests for the email that is sent by [NewUserNotifierByEmail].
///
public class NewUserNotifierByEmailTest extends AbstractDaoTestCase {

    @Test
    public void email_to_a_new_user_has_the_link_with_the_password_reset_UUID_rather_than_its_hash() {
        co$(User.class).save(new_(User.class, "NEW_USER").setBase(true).setEmail("NEW_USER@company.com").setActive(true));

        final var notifier = (NewUserNotifierForTesting) getInstance(INewUserNotifier.class);
        final PasswordResetUuid resetUuid = notifier.resetUuidOf("NEW_USER").orElseThrow();
        assertThat(NewUserNotifierByEmail.makePasswordResetEmail("TG Test", "https://tgdev.com/", resetUuid))
                .containsPattern("https://tgdev\\.com/reset_password/NEW_USER-[0-9a-z]+-[0-9]+\\R")
                .contains(resetUuid.value())
                .doesNotContain(resetUuid.secret().getResetUuid());
    }

}
