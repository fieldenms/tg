package ua.com.fielden.platform.menu;

import ua.com.fielden.platform.companion.ISaveWithFetch;
import ua.com.fielden.platform.dao.IEntityDao;
import ua.com.fielden.platform.entity.fetch.IFetchProvider;
import ua.com.fielden.platform.security.user.User;

import java.util.List;
import java.util.Map;

import static ua.com.fielden.platform.menu.UserMenuSection.COLLAPSED;
import static ua.com.fielden.platform.menu.UserMenuSection.ENTRY_ORDER;
import static ua.com.fielden.platform.menu.UserMenuSection.SECTION;
import static ua.com.fielden.platform.menu.UserMenuSection.USER;
import static ua.com.fielden.platform.utils.EntityUtils.fetch;

/// A companion for entity [UserMenuSection].
///
/// Its methods save what they are given.
/// Whether the entries are accessible to the user is checked by the actions that call them, and the menu contains only accessible entries regardless of what is saved (see [MenuProducer]).
///
public interface UserMenuSectionCo extends IEntityDao<UserMenuSection>, ISaveWithFetch<UserMenuSection> {

    IFetchProvider<UserMenuSection> FETCH_PROVIDER = fetch(UserMenuSection.class)
            .with(USER, SECTION, ENTRY_ORDER, COLLAPSED);

    /// Returns the settings of `user` for sections of the main menu, by the string representation of a section (see [MenuSection#toString()]).
    /// Sections with the default settings are left out.
    ///
    Map<String, UserMenuSection> findSections(User user);

    /// Saves the order of entries of `section` for `user`.
    ///
    /// @param entryKeys  the keys of entries in their order, see [MenuSection]; if empty, the default order is restored
    ///
    void saveOrder(User user, MenuSection section, List<String> entryKeys);

    /// Restores the default order of entries of `section` for `user`.
    /// For a module, this includes all of its groups.
    ///
    void resetOrder(User user, MenuSection section);

    /// Saves whether `group` is collapsed for `user`.
    ///
    void saveCollapsed(User user, MenuSection group, boolean collapsed);

}
