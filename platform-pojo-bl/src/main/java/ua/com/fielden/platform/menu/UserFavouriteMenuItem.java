package ua.com.fielden.platform.menu;

import ua.com.fielden.platform.entity.AbstractPersistentEntity;
import ua.com.fielden.platform.entity.DynamicEntityKey;
import ua.com.fielden.platform.entity.annotation.*;
import ua.com.fielden.platform.security.user.User;

/// An item of the main menu that a user keeps among the favourites, shared by all devices of the user.
///
/// A favourite is retained if the user loses access to the item, but is not sent to the client for as long as that is the case.
///
@EntityTitle(value = "User Favourite Menu Item", desc = "An item of the main menu that a user keeps among the favourites.")
@KeyType(DynamicEntityKey.class)
@MapEntityTo
@CompanionObject(UserFavouriteMenuItemCo.class)
@DenyIntrospection
public class UserFavouriteMenuItem extends AbstractPersistentEntity<DynamicEntityKey> {

    public static final String
            USER = "user",
            MENU_ITEM = "menuItem",
            ORDINAL = "ordinal";

    @IsProperty
    @MapTo
    @CompositeKeyMember(1)
    @Title(value = "User", desc = "The user whose favourite this is.")
    private User user;

    /// The simple name of the type that identifies the menu item, see [ModuleMenuItem#getItemType()].
    ///
    @IsProperty
    @MapTo
    @CompositeKeyMember(2)
    @Title(value = "Menu Item", desc = "Identifies the menu item.")
    private String menuItem;

    @IsProperty
    @MapTo
    @Required
    @Title(value = "Ordinal", desc = "Determines the position among the favourites of the user.")
    private Integer ordinal;

    public Integer getOrdinal() {
        return ordinal;
    }

    @Observable
    public UserFavouriteMenuItem setOrdinal(final Integer ordinal) {
        this.ordinal = ordinal;
        return this;
    }

    public String getMenuItem() {
        return menuItem;
    }

    @Observable
    public UserFavouriteMenuItem setMenuItem(final String menuItem) {
        this.menuItem = menuItem;
        return this;
    }

    public User getUser() {
        return user;
    }

    @Observable
    public UserFavouriteMenuItem setUser(final User user) {
        this.user = user;
        return this;
    }

}
