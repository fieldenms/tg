package ua.com.fielden.platform.menu;

import ua.com.fielden.platform.entity.AbstractEntity;
import ua.com.fielden.platform.entity.annotation.*;
import ua.com.fielden.platform.entity.annotation.Observable;
import ua.com.fielden.platform.security.user.UserRole;

import java.util.ArrayList;
import java.util.List;

import static java.util.Collections.unmodifiableList;

/**
 * Represents device-profile-specific application menu with tiles and actions on them.
 *
 * @author TG Team
 *
 */
@KeyType(String.class)
@CompanionObject(MenuCo.class)
public class Menu extends AbstractEntity<String> {

    @IsProperty(ModuleMenu.class)
    @Title("Menu")
    private final List<ModuleMenu> menu = new ArrayList<>();

    @IsProperty
    @Title("Desktop layout")
    private String whenDesktop;

    @IsProperty
    @Title("Tablet layout")
    private String whenTablet;

    @IsProperty
    @Title("Mobile layout")
    private String whenMobile;

    @IsProperty
    @Title("Min cell width")
    private String minCellWidth;

    @IsProperty
    @Title("Min cell height")
    private String minCellHeight;

    @IsProperty
    @Title("User name")
    private String userName;

    /// The active roles of the current user with their titles and descriptions, in the alphabetical order of the titles.
    /// Only roles whose association with the user is active too are included, as only those authorise the user.
    ///
    @IsProperty(UserRole.class)
    @Title(value = "Roles", desc = "The active roles of the current user.")
    private final List<UserRole> roles = new ArrayList<>();

    /// The favourite items of the current user in their order, each identified by [ModuleMenuItem#getItemType()].
    /// All of them are in this menu.
    ///
    @IsProperty(String.class)
    @Title(value = "Favourites", desc = "The favourite menu items of the current user.")
    private final List<String> favourites = new ArrayList<>();

    @IsProperty
    @Title(value = "Classic Navigation?", desc = "Determines whether the current user has chosen the classic navigation over the new one.")
    private boolean classicNavigation;

    @Observable
    public Menu setClassicNavigation(final boolean classicNavigation) {
        this.classicNavigation = classicNavigation;
        return this;
    }

    public boolean isClassicNavigation() {
        return classicNavigation;
    }

    @Observable
    public Menu setFavourites(final List<String> favourites) {
        this.favourites.clear();
        this.favourites.addAll(favourites);
        return this;
    }

    public List<String> getFavourites() {
        return unmodifiableList(favourites);
    }

    @Observable
    public Menu setRoles(final List<UserRole> roles) {
        this.roles.clear();
        this.roles.addAll(roles);
        return this;
    }

    public List<UserRole> getRoles() {
        return unmodifiableList(roles);
    }

    @Observable
    public Menu setUserName(final String userName) {
        this.userName = userName;
        return this;
    }

    public String getUserName() {
        return userName;
    }

    @Observable
    public Menu setMinCellHeight(final String minCellHeight) {
        this.minCellHeight = minCellHeight;
        return this;
    }

    public String getMinCellHeight() {
        return minCellHeight;
    }

    @Observable
    public Menu setMinCellWidth(final String minCellWidth) {
        this.minCellWidth = minCellWidth;
        return this;
    }

    public String getMinCellWidth() {
        return minCellWidth;
    }

    @Observable
    public Menu setWhenMobile(final String whenMobile) {
        this.whenMobile = whenMobile;
        return this;
    }

    public String getWhenMobile() {
        return whenMobile;
    }

    @Observable
    public Menu setWhenTablet(final String whenTablet) {
        this.whenTablet = whenTablet;
        return this;
    }

    public String getWhenTablet() {
        return whenTablet;
    }

    @Observable
    public Menu setWhenDesktop(final String whenDesktop) {
        this.whenDesktop = whenDesktop;
        return this;
    }

    public String getWhenDesktop() {
        return whenDesktop;
    }

    @Observable
    public Menu setMenu(final List<ModuleMenu> menu) {
        this.menu.clear();
        this.menu.addAll(menu);
        return this;
    }

    public List<ModuleMenu> getMenu() {
        return unmodifiableList(menu);
    }

}
