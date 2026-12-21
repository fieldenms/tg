package ua.com.fielden.platform.menu;

import com.google.inject.Inject;
import ua.com.fielden.platform.dao.CommonEntityDao;
import ua.com.fielden.platform.dao.annotations.SessionRequired;
import ua.com.fielden.platform.domain.PlatformDomainTypes;
import ua.com.fielden.platform.entity.annotation.EntityType;
import ua.com.fielden.platform.error.Result;

import java.util.List;

import static java.util.function.Function.identity;
import static ua.com.fielden.platform.error.Result.failuref;

/// A DAO for entity [MenuOrderSaveAction].
///
/// It depends on [AccessibleMenuProvider], and so on the Web UI configuration, hence its place in [PlatformDomainTypes#typesDependentOnWebUI].
///
@EntityType(MenuOrderSaveAction.class)
public class MenuOrderSaveActionDao extends CommonEntityDao<MenuOrderSaveAction> implements MenuOrderSaveActionCo {

    private final AccessibleMenuProvider accessibleMenuProvider;

    @Inject
    protected MenuOrderSaveActionDao(final AccessibleMenuProvider accessibleMenuProvider) {
        this.accessibleMenuProvider = accessibleMenuProvider;
    }

    @Override
    @SessionRequired
    public MenuOrderSaveAction save(final MenuOrderSaveAction action) {
        action.isValid().ifFailure(Result::throwRuntime);

        final var section = MenuSection.section(action.getModule(), action.getGroup());
        final UserMenuSectionCo co$Section = co$(UserMenuSection.class);
        if (action.getEntryKeys().isEmpty()) {
            co$Section.resetOrder(getUser(), section);
        } else {
            final var accessibleKeys = accessibleMenuProvider.entryKeys(section);
            if (accessibleKeys.isEmpty()) {
                throw failuref(ERR_NO_SECTION, section);
            }
            final var inaccessibleKeys = action.getEntryKeys().stream().filter(key -> !accessibleKeys.contains(key)).toList();
            if (!inaccessibleKeys.isEmpty()) {
                final var titles = String.join(", ", accessibleMenuProvider.entryTitles(inaccessibleKeys));
                throw section.maybeModule().isEmpty() ? failuref(ERR_NO_MODULES, titles) : failuref(ERR_NO_ENTRIES, section, titles);
            }
            // The whole order is saved, so that entries retain their places until the user changes the order again.
            final var savedSection = co$Section.findSections(getUser()).get(section.toString());
            final var currentOrder = MenuOrder.reconcile(accessibleKeys, identity(), savedSection == null ? List.of() : savedSection.entryKeys());
            co$Section.saveOrder(getUser(), section, MenuOrder.rearrange(currentOrder, action.getEntryKeys()));
        }
        return super.save(action);
    }

}
