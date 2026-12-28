package ua.com.fielden.platform.web.resources.webui;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.restlet.Context;
import org.restlet.Request;
import org.restlet.Response;
import org.restlet.data.Form;
import org.restlet.data.Reference;
import org.restlet.data.Status;
import org.restlet.ext.json.JsonRepresentation;
import org.restlet.representation.Representation;
import org.restlet.resource.Post;
import ua.com.fielden.platform.utils.IDates;
import ua.com.fielden.platform.web.app.IWebResourceLoader;
import ua.com.fielden.platform.web.interfaces.IDeviceProvider;

import java.time.Duration;

import static com.google.common.util.concurrent.Uninterruptibles.sleepUninterruptibly;
import static org.restlet.data.MediaType.TEXT_HTML;
import static ua.com.fielden.platform.web.resources.webui.FileResource.createRepresentation;

/// A web resource to initiate user login recovery procedure.
///
/// Password resets are performed by [PasswordResetInitiator], asynchronously and at most once per user within the cooldown of [PasswordResetCooldown].
/// All requests receive the same response after the same time, [#RESPONSE_TIME], whether they are for an existing user, several users with the same email address, a user in cooldown or an unknown user,
/// so that the response does not disclose whether an account exists.
/// The response differs only if the lookup of users fails, e.g., because the database is not available, but takes the same time.
///
public class LoginInitiateResetResource extends AbstractWebResource {

    private static final Logger LOGGER = LogManager.getLogger(LoginInitiateResetResource.class);

    public static final String BINDING_PATH = "/forgotten";
    public static final String FILE_APP_LOGIN_INITIATE_RESET_HTML = "/app/login-initiate-reset.html";

    public static final String PARAM_USERNAME_OR_EMAIL = "username_or_email";

    /// The time after which a request to reset a password is responded to.
    /// It exceeds the time that it normally takes to look up a user, which is slightly longer if there is such a user.
    ///
    static final Duration RESPONSE_TIME = Duration.ofMillis(300);

    private final IWebResourceLoader webResourceLoader;
    private final PasswordResetInitiator passwordResetInitiator;

    public LoginInitiateResetResource(
            final IWebResourceLoader webResourceLoader,
            final PasswordResetInitiator passwordResetInitiator,
            final IDeviceProvider deviceProvider,
            final IDates dates,
            final Context context,
            final Request request,
            final Response response)
    {
        super(context, request, response, deviceProvider, dates);
        this.webResourceLoader = webResourceLoader;
        this.passwordResetInitiator = passwordResetInitiator;
    }

    @Override
    protected Representation get() {
        return pageToProvideUsernameForPasswordReset(webResourceLoader, getReference());
    }

    private static Representation pageToProvideUsernameForPasswordReset(final IWebResourceLoader webResourceLoader, final Reference reference) {
        try {
            return createRepresentation(webResourceLoader, TEXT_HTML, FILE_APP_LOGIN_INITIATE_RESET_HTML, reference.getRemainingPart());
        } catch (final Exception ex) {
            LoginInitiateResetResource.LOGGER.fatal(ex);
            throw new IllegalStateException(ex);
        }
    }
    
    @Post
    public void initiateLoginReset(final Representation entity) {
        final long startTime = System.nanoTime();
        try {
            passwordResetInitiator.initiate(new Form(entity).getValues(PARAM_USERNAME_OR_EMAIL));
            getResponse().setEntity(new JsonRepresentation("{\"msg\": \"Reset password email is probably sent.\"}"));
        } catch (final Exception ex) {
            LOGGER.fatal(ex);
            getResponse().setEntity(new JsonRepresentation("{\"msg\": \"There was an error when attempting to request a password reset.\"}"));
            getResponse().setStatus(Status.SERVER_ERROR_INTERNAL);
        } finally {
            sleepUninterruptibly(RESPONSE_TIME.minusNanos(System.nanoTime() - startTime));
        }
    }

}
