package ua.com.fielden.platform.security.authentication;

import com.google.common.base.Ticker;
import org.junit.Before;
import org.junit.Test;
import ua.com.fielden.platform.sample.domain.TgPerson;
import ua.com.fielden.platform.security.session.Authenticator;
import ua.com.fielden.platform.security.session.ISsoSessionController;
import ua.com.fielden.platform.security.session.IUserSession;
import ua.com.fielden.platform.security.session.UserSession;
import ua.com.fielden.platform.security.session.UserSessionDao;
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
import java.util.Random;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

import static java.util.concurrent.TimeUnit.SECONDS;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.Assert.*;
import static ua.com.fielden.platform.entity.query.fluent.EntityQueryUtils.select;

/// Tests of how long the authenticator of a session remains valid after the session was replaced with a new one.
///
/// A browser receives the new authenticator only with the response, which may arrive late or not at all, and works with the previous one until then.
/// Therefore, a user who continues to work must not be required to log in, whatever happens to responses,
/// whereas an authenticator that was stolen must be of no use soon after the browser has moved on, and using it after that must end all sessions of the user.
///
/// The tests apply equally to password sessions and to SSO sessions, and are executed for both.
/// In the test configuration, sessions of trusted devices last for three days and those of untrusted devices for five minutes, and the session cache keeps sessions for two minutes.
///
public class UserSessionReplacementTestCase extends AbstractDaoTestCase {

    private static final String START = "2015-04-23 13:00:00";
    /// In minutes.
    private static final int HOUR = 60, DAY = 24 * HOUR;

    private final UserSessionDao coSession = (UserSessionDao) co$(UserSession.class);
    private final UniversalConstantsForTesting constants = (UniversalConstantsForTesting) getInstance(IUniversalConstants.class);
    private final TickerForSessionCache cacheTicker = (TickerForSessionCache) getInstance(Ticker.class);

    @Before
    public void startUp() {
        getInstance(IUserProvider.class).setUsername(UNIT_TEST_USER, co(User.class));
        ((SsoSessionControllerForTesting) getInstance(ISsoSessionController.class)).reset();
    }

    // ------------------------------------------------------------ The successor was not used

    /// A long-running request is made, and the user continues in another tab, which has only the replaced authenticator until the response arrives.
    ///
    @Test
    public void replaced_authenticator_is_accepted_for_the_duration_of_its_session_while_its_successor_is_not_used() {
        forPasswordAndSsoSessions(sid -> {
            final String replaced = login(sid);
            passMinutes(3);
            assertNotEquals(replaced, request(replaced));

            for (final int minutes : List.of(4, 6, 10, HOUR, DAY, DAY)) {
                passMinutes(minutes);
                assertNotEquals(replaced, request(replaced));
            }
        });
    }

    /// Requests with the successor that are answered from the cache do not matter, as the previous authenticator is replaced only by those that are not.
    ///
    @Test
    public void replaced_authenticator_is_accepted_after_the_successor_was_used_only_while_cached() {
        forPasswordAndSsoSessions(sid -> {
            final String replaced = login(sid);
            passMinutes(3);
            final String successor = request(replaced);
            assertEquals(successor, request(successor));

            passMinutes(HOUR);
            request(replaced);
        });
    }

    /// The authenticator of a session of an untrusted device that is about to expire is accepted for 5 more minutes since it was replaced.
    ///
    @Test
    public void authenticator_of_an_untrusted_device_is_accepted_for_five_minutes_since_it_was_replaced() {
        final String replaced = login(false, null);
        passMinutes(4);
        request(replaced);

        passMinutes(4);
        request(replaced);

        passMinutes(6);
        assertRejected(replaced);
    }

    @Test
    public void every_successor_of_the_same_authenticator_is_accepted_after_any_of_them_was_used() {
        forPasswordAndSsoSessions(sid -> {
            final String replaced = login(sid);
            passMinutes(3);
            final List<String> successors = new ArrayList<>();
            for (int i = 0; i < 3; i++) {
                successors.add(request(replaced));
                // The next request does not find the session of this one, e.g., because another node processes it.
                coSession.getCache().invalidateAll();
            }
            assertThat(successors).doesNotHaveDuplicates().doesNotContain(replaced);

            request(successors.get(1));
            passMinutes(DAY);

            successors.forEach(this::request);
        });
    }

    // ------------------------------------------------------------ The successor was used

    /// The browser has received the new authenticator, so the replaced one is accepted only for requests that were made earlier.
    ///
    @Test
    public void replaced_authenticator_is_accepted_for_five_minutes_since_its_successor_was_used() {
        forPasswordAndSsoSessions(sid -> {
            final String replaced = login(sid);
            passMinutes(HOUR);
            final String successor = request(replaced);
            passMinutes(HOUR);
            final String current = request(successor);

            passMinutes(4);
            request(replaced);
            // The successor is itself replaced, but its own successor has not been used.
            request(successor);

            passMinutes(2);
            request(successor);
            request(current);
            assertRejected(replaced);
        });
    }

    @Test
    public void replaced_authenticator_is_not_prolonged_by_using_it_or_its_successor_again() {
        forPasswordAndSsoSessions(sid -> {
            final String replaced = login(sid);
            passMinutes(3);
            final String successor = request(replaced);
            passMinutes(3);
            request(successor);

            for (int i = 0; i < 2; i++) {
                passMinutes(2);
                coSession.getCache().invalidateAll();
                request(replaced);
                request(successor);
            }

            passMinutes(2);
            assertRejected(replaced);
        });
    }

    /// Using the successor does not give more time to a replaced authenticator that is about to expire.
    ///
    @Test
    public void replaced_authenticator_is_not_prolonged_if_it_expires_before_the_five_minutes_pass() {
        final String replaced = login(false, null);
        passMinutes(4);
        final String successor = request(replaced);
        passMinutes(4);
        final String current = request(successor);

        passMinutes(2);
        request(current);
        assertRejected(replaced);
    }

    /// The browser has a later authenticator, so requests that it made with the replaced one do not need another.
    /// Otherwise, whoever has stolen the replaced one could obtain a session of their own.
    ///
    @Test
    public void replaced_authenticator_is_not_replaced_again_after_its_successor_was_used() {
        forPasswordAndSsoSessions(sid -> {
            final String replaced = login(sid);
            passMinutes(HOUR);
            final String successor = request(replaced);
            passMinutes(HOUR);
            request(successor);
            final int count = countSessions(user());

            for (int i = 0; i < 4; i++) {
                passMinutes(1);
                coSession.getCache().invalidateAll();
                assertEquals(replaced, request(replaced));
            }
            assertEquals(count, countSessions(user()));
            assertThat(coSession.getCache().asMap()).doesNotContainKey(replaced);
        });
    }

    /// An SSO session is refreshed for the later authenticators.
    ///
    @Test
    public void sso_session_is_not_refreshed_for_a_replaced_authenticator_after_its_successor_was_used() {
        final var controller = (SsoSessionControllerForTesting) getInstance(ISsoSessionController.class);
        final String replaced = login("5daf08eb-9dcd-4baa-91e3-51d3daed5ba5");
        passMinutes(HOUR);
        final String successor = request(replaced);
        passMinutes(HOUR);
        request(successor);
        controller.reset();

        coSession.getCache().invalidateAll();
        request(replaced);
        assertThat(controller.refreshedSids()).isEmpty();
        request(successor);
        assertThat(controller.refreshedSids()).hasSize(1);
    }

    // ------------------------------------------------------------ A stolen authenticator is used

    /// The user continues to work after an authenticator was stolen, and the adversary uses it later.
    ///
    @Test
    public void stolen_authenticator_that_is_used_after_the_browser_has_moved_on_ends_all_sessions_of_the_user() {
        final User otherUser = co(User.class).findByKey("USER1");
        forPasswordAndSsoSessions(sid -> {
            final String otherUsersSession = authenticatorOf(coSession.newSession(otherUser, true, null));
            final String trustedDevice = login("7a1c08eb-9dcd-4baa-91e3-51d3daed5ba5");
            final String stolen = login(sid);
            passMinutes(HOUR);
            final String successor = request(stolen);
            passMinutes(HOUR);
            final String current = request(successor);
            passMinutes(HOUR);
            final String untrustedDevice = login(false, null);
            // All sessions are valid.
            final String inCache = request(current);

            assertRejected(stolen);

            assertEquals(0, countSessions(user()));
            List.of(successor, current, inCache, trustedDevice, untrustedDevice).forEach(this::assertRejected);
            assertTrue(coSession.currentSession(otherUser, otherUsersSession, false, false).isPresent());
        });
    }

    /// The adversary uses the stolen authenticator before the user, and continues to work, while the user is away.
    /// The user returns with the authenticator that was replaced for the adversary.
    ///
    @Test
    public void user_who_returns_after_the_stolen_authenticator_was_used_ends_the_session_of_the_adversary() {
        forPasswordAndSsoSessions(sid -> {
            final String stolen = login(sid);
            passMinutes(HOUR);
            String adversary = request(stolen);
            for (int i = 0; i < 5; i++) {
                passMinutes(10);
                adversary = request(adversary);
            }

            assertRejected(stolen);
            assertRejected(adversary);

            final String user = login(sid);
            passMinutes(HOUR);
            assertRejected(adversary);
            request(user);
        });
    }

    /// The user has worked for an hour, and any of the authenticators may have been stolen.
    ///
    @Test
    public void authenticator_that_was_stolen_at_any_time_is_recognised_except_for_the_last_two() {
        forPasswordAndSsoSessions(sid -> {
            for (final int index : List.of(0, 1, 10, 17, 18)) {
                final List<String> authenticators = new ArrayList<>(List.of(login(sid)));
                for (int i = 0; i < 20; i++) {
                    passMinutes(3);
                    authenticators.add(request(authenticators.getLast()));
                }
                assertThat(authenticators).doesNotHaveDuplicates().hasSize(21);
                passMinutes(6);

                // The browser may not have received the last one, in which case it continues with the previous one.
                request(authenticators.get(19));
                request(authenticators.get(20));

                assertRejected(authenticators.get(index));
                assertEquals(0, countSessions(user()));
                assertRejected(authenticators.get(19));
                assertRejected(authenticators.get(20));
            }
        });
    }

    /// The adversary uses the stolen authenticator within the few minutes in which it is still accepted, and gets nothing that is of use after that.
    ///
    @Test
    public void stolen_authenticator_that_is_used_soon_after_the_browser_has_moved_on_is_of_use_only_for_five_minutes() {
        forPasswordAndSsoSessions(sid -> {
            final String stolen = login(sid);
            passMinutes(HOUR);
            final String successor = request(stolen);
            passMinutes(HOUR);
            request(successor);

            passMinutes(4);
            assertEquals(stolen, request(stolen));

            passMinutes(2);
            assertRejected(stolen);
            assertEquals(0, countSessions(user()));
        });
    }

    /// Theft is recognised for all kinds of requests: those for which a missing session is treated as theft and those for which it is not, and requests for server-sent events.
    ///
    @Test
    public void stolen_authenticator_is_recognised_for_all_kinds_of_requests() {
        for (final boolean shouldConsiderTheftScenario : new boolean[] {true, false}) {
            for (final boolean skipRegeneration : new boolean[] {true, false}) {
                forPasswordAndSsoSessions(sid -> {
                    final String stolen = login(sid);
                    passMinutes(HOUR);
                    final String successor = request(stolen);
                    passMinutes(HOUR);
                    request(successor);
                    passMinutes(HOUR);

                    assertEquals(Optional.empty(), coSession.currentSession(user(), stolen, shouldConsiderTheftScenario, skipRegeneration));
                    assertEquals(0, countSessions(user()));
                });
            }
        }
    }

    /// Expired sessions are cleared with every login and logout, and may be cleared for all users at any time.
    ///
    @Test
    public void stolen_authenticator_is_recognised_after_expired_sessions_were_cleared() {
        final List<Runnable> clearing = List.of(() -> coSession.clearExpired(user()), () -> coSession.clearExpired());
        clearing.forEach(clearExpired -> forPasswordAndSsoSessions(sid -> {
            final String stolen = login(sid);
            passMinutes(HOUR);
            final String successor = request(stolen);
            passMinutes(HOUR);
            request(successor);

            // Three days have not passed since the stolen authenticator was issued.
            passMinutes(3 * DAY - 2 * HOUR - 1);
            clearExpired.run();

            assertRejected(stolen);
            assertEquals(0, countSessions(user()));
        }));
    }

    /// Records of replaced sessions do not accumulate: a browser keeps an authenticator for no longer than the duration of its session.
    ///
    @Test
    public void replaced_sessions_are_cleared_once_their_original_duration_is_over() {
        final List<Runnable> clearing = List.of(() -> coSession.clearExpired(user()), () -> coSession.clearExpired());
        clearing.forEach(clearExpired -> forPasswordAndSsoSessions(sid -> {
            final String first = login(sid);
            passMinutes(HOUR);
            final String second = request(first);
            passMinutes(HOUR);
            final String third = request(second);
            assertEquals(3, countSessions(user()));

            passMinutes(3 * DAY - 2 * HOUR + 1);
            clearExpired.run();
            assertEquals(2, countSessions(user()));
            request(second);
            request(third);
        }));
    }

    /// The original duration of a session of an untrusted device is over by the time that it expires.
    ///
    @Test
    public void replaced_sessions_of_untrusted_devices_are_cleared_once_they_have_expired() {
        final String replaced = login(false, null);
        passMinutes(4);
        final String successor = request(replaced);
        passMinutes(4);
        final String current = request(successor);
        assertEquals(3, countSessions(user()));

        passMinutes(4);
        coSession.clearExpired(user());

        assertEquals(2, countSessions(user()));
        request(current);
    }

    /// The adversary and the user make requests at the same time.
    ///
    @Test
    public void stolen_authenticator_that_is_used_at_the_same_time_as_the_current_one_ends_all_sessions_of_the_user() {
        forPasswordAndSsoSessions(sid -> {
            final User user = user();
            for (int i = 0; i < 5; i++) {
                final String stolen = login(sid);
                passMinutes(3);
                final String successor = request(stolen);
                passMinutes(3);
                final String current = request(successor);
                passMinutes(6);

                final var responses = requestConcurrently(user, List.of(stolen, current, stolen, current, stolen, current));

                assertThat(List.of(responses.get(0), responses.get(2), responses.get(4))).containsOnly(Optional.empty());
                // The user may have been served before the theft was recognised, but cannot continue without logging in.
                passMinutes(3);
                assertRejected(current);
                responses.stream().flatMap(Optional::stream).map(UserSessionReplacementTestCase::authenticatorOf).forEach(this::assertRejected);
            }
        });
    }

    // ------------------------------------------------------------ False alarms

    /// The sessions were ended because of the stolen authenticator, and the user has logged in since.
    /// The adversary cannot end the new session by using the stolen authenticator again, and neither can other devices of the user, which still have authenticators of the ended sessions.
    ///
    @Test
    public void sessions_that_are_started_after_a_theft_was_recognised_are_not_affected_by_earlier_authenticators() {
        forPasswordAndSsoSessions(sid -> {
            final String otherDevice = login(sid);
            final String stolen = login(sid);
            passMinutes(HOUR);
            final String successor = request(stolen);
            passMinutes(HOUR);
            final String current = request(successor);
            passMinutes(HOUR);
            assertRejected(stolen);

            final String afterwards = login(sid);
            passMinutes(3);
            List.of(stolen, successor, current, otherDevice).forEach(this::assertRejected);
            request(afterwards);
        });
    }

    /// A user did not work for longer than the duration of the session, and so has to log in, but only on that device.
    ///
    @Test
    public void session_that_has_expired_because_it_was_not_used_ends_no_other_session() {
        final String unused = login(null);
        final String unusedUntrusted = login(false, null);
        passMinutes(2 * DAY);
        final String otherDevice = login(null);
        assertRejected(unusedUntrusted);
        passMinutes(DAY + 1);

        assertRejected(unused);

        request(otherDevice);
    }

    /// The same as [#session_that_has_expired_because_it_was_not_used_ends_no_other_session], but the session was replaced, and the response with the new authenticator was lost.
    ///
    @Test
    public void replaced_session_whose_successor_was_not_used_ends_no_other_session_once_it_has_expired() {
        final String replaced = login(null);
        passMinutes(HOUR);
        request(replaced);
        passMinutes(2 * DAY);
        final String otherDevice = login(null);
        passMinutes(DAY);

        assertRejected(replaced);

        request(otherDevice);
    }

    /// A request was on its way for almost five minutes, while the user continued in another tab.
    ///
    @Test
    public void request_that_arrives_after_the_browser_has_moved_on_ends_no_session() {
        forPasswordAndSsoSessions(sid -> {
            final String otherDevice = login(sid);
            final String presentedLate = login(sid);
            passMinutes(HOUR);
            final String successor = request(presentedLate);
            passMinutes(HOUR);
            final String current = request(successor);

            passMinutes(4);
            request(presentedLate);

            passMinutes(HOUR);
            request(current);
            request(otherDevice);
        });
    }

    /// The authenticator is what identifies the request, so it is not changed by what happened to the session.
    ///
    @Test
    public void session_that_is_found_by_a_replaced_authenticator_carries_that_authenticator() {
        forPasswordAndSsoSessions(sid -> {
            final String replaced = login(sid);
            passMinutes(3);
            final String successor = request(replaced);
            passMinutes(3);
            request(successor);

            assertEquals(replaced, authenticatorOf(coSession.currentSession(user(), replaced, false, true).orElseThrow()));
        });
    }

    /// The new authenticator has just arrived, so some requests are made with it, and others with the replaced one, all at the same time.
    ///
    @Test
    public void concurrent_requests_with_the_replaced_authenticator_and_its_successor_are_all_accepted() {
        forPasswordAndSsoSessions(sid -> {
            final User user = user();
            for (int i = 0; i < 5; i++) {
                final String replaced = login(sid);
                passMinutes(3);
                final String successor = request(replaced);
                passMinutes(3);

                assertThat(requestConcurrently(user, List.of(replaced, successor, replaced, successor, replaced, successor))).allMatch(Optional::isPresent);

                passMinutes(6);
                request(successor);
                assertRejected(replaced);
            }
        });
    }

    // ------------------------------------------------------------ Logout

    /// The replaced authenticator would otherwise be accepted for the rest of its duration, as nobody is going to use its successor.
    ///
    @Test
    public void clearing_a_session_ends_the_one_that_was_replaced_with_it() {
        forPasswordAndSsoSessions(sid -> {
            final String otherDevice = login(sid);
            final String replaced = login(sid);
            passMinutes(3);
            final String successor = request(replaced);

            coSession.clearSession(coSession.currentSession(user(), successor, false, false).orElseThrow());

            assertRejected(replaced);
            assertRejected(successor);
            request(otherDevice);
        });
    }

    /// The same as [#clearing_a_session_ends_the_one_that_was_replaced_with_it], but the session is replaced once more by the logout request, as it is not in the cache.
    ///
    @Test
    public void clearing_a_session_that_was_replaced_by_the_same_request_ends_all_previous_ones() {
        forPasswordAndSsoSessions(sid -> {
            final String replaced = login(sid);
            passMinutes(3);
            final String successor = request(replaced);
            passMinutes(3);

            final UserSession current = coSession.currentSession(user(), successor, false, false).orElseThrow();
            assertNotEquals(successor, authenticatorOf(current));
            coSession.clearSession(current);

            assertRejected(successor);
            assertRejected(authenticatorOf(current));
            passMinutes(6);
            assertRejected(replaced);
        });
    }

    /// The cache may evict the entries of a session at different times.
    ///
    @Test
    public void clearing_a_session_removes_the_one_that_was_replaced_with_it_from_cache() {
        forPasswordAndSsoSessions(sid -> {
            final String first = login(sid);
            passMinutes(3);
            final String replaced = request(first);
            coSession.getCache().invalidate(replaced);
            final String current = request(replaced);
            assertEquals("Invalid initial conditions: the replaced session should be cached.", replaced, authenticatorOf(coSession.getCache().getIfPresent(first)));

            coSession.clearSession(coSession.currentSession(user(), current, false, false).orElseThrow());

            assertEquals(0, coSession.getCache().size());
        });
    }

    // ------------------------------------------------------------ Which authenticators are still current

    @Test
    public void authenticator_of_a_new_session_is_current_until_that_session_is_cleared_or_expires() {
        forPasswordAndSsoSessions(sid -> {
            final String cleared = login(sid);
            assertTrue(coSession.isCurrent(cleared));
            coSession.clearSession(coSession.currentSession(user(), cleared, false, false).orElseThrow());
            assertFalse(coSession.isCurrent(cleared));

            final String expired = login(sid);
            passMinutes(3 * DAY - 1);
            assertTrue(coSession.isCurrent(expired));
            passMinutes(2);
            assertFalse(coSession.isCurrent(expired));
        });
    }

    /// A new session did not replace another one, so only its own record tells that the browser has moved on.
    ///
    @Test
    public void authenticator_of_a_new_session_is_not_current_after_its_successor_was_used() {
        forPasswordAndSsoSessions(sid -> {
            final String replaced = login(sid);
            passMinutes(3);
            final String successor = request(replaced);
            assertTrue(coSession.isCurrent(replaced));

            passMinutes(3);
            request(successor);
            assertFalse(coSession.isCurrent(replaced));
        });
    }

    @Test
    public void successor_is_current_until_the_browser_moves_on() {
        forPasswordAndSsoSessions(sid -> {
            final String replaced = login(sid);
            passMinutes(3);
            final String successor = request(replaced);
            assertTrue(coSession.isCurrent(successor));
            // Used by a request that is answered from the cache.
            request(successor);
            assertTrue(coSession.isCurrent(successor));

            // The browser receives a later authenticator with the response to this request.
            passMinutes(3);
            final String later = request(successor);
            assertFalse(coSession.isCurrent(successor));
            assertTrue(coSession.isCurrent(later));
        });
    }

    /// The browser received another successor of the same authenticator, and has used it.
    ///
    @Test
    public void successor_is_not_current_after_another_one_of_the_same_authenticator_was_used() {
        forPasswordAndSsoSessions(sid -> {
            final String replaced = login(sid);
            passMinutes(3);
            final String late = request(replaced);
            passMinutes(3);
            final String received = request(replaced);
            assertTrue(coSession.isCurrent(late));
            assertTrue(coSession.isCurrent(received));

            passMinutes(3);
            request(received);

            assertFalse(coSession.isCurrent(late));
        });
    }

    /// The user has logged out with another successor of the same authenticator.
    ///
    @Test
    public void successor_is_not_current_after_the_replaced_session_was_cleared() {
        forPasswordAndSsoSessions(sid -> {
            final String replaced = login(sid);
            passMinutes(3);
            final String late = request(replaced);
            passMinutes(3);
            coSession.clearSession(coSession.currentSession(user(), replaced, false, false).orElseThrow());

            assertFalse(coSession.isCurrent(late));
        });
    }

    /// The replaced session has expired, but not because of its successor, which the browser still needs.
    ///
    @Test
    public void successor_is_current_after_the_replaced_session_has_expired() {
        forPasswordAndSsoSessions(sid -> {
            final String replaced = login(sid);
            passMinutes(3 * DAY - 1);
            final String successor = request(replaced);
            passMinutes(10);

            assertTrue(coSession.isCurrent(successor));
            request(successor);
        });
    }

    // ------------------------------------------------------------ A browser

    /// A browser with several tabs, whose requests overlap in any order.
    /// It has one authenticator, which is replaced by the responses as they arrive, provided that the web resource guard sends the authenticator with them.
    ///
    private final class Browser {
        private String authenticator;
        /// Authenticators of the requests that are on their way, with the number of minutes since they were sent.
        private final List<SentRequest> sent = new ArrayList<>();
        private final List<PendingRequest> pending = new ArrayList<>();

        Browser(final String authenticator) {
            this.authenticator = authenticator;
        }

        /// Makes a request that arrives at once.
        ///
        void startRequest() {
            pending.add(new PendingRequest(authenticator, request(authenticator)));
        }

        /// Makes a request that arrives later (see [#arriveBefore(int)]).
        ///
        void sendRequest() {
            sent.add(new SentRequest(authenticator, 0));
        }

        /// Requests that would otherwise be on their way for longer than 4 minutes arrive before the specified number of minutes passes.
        ///
        void arriveBefore(final int minutes) {
            final var requests = List.copyOf(sent);
            sent.clear();
            for (final var sentRequest : requests) {
                if (sentRequest.minutes + minutes > 4) {
                    pending.add(new PendingRequest(sentRequest.presented, request(sentRequest.presented)));
                } else {
                    sent.add(new SentRequest(sentRequest.presented, sentRequest.minutes + minutes));
                }
            }
        }

        void receiveResponse(final int index) {
            final var request = pending.remove(index);
            if (!request.returned.equals(request.presented) && coSession.isCurrent(request.returned)) {
                authenticator = request.returned;
            }
        }

        void loseResponse(final int index) {
            pending.remove(index);
        }
    }

    private record SentRequest(String presented, int minutes) {}

    private record PendingRequest(String presented, String returned) {}

    /// A long-running request is made, and the user works in another tab for an hour, takes a break, and continues.
    ///
    @Test
    public void user_who_works_in_another_tab_during_a_long_running_request_does_not_have_to_log_in() {
        forPasswordAndSsoSessions(sid -> {
            final var browser = new Browser(login(sid));
            passMinutes(3);
            browser.startRequest();

            for (int i = 0; i < 6; i++) {
                passMinutes(10);
                browser.startRequest();
                browser.receiveResponse(1);
            }
            final String beforeLateResponse = browser.authenticator;
            browser.receiveResponse(0);
            assertEquals(beforeLateResponse, browser.authenticator);

            passMinutes(DAY);
            browser.startRequest();
        });
    }

    /// A user works on two devices, and logs in and out on others.
    /// Requests of different duration overlap at random, some are on their way for a few minutes, some responses are lost, and some requests do not find their session in the cache, as if processed by another node.
    /// The user takes breaks, which together with the time without a response are shorter than the duration of a session, and so never has to log in.
    /// This also means that no authenticator is mistaken for a stolen one, as that would end all sessions.
    ///
    @Test
    public void user_who_continues_to_work_never_has_to_log_in() {
        forPasswordAndSsoSessions(sid -> {
            for (int seed = 0; seed < 10; seed++) {
                final var random = new Random(seed);
                final var browsers = List.of(new Browser(login(sid)), new Browser(login("7a1c08eb-9dcd-4baa-91e3-51d3daed5ba5")));
                for (int step = 0; step < 150; step++) {
                    final var browser = browsers.get(random.nextInt(browsers.size()));
                    try {
                        if (random.nextInt(4) == 0) {
                            coSession.getCache().invalidateAll();
                        }
                        switch (random.nextInt(12)) {
                            case 0, 1, 2 -> browser.startRequest();
                            case 3 -> browser.sendRequest();
                            case 4, 5, 6 -> {
                                if (!browser.pending.isEmpty()) {
                                    browser.receiveResponse(random.nextInt(browser.pending.size()));
                                }
                            }
                            case 7 -> {
                                if (!browser.pending.isEmpty() && random.nextInt(3) == 0) {
                                    browser.loseResponse(random.nextInt(browser.pending.size()));
                                }
                            }
                            case 8 -> {
                                coSession.clearExpired(user());
                                final String otherDevice = login(random.nextBoolean(), null);
                                if (random.nextBoolean()) {
                                    coSession.clearSession(coSession.currentSession(user(), otherDevice, false, false).orElseThrow());
                                    coSession.clearExpired(user());
                                }
                            }
                            default -> {
                                final int minutes = random.nextInt(8) == 0 ? random.nextInt(5 * HOUR) : random.nextInt(8);
                                // A request arrives within a few minutes.
                                browsers.forEach(b -> b.arriveBefore(minutes));
                                passMinutes(minutes);
                            }
                        }
                    } catch (final AssertionError ex) {
                        throw new AssertionError("Seed %s, step %s, %s sessions.".formatted(seed, step, sid == null ? "password" : "SSO"), ex);
                    }
                }
            }
        });
    }

    // ------------------------------------------------------------ Utilities

    /// Executes `test` for password sessions, for which its argument is `null`, and for SSO sessions, for which it is a session identifier.
    ///
    private void forPasswordAndSsoSessions(final Consumer<String> test) {
        for (final String sid : new String[] {null, "5daf08eb-9dcd-4baa-91e3-51d3daed5ba5"}) {
            coSession.clearAll();
            constants.setNow(dateTime(START));
            cacheTicker.setStartTime(dateTime(START));
            try {
                test.accept(sid);
            } catch (final AssertionError ex) {
                throw new AssertionError("For %s sessions: %s".formatted(sid == null ? "password" : "SSO", ex.getMessage()), ex);
            }
        }
    }

    private User user() {
        return getInstance(IUserProvider.class).getUser();
    }

    /// Moves the clock forward and evicts the sessions that have been cached for longer than the cache keeps them.
    ///
    private void passMinutes(final int minutes) {
        constants.setNow(constants.now().plusMinutes(minutes));
        coSession.getCache().cleanUp();
    }

    private String login(final String sid) {
        return login(true, sid);
    }

    private String login(final boolean isDeviceTrusted, final String sid) {
        return authenticatorOf(coSession.newSession(user(), isDeviceTrusted, sid));
    }

    /// Makes a request with `authenticator`, as the web resource guard does, and returns the authenticator of its session.
    /// Fails if the request is rejected.
    ///
    private String request(final String authenticator) {
        return authenticatorOf(coSession.currentSession(user(), authenticator, false, false)
                                       .orElseThrow(() -> new AssertionError("The request should have been accepted.")));
    }

    /// Makes requests with `authenticators` of `user` at the same time, each on its own thread, as the web server does.
    ///
    private List<Optional<UserSession>> requestConcurrently(final User user, final List<String> authenticators) {
        final var allRequestsReady = new CyclicBarrier(authenticators.size());
        try (final var executor = Executors.newFixedThreadPool(authenticators.size())) {
            final var requests = authenticators.stream().map(authenticator -> executor.submit(() -> {
                final var userProvider = getInstance(IUserProvider.class);
                userProvider.setUser(user);
                try {
                    final UserSessionDao co = (UserSessionDao) getInstance(IUserSession.class);
                    allRequestsReady.await(30, SECONDS);
                    return co.currentSession(user, authenticator, false, false);
                } finally {
                    userProvider.clearUser();
                }
            })).toList();
            final List<Optional<UserSession>> sessions = new ArrayList<>();
            for (final var request : requests) {
                sessions.add(request.get(60, SECONDS));
            }
            return sessions;
        } catch (final Exception ex) {
            throw new AssertionError("Concurrent requests did not complete.", ex);
        }
    }

    private int countSessions(final User user) {
        return coSession.count(select(UserSession.class).where().prop(UserSession.USER).eq().val(user).model());
    }

    private void assertRejected(final String authenticator) {
        assertEquals("The request should have been rejected.", Optional.empty(), coSession.currentSession(user(), authenticator, false, false));
    }

    private static String authenticatorOf(final UserSession session) {
        return session.getAuthenticator().map(Authenticator::toString).orElseThrow();
    }

    @Override
    protected void populateDomain() {
        super.populateDomain();
        save(new_(TgPerson.class, "Person 1").setUser(co$(User.class).save(new_(User.class, "USER1").setBase(true).setEmail("USER1@unit-test.software").setActive(true))));
    }

}
