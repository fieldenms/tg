package ua.com.fielden.platform.menu;

import ua.com.fielden.platform.error.Result;

import java.util.Optional;

import static org.apache.commons.lang3.StringUtils.isEmpty;

/// Identifies a section of the main menu, whose entries a user can reorder.
///
/// | Section | Entries | Keys of entries |
/// |---|---|---|
/// | The strip | Modules | Titles of modules |
/// | A module | Groups, and items outside of groups | Titles of groups, and types that identify items |
/// | A group | Items | Types that identify items |
///
/// The type that identifies an item is the one that names its access token, see [ModuleMenuItem#getItemType()], so the key of an item survives changes of its title.
///
/// @param maybeModule  the title of a module; empty for the strip
/// @param maybeGroup  the title of a group; empty for the strip and for a module
///
public record MenuSection(Optional<String> maybeModule, Optional<String> maybeGroup) {

    public static final String ERR_GROUP_WITHOUT_MODULE = "Group [%s] is specified without its module.";

    private static final String STRIP_KEY = "*";
    /// Consists of ASCII characters, so that it can be stored in a `varchar` column of any collation.
    private static final String GROUP_SEPARATOR = " > ";

    public static final MenuSection STRIP = new MenuSection(Optional.empty(), Optional.empty());

    public MenuSection {
        if (maybeModule.isEmpty() && maybeGroup.isPresent()) {
            throw Result.failuref(ERR_GROUP_WITHOUT_MODULE, maybeGroup.get());
        }
    }

    /// Creates a section from titles, either of which may be empty or `null`.
    ///
    public static MenuSection section(final String module, final String group) {
        return new MenuSection(Optional.ofNullable(module).filter(title -> !isEmpty(title)), Optional.ofNullable(group).filter(title -> !isEmpty(title)));
    }

    public static MenuSection module(final String title) {
        return new MenuSection(Optional.of(title), Optional.empty());
    }

    public static MenuSection group(final String moduleTitle, final String title) {
        return new MenuSection(Optional.of(moduleTitle), Optional.of(title));
    }

    /// Returns the string representation that the groups of this section start with, if this section is a module.
    ///
    Optional<String> maybeGroupPrefix() {
        return maybeGroup.isPresent() ? Optional.empty() : maybeModule.map(module -> module + GROUP_SEPARATOR);
    }

    /// Represents this section as it is stored in [UserMenuSection#getSection()], e.g. `*`, `Work Orders`, `Work Orders > Administration`.
    ///
    @Override
    public String toString() {
        return maybeModule.map(module -> maybeGroup.map(group -> module + GROUP_SEPARATOR + group).orElse(module)).orElse(STRIP_KEY);
    }

}
