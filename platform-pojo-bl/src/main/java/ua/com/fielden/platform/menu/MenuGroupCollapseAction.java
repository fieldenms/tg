package ua.com.fielden.platform.menu;

import ua.com.fielden.platform.entity.AbstractFunctionalEntityWithCentreContext;
import ua.com.fielden.platform.entity.NoKey;
import ua.com.fielden.platform.entity.annotation.*;

import static ua.com.fielden.platform.entity.NoKey.NO_KEY;

/// Saves whether a group of the main menu is collapsed for the current user.
/// Only a group with items that are accessible to the user can be collapsed.
///
@KeyType(NoKey.class)
@CompanionObject(MenuGroupCollapseActionCo.class)
@EntityTitle(value = "Collapse Menu Group", desc = "Saves whether a group of the main menu is collapsed.")
public class MenuGroupCollapseAction extends AbstractFunctionalEntityWithCentreContext<NoKey> {

    @IsProperty
    @Required
    @Title(value = "Module", desc = "The title of a module.")
    private String module;

    @IsProperty
    @Required
    @Title(value = "Group", desc = "The title of a group within the module.")
    private String group;

    @IsProperty
    @Title(value = "Collapsed?", desc = "Determines whether the group should be collapsed or expanded.")
    private boolean collapsed;

    protected MenuGroupCollapseAction() {
        setKey(NO_KEY);
    }

    public boolean isCollapsed() {
        return collapsed;
    }

    @Observable
    public MenuGroupCollapseAction setCollapsed(final boolean collapsed) {
        this.collapsed = collapsed;
        return this;
    }

    public String getGroup() {
        return group;
    }

    @Observable
    public MenuGroupCollapseAction setGroup(final String group) {
        this.group = group;
        return this;
    }

    public String getModule() {
        return module;
    }

    @Observable
    public MenuGroupCollapseAction setModule(final String module) {
        this.module = module;
        return this;
    }

}
