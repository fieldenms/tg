package ua.com.fielden.platform.web.menu.item;

import ua.com.fielden.platform.security.ISecurityToken;
import ua.com.fielden.platform.web.menu.module.IModuleConfigWithSecurityToken;

/// A contract for declaring the module token of a group of menu items.
///
public interface IModuleMenuConfig1WithSecurityToken extends IModuleMenuConfig1 {

    /// Declares the parent of the access tokens of the items of this group.
    /// It takes precedence over the token of the module, and suits a group that has a module token of its own in the Security Matrix.
    /// The title of the group is then left out of the titles of the access tokens.
    ///
    /// @see IModuleConfigWithSecurityToken#securityToken
    ///
    IModuleMenuConfig2 securityToken(final Class<? extends ISecurityToken> securityToken);

}
