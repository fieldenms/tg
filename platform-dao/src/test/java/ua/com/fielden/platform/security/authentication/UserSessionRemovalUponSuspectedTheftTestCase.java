package ua.com.fielden.platform.security.authentication;

import com.google.common.base.Ticker;
import com.google.common.cache.Cache;
import com.google.inject.Inject;
import org.junit.Before;
import org.junit.Test;
import ua.com.fielden.platform.cypher.SessionIdentifierGenerator;
import ua.com.fielden.platform.dao.annotations.SessionRequired;
import ua.com.fielden.platform.dao.exceptions.EntityDeletionException;
import ua.com.fielden.platform.entity.annotation.EntityType;
import ua.com.fielden.platform.meta.IDomainMetadata;
import ua.com.fielden.platform.sample.domain.TgPerson;
import ua.com.fielden.platform.security.annotations.SessionCache;
import ua.com.fielden.platform.security.annotations.SessionHashingKey;
import ua.com.fielden.platform.security.annotations.TrustedDeviceSessionDuration;
import ua.com.fielden.platform.security.annotations.UntrustedDeviceSessionDuration;
import ua.com.fielden.platform.security.session.Authenticator;
import ua.com.fielden.platform.security.session.ISsoSessionController;
import ua.com.fielden.platform.security.session.UserSession;
import ua.com.fielden.platform.security.session.UserSessionDao;
import ua.com.fielden.platform.security.user.IUserProvider;
import ua.com.fielden.platform.security.user.User;
import ua.com.fielden.platform.test.ioc.TickerForSessionCache;
import ua.com.fielden.platform.test.ioc.UniversalConstantsForTesting;
import ua.com.fielden.platform.test_config.AbstractDaoTestCase;
import ua.com.fielden.platform.utils.IUniversalConstants;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.Assert.assertEquals;
import static ua.com.fielden.platform.entity.query.fluent.EntityQueryUtils.select;
import static ua.com.fielden.platform.security.session.Authenticator.mkToken;

/// Tests of removing the sessions of a user, whose authenticator is suspected to be stolen, if the database aborts the removal (e.g., to resolve a deadlock with another request).
///
public class UserSessionRemovalUponSuspectedTheftTestCase extends AbstractDaoTestCase {

    private static final String START = "2015-04-23 13:00:00", OTHER_USER = "USER1";

    private final UserSessionDaoWithAbortedRemovals coSession = getInstance(UserSessionDaoWithAbortedRemovals.class);
    private final UniversalConstantsForTesting constants = (UniversalConstantsForTesting) getInstance(IUniversalConstants.class);
    private final TickerForSessionCache cacheTicker = (TickerForSessionCache) getInstance(Ticker.class);

    private User user, otherUser;

    @Before
    public void startUp() {
        getInstance(IUserProvider.class).setUsername(UNIT_TEST_USER, co(User.class));
        user = getInstance(IUserProvider.class).getUser();
        otherUser = co(User.class).findByKey(OTHER_USER);

        coSession.clearAll();
        constants.setNow(dateTime(START));
        cacheTicker.setStartTime(dateTime(START));
        // Sessions on other devices, and one of another user, which is not affected.
        login(user);
        login(user);
        login(otherUser);
    }

    @Test
    public void removal_is_repeated_if_the_authenticator_was_presented_after_a_later_one_had_been_used() {
        assertSessionsAreRemovedAfterAbortedRemovals(user, authenticatorOfAnExpiredRetiredSession());
    }

    @Test
    public void removal_is_repeated_if_the_session_is_missing() {
        final var session = coSession.newSession(user, true, null);
        coSession.clearSession(session);
        assertSessionsAreRemovedAfterAbortedRemovals(user, authenticatorOf(session));
    }

    @Test
    public void removal_is_repeated_if_the_authenticator_was_tampered_with() {
        final var auth = coSession.newSession(user, true, null).getAuthenticator().orElseThrow();
        final var tamperedAuth = new Authenticator(mkToken(auth.username, auth.seriesId, auth.version + 1), auth.hash);
        assertSessionsAreRemovedAfterAbortedRemovals(user, tamperedAuth.toString());
    }

    @Test
    public void removal_is_repeated_if_the_authenticator_belongs_to_another_user() {
        final String authenticator = login(user);
        coSession.getCache().invalidateAll();
        assertSessionsAreRemovedAfterAbortedRemovals(otherUser, authenticator);
    }

    /// The request is rejected, and the theft is recognised again if the authenticator is presented once more.
    ///
    @Test
    public void request_is_rejected_even_if_all_attempts_to_remove_sessions_are_aborted() {
        final String stolen = authenticatorOfAnExpiredRetiredSession();
        final int count = countSessions(user);

        coSession.abortNextRemovals(Integer.MAX_VALUE);
        assertEquals(Optional.empty(), coSession.currentSession(user, stolen, true, false));
        assertThat(coSession.removals).isGreaterThan(1);
        assertEquals(count, countSessions(user));

        coSession.abortNextRemovals(0);
        assertEquals(Optional.empty(), coSession.currentSession(user, stolen, true, false));
        assertEquals(1, coSession.removals);
        assertEquals(0, countSessions(user));
    }

    // ------------------------------------------------------------ Utilities

    /// Presents `authenticator` as that of `presentedBy`, and asserts that all sessions of [#user] are removed, although the first two attempts are aborted.
    ///
    private void assertSessionsAreRemovedAfterAbortedRemovals(final User presentedBy, final String authenticator) {
        assertThat(countSessions(user)).isGreaterThanOrEqualTo(2);

        coSession.abortNextRemovals(2);
        assertEquals(Optional.empty(), coSession.currentSession(presentedBy, authenticator, true, false));

        assertThat(coSession.removals).isGreaterThanOrEqualTo(3);
        assertEquals(0, countSessions(user));
        assertEquals(1, countSessions(otherUser));
    }

    /// Returns an authenticator that is recognised as stolen, because a later one was used more than five minutes ago.
    ///
    private String authenticatorOfAnExpiredRetiredSession() {
        final String authenticator = login(user);
        passMinutes(60);
        final String successor = request(authenticator);
        passMinutes(60);
        request(successor);
        passMinutes(60);
        return authenticator;
    }

    private void passMinutes(final int minutes) {
        constants.setNow(constants.now().plusMinutes(minutes));
        coSession.getCache().cleanUp();
    }

    private String login(final User user) {
        return authenticatorOf(coSession.newSession(user, true, null));
    }

    private String request(final String authenticator) {
        return authenticatorOf(coSession.currentSession(user, authenticator, true, false).orElseThrow());
    }

    private int countSessions(final User user) {
        return coSession.count(select(UserSession.class).where().prop(UserSession.USER).eq().val(user).model());
    }

    private static String authenticatorOf(final UserSession session) {
        return session.getAuthenticator().map(Authenticator::toString).orElseThrow();
    }

    /// Aborts removals of all sessions of a user, as the database does with the victim of a deadlock: the transaction is rolled back.
    ///
    @EntityType(UserSession.class)
    public static class UserSessionDaoWithAbortedRemovals extends UserSessionDao {

        private int removals, removalsToAbort;

        @Inject
        public UserSessionDaoWithAbortedRemovals(
                final @SessionHashingKey String hashingKey,
                final @TrustedDeviceSessionDuration int trustedDurationMins,
                final @UntrustedDeviceSessionDuration int untrustedDurationMins,
                final @SessionCache Cache<String, UserSession> cache,
                final IUniversalConstants constants,
                final SessionIdentifierGenerator crypto,
                final ISsoSessionController ssoSessionController,
                final IDomainMetadata domainMetadata)
        {
            super(hashingKey, trustedDurationMins, untrustedDurationMins, cache, constants, crypto, ssoSessionController, domainMetadata);
        }

        /// Aborts the next `count` removals, and counts removals from now on, including the aborted ones.
        ///
        void abortNextRemovals(final int count) {
            removals = 0;
            removalsToAbort = count;
        }

        @Override
        @SessionRequired
        public int clearAll(final User user) {
            final int count = super.clearAll(user);
            if (++removals <= removalsToAbort) {
                throw new EntityDeletionException("Removal [%s] was aborted.".formatted(removals));
            }
            return count;
        }

    }

    @Override
    protected void populateDomain() {
        super.populateDomain();
        save(new_(TgPerson.class, "Person 1").setUser(co$(User.class).save(new_(User.class, OTHER_USER).setBase(true).setEmail(OTHER_USER + "@unit-test.software").setActive(true))));
    }

}
