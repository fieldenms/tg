package ua.com.fielden.platform.web.security;

import com.google.inject.Injector;
import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.joda.time.DateTime;
import org.restlet.Context;
import org.restlet.Request;
import org.restlet.Response;
import org.restlet.data.CacheDirective;
import org.restlet.data.CookieSetting;
import org.restlet.data.Method;
import org.restlet.data.Reference;
import org.restlet.data.Status;
import ua.com.fielden.platform.basic.config.exceptions.ApplicationConfigurationException;
import ua.com.fielden.platform.security.exceptions.SecurityException;
import ua.com.fielden.platform.security.session.Authenticator;
import ua.com.fielden.platform.security.session.IUserSession;
import ua.com.fielden.platform.security.session.UserSession;
import ua.com.fielden.platform.security.user.User;
import ua.com.fielden.platform.utils.IDates;
import ua.com.fielden.platform.utils.IUniversalConstants;
import ua.com.fielden.platform.web.resources.webui.AppIndexResource;

import java.util.Comparator;
import java.util.Optional;

import static java.lang.String.format;
import static java.util.Comparator.comparingLong;
import static ua.com.fielden.platform.entity.exceptions.InvalidArgumentException.requireNonNull;
import static ua.com.fielden.platform.security.session.Authenticator.fromString;
import static ua.com.fielden.platform.web.resources.webui.AppIndexResource.RESOURCES_URL_SUFFIX;
import static ua.com.fielden.platform.web.resources.webui.FileResource.CHECKSUM_URL_SUFFIX;
import static ua.com.fielden.platform.web.resources.webui.LoginResource.BINDING_PATH;
import static ua.com.fielden.platform.web.resources.webui.LoginResource.loginUriContinuingTo;

/// This is a guard that is based on the new TG authentication scheme, developed as part of the Web UI initiative.
/// It is used to restrict access to sensitive web resources.
///
/// This type is abstract.
/// The only part that is abstract in it is the method for identifying the current user.
/// Applications and unit tests may need to have different ways of determining current users.
///
/// Method [#getUser(String)] needs to be implemented to identify the currently logged-in user, making a request.
///
/// A response carries the authenticating cookie only if the browser needs a new one, and only if that one is still current once the request has been processed.
/// Processing may take many minutes, during which the browser may receive a later cookie with the responses to its other requests, log out, or log in again.
/// A cookie that arrives after that would take the browser back to a session that is about to end, or that has ended.
/// It is always safe not to send a cookie, as a replaced session remains valid until the new authenticator is used (see [IUserSession#currentSession(User, String, boolean, boolean)]).
///
public abstract class AbstractWebResourceGuard extends org.restlet.security.Authenticator {

    public static final String AUTHENTICATOR_COOKIE_NAME = "authenticator";
    /// `Lax` withholds the authenticating cookie from cross-site subrequests and from cross-site navigations with unsafe methods (e.g. form `POST`), complementing [ua.com.fielden.platform.web.filters.CsrfProtectionFilter].
    /// The cookie is still sent with cross-site top-level `GET` navigations, so links into the application from email or other sites open with the existing session.
    public static final String AUTHENTICATOR_COOKIE_SAME_SITE = "Lax";

    private final Logger logger = LogManager.getLogger(getClass());
    protected final Injector injector;
    private final IUniversalConstants constants;
    private final String domainName;
    private final String path;

    public AbstractWebResourceGuard(final Context context, final String domainName, final String path, final Injector injector) {
        super(context);
        this.injector = requireNonNull(injector, "injector");
        this.constants = injector.getInstance(IUniversalConstants.class);
        this.domainName = domainName;
        this.path = path;

        if (StringUtils.isEmpty(domainName) || StringUtils.isEmpty(path)) {
            throw new ApplicationConfigurationException("The domain name and the application binding path must be present.");
        }
    }

    @Override
    public boolean authenticate(final Request request, final Response response) {
        // uncomment the following lines to circumvent the use of session authenticators; this at time useful for development purposes, especially in HTTP mode (as opposed to HTTPS).
        //  if(true) {
        //      final IUserProvider userProvider = injector.getInstance(IUserProvider.class);
        //      userProvider.setUsername(User.system_users.SU.name(), injector.getInstance(IUser.class));
        //      return true;
        //  }
        try {
            logger.debug(() -> format("Starting request authentication to a resource at URI %s (%s, %s, %s)",
                                      request.getResourceRef(),
                                      request.getClientInfo().getAddress(),
                                      request.getClientInfo().getAgentName(),
                                      request.getClientInfo().getAgentVersion()));

            final var maybeAuth = extractAuthenticator(request);
            if (maybeAuth.isEmpty()) {
                logger.warn(() -> format("Authenticator cookie is missing for a request to a resource at URI %s (%s, %s, %s)",
                                         request.getResourceRef(),
                                         request.getClientInfo().getAddress(),
                                         request.getClientInfo().getAgentName(),
                                         request.getClientInfo().getAgentVersion()));
                redirectGetToLoginOrForbid(request, response);
                return false;
            }
            final var auth = maybeAuth.get();

            // Let's validate the authenticator.
            final IUserSession coUserSession = injector.getInstance(IUserSession.class);
            // Sessions are replaced regardless of what is requested, as this is what limits the use of a stolen authenticator.
            final Optional<UserSession> session = coUserSession.currentSession(getUser(auth.username), auth.toString(), enforceUserSessionEvictionWhenDbSessionIsMissing(), false /* skipRegeneration */);
            // The returned session is valid, and its expiry time may have passed only if the server clock was moved forward while the session was cached.
            if (session.isEmpty()) {
                logger.warn(() -> "Authenticator validation failed for a request to a resource at URI %s (%s, %s, %s)".formatted(request.getResourceRef(), request.getClientInfo().getAddress(), request.getClientInfo().getAgentName(), request.getClientInfo().getAgentVersion()));
                redirectGetToLoginOrForbid(request, response);
                assignAuthenticatorCookieToExpire(response);
                return false;
            }

            // The provided authenticator was valid.
            final Authenticator currentAuth = session.get().getAuthenticator().get();
            // If it was replaced, a new cookie should be sent back to the client, unless it becomes outdated while the request is processed (see `doHandle`).
            if (!currentAuth.equals(auth)) {
                assignAuthenticatingCookie(session.get().getUser(), constants.serverNow(), currentAuth, domainName, path, request, response);
            }
            // Otherwise, the client already has this authenticator.
            else {
                identifyUser(session.get().getUser(), request);
            }

            // Guarded resources depend on the user, and so their responses must not be stored by shared caches (e.g., of a reverse proxy), which do not take the request cookie into account.
            response.getCacheDirectives().add(CacheDirective.privateInfo());

        } catch (final Exception ex) {
            // Forbid the request in case of any internal exception.
            forbid(response);

            // TODO Do we really want to expire a potentially valid authenticator in this case? For example, where there was just an intermittent DB connectivity issue?
            assignAuthenticatorCookieToExpire(response);
            logger.fatal(ex);
            return false;
        }

        return true;
    }

    /// Processes an authenticated request, and then removes the authenticating cookie from `response` if its authenticator is no longer current.
    ///
    @Override
    protected int doHandle(final Request request, final Response response) {
        try {
            return super.doHandle(request, response);
        } finally {
            removeOutdatedAuthenticatingCookie(request, response);
        }
    }

    private void removeOutdatedAuthenticatingCookie(final Request request, final Response response) {
        final CookieSetting cookie = response.getCookieSettings().getFirst(AUTHENTICATOR_COOKIE_NAME);
        if (cookie == null || StringUtils.isEmpty(cookie.getValue())) {
            return;
        }
        boolean current = false;
        try {
            current = injector.getInstance(IUserSession.class).isCurrent(cookie.getValue());
        } catch (final Exception ex) {
            logger.warn(() -> "Could not determine whether the new authenticator is current for a request to a resource at URI %s. It is not sent.".formatted(request.getResourceRef()), ex);
        }
        if (!current) {
            response.getCookieSettings().removeAll(AUTHENTICATOR_COOKIE_NAME);
        }
    }

    /// Redirects HTTP `GET` requests to the login resource, except requests from a Service Worker (those with `?checksum=true` or `?resources=true`), which are forbidden.
    /// Forbids all other requests.
    ///
    protected void redirectGetToLoginOrForbid(final Request request, final Response response) {
        // GET requests can be redirected to the login resource, which takes care of both RSO and SSO workflows.
        // However, requests from a Service Worker must be forbidden rather than redirected.
        // This is because a Service Worker follows redirects, and would take the resulting login page for the requested payload.
        // "?checksum=true" is specifically used to redirect to /login from the client side.
        // "?resources=true" carries the list of deployment resources; a login page in its stead would make every cached resource look redundant, clearing the whole Cache Storage.
        final String resourceRef = request.getResourceRef().toString();
        if (Method.GET.equals(request.getMethod()) && !resourceRef.contains(CHECKSUM_URL_SUFFIX) && !resourceRef.contains(RESOURCES_URL_SUFFIX)) {
            response.redirectTemporary(loginUri(request.getResourceRef()));
        } else {
            forbid(response);
        }
    }

    /// Returns the URI of the login page for a request to `resourceRef`.
    ///
    /// The login page continues to the requested resource after a successful login.
    /// The exception is the application index, whose location is in the fragment of its URI, which the browser carries over to a login URI without a fragment.
    ///
    private static String loginUri(final Reference resourceRef) {
        if (!AppIndexResource.BINDING_PATH.equals(resourceRef.getRemainingPart(false, false))) {
            return loginUriContinuingTo(resourceRef.hasQuery() ? resourceRef.getPath() + "?" + resourceRef.getQuery() : resourceRef.getPath());
        }
        return BINDING_PATH;
    }

    /// Extracts the latest user authenticator from the provided request.
    /// Returns an empty result in case no authenticating cookies was identified.
    ///
    public static Optional<Authenticator> extractAuthenticator(final Request request) {
        return request.getCookies().stream()
                .filter(c -> AUTHENTICATOR_COOKIE_NAME.equals(c.getName()) && !StringUtils.isEmpty(c.getValue()))
                .map(c -> fromString(c.getValue()))
                .max(comparingLong(auth -> auth.version));
    }

    /// Creates an authenticating cookie based on the provided authenticator and associates it with the specified HTTP response.
    ///
    /// @param now           the current time of the server clock ([IDates#serverNow]), by which the authenticator expires
    /// @param authenticator the authenticator carried by the cookie, whose expiry time determines the max age of the cookie
    /// @param response      the response to carry the cookie, which replaces any cookies already set on it
    ///
    public static void assignAuthenticatingCookie(
            final User user,
            final DateTime now,
            final Authenticator authenticator,
            final String domainName,
            final String path,
            final Request request,
            final Response response)
    {
        // Create a cookie that carries the updated authenticator back to the client.
        // Its max age is the time from `now`, which is read before this request is processed, until the authenticator expires with its session.
        // The processing time of this request therefore counts towards the session duration:
        // if processing takes longer than the time that remains until the session expires, this authenticator is of no use, and explicit authentication is required unless the client has received a later one.
        // This may limit untrusted devices, which have short sessions, but should not be a problem for trusted devices.
        // On the other hand, it serves as an additional security measure, limiting computationally intensive requests from untrusted devices.

        // Calculate maximum cookie age in seconds.
        final long millis = authenticator.getExpiryTime().orElseThrow(() -> new SecurityException("Authenticator is missing the expiration date.")).getMillis();
        final int maxAge = (int) ((millis - now.getMillis()) / 1000);

        if (maxAge <= 0) {
            throw new IllegalStateException("What the hack is going on! maxAge for cookie is not > zero.");
        }

        final CookieSetting newCookie = mkAuthenticationCookie(authenticator.toString(), domainName, path, maxAge);
        // Finally associate the refreshed authenticator with the response.
        response.getCookieSettings().clear();
        response.getCookieSettings().add(newCookie);

        identifyUser(user, request);
    }

    /// Records the current username as the Restlet security User that forms part of the HTTP request information.
    /// This information can then be easily reused whenever the current username is required, but there is no access to the application user provider (e.g. in HTTP request filters).
    ///
    private static void identifyUser(final User user, final Request request) {
        final org.restlet.security.User restletUser = new org.restlet.security.User();
        restletUser.setIdentifier(user.getId().toString());
        request.getClientInfo().setUser(restletUser);
    }

    /// Should be implemented in accordance with requirements for obtaining the current user by name.
    ///
    protected abstract User getUser(final String username);

    /// Assigns an "expired" authentication cookie to inform the browser that the cookie is no longer valid.
    ///
    private void assignAuthenticatorCookieToExpire(final Response response) {
        final CookieSetting cookie = mkAuthenticationCookieToExpire(domainName, path);
        response.getCookieSettings().clear();
        response.getCookieSettings().add(cookie);
    }

    /// A convenient factory method for creating expiring authentication cookies.
    ///
    public static CookieSetting mkAuthenticationCookieToExpire(final String domainName, final String path) {
        return mkAuthenticationCookie("" /* empty value*/, domainName, path, 0 /* expires immediately */);
    }

    /// Creates the authenticating cookie with `value`, which expires in `maxAge` seconds.
    ///
    /// The cookie is `Secure` (included only into HTTPS requests), `HttpOnly` (inaccessible to scripts), and `SameSite=Lax` (see [#AUTHENTICATOR_COOKIE_SAME_SITE]).
    ///
    /// Restlet's [CookieSetting] has no notion of `SameSite`, and Restlet does not permit `Set-Cookie` as an extension header.
    /// However, for version-0 cookies Restlet writes the path verbatim into `Set-Cookie` (`CookieSettingWriter`).
    /// Attribute `SameSite` is therefore appended to the path, producing `Path=<path>; SameSite=Lax`.
    /// `AbstractWebResourceGuardCookieTest` verifies the resulting header, guarding this behaviour against Restlet upgrades.
    ///
    static CookieSetting mkAuthenticationCookie(final String value, final String domainName, final String path, final int maxAge) {
        return new CookieSetting(
                0 /* version */,
                AUTHENTICATOR_COOKIE_NAME /* name */,
                value,
                path + "; SameSite=" + AUTHENTICATOR_COOKIE_SAME_SITE,
                domainName,
                null /* comment */,
                maxAge /* number of seconds before cookie expires */,
                true /* secure */,
                true /* accessRestricted */);
    }

    /// Indicates to the authenticator validation logic whether all user sessions should be evicted when a valid authenticator
    /// is provided, but a corresponding DB record is missing.
    ///
    protected boolean enforceUserSessionEvictionWhenDbSessionIsMissing() {
        return false;
    }

    /// Sets the status for `response` as forbidden.
    ///
    private void forbid(final Response response) {
        response.setStatus(Status.CLIENT_ERROR_FORBIDDEN);
    }

}