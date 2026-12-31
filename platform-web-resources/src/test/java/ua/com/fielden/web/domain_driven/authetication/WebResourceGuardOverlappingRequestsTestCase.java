package ua.com.fielden.web.domain_driven.authetication;

import com.google.inject.Injector;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.restlet.Context;
import org.restlet.Request;
import org.restlet.Response;
import org.restlet.Restlet;
import org.restlet.data.CacheDirective;
import org.restlet.data.CookieSetting;
import org.restlet.data.Method;
import ua.com.fielden.platform.security.session.Authenticator;
import ua.com.fielden.platform.security.session.UserSession;
import ua.com.fielden.platform.security.session.UserSessionDao;
import ua.com.fielden.platform.security.user.IUserProvider;
import ua.com.fielden.platform.security.user.User;
import ua.com.fielden.platform.test.ioc.UniversalConstantsForTesting;
import ua.com.fielden.platform.utils.IUniversalConstants;
import ua.com.fielden.platform.web.resources.test.AbstractWebResourceWithDaoTestCase;
import ua.com.fielden.platform.web.resources.webui.LoginResource;
import ua.com.fielden.platform.web.security.AbstractWebResourceGuard;

import java.lang.reflect.Proxy;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

import static org.junit.Assert.*;
import static ua.com.fielden.platform.web.security.AbstractWebResourceGuard.AUTHENTICATOR_COOKIE_NAME;
import static ua.com.fielden.platform.web.security.AbstractWebResourceGuard.assignAuthenticatingCookie;

/// Tests of the authenticating cookies that [AbstractWebResourceGuard] sends with responses, for a browser that makes other requests while a long-running one is processed.
///
/// The response to a long-running request arrives late, and its cookie must not take the browser back to a session that is about to end or has ended.
/// The user must be able to continue working, regardless of whether responses arrive.
///
/// The tests are executed for password sessions and for SSO sessions.
/// Sessions of trusted devices last for three days, and those of untrusted devices for five minutes.
///
public class WebResourceGuardOverlappingRequestsTestCase extends AbstractWebResourceWithDaoTestCase {

    private static final String DOMAIN = "tgdev.com", PATH = "/";
    /// In minutes.
    private static final int HOUR = 60, DAY = 24 * HOUR;

    private final UserSessionDao coSession = co$(UserSession.class);
    private final UniversalConstantsForTesting constants = (UniversalConstantsForTesting) getInstance(IUniversalConstants.class);
    private final Browser browser = new Browser();

    @Before
    @After
    public void clearCache() {
        coSession.getCache().invalidateAll();
    }

    @Test
    public void user_can_continue_in_another_tab_while_a_long_running_request_is_processed() {
        forPasswordAndSsoSessions(sid -> {
            browser.login(sid);
            passMinutes(HOUR);

            browser.request(() -> {
                // The browser has not received the new cookie yet.
                final String beforeResponse = browser.cookie;
                passMinutes(10);
                browser.request();
                assertNotEquals(beforeResponse, browser.cookie);
                passMinutes(10);
                browser.request();
            });

            passMinutes(DAY);
            browser.request();
        });
    }

    /// The new cookie, which was to be sent with the response to the long-running request, is outdated by the time that the request is processed.
    ///
    @Test
    public void late_response_does_not_replace_the_cookie_that_the_browser_received_since() {
        forPasswordAndSsoSessions(sid -> {
            browser.login(sid);
            passMinutes(HOUR);

            final String[] latest = {null};
            final Response lateResponse = browser.request(() -> {
                // The first of these requests finds the new session of the long-running request in the cache, and returns its cookie.
                for (int i = 0; i < 5; i++) {
                    browser.request();
                    passMinutes(3);
                }
                latest[0] = browser.cookie;
            });

            assertTrue(lateResponse.getCookieSettings().isEmpty());
            assertEquals(latest[0], browser.cookie);
            // The user takes a break that is longer than a replaced session is accepted for.
            passMinutes(HOUR);
            browser.request();
        });
    }

    /// The same as [#late_response_does_not_replace_the_cookie_that_the_browser_received_since], but the long-running request had the latest cookie when it was made.
    ///
    @Test
    public void late_response_does_not_return_the_cookie_that_the_browser_had() {
        forPasswordAndSsoSessions(sid -> {
            browser.login(sid);

            final String[] latest = {null};
            final Response lateResponse = browser.request(() -> {
                for (int i = 0; i < 5; i++) {
                    passMinutes(3);
                    browser.request();
                }
                latest[0] = browser.cookie;
            });

            assertTrue(lateResponse.getCookieSettings().isEmpty());
            assertEquals(latest[0], browser.cookie);
            passMinutes(HOUR);
            browser.request();
        });
    }

    @Test
    public void user_can_continue_if_the_response_to_a_long_running_request_was_not_received() {
        forPasswordAndSsoSessions(sid -> {
            browser.login(sid);
            passMinutes(HOUR);

            final String beforeRequest = browser.cookie;
            browser.request(() -> passMinutes(20));
            // The connection was lost.
            browser.cookie = beforeRequest;

            passMinutes(DAY);
            browser.request();
        });
    }

    /// Nothing else is done while the request is processed, so the browser needs the new cookie.
    ///
    @Test
    public void response_to_a_long_running_request_carries_the_new_cookie_if_the_browser_has_no_later_one() {
        forPasswordAndSsoSessions(sid -> {
            browser.login(sid);
            passMinutes(HOUR);

            final String beforeRequest = browser.cookie;
            browser.request(() -> passMinutes(20));

            assertNotEquals(beforeRequest, browser.cookie);
            passMinutes(DAY);
            browser.request();
        });
    }

    @Test
    public void late_response_does_not_replace_the_cookie_of_a_new_login() {
        forPasswordAndSsoSessions(sid -> {
            browser.login(sid);
            passMinutes(HOUR);

            final String[] newLogin = {null};
            browser.request(() -> {
                passMinutes(1);
                browser.request();
                browser.logout();
                browser.login(null);
                newLogin[0] = browser.cookie;
            });

            assertEquals(newLogin[0], browser.cookie);
            browser.request();
        });
    }

    @Test
    public void late_response_does_not_bring_back_a_cookie_after_logout() {
        forPasswordAndSsoSessions(sid -> {
            browser.login(sid);
            passMinutes(HOUR);

            browser.request(() -> {
                // The browser has not received the new cookie yet, and logs out with the previous one.
                passMinutes(10);
                browser.logout();
            });

            assertNull(browser.cookie);
        });
    }

    /// The session of an untrusted device ends while the request is processed, so its cookie is of no use.
    ///
    @Test
    public void late_response_does_not_carry_the_cookie_of_a_session_that_has_expired() {
        startAt("2015-04-23 13:00:00");
        browser.cookie = authenticatorOf(coSession.newSession(user(), false, null));
        passMinutes(4);

        final Response lateResponse = browser.request(() -> passMinutes(6));

        assertEquals(200, lateResponse.getStatus().getCode());
        assertTrue(lateResponse.getCookieSettings().isEmpty());
    }

    /// A resource may log the user in, e.g., on behalf of another user.
    ///
    @Test
    public void cookie_of_a_new_session_that_was_assigned_by_a_resource_is_sent() {
        forPasswordAndSsoSessions(sid -> {
            browser.login(sid);
            passMinutes(HOUR);

            final String[] assigned = {null};
            browser.request((request, response) -> {
                passMinutes(10);
                final UserSession session = coSession.newSession(user(), true, null);
                assigned[0] = authenticatorOf(session);
                assignAuthenticatingCookie(user(), constants.serverNow(), session.getAuthenticator().orElseThrow(), DOMAIN, PATH, request, response);
            });

            assertEquals(assigned[0], browser.cookie);
        });
    }

    /// Only the authenticating cookie of the guard is subject to removal.
    ///
    @Test
    public void other_cookies_of_a_late_response_are_sent() {
        browser.login(null);
        passMinutes(HOUR);

        final Response lateResponse = browser.request((request, response) -> {
            for (int i = 0; i < 3; i++) {
                passMinutes(3);
                browser.request();
            }
            response.getCookieSettings().add(new CookieSetting("other", "value"));
        });

        assertEquals(1, lateResponse.getCookieSettings().size());
        assertEquals("value", lateResponse.getCookieSettings().getFirstValue("other"));
    }

    /// The outcome is turned into a response further up the chain, which includes the cookies.
    ///
    @Test
    public void late_response_does_not_replace_the_cookie_if_the_request_failed() {
        browser.login(null);
        passMinutes(HOUR);

        final var request = browser.newRequest("/resource");
        final var response = new Response(request);
        assertThrows(IllegalStateException.class, () -> guard((req, res) -> {
            for (int i = 0; i < 3; i++) {
                browser.request();
                passMinutes(3);
            }
            throw new IllegalStateException("Purposeful failure of a long-running request.");
        }).handle(request, response));

        assertTrue(response.getCookieSettings().isEmpty());
    }

    /// The browser continues with the cookie that it has, which remains valid.
    ///
    @Test
    public void cookie_is_not_sent_if_it_is_unknown_whether_it_is_outdated() {
        browser.login(null);
        passMinutes(HOUR);

        final var processed = new AtomicBoolean();
        final var injector = getInstance(Injector.class);
        final var injectorThatFailsOnceProcessed = (Injector) Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[] {Injector.class}, (proxy, method, args) -> {
            if (processed.get()) {
                throw new IllegalStateException("Purposeful failure after the request was processed.");
            }
            return method.invoke(injector, args);
        });
        final var request = browser.newRequest("/resource");
        final var response = new Response(request);
        guard(injectorThatFailsOnceProcessed, (req, res) -> processed.set(true)).handle(request, response);

        assertTrue(processed.get());
        assertEquals(200, response.getStatus().getCode());
        assertTrue(response.getCookieSettings().isEmpty());
        browser.request();
    }

    /// The request was on its way while another tab received a later cookie, and used it.
    /// It is processed, but its response carries no cookie, as the browser has a later one.
    ///
    @Test
    public void request_that_arrives_with_the_previous_cookie_is_processed_and_does_not_affect_the_browser() {
        forPasswordAndSsoSessions(sid -> {
            browser.login(sid);
            passMinutes(HOUR);
            final var lateRequest = browser.newRequest("/resource");
            browser.request();
            passMinutes(HOUR);
            browser.request();

            passMinutes(4);
            final var processed = new AtomicBoolean();
            final var response = new Response(lateRequest);
            guard((req, res) -> processed.set(true)).handle(lateRequest, response);

            assertTrue(processed.get());
            assertEquals(200, response.getStatus().getCode());
            assertTrue(response.getCookieSettings().isEmpty());
            passMinutes(HOUR);
            browser.request();
        });
    }

    /// The user continues to work after the cookie was stolen, and the adversary uses it later.
    /// This ends the sessions of the user on all devices, and the user can log in again, regardless of what the adversary does.
    ///
    @Test
    public void stolen_cookie_is_rejected_and_ends_all_sessions_of_the_user() {
        forPasswordAndSsoSessions(sid -> {
            final var otherDevice = new Browser();
            otherDevice.login(null);
            browser.login(sid);
            final var adversary = new Browser();
            adversary.cookie = browser.cookie;
            for (int i = 0; i < 3; i++) {
                passMinutes(HOUR);
                browser.request();
            }

            adversary.assertRejected();
            otherDevice.assertRejected();
            browser.assertRejected();

            browser.login(sid);
            adversary.assertRejected();
            passMinutes(HOUR);
            browser.request();
        });
    }

    /// The adversary was the first to use the stolen cookie, and has continued to work while the user was away.
    ///
    @Test
    public void user_who_returns_after_the_stolen_cookie_was_used_ends_the_session_of_the_adversary() {
        forPasswordAndSsoSessions(sid -> {
            browser.login(sid);
            final var adversary = new Browser();
            adversary.cookie = browser.cookie;
            for (int i = 0; i < 3; i++) {
                passMinutes(HOUR);
                adversary.request();
            }

            browser.assertRejected();
            adversary.assertRejected();

            browser.login(sid);
            browser.request();
        });
    }

    /// The user is identified for request filters, whether or not the response carries a new cookie.
    ///
    @Test
    public void user_of_a_request_is_identified_with_and_without_a_new_cookie() {
        browser.login(null);
        final String expected = user().getId().toString();

        final Response withoutCookie = browser.request();
        assertTrue(withoutCookie.getCookieSettings().isEmpty());
        assertEquals(expected, withoutCookie.getRequest().getClientInfo().getUser().getIdentifier());

        passMinutes(HOUR);
        final Response withCookie = browser.request();
        assertEquals(1, withCookie.getCookieSettings().size());
        assertEquals(expected, withCookie.getRequest().getClientInfo().getUser().getIdentifier());
    }

    /// Sessions of untrusted devices last for a few minutes, so correcting the clock may move it past their expiry time, although they have just been used.
    ///
    @Test
    public void user_of_an_untrusted_device_can_continue_if_the_server_clock_is_moved_forward() {
        forPasswordAndSsoSessions(sid -> {
            browser.login(false, sid);
            browser.request();
            final String cookie = browser.cookie;

            moveClockForward(HOUR);
            assertTrue(browser.request().getCookieSettings().isEmpty());
            assertEquals(cookie, browser.cookie);

            // Once the session is no longer cached, it has expired, and only an SSO session can be continued.
            coSession.getCache().invalidateAll();
            if (sid == null) {
                browser.assertRejected();
            }
            else {
                browser.request();
                assertNotEquals(cookie, browser.cookie);
            }
        });
    }

    /// Shared caches tend not to store responses with cookies, but most responses have none.
    ///
    @Test
    public void responses_are_not_to_be_stored_by_shared_caches() {
        browser.login(null);
        final Response withoutCookie = browser.request();
        assertTrue(withoutCookie.getCookieSettings().isEmpty());
        assertEquals(List.of(CacheDirective.privateInfo()), withoutCookie.getCacheDirectives());

        passMinutes(HOUR);
        final Response withCookie = browser.request();
        assertEquals(1, withCookie.getCookieSettings().size());
        assertEquals(List.of(CacheDirective.privateInfo()), withCookie.getCacheDirectives());
    }

    /// The address of a request is chosen by whoever makes it, so it must not affect the session.
    ///
    @Test
    public void session_is_replaced_whatever_the_address_of_a_request_is() {
        for (final var uri : List.of("/resource", "/sse/events", "/resource/sse/events", "/resource?param=/sse/", "/resource?checksum=true")) {
            forPasswordAndSsoSessions(sid -> {
                browser.login(sid);
                passMinutes(HOUR);
                final String cookie = browser.cookie;
                browser.request(uri, (request, response) -> {});
                assertNotEquals("The session should have been replaced for [%s].".formatted(uri), cookie, browser.cookie);

                // Only an SSO session can be continued once it has expired, as it is refreshed.
                if (sid != null) {
                    passMinutes(4 * DAY);
                    browser.request(uri, (request, response) -> {});
                }
            });
        }
    }

    // ------------------------------------------------------------ Utilities

    /// Processes a request.
    ///
    private interface Resource {
        void process(Request request, Response response);
    }

    /// A browser with several tabs, which has one authenticating cookie.
    /// A response is received once its request has been processed, and requests that are made during that time are made by other tabs.
    ///
    private final class Browser {
        private String cookie;

        void login(final String sid) {
            login(true, sid);
        }

        void login(final boolean isDeviceTrusted, final String sid) {
            cookie = authenticatorOf(coSession.newSession(user(), isDeviceTrusted, sid));
        }

        /// Clears the current session, as the logout resource does.
        ///
        void logout() {
            coSession.clearSession(coSession.currentSession(user(), cookie, false, false).orElseThrow());
            cookie = null;
        }

        Response request() {
            return request(() -> {});
        }

        Response request(final Runnable processing) {
            return request((request, response) -> processing.run());
        }

        Response request(final Resource resource) {
            return request("/resource", resource);
        }

        /// Makes a request, and accepts the cookie of the response.
        /// Fails if the request is rejected.
        ///
        Response request(final String uri, final Resource resource) {
            final var request = newRequest(uri);
            final var response = new Response(request);
            guard(resource).handle(request, response);
            assertEquals("The request should have been accepted.", 200, response.getStatus().getCode());
            final var newCookie = response.getCookieSettings().getFirst(AUTHENTICATOR_COOKIE_NAME);
            if (newCookie != null) {
                cookie = newCookie.getValue();
            }
            return response;
        }

        /// Makes a request, which must be rejected with a response that removes the cookie.
        /// The cookie is retained by this browser, as an adversary would do.
        ///
        void assertRejected() {
            final var request = newRequest("/resource");
            final var response = new Response(request);
            guard((req, res) -> fail("The request should not have been processed.")).handle(request, response);
            assertEquals("The request should have been redirected to log in.", LoginResource.BINDING_PATH, response.getLocationRef().getPath());
            assertEquals("", response.getCookieSettings().getFirst(AUTHENTICATOR_COOKIE_NAME).getValue());
            assertEquals(0, response.getCookieSettings().getFirst(AUTHENTICATOR_COOKIE_NAME).getMaxAge());
        }

        Request newRequest(final String uri) {
            final var request = new Request(Method.GET, "https://tgdev.com" + uri);
            request.getCookies().add(AUTHENTICATOR_COOKIE_NAME, cookie);
            return request;
        }
    }

    private AbstractWebResourceGuard guard(final Resource resource) {
        return guard(getInstance(Injector.class), resource);
    }

    private AbstractWebResourceGuard guard(final Injector injector, final Resource resource) {
        final var guard = new AbstractWebResourceGuard(new Context(), DOMAIN, PATH, injector) {
            @Override
            protected User getUser(final String username) {
                return user();
            }
        };
        guard.setNext(new Restlet() {
            @Override
            public void handle(final Request request, final Response response) {
                resource.process(request, response);
            }
        });
        return guard;
    }

    /// Executes `test` for password sessions, for which its argument is `null`, and for SSO sessions, for which it is a session identifier.
    ///
    private void forPasswordAndSsoSessions(final Consumer<String> test) {
        for (final String sid : new String[] {null, "5daf08eb-9dcd-4baa-91e3-51d3daed5ba5"}) {
            startAt("2015-04-23 13:00:00");
            try {
                test.accept(sid);
            } catch (final AssertionError ex) {
                throw new AssertionError("For %s sessions: %s".formatted(sid == null ? "password" : "SSO", ex.getMessage()), ex);
            }
        }
    }

    private void startAt(final String dateTime) {
        coSession.clearAll();
        constants.setNow(dateTime(dateTime));
    }

    /// Moves the clock forward and evicts sessions from the cache, unless too little time has passed for that.
    ///
    private void passMinutes(final int minutes) {
        constants.setNow(constants.now().plusMinutes(minutes));
        if (minutes >= 3) {
            coSession.getCache().invalidateAll();
        }
    }

    /// Moves the server clock forward, as a correction does, i.e., without affecting the cache, as no time has passed.
    ///
    private void moveClockForward(final int minutes) {
        final var cached = Map.copyOf(coSession.getCache().asMap());
        constants.setNow(constants.now().plusMinutes(minutes));
        coSession.getCache().putAll(cached);
    }

    private User user() {
        return getInstance(IUserProvider.class).getUser();
    }

    private static String authenticatorOf(final UserSession session) {
        return session.getAuthenticator().map(Authenticator::toString).orElseThrow();
    }

}
