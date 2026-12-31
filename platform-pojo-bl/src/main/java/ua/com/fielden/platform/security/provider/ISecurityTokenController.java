package ua.com.fielden.platform.security.provider;

import ua.com.fielden.platform.security.ISecurityToken;
import ua.com.fielden.platform.security.user.User;

import java.util.Collection;
import java.util.Set;

import static java.util.stream.Collectors.toUnmodifiableSet;

/**
 * Controller interface that provides a contract for retrieving and saving user roles associated with security tokens.
 * 
 * @author TG Team
 * 
 */
public interface ISecurityTokenController {

    /** Checks whether the passed in user and token are associated, indicating ability for the user to access annotated with this token methods. */
    boolean canAccess(final User user, final Class<? extends ISecurityToken> securityTokenClass);

    /// Returns those of `tokens` that are associated with the user, as determined by [#canAccess(User, Class)].
    ///
    default Set<Class<? extends ISecurityToken>> accessible(final User user, final Collection<? extends Class<? extends ISecurityToken>> tokens) {
        return tokens.stream().filter(token -> canAccess(user, token)).collect(toUnmodifiableSet());
    }

}