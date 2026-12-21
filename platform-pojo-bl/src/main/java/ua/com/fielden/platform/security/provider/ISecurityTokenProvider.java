package ua.com.fielden.platform.security.provider;

import com.google.inject.ImplementedBy;
import ua.com.fielden.platform.security.ISecurityToken;
import ua.com.fielden.platform.security.tokens.MainMenuItemTokenSpec;
import ua.com.fielden.platform.security.tokens.Template;

import java.util.Collection;
import java.util.Optional;
import java.util.SortedSet;

/// A contract for providing convenient access to security tokens and their representation as [SecurityTokenNode]s.
///
/// One of the objectives for this contract is to provide a singleton implementation that could cache computationally intensive results for reading and transformation of tokens.
///
/// A contract for providing convenient access to security tokens and their representation as [SecurityTokenNode]s.
///
/// One of the objectives for this contract is to provide a singleton implementation that could cache computationally intensive results for reading and transformation of tokens.
///
/// The default implementation is {@link SecurityTokenProvider}, which should be subclassed if some custom logic is needed in an application.
///
/// @see ISecurityTokenNodeTransformation
///
@ImplementedBy(SecurityTokenProvider.class)
public interface ISecurityTokenProvider {

    String ERR_DUPLICATE_SECURITY_TOKENS = "Not all security tokens are unique in their simple class name. This is required.";

    /// Returns an optional token class by its name.
    /// The result is empty if no token was found.
    ///
    <T extends ISecurityToken> Optional<Class<T>> getTokenByName(final String tokenClassSimpleName);
    
    /// Returns top level of security token nodes, suitable for building of Security Matrix.
    ///
    SortedSet<SecurityTokenNode> getTopLevelSecurityTokenNodes();

    /// Returns all security token nodes.
    /// The result is equal to flattening the result of [#getTopLevelSecurityTokenNodes()].
    ///
    Collection<Class<? extends ISecurityToken>> allSecurityTokens();

    /// Generates and registers security tokens that authorise access to the items of the main menu (template [Template#MAIN_MENU_ITEM_ACCESS]).
    ///
    /// The main menu is known only once the Web UI is configured, which happens after this provider is created.
    /// This method therefore completes the initialisation of this provider, and needs to be called before any requests are served.
    ///
    /// Several items may be identified by the same type, e.g., an item in both the desktop and the mobile menus.
    /// They share a token, whose title and parent are determined by the first of them.
    ///
    /// A token is generated only for an item without one.
    /// Hence, an application can declare a token class for an item, following the class-name format of the template.
    /// This method may also be called repeatedly, e.g., when the Web UI configuration is reloaded during development.
    /// A request served while it runs sees all tokens either before or after the registration.
    ///
    /// @param specs  the specifications of tokens in the order of the menu items
    ///
    void registerMainMenuItemTokens(Collection<MainMenuItemTokenSpec> specs);

    /// A security token that is used in place of a non-existing token, when trying to reconstruct a security token class from a string representation,
    /// when reading data from a database.
    ///
    /// The placement of this class in [ISecurityTokenProvider] is deliberate to avoid its discovery during the process of automatic discovery of the application security tokens.
    ///
    class MissingSecurityTokenPlaceholder implements ISecurityToken {
        public final static String TITLE = "MISSING SECURITY TOKEN PLACEHOLDER";
        public final static String DESC = "Used to represent situations where no real security token class could be found.";
    }

}
