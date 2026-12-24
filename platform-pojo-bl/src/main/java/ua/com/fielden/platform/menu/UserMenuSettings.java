package ua.com.fielden.platform.menu;

import ua.com.fielden.platform.entity.AbstractPersistentEntity;
import ua.com.fielden.platform.entity.DynamicEntityKey;
import ua.com.fielden.platform.entity.annotation.*;
import ua.com.fielden.platform.security.user.User;

/// The settings of a user that apply to the main menu as a whole, shared by all devices of the user.
///
/// A user without a record has the default settings.
/// The order of menu items and collapsed groups are stored as [UserMenuSection], and favourites as [UserFavouriteMenuItem].
///
@EntityTitle(value = "User Menu Settings", desc = "The settings of a user that apply to the main menu as a whole.")
@KeyType(DynamicEntityKey.class)
@MapEntityTo
@CompanionObject(UserMenuSettingsCo.class)
@DenyIntrospection
public class UserMenuSettings extends AbstractPersistentEntity<DynamicEntityKey> {

    public static final String
            USER = "user",
            CLASSIC_NAVIGATION = "classicNavigation";

    @IsProperty
    @MapTo
    @CompositeKeyMember(1)
    @Title(value = "User", desc = "The user whose settings these are.")
    private User user;

    @IsProperty
    @MapTo
    @Title(value = "Classic Navigation?", desc = "Determines whether the user navigates with the classic menu of tiles and module drawers, instead of the module strip and Home.")
    private boolean classicNavigation;

    public boolean isClassicNavigation() {
        return classicNavigation;
    }

    @Observable
    public UserMenuSettings setClassicNavigation(final boolean classicNavigation) {
        this.classicNavigation = classicNavigation;
        return this;
    }

    public User getUser() {
        return user;
    }

    @Observable
    public UserMenuSettings setUser(final User user) {
        this.user = user;
        return this;
    }

}
