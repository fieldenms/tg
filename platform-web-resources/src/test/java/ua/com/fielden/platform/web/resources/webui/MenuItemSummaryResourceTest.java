package ua.com.fielden.platform.web.resources.webui;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.google.inject.Inject;
import com.google.inject.Injector;
import org.junit.Before;
import org.junit.Test;
import org.restlet.Request;
import org.restlet.Response;
import org.restlet.data.Method;
import org.restlet.data.Status;
import ua.com.fielden.platform.domaintree.centre.ICentreDomainTreeManager.ICentreDomainTreeManagerAndEnhancer;
import ua.com.fielden.platform.entity.query.model.EntityResultQueryModel;
import ua.com.fielden.platform.sample.domain.TgGeneratedEntity;
import ua.com.fielden.platform.sample.domain.TgVehicle;
import ua.com.fielden.platform.sample.domain.TgVehicleMake;
import ua.com.fielden.platform.sample.domain.TgVehicleModel;
import ua.com.fielden.platform.security.ISecurityToken;
import ua.com.fielden.platform.security.provider.ISecurityTokenProvider;
import ua.com.fielden.platform.security.tokens.persistent.TgVehicle_CanRead_price_Token;
import ua.com.fielden.platform.security.tokens.user.UserRole_CanRead_Token;
import ua.com.fielden.platform.security.user.IUserProvider;
import ua.com.fielden.platform.security.user.SecurityRoleAssociation;
import ua.com.fielden.platform.security.user.SecurityRoleAssociationCo;
import ua.com.fielden.platform.security.user.User;
import ua.com.fielden.platform.security.user.UserAndRoleAssociation;
import ua.com.fielden.platform.security.user.UserRole;
import ua.com.fielden.platform.types.Money;
import ua.com.fielden.platform.ui.config.EntityCentreConfig;
import ua.com.fielden.platform.ui.menu.sample.MiTgGeneratedEntity;
import ua.com.fielden.platform.web.factories.webui.MenuItemSummaryResourceFactory;
import ua.com.fielden.platform.web.interfaces.DeviceProfile;
import ua.com.fielden.platform.web.interfaces.IDeviceProvider;
import ua.com.fielden.platform.web.resources.webui.MenuItemSummaryResource.NoValuesReason;
import ua.com.fielden.platform.web.resources.webui.test_entities.MiTgVehicle;

import java.io.IOException;
import java.math.BigDecimal;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.stream.StreamSupport;
import java.util.zip.GZIPInputStream;

import static java.util.Optional.empty;
import static java.util.Optional.of;
import static org.assertj.core.api.Assertions.assertThat;
import static ua.com.fielden.platform.dao.QueryExecutionModel.from;
import static ua.com.fielden.platform.entity.query.fluent.EntityQueryUtils.select;
import static ua.com.fielden.platform.security.SecurityTokenInfoUtils.shortDesc;
import static ua.com.fielden.platform.web.centre.CentreUpdater.*;
import static ua.com.fielden.platform.web.centre.CentreUtils.isFreshCentreChanged;
import static ua.com.fielden.platform.web.interfaces.DeviceProfile.DESKTOP;
import static ua.com.fielden.platform.web.interfaces.DeviceProfile.MOBILE;
import static ua.com.fielden.platform.web.resources.webui.AbstractWebResource.DEVICE_PROFILE_HEADER;
import static ua.com.fielden.platform.web.resources.webui.MenuItemSummaryResource.*;

/// A test case for the values of Home cards.
///
/// Users are named after the tokens granted to their roles.
/// Most tests use the centre of vehicles, which marks two of its summaries for Home.
/// Tests of configurations use the centre of user roles, which has no summaries, and tell configurations apart by the number of matching roles.
///
public class MenuItemSummaryResourceTest extends AbstractEntityCentreConfigTestCase {

    private static final String
            USER_WITH_ALL_TOKENS = "USER_WITH_ALL_TOKENS",
            USER_WITH_MENU_ITEM_ACCESS = "USER_WITH_MENU_ITEM_ACCESS",
            USER_WITH_READING_ACCESS = "USER_WITH_READING_ACCESS",
            BASE_USER = "BASE_USER";

    private static final String VEHICLES = "MiTgVehicle", USER_ROLES = "MiUserRole";

    @Inject private Injector injector;
    @Inject private ISecurityTokenProvider securityTokenProvider;

    @Before
    public void useDesktop() {
        on(DESKTOP);
    }

    ////////////////////////////////// Values //////////////////////////////////

    @Test
    public void marked_summaries_and_the_count_are_computed_for_the_criteria_of_the_configuration() {
        asUser(USER_WITH_ALL_TOKENS, () -> {
            changeVehicleCriteria(FRESH_CENTRE_NAME, centre -> centre.getFirstTick().setValue(TgVehicle.class, "", List.of("CAR1", "CAR2")));

            final var values = values(VEHICLES);

            assertThat(values.path(KEY_ITEM_TYPE).asText()).isEqualTo(VEHICLES);
            assertThat(values.path(KEY_CONFIG_TITLE).isNull()).isTrue();
            assertThat(values.path(KEY_COUNT).asInt()).isEqualTo(2);
            assertThat(aliases(values)).containsExactly("sum_price", "sum_purchase_price");

            final var sumPrice = values.path(KEY_SUMMARIES).path(0);
            assertThat(sumPrice.path(KEY_COLUMN_TITLE).asText()).isEqualTo("Price");
            assertThat(sumPrice.path(KEY_TITLE).asText()).isEqualTo("Sum");
            assertThat(sumPrice.path(KEY_DESC).asText()).isEqualTo("The total price.");
            assertThat(sumPrice.path(KEY_TYPE).asText()).isEqualTo("Money");
            assertThat(amount(sumPrice)).isEqualByComparingTo("30");
            assertThat(sumPrice.path(KEY_SCALE).isNull()).isTrue();
            assertThat(sumPrice.path(KEY_PRECISION).isNull()).isTrue();

            final var sumPurchasePrice = values.path(KEY_SUMMARIES).path(1);
            assertThat(sumPurchasePrice.path(KEY_COLUMN_TITLE).isNull()).isTrue();
            assertThat(sumPurchasePrice.path(KEY_TITLE).asText()).isEqualTo("Total Purchase Price");
            assertThat(sumPurchasePrice.path(KEY_DESC).isNull()).isTrue();
            assertThat(amount(sumPurchasePrice)).isEqualByComparingTo("3");
            assertThat(sumPurchasePrice.path(KEY_SCALE).asInt()).isEqualTo(4);
            assertThat(sumPurchasePrice.path(KEY_PRECISION).asInt()).isEqualTo(20);
        });
    }

    @Test
    public void values_are_provided_if_no_entities_match_the_criteria() {
        changeVehicleCriteria(FRESH_CENTRE_NAME, centre -> centre.getFirstTick().setValue(TgVehicle.class, "", List.of("NON-EXISTENT")));

        final var values = values(VEHICLES);

        assertThat(values.path(KEY_COUNT).asInt()).isEqualTo(0);
        assertThat(aliases(values)).containsExactly("sum_price", "sum_purchase_price");
        assertThat(values.path(KEY_SUMMARIES).path(0).path(KEY_VALUE).isNull()).isTrue();
    }

    @Test
    public void centre_without_summaries_has_only_the_count() {
        final var values = values(USER_ROLES);

        assertThat(values.path(KEY_COUNT).asInt()).isEqualTo(co(UserRole.class).count(selectAllRoles()));
        assertThat(aliases(values)).isEmpty();
    }

    @Test
    public void minimum_interval_between_automatic_refreshes_is_that_of_the_centre() {
        assertThat(values(VEHICLES).path(KEY_MIN_AUTO_REFRESH_INTERVAL).asInt()).isEqualTo(300);
        assertThat(values(USER_ROLES).path(KEY_MIN_AUTO_REFRESH_INTERVAL).isNull()).isTrue();
    }

    ////////////////////////////////// Configurations //////////////////////////////////

    @Test
    public void centre_that_was_never_opened_has_the_values_of_its_default_configuration_and_remains_without_saved_state() {
        assertThat(allConfigs()).isEmpty();

        assertThat(values(VEHICLES).path(KEY_COUNT).asInt()).isEqualTo(3);
        assertThat(values(USER_ROLES).path(KEY_COUNT).asInt()).isPositive();

        assertThat(allConfigs()).isEmpty();
    }

    @Test
    public void saved_state_with_unsaved_changes_of_criteria_is_left_as_it_is() {
        final var user = currentUser();
        open(user, empty());
        saveAsWithRoles(user, "Mine", "ROLE_1");
        changeRoles(user, FRESH_CENTRE_NAME, of("Mine"), "ROLE_*");
        final var savedState = savedState();
        // The saved configuration differs from the criteria that the values are computed for.
        assertThat(isFreshCentreChanged(centre(user, FRESH_CENTRE_NAME, of("Mine")), centre(user, SAVED_CENTRE_NAME, of("Mine")))).isTrue();

        assertThat(values(USER_ROLES).path(KEY_COUNT).asInt()).isEqualTo(3);

        assertThat(savedState()).isEqualTo(savedState);
    }

    @Test
    public void preferred_configuration_of_the_device_profile_of_the_request_is_used() {
        final var user = currentUser();
        saveAsWithRoles(user, "Desk", "ROLE_1");
        on(MOBILE);
        saveAsWithRoles(user, "Phone", "ROLE_*");

        final var valuesOnDesktop = values(USER_ROLES, DESKTOP);
        assertThat(valuesOnDesktop.path(KEY_CONFIG_TITLE).asText()).isEqualTo("Desk");
        assertThat(valuesOnDesktop.path(KEY_COUNT).asInt()).isEqualTo(1);

        final var valuesOnMobile = values(USER_ROLES, MOBILE);
        assertThat(valuesOnMobile.path(KEY_CONFIG_TITLE).asText()).isEqualTo("Phone");
        assertThat(valuesOnMobile.path(KEY_COUNT).asInt()).isEqualTo(3);
    }

    @Test
    public void default_criteria_are_used_if_opening_the_centre_would_clear_them_to_run_automatically() {
        final var user = currentUser();
        open(user, empty());
        changeRoles(user, FRESH_CENTRE_NAME, empty(), "ROLE_1");
        assertThat(config(user, FRESH_CENTRE_NAME, empty()).isRunAutomatically()).as("The centre runs automatically").isTrue();

        assertThat(values(USER_ROLES).path(KEY_COUNT).asInt()).isEqualTo(co(UserRole.class).count(selectAllRoles()));

        // The criteria are not cleared if the user has turned off running automatically.
        configure(open(user, empty()), false);

        assertThat(values(USER_ROLES).path(KEY_COUNT).asInt()).isEqualTo(1);
    }

    @Test
    public void configuration_inherited_from_base_is_up_to_date_unless_it_has_unsaved_changes() {
        asUser(USER_WITH_ALL_TOKENS, () -> {
            final var user = currentUser();
            final var baseUser = findUser(BASE_USER);
            saveAsWithRoles(baseUser, "Base Config", "ROLE_1");
            assertThat(openByUuid(user, uuidOf(baseUser, "Base Config"))).contains("Base Config");
            assertThat(values(USER_ROLES).path(KEY_COUNT).asInt()).isEqualTo(1);

            // The base user saves a change, which reaches the user upon the next opening of the centre.
            changeRoles(baseUser, SAVED_CENTRE_NAME, of("Base Config"), "ROLE_*");
            final var savedState = savedState();

            assertThat(values(USER_ROLES).path(KEY_COUNT).asInt()).isEqualTo(3);
            assertThat(savedState()).isEqualTo(savedState);

            // Opening the centre would keep unsaved changes of the user.
            changeRoles(user, FRESH_CENTRE_NAME, of("Base Config"), "ROLE_1", "ROLE_2");

            assertThat(values(USER_ROLES).path(KEY_COUNT).asInt()).isEqualTo(2);
        });
    }

    ////////////////////////////////// Authorisation //////////////////////////////////

    @Test
    public void role_with_only_the_access_token_of_the_menu_item_gets_the_values_without_the_summaries_of_guarded_columns() {
        asUser(USER_WITH_MENU_ITEM_ACCESS, () -> {
            final var values = values(VEHICLES);

            assertThat(values.path(KEY_COUNT).asInt()).isEqualTo(3);
            assertThat(aliases(values)).containsExactly("sum_purchase_price");
            assertThat(amount(values.path(KEY_SUMMARIES).path(0))).isEqualByComparingTo("6");
        });
    }

    @Test
    public void role_without_the_access_token_of_the_menu_item_gets_no_values_even_if_reading_is_granted() {
        asUser(USER_WITH_READING_ACCESS, () -> {
            assertNoValues(values(USER_ROLES), NoValuesReason.ACCESS_DENIED, deniedBy(menuItemAccessToken(USER_ROLES)));
            // The access token is checked for items without centres too.
            assertNoValues(values("TgVehicleModel"), NoValuesReason.ACCESS_DENIED, deniedBy(menuItemAccessToken("TgVehicleModel")));
        });
    }

    @Test
    public void criteria_for_a_property_that_the_user_may_not_read_result_in_no_values() {
        asUser(USER_WITH_MENU_ITEM_ACCESS, () -> {
            changeVehicleCriteria(FRESH_CENTRE_NAME, centre -> centre.getFirstTick().setValue(TgVehicle.class, "price", new Money("15")));

            assertNoValues(values(VEHICLES), NoValuesReason.ACCESS_DENIED, deniedBy(TgVehicle_CanRead_price_Token.class));
        });
    }

    ////////////////////////////////// Other reasons for no values //////////////////////////////////

    @Test
    public void missing_required_criterion_results_in_no_values() {
        final var values = values("MiTgEntityWithPropertyDependency");

        assertNoValues(values, NoValuesReason.INVALID_CRITERIA);
        assertThat(values.path(KEY_NO_VALUES_MESSAGE).asText()).contains("Crit-only single property");
    }

    @Test
    public void menu_items_without_a_centre_have_no_values() {
        assertNoValues(values("CustomViewInMainMenu"), NoValuesReason.NO_CENTRE);
        assertNoValues(values("TgVehicleModel"), NoValuesReason.NO_CENTRE);
    }

    @Test
    public void centre_with_generated_data_has_no_values_and_keeps_the_data_of_the_last_run() {
        save(new_(TgGeneratedEntity.class).setEntityKey("GENERATED BY THE LAST RUN"));

        assertNoValues(values(MiTgGeneratedEntity.class.getSimpleName()), NoValuesReason.GENERATED_DATA);

        assertThat(co(TgGeneratedEntity.class).getAllEntities(from(select(TgGeneratedEntity.class).model()).model())).hasSize(1);
    }

    @Test
    public void computation_that_exceeds_the_query_time_budget_results_in_no_values() {
        final var response = send(Method.GET, VEHICLES, DESKTOP, new MenuItemSummaryResourceFactory(webUiConfig, injector, Duration.ZERO));

        assertThat(response.getStatus()).isEqualTo(Status.SUCCESS_OK);
        assertNoValues(resultOf(response).path("instance"), NoValuesReason.TIME_BUDGET_EXCEEDED);
        // The limit does not outlive the request.
        assertThat(values(VEHICLES).path(KEY_COUNT).asInt()).isEqualTo(3);
    }

    @Test
    public void unknown_menu_item_is_an_error() {
        final var response = send(Method.GET, "MiUnknown", DESKTOP, new MenuItemSummaryResourceFactory(webUiConfig, injector));

        assertThat(response.getStatus()).isEqualTo(Status.CLIENT_ERROR_NOT_FOUND);
        assertThat(resultOf(response).path("message").asText()).isEqualTo(ERR_NOT_A_MENU_ITEM.formatted("MiUnknown"));
    }

    ////////////////////////////////// Population //////////////////////////////////

    @Override
    protected void populateDomain() {
        super.populateDomain();

        // The menu items of the test application, see `WebUiConfig`.
        final var menuItemAccessTokens = List.of(VEHICLES, USER_ROLES, "MiTgEntityWithPropertyDependency", "MiTgGeneratedEntity", "CustomViewInMainMenu", "TgVehicleModel")
                .stream().<Class<? extends ISecurityToken>>map(this::menuItemAccessToken).toList();
        final var allTokens = new ArrayList<>(menuItemAccessTokens);
        allTokens.add(TgVehicle_CanRead_price_Token.class);

        final var baseUser = save(newUser(BASE_USER, null));
        createUserWithRole(USER_WITH_ALL_TOKENS, baseUser, "ROLE_1", allTokens);
        createUserWithRole(USER_WITH_MENU_ITEM_ACCESS, baseUser, "ROLE_2", menuItemAccessTokens);
        createUserWithRole(USER_WITH_READING_ACCESS, baseUser, "ROLE_3", List.of(UserRole_CanRead_Token.class));

        final var model = save(new_(TgVehicleModel.class, "316", "316").setMake(save(new_(TgVehicleMake.class, "MERC", "Mercedes"))));
        save(new_(TgVehicle.class, "CAR1", "CAR1").setModel(model).setPrice(new Money("10")).setPurchasePrice(new Money("1")).setActive(true));
        save(new_(TgVehicle.class, "CAR2", "CAR2").setModel(model).setPrice(new Money("20")).setPurchasePrice(new Money("2")).setActive(true));
        save(new_(TgVehicle.class, "CAR3", "CAR3").setModel(model).setPrice(new Money("30")).setPurchasePrice(new Money("3")).setActive(true));
    }

    private void createUserWithRole(final String username, final User baseUser, final String roleName, final List<? extends Class<? extends ISecurityToken>> tokens) {
        final var role = save(new_(UserRole.class, roleName, "Role").setActive(true));
        final SecurityRoleAssociationCo co$Association = co$(SecurityRoleAssociation.class);
        co$Association.addAssociations(tokens.stream().map(token -> co$Association.new_().setRole(role).setSecurityToken(token)).toList());
        save(new_composite(UserAndRoleAssociation.class, save(newUser(username, baseUser)), role));
    }

    private Class<? extends ISecurityToken> menuItemAccessToken(final String itemType) {
        return securityTokenProvider.getTokenByName("%s_MainMenuCanAccess_Token".formatted(itemType)).orElseThrow();
    }

    ////////////////////////////////// Operations //////////////////////////////////

    private User currentUser() {
        return getInstance(IUserProvider.class).getUser();
    }

    /// Changes the default configuration of the current user for the centre of vehicles.
    ///
    private void changeVehicleCriteria(final String surrogateName, final Consumer<ICentreDomainTreeManagerAndEnhancer> change) {
        final var centre = updateCentre(currentUser(), MiTgVehicle.class, surrogateName, empty(), webUiConfig, coFinder);
        change.accept(centre);
        commitCentreWithoutConflicts(currentUser(), MiTgVehicle.class, surrogateName, empty(), centre, null, webUiConfig, coFinder);
    }

    /// Saves a new configuration of `owner` for the centre of user roles, which matches the roles by `keyPatterns` and becomes preferred.
    ///
    private void saveAsWithRoles(final User owner, final String saveAsName, final String... keyPatterns) {
        open(owner, empty());
        changeRoles(owner, FRESH_CENTRE_NAME, empty(), keyPatterns);
        saveAs(open(owner, empty()), saveAsName);
        assertThat(preferred(owner)).as("Preferred configuration of [%s]", owner).contains(saveAsName);
    }

    private void changeRoles(final User owner, final String surrogateName, final Optional<String> saveAsName, final String... keyPatterns) {
        final var centre = centre(owner, surrogateName, saveAsName);
        centre.getFirstTick().setValue(UserRole.class, "", Arrays.asList(keyPatterns));
        commitCentreWithoutConflicts(owner, MI_TYPE, surrogateName, saveAsName, centre, null, webUiConfig, coFinder);
    }

    private ICentreDomainTreeManagerAndEnhancer centre(final User owner, final String surrogateName, final Optional<String> saveAsName) {
        return updateCentre(owner, MI_TYPE, surrogateName, saveAsName, webUiConfig, coFinder);
    }

    private JsonNode values(final String itemType) {
        return values(itemType, DESKTOP);
    }

    /// Sends a request from `device`, and returns the instance of the successful result.
    ///
    private JsonNode values(final String itemType, final DeviceProfile device) {
        final var response = send(Method.GET, itemType, device, new MenuItemSummaryResourceFactory(webUiConfig, injector));
        assertThat(response.getStatus()).isEqualTo(Status.SUCCESS_OK);
        final var result = resultOf(response);
        assertThat(result.path("message").asText()).isEqualTo("Successful");
        return result.path("instance");
    }

    private Response send(final Method method, final String itemType, final DeviceProfile device, final MenuItemSummaryResourceFactory factory) {
        // The device profile of the request is determined by its header.
        getInstance(IDeviceProvider.class).setDeviceProfile(null);
        final var request = new Request(method, "https://tgdev.com/menu_item_summary/%s".formatted(itemType));
        request.getHeaders().set(DEVICE_PROFILE_HEADER, device.name());
        request.getAttributes().put("itemType", itemType);
        final var response = new Response(request);
        factory.handle(request, response);
        on(DESKTOP);
        return response;
    }

    private static JsonNode resultOf(final Response response) {
        try {
            return new ObjectMapper().readTree(new GZIPInputStream(response.getEntity().getStream()));
        } catch (final IOException ex) {
            throw new IllegalStateException(ex);
        }
    }

    ////////////////////////////////// Inspection //////////////////////////////////

    private static EntityResultQueryModel<UserRole> selectAllRoles() {
        return select(UserRole.class).model();
    }

    private static List<String> aliases(final JsonNode values) {
        assertThat(values.path(KEY_SUMMARIES).isArray()).isTrue();
        return StreamSupport.stream(values.path(KEY_SUMMARIES).spliterator(), false).map(summary -> summary.path(KEY_ALIAS).asText()).toList();
    }

    private static BigDecimal amount(final JsonNode summary) {
        return summary.path(KEY_VALUE).path("amount").decimalValue();
    }

    private static void assertNoValues(final JsonNode values, final NoValuesReason reason) {
        assertThat(values.path(KEY_NO_VALUES_REASON).asText()).isEqualTo(reason.name());
        assertThat(values.path(KEY_NO_VALUES_MESSAGE).asText()).isNotBlank();
        assertThat(values.has(KEY_COUNT)).isFalse();
        assertThat(values.has(KEY_SUMMARIES)).isFalse();
    }

    private static void assertNoValues(final JsonNode values, final NoValuesReason reason, final String message) {
        assertNoValues(values, reason);
        assertThat(values.path(KEY_NO_VALUES_MESSAGE).asText()).isEqualTo(message);
    }

    private static String deniedBy(final Class<? extends ISecurityToken> token) {
        return "Permission denied due to token [%s] restriction.".formatted(shortDesc(token));
    }

    /// The saved state of all configurations, including their versions, which would change if they were saved.
    ///
    private List<String> savedState() {
        return allConfigs().stream().map(MenuItemSummaryResourceTest::toString).sorted().toList();
    }

    private static String toString(final EntityCentreConfig config) {
        return "%s %s v%s %s %s %s %s".formatted(config.getId(), config.getTitle(), config.getVersion(), config.isPreferred(), config.isPreferredOnMobile(), config.getConfigUuid(), Arrays.hashCode(config.getConfigBody()));
    }

}
