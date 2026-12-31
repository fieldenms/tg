package ua.com.fielden.platform.menu;

import ua.com.fielden.platform.companion.ISaveWithFetch;
import ua.com.fielden.platform.dao.IEntityDao;
import ua.com.fielden.platform.entity.fetch.IFetchProvider;
import ua.com.fielden.platform.security.user.User;

import static ua.com.fielden.platform.menu.UserMenuSettings.CLASSIC_NAVIGATION;
import static ua.com.fielden.platform.menu.UserMenuSettings.USER;
import static ua.com.fielden.platform.utils.EntityUtils.fetch;

/// A companion for entity [UserMenuSettings].
///
public interface UserMenuSettingsCo extends IEntityDao<UserMenuSettings>, ISaveWithFetch<UserMenuSettings> {

    IFetchProvider<UserMenuSettings> FETCH_PROVIDER = fetch(UserMenuSettings.class).with(USER, CLASSIC_NAVIGATION);

    /// Determines whether `user` has chosen the classic navigation over the new one, which is the default.
    ///
    boolean isClassicNavigation(User user);

    /// Saves the navigation that `user` has chosen.
    ///
    void saveNavigation(User user, boolean classicNavigation);

}
