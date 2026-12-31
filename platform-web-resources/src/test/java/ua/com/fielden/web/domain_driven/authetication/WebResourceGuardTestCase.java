package ua.com.fielden.web.domain_driven.authetication;

import org.joda.time.DateTimeZone;
import org.junit.*;
import org.restlet.Client;
import org.restlet.Context;
import org.restlet.Request;
import org.restlet.Response;
import org.restlet.data.CookieSetting;
import org.restlet.data.Method;
import org.restlet.data.Protocol;
import ua.com.fielden.platform.basic.config.IApplicationSettings;
import ua.com.fielden.platform.basic.config.IApplicationSettings.AuthMode;
import ua.com.fielden.platform.sample.domain.TgPerson;
import ua.com.fielden.platform.security.session.Authenticator;
import ua.com.fielden.platform.security.session.UserSession;
import ua.com.fielden.platform.security.session.UserSessionDao;
import ua.com.fielden.platform.security.user.IUser;
import ua.com.fielden.platform.security.user.IUserProvider;
import ua.com.fielden.platform.security.user.User;
import ua.com.fielden.platform.test.ioc.ApplicationSettingsForTesting;
import ua.com.fielden.platform.test.ioc.UniversalConstantsForTesting;
import ua.com.fielden.platform.test_config.AbstractDaoTestCase;
import ua.com.fielden.platform.utils.IUniversalConstants;
import ua.com.fielden.platform.web.resources.test.AbstractWebResourceWithDaoTestCase;
import ua.com.fielden.platform.web.resources.webui.AppIndexResource;
import ua.com.fielden.platform.web.resources.webui.LoginResource;
import ua.com.fielden.platform.web.security.AbstractWebResourceGuard;
import ua.com.fielden.platform.web.test.TestWebApplication;

import java.net.URI;
import java.security.SignatureException;
import java.util.Optional;

import static java.util.concurrent.TimeUnit.HOURS;
import static java.util.concurrent.TimeUnit.MINUTES;
import static org.joda.time.DateTimeZone.getDefault;
import static org.junit.Assert.*;

/// A test case to ensure correct HTTP responses (HTTP codes and cookies) to requests for accessing guarded web resources.
///
public class WebResourceGuardTestCase extends AbstractWebResourceWithDaoTestCase {

    private static final int PORT = 9044;

    private static final TestWebApplication webApplication = new TestWebApplication();

    @BeforeClass
    public static void beforeClass() {
        webApplication.start(PORT);
    }

    @AfterClass
    public static void afterClass() {
        webApplication.stop();
    }

    private final UserSessionDao coSession = co$(UserSession.class);
    private final UniversalConstantsForTesting constants = (UniversalConstantsForTesting) getInstance(IUniversalConstants.class);
    private final WebResourceGuardTestWebApplication webApp = getInstance(WebResourceGuardTestWebApplication.class);
    private final String baseUri = "http://localhost:%s/v1".formatted(PORT);
    private final Client client = new Client(new Context(), Protocol.HTTP);
    {
        // Redirects should not be followed, which became the default and needs to be turned off for testing.
        client.getContext().getParameters().add("followRedirects", "false");
    }
    private final IUser coUser = co$(User.class);
    private final ApplicationSettingsForTesting settings = (ApplicationSettingsForTesting) getInstance(IApplicationSettings.class);
    private final AuthMode initialAuthMode = settings.authMode();
    private final String targetWithEncodedQuery = "/v1/users/%s/%s/%s?redirect_uri=http%%3A%%2F%%2Flocalhost%%2Fcallback&state=a+b".formatted(User.system_users.UNIT_TEST_USER, TgPerson.class.getSimpleName(), 12L);

    @Before
    public void startUp() {
        coSession.getCache().invalidateAll();
        webApp.setCurrUser(coUser.findByKey(User.system_users.UNIT_TEST_USER.name()));
        webApplication.attachWebApplication("/v1", webApp);
    }

    @After
    public void tearDown() {
        webApplication.detachWebApplication(webApp);
        constants.removeRequestTimeZone();
        settings.setAuthMode(initialAuthMode);
    }

    @Test
    public void unauthenticated_POST_request_should_be_refused_with_code_403_forbidden() throws SignatureException {
        final Request request = new Request(Method.POST, "%s/users/%s/%s/%s".formatted(baseUri, User.system_users.UNIT_TEST_USER, TgPerson.class.getSimpleName(), 12L));
        final Response response = client.handle(request);

        assertEquals(403, response.getStatus().getCode());
    }

    @Test
    public void unauthenticated_PUT_request_should_be_refused_with_code_403_forbidden() throws SignatureException {
        final Request request = new Request(Method.POST, "%s/users/%s/%s/%s".formatted(baseUri, User.system_users.UNIT_TEST_USER, TgPerson.class.getSimpleName(), 12L));
        final Response response = client.handle(request);

        assertEquals(403, response.getStatus().getCode());
    }

    @Test
    public void unauthenticated_GET_request_should_be_redirected() throws SignatureException {
        final Request request = new Request(Method.GET, "%s/users/%s/%s/%s".formatted(baseUri, User.system_users.UNIT_TEST_USER, TgPerson.class.getSimpleName(), 12L));
        final Response response = client.handle(request);

        assertEquals(307, response.getStatus().getCode());
    }

    @Test
    public void in_RSO_mode_unauthenticated_GET_request_is_redirected_to_login_page_that_continues_to_requested_resource() {
        assertEquals("Invalid initial conditions for this test.", AuthMode.RSO, settings.authMode());

        final Response response = client.handle(new Request(Method.GET, "http://localhost:%s%s".formatted(PORT, targetWithEncodedQuery)));

        assertEquals(307, response.getStatus().getCode());
        // A fragment is decoded as by the index page, so that it yields the path and query of the request exactly as they were sent.
        final URI location = URI.create(response.getLocationRef().toString());
        assertEquals(LoginResource.BINDING_PATH, location.getPath());
        assertEquals("/continue/" + targetWithEncodedQuery, location.getFragment());
    }

    @Test
    public void in_SSO_mode_unauthenticated_GET_request_is_redirected_to_login_page_that_continues_to_requested_resource() {
        settings.setAuthMode(AuthMode.SSO);

        final Response response = client.handle(new Request(Method.GET, "http://localhost:%s%s".formatted(PORT, targetWithEncodedQuery)));

        assertEquals(307, response.getStatus().getCode());
        final URI location = URI.create(response.getLocationRef().toString());
        assertEquals(LoginResource.BINDING_PATH, location.getPath());
        assertEquals("/continue/" + targetWithEncodedQuery, location.getFragment());
    }

    @Test
    public void login_URI_carries_requested_path_and_query_with_all_but_unreserved_characters_percent_encoded() {
        // The login page in the SSO mode passes the fragment to the SSO resource as a query parameter value, which reserved characters, such as `&` and `=`, would split.
        final String target = "/v1/users/%s/%s/%s?scope=a:b@c&state=d+e;f,g!h$i*j(k)".formatted(User.system_users.UNIT_TEST_USER, TgPerson.class.getSimpleName(), 12L);

        final Response response = client.handle(new Request(Method.GET, "http://localhost:%s%s".formatted(PORT, target)));

        assertEquals(307, response.getStatus().getCode());
        final URI location = URI.create(response.getLocationRef().toString());
        assertEquals("/continue/" + target, location.getFragment());
        final String encodedTarget = location.getRawFragment().substring("/continue/".length());
        assertTrue("Only unreserved characters and percent-encodings are expected, but was [%s].".formatted(encodedTarget),
                   encodedTarget.matches("([A-Za-z0-9._~-]|%[0-9A-F]{2})*"));
    }

    @Test
    public void unauthenticated_GET_request_for_application_index_is_redirected_to_login_page_without_fragment() {
        final Response response = client.handle(new Request(Method.GET, baseUri + AppIndexResource.BINDING_PATH));

        assertEquals(307, response.getStatus().getCode());
        final URI location = URI.create(response.getLocationRef().toString());
        assertEquals(LoginResource.BINDING_PATH, location.getPath());
        assertNull(location.getFragment());
    }

    @Test
    public void authenticated_requests_to_existing_resources_from_just_logged_in_client_should_be_responded_with_code_200_ok() {
        constants.setNow(dateTime("2015-04-23 17:26:00"));
        // establish a new session
        final User currUser = getInstance(IUserProvider.class).getUser();
        final UserSession session = coSession.newSession(currUser, true, null);
        final String authenticator = session.getAuthenticator().map(Authenticator::toString).orElseThrow();

        final Request request = new Request(Method.GET, "%s/users/%s/%s/%s".formatted(baseUri, currUser.getKey(), TgPerson.class.getSimpleName(), 12L));
        final CookieSetting newCookie = new CookieSetting(1, AbstractWebResourceGuard.AUTHENTICATOR_COOKIE_NAME, authenticator, "/", null);
        newCookie.setAccessRestricted(true);
        request.getCookies().add(newCookie);

        final Response response = client.handle(request);

        assertEquals(200, response.getStatus().getCode());
    }

    @Test
    public void authenticated_requests_from_just_logged_in_client_should_be_responded_without_authenticator_cookie_as_the_client_already_has_it() {
        constants.setNow(dateTime("2015-04-23 17:26:00"));
        // establish a new session
        final User currUser = getInstance(IUserProvider.class).getUser();
        final UserSession session = coSession.newSession(currUser, true, null);
        final String authenticator = session.getAuthenticator().map(Authenticator::toString).orElseThrow();

        final Request request = new Request(Method.GET, "%s/users/%s/%s/%s".formatted(baseUri, User.system_users.UNIT_TEST_USER, TgPerson.class.getSimpleName(), 12L));
        final CookieSetting newCookie = new CookieSetting(1, AbstractWebResourceGuard.AUTHENTICATOR_COOKIE_NAME, authenticator, "/", null);
        newCookie.setAccessRestricted(true);
        request.getCookies().add(newCookie);

        final Response response = client.handle(request);

        assertEquals(200, response.getStatus().getCode());
        assertTrue("Authenticator cookie is not expected due to very short time past since login.", response.getCookieSettings().isEmpty());
    }

    @Test
    public void authenticated_burst_requests_with_a_split_second_from_each_other_should_be_supported_for_trusted_devices() {
        constants.setNow(dateTime("2015-04-23 17:26:00"));
        // establish a new session
        final User currUser = getInstance(IUserProvider.class).getUser();
        final UserSession session = coSession.newSession(currUser, true, null);
        final String authenticator = session.getAuthenticator().map(Authenticator::toString).orElseThrow();

        // some time passes by sufficient to evict authenticators from cache
        // the authenticator is still valid, but not in cache, which should lead to its regeneration
        // meanwhile, requests that followed the first one triggering re-authentication, should also be accepted...
        constants.setNow(dateTime("2015-04-23 18:26:00"));
        final Request request1 = new Request(Method.GET, "%s/users/%s/%s/%s".formatted(baseUri, User.system_users.UNIT_TEST_USER, TgPerson.class.getSimpleName(), 12L));
        final CookieSetting cookie = new CookieSetting(1, AbstractWebResourceGuard.AUTHENTICATOR_COOKIE_NAME, authenticator, "/", null);
        cookie.setAccessRestricted(true);
        request1.getCookies().add(cookie);

        final Request request2 = new Request(Method.GET, "%s/users/%s/%s/%s".formatted(baseUri, User.system_users.UNIT_TEST_USER, TgPerson.class.getSimpleName(), 12L));
        request2.getCookies().add(cookie);

        final Response response1 = client.handle(request1);
        constants.setNow(dateTime("2015-04-23 18:26:01"));
        final Response response2 = client.handle(request1);

        assertEquals(200, response1.getStatus().getCode());
        final CookieSetting returnedCookie1 = response1.getCookieSettings().getFirst(AbstractWebResourceGuard.AUTHENTICATOR_COOKIE_NAME);
        assertNotNull("Authenticator cookie is expected.", returnedCookie1);
        final String newAuthenticator = returnedCookie1.getValue();
        assertNotEquals("Returned authenticator should not match the sent one due to expected re-authentication.", authenticator, newAuthenticator);
        assertTrue("Returned cookie must have restricted access.", returnedCookie1.isAccessRestricted());

        assertEquals(200, response2.getStatus().getCode());
        final CookieSetting returnedCookie2 = response2.getCookieSettings().getFirst(AbstractWebResourceGuard.AUTHENTICATOR_COOKIE_NAME);
        assertNotNull("Authenticator cookie is expected.", returnedCookie2);
        assertEquals("Returned authenticator should match the re-generated one.", newAuthenticator, returnedCookie2.getValue());
        assertTrue("Returned cookie must have restricted access.", returnedCookie2.isAccessRestricted());
    }

    @Test
    public void authenticated_burst_requests_with_a_split_second_from_each_other_should_be_supported_for_untrusted_devices() {
        constants.setNow(dateTime("2015-04-23 17:26:00"));
        // establish a new session
        final User currUser = getInstance(IUserProvider.class).getUser();
        final UserSession session = coSession.newSession(currUser, false, null);
        final String authenticator = session.getAuthenticator().map(Authenticator::toString).orElseThrow();

        // some time passes by sufficient to evict authenticators from cache, but insufficient to invalidate the original authenticator from an untrusted device
        // therefore, the authenticator is still valid, but not in cache, which should lead to its regeneration
        // meanwhile, requests that followed the first one triggering re-authentication, should also be accepted...
        constants.setNow(dateTime("2015-04-23 17:30:00"));
        final Request request1 = new Request(Method.GET, "%s/users/%s/%s/%s".formatted(baseUri, User.system_users.UNIT_TEST_USER, TgPerson.class.getSimpleName(), 12L));
        final CookieSetting cookie = new CookieSetting(1, AbstractWebResourceGuard.AUTHENTICATOR_COOKIE_NAME, authenticator, "/", null);
        cookie.setAccessRestricted(true);
        request1.getCookies().add(cookie);

        final Request request2 = new Request(Method.GET, "%s/users/%s/%s/%s".formatted(baseUri, User.system_users.UNIT_TEST_USER, TgPerson.class.getSimpleName(), 12L));
        request2.getCookies().add(cookie);

        final Response response1 = client.handle(request1);
        constants.setNow(dateTime("2015-04-23 17:30:01"));
        final Response response2 = client.handle(request1);

        assertEquals(200, response1.getStatus().getCode());
        final CookieSetting returnedCookie1 = response1.getCookieSettings().getFirst(AbstractWebResourceGuard.AUTHENTICATOR_COOKIE_NAME);
        assertNotNull("Authenticator cookie is expected.", returnedCookie1);
        final String newAuthenticator = returnedCookie1.getValue();
        assertNotEquals("Returned authenticator should not match the sent one due to expected re-authentication.", authenticator, newAuthenticator);
        assertTrue("Returned cookie must have restricted access.", returnedCookie1.isAccessRestricted());

        assertEquals(200, response2.getStatus().getCode());
        final CookieSetting returnedCookie2 = response2.getCookieSettings().getFirst(AbstractWebResourceGuard.AUTHENTICATOR_COOKIE_NAME);
        assertNotNull("Authenticator cookie is expected.", returnedCookie2);
        assertEquals("Returned authenticator should match the re-generated one.", newAuthenticator, returnedCookie2.getValue());
        assertTrue("Returned cookie must have restricted access.", returnedCookie2.isAccessRestricted());
    }

    @Test
    public void authenticated_request_from_a_time_zone_ahead_of_the_server_is_responded_with_authenticator_cookie_that_expires_with_the_session_by_the_server_clock() {
        constants.setNow(dateTime("2015-04-23 17:26:00"));
        // Establish a new session from an untrusted device.
        final User currUser = getInstance(IUserProvider.class).getUser();
        final UserSession session = coSession.newSession(currUser, false, null);
        final String authenticator = session.getAuthenticator().map(Authenticator::toString).orElseThrow();

        // A request from a time zone 5 hours ahead of the server (in the independent time-zone mode) regenerates the session, which expires at 17:33 by the server clock.
        constants.setRequestTimeZone(DateTimeZone.forOffsetMillis(getDefault().getOffset(constants.serverNow()) + (int) HOURS.toMillis(5)));
        constants.setNow(dateTime("2015-04-23 17:28:00"));
        assertNotEquals("Invalid initial conditions: the request time zone should shift 'now()'.", constants.serverNow().getMillis(), constants.now().getMillis());
        final Request request = new Request(Method.GET, "%s/users/%s/%s/%s".formatted(baseUri, User.system_users.UNIT_TEST_USER, TgPerson.class.getSimpleName(), 12L));
        final CookieSetting cookie = new CookieSetting(1, AbstractWebResourceGuard.AUTHENTICATOR_COOKIE_NAME, authenticator, "/", null);
        cookie.setAccessRestricted(true);
        request.getCookies().add(cookie);

        final Response response = client.handle(request);

        assertEquals(200, response.getStatus().getCode());
        final CookieSetting returnedCookie = response.getCookieSettings().getFirst(AbstractWebResourceGuard.AUTHENTICATOR_COOKIE_NAME);
        assertNotNull("Authenticator cookie is expected.", returnedCookie);
        assertNotEquals("Returned authenticator should not match the sent one due to expected re-authentication.", authenticator, returnedCookie.getValue());
        // The cookie is transferred with an 'Expires' date, set and read by the system clock with a precision of seconds, and so its max age may be a little less than 5 minutes.
        final int maxAge = returnedCookie.getMaxAge();
        assertTrue("The cookie should expire with the session, 5 minutes after the request by the server clock, but its max age is [%s] seconds.".formatted(maxAge),
                   maxAge > MINUTES.toSeconds(5) - 10 && maxAge <= MINUTES.toSeconds(5));
    }

    @Test
    public void POST_requests_with_expired_authenticators_from_untrusted_devices_should_respond_with_code_403_forbidden() {
        constants.setNow(dateTime("2015-04-23 17:26:00"));
        // establish a new session
        final User currUser = getInstance(IUserProvider.class).getUser();
        final UserSession session = coSession.newSession(currUser, false, null);
        final String authenticator = session.getAuthenticator().map(Authenticator::toString).orElseThrow();

        // sufficient time passes by to invalidate the authenticator
        constants.setNow(dateTime("2015-04-23 17:33:00"));
        final Request request = new Request(Method.POST, "%s/users/%s/%s/%s".formatted(baseUri, User.system_users.UNIT_TEST_USER, TgPerson.class.getSimpleName(), 12L));
        final CookieSetting newCookie = new CookieSetting(1, AbstractWebResourceGuard.AUTHENTICATOR_COOKIE_NAME, authenticator, "/", null);
        newCookie.setAccessRestricted(true);
        request.getCookies().add(newCookie);

        final Response response = client.handle(request);

        assertEquals(403, response.getStatus().getCode());
    }

    @Test
    public void GET_requests_with_expired_authenticators_from_untrusted_devices_should_respond_with_code_305_redirect() {
        constants.setNow(dateTime("2015-04-23 17:26:00"));
        // establish a new session
        final User currUser = getInstance(IUserProvider.class).getUser();
        final UserSession session = coSession.newSession(currUser, false, null);
        final String authenticator = session.getAuthenticator().map(Authenticator::toString).orElseThrow();

        // sufficient time passes by to invalidate the authenticator
        constants.setNow(dateTime("2015-04-23 17:33:00"));
        final Request request = new Request(Method.GET, "%s/users/%s/%s/%s".formatted(baseUri, User.system_users.UNIT_TEST_USER, TgPerson.class.getSimpleName(), 12L));
        final CookieSetting newCookie = new CookieSetting(1, AbstractWebResourceGuard.AUTHENTICATOR_COOKIE_NAME, authenticator, "/", null);
        newCookie.setAccessRestricted(true);
        request.getCookies().add(newCookie);

        final Response response = client.handle(request);

        assertEquals(307, response.getStatus().getCode());
    }

    @Test
    public void stolen_authenticator_from_trusted_device_should_be_recognised() {
        constants.setNow(dateTime("2015-04-23 17:26:00"));
        // Establish a new session.
        final User currUser = getInstance(IUserProvider.class).getUser();
        final UserSession session = coSession.newSession(currUser, true, null);
        final String stolenAuthenticator = session.getAuthenticator().map(Authenticator::toString).orElseThrow();

        // An authenticator gets stolen and used by an adversary after a sufficiently long time to evict authenticators from cache has passed.
        // The authenticator is still valid, but not in cache, which should lead to its regeneration.
        // Once the user continues to work with the new authenticator, any subsequent requests with the stolen one should, after some time, lead to a recognition of that authenticator as invalid.
        constants.setNow(dateTime("2015-04-23 18:26:00"));
        final Request request1 = new Request(Method.GET, "%s/users/%s/%s/%s".formatted(baseUri, User.system_users.UNIT_TEST_USER, TgPerson.class.getSimpleName(), 12L));
        final CookieSetting cookie = new CookieSetting(1, AbstractWebResourceGuard.AUTHENTICATOR_COOKIE_NAME, stolenAuthenticator, "/", null);
        cookie.setAccessRestricted(true);
        request1.getCookies().add(cookie);

        // Request by a user.
        final Response response1 = client.handle(request1);
        assertEquals(200, response1.getStatus().getCode());
        final CookieSetting returnedCookie1 = response1.getCookieSettings().getFirst(AbstractWebResourceGuard.AUTHENTICATOR_COOKIE_NAME);
        assertNotNull("Authenticator cookie is expected.", returnedCookie1);
        final String newAuthenticator = returnedCookie1.getValue();
        assertNotEquals("Returned authenticator should not match the sent one due to expected re-authentication.", stolenAuthenticator, newAuthenticator);
        assertTrue("Returned cookie must have restricted access.", returnedCookie1.isAccessRestricted());

        // The user continues to work.
        constants.setNow(dateTime("2015-04-23 18:30:00"));
        final Request nextRequest = new Request(Method.GET, "%s/users/%s/%s/%s".formatted(baseUri, User.system_users.UNIT_TEST_USER, TgPerson.class.getSimpleName(), 12L));
        nextRequest.getCookies().add(new CookieSetting(1, AbstractWebResourceGuard.AUTHENTICATOR_COOKIE_NAME, newAuthenticator, "/", null));
        assertEquals(200, client.handle(nextRequest).getStatus().getCode());

        // request by an adversary with the stolen authenticator
        constants.setNow(dateTime("2015-04-23 18:40:00"));
        final Request request2 = new Request(Method.GET, "%s/users/%s/%s/%s".formatted(baseUri, User.system_users.UNIT_TEST_USER, TgPerson.class.getSimpleName(), 12L));
        request2.getCookies().add(cookie);
        final Response response2 = client.handle(request2);
        assertEquals(307, response2.getStatus().getCode());
        assertEquals(1, response2.getCookieSettings().size());
        final CookieSetting authCookie = response2.getCookieSettings().getFirst();
        assertEquals("", authCookie.getValue());
        assertEquals(0, authCookie.getMaxAge());
    }

    @Test
    public void extractAuthenticator_returns_the_latest_authenticator_if_multiple_authentication_cookies_are_present() {
        constants.setNow(dateTime("2015-04-23 17:26:00"));
        final User currUser = getInstance(IUserProvider.class).getUser();

        // generate two authenticators with the second authenticator having a greater expiration time
        final Authenticator auth1 = coSession.mkAuthenticator(currUser, coSession.genSeriesId(), 1L, dateTime("2015-04-23 19:00:01").toDate());
        final Authenticator auth2 = coSession.mkAuthenticator(currUser, coSession.genSeriesId(), 2L, dateTime("2015-04-23 19:00:00").toDate());
        final String strAuth1 = auth1.toString();
        final String strAuth2 = auth2.toString();

        final Request request = new Request(Method.GET, "%s/users/%s/%s/%s".formatted(baseUri, User.system_users.UNIT_TEST_USER, TgPerson.class.getSimpleName(), 12L));
        final CookieSetting cookie1 = new CookieSetting(1, AbstractWebResourceGuard.AUTHENTICATOR_COOKIE_NAME, strAuth1, "/", null);
        cookie1.setAccessRestricted(true);
        final CookieSetting cookie2 = new CookieSetting(1, AbstractWebResourceGuard.AUTHENTICATOR_COOKIE_NAME, strAuth2, "/", null);
        cookie2.setAccessRestricted(true);
        
        request.getCookies().add(cookie1);
        request.getCookies().add(cookie2);

        final Optional<Authenticator> auth = AbstractWebResourceGuard.extractAuthenticator(request);
        assertEquals(strAuth2, auth.map(Authenticator::toString).orElseThrow());
    }

}
