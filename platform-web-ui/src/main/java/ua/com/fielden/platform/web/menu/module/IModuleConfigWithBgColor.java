package ua.com.fielden.platform.web.menu.module;

/// A contract for specifying the background colour of a module of the main menu.
///
public interface IModuleConfigWithBgColor {

    IModuleConfig3 bgColor(final String htmlColor);

}
