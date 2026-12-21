package ua.com.fielden.platform.menu;

import ua.com.fielden.platform.dao.IEntityDao;

import java.util.Collection;

/// A companion for entity [MenuOrderSaveAction].
///
public interface MenuOrderSaveActionCo extends IEntityDao<MenuOrderSaveAction> {

    /// Entries that are no longer accessible are named by their titles, see [AccessibleMenuProvider#entryTitles(Collection)].
    ///
    String
            ERR_NO_SECTION = "There is no section [%s] in the main menu that is accessible to the current user.",
            ERR_NO_MODULES = "The order of modules cannot be saved, as these modules are no longer accessible to you: %s.",
            ERR_NO_ENTRIES = "The order of [%s] cannot be saved, as these entries are no longer accessible to you: %s.";

}
