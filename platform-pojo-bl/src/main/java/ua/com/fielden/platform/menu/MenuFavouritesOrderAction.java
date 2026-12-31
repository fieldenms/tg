package ua.com.fielden.platform.menu;

import ua.com.fielden.platform.entity.AbstractFunctionalEntityWithCentreContext;
import ua.com.fielden.platform.entity.NoKey;
import ua.com.fielden.platform.entity.annotation.*;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static ua.com.fielden.platform.entity.NoKey.NO_KEY;

/// Saves the order of the favourite menu items of the current user.
///
/// Favourites that are not specified stay in their places, and items that are not among the favourites are ignored, see [UserFavouriteMenuItemCo#reorderFavourites].
///
@KeyType(NoKey.class)
@CompanionObject(MenuFavouritesOrderActionCo.class)
@EntityTitle(value = "Order Favourite Menu Items", desc = "Saves the order of favourite menu items.")
public class MenuFavouritesOrderAction extends AbstractFunctionalEntityWithCentreContext<NoKey> {

    /// Identify the menu items, see [ModuleMenuItem#getItemType()].
    ///
    @IsProperty(String.class)
    @Title(value = "Menu Items", desc = "Favourite menu items in the new order.")
    private final List<String> menuItems = new ArrayList<>();

    protected MenuFavouritesOrderAction() {
        setKey(NO_KEY);
    }

    public List<String> getMenuItems() {
        return Collections.unmodifiableList(menuItems);
    }

    @Observable
    public MenuFavouritesOrderAction setMenuItems(final List<String> menuItems) {
        this.menuItems.clear();
        this.menuItems.addAll(menuItems);
        return this;
    }

}
