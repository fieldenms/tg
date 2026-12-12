package ua.com.fielden.platform.security.provider;

import com.google.inject.AbstractModule;
import com.google.inject.Injector;
import com.google.inject.name.Names;
import org.junit.Test;
import ua.com.fielden.platform.ioc.ApplicationInjectorFactory;
import ua.com.fielden.platform.security.AuditModuleToken;
import ua.com.fielden.platform.security.ISecurityToken;
import ua.com.fielden.platform.security.exceptions.SecurityException;
import ua.com.fielden.platform.security.tokens.MainMenuItemTokenSpec;
import ua.com.fielden.platform.security.tokens.user.User_CanRead_Token;
import ua.com.fielden.platform.security.tokens.user.UserRole_CanRead_Token;
import ua.com.fielden.platform.test.CommonEntityTestIocModuleWithPropertyFactory;
import ua.com.fielden.platform.ui.menu.sample.MiUser;
import ua.com.fielden.platform.ui.menu.sample.MiUserRole;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static ua.com.fielden.platform.security.SecurityTokenInfoUtils.longDesc;
import static ua.com.fielden.platform.security.SecurityTokenInfoUtils.shortDesc;
import static ua.com.fielden.platform.security.provider.SecurityTokenProvider.ERR_AMBIGUOUS_MAIN_MENU_ITEM_TOKEN;
import static ua.com.fielden.platform.security.provider.SecurityTokenProvider.ERR_MAIN_MENU_ITEM_TOKEN_EXISTS;
import static ua.com.fielden.platform.security.tokens.MainMenuItemTokenSpec.ERR_ITEM_TYPE_WITHOUT_NAME;
import static ua.com.fielden.platform.security.tokens.Template.MAIN_MENU_ITEM_ACCESS;
import static ua.com.fielden.platform.security.tokens.TokenUtils.generatedFrom;

/// A test case for generation and registration of security tokens for the items of the main menu.
///
public class MainMenuItemSecurityTokensTest {

    private final Injector injector = new ApplicationInjectorFactory()
            .add(new CommonEntityTestIocModuleWithPropertyFactory())
            .add(new AbstractModule() {
                @Override protected void configure() {
                    bindConstant().annotatedWith(Names.named("tokens.path")).to("target/test-classes");
                    bindConstant().annotatedWith(Names.named("tokens.package")).to("ua.com.fielden.platform.security.provider");
                }
            })
            .getInjector();

    private final ISecurityTokenProvider provider = injector.getInstance(ISecurityTokenProvider.class);

    @Test
    public void token_of_an_item_is_named_after_its_type_in_package_main_menu_and_titled_after_the_item() {
        provider.registerMainMenuItemTokens(List.of(spec(MiUser.class, "Users › User", AuditModuleToken.class)));

        final var token = token("MiUser_CanAccess_Token");
        assertThat(token.getName()).isEqualTo("ua.com.fielden.platform.security.provider.main_menu.MiUser_CanAccess_Token");
        assertThat(shortDesc(token)).isEqualTo("Main Menu: Users › User Can Access");
        assertThat(longDesc(token)).isEqualTo(MAIN_MENU_ITEM_ACCESS.forDesc());
    }

    @Test
    public void token_of_an_item_records_the_template_it_was_generated_with() {
        provider.registerMainMenuItemTokens(List.of(spec(MiUser.class, "User", AuditModuleToken.class)));

        assertThat(generatedFrom(token("MiUser_CanAccess_Token"))).contains(MAIN_MENU_ITEM_ACCESS);
        assertThat(generatedFrom(User_CanRead_Token.class)).isEmpty();
    }

    @Test
    public void token_of_an_item_is_placed_under_its_parent_token() {
        provider.registerMainMenuItemTokens(List.of(spec(MiUser.class, "User", AuditModuleToken.class)));

        final var token = token("MiUser_CanAccess_Token");
        assertThat(token.getSuperclass()).isEqualTo(AuditModuleToken.class);
        assertThat(provider.getTopLevelSecurityTokenNodes()).extracting(SecurityTokenNode::getToken).doesNotContain(token);
        final var parentNode = provider.getTopLevelSecurityTokenNodes().stream().filter(node -> node.getToken() == AuditModuleToken.class).findFirst().orElseThrow();
        assertThat(parentNode.getSubTokenNode(token)).isNotNull();
    }

    @Test
    public void token_of_an_item_without_a_parent_token_is_placed_at_the_top_level() {
        provider.registerMainMenuItemTokens(List.of(new MainMenuItemTokenSpec(MiUser.class, "User", Optional.empty())));

        assertThat(provider.getTopLevelSecurityTokenNodes()).extracting(SecurityTokenNode::getToken).contains(token("MiUser_CanAccess_Token"));
    }

    @Test
    public void tokens_of_items_are_added_to_the_existing_tokens() {
        final var existingTokens = List.copyOf(provider.allSecurityTokens());

        provider.registerMainMenuItemTokens(List.of(spec(MiUser.class, "User", AuditModuleToken.class), spec(MiUserRole.class, "User Role", AuditModuleToken.class)));

        assertThat(provider.allSecurityTokens())
                .hasSize(existingTokens.size() + 2)
                .containsAll(existingTokens)
                .contains(token("MiUser_CanAccess_Token"), token("MiUserRole_CanAccess_Token"));
    }

    @Test
    public void items_of_the_same_type_share_a_token_with_the_title_and_the_parent_of_the_first_of_them() {
        provider.registerMainMenuItemTokens(List.of(spec(MiUser.class, "First", AuditModuleToken.class), spec(MiUser.class, "Second", UserRole_CanRead_Token.class)));

        final var token = token("MiUser_CanAccess_Token");
        assertThat(shortDesc(token)).isEqualTo("Main Menu: First Can Access");
        assertThat(token.getSuperclass()).isEqualTo(AuditModuleToken.class);
    }

    @Test
    public void repeated_registration_keeps_the_existing_tokens_and_adds_those_of_new_items() {
        provider.registerMainMenuItemTokens(List.of(spec(MiUser.class, "User", AuditModuleToken.class)));
        final var token = token("MiUser_CanAccess_Token");

        provider.registerMainMenuItemTokens(List.of(spec(MiUser.class, "User", AuditModuleToken.class), spec(MiUserRole.class, "User Role", AuditModuleToken.class)));

        assertThat(token("MiUser_CanAccess_Token")).isSameAs(token);
        assertThat(provider.getTokenByName("MiUserRole_CanAccess_Token")).isPresent();
    }

    @Test
    public void items_identified_by_different_types_with_the_same_simple_name_are_rejected_and_no_tokens_are_registered() {
        final var existingTokens = List.copyOf(provider.allSecurityTokens());

        assertThatThrownBy(() -> provider.registerMainMenuItemTokens(List.of(
                spec(MiUserRole.class, "User Role", AuditModuleToken.class),
                spec(MiUser.class, "User", AuditModuleToken.class),
                spec(Other.MiUser.class, "Other User", AuditModuleToken.class))))
                .isInstanceOf(SecurityException.class)
                .hasMessage(ERR_AMBIGUOUS_MAIN_MENU_ITEM_TOKEN, "MiUser_CanAccess_Token", "Other User", MiUser.class.getName(), Other.MiUser.class.getName());
        assertThat(provider.allSecurityTokens()).containsExactlyInAnyOrderElementsOf(existingTokens);
    }

    @Test
    public void item_whose_token_has_the_simple_name_of_a_token_that_is_not_for_the_main_menu_is_rejected() {
        // Platform token `UserMaster_OpenMain_MenuItem_CanAccess_Token` has the same class-name format, but authorises access to a compound master menu item.
        final var existingToken = token("UserMaster_OpenMain_MenuItem_CanAccess_Token");

        assertThatThrownBy(() -> provider.registerMainMenuItemTokens(List.of(spec(Other.UserMaster_OpenMain_MenuItem.class, "User", AuditModuleToken.class))))
                .isInstanceOf(SecurityException.class)
                .hasMessage(ERR_MAIN_MENU_ITEM_TOKEN_EXISTS, "UserMaster_OpenMain_MenuItem_CanAccess_Token", "User", existingToken.getName());
    }

    @Test
    public void item_cannot_be_identified_by_a_type_without_a_simple_name() {
        final var anonymousType = new Object() {}.getClass();

        assertThatThrownBy(() -> spec(anonymousType, "Anonymous", AuditModuleToken.class))
                .isInstanceOf(SecurityException.class)
                .hasMessage(ERR_ITEM_TYPE_WITHOUT_NAME, "Anonymous", anonymousType.getName());
    }

    private Class<? extends ISecurityToken> token(final String simpleName) {
        return provider.getTokenByName(simpleName).orElseThrow();
    }

    private static MainMenuItemTokenSpec spec(final Class<?> itemType, final String itemTitle, final Class<? extends ISecurityToken> parentToken) {
        return new MainMenuItemTokenSpec(itemType, itemTitle, Optional.of(parentToken));
    }

    /// Holds types, whose simple names coincide with those of other types.
    ///
    private static class Other {
        static class MiUser {}
        static class UserMaster_OpenMain_MenuItem {}
    }

}
