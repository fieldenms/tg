package ua.com.fielden.platform.web.factories.webui;

import com.google.inject.Injector;
import org.joda.time.DateTime;
import org.junit.Test;
import org.restlet.Context;
import org.restlet.Request;
import org.restlet.Response;
import org.restlet.Restlet;
import org.restlet.data.Form;
import org.restlet.data.Method;
import org.restlet.data.Reference;
import org.restlet.data.Status;
import org.restlet.engine.application.DecodeRepresentation;
import org.restlet.routing.VirtualHost;
import ua.com.fielden.platform.error.Result;
import ua.com.fielden.platform.security.user.IAuthenticationModel;
import ua.com.fielden.platform.security.user.IUser;
import ua.com.fielden.platform.security.user.IUserProvider;
import ua.com.fielden.platform.security.user.User;
import ua.com.fielden.platform.utils.IUniversalConstants;
import ua.com.fielden.platform.web.resources.RestServerUtil;
import ua.com.fielden.platform.web.resources.test.AbstractWebResourceWithDaoTestCase;
import ua.com.fielden.platform.web.resources.webui.LoginCompleteResetResource;
import ua.com.fielden.platform.web.resources.webui.LoginInitiateResetResource;
import ua.com.fielden.platform.web.resources.webui.LoginResource;

import java.io.IOException;
import java.util.List;
import java.util.regex.Pattern;

import static org.junit.Assert.*;
import static ua.com.fielden.platform.web.filters.CsrfProtectionFilter.HEADER_SEC_FETCH_SITE;
import static ua.com.fielden.platform.web.filters.CsrfProtectionFilter.SEC_FETCH_SITE_SAME_ORIGIN;

/// Tests which paths lead to the login and password reset resources if these are attached to a host as in applications.
///
public class LoginResourceFactoriesPathTest extends AbstractWebResourceWithDaoTestCase {

    private static final String HOST = "https://tgdev.com";

    /// What can follow the path of a resource in requests that should not reach it.
    ///
    private static final List<String> CONTINUATIONS = List.of("x", ".", ";x", "%20", "%3Fx", "/x", "//", "/.", "/x?auth=RSO");

    /// A username with characters that have a meaning in links, or in the page for a new password.
    ///
    private static final String USERNAME = "JO O'SMITH/50%?;#@COMPANY.COM";

    private final VirtualHost host = hostWithLoginResources();

    @Test
    public void login_resource_is_reached_only_by_its_path_with_an_optional_trailing_slash() {
        assertReachedOnlyByItsPath(LoginResource.BINDING_PATH);
    }

    @Test
    public void resource_that_initiates_password_reset_is_reached_only_by_its_path_with_an_optional_trailing_slash() {
        assertReachedOnlyByItsPath(LoginInitiateResetResource.BINDING_PATH);
    }

    @Test
    public void resource_that_completes_password_reset_is_reached_only_by_a_reset_link_with_an_optional_trailing_slash() throws IOException {
        final String resetUuid = assignResetUuid(USERNAME);
        final String path = "/reset_password/" + resetUuid;
        for (final String suffix : List.of("", "/", "?x=1", "/?x=1")) {
            assertPageForNewPassword(resetUuid, get(path + suffix));
        }
        assertRejected(path, "/x");
        assertRejected(path, "//");
    }

    private void assertReachedOnlyByItsPath(final String path) {
        for (final String suffix : List.of("", "/", "?auth=RSO", "/?auth=RSO", "?next=/x/y")) {
            assertEquals(suffix, Status.SUCCESS_OK, get(path + suffix).getStatus());
            // Whatever the outcome is for an unknown user, it comes from the resource.
            assertNotNull(suffix, post(path + suffix).getEntity());
        }
        CONTINUATIONS.forEach(continuation -> assertRejected(path, continuation));
    }

    private void assertRejected(final String path, final String continuation) {
        for (final Response response : List.of(get(path + continuation), post(path + continuation))) {
            assertEquals(continuation, Status.CLIENT_ERROR_NOT_FOUND, response.getStatus());
            assertNull("The resource should not be reached with [%s].".formatted(continuation), response.getEntity());
        }
    }

    /// Asserts that `response` has the page to provide a new password with `resetUuid`, rather than the one that reports an expired link.
    ///
    private static void assertPageForNewPassword(final String resetUuid, final Response response) throws IOException {
        assertNotNull(resetUuid, response.getEntity());
        final String page = new DecodeRepresentation(response.getEntity()).getText();
        // The value of the input ends with the first apostrophe, as in a browser.
        final var uuidInput = Pattern.compile("<input name='uuid' type='hidden' value='([^']*)'").matcher(page);
        assertTrue("The page should have an input with the reset UUID.", uuidInput.find());
        assertEquals(resetUuid, uuidInput.group(1));
    }

    private Response get(final String path) {
        return handle(new Request(Method.GET, HOST + path));
    }

    private Response post(final String path) {
        final var form = new Form();
        form.add("username", "UNKNOWN_USER");
        form.add("passwd", "invalid password");
        final var request = new Request(Method.POST, HOST + path, form.getWebRepresentation());
        request.getHeaders().add(HEADER_SEC_FETCH_SITE, SEC_FETCH_SITE_SAME_ORIGIN);
        return handle(request);
    }

    /// Handles `request` with the current user restored afterwards, as the password reset resources clear it.
    ///
    private Response handle(final Request request) {
        request.getResourceRef().setBaseRef(new Reference(HOST));
        final var response = new Response(request);
        asUser(getInstance(IUserProvider.class).getUsername().orElseThrow(), () -> host.handle(request, response));
        return response;
    }

    private VirtualHost hostWithLoginResources() {
        // An authentication model is bound by applications; this one rejects all login attempts.
        final Injector injector = getInstance(Injector.class).createChildInjector(
                binder -> binder.bind(IAuthenticationModel.class).toInstance((username, password) -> Result.failure("Invalid credentials.")));
        final var host = new VirtualHost(new Context());
        host.attach(LoginResource.BINDING_PATH, new LoginResourceFactory(getInstance(RestServerUtil.class), injector));
        host.attach(LoginInitiateResetResource.BINDING_PATH, new LoginInitiateResetResourceFactory(injector));
        host.attach(LoginCompleteResetResource.BINDING_PATH, new LoginCompleteResetResourceFactory(injector, "demo secret"));
        host.attach("/", new Restlet() {
            @Override
            public void handle(final Request request, final Response response) {
                fail("The path [%s] should lead to one of the login resources.".formatted(request.getResourceRef()));
            }
        });
        return host;
    }

    private String assignResetUuid(final String username) {
        final DateTime expirationTime = getInstance(IUniversalConstants.class).serverNow().plusMinutes(15);
        return this.<IUser, User>co$(User.class).assignPasswordResetUuid(username, expirationTime.toDate()).orElseThrow().value();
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

        save(new_(User.class, User.system_users.SU.name()).setBase(true).setEmail("SU@company.com").setActive(true));
        save(new_(User.class, USERNAME).setBase(true).setEmail("JO.SMITH@company.com").setActive(true));
    }

}
