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
import static ua.com.fielden.platform.security.tokens.MainMenuItemTokenSpec.ERR_ITEM_TYPE_WITHOUT_NAME;
import static ua.com.fielden.platform.security.tokens.Template.MAIN_MENU_ITEM_ACCESS;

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

        final var token = token("MiUser_MainMenuCanAccess_Token");
        assertThat(token.getName()).isEqualTo("ua.com.fielden.platform.security.provider.main_menu.MiUser_MainMenuCanAccess_Token");
        assertThat(shortDesc(token)).isEqualTo("Main Menu: Users › User Can Access");
        assertThat(longDesc(token)).isEqualTo(MAIN_MENU_ITEM_ACCESS.forDesc());
    }

    @Test
    public void token_of_an_item_is_placed_under_its_parent_token() {
        provider.registerMainMenuItemTokens(List.of(spec(MiUser.class, "User", AuditModuleToken.class)));

        final var token = token("MiUser_MainMenuCanAccess_Token");
        assertThat(token.getSuperclass()).isEqualTo(AuditModuleToken.class);
        assertThat(provider.getTopLevelSecurityTokenNodes()).extracting(SecurityTokenNode::getToken).doesNotContain(token);
        final var parentNode = provider.getTopLevelSecurityTokenNodes().stream().filter(node -> node.getToken() == AuditModuleToken.class).findFirst().orElseThrow();
        assertThat(parentNode.getSubTokenNode(token)).isNotNull();
    }

    @Test
    public void node_of_a_generated_token_has_the_template_of_main_menu_items_and_the_node_of_its_module_token_has_none() {
        provider.registerMainMenuItemTokens(List.of(spec(MiUser.class, "User", AuditModuleToken.class)));

        final var moduleNode = provider.getTopLevelSecurityTokenNodes().stream().filter(node -> node.getToken() == AuditModuleToken.class).findFirst().orElseThrow();
        assertThat(moduleNode.getTemplate()).isEmpty();
        assertThat(moduleNode.getSubTokenNode(token("MiUser_MainMenuCanAccess_Token")).getTemplate()).contains(MAIN_MENU_ITEM_ACCESS);
    }

    @Test
    public void token_of_an_item_without_a_parent_token_is_placed_at_the_top_level() {
        provider.registerMainMenuItemTokens(List.of(new MainMenuItemTokenSpec(MiUser.class, "User", Optional.empty())));

        assertThat(provider.getTopLevelSecurityTokenNodes()).extracting(SecurityTokenNode::getToken).contains(token("MiUser_MainMenuCanAccess_Token"));
    }

    @Test
    public void tokens_of_items_are_added_to_the_existing_tokens() {
        final var existingTokens = List.copyOf(provider.allSecurityTokens());

        provider.registerMainMenuItemTokens(List.of(spec(MiUser.class, "User", AuditModuleToken.class), spec(MiUserRole.class, "User Role", AuditModuleToken.class)));

        assertThat(provider.allSecurityTokens())
                .hasSize(existingTokens.size() + 2)
                .containsAll(existingTokens)
                .contains(token("MiUser_MainMenuCanAccess_Token"), token("MiUserRole_MainMenuCanAccess_Token"));
    }

    @Test
    public void items_of_the_same_type_share_a_token_with_the_title_and_the_parent_of_the_first_of_them() {
        provider.registerMainMenuItemTokens(List.of(spec(MiUser.class, "First", AuditModuleToken.class), spec(MiUser.class, "Second", UserRole_CanRead_Token.class)));

        final var token = token("MiUser_MainMenuCanAccess_Token");
        assertThat(shortDesc(token)).isEqualTo("Main Menu: First Can Access");
        assertThat(token.getSuperclass()).isEqualTo(AuditModuleToken.class);
    }

    @Test
    public void repeated_registration_keeps_the_existing_tokens_and_adds_those_of_new_items() {
        provider.registerMainMenuItemTokens(List.of(spec(MiUser.class, "User", AuditModuleToken.class)));
        final var token = token("MiUser_MainMenuCanAccess_Token");

        provider.registerMainMenuItemTokens(List.of(spec(MiUser.class, "User", AuditModuleToken.class), spec(MiUserRole.class, "User Role", AuditModuleToken.class)));

        assertThat(token("MiUser_MainMenuCanAccess_Token")).isSameAs(token);
        assertThat(provider.getTokenByName("MiUserRole_MainMenuCanAccess_Token")).isPresent();
    }

    @Test
    public void items_identified_by_different_types_with_the_same_simple_name_are_rejected_and_no_tokens_are_registered() {
        final var existingTokens = List.copyOf(provider.allSecurityTokens());

        assertThatThrownBy(() -> provider.registerMainMenuItemTokens(List.of(
                spec(MiUserRole.class, "User Role", AuditModuleToken.class),
                spec(MiUser.class, "User", AuditModuleToken.class),
                spec(Other.MiUser.class, "Other User", AuditModuleToken.class))))
                .isInstanceOf(SecurityException.class)
                .hasMessage(ERR_AMBIGUOUS_MAIN_MENU_ITEM_TOKEN, "MiUser_MainMenuCanAccess_Token", "Other User", MiUser.class.getName(), Other.MiUser.class.getName());
        assertThat(provider.allSecurityTokens()).containsExactlyInAnyOrderElementsOf(existingTokens);
    }

    @Test
    public void token_declared_by_an_application_for_an_item_is_used_instead_of_generating_one() {
        final var existingTokens = List.copyOf(provider.allSecurityTokens());

        provider.registerMainMenuItemTokens(List.of(spec(Other.MiWithDeclaredToken.class, "With Declared Token", AuditModuleToken.class)));

        assertThat(token("MiWithDeclaredToken_MainMenuCanAccess_Token")).isEqualTo(MiWithDeclaredToken_MainMenuCanAccess_Token.class);
        assertThat(provider.allSecurityTokens()).containsExactlyInAnyOrderElementsOf(existingTokens);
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

    /// Holds types that identify items, including one whose simple name coincides with that of another type.
    ///
    private static class Other {
        static class MiUser {}
        static class MiWithDeclaredToken {}
    }

    /// A token that is discovered by the provider, as it is declared in the package of security tokens.
    ///
    public static class MiWithDeclaredToken_MainMenuCanAccess_Token implements ISecurityToken {
        public static final String TITLE = "With Declared Token Can Access";
        public static final String DESC = "Authorises access to an item of the main menu.";
    }

}
