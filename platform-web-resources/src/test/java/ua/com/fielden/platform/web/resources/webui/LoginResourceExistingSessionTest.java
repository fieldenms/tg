package ua.com.fielden.platform.web.resources.webui;

import com.google.inject.Inject;
import org.junit.Before;
import org.junit.Test;
import org.restlet.Context;
import org.restlet.Request;
import org.restlet.Response;
import org.restlet.data.CookieSetting;
import org.restlet.data.Method;
import ua.com.fielden.platform.security.session.Authenticator;
import ua.com.fielden.platform.security.session.UserSession;
import ua.com.fielden.platform.security.session.UserSessionDao;
import ua.com.fielden.platform.security.user.IUserProvider;
import ua.com.fielden.platform.security.user.User;
import ua.com.fielden.platform.test.ioc.UniversalConstantsForTesting;
import ua.com.fielden.platform.utils.IDates;
import ua.com.fielden.platform.utils.IUniversalConstants;
import ua.com.fielden.platform.web.interfaces.IDeviceProvider;
import ua.com.fielden.platform.web.resources.test.AbstractWebResourceWithDaoTestCase;

import static org.junit.Assert.*;
import static ua.com.fielden.platform.entity.query.fluent.EntityQueryUtils.select;
import static ua.com.fielden.platform.web.security.AbstractWebResourceGuard.AUTHENTICATOR_COOKIE_NAME;

/// Tests of [LoginResource] for a browser that opens the login page with an authenticating cookie.
/// If the cookie is valid, the browser is redirected to the application.
///
/// The response carries a cookie only if the browser needs it, as responses to other requests do (see [ua.com.fielden.platform.web.security.AbstractWebResourceGuard]).
///
public class LoginResourceExistingSessionTest extends AbstractWebResourceWithDaoTestCase {

    @Inject private IDeviceProvider deviceProvider;
    @Inject private IDates dates;
    @Inject private IUserProvider userProvider;

    private final UserSessionDao coSession = co$(UserSession.class);
    private final UniversalConstantsForTesting constants = (UniversalConstantsForTesting) getInstance(IUniversalConstants.class);
    private User user;

    /// The user provider is shared by all tests, and its user is cleared by the login resource.
    ///
    @Before
    public void startUp() {
        userProvider.setUsername(UNIT_TEST_USER, co(User.class));
        user = userProvider.getUser();
        coSession.clearAll();
        constants.setNow(dateTime("2015-04-23 13:00:00"));
    }

    @Test
    public void browser_with_a_current_authenticator_is_redirected_without_a_cookie() {
        final String authenticator = login();

        final Response response = openLoginPage(authenticator);

        assertRedirectedToApplication(response);
        assertTrue(response.getCookieSettings().isEmpty());
    }

    @Test
    public void browser_whose_authenticator_was_replaced_is_redirected_with_a_cookie_that_carries_the_new_one() {
        final String authenticator = login();
        passHour();

        final Response response = openLoginPage(authenticator);

        assertRedirectedToApplication(response);
        final CookieSetting cookie = response.getCookieSettings().getFirst(AUTHENTICATOR_COOKIE_NAME);
        assertNotEquals(authenticator, cookie.getValue());
        assertTrue(cookie.isSecure());
        assertTrue(cookie.isAccessRestricted());
        assertEquals(3 * 24 * 60 * 60, cookie.getMaxAge());
        passHour();
        request(cookie.getValue());
    }

    /// The request was made just before the browser received a later authenticator, and used it.
    /// A cookie with the previous one would take the browser back to it, and make the user appear as an adversary a few minutes later.
    ///
    @Test
    public void browser_that_has_used_a_later_authenticator_is_redirected_without_a_cookie() {
        final String previous = login();
        passHour();
        final String later = request(previous);
        passHour();
        request(later);
        coSession.getCache().invalidateAll();

        final Response response = openLoginPage(previous);

        assertRedirectedToApplication(response);
        assertTrue(response.getCookieSettings().isEmpty());
    }

    /// The same as [#browser_that_has_used_a_later_authenticator_is_redirected_without_a_cookie], but the previous authenticator is still in the cache with the later one,
    /// which was itself replaced by a request that did not find it there.
    ///
    @Test
    public void browser_that_has_used_a_later_authenticator_is_redirected_without_a_cookie_if_the_previous_one_is_cached() {
        final String previous = login();
        passHour();
        final String later = request(previous);
        coSession.getCache().invalidate(later);
        request(later);
        assertEquals("Invalid initial conditions: the previous authenticator should be cached with the later one.", later, request(previous));

        final Response response = openLoginPage(previous);

        assertRedirectedToApplication(response);
        assertTrue(response.getCookieSettings().isEmpty());
    }

    @Test
    public void stolen_authenticator_leads_to_the_login_page_and_ends_all_sessions_of_the_user() {
        final String stolen = login();
        login();
        passHour();
        final String later = request(stolen);
        passHour();
        request(later);
        passHour();

        final Response response = openLoginPage(stolen);

        assertLoginPage(response);
        assertEquals(0, countSessions());
    }

    /// The sessions of the user were ended (e.g., because of a stolen authenticator), and the user has logged in on one device since.
    /// The other device still has a cookie, with which it opens the login page.
    ///
    @Test
    public void authenticator_of_a_session_that_was_ended_before_does_not_end_other_sessions() {
        final String ended = login();
        coSession.clearAll(user);
        final String current = login();

        final Response response = openLoginPage(ended);

        assertLoginPage(response);
        assertEquals(1, countSessions());
        request(current);
    }

    private Response openLoginPage(final String authenticator) {
        final var request = new Request(Method.GET, "https://tgdev.com/login");
        request.getCookies().add(AUTHENTICATOR_COOKIE_NAME, authenticator);
        final var response = new Response(request);
        final var entity = new LoginResource(new byte[0], new byte[0], "tgdev.com", "/", constants, null /* authenticationModel */, userProvider, co$(User.class), coSession,
                                             null /* restUtil */, null /* attemptTracker */, null /* accountLockout */, deviceProvider, dates, new Context(), request, response).login();
        response.setEntity(entity);
        return response;
    }

    private static void assertRedirectedToApplication(final Response response) {
        assertEquals("https://tgdev.com/", response.getLocationRef().toString());
    }

    private static void assertLoginPage(final Response response) {
        assertNull(response.getLocationRef());
        assertTrue(response.getCookieSettings().isEmpty());
    }

    private String login() {
        return authenticatorOf(coSession.newSession(user, true, null));
    }

    /// Makes a request with `authenticator`, as the web resource guard does, and returns the authenticator of its session.
    ///
    private String request(final String authenticator) {
        return authenticatorOf(coSession.currentSession(user, authenticator, false, false)
                                       .orElseThrow(() -> new AssertionError("The request should have been accepted.")));
    }

    /// Moves the clock forward, which evicts all sessions from the cache.
    ///
    private void passHour() {
        constants.setNow(constants.now().plusHours(1));
        coSession.getCache().invalidateAll();
    }

    private int countSessions() {
        return coSession.count(select(UserSession.class).where().prop(UserSession.USER).eq().val(user).model());
    }

    private static String authenticatorOf(final UserSession session) {
        return session.getAuthenticator().map(Authenticator::toString).orElseThrow();
    }

}
