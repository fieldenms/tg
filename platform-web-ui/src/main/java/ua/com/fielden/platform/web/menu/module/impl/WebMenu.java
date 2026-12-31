package ua.com.fielden.platform.web.menu.module.impl;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import ua.com.fielden.platform.menu.ModuleMenuItem;
import ua.com.fielden.platform.security.ISecurityToken;
import ua.com.fielden.platform.security.tokens.MainMenuItemTokenSpec;

public class WebMenu {

    List<WebMenuItem> menuItems = new ArrayList<>();

    public WebMenuItem addMenuItem(final String title) {
        final WebMenuItem menuItem = new WebMenuItem(title);
        menuItems.add(menuItem);
        return menuItem;
    }

    Stream<MainMenuItemTokenSpec> streamTokenSpecs(final Optional<Class<? extends ISecurityToken>> maybeModuleToken) {
        return menuItems.stream().flatMap(menuItem -> menuItem.streamTokenSpecs(maybeModuleToken));
    }

    public List<ModuleMenuItem> getMenu() {
        return menuItems.stream().map(menuItem -> menuItem.getModuleMenuItem()).collect(Collectors.toList());
    }
}
