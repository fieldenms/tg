package ua.com.fielden.platform.entity_centre.review.criteria;

import org.junit.Test;
import ua.com.fielden.platform.error.Result;
import ua.com.fielden.platform.security.AbstractAuthorisationModel;
import ua.com.fielden.platform.security.ISecurityToken;
import ua.com.fielden.platform.security.provider.ISecurityTokenProvider;
import ua.com.fielden.platform.security.provider.SecurityTokenNode;
import ua.com.fielden.platform.security.tokens.MainMenuItemTokenSpec;
import ua.com.fielden.platform.security.tokens.TokenUtils;
import ua.com.fielden.platform.security.tokens.user.User_CanRead_Token;
import ua.com.fielden.platform.security.user.User;
import ua.com.fielden.platform.ui.menu.MiWithConfigurationSupport;
import ua.com.fielden.platform.ui.menu.sample.MiUser;
import ua.com.fielden.platform.ui.menu.sample.MiUserRole;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.SortedSet;

import static org.assertj.core.api.Assertions.assertThat;
import static ua.com.fielden.platform.error.Result.failure;
import static ua.com.fielden.platform.error.Result.successful;
import static ua.com.fielden.platform.security.tokens.TokenUtils.authoriseCentreReading;

/// A test case for authorisation of reading by entity centres, see [TokenUtils#authoriseCentreReading].
/// The main menu of this test case contains only the centre of users, [MiUser].
///
public class CentreReadingAuthorisationTest {

    @Test
    public void granted_access_token_of_the_menu_item_is_sufficient() {
        assertThat(authoriseUserCentre(Optional.of(MiUser.class), MiUser_MainMenuCanAccess_Token.class).isSuccessful()).isTrue();
    }

    @Test
    public void centre_in_the_main_menu_is_denied_by_the_access_token_of_its_menu_item_even_if_reading_of_the_entity_type_is_granted() {
        assertThat(authoriseUserCentre(Optional.of(MiUser.class), User_CanRead_Token.class).getMessage()).isEqualTo(denied(MiUser_MainMenuCanAccess_Token.class));
        assertThat(authoriseUserCentre(Optional.of(MiUser.class)).getMessage()).isEqualTo(denied(MiUser_MainMenuCanAccess_Token.class));
    }

    @Test
    public void centre_outside_of_the_main_menu_needs_the_reading_token_of_the_entity_type() {
        // Centre `MiUserRole` is not in the main menu.
        // The granted token belongs to another centre for the same entity type.
        assertThat(authoriseUserCentre(Optional.of(MiUserRole.class), MiUser_MainMenuCanAccess_Token.class).getMessage()).isEqualTo(denied(User_CanRead_Token.class));
        assertThat(authoriseUserCentre(Optional.of(MiUserRole.class), User_CanRead_Token.class).isSuccessful()).isTrue();
    }

    @Test
    public void unknown_centre_needs_the_reading_token_of_the_entity_type() {
        assertThat(authoriseUserCentre(Optional.empty(), MiUser_MainMenuCanAccess_Token.class).getMessage()).isEqualTo(denied(User_CanRead_Token.class));
        assertThat(authoriseUserCentre(Optional.empty(), User_CanRead_Token.class).isSuccessful()).isTrue();
    }

    @Test
    public void authorised_tokens_are_those_that_are_granted() {
        final var model = new Authorisation(Set.of(MiUser_MainMenuCanAccess_Token.class));
        assertThat(model.authorised(List.of(MiUser_MainMenuCanAccess_Token.class, User_CanRead_Token.class))).containsExactly(MiUser_MainMenuCanAccess_Token.class);
        assertThat(model.authorised(List.of())).isEmpty();
    }

    @SafeVarargs
    private static Result authoriseUserCentre(
            final Optional<Class<? extends MiWithConfigurationSupport<?>>> maybeMiType,
            final Class<? extends ISecurityToken>... grantedTokens)
    {
        return authoriseCentreReading(maybeMiType, User.class, new Authorisation(Set.of(grantedTokens)), PROVIDER);
    }

    private static String denied(final Class<? extends ISecurityToken> token) {
        return "Denied [%s].".formatted(token.getSimpleName());
    }

    static class MiUser_MainMenuCanAccess_Token implements ISecurityToken {}

    private static class Authorisation extends AbstractAuthorisationModel {

        private final Set<Class<? extends ISecurityToken>> grantedTokens;

        private Authorisation(final Set<Class<? extends ISecurityToken>> grantedTokens) {
            this.grantedTokens = grantedTokens;
        }

        @Override
        public Result authorise(final Class<? extends ISecurityToken> token) {
            return grantedTokens.contains(token) ? successful() : failure(denied(token));
        }
    }

    private static final ISecurityTokenProvider PROVIDER = new ISecurityTokenProvider() {

        private final List<Class<? extends ISecurityToken>> tokens = List.of(MiUser_MainMenuCanAccess_Token.class, User_CanRead_Token.class);

        @Override
        @SuppressWarnings("unchecked")
        public <T extends ISecurityToken> Optional<Class<T>> getTokenByName(final String tokenClassSimpleName) {
            return tokens.stream().filter(token -> token.getSimpleName().equals(tokenClassSimpleName)).map(token -> (Class<T>) token).findFirst();
        }

        @Override public SortedSet<SecurityTokenNode> getTopLevelSecurityTokenNodes() { throw new UnsupportedOperationException(); }
        @Override public Collection<Class<? extends ISecurityToken>> allSecurityTokens() { return tokens; }
        @Override public void registerMainMenuItemTokens(final Collection<MainMenuItemTokenSpec> specs) { throw new UnsupportedOperationException(); }
    };

}
