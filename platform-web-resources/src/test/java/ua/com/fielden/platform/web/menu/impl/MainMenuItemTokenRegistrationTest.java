package ua.com.fielden.platform.web.menu.impl;

import com.google.inject.Inject;
import org.junit.Test;
import ua.com.fielden.platform.security.AuditModuleToken;
import ua.com.fielden.platform.security.ISecurityToken;
import ua.com.fielden.platform.security.provider.ISecurityTokenProvider;
import ua.com.fielden.platform.web.app.IWebUiConfig;
import ua.com.fielden.platform.web.resources.test.AbstractWebResourceWithDaoTestCase;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static ua.com.fielden.platform.security.SecurityTokenInfoUtils.isTopLevel;
import static ua.com.fielden.platform.security.SecurityTokenInfoUtils.shortDesc;

/// A test case for registration of access tokens for the items of the main menus upon initialisation of the Web UI.
/// The main menus are those of the Web UI configuration for tests of web resources.
///
public class MainMenuItemTokenRegistrationTest extends AbstractWebResourceWithDaoTestCase {

    @Inject private IWebUiConfig webUiConfig;
    @Inject private ISecurityTokenProvider securityTokenProvider;

    @Test
    public void item_in_both_menus_has_one_token_with_the_title_and_the_parent_according_to_the_desktop_menu() {
        final var token = token("MiUserRole_MainMenuCanAccess_Token");

        assertThat(shortDesc(token)).isEqualTo("Main Menu: User Role Can Access");
        assertThat(token.getSuperclass()).isEqualTo(AuditModuleToken.class);
    }

    @Test
    public void item_in_only_the_mobile_menu_has_a_token_according_to_the_mobile_menu() {
        final var token = token("TgVehicleModel_MainMenuCanAccess_Token");

        assertThat(shortDesc(token)).isEqualTo("Main Menu: Vehicle Model on Mobile Can Access");
        assertThat(isTopLevel(token)).isTrue();
    }

    @Test
    public void tokens_remain_the_same_if_the_web_ui_configuration_is_reloaded() {
        final var tokens = List.copyOf(securityTokenProvider.allSecurityTokens());

        // Reloading is performed by `AppIndexResource` during development.
        webUiConfig.clearConfiguration();
        webUiConfig.initConfiguration();
        webUiConfig.registerMainMenuItemTokens();

        assertThat(securityTokenProvider.allSecurityTokens()).containsExactlyInAnyOrderElementsOf(tokens);
    }

    private Class<? extends ISecurityToken> token(final String simpleName) {
        return securityTokenProvider.getTokenByName(simpleName).orElseThrow();
    }

}
