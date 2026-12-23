package ua.com.fielden.platform.web.resources.webui;

import com.google.inject.Inject;
import org.junit.Before;
import org.junit.Test;
import org.restlet.Context;
import org.restlet.Request;
import org.restlet.Response;
import org.restlet.data.Method;
import ua.com.fielden.platform.error.Result;
import ua.com.fielden.platform.security.session.ISsoSessionController;
import ua.com.fielden.platform.security.session.IUserSession;
import ua.com.fielden.platform.security.session.UserSession;
import ua.com.fielden.platform.security.user.IUser;
import ua.com.fielden.platform.security.user.IUserProvider;
import ua.com.fielden.platform.security.user.User;
import ua.com.fielden.platform.utils.IDates;
import ua.com.fielden.platform.web.interfaces.IDeviceProvider;
import ua.com.fielden.platform.web.resources.test.AbstractWebResourceWithDaoTestCase;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.Assert.assertEquals;
import static ua.com.fielden.platform.entity.query.fluent.EntityQueryUtils.select;
import static ua.com.fielden.platform.web.security.AbstractWebResourceGuard.AUTHENTICATOR_COOKIE_NAME;

/// Tests of how [LogoutResource] uses [ISsoSessionController] when a user logs out in an application that is configured with a sign-out URI of the OP.
///
/// An application session with a session identifier (`sid`) is one started by SSO, and a session without it is a password session, for which the controller is not called.
///
public class LogoutResourceSsoTest extends AbstractWebResourceWithDaoTestCase {

    private static final String SID = "5daf08eb-9dcd-4baa-91e3-51d3daed5ba5";
    private static final String SIGN_OUT_URI = "https://op.example.org/logout?post_logout_redirect_uri=https%3A%2F%2Fapp.example.org";

    @Inject private IDeviceProvider deviceProvider;
    @Inject private IDates dates;
    @Inject private IUserProvider userProvider;

    /// The user provider is shared by all tests, and a logout clears its user.
    ///
    @Before
    public void setCurrentUser() {
        userProvider.setUsername(UNIT_TEST_USER, co(User.class));
    }

    /// A controller that records the session identifiers that its tokens are requested for.
    ///
    private static final class RecordingController implements ISsoSessionController {
        final List<String> tokensRequestedFor = new ArrayList<>();

        @Override
        public Result refresh(final String sid) {
            return Result.successful();
        }

        @Override
        public void invalidate(final String sid) {
        }

        @Override
        public Optional<Tokens> tokens(final String sid) {
            tokensRequestedFor.add(String.valueOf(sid));
            return Optional.of(new Tokens("id-token-of-" + sid, "refresh-token", "access-token"));
        }
    }

    private Response logout(final UserSession session, final ISsoSessionController controller) {
        final var request = new Request(Method.GET, "http://localhost/logout");
        request.getCookies().add(AUTHENTICATOR_COOKIE_NAME, session.getAuthenticator().orElseThrow().toString());
        final var response = new Response(request);
        final IUser coUser = co$(User.class);
        final IUserSession coUserSession = co$(UserSession.class);
        new LogoutResource(null, userProvider, coUser, coUserSession, controller, "localhost", "/", deviceProvider, dates, Optional.of(SIGN_OUT_URI), new Context(), request, response).logout();
        return response;
    }

    private int countSessionsOf(final User user) {
        return co(UserSession.class).count(select(UserSession.class).where().prop(UserSession.USER).eq().val(user).model());
    }

    @Test
    public void tokens_are_not_requested_upon_logout_of_a_password_session() {
        final User user = userProvider.getUser();
        final IUserSession coUserSession = co$(UserSession.class);
        final UserSession session = coUserSession.newSession(user, true, null);
        final var controller = new RecordingController();

        final var response = logout(session, controller);

        assertThat(controller.tokensRequestedFor).isEmpty();
        assertEquals(SIGN_OUT_URI, response.getLocationRef().toString());
        assertEquals(0, countSessionsOf(user));
    }

    @Test
    public void id_token_is_passed_to_the_OP_as_a_hint_upon_logout_of_an_sso_session() {
        final User user = userProvider.getUser();
        final IUserSession coUserSession = co$(UserSession.class);
        final UserSession session = coUserSession.newSession(user, true, SID);
        final var controller = new RecordingController();

        final var response = logout(session, controller);

        assertThat(controller.tokensRequestedFor).containsExactly(SID);
        assertEquals(SIGN_OUT_URI + "&id_token_hint=id-token-of-" + SID, response.getLocationRef().toString());
        assertEquals(0, countSessionsOf(user));
    }

    /// The sessions of the user were ended (e.g., by resetting the password), and the user has logged in on one device since.
    /// The other device still shows the application, where the user logs out.
    ///
    @Test
    public void logout_with_a_session_that_was_ended_before_does_not_end_other_sessions() {
        final User user = userProvider.getUser();
        final IUserSession coUserSession = co$(UserSession.class);
        final UserSession ended = coUserSession.newSession(user, true, null);
        coUserSession.clearAll(user);
        coUserSession.newSession(user, true, null);

        logout(ended, new RecordingController());

        assertEquals(1, countSessionsOf(user));
    }

}
