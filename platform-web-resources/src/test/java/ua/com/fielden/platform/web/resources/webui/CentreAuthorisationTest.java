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
import ua.com.fielden.platform.sample.domain.TgVehicle;
import ua.com.fielden.platform.sample.domain.TgVehicleMake;
import ua.com.fielden.platform.sample.domain.TgVehicleModel;
import ua.com.fielden.platform.security.ISecurityToken;
import ua.com.fielden.platform.security.provider.ISecurityTokenProvider;
import ua.com.fielden.platform.security.tokens.persistent.TgVehicle_CanRead_price_Token;
import ua.com.fielden.platform.security.tokens.user.UserRole_CanRead_Token;
import ua.com.fielden.platform.security.user.SecurityRoleAssociation;
import ua.com.fielden.platform.security.user.SecurityRoleAssociationCo;
import ua.com.fielden.platform.security.user.User;
import ua.com.fielden.platform.security.user.UserAndRoleAssociation;
import ua.com.fielden.platform.security.user.UserRole;
import ua.com.fielden.platform.serialisation.api.ISerialiser;
import ua.com.fielden.platform.types.Money;
import ua.com.fielden.platform.ui.menu.MiWithConfigurationSupport;
import ua.com.fielden.platform.web.factories.webui.CriteriaResourceFactory;
import ua.com.fielden.platform.web.resources.webui.test_entities.MiTgVehicle;
import ua.com.fielden.platform.web_api.IWebApi;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.math.BigDecimal;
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

/// A test case for authorisation of requests to run, page and refresh a centre in the main menu, and of the totals in their results.
///
/// Each user has one role, and is named after the tokens granted to that role.
/// Requests are handled by [CriteriaResource], including the execution of queries, as reading is authorised by both.
///
public class CentreAuthorisationTest extends AbstractEntityCentreConfigTestCase {

    private static final String
            USER_WITH_MENU_ITEM_ACCESS = "USER_WITH_MENU_ITEM_ACCESS",
            USER_WITH_READING_ACCESS = "USER_WITH_READING_ACCESS",
            USER_WITH_BOTH = "USER_WITH_BOTH",
            USER_WITH_VEHICLES = "USER_WITH_VEHICLES",
            USER_WITH_VEHICLES_AND_PRICES = "USER_WITH_VEHICLES_AND_PRICES";

    private static final int PAGE_CAPACITY = 2;

    private static final List<String> TOTALS_OF_VEHICLES = List.of("total_count", "sum_price", "max_price", "sum_purchase_price");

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
        asUser(USER_WITH_MENU_ITEM_ACCESS, () -> {
            openCentreOfRoles();

            assertThat(roles(send(run()))).containsExactly("ROLE_1", "ROLE_2");
            assertThat(roles(send(navigateToPage(1)))).containsExactly("ROLE_3", "ROLE_4");
            assertThat(roles(send(refreshPage(1)))).containsExactly("ROLE_3", "ROLE_4");
        });
    }

    @Test
    public void role_with_the_reading_token_but_without_the_access_token_of_the_menu_item_cannot_run_the_centre() {
        asUser(USER_WITH_READING_ACCESS, () -> {
            openCentreOfRoles();

            assertDeniedByMenuItemAccessToken(send(run()));
        });
    }

    @Test
    public void centre_cannot_be_run_paged_or_refreshed_after_the_access_token_is_revoked_even_if_reading_is_granted() {
        asUser(USER_WITH_BOTH, () -> {
            openCentreOfRoles();
            assertThat(roles(send(run()))).hasSize(PAGE_CAPACITY);

            revokeMenuItemAccessToken();

            assertDeniedByMenuItemAccessToken(send(navigateToPage(1)));
            assertDeniedByMenuItemAccessToken(send(refreshPage(1)));
            assertDeniedByMenuItemAccessToken(send(run()));
        });
    }

    @Test
    public void web_api_is_authorised_by_the_reading_token_regardless_of_the_access_token_of_the_menu_item() {
        asUser(USER_WITH_READING_ACCESS, () ->
                assertThat(executeWebApiQuery()).doesNotContainKey("errors"));

        asUser(USER_WITH_MENU_ITEM_ACCESS, () ->
                assertThat(executeWebApiQuery().get("errors")).asString().contains(deniedBy(UserRole_CanRead_Token.class)));
    }

    @Test
    public void totals_are_provided_for_all_columns_if_the_user_may_read_them() {
        asUser(USER_WITH_VEHICLES_AND_PRICES, () -> {
            for (final var customObject : List.of(run(), refreshPage(0), runAll(), refreshAll())) {
                final var result = send(MiTgVehicle.class, customObject);
                assertThat(namesOfTotals(result)).as("Totals for %s", customObject).isEqualTo(TOTALS_OF_VEHICLES);
                assertThat(total(result, "sum_price")).as("Sum for %s", customObject).isEqualByComparingTo("60");
            }
        });
    }

    @Test
    public void totals_of_a_column_that_the_user_may_not_read_are_left_out_when_running_and_refreshing_the_centre() {
        asUser(USER_WITH_VEHICLES, () -> {
            for (final var customObject : List.of(run(), refreshPage(0), runAll(), refreshAll())) {
                final var result = send(MiTgVehicle.class, customObject);
                assertThat(availableColumns(result)).as("Columns for %s", customObject).contains("purchasePrice").doesNotContain("price");
                assertThat(namesOfTotals(result)).as("Totals for %s", customObject).containsExactly("total_count", "sum_purchase_price");
                assertThat(total(result, "sum_purchase_price")).as("Sum for %s", customObject).isEqualByComparingTo("6");
                assertThat(keys(result)).as("Vehicles for %s", customObject).containsExactly("CAR1", "CAR2", "CAR3");
            }
        });
    }

    @Override
    protected void populateDomain() {
        super.populateDomain();

        createUserWithRole(USER_WITH_MENU_ITEM_ACCESS, "ROLE_1", List.of(menuItemAccessToken()));
        createUserWithRole(USER_WITH_READING_ACCESS, "ROLE_2", List.of(UserRole_CanRead_Token.class));
        createUserWithRole(USER_WITH_BOTH, "ROLE_3", List.of(menuItemAccessToken(), UserRole_CanRead_Token.class));
        save(new_(UserRole.class, "ROLE_4", "Role").setActive(true));

        // The names of these roles do not match the criterion of the centre of roles, see `openCentreOfRoles`.
        createUserWithRole(USER_WITH_VEHICLES, "VEHICLES", List.of(menuItemAccessToken("MiTgVehicle")));
        createUserWithRole(USER_WITH_VEHICLES_AND_PRICES, "VEHICLES_AND_PRICES", List.of(menuItemAccessToken("MiTgVehicle"), TgVehicle_CanRead_price_Token.class));
        final var model = save(new_(TgVehicleModel.class, "316", "316").setMake(save(new_(TgVehicleMake.class, "MERC", "Mercedes"))));
        for (int number = 1; number <= 3; number++) {
            save(new_(TgVehicle.class, "CAR" + number, "Car").setModel(model).setPrice(new Money("" + number * 10)).setPurchasePrice(new Money("" + number)).setActive(true));
        }
    }

    private Class<? extends ISecurityToken> menuItemAccessToken() {
        return menuItemAccessToken("MiUserRole");
    }

    private Class<? extends ISecurityToken> menuItemAccessToken(final String itemType) {
        return securityTokenProvider.getTokenByName("%s_MainMenuCanAccess_Token".formatted(itemType)).orElseThrow();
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
        asUser(UNIT_TEST_USER, () -> {
            final SecurityRoleAssociationCo co$Association = co$(SecurityRoleAssociation.class);
            co$Association.removeAssociations(co$Association.findAssociationsFor(menuItemAccessToken()));
        });
    }

    /// Opens the centre of roles as the current user, with a page capacity that results in several pages.
    /// Only roles created by this test case are matched.
    ///
    private void openCentreOfRoles() {
        open(getUser(), empty()).adjustCentre(centre -> {
            centre.getFirstTick().setValue(UserRole.class, "", List.of("ROLE_*"));
            centre.getSecondTick().setPageCapacity(PAGE_CAPACITY);
        });
    }

    private static Map<String, Object> run() {
        return Map.of("@@action", "run");
    }

    /// Retrieves all entities at once, rather than a page of them.
    ///
    private static Map<String, Object> runAll() {
        return Map.of("@@action", "run", "@@retrieveAll", true);
    }

    private static Map<String, Object> refreshAll() {
        return Map.of("@@action", "refresh", "@@pageNumber", 0, "@@retrieveAll", true);
    }

    private static Map<String, Object> navigateToPage(final int pageNumber) {
        return Map.of("@@action", "navigate", "@@pageNumber", pageNumber);
    }

    private static Map<String, Object> refreshPage(final int pageNumber) {
        return Map.of("@@action", "refresh", "@@pageNumber", pageNumber);
    }

    private JsonNode send(final Map<String, Object> customObject) {
        return send(MI_TYPE, customObject);
    }

    /// Sends a request with `customObject` to the default configuration of the centre, and returns the result.
    /// As a client does, it sends the diff string of the last run with refresh and navigate, and keeps the one that a run returns.
    ///
    private JsonNode send(final Class<? extends MiWithConfigurationSupport<?>> miType, final Map<String, Object> customObject) {
        final var customObjectWithLastRun = new HashMap<>(customObject);
        if (previouslyRunDiffString != null && !"run".equals(customObject.get("@@action"))) {
            customObjectWithLastRun.put(PREVIOUSLY_RUN_DIFF_STRING_KEY, previouslyRunDiffString);
        }
        final var contextHolder = new_(CentreContextHolder.class)
                .setCustomObject(customObjectWithLastRun)
                .setModifHolder(Map.of(VERSION, 0, "@@metaValues", Map.of()));
        final var request = new Request(
                Method.PUT,
                "https://tgdev.com/criteria/%s/default".formatted(miType.getName()),
                new InputRepresentation(new ByteArrayInputStream(serialiser.serialise(contextHolder, JACKSON)), APPLICATION_JSON));
        request.getAttributes().put("mitype", miType.getName());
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

    private static List<String> roles(final JsonNode result) {
        return keys(result);
    }

    /// The keys of the entities in a successful result, whose instance is a list with the criteria entity, the custom object with result entities, and those entities again.
    ///
    private static List<String> keys(final JsonNode result) {
        assertThat(result.path("message").asText()).isEqualTo("Successful");
        return StreamSupport.stream(result.path("instance").path(1).path("resultEntities").spliterator(), false)
                .map(entity -> entity.path(KEY).asText())
                .toList();
    }

    private static List<String> availableColumns(final JsonNode result) {
        return StreamSupport.stream(result.path("instance").path(1).path("resultConfig").path("availableColumns").spliterator(), false)
                .map(JsonNode::asText)
                .toList();
    }

    /// The names of those totals of the centre of vehicles that are present in `result`, whether or not they have values.
    ///
    private static List<String> namesOfTotals(final JsonNode result) {
        final var summary = result.path("instance").path(1).path("summary");
        assertThat(summary.isObject()).as("Summary [%s] is an entity", summary).isTrue();
        return TOTALS_OF_VEHICLES.stream().filter(summary::has).toList();
    }

    private static BigDecimal total(final JsonNode result, final String name) {
        return result.path("instance").path(1).path("summary").path(name).path("amount").decimalValue();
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
