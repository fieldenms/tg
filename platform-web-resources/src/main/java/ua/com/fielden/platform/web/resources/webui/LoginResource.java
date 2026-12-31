package ua.com.fielden.platform.web.resources.webui;

import com.google.common.escape.Escaper;
import com.google.common.net.PercentEscaper;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.restlet.Context;
import org.restlet.Request;
import org.restlet.Response;
import org.restlet.data.Encoding;
import org.restlet.data.Form;
import org.restlet.data.MediaType;
import org.restlet.data.Status;
import org.restlet.engine.application.EncodeRepresentation;
import org.restlet.ext.json.JsonRepresentation;
import org.restlet.representation.EmptyRepresentation;
import org.restlet.representation.InputRepresentation;
import org.restlet.representation.Representation;
import org.restlet.resource.Get;
import org.restlet.resource.Post;
import ua.com.fielden.platform.basic.config.IApplicationSettings.AuthMode;
import ua.com.fielden.platform.error.Result;
import ua.com.fielden.platform.security.exceptions.PasswordHasherBusyException;
import ua.com.fielden.platform.security.session.Authenticator;
import ua.com.fielden.platform.security.session.IUserSession;
import ua.com.fielden.platform.security.session.UserSession;
import ua.com.fielden.platform.security.user.IAuthenticationModel;
import ua.com.fielden.platform.security.user.IUser;
import ua.com.fielden.platform.security.user.IUserProvider;
import ua.com.fielden.platform.security.user.User;
import ua.com.fielden.platform.utils.IDates;
import ua.com.fielden.platform.utils.IUniversalConstants;
import ua.com.fielden.platform.web.interfaces.IDeviceProvider;
import ua.com.fielden.platform.web.resources.RestServerUtil;

import java.io.ByteArrayInputStream;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static ua.com.fielden.platform.web.resources.webui.LoginAttemptTracker.*;
import static ua.com.fielden.platform.web.security.AbstractWebResourceGuard.assignAuthenticatingCookie;
import static ua.com.fielden.platform.web.security.AbstractWebResourceGuard.extractAuthenticator;

/// A web resource handling explicit user logins.
///
/// Login attempts are tracked by [LoginAttemptTracker], which blocks repeated failed attempts and determines when an account is to be locked out.
/// Lockouts are performed by [AccountLockout].
///
public class LoginResource extends AbstractWebResource {
    
    public static final String BINDING_PATH = "/login";
    public static final String SSO_BINDING_PATH = "/sso";
    private static final Logger LOGGER = LogManager.getLogger(LoginResource.class);

    /// Percent-encodes all characters except the unreserved ones ([RFC 3986, 2.3.](https://datatracker.ietf.org/doc/html/rfc3986#section-2.3)).
    ///
    private static final Escaper CONTINUATION_TARGET_ESCAPER = new PercentEscaper("-._~", false);

    /// Returns the URI of the login page that continues to `target` after a successful login.
    ///
    /// `target` is the path of a resource on this server, optionally with a query.
    /// It is carried in the fragment `#/continue/<target>`, which the browser does not send to the server.
    /// All characters of `target` except the unreserved ones are percent-encoded, so that `target` cannot alter the URI.
    /// This also lets the login page in the SSO mode pass the fragment to the SSO resource as a query parameter value.
    ///
    /// Both login modes end with the browser on the application index, with the fragment carried over.
    /// The index page then navigates to `target`, provided that it resolves to a URI on the same origin (see `index.html`).
    ///
    public static String loginUriContinuingTo(final String target) {
        return BINDING_PATH + "#/continue/" + CONTINUATION_TARGET_ESCAPER.escape(target);
    }

    private final String domainName;
    private final String path;
    private final IAuthenticationModel authenticationModel;
    private final IUserProvider up;
    private final IUser coUser;
    private final IUserSession coUserSession;
    private final RestServerUtil restUtil;
    private final IUniversalConstants constants;
    private final LoginAttemptTracker attemptTracker;
    private final AccountLockout accountLockout;
    
    private final byte[] loginPage;
    private final byte[] loginPageForMixedMode;

    public LoginResource(
            final byte[] loginPage,
            final byte[] loginPageForMixedMode,
            final String domainName,
            final String path,
            final IUniversalConstants constants,
            final IAuthenticationModel authenticationModel,
            final IUserProvider userProvider,
            final IUser coUser,
            final IUserSession coUserSession,
            final RestServerUtil restUtil,
            final LoginAttemptTracker attemptTracker,
            final AccountLockout accountLockout,
            final IDeviceProvider deviceProvider,
            final IDates dates,
            final Context context,
            final Request request,
            final Response response)
    {
        super(context, request, response, deviceProvider, dates);
        this.domainName = domainName;
        this.path = path;
        this.constants = constants;
        this.authenticationModel = authenticationModel;
        this.up = userProvider;
        this.coUser = coUser;
        this.coUserSession = coUserSession;
        this.restUtil = restUtil;
        this.attemptTracker = attemptTracker;
        this.accountLockout = accountLockout;
        this.loginPage = loginPage;
        this.loginPageForMixedMode = loginPageForMixedMode;
    }

    @Get
    public Representation login() {
        try {
            // check if there is a valid authenticator
            // if there is then should respond with redirection to root /.

            final Optional<Authenticator> oAuth = extractAuthenticator(getRequest());
            if (oAuth.isPresent()) {
                final Authenticator auth = oAuth.get();
                up.setUsername(auth.username, coUser);
                // A missing session is not a sign of theft: the cookie may remain from a session that was ended from another device, where the user has logged in since.
                final Optional<UserSession> session = coUserSession.currentSession(up.getUser(), auth.toString(), false, false);
                // if authenticated session could be obtained, then we simply redirect request to "/"
                if (session.isPresent()) {
                    // The response carries the authenticator only if it is a new one, and the browser has not received a later one meanwhile, as is the case with responses to other requests (see `AbstractWebResourceGuard`).
                    final Authenticator currentAuth = session.get().getAuthenticator().orElseThrow();
                    if (!currentAuth.equals(auth) && coUserSession.isCurrent(currentAuth.toString())) {
                        assignAuthenticatingCookie(session.get().getUser(), constants.serverNow(), currentAuth, domainName, path, getRequest(), getResponse());
                    }
                    // response needs to provide redirection instructions
                    getResponse().redirectSeeOther("/");
                    return new EmptyRepresentation();
                }
            }

            // Otherwise just return the login page for user to login explicitly.
            // The returned page should take into account support for SSO and the mixed RSO/SSO mode
            // Query parameter "auth" can be used to enforce the RSO mode even when SSO is preferred
            // Accessing the login resource with /login?auth=RSO should return a login page with a prompt without automatic re-direction to SSO
            // Such request is valid in both RSO and SSO authentication modes, but in the SSO mode it is ignored
            final String requestedAuth = getQueryValue("auth");
            final ByteArrayInputStream loginPageStream = AuthMode.RSO.name().equalsIgnoreCase(requestedAuth) ? new ByteArrayInputStream(loginPageForMixedMode) : new ByteArrayInputStream(loginPage);
            return new EncodeRepresentation(Encoding.GZIP, new InputRepresentation(loginPageStream, MediaType.TEXT_HTML));
        } catch (final Exception ex) {
            // in case of an exception log the error and return the login page for the user to try again
            LOGGER.fatal(ex.getMessage(), ex);
            return new EncodeRepresentation(Encoding.GZIP, new InputRepresentation(new ByteArrayInputStream(loginPageForMixedMode), MediaType.TEXT_HTML));
        } finally {
            // This handler may set the current user (above) to validate an existing session.
            // It is attached at the component level and is not covered by the application-level cleanup filter, so it must clear the user itself —
            // otherwise a pooled worker thread would retain it after the request.
            up.clearUser();
        }
    }

    @Post
    public void tryLogin(final Representation entity) {
        final long nanoStart = System.nanoTime();
        try {
            final Form form = new Form(entity);
            final Credentials credo = new Credentials();
            credo.setUsername(form.getValues("username"));
            credo.setPasswd(form.getValues("passwd"));
            credo.setTrustedDevice(Boolean.parseBoolean(form.getValues("trustedDevice")));

            // Attempts with all usernames are tracked and blocked in the same way, but only accounts that can sign in with a password are locked out (see IUser.lockoutUser).
            final boolean passwordAccount = coUser.canSignInWithPassword(credo.username);
            final var authResult = new AtomicReference<Result>();
            final AttemptResult attemptResult = attemptTracker.attempt(credo.username, passwordAccount, () -> {
                authResult.set(authenticationModel.authenticate(credo.username, credo.passwd));
                return authResult.get().isSuccessful();
            });
            // A lockout is not reflected in the response, which is determined by the outcome alone.
            // It is performed asynchronously, so that the response time does not depend on it either.
            if (attemptResult.lockout()) {
                LOGGER.warn(() -> "Lockout after [%s] unsuccessful login attempts within [%s] hours for user [%s].".formatted(LOCKOUT_THRESHOLD, LOCKOUT_WINDOW_HOURS, credo.username));
                accountLockout.lockoutAsync(credo.username);
            }
            switch (attemptResult.outcome()) {
                case AUTHENTICATED -> startSession((User) authResult.get().getInstance(), credo.trustedDevice);
                case DENIED -> {
                    LOGGER.warn(() -> "Unsuccessful login request for user [%s].".formatted(credo.username));
                    respondAccessDenied();
                }
                case BLOCKED -> {
                    LOGGER.warn(() -> "Repeated login attempt for user [%s], blocked for [%s] seconds.".formatted(credo.username, BLOCK_TIME_SECONDS));
                    respondUserIsBlocked(BLOCK_TIME_SECONDS);
                }
            }
        } catch (final PasswordHasherBusyException ex) {
            // The attempt is not counted as a failed one, as the credentials were not checked.
            LOGGER.warn("A login attempt was refused, as too many passwords are being hashed.");
            respondServerIsBusy(ex.getMessage());
        } catch (final Exception ex) {
            LOGGER.fatal(ex.getMessage(), ex);
            getResponse().setEntity(restUtil.errorJsonRepresentation(ex.getMessage()));
            getResponse().setStatus(Status.SERVER_ERROR_INTERNAL);
        } finally {
            LOGGER.debug(() -> "LOGIN ATTEMPT RESPONSE TIME: %s".formatted(TimeUnit.MILLISECONDS.convert(System.nanoTime() - nanoStart, TimeUnit.NANOSECONDS)));
        }
    }

    /// Starts a new session for an authenticated `user`, responding with an authenticating cookie.
    ///
    private void startSession(final User user, final boolean trustedDevice) {
        // let's use this opportunity to clear expired sessions for the user
        coUserSession.clearExpired(user);
        final UserSession session = coUserSession.newSession(user, trustedDevice, null);
        assignAuthenticatingCookie(user, constants.serverNow(), session.getAuthenticator().get(), domainName, path, getRequest(), getResponse());
        getResponse().setEntity(new JsonRepresentation("{\"msg\": \"Credentials are valid.\"}"));
    }

    private void respondUserIsBlocked(final long delaySeconds) {
        getResponse().setEntity(new JsonRepresentation("{\"msg\": \"Blocked for [%s] seconds.\"}".formatted(delaySeconds)));
        getResponse().setStatus(Status.CLIENT_ERROR_PRECONDITION_FAILED);
    }

    private void respondServerIsBusy(final String msg) {
        getResponse().setEntity(new JsonRepresentation("{\"msg\": \"%s\"}".formatted(msg)));
        getResponse().setStatus(Status.SERVER_ERROR_SERVICE_UNAVAILABLE);
    }

    private void respondAccessDenied() {
        getResponse().setEntity(new JsonRepresentation("{\"msg\": \"Invalid credentials.\"}"));
        getResponse().setStatus(Status.CLIENT_ERROR_BAD_REQUEST);
    }

    /// This is just a convenient wrapper for JSON login package.
    ///
    private static class Credentials {
        private String username;
        private String passwd;
        private boolean trustedDevice;

        public void setUsername(final String username) {
            this.username = username;
        }

        public void setPasswd(final String passwd) {
            this.passwd = passwd;
        }

        public void setTrustedDevice(final boolean trustedDevice) {
            this.trustedDevice = trustedDevice;
        }

        /// Excludes the password, so that it never reaches logs.
        ///
        @Override
        public String toString() {
            return "Credentials[username=%s, trustedDevice=%s]".formatted(username, trustedDevice);
        }
    }

}
