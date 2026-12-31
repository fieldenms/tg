package ua.com.fielden.platform.web.resources.webui;

import org.junit.Test;
import org.restlet.Request;
import org.restlet.Response;
import org.restlet.data.Form;
import org.restlet.data.Method;
import org.restlet.data.Status;
import ua.com.fielden.platform.entity.factory.ICompanionObjectFinder;
import ua.com.fielden.platform.security.user.IUser;
import ua.com.fielden.platform.security.user.IUserProvider;
import ua.com.fielden.platform.security.user.PasswordResetUuid;
import ua.com.fielden.platform.security.user.User;
import ua.com.fielden.platform.utils.IDates;
import ua.com.fielden.platform.utils.IUniversalConstants;
import ua.com.fielden.platform.web.app.IWebResourceLoader;
import ua.com.fielden.platform.web.interfaces.IDeviceProvider;
import ua.com.fielden.platform.web.resources.test.AbstractWebResourceWithDaoTestCase;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executor;
import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.Assert.assertEquals;
import static ua.com.fielden.platform.web.resources.webui.LoginInitiateResetResource.PARAM_USERNAME_OR_EMAIL;
import static ua.com.fielden.platform.web.resources.webui.LoginInitiateResetResource.RESPONSE_TIME;

/// Tests that the response of [LoginInitiateResetResource] does not disclose whether a user exists.
///
public class LoginInitiateResetResourceTest extends AbstractWebResourceWithDaoTestCase {

    private static final String MSG_PROBABLY_SENT = "{\"msg\": \"Reset password email is probably sent.\"}";

    @Test
    public void response_is_the_same_for_a_user_and_users_with_the_same_email_address_and_a_user_in_cooldown_and_an_unknown_user_and_does_not_wait_for_the_reset() throws Exception {
        final List<Runnable> queue = new ArrayList<>();
        final var initiator = newInitiator(_ -> {}, queue::add);

        assertProbablySent(post(initiator, "USER1"));
        assertEquals("The reset should be left to the executor.", 1, queue.size());

        assertProbablySent(post(initiator, "USER1"));
        assertProbablySent(post(initiator, "UNKNOWN"));
        assertEquals(1, queue.size());

        assertProbablySent(post(initiator, "BASE@company.com"));
        assertEquals("There should be a reset for each user with the same email address.", 3, queue.size());
    }

    /// The time should not tell why a request failed.
    ///
    @Test
    public void failure_to_look_up_users_is_reported_after_the_same_time() throws Exception {
        final var initiator = new PasswordResetInitiator(
                getInstance(ICompanionObjectFinder.class), getInstance(IUserProvider.class), getInstance(IUniversalConstants.class), new PasswordResetCooldown(), _ -> {}, Runnable::run)
        {
            @Override
            public void initiate(final String usernameOrEmail) {
                throw new IllegalStateException("The database is not available.");
            }
        };

        final var timedResponse = post(initiator, "USER1");
        assertEquals(Status.SERVER_ERROR_INTERNAL, timedResponse.response().getStatus());
        assertThat(timedResponse.response().getEntity().getText()).contains("There was an error").doesNotContain("database");
        assertThat(timedResponse.time()).isGreaterThanOrEqualTo(RESPONSE_TIME);
    }

    @Test
    public void response_is_the_same_if_the_link_cannot_be_sent() throws Exception {
        final IUserProvider up = getInstance(IUserProvider.class);
        final List<PasswordResetUuid> attempts = new ArrayList<>();
        final var initiator = newInitiator(
                resetUuid -> {
                    attempts.add(resetUuid);
                    throw new IllegalStateException("The mail server is not available.");
                },
                Runnable::run);

        final User currUser = up.getUser();
        try {
            assertProbablySent(post(initiator, "USER1"));
        } finally {
            up.setUser(currUser);
        }
        assertEquals("Invalid conditions of this test: there should be an attempt to send a link.", 1, attempts.size());
    }

    private record TimedResponse(Response response, Duration time) {}

    private static void assertProbablySent(final TimedResponse timedResponse) throws Exception {
        assertEquals(Status.SUCCESS_OK, timedResponse.response().getStatus());
        assertEquals(MSG_PROBABLY_SENT, timedResponse.response().getEntity().getText());
        assertThat(timedResponse.time()).isGreaterThanOrEqualTo(RESPONSE_TIME);
    }

    private TimedResponse post(final PasswordResetInitiator initiator, final String usernameOrEmail) {
        final var form = new Form();
        form.add(PARAM_USERNAME_OR_EMAIL, usernameOrEmail);
        final var request = new Request(Method.POST, "https://tgdev.com" + LoginInitiateResetResource.BINDING_PATH, form.getWebRepresentation());
        final var response = new Response(request);
        final var resource = new LoginInitiateResetResource(
                getInstance(IWebResourceLoader.class), initiator, getInstance(IDeviceProvider.class), getInstance(IDates.class), null, request, response);
        final long startTime = System.nanoTime();
        resource.initiateLoginReset(request.getEntity());
        return new TimedResponse(response, Duration.ofNanos(System.nanoTime() - startTime));
    }

    private PasswordResetInitiator newInitiator(final Consumer<PasswordResetUuid> emailSender, final Executor executor) {
        return new PasswordResetInitiator(
                getInstance(ICompanionObjectFinder.class), getInstance(IUserProvider.class), getInstance(IUniversalConstants.class), new PasswordResetCooldown(), emailSender, executor);
    }

    @Override
    public boolean saveDataPopulationScriptToFile() {
        return false;
    }

    @Override
    public boolean useSavedDataPopulationScript() {
        return false;
    }

    @Override
    protected void populateDomain() {
        super.populateDomain();

        final IUser coUser = co$(User.class);
        coUser.save(new_(User.class, User.system_users.SU.name()).setBase(true).setEmail("SU@company.com").setActive(true));
        coUser.save(new_(User.class, "USER1").setBase(true).setEmail("USER1@company.com").setActive(true));
        coUser.save(new_(User.class, "BASE1").setBase(true).setEmail("base@company.com").setActive(true));
        coUser.save(new_(User.class, "BASE2").setBase(true).setEmail("base@company.com").setActive(true));
    }

}
