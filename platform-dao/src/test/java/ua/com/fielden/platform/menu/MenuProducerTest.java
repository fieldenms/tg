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
import java.util.stream.Stream;

import static java.util.stream.Collectors.joining;
import static org.assertj.core.api.Assertions.assertThat;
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
            USER_WITHOUT_ROLES = "USER_WITHOUT_ROLES",
            USER_WITH_INACTIVE_ROLE = "USER_WITH_INACTIVE_ROLE";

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
        getInstance(IUserProvider.class).setUser(new_(User.class, User.system_users.VIRTUAL_USER.name()).setBase(true));

        assertThat(describe(produceMenu()))
                .isEqualTo("Assets[Asset, Meter, Administration[Make, Model]], Work[Work Order, Knowledge[Fault]]");
    }

    @Test
    public void menu_carries_the_name_of_the_current_user() {
        assertThat(produceMenuFor(USER_OF_ASSETS).getUserName()).isEqualTo(USER_OF_ASSETS);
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

        createUser(USER_OF_ASSETS, assets);
        createUser(USER_OF_ASSETS_AND_WORK, assets, work);
        createUser(USER_WITHOUT_ROLES);
        createUser(USER_WITH_INACTIVE_ROLE, inactive);
        save(co$(UserRole.class).findByKey(inactive.getKey()).setActive(false));
    }

    private UserRole createRole(final String key, final Class<?>... accessibleItemTypes) {
        final var role = save(new_(UserRole.class, key, key).setActive(true));
        final var tokenProvider = getInstance(ISecurityTokenProvider.class);
        final SecurityRoleAssociationCo co$Association = co$(SecurityRoleAssociation.class);
        co$Association.addAssociations(Stream.of(accessibleItemTypes)
                .map(type -> MAIN_MENU_ITEM_ACCESS.forClassName().formatted(type.getSimpleName()))
                .map(tokenName -> co$Association.new_().setRole(role).setSecurityToken(tokenProvider.getTokenByName(tokenName).orElseThrow()))
                .toList());
        return role;
    }

    private void createUser(final String key, final UserRole... roles) {
        final var user = save(new_(User.class, key).setBase(true).setEmail(key + "@unit-test.software").setActive(true));
        Stream.of(roles).forEach(role -> save(new_composite(UserAndRoleAssociation.class, user, role)));
    }

    private Menu produceMenuFor(final String username) {
        getInstance(IUserProvider.class).setUser(co(User.class).findByKey(username));
        return produceMenu();
    }

    private Menu produceMenu() {
        final var producer = new MenuProducer(
                MENU_RETRIEVER,
                getInstance(IUserProvider.class),
                getInstance(IDeviceProvider.class),
                getInstance(IAuthorisationModel.class),
                getInstance(ISecurityTokenProvider.class),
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

}
