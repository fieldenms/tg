package ua.com.fielden.platform.menu;

import ua.com.fielden.platform.dao.CommonEntityDao;
import ua.com.fielden.platform.dao.annotations.SessionRequired;
import ua.com.fielden.platform.entity.annotation.EntityType;
import ua.com.fielden.platform.error.Result;

/// A DAO for entity [MenuFavouritesOrderAction].
///
@EntityType(MenuFavouritesOrderAction.class)
public class MenuFavouritesOrderActionDao extends CommonEntityDao<MenuFavouritesOrderAction> implements MenuFavouritesOrderActionCo {

    @Override
    @SessionRequired
    public MenuFavouritesOrderAction save(final MenuFavouritesOrderAction action) {
        action.isValid().ifFailure(Result::throwRuntime);

        this.<UserFavouriteMenuItemCo, UserFavouriteMenuItem> co$(UserFavouriteMenuItem.class).reorderFavourites(getUser(), action.getMenuItems());
        return super.save(action);
    }

}
