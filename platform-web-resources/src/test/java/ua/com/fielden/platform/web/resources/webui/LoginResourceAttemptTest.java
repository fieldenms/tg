package ua.com.fielden.platform.web.resources.webui;

import com.google.inject.Inject;
import org.junit.Test;
import org.restlet.Context;
import org.restlet.Request;
import org.restlet.Response;
import org.restlet.data.Form;
import org.restlet.data.Method;
import org.restlet.data.Status;
import ua.com.fielden.platform.error.Result;
import ua.com.fielden.platform.security.exceptions.PasswordHasherBusyException;
import ua.com.fielden.platform.security.session.UserSession;
import ua.com.fielden.platform.security.user.IAuthenticationModel;
import ua.com.fielden.platform.security.user.IUserProvider;
import ua.com.fielden.platform.security.user.User;
import ua.com.fielden.platform.utils.IDates;
import ua.com.fielden.platform.utils.IUniversalConstants;
import ua.com.fielden.platform.web.interfaces.IDeviceProvider;
import ua.com.fielden.platform.web.resources.test.AbstractWebResourceWithDaoTestCase;

import java.io.IOException;

import static org.junit.Assert.assertEquals;
import static org.restlet.data.Status.*;

/// Tests of [LoginResource] for login attempts.
///
public class LoginResourceAttemptTest extends AbstractWebResourceWithDaoTestCase {

    @Inject private IDeviceProvider deviceProvider;
    @Inject private IDates dates;
    @Inject private IUserProvider userProvider;
    @Inject private IUniversalConstants constants;

    private final LoginAttemptTracker attemptTracker = new LoginAttemptTracker();

    @Test
    public void attempt_is_refused_if_too_many_passwords_are_being_hashed() throws IOException {
        final Response response = attempt((_, _) -> { throw new PasswordHasherBusyException("The server is busy. Please try again."); });

        assertEquals(SERVER_ERROR_SERVICE_UNAVAILABLE, response.getStatus());
        assertEquals("{\"msg\": \"The server is busy. Please try again.\"}", response.getEntity().getText());
    }

    @Test
    public void refused_attempts_are_not_counted_as_failed_ones() {
        for (int i = 0; i < 10; i++) {
            assertStatus(SERVER_ERROR_SERVICE_UNAVAILABLE, (_, _) -> { throw new PasswordHasherBusyException("Busy."); });
        }

        // Only the third failed attempt blocks the user.
        assertStatus(CLIENT_ERROR_BAD_REQUEST, (_, _) -> Result.failure("Not recognised."));
        assertStatus(CLIENT_ERROR_BAD_REQUEST, (_, _) -> Result.failure("Not recognised."));
        assertStatus(CLIENT_ERROR_PRECONDITION_FAILED, (_, _) -> Result.failure("Not recognised."));
    }

    private void assertStatus(final Status expected, final IAuthenticationModel authenticationModel) {
        assertEquals(expected, attempt(authenticationModel).getStatus());
    }

    /// Attempts to log in, with the credentials checked by `authenticationModel`.
    ///
    private Response attempt(final IAuthenticationModel authenticationModel) {
        final var request = new Request(Method.POST, "https://tgdev.com/login");
        final var response = new Response(request);
        final var form = new Form();
        form.add("username", "USER1");
        form.add("passwd", "a password");
        new LoginResource(new byte[0], new byte[0], "tgdev.com", "/", constants, authenticationModel, userProvider, co$(User.class), co$(UserSession.class),
                          null /* restUtil */, attemptTracker, null /* accountLockout */, deviceProvider, dates, new Context(), request, response)
                .tryLogin(form.getWebRepresentation());
        return response;
    }

}
