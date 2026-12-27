package ua.com.fielden.platform.menu;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import ua.com.fielden.platform.entity.factory.EntityFactory;
import ua.com.fielden.platform.entity.factory.ICompanionObjectFinder;
import ua.com.fielden.platform.security.IAuthorisationModel;
import ua.com.fielden.platform.security.provider.ISecurityTokenProvider;
import ua.com.fielden.platform.security.tokens.MainMenuItemTokenSpec;
import ua.com.fielden.platform.security.user.IUserProvider;
import ua.com.fielden.platform.security.user.SecurityRoleAssociation;
import ua.com.fielden.platform.security.user.SecurityRoleAssociationCo;
import ua.com.fielden.platform.security.user.User;
import ua.com.fielden.platform.security.user.UserAndRoleAssociation;
import ua.com.fielden.platform.security.user.UserRole;
import ua.com.fielden.platform.test_config.AbstractDaoTestCase;
import ua.com.fielden.platform.web.centre.CentreContext;
import ua.com.fielden.platform.web.interfaces.DeviceProfile;
import ua.com.fielden.platform.web.interfaces.IDeviceProvider;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Stream;

import static java.util.stream.Collectors.joining;
import static java.util.Comparator.comparing;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static ua.com.fielden.platform.security.tokens.Template.MAIN_MENU_ITEM_ACCESS;
import static ua.com.fielden.platform.web.interfaces.DeviceProfile.DESKTOP;
import static ua.com.fielden.platform.web.interfaces.DeviceProfile.MOBILE;

/// A test case for production of the main menu, which contains only the items that are accessible to the current user.
///
public class MenuProducerTest extends AbstractDaoTestCase {

    /// The types that identify the items of the main menu.
    ///
    static class MiAsset {}
    static class MiMeter {}
    static class MiMake {}
    static class MiModel {}
    static class MiWorkOrder {}
    static class MiFault {}
    /// Identifies an item for which no access token was registered.
    static class MiWithoutToken {}

    private static final String
            USER_OF_ASSETS = "USER_OF_ASSETS",
            USER_OF_ASSETS_AND_WORK = "USER_OF_ASSETS_AND_WORK",
            USER_WITH_ALL_ITEMS = "USER_WITH_ALL_ITEMS",
            USER_WITHOUT_ROLES = "USER_WITHOUT_ROLES",
            USER_WITH_INACTIVE_ROLE = "USER_WITH_INACTIVE_ROLE",
            USER_WITH_INACTIVE_ASSOCIATION = "USER_WITH_INACTIVE_ASSOCIATION",
            USER_WITH_SEVERAL_ROLES = "USER_WITH_SEVERAL_ROLES";

    private static final String NO_ACCESSIBLE_ITEMS = "Assets[], Work[]";

    /// The desktop menu has all items, and the mobile menu only some of them.
    ///
    private static final IMenuRetriever MENU_RETRIEVER = deviceProfile -> deviceProfile == MOBILE
            ? new Menu().setMenu(List.of(
                    module("Assets", item("Asset", MiAsset.class), item("Meter", MiMeter.class)),
                    module("Work", item("Work Order", MiWorkOrder.class))))
            : new Menu().setMenu(List.of(
                    module("Assets",
                           item("Asset", MiAsset.class),
                           item("Meter", MiMeter.class),
                           group("Administration", item("Make", MiMake.class), item("Model", MiModel.class))),
                    module("Work",
                           item("Work Order", MiWorkOrder.class),
                           group("Knowledge", item("Fault", MiFault.class)),
                           new ModuleMenuItem().setKey("Without View"),
                           item("Without Token", MiWithoutToken.class))
                            .setActions(List.of((Action) new Action().setKey("new-work-order")))));

    @Before
    public void useDesktop() {
        getInstance(IDeviceProvider.class).setDeviceProfile(DESKTOP);
    }

    @After
    public void forgetTheDevice() {
        getInstance(IDeviceProvider.class).clearDeviceProfile();
    }

    @Test
    public void menu_contains_only_items_whose_access_tokens_are_granted_to_a_role_of_the_user() {
        assertThat(describe(produceMenuFor(USER_OF_ASSETS))).isEqualTo("Assets[Asset, Administration[Model]], Work[]");
    }

    @Test
    public void menu_contains_the_items_of_all_roles_of_the_user() {
        assertThat(describe(produceMenuFor(USER_OF_ASSETS_AND_WORK))).isEqualTo("Assets[Asset, Meter, Administration[Model]], Work[Knowledge[Fault]]");
    }

    @Test
    public void inactive_roles_do_not_contribute_items() {
        assertThat(describe(produceMenuFor(USER_WITH_INACTIVE_ROLE))).isEqualTo(NO_ACCESSIBLE_ITEMS);
    }

    @Test
    public void modules_are_kept_with_their_tile_actions_if_none_of_their_items_are_accessible() {
        final var menu = produceMenuFor(USER_WITHOUT_ROLES);

        assertThat(describe(menu)).isEqualTo(NO_ACCESSIBLE_ITEMS);
        assertThat(menu.getMenu().get(1).getActions()).extracting(Action::getKey).containsExactly("new-work-order");
    }

    @Test
    public void mobile_menu_is_filtered_by_the_same_tokens() {
        getInstance(IDeviceProvider.class).setDeviceProfile(MOBILE);

        assertThat(describe(produceMenuFor(USER_OF_ASSETS))).isEqualTo("Assets[Asset], Work[]");
        assertThat(describe(produceMenuFor(USER_OF_ASSETS_AND_WORK))).isEqualTo("Assets[Asset, Meter], Work[]");
    }

    @Test
    public void menu_for_an_unknown_device_profile_is_the_desktop_menu() {
        getInstance(IDeviceProvider.class).clearDeviceProfile();

        assertThat(describe(produceMenuFor(USER_OF_ASSETS))).isEqualTo("Assets[Asset, Administration[Model]], Work[]");
    }

    @Test
    public void virtual_user_can_access_all_items_that_have_access_tokens() {
        // The virtual user is not persisted, so `asUser` cannot find it.
        final var userProvider = getInstance(IUserProvider.class);
        final var previousUser = userProvider.getUser();
        userProvider.setUser(new_(User.class, User.system_users.VIRTUAL_USER.name()).setBase(true));
        try {
            assertThat(describe(produceMenu()))
                    .isEqualTo("Assets[Asset, Meter, Administration[Make, Model]], Work[Work Order, Knowledge[Fault]]");
        } finally {
            userProvider.setUser(previousUser);
        }
    }

    @Test
    public void menu_carries_the_name_of_the_current_user() {
        assertThat(produceMenuFor(USER_OF_ASSETS).getUserName()).isEqualTo(USER_OF_ASSETS);
    }

    @Test
    public void menu_carries_the_active_roles_of_the_current_user_in_the_alphabetical_order() {
        assertThat(produceMenuFor(USER_OF_ASSETS).getRoles()).extracting(UserRole::getKey).containsExactly("ASSETS");
        assertThat(produceMenuFor(USER_WITH_SEVERAL_ROLES).getRoles()).extracting(UserRole::getKey).containsExactly("ALL", "ASSETS", "WORK");
        assertThat(produceMenuFor(USER_WITH_INACTIVE_ROLE).getRoles()).isEmpty();
    }

    @Test
    public void menu_carries_the_descriptions_of_roles() {
        assertThat(produceMenuFor(USER_WITH_SEVERAL_ROLES).getRoles()).extracting(UserRole::getDesc)
                .containsExactly("Description of ALL", "Description of ASSETS", "Description of WORK");
    }

    @Test
    public void role_whose_association_with_the_user_is_not_active_is_not_among_the_roles_and_contributes_no_items() {
        final var menu = produceMenuFor(USER_WITH_INACTIVE_ASSOCIATION);
        assertThat(menu.getRoles()).extracting(UserRole::getKey).containsExactly("ASSETS");
        assertThat(describe(menu)).isEqualTo(describe(produceMenuFor(USER_OF_ASSETS)));
    }

    ////////////////////////////////// Settings of the user //////////////////////////////////

    @Test
    public void menu_of_a_user_without_settings_has_the_default_ones() {
        final var menu = produceMenuFor(USER_OF_ASSETS_AND_WORK);

        assertThat(describeInOrder(menu)).isEqualTo("Assets[Asset, Meter, Administration[Model]], Work[Knowledge[Fault]]");
        assertThat(menu.getFavourites()).isEmpty();
        assertThat(menu.isClassicNavigation()).isFalse();
        assertThat(groups(menu)).extracting(ModuleMenuItem::isCollapsed).containsExactly(false, false);
    }

    @Test
    public void positions_represent_the_order_of_the_user_while_the_menu_is_in_the_default_order() {
        final var user = findUser(USER_WITH_ALL_ITEMS);
        saveOrder(user, MenuSection.STRIP, "Work", "Assets");
        saveOrder(user, MenuSection.module("Assets"), "Administration", "MiMeter", "MiAsset");
        saveOrder(user, MenuSection.group("Assets", "Administration"), "MiModel", "MiMake");
        // The settings of one user do not affect another.
        saveOrder(findUser(USER_OF_ASSETS), MenuSection.module("Work"), "Knowledge", "MiWorkOrder");

        final var menu = produceMenuFor(USER_WITH_ALL_ITEMS);

        assertThat(describeInOrder(menu)).isEqualTo("Work[Work Order, Knowledge[Fault]], Assets[Administration[Model, Make], Meter, Asset]");
        assertThat(describe(menu)).isEqualTo("Assets[Asset, Meter, Administration[Make, Model]], Work[Work Order, Knowledge[Fault]]");
        assertThat(menu.getMenu()).extracting(ModuleMenu::getPosition).containsExactly(1, 0);
        assertThat(menu.getMenu().getFirst().getMenu()).extracting(ModuleMenuItem::getPosition).containsExactly(2, 1, 0);
    }

    @Test
    public void newly_accessible_entries_go_last_and_revoked_ones_drop_out() {
        saveOrder(findUser(USER_OF_ASSETS), MenuSection.module("Assets"), "Administration", "MiMeter", "MiAsset");
        assertThat(describeInOrder(produceMenuFor(USER_OF_ASSETS))).isEqualTo("Assets[Administration[Model], Asset], Work[]");

        // The order was saved before access to `Meter` was granted.
        saveOrder(findUser(USER_OF_ASSETS_AND_WORK), MenuSection.module("Assets"), "Administration", "MiAsset");
        assertThat(describeInOrder(produceMenuFor(USER_OF_ASSETS_AND_WORK))).isEqualTo("Assets[Administration[Model], Asset, Meter], Work[Knowledge[Fault]]");
    }

    @Test
    public void order_saved_for_a_module_or_group_that_was_renamed_is_ignored() {
        final var user = findUser(USER_WITH_ALL_ITEMS);
        saveOrder(user, MenuSection.STRIP, "Work", "Former Assets");
        saveOrder(user, MenuSection.module("Former Assets"), "MiMeter", "MiAsset");
        saveOrder(user, MenuSection.module("Work"), "Former Knowledge", "MiWorkOrder");
        saveOrder(user, MenuSection.group("Assets", "Former Administration"), "MiModel", "MiMake");

        assertThat(describeInOrder(produceMenuFor(USER_WITH_ALL_ITEMS))).isEqualTo("Work[Work Order, Knowledge[Fault]], Assets[Asset, Meter, Administration[Make, Model]]");
    }

    @Test
    public void favourites_are_those_in_the_menu_in_the_order_of_the_user() {
        final UserFavouriteMenuItemCo co$Favourite = co$(UserFavouriteMenuItem.class);
        co$Favourite.seedFavourites(findUser(USER_OF_ASSETS), List.of("MiModel", "MiFault", "MiRemoved", "MiAsset"));
        co$Favourite.seedFavourites(findUser(USER_OF_ASSETS_AND_WORK), List.of("MiFault"));

        // There is no access to `MiFault`, and no item `MiRemoved`.
        assertThat(produceMenuFor(USER_OF_ASSETS).getFavourites()).containsExactly("MiModel", "MiAsset");

        // The mobile menu has fewer items.
        getInstance(IDeviceProvider.class).setDeviceProfile(MOBILE);
        assertThat(produceMenuFor(USER_OF_ASSETS).getFavourites()).containsExactly("MiAsset");
    }

    @Test
    public void groups_collapsed_by_the_user_and_the_choice_of_navigation_are_provided() {
        final var user = findUser(USER_WITH_ALL_ITEMS);
        final UserMenuSectionCo co$Section = co$(UserMenuSection.class);
        co$Section.saveCollapsed(user, MenuSection.group("Work", "Knowledge"), true);
        // A group that has settings, but is not collapsed.
        saveOrder(user, MenuSection.group("Assets", "Administration"), "MiModel", "MiMake");
        final UserMenuSettingsCo co$Settings = co$(UserMenuSettings.class);
        co$Settings.saveNavigation(user, true);

        final var menu = produceMenuFor(USER_WITH_ALL_ITEMS);

        assertThat(groups(menu)).extracting(ModuleMenuItem::getKey, ModuleMenuItem::isCollapsed).containsExactly(tuple("Administration", false), tuple("Knowledge", true));
        assertThat(menu.isClassicNavigation()).isTrue();
    }

    private void saveOrder(final User user, final MenuSection section, final String... entryKeys) {
        this.<UserMenuSectionCo, UserMenuSection> co$(UserMenuSection.class).saveOrder(user, section, List.of(entryKeys));
    }

    private User findUser(final String username) {
        return co(User.class).findByKey(username);
    }

    private static List<ModuleMenuItem> groups(final Menu menu) {
        return menu.getMenu().stream().flatMap(module -> module.getMenu().stream()).filter(entry -> !entry.getMenu().isEmpty()).toList();
    }

    @Override
    protected void populateDomain() {
        super.populateDomain();

        getInstance(ISecurityTokenProvider.class).registerMainMenuItemTokens(
                Stream.of(MiAsset.class, MiMeter.class, MiMake.class, MiModel.class, MiWorkOrder.class, MiFault.class)
                        .map(type -> new MainMenuItemTokenSpec(type, type.getSimpleName(), Optional.empty()))
                        .toList());

        final var assets = createRole("ASSETS", MiAsset.class, MiModel.class);
        // The same token may be granted to several roles of a user.
        final var work = createRole("WORK", MiFault.class, MiMeter.class, MiAsset.class);
        final var inactive = createRole("INACTIVE", MiWorkOrder.class);

        final var all = createRole("ALL", MiAsset.class, MiMeter.class, MiMake.class, MiModel.class, MiWorkOrder.class, MiFault.class);

        createUser(USER_OF_ASSETS, assets);
        createUser(USER_WITH_ALL_ITEMS, all);
        createUser(USER_OF_ASSETS_AND_WORK, assets, work);
        createUser(USER_WITHOUT_ROLES);
        createUser(USER_WITH_INACTIVE_ROLE, inactive);
        // Neither the order in which roles were created, nor the order in which they were assigned, is the alphabetical one.
        createUser(USER_WITH_SEVERAL_ROLES, work, inactive, assets, all);
        save(co$(UserRole.class).findByKey(inactive.getKey()).setActive(false));
        // An active role, whose association with the user is not active.
        final var userWithInactiveAssociation = createUser(USER_WITH_INACTIVE_ASSOCIATION, assets, work);
        save(co$(UserAndRoleAssociation.class).findByKey(userWithInactiveAssociation, work).setActive(false));
    }

    private UserRole createRole(final String key, final Class<?>... accessibleItemTypes) {
        final var role = save(new_(UserRole.class, key, "Description of " + key).setActive(true));
        final var tokenProvider = getInstance(ISecurityTokenProvider.class);
        final SecurityRoleAssociationCo co$Association = co$(SecurityRoleAssociation.class);
        co$Association.addAssociations(Stream.of(accessibleItemTypes)
                .map(type -> MAIN_MENU_ITEM_ACCESS.forClassName().formatted(type.getSimpleName()))
                .map(tokenName -> co$Association.new_().setRole(role).setSecurityToken(tokenProvider.getTokenByName(tokenName).orElseThrow()))
                .toList());
        return role;
    }

    private User createUser(final String key, final UserRole... roles) {
        final var user = save(new_(User.class, key).setBase(true).setEmail(key + "@unit-test.software").setActive(true));
        Stream.of(roles).forEach(role -> save(new_composite(UserAndRoleAssociation.class, user, role)));
        return user;
    }

    private Menu produceMenuFor(final String username) {
        final var menu = new AtomicReference<Menu>();
        asUser(username, () -> menu.set(produceMenu()));
        return menu.get();
    }

    private Menu produceMenu() {
        final var producer = new MenuProducer(
                new AccessibleMenuProvider(MENU_RETRIEVER, getInstance(IAuthorisationModel.class), getInstance(ISecurityTokenProvider.class)),
                getInstance(IUserProvider.class),
                getInstance(IDeviceProvider.class),
                getInstance(ICompanionObjectFinder.class),
                getInstance(EntityFactory.class));
        producer.setContext(new CentreContext<>());
        return producer.newEntity();
    }

    private static ModuleMenu module(final String title, final ModuleMenuItem... items) {
        return new ModuleMenu().setKey(title).setMenu(List.of(items));
    }

    private static ModuleMenuItem group(final String title, final ModuleMenuItem... items) {
        return new ModuleMenuItem().setKey(title).setMenu(List.of(items));
    }

    private static ModuleMenuItem item(final String title, final Class<?> itemType) {
        return new ModuleMenuItem().setKey(title).setItemType(itemType.getSimpleName());
    }

    /// Describes `menu` by the titles of its modules, each followed by its groups and items in square brackets.
    ///
    private static String describe(final Menu menu) {
        return menu.getMenu().stream().map(module -> "%s[%s]".formatted(module.getKey(), describe(module.getMenu()))).collect(joining(", "));
    }

    private static String describe(final List<ModuleMenuItem> items) {
        return items.stream()
                .map(item -> item.getMenu().isEmpty() ? item.getKey() : "%s[%s]".formatted(item.getKey(), describe(item.getMenu())))
                .collect(joining(", "));
    }

    /// The same as [#describe(Menu)], but by positions.
    ///
    private static String describeInOrder(final Menu menu) {
        return menu.getMenu().stream().sorted(comparing(ModuleMenu::getPosition))
                .map(module -> "%s[%s]".formatted(module.getKey(), describeInOrder(module.getMenu())))
                .collect(joining(", "));
    }

    private static String describeInOrder(final List<ModuleMenuItem> items) {
        return items.stream().sorted(comparing(ModuleMenuItem::getPosition))
                .map(item -> item.getMenu().isEmpty() ? item.getKey() : "%s[%s]".formatted(item.getKey(), describeInOrder(item.getMenu())))
                .collect(joining(", "));
    }

}
