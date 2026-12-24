package ua.com.fielden.platform.security.provider;

import com.google.inject.Inject;
import com.google.inject.Singleton;

import ua.com.fielden.platform.entity.factory.ICompanionObjectFinder;
import ua.com.fielden.platform.security.ISecurityToken;
import ua.com.fielden.platform.security.tokens.AlwaysAccessibleToken;
import ua.com.fielden.platform.security.user.SecurityRoleAssociation;
import ua.com.fielden.platform.security.user.SecurityRoleAssociationCo;
import ua.com.fielden.platform.security.user.User;
import ua.com.fielden.platform.utils.StreamUtils;

import java.util.Collection;
import java.util.HashSet;
import java.util.Set;

import static java.util.Collections.unmodifiableSet;
import static ua.com.fielden.platform.entity.query.fluent.EntityQueryUtils.fetchNone;
import static ua.com.fielden.platform.entity.query.fluent.EntityQueryUtils.from;
import static ua.com.fielden.platform.security.user.SecurityRoleAssociation.SECURITY_TOKEN;

/**
 * A thread-safe implementation of {@link ISecurityTokenController}.
 *
 * @author TG Team
 *
 */
@Singleton
public class SecurityTokenController implements ISecurityTokenController {

    private static final int MAX_NUMBER_OF_TOKENS_PER_QUERY = 500;

    private final ICompanionObjectFinder coFinder;

    /**
     * Creates new instance of SecurityTokenController with twelve user roles and security tokens
     */
    @Inject
    public SecurityTokenController(final ICompanionObjectFinder coFinder) {
        this.coFinder = coFinder;
    }

    @Override
    public boolean canAccess(final User user, final Class<? extends ISecurityToken> securityTokenClass) {
        if (securityTokenClass == AlwaysAccessibleToken.class) {
            return true;
        }
        final SecurityRoleAssociationCo coSecurityRoleAssociation = coFinder.find(SecurityRoleAssociation.class, true);
        return coSecurityRoleAssociation.countActiveAssociations(user, securityTokenClass) > 0;
    }

    @Override
    public Set<Class<? extends ISecurityToken>> accessible(final User user, final Collection<? extends Class<? extends ISecurityToken>> tokens) {
        final SecurityRoleAssociationCo coSecurityRoleAssociation = coFinder.find(SecurityRoleAssociation.class, true);
        final Set<Class<? extends ISecurityToken>> accessibleTokens = new HashSet<>();
        if (tokens.contains(AlwaysAccessibleToken.class)) {
            accessibleTokens.add(AlwaysAccessibleToken.class);
        }
        // The number of tokens may exceed the maximum number of query parameters.
        StreamUtils.windowed(tokens.stream(), MAX_NUMBER_OF_TOKENS_PER_QUERY).forEach(window -> {
            final var query = coSecurityRoleAssociation.selectActiveAssociations(user, window);
            coSecurityRoleAssociation.getAllEntities(from(query).with(fetchNone(SecurityRoleAssociation.class).with(SECURITY_TOKEN)).model())
                    .forEach(association -> accessibleTokens.add(association.getSecurityToken()));
        });
        return unmodifiableSet(accessibleTokens);
    }

}
