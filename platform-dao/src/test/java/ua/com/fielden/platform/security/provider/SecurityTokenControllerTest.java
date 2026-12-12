package ua.com.fielden.platform.security.provider;

import org.junit.Test;
import ua.com.fielden.platform.security.ISecurityToken;
import ua.com.fielden.platform.security.tokens.AlwaysAccessibleToken;
import ua.com.fielden.platform.security.tokens.user.UserRole_CanRead_Token;
import ua.com.fielden.platform.security.tokens.user.UserRole_CanSave_Token;
import ua.com.fielden.platform.security.tokens.user.User_CanRead_Token;
import ua.com.fielden.platform.security.tokens.user.User_CanSave_Token;
import ua.com.fielden.platform.security.user.SecurityRoleAssociation;
import ua.com.fielden.platform.security.user.SecurityRoleAssociationCo;
import ua.com.fielden.platform.security.user.User;
import ua.com.fielden.platform.security.user.UserAndRoleAssociation;
import ua.com.fielden.platform.security.user.UserRole;
import ua.com.fielden.platform.test_config.AbstractDaoTestCase;

import java.util.Collection;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/// A test case for determining which security tokens are accessible to a user.
///
public class SecurityTokenControllerTest extends AbstractDaoTestCase {

    private static final String USER = "USER_WITH_TWO_ROLES";

    @Test
    public void accessible_tokens_are_those_of_the_specified_tokens_that_are_granted_to_any_role_of_the_user() {
        assertThat(accessible(List.of(User_CanRead_Token.class, UserRole_CanRead_Token.class, User_CanSave_Token.class)))
                .containsExactlyInAnyOrder(User_CanRead_Token.class, UserRole_CanRead_Token.class);
        // `UserRole_CanRead_Token` is also granted, but was not specified.
        assertThat(accessible(List.of(User_CanRead_Token.class))).containsExactly(User_CanRead_Token.class);
    }

    @Test
    public void inactive_grants_are_not_accessible() {
        assertThat(accessible(List.of(UserRole_CanSave_Token.class))).isEmpty();
    }

    @Test
    public void always_accessible_token_is_accessible_without_a_grant() {
        assertThat(accessible(List.of(AlwaysAccessibleToken.class, User_CanSave_Token.class))).containsExactly(AlwaysAccessibleToken.class);
    }

    @Test
    public void no_tokens_are_accessible_if_none_were_specified() {
        assertThat(accessible(List.of())).isEmpty();
    }

    @Test
    public void accessible_tokens_agree_with_canAccess_for_each_token() {
        final var controller = getInstance(ISecurityTokenController.class);
        final var user = co(User.class).findByKey(USER);
        final Collection<Class<? extends ISecurityToken>> allTokens = getInstance(ISecurityTokenProvider.class).allSecurityTokens();

        assertThat(controller.accessible(user, allTokens))
                .containsExactlyInAnyOrderElementsOf(allTokens.stream().filter(token -> controller.canAccess(user, token)).toList());
    }

    private Set<Class<? extends ISecurityToken>> accessible(final Collection<Class<? extends ISecurityToken>> tokens) {
        return getInstance(ISecurityTokenController.class).accessible(co(User.class).findByKey(USER), tokens);
    }

    @Override
    protected void populateDomain() {
        super.populateDomain();

        final var user = save(new_(User.class, USER).setBase(true).setEmail(USER + "@unit-test.software").setActive(true));
        final SecurityRoleAssociationCo co$Association = co$(SecurityRoleAssociation.class);

        final var role1 = save(new_(UserRole.class, "ROLE_1", "Role 1").setActive(true));
        save(new_composite(UserAndRoleAssociation.class, user, role1));
        final var revoked = co$Association.new_().setRole(role1).setSecurityToken(UserRole_CanSave_Token.class);
        co$Association.addAssociations(List.of(co$Association.new_().setRole(role1).setSecurityToken(User_CanRead_Token.class), revoked));
        co$Association.removeAssociations(List.of(revoked));

        final var role2 = save(new_(UserRole.class, "ROLE_2", "Role 2").setActive(true));
        save(new_composite(UserAndRoleAssociation.class, user, role2));
        co$Association.addAssociations(List.of(co$Association.new_().setRole(role2).setSecurityToken(UserRole_CanRead_Token.class)));
    }

}
