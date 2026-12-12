package ua.com.fielden.platform.web.resources.webui;

import com.google.inject.Inject;
import org.junit.Test;
import org.restlet.Request;
import org.restlet.Response;
import org.restlet.data.Method;
import org.restlet.data.Status;
import ua.com.fielden.platform.security.IAuthorisationModel;
import ua.com.fielden.platform.security.provider.ISecurityTokenProvider;
import ua.com.fielden.platform.security.user.IUserProvider;
import ua.com.fielden.platform.security.user.SecurityRoleAssociation;
import ua.com.fielden.platform.security.user.SecurityRoleAssociationCo;
import ua.com.fielden.platform.security.user.User;
import ua.com.fielden.platform.security.user.UserAndRoleAssociation;
import ua.com.fielden.platform.security.user.UserRole;
import ua.com.fielden.platform.utils.IDates;
import ua.com.fielden.platform.web.app.IWebResourceLoader;
import ua.com.fielden.platform.web.app.IWebUiConfig;
import ua.com.fielden.platform.web.factories.webui.CustomViewResourceFactory;
import ua.com.fielden.platform.web.interfaces.IDeviceProvider;
import ua.com.fielden.platform.web.resources.RestServerUtil;
import ua.com.fielden.platform.web.resources.test.AbstractWebResourceWithDaoTestCase;

import java.io.IOException;
import java.util.List;
import java.util.zip.GZIPInputStream;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

/// A test case for authorisation of loading custom views.
///
public class CustomViewResourceTest extends AbstractWebResourceWithDaoTestCase {

    private static final String
            VIEW_IN_MAIN_MENU = "custom-view-in-main-menu",
            VIEW_OUTSIDE_MAIN_MENU = "custom-view-outside-main-menu",
            USER_WITH_ACCESS = "USER_WITH_ACCESS",
            USER_WITHOUT_ACCESS = "USER_WITHOUT_ACCESS";

    @Inject private IWebUiConfig webUiConfig;
    @Inject private IWebResourceLoader webResourceLoader;
    @Inject private RestServerUtil restUtil;
    @Inject private IAuthorisationModel authorisationModel;
    @Inject private ISecurityTokenProvider securityTokenProvider;
    @Inject private IDeviceProvider deviceProvider;
    @Inject private IDates dates;

    @Test
    public void view_in_the_main_menu_is_loaded_if_the_access_token_of_its_menu_item_is_granted() throws IOException {
        final var response = loadAs(USER_WITH_ACCESS, VIEW_IN_MAIN_MENU);

        assertEquals(Status.SUCCESS_OK, response.getStatus());
        assertTrue(content(response).contains("The content of [%s].".formatted(VIEW_IN_MAIN_MENU)));
    }

    @Test
    public void view_in_the_main_menu_is_not_loaded_if_the_access_token_of_its_menu_item_is_not_granted() throws IOException {
        final var response = loadAs(USER_WITHOUT_ACCESS, VIEW_IN_MAIN_MENU);

        assertEquals(Status.CLIENT_ERROR_FORBIDDEN, response.getStatus());
        assertTrue(content(response).contains("Permission denied due to token [Main Menu: Custom View Can Access] restriction."));
    }

    @Test
    public void view_outside_of_the_main_menu_is_loaded_without_authorisation() throws IOException {
        final var response = loadAs(USER_WITHOUT_ACCESS, VIEW_OUTSIDE_MAIN_MENU);

        assertEquals(Status.SUCCESS_OK, response.getStatus());
        assertTrue(content(response).contains("The content of [%s].".formatted(VIEW_OUTSIDE_MAIN_MENU)));
    }

    @Override
    protected void populateDomain() {
        super.populateDomain();

        final var role = save(new_(UserRole.class, "ROLE", "Role").setActive(true));
        final SecurityRoleAssociationCo co$Association = co$(SecurityRoleAssociation.class);
        co$Association.addAssociations(List.of(
                co$Association.new_().setRole(role).setSecurityToken(securityTokenProvider.getTokenByName("CustomViewInMainMenu_MainMenuCanAccess_Token").orElseThrow())));
        save(new_composite(UserAndRoleAssociation.class, createUser(USER_WITH_ACCESS), role));
        createUser(USER_WITHOUT_ACCESS);
    }

    private User createUser(final String username) {
        return save(new_(User.class, username).setBase(true).setEmail(username + "@unit-test.software").setActive(true));
    }

    private Response loadAs(final String username, final String viewName) {
        getInstance(IUserProvider.class).setUser(co(User.class).findByKey(username));
        final var request = new Request(Method.GET, "https://tgdev.com/custom_view/" + viewName);
        request.getAttributes().put("viewName", viewName);
        final var response = new Response(request);
        new CustomViewResourceFactory(webUiConfig, webResourceLoader, restUtil, authorisationModel, securityTokenProvider, deviceProvider, dates).handle(request, response);
        return response;
    }

    private static String content(final Response response) throws IOException {
        return new String(new GZIPInputStream(response.getEntity().getStream()).readAllBytes(), UTF_8);
    }

}
