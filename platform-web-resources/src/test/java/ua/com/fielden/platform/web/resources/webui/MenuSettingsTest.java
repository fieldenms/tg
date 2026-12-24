package ua.com.fielden.platform.web.resources.webui;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.google.inject.Inject;
import com.google.inject.Injector;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.restlet.Request;
import org.restlet.Response;
import org.restlet.data.Method;
import org.restlet.representation.InputRepresentation;
import ua.com.fielden.platform.entity.AbstractEntity;
import ua.com.fielden.platform.entity.functional.centre.CentreContextHolder;
import ua.com.fielden.platform.entity.functional.centre.SavingInfoHolder;
import ua.com.fielden.platform.menu.Menu;
import ua.com.fielden.platform.menu.MenuFavouriteAction;
import ua.com.fielden.platform.menu.MenuFavouritesOrderAction;
import ua.com.fielden.platform.menu.MenuGroupCollapseAction;
import ua.com.fielden.platform.menu.MenuGroupCollapseActionCo;
import ua.com.fielden.platform.menu.MenuNavigationAction;
import ua.com.fielden.platform.menu.MenuOrderSaveAction;
import ua.com.fielden.platform.menu.MenuOrderSaveActionCo;
import ua.com.fielden.platform.menu.UserFavouriteMenuItem;
import ua.com.fielden.platform.menu.UserMenuSection;
import ua.com.fielden.platform.menu.UserMenuSettings;
import ua.com.fielden.platform.reflection.Finder;
import ua.com.fielden.platform.security.ISecurityToken;
import ua.com.fielden.platform.security.provider.ISecurityTokenProvider;
import ua.com.fielden.platform.security.user.IUserProvider;
import ua.com.fielden.platform.security.user.SecurityRoleAssociation;
import ua.com.fielden.platform.security.user.SecurityRoleAssociationCo;
import ua.com.fielden.platform.security.user.User;
import ua.com.fielden.platform.security.user.UserAndRoleAssociation;
import ua.com.fielden.platform.security.user.UserRole;
import ua.com.fielden.platform.serialisation.api.ISerialiser;
import ua.com.fielden.platform.web.app.IWebUiConfig;
import ua.com.fielden.platform.web.factories.webui.EntityResourceFactory;
import ua.com.fielden.platform.web.interfaces.DeviceProfile;
import ua.com.fielden.platform.web.interfaces.IDeviceProvider;
import ua.com.fielden.platform.web.resources.test.AbstractWebResourceWithDaoTestCase;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.lang.reflect.Field;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.stream.Stream;
import java.util.stream.StreamSupport;
import java.util.zip.GZIPInputStream;

import static java.util.stream.Collectors.joining;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.restlet.data.MediaType.APPLICATION_JSON;
import static ua.com.fielden.platform.entity.query.fluent.EntityQueryUtils.select;
import static ua.com.fielden.platform.security.SecurityTokenInfoUtils.shortDesc;
import static ua.com.fielden.platform.serialisation.api.SerialiserEngines.JACKSON;
import static ua.com.fielden.platform.web.interfaces.DeviceProfile.DESKTOP;
import static ua.com.fielden.platform.web.interfaces.DeviceProfile.MOBILE;
import static ua.com.fielden.platform.web.resources.webui.AbstractWebResource.DEVICE_PROFILE_HEADER;

/// A test case for the settings of a user for the main menu, as clients save them and receive them with the menu, and for the glyphs of modules.
///
/// All requests are handled by [EntityResource].
/// The menu is described by `WebUiConfig` of the test application.
/// `USER` has access to all menu items, and `USER_OF_ROLES` only to the centre of user roles.
///
public class MenuSettingsTest extends AbstractWebResourceWithDaoTestCase {

    private static final String
            USER = "USER_OF_MENU",
            USER_OF_ROLES = "USER_OF_ROLES";

    private static final String
            DEFAULT_ORDER = "Users[MiUserRole, CustomViewInMainMenu, Home Cards[MiTgVehicle, MiTgEntityWithPropertyDependency, MiTgGeneratedEntity]], Vehicles[MiTgVehicle]",
            DEFAULT_ORDER_ON_MOBILE = "Users on Mobile[MiUserRole, TgVehicleModel], Users[MiUserRole, TgVehicleModel, Home Cards[MiTgVehicle]]";

    @Inject private Injector injector;
    @Inject private IWebUiConfig webUiConfig;
    @Inject private ISerialiser serialiser;
    @Inject private ISecurityTokenProvider securityTokenProvider;

    @Before
    public void signInWithAccessToAllItems() {
        signIn(USER);
    }

    @After
    public void forgetTheDevice() {
        getInstance(IDeviceProvider.class).clearDeviceProfile();
    }

    @Test
    public void menu_is_provided_with_the_titles_and_descriptions_of_the_roles_of_the_user() {
        assertThat(menu(DESKTOP).path("roles")).extracting(role -> role.path("key").asText(), role -> role.path("desc").asText())
                .containsExactly(tuple("ROLE_OF_CUSTOM_VIEW", "Description of ROLE_OF_CUSTOM_VIEW"), tuple("ROLE_OF_MENU", "Description of ROLE_OF_MENU"));
    }

    ////////////////////////////////// Order //////////////////////////////////

    @Test
    public void user_without_settings_has_the_default_ones() {
        assertThat(order(menu(DESKTOP))).isEqualTo(DEFAULT_ORDER);
        assertThat(order(menu(MOBILE))).isEqualTo(DEFAULT_ORDER_ON_MOBILE);
        assertThat(menu(DESKTOP).path("favourites")).isEmpty();
        assertThat(menu(DESKTOP).path("classicNavigation").asBoolean()).isFalse();
    }

    @Test
    public void order_of_modules_and_entries_is_saved_and_provided_with_the_menu() {
        saveOrder(null, null, "Vehicles", "Users");
        saveOrder("Users", null, "Home Cards", "CustomViewInMainMenu", "MiUserRole");
        saveOrder("Users", "Home Cards", "MiTgGeneratedEntity", "MiTgVehicle", "MiTgEntityWithPropertyDependency");

        assertThat(order(menu(DESKTOP)))
                .isEqualTo("Vehicles[MiTgVehicle], Users[Home Cards[MiTgGeneratedEntity, MiTgVehicle, MiTgEntityWithPropertyDependency], CustomViewInMainMenu, MiUserRole]");
    }

    @Test
    public void reordering_on_one_device_leaves_the_entries_that_only_the_other_device_has_in_their_places() {
        saveOrder("Users", null, "Home Cards", "MiUserRole", "CustomViewInMainMenu");
        assertThat(order(menu(MOBILE))).isEqualTo("Users on Mobile[MiUserRole, TgVehicleModel], Users[Home Cards[MiTgVehicle], MiUserRole, TgVehicleModel]");

        // The mobile menu has no `CustomViewInMainMenu`.
        saveOrder("Users", null, "TgVehicleModel", "MiUserRole", "Home Cards");

        assertThat(order(menu(MOBILE))).isEqualTo("Users on Mobile[MiUserRole, TgVehicleModel], Users[TgVehicleModel, MiUserRole, Home Cards[MiTgVehicle]]");
        assertThat(order(menu(DESKTOP))).startsWith("Users[MiUserRole, CustomViewInMainMenu, Home Cards[");
    }

    @Test
    public void resetting_a_module_restores_its_default_order_including_groups_and_resetting_the_strip_that_of_modules() {
        saveOrder(null, null, "Vehicles", "Users");
        saveOrder("Users", null, "Home Cards", "CustomViewInMainMenu", "MiUserRole");
        saveOrder("Users", "Home Cards", "MiTgGeneratedEntity");

        saveOrder("Users", null);
        assertThat(order(menu(DESKTOP)))
                .isEqualTo("Vehicles[MiTgVehicle], Users[MiUserRole, CustomViewInMainMenu, Home Cards[MiTgVehicle, MiTgEntityWithPropertyDependency, MiTgGeneratedEntity]]");

        saveOrder(null, null);
        assertThat(order(menu(DESKTOP))).isEqualTo(DEFAULT_ORDER);
    }

    @Test
    public void order_with_entries_that_are_not_accessible_is_not_saved() {
        signIn(USER_OF_ROLES);
        assertThat(order(menu(DESKTOP))).isEqualTo("Users[MiUserRole], Vehicles[]");

        // Entries are named by their titles, and a key that is not in the menu by itself.
        assertFailed(save(MenuOrderSaveAction.class, orderParams("Users", null, "CustomViewInMainMenu", "MiUserRole", "MiUnknown")),
                     MenuOrderSaveActionCo.ERR_NO_ENTRIES.formatted("Users", "Custom View, MiUnknown"));
        // Only the mobile menu has vehicle models, first in module `Users on Mobile`.
        assertFailed(save(MenuOrderSaveAction.class, orderParams("Users", null, "TgVehicleModel", "MiUserRole")),
                     MenuOrderSaveActionCo.ERR_NO_ENTRIES.formatted("Users", "Vehicle Model on Mobile"));
        // Module `Vehicles` has no accessible items, and neither has group `Home Cards`.
        assertFailed(save(MenuOrderSaveAction.class, orderParams(null, null, "Vehicles", "Users")),
                     MenuOrderSaveActionCo.ERR_NO_MODULES.formatted("Vehicles"));
        assertFailed(save(MenuOrderSaveAction.class, orderParams("Users", "Home Cards", "MiTgVehicle")),
                     MenuOrderSaveActionCo.ERR_NO_SECTION.formatted("Users > Home Cards"));
        assertFailed(save(MenuOrderSaveAction.class, orderParams("Unknown", null, "MiUserRole")),
                     MenuOrderSaveActionCo.ERR_NO_SECTION.formatted("Unknown"));

        assertThat(countOf(UserMenuSection.class)).isZero();
    }

    @Test
    public void entries_that_are_no_longer_accessible_are_removed_from_the_order_when_it_is_changed() {
        saveOrder("Users", null, "CustomViewInMainMenu", "MiUserRole", "Home Cards");

        revoke("CustomViewInMainMenu");
        saveOrder("Users", null, "Home Cards", "MiUserRole");
        grant("CustomViewInMainMenu");

        // Now this is a newly accessible entry, which goes last.
        assertThat(order(menu(DESKTOP))).startsWith("Users[Home Cards[MiTgVehicle, MiTgEntityWithPropertyDependency, MiTgGeneratedEntity], MiUserRole, CustomViewInMainMenu]");
    }

    ////////////////////////////////// Collapsed groups //////////////////////////////////

    @Test
    public void groups_are_collapsed_and_expanded() {
        assertSaved(save(MenuGroupCollapseAction.class, Map.of("module", "Users", "group", "Home Cards", "collapsed", true)));
        assertThat(isCollapsed(menu(DESKTOP), "Users", "Home Cards")).isTrue();
        assertThat(isCollapsed(menu(MOBILE), "Users", "Home Cards")).isTrue();

        assertSaved(save(MenuGroupCollapseAction.class, Map.of("module", "Users", "group", "Home Cards", "collapsed", false)));
        assertThat(isCollapsed(menu(DESKTOP), "Users", "Home Cards")).isFalse();
    }

    @Test
    public void group_that_is_not_accessible_cannot_be_collapsed() {
        signIn(USER_OF_ROLES);

        assertFailed(save(MenuGroupCollapseAction.class, Map.of("module", "Users", "group", "Home Cards", "collapsed", true)),
                     MenuGroupCollapseActionCo.ERR_NO_GROUP.formatted("Users > Home Cards"));

        assertThat(countOf(UserMenuSection.class)).isZero();
    }

    ////////////////////////////////// Favourites //////////////////////////////////

    @Test
    public void favourites_are_added_removed_and_ordered() {
        Stream.of("MiTgVehicle", "MiUserRole", "TgVehicleModel", "CustomViewInMainMenu").forEach(this::addFavourite);
        // Master `TgVehicleModel` is only in the mobile menu.
        assertThat(favourites(menu(DESKTOP))).containsExactly("MiTgVehicle", "MiUserRole", "CustomViewInMainMenu");
        assertThat(favourites(menu(MOBILE))).containsExactly("MiTgVehicle", "MiUserRole", "TgVehicleModel");

        assertSaved(save(MenuFavouritesOrderAction.class, Map.of("menuItems", List.of("CustomViewInMainMenu", "MiUserRole", "MiTgVehicle"))));
        assertThat(favourites(menu(DESKTOP))).containsExactly("CustomViewInMainMenu", "MiUserRole", "MiTgVehicle");
        assertThat(favourites(menu(MOBILE))).containsExactly("MiUserRole", "TgVehicleModel", "MiTgVehicle");

        assertSaved(save(MenuFavouriteAction.class, Map.of("menuItem", "MiUserRole", "favourite", false)));
        assertThat(favourites(menu(DESKTOP))).containsExactly("CustomViewInMainMenu", "MiTgVehicle");
    }

    @Test
    public void menu_item_that_is_not_accessible_cannot_be_added_to_favourites() {
        signIn(USER_OF_ROLES);

        assertFailed(save(MenuFavouriteAction.class, Map.of("menuItem", "MiTgVehicle", "favourite", true)),
                     "Permission denied due to token [%s] restriction.".formatted(shortDesc(menuItemAccessToken("MiTgVehicle"))));
        assertThat(save(MenuFavouriteAction.class, Map.of("menuItem", "MiUnknown", "favourite", true)).path("ex").isMissingNode()).isFalse();

        assertThat(countOf(UserFavouriteMenuItem.class)).isZero();
    }

    @Test
    public void favourite_is_not_provided_while_it_is_not_accessible_and_can_be_removed() {
        addFavourite("CustomViewInMainMenu");
        addFavourite("MiUserRole");

        revoke("CustomViewInMainMenu");
        assertThat(favourites(menu(DESKTOP))).containsExactly("MiUserRole");
        grant("CustomViewInMainMenu");
        assertThat(favourites(menu(DESKTOP))).containsExactly("CustomViewInMainMenu", "MiUserRole");

        revoke("CustomViewInMainMenu");
        assertSaved(save(MenuFavouriteAction.class, Map.of("menuItem", "CustomViewInMainMenu", "favourite", false)));
        grant("CustomViewInMainMenu");
        assertThat(favourites(menu(DESKTOP))).containsExactly("MiUserRole");
    }

    ////////////////////////////////// Navigation and ownership //////////////////////////////////

    @Test
    public void choice_of_navigation_is_shared_by_all_devices() {
        assertSaved(save(MenuNavigationAction.class, Map.of("classicNavigation", true)));

        assertThat(menu(DESKTOP).path("classicNavigation").asBoolean()).isTrue();
        assertThat(menu(MOBILE).path("classicNavigation").asBoolean()).isTrue();

        assertSaved(save(MenuNavigationAction.class, Map.of("classicNavigation", false)));
        assertThat(menu(DESKTOP).path("classicNavigation").asBoolean()).isFalse();
    }

    @Test
    public void only_the_settings_of_the_current_user_are_changed() {
        final var menuBefore = menu(DESKTOP);

        signIn(USER_OF_ROLES);
        saveOrder("Users", null, "MiUserRole");
        addFavourite("MiUserRole");
        assertSaved(save(MenuNavigationAction.class, Map.of("classicNavigation", true)));

        signIn(USER);
        assertThat(menu(DESKTOP)).isEqualTo(menuBefore);
    }

    @Test
    public void settings_cannot_be_saved_other_than_by_the_actions() {
        // Entities without a master cannot be saved with `EntityResource`.
        assertThat(webUiConfig.getMasters()).doesNotContainKeys(UserMenuSettings.class, UserMenuSection.class, UserFavouriteMenuItem.class);
        // The actions have no property that identifies a user.
        assertThat(Stream.of(MenuOrderSaveAction.class, MenuGroupCollapseAction.class, MenuFavouriteAction.class, MenuFavouritesOrderAction.class, MenuNavigationAction.class)
                           .flatMap(type -> Finder.streamRealProperties(type))
                           .map(Field::getType))
                .doesNotContain(User.class);
    }

    ////////////////////////////////// Glyphs //////////////////////////////////

    @Test
    public void glyph_of_a_module_is_provided_with_the_menu() {
        final var modules = menu(DESKTOP).path("menu");
        assertThat(modules).extracting(module -> module.path("key").asText()).containsExactly("Users", "Vehicles");
        assertThat(modules.path(0).path("glyph").asText()).isEqualTo("tg-glyphs:people");
        // Module `Vehicles` declares no glyph, so that a client shows its illustration.
        assertThat(modules.path(1).path("glyph").asText(null)).isNull();
    }

    ////////////////////////////////// Requests //////////////////////////////////

    private void signIn(final String username) {
        getInstance(IUserProvider.class).setUser(co(User.class).findByKey(username));
    }

    private static Map<String, Object> orderParams(final String module, final String group, final String... entryKeys) {
        final var params = new LinkedHashMap<String, Object>();
        params.put("module", module);
        params.put("group", group);
        params.put("entryKeys", List.of(entryKeys));
        return params;
    }

    private void saveOrder(final String module, final String group, final String... entryKeys) {
        assertSaved(save(MenuOrderSaveAction.class, orderParams(module, group, entryKeys)));
    }

    private void addFavourite(final String menuItem) {
        assertSaved(save(MenuFavouriteAction.class, Map.of("menuItem", menuItem, "favourite", true)));
    }

    /// Saves an action with the specified values of properties, and returns the result.
    ///
    private JsonNode save(final Class<? extends AbstractEntity<?>> actionType, final Map<String, Object> values) {
        final var modifHolder = new LinkedHashMap<String, Object>();
        modifHolder.put("id", null);
        modifHolder.put("version", 0);
        values.forEach((property, value) -> {
            final var valueHolder = new LinkedHashMap<String, Object>();
            valueHolder.put("val", value);
            valueHolder.put("origVal", null);
            modifHolder.put(property, valueHolder);
        });
        return send(Method.POST, actionType, DESKTOP, serialiser.serialise(new_(SavingInfoHolder.class).setModifHolder(modifHolder), JACKSON));
    }

    /// Requests the menu from `device`.
    ///
    private JsonNode menu(final DeviceProfile device) {
        final var result = send(Method.PUT, Menu.class, device, serialiser.serialise(new_(CentreContextHolder.class).setCustomObject(Map.of()).setModifHolder(Map.of()), JACKSON));
        assertThat(result.path("message").asText()).isEqualTo("Successful");
        // The entity is followed by a custom object.
        return result.path("instance").path(0);
    }

    private JsonNode send(final Method method, final Class<? extends AbstractEntity<?>> entityType, final DeviceProfile device, final byte[] body) {
        final var request = new Request(method, "https://tgdev.com/entity/%s/new".formatted(entityType.getName()), new InputRepresentation(new ByteArrayInputStream(body), APPLICATION_JSON));
        request.getHeaders().set(DEVICE_PROFILE_HEADER, device.name());
        request.getAttributes().put("entityType", entityType.getName());
        request.getAttributes().put("entity-id", "new");
        final var response = new Response(request);

        new EntityResourceFactory(webUiConfig, injector).handle(request, response);

        try {
            return new ObjectMapper().readTree(new GZIPInputStream(response.getEntity().getStream()));
        } catch (final IOException ex) {
            throw new IllegalStateException(ex);
        }
    }

    private static void assertSaved(final JsonNode result) {
        assertThat(result.path("message").asText()).isEqualTo("Successful");
    }

    private static void assertFailed(final JsonNode result, final String message) {
        assertThat(result.path("ex").isMissingNode()).as("Result [%s] is successful", result).isFalse();
        assertThat(result.path("message").asText()).isEqualTo(message);
    }

    ////////////////////////////////// Inspection //////////////////////////////////

    /// Describes `menu` by the keys of its modules, groups and items in the order of their positions.
    ///
    private static String order(final JsonNode menu) {
        return entries(menu).map(module -> "%s[%s]".formatted(module.path("key").asText(), orderOfItems(module))).collect(joining(", "));
    }

    private static String orderOfItems(final JsonNode parent) {
        return entries(parent)
                .map(entry -> entry.path("menu").isEmpty() ? entry.path("itemType").asText() : "%s[%s]".formatted(entry.path("key").asText(), orderOfItems(entry)))
                .collect(joining(", "));
    }

    private static Stream<JsonNode> entries(final JsonNode parent) {
        return StreamSupport.stream(parent.path("menu").spliterator(), false).sorted(Comparator.comparing(entry -> entry.path("position").asInt()));
    }

    private static boolean isCollapsed(final JsonNode menu, final String module, final String group) {
        return entries(menu).filter(entry -> entry.path("key").asText().equals(module))
                .flatMap(MenuSettingsTest::entries).filter(entry -> entry.path("key").asText().equals(group))
                .findFirst().orElseThrow()
                .path("collapsed").asBoolean();
    }

    private static List<String> favourites(final JsonNode menu) {
        return StreamSupport.stream(menu.path("favourites").spliterator(), false).map(JsonNode::asText).toList();
    }

    private <T extends AbstractEntity<?>> int countOf(final Class<T> type) {
        return co(type).count(select(type).model());
    }

    ////////////////////////////////// Population //////////////////////////////////

    @Override
    protected void populateDomain() {
        super.populateDomain();
        createUserWithRole(USER, "ROLE_OF_MENU", "MiUserRole", "MiTgVehicle", "MiTgEntityWithPropertyDependency", "MiTgGeneratedEntity", "TgVehicleModel");
        // A role of its own, so that it can be revoked.
        save(new_composite(UserAndRoleAssociation.class, co(User.class).findByKey(USER), createRole("ROLE_OF_CUSTOM_VIEW", "CustomViewInMainMenu")));
        createUserWithRole(USER_OF_ROLES, "ROLE_OF_ROLES", "MiUserRole");
    }

    private void createUserWithRole(final String username, final String roleName, final String... itemTypes) {
        final var user = save(new_(User.class, username).setBase(true).setEmail(username + "@unit-test.software").setActive(true));
        save(new_composite(UserAndRoleAssociation.class, user, createRole(roleName, itemTypes)));
    }

    private UserRole createRole(final String roleName, final String... itemTypes) {
        final var role = save(new_(UserRole.class, roleName, "Description of " + roleName).setActive(true));
        final SecurityRoleAssociationCo co$Association = co$(SecurityRoleAssociation.class);
        co$Association.addAssociations(Stream.of(itemTypes).map(itemType -> co$Association.new_().setRole(role).setSecurityToken(menuItemAccessToken(itemType))).toList());
        return role;
    }

    private Class<? extends ISecurityToken> menuItemAccessToken(final String itemType) {
        return securityTokenProvider.getTokenByName("%s_MainMenuCanAccess_Token".formatted(itemType)).orElseThrow();
    }

    /// Revokes access to a menu item from all roles.
    ///
    private void revoke(final String itemType) {
        asAdministrator(co$Association -> co$Association.removeAssociations(co$Association.findAssociationsFor(menuItemAccessToken(itemType))));
    }

    private void grant(final String itemType) {
        final var role = co(UserRole.class).findByKey("ROLE_OF_CUSTOM_VIEW");
        asAdministrator(co$Association -> co$Association.addAssociations(List.of(co$Association.new_().setRole(role).setSecurityToken(menuItemAccessToken(itemType)))));
    }

    private void asAdministrator(final Consumer<SecurityRoleAssociationCo> change) {
        final var userProvider = getInstance(IUserProvider.class);
        final var currentUser = userProvider.getUser();
        userProvider.setUser(co(User.class).findByKey(UNIT_TEST_USER));
        change.accept(co$(SecurityRoleAssociation.class));
        userProvider.setUser(currentUser);
    }

}
