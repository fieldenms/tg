package ua.com.fielden.platform.security;

import ua.com.fielden.platform.error.Result;

import java.util.Collection;
import java.util.Set;

import static java.util.stream.Collectors.toUnmodifiableSet;

/**
 * A contract defining method call authorisation model. There can be a number of possible implementations -- LDAP based, database based or event a simple class not requiring any
 * external information, which is very convenient for testing or prototyping.
 * <p>
 * All information required for authenticating a specific security token must be known by the model. For example, an actual authorisation model implementation may carry information
 * about currently logged in user and check the provided into method <code>authorise</code> token against that user.
 * <p>
 * It should also be possibly, but not required, for an actual implementation to cache authorisation results against security tokens, This should boost performance in case of a
 * complex or slow (think db and network operations) authorisation process.
 * 
 * @author TG Team
 * 
 */
public interface IAuthorisationModel {
    /**
     * Should provide an implementation for security token authorisation.
     * 
     * @param token
     *            -- security token to be authorised
     * @return
     */
    Result authorise(Class<? extends ISecurityToken> token);

    /// Returns those of `tokens` that are authorised.
    ///
    /// This method determines what is accessible, e.g., which items of the main menu to show, rather than guards an operation.
    /// Tokens that are not authorised are therefore an expected outcome and should not be reported, e.g., logged.
    /// Models that access external information should implement this method without a separate access per token.
    ///
    default Set<Class<? extends ISecurityToken>> authorised(final Collection<? extends Class<? extends ISecurityToken>> tokens) {
        return tokens.stream().filter(token -> authorise(token).isSuccessful()).collect(toUnmodifiableSet());
    }

    /** Should perform some action that would result in method isStarted() returning true. */
    void start();

    /** Should perform some action that would result in method isStarted() returning false. */
    void stop();

    /** Should return a current state of the model indicating the fact that authentication is in progress. */
    boolean isStarted();
}
