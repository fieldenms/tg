package ua.com.fielden.platform.web.resources.webui;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.google.inject.Inject;
import com.google.inject.Injector;
import org.junit.Before;
import org.junit.Test;
import org.restlet.Context;
import org.restlet.Request;
import org.restlet.Response;
import org.restlet.data.Method;
import org.restlet.representation.InputRepresentation;
import ua.com.fielden.platform.entity.functional.centre.CentreContextHolder;
import ua.com.fielden.platform.security.ISecurityToken;
import ua.com.fielden.platform.security.provider.ISecurityTokenProvider;
import ua.com.fielden.platform.security.tokens.user.UserRole_CanRead_Token;
import ua.com.fielden.platform.security.user.IUserProvider;
import ua.com.fielden.platform.security.user.SecurityRoleAssociation;
import ua.com.fielden.platform.security.user.SecurityRoleAssociationCo;
import ua.com.fielden.platform.security.user.User;
import ua.com.fielden.platform.security.user.UserAndRoleAssociation;
import ua.com.fielden.platform.security.user.UserRole;
import ua.com.fielden.platform.serialisation.api.ISerialiser;
import ua.com.fielden.platform.web.factories.webui.CriteriaResourceFactory;
import ua.com.fielden.platform.web_api.IWebApi;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.StreamSupport;
import java.util.zip.GZIPInputStream;

import static java.util.Optional.empty;
import static org.assertj.core.api.Assertions.assertThat;
import static org.restlet.data.MediaType.APPLICATION_JSON;
import static ua.com.fielden.platform.entity.AbstractEntity.KEY;
import static ua.com.fielden.platform.entity.AbstractEntity.VERSION;
import static ua.com.fielden.platform.security.SecurityTokenInfoUtils.shortDesc;
import static ua.com.fielden.platform.serialisation.api.SerialiserEngines.JACKSON;
import static ua.com.fielden.platform.web.interfaces.DeviceProfile.DESKTOP;
import static ua.com.fielden.platform.web.resources.webui.CentreResourceUtils.PREVIOUSLY_RUN_DIFF_STRING;
import static ua.com.fielden.platform.web.resources.webui.CentreResourceUtils.PREVIOUSLY_RUN_DIFF_STRING_KEY;

/// A test case for authorisation of requests to run, page and refresh a centre in the main menu.
///
/// Each user has one role, and is named after the tokens granted to that role.
/// Requests are handled by [CriteriaResource], including the execution of queries, as reading is authorised by both.
///
public class CentreAuthorisationTest extends AbstractEntityCentreConfigTestCase {

    private static final String
            USER_WITH_MENU_ITEM_ACCESS = "USER_WITH_MENU_ITEM_ACCESS",
            USER_WITH_READING_ACCESS = "USER_WITH_READING_ACCESS",
            USER_WITH_BOTH = "USER_WITH_BOTH";

    private static final int PAGE_CAPACITY = 2;

    @Inject private Injector injector;
    @Inject private ISerialiser serialiser;
    @Inject private ISecurityTokenProvider securityTokenProvider;

    /// The diff string of the last run, which a client keeps and sends with refresh and navigate, see [#send(Map)].
    ///
    private String previouslyRunDiffString;

    @Before
    public void useDesktop() {
        on(DESKTOP);
    }

    @Test
    public void role_with_only_the_access_token_of_the_menu_item_runs_pages_and_refreshes_the_centre() {
        openAs(USER_WITH_MENU_ITEM_ACCESS);

        assertThat(roles(send(run()))).containsExactly("ROLE_1", "ROLE_2");
        assertThat(roles(send(navigateToPage(1)))).containsExactly("ROLE_3", "ROLE_4");
        assertThat(roles(send(refreshPage(1)))).containsExactly("ROLE_3", "ROLE_4");
    }

    @Test
    public void role_with_the_reading_token_but_without_the_access_token_of_the_menu_item_cannot_run_the_centre() {
        openAs(USER_WITH_READING_ACCESS);

        assertDeniedByMenuItemAccessToken(send(run()));
    }

    @Test
    public void centre_cannot_be_run_paged_or_refreshed_after_the_access_token_is_revoked_even_if_reading_is_granted() {
        openAs(USER_WITH_BOTH);
        assertThat(roles(send(run()))).hasSize(PAGE_CAPACITY);

        revokeMenuItemAccessToken();

        assertDeniedByMenuItemAccessToken(send(navigateToPage(1)));
        assertDeniedByMenuItemAccessToken(send(refreshPage(1)));
        assertDeniedByMenuItemAccessToken(send(run()));
    }

    @Test
    public void web_api_is_authorised_by_the_reading_token_regardless_of_the_access_token_of_the_menu_item() {
        getInstance(IUserProvider.class).setUser(findUser(USER_WITH_READING_ACCESS));
        assertThat(executeWebApiQuery()).doesNotContainKey("errors");

        getInstance(IUserProvider.class).setUser(findUser(USER_WITH_MENU_ITEM_ACCESS));
        assertThat(executeWebApiQuery().get("errors")).asString().contains(deniedBy(UserRole_CanRead_Token.class));
    }

    @Override
    protected void populateDomain() {
        super.populateDomain();

        createUserWithRole(USER_WITH_MENU_ITEM_ACCESS, "ROLE_1", List.of(menuItemAccessToken()));
        createUserWithRole(USER_WITH_READING_ACCESS, "ROLE_2", List.of(UserRole_CanRead_Token.class));
        createUserWithRole(USER_WITH_BOTH, "ROLE_3", List.of(menuItemAccessToken(), UserRole_CanRead_Token.class));
        save(new_(UserRole.class, "ROLE_4", "Role").setActive(true));
    }

    private Class<? extends ISecurityToken> menuItemAccessToken() {
        return securityTokenProvider.getTokenByName("MiUserRole_MainMenuCanAccess_Token").orElseThrow();
    }

    private void createUserWithRole(final String username, final String roleName, final List<Class<? extends ISecurityToken>> tokens) {
        final var role = save(new_(UserRole.class, roleName, "Role").setActive(true));
        final SecurityRoleAssociationCo co$Association = co$(SecurityRoleAssociation.class);
        co$Association.addAssociations(tokens.stream().map(token -> co$Association.new_().setRole(role).setSecurityToken(token)).toList());
        save(new_composite(UserAndRoleAssociation.class, save(newUser(username, null)), role));
    }

    /// Revokes the access token of the menu item from all roles, as an administrator would do.
    ///
    private void revokeMenuItemAccessToken() {
        final var userProvider = getInstance(IUserProvider.class);
        final var currentUser = userProvider.getUser();
        userProvider.setUser(findUser(UNIT_TEST_USER));
        final SecurityRoleAssociationCo co$Association = co$(SecurityRoleAssociation.class);
        co$Association.removeAssociations(co$Association.findAssociationsFor(menuItemAccessToken()));
        userProvider.setUser(currentUser);
    }

    /// Opens the centre as the specified user, with a page capacity that results in several pages.
    /// Only roles created by this test case are matched.
    ///
    private void openAs(final String username) {
        final var user = findUser(username);
        getInstance(IUserProvider.class).setUser(user);
        open(user, empty()).adjustCentre(centre -> {
            centre.getFirstTick().setValue(UserRole.class, "", List.of("ROLE_*"));
            centre.getSecondTick().setPageCapacity(PAGE_CAPACITY);
        });
    }

    private static Map<String, Object> run() {
        return Map.of("@@action", "run");
    }

    private static Map<String, Object> navigateToPage(final int pageNumber) {
        return Map.of("@@action", "navigate", "@@pageNumber", pageNumber);
    }

    private static Map<String, Object> refreshPage(final int pageNumber) {
        return Map.of("@@action", "refresh", "@@pageNumber", pageNumber);
    }

    /// Sends a request with `customObject` to the default configuration of the centre, and returns the result.
    /// As a client does, it sends the diff string of the last run with refresh and navigate, and keeps the one that a run returns.
    ///
    private JsonNode send(final Map<String, Object> customObject) {
        final var customObjectWithLastRun = new HashMap<>(customObject);
        if (previouslyRunDiffString != null && !"run".equals(customObject.get("@@action"))) {
            customObjectWithLastRun.put(PREVIOUSLY_RUN_DIFF_STRING_KEY, previouslyRunDiffString);
        }
        final var contextHolder = new_(CentreContextHolder.class)
                .setCustomObject(customObjectWithLastRun)
                .setModifHolder(Map.of(VERSION, 0, "@@metaValues", Map.of()));
        final var request = new Request(
                Method.PUT,
                "https://tgdev.com/criteria/%s/default".formatted(MI_TYPE.getName()),
                new InputRepresentation(new ByteArrayInputStream(serialiser.serialise(contextHolder, JACKSON)), APPLICATION_JSON));
        request.getAttributes().put("mitype", MI_TYPE.getName());
        request.getAttributes().put("saveAsName", "default");
        final var response = new Response(request);

        new CriteriaResourceFactory(webUiConfig, injector).handle(request, response);

        final JsonNode result;
        try {
            result = new ObjectMapper().readTree(new GZIPInputStream(response.getEntity().getStream()));
        } catch (final IOException ex) {
            throw new IllegalStateException(ex);
        }
        final var returnedDiffString = result.path("instance").path(1).path(PREVIOUSLY_RUN_DIFF_STRING);
        if (returnedDiffString.isTextual()) {
            previouslyRunDiffString = returnedDiffString.asText();
        }
        return result;
    }

    /// The names of the roles in a successful result, whose instance is a list with the criteria entity, the custom object with result entities, and those entities again.
    ///
    private static List<String> roles(final JsonNode result) {
        assertThat(result.path("message").asText()).isEqualTo("Successful");
        return StreamSupport.stream(result.path("instance").path(1).path("resultEntities").spliterator(), false)
                .map(entity -> entity.path(KEY).asText())
                .toList();
    }

    /// Asserts that a request was denied by [CriteriaResource#authoriseCriteriaEntity], before any query was created.
    /// In this case, the result contains the criteria entity, which the client needs to update the centre.
    ///
    private void assertDeniedByMenuItemAccessToken(final JsonNode result) {
        assertThat(result.path("message").asText()).isEqualTo(deniedBy(menuItemAccessToken()));
        assertThat(result.path("instance").path(0).path("@id").asText()).contains("CentreEntityQueryCriteriaToEnhance");
    }

    private static String deniedBy(final Class<? extends ISecurityToken> token) {
        return "Permission denied due to token [%s] restriction.".formatted(shortDesc(token));
    }

    private Map<String, Object> executeWebApiQuery() {
        return getInstance(IWebApi.class).execute(Map.of("query", "{ userRole { id } }"));
    }

}
