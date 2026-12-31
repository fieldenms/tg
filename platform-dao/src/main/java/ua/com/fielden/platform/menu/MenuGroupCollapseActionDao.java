package ua.com.fielden.platform.menu;

import com.google.inject.Inject;
import ua.com.fielden.platform.dao.CommonEntityDao;
import ua.com.fielden.platform.dao.annotations.SessionRequired;
import ua.com.fielden.platform.domain.PlatformDomainTypes;
import ua.com.fielden.platform.entity.annotation.EntityType;
import ua.com.fielden.platform.error.Result;

import static ua.com.fielden.platform.error.Result.failuref;

/// A DAO for entity [MenuGroupCollapseAction].
///
/// It depends on [AccessibleMenuProvider], and so on the Web UI configuration, hence its place in [PlatformDomainTypes#typesDependentOnWebUI].
///
@EntityType(MenuGroupCollapseAction.class)
public class MenuGroupCollapseActionDao extends CommonEntityDao<MenuGroupCollapseAction> implements MenuGroupCollapseActionCo {

    private final AccessibleMenuProvider accessibleMenuProvider;

    @Inject
    protected MenuGroupCollapseActionDao(final AccessibleMenuProvider accessibleMenuProvider) {
        this.accessibleMenuProvider = accessibleMenuProvider;
    }

    @Override
    @SessionRequired
    public MenuGroupCollapseAction save(final MenuGroupCollapseAction action) {
        action.isValid().ifFailure(Result::throwRuntime);

        final var group = MenuSection.group(action.getModule(), action.getGroup());
        if (action.isCollapsed() && accessibleMenuProvider.entryKeys(group).isEmpty()) {
            throw failuref(ERR_NO_GROUP, group);
        }
        this.<UserMenuSectionCo, UserMenuSection> co$(UserMenuSection.class).saveCollapsed(getUser(), group, action.isCollapsed());
        return super.save(action);
    }

}
