package ua.com.fielden.platform.menu;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

import ua.com.fielden.platform.entity.AbstractEntity;
import ua.com.fielden.platform.entity.annotation.CompanionObject;
import ua.com.fielden.platform.entity.annotation.DescTitle;
import ua.com.fielden.platform.entity.annotation.Invisible;
import ua.com.fielden.platform.entity.annotation.IsProperty;
import ua.com.fielden.platform.entity.annotation.KeyTitle;
import ua.com.fielden.platform.entity.annotation.KeyType;
import ua.com.fielden.platform.entity.annotation.Observable;
import ua.com.fielden.platform.entity.annotation.Title;
import ua.com.fielden.platform.security.tokens.MainMenuItemTokenSpec;

/**
 * Represents the module's menu item with view.
 *
 * @author TG team
 *
 */
@KeyType(String.class)
@KeyTitle(value = "Title", desc = "Menu item title")
@CompanionObject(IModuleMenuItem.class)
@DescTitle(value = "Description", desc = "Menu item description")
public class ModuleMenuItem extends AbstractEntity<String> implements IMenuManager {

    @IsProperty(ModuleMenuItem.class)
    @Title("Submenu")
    private List<ModuleMenuItem> menu = new ArrayList<ModuleMenuItem>();

    @IsProperty
    @Title(value = "View", desc = "Menu item view")
    private View view;

    /// The simple name of the type that identifies this menu item:
    /// the menu item type of an entity centre, the entity type of an entity master, or the class of a custom view.
    /// It is empty for a group and for an item without a view.
    ///
    /// The access token of this menu item is named after it, see [MainMenuItemTokenSpec#itemType()].
    /// It is used only by the server to determine whether this menu item is accessible, hence `@Invisible`.
    ///
    @IsProperty
    @Invisible
    @Title(value = "Item Type", desc = "The type that identifies this menu item.")
    private String itemType;

    @IsProperty
    @Title(value = "Visible?", desc = "Is menu item visible?")
    private boolean visible = true;

    @IsProperty
    @Title(value = "Semi Visible?", desc = "Is menu item semi visible?")
    private boolean semiVisible = false;

    @IsProperty
    @Title(value = "Icon", desc = "Menu item icon")
    private String icon;

    @Observable
    public ModuleMenuItem setIcon(final String icon) {
        this.icon = icon;
        return this;
    }

    public String getIcon() {
        return icon;
    }

    @Observable
    public ModuleMenuItem setItemType(final String itemType) {
        this.itemType = itemType;
        return this;
    }

    public String getItemType() {
        return itemType;
    }

    @Observable
    public ModuleMenuItem setSemiVisible(final boolean semiVisible) {
        this.semiVisible = semiVisible;
        return this;
    }

    @Override
    public boolean isSemiVisible() {
        return this.semiVisible;
    }

    @Observable
    public ModuleMenuItem setVisible(final boolean isVisible) {
        this.visible = isVisible;
        return this;
    }

    @Override
    public boolean isVisible() {
        return visible;
    }

    @Observable
    public ModuleMenuItem setView(final View view) {
        this.view = view;
        return this;
    }

    public View getView() {
        return view;
    }

    @Observable
    public ModuleMenuItem setMenu(final List<ModuleMenuItem> menu) {
        this.menu.clear();
        this.menu.addAll(menu);
        return this;
    }

    @Override
    public List<ModuleMenuItem> getMenu() {
        return Collections.unmodifiableList(menu);
    }

    @Override
    public Optional<ModuleMenuItem> getMenuItem(final String title) {
        return menu.stream().filter(menuItem -> menuItem.getKey().equals(title)).findFirst();
    }

    @Override
    public boolean removeMenuItem(final String title) {
        return menu.removeIf(menuItem -> menuItem.getKey().equals(title));
    }

    @Override
    public void makeMenuItemInvisible(final String title) {
        menu.stream().filter(menuItem -> menuItem.getKey().equals(title)).findFirst().ifPresent(menuItem -> menuItem.setVisible(false));
    }

    @Override
    public ModuleMenuItem setKey(final String key) {
        return (ModuleMenuItem) super.setKey(key);
    }

    @Override
    public ModuleMenuItem setDesc(final String desc) {
        return (ModuleMenuItem) super.setDesc(desc);
    }

    @Override
    public String getTitle() {
        return getKey();
    }

    @Override
    public void makeMenuItemSemiVisible(final String title) {
        menu.stream().filter(menuItem -> menuItem.getKey().equals(title)).findFirst().ifPresent(menuItem -> menuItem.setSemiVisible(true));
    }
}