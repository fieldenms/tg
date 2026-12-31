package ua.com.fielden.platform.menu;

import ua.com.fielden.platform.entity.AbstractFunctionalEntityWithCentreContext;
import ua.com.fielden.platform.entity.NoKey;
import ua.com.fielden.platform.entity.annotation.*;

import static ua.com.fielden.platform.entity.NoKey.NO_KEY;

/// Saves whether the current user navigates with the classic menu, or with the new navigation.
///
@KeyType(NoKey.class)
@CompanionObject(MenuNavigationActionCo.class)
@EntityTitle(value = "Choose Navigation", desc = "Switches between the classic and the new navigation.")
public class MenuNavigationAction extends AbstractFunctionalEntityWithCentreContext<NoKey> {

    @IsProperty
    @Title(value = "Classic Navigation?", desc = "Determines whether to navigate with the classic menu.")
    private boolean classicNavigation;

    protected MenuNavigationAction() {
        setKey(NO_KEY);
    }

    public boolean isClassicNavigation() {
        return classicNavigation;
    }

    @Observable
    public MenuNavigationAction setClassicNavigation(final boolean classicNavigation) {
        this.classicNavigation = classicNavigation;
        return this;
    }

}
