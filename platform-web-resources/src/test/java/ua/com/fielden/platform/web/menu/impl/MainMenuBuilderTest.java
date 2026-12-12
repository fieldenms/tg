package ua.com.fielden.platform.web.menu.impl;

import com.google.inject.Inject;
import org.junit.Test;
import ua.com.fielden.platform.menu.ModuleMenu;
import ua.com.fielden.platform.menu.ModuleMenuItem;
import ua.com.fielden.platform.sample.domain.TgVehicleModel;
import ua.com.fielden.platform.security.AuditModuleToken;
import ua.com.fielden.platform.security.ISecurityToken;
import ua.com.fielden.platform.security.tokens.MainMenuItemTokenSpec;
import ua.com.fielden.platform.security.tokens.user.UserRole_CanRead_Token;
import ua.com.fielden.platform.ui.menu.sample.MiUserRole;
import ua.com.fielden.platform.web.app.IWebUiConfig;
import ua.com.fielden.platform.web.centre.EntityCentre;
import ua.com.fielden.platform.web.custom_view.AbstractCustomView;
import ua.com.fielden.platform.web.interfaces.ILayout.Device;
import ua.com.fielden.platform.web.menu.IModuleMenuConfig;
import ua.com.fielden.platform.web.menu.module.IModuleConfigWithAction;
import ua.com.fielden.platform.web.resources.test.AbstractWebResourceWithDaoTestCase;
import ua.com.fielden.platform.web.view.master.EntityMaster;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

/// A test case for the main menu that is built, including the specifications of access tokens for its items.
///
public class MainMenuBuilderTest extends AbstractWebResourceWithDaoTestCase {

    @Inject private IWebUiConfig webUiConfig;

    @Test
    public void items_are_identified_by_the_types_of_their_views() {
        final var builder = new MainMenuBuilder(webUiConfig);
        menu(builder.addModule("Module").description("Module"))
                .addMenuItem("Centre").description("Centre").centre(centre()).done()
                .addMenuItem("Master").description("Master").master(master()).done()
                .addMenuItem("Custom View").description("Custom View").view(customView()).done()
                .addMenuItem("Group").description("Group")
                    .addMenuItem("Centre").description("Centre").centre(centre()).done()
                    .addMenuItem("Master").description("Master").master(master()).done()
                    .addMenuItem("Custom View").description("Custom View").view(customView()).done()
                .done()
            .done()
        .done();

        assertThat(specs(builder)).extracting(MainMenuItemTokenSpec::itemType).containsExactly(
                MiUserRole.class, TgVehicleModel.class, customView().getClass(),
                MiUserRole.class, TgVehicleModel.class, customView().getClass());
    }

    @Test
    public void menu_items_carry_the_types_that_identify_them_except_for_groups() {
        final var builder = new MainMenuBuilder(webUiConfig);
        menu(builder.addModule("Module").description("Module"))
                .addMenuItem("Centre").description("Centre").centre(centre()).done()
                .addMenuItem("Group").description("Group")
                    .addMenuItem("Master").description("Master").master(master()).done()
                .done()
                .addMenuItem("Without View").description("Without View").view(null).done()
            .done()
        .done()
        .setLayoutFor(Device.DESKTOP, null, "[[]]").setLayoutFor(Device.TABLET, null, "[[]]").setLayoutFor(Device.MOBILE, null, "[[]]");

        final List<ModuleMenuItem> items = builder.getMenu().getMenu().getFirst().getMenu();
        assertThat(items).extracting(ModuleMenuItem::getItemType).containsExactly("MiUserRole", null, null);
        assertThat(items.get(1).getMenu()).extracting(ModuleMenuItem::getItemType).containsExactly("TgVehicleModel");
    }

    @Test
    public void title_includes_the_group_unless_the_item_is_outside_a_group_or_the_group_declares_its_own_token() {
        final var builder = new MainMenuBuilder(webUiConfig);
        menu(builder.addModule("Module").description("Module").securityToken(AuditModuleToken.class))
                .addMenuItem("Item").description("Item").centre(centre()).done()
                .addMenuItem("Group").description("Group")
                    .addMenuItem("Item").description("Item").centre(centre()).done()
                .done()
                .addMenuItem("Group with Token").description("Group with Token").securityToken(UserRole_CanRead_Token.class)
                    .addMenuItem("Item").description("Item").centre(centre()).done()
                .done()
            .done()
        .done();

        assertThat(specs(builder)).extracting(MainMenuItemTokenSpec::itemTitle).containsExactly("Item", "Group › Item", "Item");
    }

    @Test
    public void parent_is_the_token_of_the_group_if_declared_and_otherwise_that_of_the_module() {
        final var builder = new MainMenuBuilder(webUiConfig);
        menu(builder.addModule("Module").description("Module").securityToken(AuditModuleToken.class))
                .addMenuItem("Item").description("Item").centre(centre()).done()
                .addMenuItem("Group").description("Group")
                    .addMenuItem("Item").description("Item").centre(centre()).done()
                .done()
                .addMenuItem("Group with Token").description("Group with Token").icon("icon").securityToken(UserRole_CanRead_Token.class)
                    .addMenuItem("Item").description("Item").centre(centre()).done()
                .done()
            .done()
        .done();

        assertThat(specs(builder)).extracting(MainMenuItemTokenSpec::maybeParentToken)
                .containsExactly(token(AuditModuleToken.class), token(AuditModuleToken.class), token(UserRole_CanRead_Token.class));
    }

    @Test
    public void item_of_a_module_without_a_token_has_no_parent_token() {
        final var builder = new MainMenuBuilder(webUiConfig);
        menu(builder.addModule("Module").description("Module"))
                .addMenuItem("Item").description("Item").centre(centre()).done()
            .done()
        .done();

        assertThat(specs(builder)).extracting(MainMenuItemTokenSpec::maybeParentToken).containsExactly(Optional.empty());
    }

    @Test
    public void items_without_a_view_and_modules_without_a_menu_have_no_access_tokens() {
        final var builder = new MainMenuBuilder(webUiConfig);
        menu(builder.addModule("Module").description("Module"))
                .addMenuItem("Without View").description("Without View").view(null).done()
                .addMenuItem("Group").description("Group")
                    .addMenuItem("Without View").description("Without View").view(null).done()
                .done()
            .done()
        .done()
        .addModule("Without Menu").description("Without Menu").icon("").detailIcon("").bgColor("").captionBgColor("").view(null).done();

        assertThat(specs(builder)).isEmpty();
    }

    @Test
    public void module_carries_its_glyph_if_one_is_declared() {
        final var builder = new MainMenuBuilder(webUiConfig);
        builder.addModule("With Glyph").description("With Glyph").icon("icon").detailIcon("detail-icon").glyph("glyph").bgColor("#111111").captionBgColor("#222222")
            .menu()
                .addMenuItem("Centre").description("Centre").centre(centre()).done()
            .done()
        .done()
        .addModule("Without Glyph").description("Without Glyph").icon("icon").detailIcon("detail-icon").bgColor("#111111").captionBgColor("#222222")
            .menu()
                .addMenuItem("Centre").description("Centre").centre(centre()).done()
            .done()
        .done()
        .setLayoutFor(Device.DESKTOP, null, "[[]]").setLayoutFor(Device.TABLET, null, "[[]]").setLayoutFor(Device.MOBILE, null, "[[]]");

        assertThat(builder.getMenu().getMenu())
                .extracting(ModuleMenu::getKey, ModuleMenu::getGlyph, ModuleMenu::getIcon, ModuleMenu::getDetailIcon, ModuleMenu::getBgColor, ModuleMenu::getCaptionBgColor)
                .containsExactly(
                        tuple("With Glyph", "glyph", "icon", "detail-icon", "#111111", "#222222"),
                        tuple("Without Glyph", null, "icon", "detail-icon", "#111111", "#222222"));
    }

    private static IModuleMenuConfig menu(final IModuleConfigWithAction moduleConfig) {
        return moduleConfig.icon("").detailIcon("").bgColor("").captionBgColor("").menu();
    }

    private static List<MainMenuItemTokenSpec> specs(final MainMenuBuilder builder) {
        return builder.streamMenuItemTokenSpecs().toList();
    }

    private static Optional<Class<? extends ISecurityToken>> token(final Class<? extends ISecurityToken> token) {
        return Optional.of(token);
    }

    private EntityCentre<?> centre() {
        return webUiConfig.getCentres().get(MiUserRole.class);
    }

    private EntityMaster<?> master() {
        return webUiConfig.getMasters().get(TgVehicleModel.class);
    }

    private AbstractCustomView customView() {
        return webUiConfig.getCustomViews().get("custom-view-in-main-menu");
    }

}
