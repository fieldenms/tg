package ua.com.fielden.platform.menu;

import ua.com.fielden.platform.dao.CommonEntityDao;
import ua.com.fielden.platform.dao.annotations.SessionRequired;
import ua.com.fielden.platform.entity.annotation.EntityType;
import ua.com.fielden.platform.error.Result;

/// A DAO for entity [MenuNavigationAction].
///
@EntityType(MenuNavigationAction.class)
public class MenuNavigationActionDao extends CommonEntityDao<MenuNavigationAction> implements MenuNavigationActionCo {

    @Override
    @SessionRequired
    public MenuNavigationAction save(final MenuNavigationAction action) {
        action.isValid().ifFailure(Result::throwRuntime);

        this.<UserMenuSettingsCo, UserMenuSettings> co$(UserMenuSettings.class).saveNavigation(getUser(), action.isClassicNavigation());
        return super.save(action);
    }

}
