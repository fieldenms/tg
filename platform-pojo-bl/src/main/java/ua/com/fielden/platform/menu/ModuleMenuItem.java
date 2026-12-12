package ua.com.fielden.platform.menu;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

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
public class ModuleMenuItem extends AbstractEntity<String> {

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

    public List<ModuleMenuItem> getMenu() {
        return Collections.unmodifiableList(menu);
    }

    @Override
    public ModuleMenuItem setKey(final String key) {
        return (ModuleMenuItem) super.setKey(key);
    }

    @Override
    public ModuleMenuItem setDesc(final String desc) {
        return (ModuleMenuItem) super.setDesc(desc);
    }

}
