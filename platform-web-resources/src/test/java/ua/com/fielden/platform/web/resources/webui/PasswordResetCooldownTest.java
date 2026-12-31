package ua.com.fielden.platform.web.resources.webui;

import com.google.common.base.Ticker;
import org.junit.Before;
import org.junit.Test;
import ua.com.fielden.platform.security.user.IUser;
import ua.com.fielden.platform.security.user.PasswordResetUuid;
import ua.com.fielden.platform.security.user.User;
import ua.com.fielden.platform.security.user.UserSecret;
import ua.com.fielden.platform.security.user.UserSecretCo;
import ua.com.fielden.platform.test.ioc.UniversalConstantsForTesting;
import ua.com.fielden.platform.utils.IUniversalConstants;
import ua.com.fielden.platform.web.resources.test.AbstractWebResourceWithDaoTestCase;

import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.Assert.*;
import static ua.com.fielden.platform.web.resources.webui.PasswordResetCooldown.COOLDOWN_IN_MINUTES;
import static ua.com.fielden.platform.web.resources.webui.PasswordResetInitiatorTest.resetPassword;

/// Tests for the cooldown of password resets and the replacement of reset links, as applied by [PasswordResetInitiator].
///
public class PasswordResetCooldownTest extends AbstractWebResourceWithDaoTestCase {

    private final UniversalConstantsForTesting constants = (UniversalConstantsForTesting) getInstance(IUniversalConstants.class);
    private final ManualTicker ticker = new ManualTicker();
    private final PasswordResetCooldown cooldown = new PasswordResetCooldown(ticker);

    @Before
    public void setNow() {
        constants.setNow(dateTime("2026-10-21 10:00:00"));
    }

    @Test
    public void password_reset_is_initiated_for_a_user_out_of_cooldown() {
        final Optional<PasswordResetUuid> resetUuid = reset("USER1");
        assertTrue(resetUuid.isPresent());
        assertTrue(co$User().isPasswordResetUuidValid(resetUuid.get().value(), constants.now().toDate()));
    }

    @Test
    public void password_reset_within_cooldown_is_not_initiated_and_the_reset_link_sent_before_remains_valid() {
        final String resetUuid = reset("USER1").orElseThrow().value();

        // Keep the user within the cooldown period.
        ticker.advance(Duration.ofMinutes(COOLDOWN_IN_MINUTES).minusSeconds(1));

        // The cooldown applies to the user, however identified -- either by their username or email address.
        assertTrue(reset("USER1").isEmpty());
        assertTrue(reset("user1@company.com").isEmpty());
        assertTrue(co$User().isPasswordResetUuidValid(resetUuid, constants.now().toDate()));
    }

    @Test
    public void password_reset_after_the_cooldown_replaces_the_link_sent_before() {
        // The link expires at 10:15, 15 minutes after it is sent.
        final String resetUuid = reset("USER1").orElseThrow().value();

        // Move the user beyond the cooldown period, when the link would still be valid for 10 minutes.
        ticker.advance(Duration.ofMinutes(COOLDOWN_IN_MINUTES));
        constants.setNow(dateTime("2026-10-21 10:05:00"));
        assertTrue(co$User().isPasswordResetUuidValid(resetUuid, constants.now().toDate()));

        final String newResetUuid = reset("USER1").orElseThrow().value();
        assertNotEquals(resetUuid, newResetUuid);
        assertFalse(co$User().isPasswordResetUuidValid(resetUuid, constants.now().toDate()));
        assertTrue(co$User().isPasswordResetUuidValid(newResetUuid, constants.now().toDate()));
    }

    @Test
    public void cooldown_of_one_user_does_not_affect_another() {
        assertTrue(reset("USER1").isPresent());
        assertFalse(reset("USER1").isPresent()); // cooldown started for USER1
        assertTrue(reset("USER2").isPresent());
    }

    @Test
    public void password_reset_for_an_unknown_user_is_not_initiated() {
        assertTrue(reset("UNKNOWN").isEmpty());
    }

    /// Requests a password reset at the current time of [#constants], returning the UUID of the reset link.
    ///
    private Optional<PasswordResetUuid> reset(final String usernameOrEmail) {
        return resetPassword(this, cooldown, usernameOrEmail);
    }

    private IUser co$User() {
        return co$(User.class);
    }

    @Override
    public boolean saveDataPopulationScriptToFile() {
        return false;
    }

    @Override
    public boolean useSavedDataPopulationScript() {
        return false;
    }

    @Override
    protected void populateDomain() {
        super.populateDomain();

        final IUser coUser = co$User();
        coUser.save(new_(User.class, User.system_users.SU.name()).setBase(true).setEmail("SU@company.com").setActive(true));
        coUser.save(new_(User.class, "USER1").setBase(true).setEmail("USER1@company.com").setActive(true));
        coUser.save(new_(User.class, "USER2").setBase(true).setEmail("USER2@company.com").setActive(true));

        // Saving a new user assigns a reset UUID for the initial password, which these users are assumed to have used.
        final UserSecretCo coUserSecret = co$(UserSecret.class);
        for (final String username : List.of("USER1", "USER2")) {
            coUserSecret.save(coUserSecret.findByUsername(username).orElseThrow().setResetUuid(null));
        }
    }

    /// A [Ticker] advanced explicitly by tests.
    ///
    private static final class ManualTicker extends Ticker {
        private final AtomicLong nanos = new AtomicLong();

        @Override
        public long read() {
            return nanos.get();
        }

        void advance(final Duration duration) {
            nanos.addAndGet(duration.toNanos());
        }
    }

}
