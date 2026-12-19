package ua.com.fielden.platform.menu;

import ua.com.fielden.platform.entity.AbstractFunctionalEntityWithCentreContext;
import ua.com.fielden.platform.entity.NoKey;
import ua.com.fielden.platform.entity.annotation.*;

import static ua.com.fielden.platform.entity.NoKey.NO_KEY;

/// Adds an item of the main menu to the favourites of the current user, or removes it from there.
/// Only an item that is accessible to the user can be added.
///
@KeyType(NoKey.class)
@CompanionObject(MenuFavouriteActionCo.class)
@EntityTitle(value = "Change Favourite Menu Item", desc = "Adds a menu item to favourites or removes it from there.")
public class MenuFavouriteAction extends AbstractFunctionalEntityWithCentreContext<NoKey> {

    /// Identifies the menu item, see [ModuleMenuItem#getItemType()].
    ///
    @IsProperty
    @Required
    @Title(value = "Menu Item", desc = "Identifies the menu item.")
    private String menuItem;

    @IsProperty
    @Title(value = "Favourite?", desc = "Determines whether the menu item should be among favourites.")
    private boolean favourite;

    protected MenuFavouriteAction() {
        setKey(NO_KEY);
    }

    public boolean isFavourite() {
        return favourite;
    }

    @Observable
    public MenuFavouriteAction setFavourite(final boolean favourite) {
        this.favourite = favourite;
        return this;
    }

    public String getMenuItem() {
        return menuItem;
    }

    @Observable
    public MenuFavouriteAction setMenuItem(final String menuItem) {
        this.menuItem = menuItem;
        return this;
    }

}
