package ua.com.fielden.platform.menu;

import ua.com.fielden.platform.companion.ISaveWithFetch;
import ua.com.fielden.platform.dao.IEntityDao;
import ua.com.fielden.platform.entity.fetch.IFetchProvider;
import ua.com.fielden.platform.security.user.User;

import java.util.List;

import static ua.com.fielden.platform.menu.UserFavouriteMenuItem.MENU_ITEM;
import static ua.com.fielden.platform.menu.UserFavouriteMenuItem.ORDINAL;
import static ua.com.fielden.platform.menu.UserFavouriteMenuItem.USER;
import static ua.com.fielden.platform.utils.EntityUtils.fetch;

/// A companion for entity [UserFavouriteMenuItem].
///
/// Menu items are identified by the simple names of types, see [ModuleMenuItem#getItemType()].
/// The methods do not check whether the items are accessible to the user.
/// This is done by the actions that call them, and the menu contains only accessible favourites regardless of what is saved (see [MenuProducer]).
///
public interface UserFavouriteMenuItemCo extends IEntityDao<UserFavouriteMenuItem>, ISaveWithFetch<UserFavouriteMenuItem> {

    IFetchProvider<UserFavouriteMenuItem> FETCH_PROVIDER = fetch(UserFavouriteMenuItem.class)
            .with(USER, MENU_ITEM, ORDINAL);

    /// Returns the favourites of `user` in their order.
    ///
    List<String> findFavourites(User user);

    /// Adds `menuItem` to the end of the favourites of `user`, unless it is already there.
    ///
    void addFavourite(User user, String menuItem);

    /// Removes `menuItem` from the favourites of `user`, if it is there.
    ///
    void removeFavourite(User user, String menuItem);

    /// Reorders the favourites of `user`, so that those listed in `menuItems` follow each other as they do there, and the other ones stay in their places.
    /// Items that are not among the favourites are ignored.
    ///
    void reorderFavourites(User user, List<String> menuItems);

    /// Makes `menuItems` the favourites of `user` in this order, unless the user already has any.
    ///
    /// This method is for applications to provide initial favourites, e.g., by the role of a user, or from the most used items of a user.
    /// It may be called repeatedly, as it does not affect what users have chosen for themselves, except that it would restore the initial favourites for a user who has removed all of them.
    ///
    /// @return `true` if the favourites were saved
    ///
    boolean seedFavourites(User user, List<String> menuItems);

}
