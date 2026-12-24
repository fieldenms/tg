package ua.com.fielden.platform.menu;

import ua.com.fielden.platform.dao.IEntityDao;

/// A companion for entity [MenuGroupCollapseAction].
///
public interface MenuGroupCollapseActionCo extends IEntityDao<MenuGroupCollapseAction> {

    String ERR_NO_GROUP = "There is no group [%s] in the main menu that is accessible to the current user.";

}
