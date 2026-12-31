package ua.com.fielden.platform.web.menu.module.impl;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import ua.com.fielden.platform.menu.ModuleMenuItem;
import ua.com.fielden.platform.security.ISecurityToken;
import ua.com.fielden.platform.security.tokens.MainMenuItemTokenSpec;
import ua.com.fielden.platform.web.menu.item.IModuleMenuConfig1WithSecurityToken;

public class WebMenuItem {

    private final String title;
    private String description;
    private String icon;
    private WebView view;
    private Optional<Class<? extends ISecurityToken>> maybeSecurityToken = Optional.empty();

    private final List<WebSubMenuItem> subItems = new ArrayList<>();

    public WebMenuItem(final String title) {
        this.title = title;
    }

    public void description(final String description) {
        this.description = description;
    }

    public void view(final WebView view) {
        this.view = view;
    }

    public void icon(final String icon) {
        this.icon = icon;
    }

    /// Assigns the parent of the access tokens of the sub-items, see [IModuleMenuConfig1WithSecurityToken#securityToken].
    ///
    public void securityToken(final Class<? extends ISecurityToken> securityToken) {
        this.maybeSecurityToken = Optional.of(securityToken);
    }

    public WebSubMenuItem addMenuItem(final String title) {
        final WebSubMenuItem subMenuItem = new WebSubMenuItem(title);
        subItems.add(subMenuItem);
        return subMenuItem;
    }

    /// Returns the specifications of the access token of this menu item, or of its sub-items, if it is a group.
    ///
    /// @param maybeModuleToken  the token declared by the module, which is the parent of tokens, unless this group declares its own
    ///
    Stream<MainMenuItemTokenSpec> streamTokenSpecs(final Optional<Class<? extends ISecurityToken>> maybeModuleToken) {
        if (view != null) {
            return view.itemType().stream().map(itemType -> new MainMenuItemTokenSpec(itemType, title, maybeModuleToken));
        }
        // The title of the group is redundant if the items of the group are placed under its own token.
        final Optional<String> maybeGroupTitle = maybeSecurityToken.isPresent() ? Optional.empty() : Optional.of(title);
        return subItems.stream().flatMap(subItem -> subItem.tokenSpec(maybeGroupTitle, maybeSecurityToken.or(() -> maybeModuleToken)).stream());
    }

    public ModuleMenuItem getModuleMenuItem() {
        final ModuleMenuItem menuItem = new ModuleMenuItem();
        menuItem.setKey(title);
        menuItem.setDesc(description);
        menuItem.setIcon(icon);
        if (view != null) {
            menuItem.setView(view.getView());
            menuItem.setItemType(view.itemType().map(Class::getSimpleName).orElse(null));
        } else if (subItems != null) {
            menuItem.setMenu(subItems.stream().map(subItem -> subItem.getMenuItem()).collect(Collectors.toList()));
        }
        return menuItem;
    }
}
