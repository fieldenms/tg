package ua.com.fielden.platform.security.authentication;

import com.google.common.base.Ticker;
import com.google.common.cache.Cache;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import ua.com.fielden.platform.sample.domain.TgPerson;
import ua.com.fielden.platform.security.session.ISsoSessionController;
import ua.com.fielden.platform.security.session.IUserSession;
import ua.com.fielden.platform.security.session.UserSession;
import ua.com.fielden.platform.security.session.UserSessionDao;
import ua.com.fielden.platform.security.user.IUser;
import ua.com.fielden.platform.security.user.IUserProvider;
import ua.com.fielden.platform.security.user.User;
import ua.com.fielden.platform.test.ioc.SsoSessionControllerForTesting;
import ua.com.fielden.platform.test.ioc.TickerForSessionCache;
import ua.com.fielden.platform.test.ioc.UniversalConstantsForTesting;
import ua.com.fielden.platform.test_config.AbstractDaoTestCase;
import ua.com.fielden.platform.utils.IUniversalConstants;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicReference;

import static java.util.concurrent.TimeUnit.SECONDS;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.Assert.*;
import static ua.com.fielden.platform.entity.query.fluent.EntityQueryUtils.select;

/// Tests of when the platform calls [ISsoSessionController], and what it does with its results, as the contract documents.
///
/// An application session with a session identifier (`sid`) is one started by SSO, and a session without it is a password session.
/// In the test configuration, sessions of trusted devices last for three days and those of untrusted devices for five minutes, and the session cache keeps sessions for two minutes.
///
public class UserSessionSsoSessionControllerCallsTestCase extends AbstractDaoTestCase {

    private static final String
            SID = "5daf08eb-9dcd-4baa-91e3-51d3daed5ba5",
            OTHER_SID = "7da108eb-9dcd-4baa-88d3-51d3daed5ba5";
    private static final String START = "2015-04-23 13:00:00";
    private static final int CONCURRENT_REQUESTS = 4;
    /// In minutes; longer than any session lasts without being used.
    private static final int FOUR_DAYS = 4 * 24 * 60;

    private final UserSessionDao coSession = (UserSessionDao) co$(UserSession.class);
    private final UniversalConstantsForTesting constants = (UniversalConstantsForTesting) getInstance(IUniversalConstants.class);
    private final Cache<String, UserSession> cache = coSession.getCache();
    private final TickerForSessionCache cacheTicker = (TickerForSessionCache) getInstance(Ticker.class);
    private final SsoSessionControllerForTesting controller = (SsoSessionControllerForTesting) getInstance(ISsoSessionController.class);

    @Before
    public void startUp() {
        getInstance(IUserProvider.class).setUsername(UNIT_TEST_USER, co(User.class));
        // The session cache and the controller are shared by all tests.
        cache.invalidateAll();
        controller.reset();
        constants.setNow(dateTime(START));
        cacheTicker.setStartTime(dateTime(START));
    }

    @After
    public void resetController() {
        controller.reset();
    }

    private User currentUser() {
        return getInstance(IUserProvider.class).getUser();
    }

    /// Moves the clock forward and evicts the sessions that have been cached for longer than the cache keeps them,
    /// so that the next request requires the regeneration of its session.
    ///
    private void passMinutes(final int minutes) {
        constants.setNow(constants.now().plusMinutes(minutes));
        cache.cleanUp();
    }

    private int countSessionsWithSid(final String sid) {
        return coSession.count(select(UserSession.class).where().prop(UserSession.SID).eq().val(sid).model());
    }

    private int countExpiredSessionsWithSid(final String sid) {
        return coSession.count(select(UserSession.class).where().prop(UserSession.SID).eq().val(sid).and().prop(UserSession.EXPIRY_TIME).lt().val(constants.serverNow().toDate()).model());
    }

    private int countSessionsOf(final User user) {
        return coSession.count(select(UserSession.class).where().prop(UserSession.USER).eq().val(user).model());
    }

    /// Makes `CONCURRENT_REQUESTS` requests with `authenticator` at the same time, each on a thread of its own, and returns their sessions.
    /// Each request uses a companion of its own, as a web request does: a companion holds the database session of its thread.
    /// An authenticator without a session record is not treated as stolen, so that a request finds nothing to remove once another request has ended the sessions.
    ///
    private List<Optional<UserSession>> requestConcurrently(final User user, final String authenticator) throws Exception {
        final var allRequestsReady = new CyclicBarrier(CONCURRENT_REQUESTS);
        final ExecutorService executor = Executors.newFixedThreadPool(CONCURRENT_REQUESTS);
        try {
            final List<Future<Optional<UserSession>>> requests = new ArrayList<>();
            for (int i = 0; i < CONCURRENT_REQUESTS; i++) {
                requests.add(executor.submit(() -> {
                    final IUserProvider userProvider = getInstance(IUserProvider.class);
                    userProvider.setUser(user);
                    try {
                        final IUserSession co = getInstance(IUserSession.class);
                        allRequestsReady.await(30, SECONDS);
                        return co.currentSession(user, authenticator, false, false);
                    } finally {
                        userProvider.clearUser();
                    }
                }));
            }
            final List<Optional<UserSession>> sessions = new ArrayList<>();
            for (final var request : requests) {
                sessions.add(request.get(60, SECONDS));
            }
            return sessions;
        } finally {
            executor.shutdownNow();
        }
    }

    // ------------------------------------------------------------ password sessions

    @Test
    public void controller_is_not_called_when_a_password_session_is_regenerated() {
        final UserSession session = coSession.newSession(currentUser(), true, null);
        passMinutes(3);

        final var regenerated = coSession.currentSession(currentUser(), session.getAuthenticator().get().toString(), false);

        assertTrue(regenerated.isPresent());
        assertNotEquals(session.getId(), regenerated.get().getId());
        assertNull(regenerated.get().getSid());
        assertThat(controller.refreshedSids()).isEmpty();
        assertThat(controller.invalidatedSids()).isEmpty();
    }

    @Test
    public void controller_is_not_called_when_an_expired_password_session_is_rejected() {
        final UserSession session = coSession.newSession(currentUser(), false, null);
        passMinutes(6);
        assertTrue(session.getExpiryTime().before(constants.serverNow().toDate()));
        assertEquals(1, countSessionsOf(currentUser()));

        final var rejected = coSession.currentSession(currentUser(), session.getAuthenticator().get().toString(), false);

        assertFalse(rejected.isPresent());
        // The expired session is removed without the controller.
        assertEquals(0, countSessionsOf(currentUser()));
        assertThat(controller.refreshedSids()).isEmpty();
        assertThat(controller.invalidatedSids()).isEmpty();
    }

    // ------------------------------------------------------------ SSO sessions: refresh

    @Test
    public void sso_session_is_refreshed_when_its_application_session_is_regenerated_and_not_while_that_session_is_cached() {
        final UserSession session = coSession.newSession(currentUser(), true, SID);
        final String authenticator = session.getAuthenticator().get().toString();
        // The session has just been established, and is cached.
        assertTrue(coSession.currentSession(currentUser(), authenticator, false).isPresent());
        assertThat(controller.refreshedSids()).isEmpty();

        passMinutes(3);
        final var regenerated = coSession.currentSession(currentUser(), authenticator, false);

        assertTrue(regenerated.isPresent());
        assertNotEquals(session.getId(), regenerated.get().getId());
        assertEquals(SID, regenerated.get().getSid());
        assertThat(controller.refreshedSids()).containsExactly(SID);

        // The regenerated session is cached for the authenticator of the session that it replaced, and for its own.
        assertTrue(coSession.currentSession(currentUser(), authenticator, false).isPresent());
        assertTrue(coSession.currentSession(currentUser(), regenerated.get().getAuthenticator().get().toString(), false).isPresent());
        assertThat(controller.refreshedSids()).containsExactly(SID);
        assertThat(controller.invalidatedSids()).isEmpty();
    }

    /// A request that skips regeneration proceeds with its application session as it is.
    ///
    @Test
    public void sso_session_is_not_refreshed_for_a_request_that_skips_regeneration() {
        final UserSession session = coSession.newSession(currentUser(), true, SID);
        passMinutes(3);
        assertEquals(0, cache.size());

        final var current = coSession.currentSession(currentUser(), session.getAuthenticator().get().toString(), true);

        assertTrue(current.isPresent());
        assertEquals(session.getId(), current.get().getId());
        assertEquals(1, countSessionsWithSid(SID));
        assertThat(controller.refreshedSids()).isEmpty();
        assertThat(controller.invalidatedSids()).isEmpty();
    }

    @Test
    public void expired_application_session_of_an_sso_session_is_regenerated_if_the_refresh_is_successful() {
        final UserSession session = coSession.newSession(currentUser(), false, SID);
        passMinutes(6);
        assertTrue(session.getExpiryTime().before(constants.serverNow().toDate()));

        final var regenerated = coSession.currentSession(currentUser(), session.getAuthenticator().get().toString(), false);

        assertTrue(regenerated.isPresent());
        assertNotEquals(session.getId(), regenerated.get().getId());
        assertEquals(SID, regenerated.get().getSid());
        assertTrue(regenerated.get().getExpiryTime().after(constants.serverNow().toDate()));
        assertThat(controller.refreshedSids()).containsExactly(SID);
        assertThat(controller.invalidatedSids()).isEmpty();
    }

    /// Two requests are made with the same authenticator of an expired session, and the second one completes while the refresh of the first one is waiting (e.g., for the OP).
    /// The first request proceeds with the session that the second one regenerated, instead of regenerating the session once more.
    ///
    @Test
    public void expired_session_regenerated_by_another_request_during_the_refresh_is_not_regenerated_again() {
        final UserSession session = coSession.newSession(currentUser(), false, SID);
        final String authenticator = session.getAuthenticator().get().toString();
        passMinutes(6);
        assertTrue(session.getExpiryTime().before(constants.serverNow().toDate()));

        final AtomicReference<Optional<UserSession>> other = new AtomicReference<>();
        controller.beforeNextRefresh(() -> other.set(coSession.currentSession(currentUser(), authenticator, false)));
        final var current = coSession.currentSession(currentUser(), authenticator, false);

        assertTrue(other.get().isPresent());
        assertNotEquals(session.getId(), other.get().get().getId());
        assertTrue(current.isPresent());
        assertEquals(other.get().get().getId(), current.get().getId());
        assertThat(controller.refreshedSids()).containsExactly(SID, SID);
        // The presented session and the one regenerated by the other request.
        assertEquals(2, countSessionsWithSid(SID));
    }

    /// The user logs out, or is signed out by the OP, while the refresh of an expired session is waiting (e.g., for the OP), and the refresh is then successful.
    /// The session is not regenerated, as the session regenerated after the removal would outlive it, and the request is denied.
    ///
    @Test
    public void expired_session_that_is_removed_by_sid_during_the_refresh_is_not_regenerated() {
        final UserSession session = coSession.newSession(currentUser(), false, SID);
        final String authenticator = session.getAuthenticator().get().toString();
        passMinutes(6);
        assertTrue(session.getExpiryTime().before(constants.serverNow().toDate()));

        controller.beforeNextRefresh(() -> coSession.clearAllWithSid(SID));
        assertFalse(coSession.currentSession(currentUser(), authenticator, false).isPresent());

        assertThat(controller.refreshedSids()).containsExactly(SID);
        assertThat(controller.invalidatedSids()).containsExactly(SID);
        assertEquals(0, countSessionsWithSid(SID));
        assertEquals(0, cache.size());
    }

    /// As [#expired_session_that_is_removed_by_sid_during_the_refresh_is_not_regenerated], but the session is removed together with all sessions of its user,
    /// which does not invalidate the SSO session.
    ///
    @Test
    public void expired_session_that_is_removed_with_all_sessions_of_its_user_during_the_refresh_is_not_regenerated() {
        final UserSession session = coSession.newSession(currentUser(), false, SID);
        final String authenticator = session.getAuthenticator().get().toString();
        coSession.newSession(currentUser(), true, null);
        passMinutes(6);
        assertTrue(session.getExpiryTime().before(constants.serverNow().toDate()));

        controller.beforeNextRefresh(() -> coSession.clearAll(currentUser()));
        assertFalse(coSession.currentSession(currentUser(), authenticator, false).isPresent());

        assertThat(controller.refreshedSids()).containsExactly(SID);
        assertThat(controller.invalidatedSids()).isEmpty();
        assertEquals(0, countSessionsOf(currentUser()));
        assertEquals(0, cache.size());
    }

    /// An expired session is refreshed before it is regenerated, and an unsuccessful refresh ends it as it does a session that has not expired.
    ///
    @Test
    public void unsuccessful_refresh_ends_an_expired_application_session_and_invalidates_the_sso_session() {
        final UserSession session = coSession.newSession(currentUser(), false, SID);
        final String authenticator = session.getAuthenticator().get().toString();
        passMinutes(6);
        assertTrue(session.getExpiryTime().before(constants.serverNow().toDate()));

        controller.refuseRefresh(true);
        assertFalse(coSession.currentSession(currentUser(), authenticator, false).isPresent());

        assertThat(controller.refreshedSids()).containsExactly(SID);
        assertThat(controller.invalidatedSids()).containsExactly(SID);
        assertEquals(0, countSessionsWithSid(SID));
        assertEquals(0, cache.size());
    }

    @Test
    public void unsuccessful_refresh_ends_all_application_sessions_with_the_same_sid_and_invalidates_the_sso_session() {
        final User user1 = co(User.class).findByKey("USER1");
        final UserSession session = coSession.newSession(currentUser(), true, SID);
        passMinutes(3);
        // These sessions are established after the first one has been evicted from the cache, so they are cached when the refresh is refused:
        // another application session with the same `sid`, a password session of the same user, and an SSO session of another user.
        coSession.newSession(currentUser(), true, SID);
        coSession.newSession(currentUser(), true, null);
        coSession.newSession(user1, true, OTHER_SID);
        assertEquals(2, countSessionsWithSid(SID));
        assertEquals(3, cache.size());

        controller.refuseRefresh(true);
        final var refused = coSession.currentSession(currentUser(), session.getAuthenticator().get().toString(), false);

        assertFalse(refused.isPresent());
        assertThat(controller.refreshedSids()).containsExactly(SID);
        assertThat(controller.invalidatedSids()).containsExactly(SID);
        // The sessions with `sid` are removed from the database, including the one that was saved to replace the presented session.
        assertEquals(0, countSessionsWithSid(SID));
        // They are also removed from the cache, where a session is otherwise accepted without validation.
        assertThat(cache.asMap().values()).noneMatch(cached -> SID.equals(cached.getSid()));
        // The password session of the same user and the SSO session of another user remain, in the database and in the cache.
        assertEquals(1, countSessionsOf(currentUser()));
        assertEquals(1, countSessionsWithSid(OTHER_SID));
        assertEquals(2, cache.size());
    }

    /// Removing the sessions with `sid` ends with an exception, which a synchronization that Hibernate notifies after the commit throws.
    /// The request is denied all the same, rather than proceeding with the presented session, which has not expired.
    ///
    @Test
    public void unsuccessful_refresh_denies_the_request_even_if_removing_the_application_sessions_fails() {
        final UserSession session = coSession.newSession(currentUser(), false, SID);
        passMinutes(3);
        assertTrue(session.getExpiryTime().after(constants.serverNow().toDate()));

        controller.refuseRefresh(true);
        controller.failAfterCommitWith(new IllegalStateException("Purposeful failure after the commit."));
        final var refused = coSession.currentSession(currentUser(), session.getAuthenticator().get().toString(), false);

        assertFalse(refused.isPresent());
        assertThat(controller.refreshedSids()).containsExactly(SID);
        assertThat(controller.invalidatedSids()).containsExactly(SID);
        assertThat(cache.asMap().values()).noneMatch(cached -> SID.equals(cached.getSid()));
    }

    @Test
    public void exception_thrown_by_refresh_lets_the_request_proceed_with_the_previous_session_if_that_has_not_expired() {
        assertRequestProceedsWithPreviousSessionIfRefreshBreaksContract(() -> controller.failRefreshWith(new IllegalStateException("Purposeful refresh failure.")));
    }

    @Test
    public void exception_thrown_by_refresh_denies_the_request_if_the_previous_session_has_expired() {
        assertRequestIsDeniedForExpiredSessionIfRefreshBreaksContract(() -> controller.failRefreshWith(new IllegalStateException("Purposeful refresh failure.")));
    }

    @Test
    public void null_result_of_refresh_lets_the_request_proceed_with_the_previous_session_if_that_has_not_expired() {
        assertRequestProceedsWithPreviousSessionIfRefreshBreaksContract(() -> controller.omitRefreshResult(true));
    }

    @Test
    public void null_result_of_refresh_denies_the_request_if_the_previous_session_has_expired() {
        assertRequestIsDeniedForExpiredSessionIfRefreshBreaksContract(() -> controller.omitRefreshResult(true));
    }

    /// A refresh that breaks the contract, configured by `breakRefresh`, ends no session: the request proceeds with the presented session, which has not expired.
    /// The regenerated session has been saved by then, and remains.
    ///
    private void assertRequestProceedsWithPreviousSessionIfRefreshBreaksContract(final Runnable breakRefresh) {
        final UserSession session = coSession.newSession(currentUser(), false, SID);
        passMinutes(3);
        assertTrue(session.getExpiryTime().after(constants.serverNow().toDate()));

        breakRefresh.run();
        final var current = coSession.currentSession(currentUser(), session.getAuthenticator().get().toString(), false);

        assertTrue(current.isPresent());
        assertEquals(session.getId(), current.get().getId());
        assertThat(controller.refreshedSids()).containsExactly(SID);
        assertThat(controller.invalidatedSids()).isEmpty();
        assertEquals(2, countSessionsWithSid(SID));
    }

    /// A refresh that breaks the contract, configured by `breakRefresh`, ends no session, but the request is denied, as the presented session has expired.
    ///
    /// An expired session is refreshed before it is regenerated, so the denied request changes nothing: no session is saved or cached, and the presented session remains expired.
    /// Hence, the requests that follow with the same authenticator are denied as well, for as long as the refresh breaks the contract,
    /// and the session is regenerated once the refresh is successful.
    ///
    private void assertRequestIsDeniedForExpiredSessionIfRefreshBreaksContract(final Runnable breakRefresh) {
        final UserSession session = coSession.newSession(currentUser(), false, SID);
        final String authenticator = session.getAuthenticator().get().toString();
        passMinutes(6);
        assertTrue(session.getExpiryTime().before(constants.serverNow().toDate()));

        breakRefresh.run();
        assertFalse(coSession.currentSession(currentUser(), authenticator, false).isPresent());

        assertThat(controller.refreshedSids()).containsExactly(SID);
        assertThat(controller.invalidatedSids()).isEmpty();
        // The session was not regenerated: no session was saved or cached, and the presented one is still expired.
        assertEquals(1, countSessionsWithSid(SID));
        assertEquals(1, countExpiredSessionsWithSid(SID));
        assertEquals(0, cache.size());

        // The same authenticator is denied again: at once, and after the time for which a session would have been cached.
        assertFalse(coSession.currentSession(currentUser(), authenticator, false).isPresent());
        passMinutes(3);
        assertFalse(coSession.currentSession(currentUser(), authenticator, false).isPresent());
        assertThat(controller.refreshedSids()).containsExactly(SID, SID, SID);
        assertThat(controller.invalidatedSids()).isEmpty();
        assertEquals(1, countExpiredSessionsWithSid(SID));
        assertEquals(0, cache.size());

        // Once the refresh is successful, the session is regenerated.
        controller.failRefreshWith(null);
        controller.omitRefreshResult(false);
        final var regenerated = coSession.currentSession(currentUser(), authenticator, false);
        assertTrue(regenerated.isPresent());
        assertNotEquals(session.getId(), regenerated.get().getId());
        assertEquals(2, countSessionsWithSid(SID));
    }

    // ------------------------------------------------------------ SSO sessions: concurrent requests

    /// Requests that are made at the same time with an authenticator that is not in the cache, as upon loading the application, are not coordinated.
    /// Each request that finds the cache empty regenerates the application session and refreshes the SSO session, so the controller may be called concurrently for the same `sid`.
    /// A request that finds a session cached by another request proceeds with that session.
    /// How many requests do which depends on their timing, so the assertions are those that hold for any of it.
    ///
    @Test
    public void concurrent_requests_with_the_same_authenticator_are_all_accepted_and_each_regeneration_refreshes_the_sso_session() throws Exception {
        final User user = currentUser();
        final String authenticator = coSession.newSession(user, true, SID).getAuthenticator().get().toString();
        passMinutes(3);

        final List<Optional<UserSession>> sessions = requestConcurrently(user, authenticator);

        assertThat(sessions).hasSize(CONCURRENT_REQUESTS).allMatch(Optional::isPresent);
        assertThat(sessions).allMatch(session -> SID.equals(session.get().getSid()));
        final int refreshes = controller.refreshedSids().size();
        assertThat(refreshes).isBetween(1, CONCURRENT_REQUESTS);
        assertThat(controller.refreshedSids()).containsOnly(SID);
        assertThat(controller.invalidatedSids()).isEmpty();
        // Each regeneration saved a session in addition to the presented one, and made one refresh.
        assertEquals(1 + refreshes, countSessionsWithSid(SID));

        // A regenerated session is cached for the presented authenticator, so the requests that follow are accepted without the controller.
        assertTrue(coSession.currentSession(user, authenticator, false).isPresent());
        assertThat(controller.refreshedSids()).hasSize(refreshes);
    }

    /// As [#concurrent_requests_with_the_same_authenticator_are_all_accepted_and_each_regeneration_refreshes_the_sso_session], but the refresh is refused.
    /// A request may still be accepted with a session that another request has cached and whose refresh has not been refused yet.
    /// Whatever the timing, once all requests complete, no application session with `sid` is left, in the database or in the cache:
    /// each request that saved and cached a session to replace the presented one, had its refresh refused after that, and ended the sessions with `sid`.
    ///
    @Test
    public void unsuccessful_refresh_during_concurrent_requests_with_the_same_authenticator_leaves_no_application_session_with_the_same_sid() throws Exception {
        final User user = currentUser();
        final User user1 = co(User.class).findByKey("USER1");
        final String authenticator = coSession.newSession(user, true, SID).getAuthenticator().get().toString();
        passMinutes(3);
        coSession.newSession(user, true, null);
        coSession.newSession(user1, true, OTHER_SID);

        controller.refuseRefresh(true);
        requestConcurrently(user, authenticator);

        final int refreshes = controller.refreshedSids().size();
        assertThat(refreshes).isBetween(1, CONCURRENT_REQUESTS);
        assertThat(controller.refreshedSids()).containsOnly(SID);
        // Each refused refresh invalidated the SSO session.
        assertThat(controller.invalidatedSids()).hasSize(refreshes).containsOnly(SID);
        assertEquals(0, countSessionsWithSid(SID));
        assertThat(cache.asMap().values()).noneMatch(cached -> SID.equals(cached.getSid()));
        // The password session of the same user and the SSO session of another user remain, in the database and in the cache.
        assertEquals(1, countSessionsOf(user));
        assertEquals(1, countSessionsWithSid(OTHER_SID));
        assertEquals(2, cache.size());

        // The requests that follow are rejected.
        assertFalse(coSession.currentSession(user, authenticator, false, false).isPresent());
        assertThat(controller.refreshedSids()).hasSize(refreshes);
    }

    // ------------------------------------------------------------ SSO sessions: replaced sessions
    // Tests that apply equally to password sessions belong to `UserSessionReplacementTestCase`.

    /// Once the browser uses the authenticator of the new session, the one that was replaced is accepted for 5 more minutes.
    /// After that, it is recognised as stolen, whether or not the OP would confirm the SSO session, so the controller is not called.
    /// This is so for a request that skips regeneration too.
    ///
    @Test
    public void replaced_authenticator_of_an_sso_session_is_rejected_without_calling_the_controller_after_its_successor_was_used() {
        for (final boolean skipRegeneration : new boolean[] {true, false}) {
            final String replaced = authenticatorOf(coSession.newSession(currentUser(), true, SID));
            passMinutes(3);
            final String successor = authenticatorOf(request(replaced));
            passMinutes(3);
            final String current = authenticatorOf(request(successor));
            assertThat(List.of(replaced, successor, current)).doesNotHaveDuplicates();
            controller.reset();

            passMinutes(6);

            assertFalse(coSession.currentSession(currentUser(), replaced, false, skipRegeneration).isPresent());
            assertThat(controller.refreshedSids()).isEmpty();
            assertThat(controller.invalidatedSids()).isEmpty();
        }
    }

    /// The same as [#replaced_authenticator_of_an_sso_session_is_rejected_without_calling_the_controller_after_its_successor_was_used], but the session had expired by the time it was replaced.
    ///
    @Test
    public void authenticator_of_an_expired_sso_session_is_rejected_after_its_successor_was_used() {
        final String replaced = authenticatorOf(coSession.newSession(currentUser(), true, SID));
        passMinutes(FOUR_DAYS);
        final String successor = authenticatorOf(request(replaced));
        passMinutes(3);
        final String current = authenticatorOf(request(successor));

        passMinutes(6);

        assertEquals(SID, request(current).getSid());
        controller.reset();
        assertFalse(coSession.currentSession(currentUser(), replaced, false, false).isPresent());
        assertThat(controller.refreshedSids()).isEmpty();
    }

    /// While a request with the authenticator of an expired session waits for the refresh, another request replaces that session, and the browser moves on to the successor.
    /// This retires the replaced session, and the first request, which then replaces it too, must not prolong it.
    ///
    @Test
    public void session_that_is_retired_during_the_refresh_is_not_prolonged() {
        final UserSession session = coSession.newSession(currentUser(), true, SID);
        final String replaced = authenticatorOf(session);
        passMinutes(FOUR_DAYS);
        controller.beforeNextRefresh(() -> {
            final String successor = authenticatorOf(request(replaced));
            passMinutes(3);
            request(successor);
            // The first request would otherwise find the successor in the cache, as if it was processed by the same server.
            cache.invalidateAll();
        });

        final UserSession another = request(replaced);

        assertNotEquals("Invalid initial conditions: the first request should have replaced the session too.", session.getId(), another.getId());
        // The session was replaced 3 minutes ago, which made it valid for 5 minutes, and prolonging it now would add 3 more.
        passMinutes(3);
        assertFalse(coSession.currentSession(currentUser(), replaced, false, false).isPresent());
        assertEquals("Theft should have been recognised.", 0, countSessionsOf(currentUser()));
    }

    /// A browser that did not receive the new authenticator continues with the replaced one, which can be confirmed by the OP like any other that has expired.
    ///
    @Test
    public void replaced_authenticator_of_an_sso_session_is_accepted_after_a_long_break_if_its_successor_was_not_used() {
        final String replaced = authenticatorOf(coSession.newSession(currentUser(), true, SID));
        passMinutes(3);
        request(replaced);

        passMinutes(FOUR_DAYS);
        request(replaced);
        passMinutes(FOUR_DAYS);
        request(replaced);
    }

    /// A user works for a while, during which the session is replaced many times, and returns after a break that is longer than the duration of a session.
    ///
    @Test
    public void last_authenticator_of_an_sso_session_is_accepted_after_a_long_break() {
        String authenticator = authenticatorOf(coSession.newSession(currentUser(), true, SID));
        for (int i = 0; i < 10; i++) {
            passMinutes(3);
            final String next = authenticatorOf(request(authenticator));
            assertNotEquals(authenticator, next);
            authenticator = next;
        }

        passMinutes(FOUR_DAYS);
        authenticator = authenticatorOf(request(authenticator));
        passMinutes(FOUR_DAYS);
        request(authenticator);
        assertThat(controller.invalidatedSids()).isEmpty();
    }

    /// Requests that are made at the same time may each save a session to replace the same one, and the browser keeps the authenticator of any one of them.
    /// None of them was replaced, although others with the same `sid` were established later, so whichever the browser has kept continues after a long break.
    ///
    @Test
    public void any_authenticator_returned_to_concurrent_requests_is_accepted_after_a_long_break() throws Exception {
        final User user = currentUser();
        for (int i = 0; i < CONCURRENT_REQUESTS; i++) {
            final String replaced = authenticatorOf(coSession.newSession(user, true, SID));
            passMinutes(3);
            final var returned = requestConcurrently(user, replaced).stream().map(session -> authenticatorOf(session.orElseThrow())).distinct().toList();
            assertThat(returned).isNotEmpty().doesNotContain(replaced);
            final String kept = returned.get(i % returned.size());

            passMinutes(FOUR_DAYS);

            assertNotEquals(kept, authenticatorOf(request(kept)));
        }
    }

    /// Two parties have received a successor of the same authenticator, one of them has moved on, and the other returns after both sessions have expired.
    /// The OP would confirm the SSO session, so the controller is not called.
    ///
    @Test
    public void expired_authenticator_is_rejected_without_calling_the_controller_after_another_successor_was_replaced() {
        for (final boolean skipRegeneration : new boolean[] {true, false}) {
            final String replaced = authenticatorOf(coSession.newSession(currentUser(), true, SID));
            passMinutes(3);
            final String kept = authenticatorOf(request(replaced));
            passMinutes(3);
            final String received = authenticatorOf(request(replaced));
            assertNotEquals(kept, received);
            passMinutes(3);
            final String next = authenticatorOf(request(received));
            passMinutes(3);
            request(next);
            controller.reset();

            passMinutes(FOUR_DAYS);

            assertFalse(coSession.currentSession(currentUser(), kept, false, skipRegeneration).isPresent());
            assertThat(controller.refreshedSids()).isEmpty();
            assertThat(controller.invalidatedSids()).isEmpty();
            assertEquals(0, countSessionsOf(currentUser()));
        }
    }

    /// Logout from an SSO session ends all sessions with the same `sid`, which includes those of an adversary who has received a successor of a stolen authenticator.
    ///
    @Test
    public void clearing_sessions_by_sid_ends_all_successors_of_the_same_authenticator() {
        final String stolen = authenticatorOf(coSession.newSession(currentUser(), true, SID));
        passMinutes(3);
        final String kept = authenticatorOf(request(stolen));
        passMinutes(3);
        final UserSession received = request(stolen);
        assertNotEquals(kept, authenticatorOf(received));

        coSession.clearAllWithSid(received.getSid());

        for (final String authenticator : List.of(stolen, kept, authenticatorOf(received))) {
            assertFalse(coSession.currentSession(currentUser(), authenticator, false, false).isPresent());
        }
    }

    /// The application is opened after a long break, which sends several requests with the same authenticator of an expired session.
    ///
    @Test
    public void concurrent_requests_with_the_authenticator_of_an_expired_sso_session_are_all_accepted() throws Exception {
        final User user = currentUser();
        final String expired = authenticatorOf(coSession.newSession(user, true, SID));
        passMinutes(FOUR_DAYS);

        assertThat(requestConcurrently(user, expired)).hasSize(CONCURRENT_REQUESTS).allMatch(Optional::isPresent);
        // Requests that follow at once, but do not find the session in the cache.
        cache.invalidateAll();
        assertThat(requestConcurrently(user, expired)).hasSize(CONCURRENT_REQUESTS).allMatch(Optional::isPresent);
    }

    /// An OP may use the same `sid` for all sign-ins from a browser, e.g., when several tabs sign in at once.
    /// The browser keeps the authenticator of one of them, which was not replaced by the others.
    ///
    @Test
    public void every_authenticator_of_sign_ins_that_share_sid_is_accepted_after_a_long_break() {
        final List<String> authenticators = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            authenticators.add(authenticatorOf(coSession.newSession(currentUser(), true, SID)));
            passMinutes(10);
        }

        passMinutes(FOUR_DAYS);

        authenticators.forEach(this::request);
    }

    /// A replaced authenticator that is presented after its successor was used, and its session has expired, was most likely stolen.
    /// This ends all sessions of the user, including those that have expired and could otherwise be confirmed by the OP, and password sessions.
    ///
    @Test
    public void stolen_authenticator_of_an_sso_session_ends_all_sessions_of_the_user() {
        final String otherDevice = authenticatorOf(coSession.newSession(currentUser(), true, OTHER_SID));
        final String replaced = authenticatorOf(coSession.newSession(currentUser(), true, SID));
        passMinutes(3);
        final String successor = authenticatorOf(request(replaced));
        passMinutes(3);
        final String current = authenticatorOf(request(successor));
        passMinutes(FOUR_DAYS);
        final String password = authenticatorOf(coSession.newSession(currentUser(), true, null));

        assertFalse(coSession.currentSession(currentUser(), replaced, false, false).isPresent());

        assertEquals(0, countSessionsOf(currentUser()));
        for (final String authenticator : List.of(current, otherDevice, password)) {
            assertFalse(coSession.currentSession(currentUser(), authenticator, false, false).isPresent());
        }
    }

    /// If the refresh breaks the contract, the request proceeds with the presented session, so the browser keeps its authenticator, although a new session has been saved.
    /// It is accepted after a break, once the refresh is successful.
    ///
    @Test
    public void authenticator_that_was_returned_because_the_refresh_failed_is_accepted_after_a_long_break() {
        final String authenticator = authenticatorOf(coSession.newSession(currentUser(), true, SID));
        passMinutes(3);
        controller.failRefreshWith(new IllegalStateException("Purposeful refresh failure."));
        assertEquals(authenticator, authenticatorOf(request(authenticator)));
        assertEquals(2, countSessionsWithSid(SID));
        controller.failRefreshWith(null);

        passMinutes(FOUR_DAYS);

        assertNotEquals(authenticator, authenticatorOf(request(authenticator)));
    }

    private static String authenticatorOf(final UserSession session) {
        return session.getAuthenticator().orElseThrow().toString();
    }

    /// Makes a request of the current user with `authenticator`, as the web resource guard does, and returns its session.
    /// Fails if the request is rejected.
    ///
    private UserSession request(final String authenticator) {
        return coSession.currentSession(currentUser(), authenticator, false, false)
                .orElseThrow(() -> new AssertionError("The request should have been accepted."));
    }

    // ------------------------------------------------------------ SSO sessions: invalidation

    @Test
    public void clearing_sessions_by_sid_invalidates_the_sso_session_whether_or_not_application_sessions_match() {
        coSession.newSession(currentUser(), true, SID);

        assertEquals(1, coSession.clearAllWithSid(SID));
        // An identifier may come from a front-channel logout request, which is not authenticated, so it may identify nothing.
        assertEquals(0, coSession.clearAllWithSid(OTHER_SID));
        assertEquals(0, coSession.clearAllWithSid(SID));

        assertThat(controller.invalidatedSids()).containsExactly(SID, OTHER_SID, SID);
    }

    @Test
    public void controller_is_not_called_when_sessions_are_cleared_by_sid_that_is_null_or_empty() {
        coSession.newSession(currentUser(), true, null);

        assertEquals(0, coSession.clearAllWithSid(null));
        assertEquals(0, coSession.clearAllWithSid(""));

        assertThat(controller.invalidatedSids()).isEmpty();
        assertEquals(1, countSessionsOf(currentUser()));
    }

    /// Only the removal of sessions by `sid` invalidates SSO sessions.
    /// The other operations may leave an SSO session without application sessions, which an implementation of the controller is responsible for removing.
    ///
    @Test
    public void operations_that_remove_sessions_other_than_by_sid_do_not_invalidate_sso_sessions() {
        final User user1 = co(User.class).findByKey("USER1");

        coSession.clearSession(coSession.newSession(currentUser(), true, SID));
        assertEquals(0, countSessionsWithSid(SID));

        // Each operation for a user leaves the session of the other user, so that the operation for all users that follows has a session to remove.
        coSession.newSession(currentUser(), false, SID);
        coSession.newSession(user1, false, OTHER_SID);
        passMinutes(6);
        coSession.clearExpired(currentUser());
        assertEquals(0, countSessionsWithSid(SID));
        assertEquals(1, countSessionsWithSid(OTHER_SID));
        coSession.clearExpired();
        assertEquals(0, countSessionsWithSid(OTHER_SID));

        coSession.newSession(currentUser(), false, SID);
        coSession.newSession(user1, false, OTHER_SID);
        coSession.clearUntrusted(currentUser());
        assertEquals(0, countSessionsWithSid(SID));
        assertEquals(1, countSessionsWithSid(OTHER_SID));
        coSession.clearUntrusted();
        assertEquals(0, countSessionsWithSid(OTHER_SID));

        coSession.newSession(currentUser(), true, SID);
        coSession.newSession(user1, true, OTHER_SID);
        assertEquals(1, coSession.clearAll(currentUser()));
        assertEquals(0, countSessionsWithSid(SID));
        assertEquals(1, countSessionsWithSid(OTHER_SID));
        coSession.clearAll();
        assertEquals(0, countSessionsWithSid(OTHER_SID));

        assertThat(controller.invalidatedSids()).isEmpty();
    }

    /// An authenticator without a session record is treated as stolen, and all sessions of its user are removed.
    ///
    @Test
    public void removal_of_all_sessions_of_a_user_upon_a_suspected_theft_of_an_authenticator_does_not_invalidate_sso_sessions() {
        final UserSession session = coSession.newSession(currentUser(), true, SID);
        coSession.newSession(currentUser(), true, OTHER_SID);
        coSession.clearSession(session);
        assertEquals(1, countSessionsOf(currentUser()));

        final var rejected = coSession.currentSession(currentUser(), session.getAuthenticator().get().toString(), false);

        assertFalse(rejected.isPresent());
        assertEquals(0, countSessionsOf(currentUser()));
        assertThat(controller.refreshedSids()).isEmpty();
        assertThat(controller.invalidatedSids()).isEmpty();
    }

    @Override
    protected void populateDomain() {
        super.populateDomain();

        final IUser coUser = co$(User.class);
        final User user1 = coUser.save(new_(User.class, "USER1").setBase(true).setEmail("USER1@unit-test.software").setActive(true));
        save(new_(TgPerson.class, "Person 1").setUser(user1));
    }

}
