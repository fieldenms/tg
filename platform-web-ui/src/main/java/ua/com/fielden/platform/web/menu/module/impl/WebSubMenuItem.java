package ua.com.fielden.platform.web.menu.module.impl;

import ua.com.fielden.platform.menu.ModuleMenuItem;
import ua.com.fielden.platform.security.ISecurityToken;
import ua.com.fielden.platform.security.tokens.MainMenuItemTokenSpec;

import java.util.Optional;

public class WebSubMenuItem {

    private final String title;
    private String description;
    private WebView view;

    public WebSubMenuItem(final String title) {
        this.title = title;
    }

    public void description(final String description) {
        this.description = description;
    }

    public void view(final WebView view) {
        this.view = view;
    }

    /// Returns the specification of the access token of this menu item, if it has a view.
    ///
    /// @param maybeGroupTitle  the title of the group, if it should be a part of the title of the token
    /// @param maybeParentToken  the parent of the token
    ///
    Optional<MainMenuItemTokenSpec> tokenSpec(final Optional<String> maybeGroupTitle, final Optional<Class<? extends ISecurityToken>> maybeParentToken) {
        return Optional.ofNullable(view)
                .flatMap(WebView::itemType)
                .map(itemType -> new MainMenuItemTokenSpec(itemType, maybeGroupTitle.map(groupTitle -> "%s › %s".formatted(groupTitle, title)).orElse(title), maybeParentToken));
    }

    public ModuleMenuItem getMenuItem() {
        final ModuleMenuItem menuItem = new ModuleMenuItem();
        menuItem.setKey(title);
        menuItem.setDesc(description);
        if (view != null) {
            menuItem.setView(view.getView());
            menuItem.setItemType(view.itemType().map(Class::getSimpleName).orElse(null));
        }
        return menuItem;
    }
}
