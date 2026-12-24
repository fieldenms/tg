package ua.com.fielden.platform.web.menu.module;

import ua.com.fielden.platform.security.ISecurityToken;

/// A contract for declaring the module token of a module of the main menu.
///
public interface IModuleConfigWithSecurityToken extends IModuleConfigWithAction {

    /// Declares the parent of the access tokens of the items of this module, which is usually the module token in the Security Matrix.
    /// A group of menu items can declare a token of its own, which then takes precedence for the items of that group.
    ///
    /// Without a declared token, the access tokens of menu items are placed at the top level of the Security Matrix.
    ///
    IModuleConfigWithAction securityToken(final Class<? extends ISecurityToken> securityToken);

}
