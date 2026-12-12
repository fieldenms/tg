package ua.com.fielden.platform.menu;

import ua.com.fielden.platform.dao.IEntityDao;

/// A companion for entity [MenuOrderSaveAction].
///
public interface MenuOrderSaveActionCo extends IEntityDao<MenuOrderSaveAction> {

    String
            ERR_NO_SECTION = "There is no section [%s] in the main menu that is accessible to the current user.",
            ERR_NO_ENTRIES = "Menu entries %s are not accessible to the current user in section [%s].";

}
