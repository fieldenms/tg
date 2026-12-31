package ua.com.fielden.platform.menu;

import ua.com.fielden.platform.entity.AbstractFunctionalEntityWithCentreContext;
import ua.com.fielden.platform.entity.NoKey;
import ua.com.fielden.platform.entity.annotation.*;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static ua.com.fielden.platform.entity.NoKey.NO_KEY;

/// Saves, or resets, the order of modules on the strip, of the entries of a module, or of the items of a group for the current user.
///
/// - For the strip, neither [#getModule()] nor [#getGroup()] is specified, for a module only the former, and for a group both.
/// - The order is saved if [#getEntryKeys()] are specified, and reset otherwise.
///   Resetting a module resets its groups too.
///
/// The entries need to be accessible to the user.
/// Not all of them need to be specified: the others stay in their places, e.g., the items that only the desktop menu has if the order was changed on mobile.
///
@KeyType(NoKey.class)
@CompanionObject(MenuOrderSaveActionCo.class)
@EntityTitle(value = "Save Menu Order", desc = "Saves or resets the order of entries in a section of the main menu.")
public class MenuOrderSaveAction extends AbstractFunctionalEntityWithCentreContext<NoKey> {

    @IsProperty
    @Title(value = "Module", desc = "The title of a module, unless the modules themselves are ordered.")
    private String module;

    @IsProperty
    @Title(value = "Group", desc = "The title of a group within the module, if the items of that group are ordered.")
    private String group;

    @IsProperty(String.class)
    @Title(value = "Entry Keys", desc = "The keys of entries in the new order. If empty, the default order is restored.")
    private final List<String> entryKeys = new ArrayList<>();

    protected MenuOrderSaveAction() {
        setKey(NO_KEY);
    }

    /// The titles of modules for the strip, the titles of groups and the types that identify items for a module, and the latter for a group, see [MenuSection].
    ///
    public List<String> getEntryKeys() {
        return Collections.unmodifiableList(entryKeys);
    }

    @Observable
    public MenuOrderSaveAction setEntryKeys(final List<String> entryKeys) {
        this.entryKeys.clear();
        this.entryKeys.addAll(entryKeys);
        return this;
    }

    public String getGroup() {
        return group;
    }

    @Observable
    public MenuOrderSaveAction setGroup(final String group) {
        this.group = group;
        return this;
    }

    public String getModule() {
        return module;
    }

    @Observable
    public MenuOrderSaveAction setModule(final String module) {
        this.module = module;
        return this;
    }

}
