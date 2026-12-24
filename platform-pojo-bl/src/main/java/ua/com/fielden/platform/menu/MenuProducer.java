package ua.com.fielden.platform.menu;

import com.google.inject.Inject;
import ua.com.fielden.platform.entity.DefaultEntityProducerWithContext;
import ua.com.fielden.platform.entity.factory.EntityFactory;
import ua.com.fielden.platform.entity.factory.ICompanionObjectFinder;
import ua.com.fielden.platform.security.user.IUserProvider;
import ua.com.fielden.platform.security.user.User;
import ua.com.fielden.platform.security.user.UserAndRoleAssociation;
import ua.com.fielden.platform.security.user.UserRole;
import ua.com.fielden.platform.web.interfaces.IDeviceProvider;

import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.Function;

import static java.util.stream.Collectors.toUnmodifiableSet;
import static ua.com.fielden.platform.entity.AbstractEntity.ID;
import static ua.com.fielden.platform.entity.AbstractEntity.KEY;
import static ua.com.fielden.platform.entity.ActivatableAbstractEntity.ACTIVE;
import static ua.com.fielden.platform.entity.query.fluent.EntityQueryUtils.fetchKeyAndDescOnly;
import static ua.com.fielden.platform.entity.query.fluent.EntityQueryUtils.from;
import static ua.com.fielden.platform.entity.query.fluent.EntityQueryUtils.orderBy;
import static ua.com.fielden.platform.entity.query.fluent.EntityQueryUtils.select;
import static ua.com.fielden.platform.security.user.UserAndRoleAssociation.USER;
import static ua.com.fielden.platform.security.user.UserAndRoleAssociation.USER_ROLE;
import static ua.com.fielden.platform.web.interfaces.DeviceProfile.DESKTOP;
import static ua.com.fielden.platform.web.interfaces.DeviceProfile.MOBILE;

/// Produces the main menu for the current user: the items that are accessible, see [AccessibleMenuProvider], together with the settings of the user.
///
/// Modules, groups and items are in their default order, which is the order of the classic menu.
/// The order chosen by the user is provided by the positions of modules and their entries, see [ModuleMenu#getPosition()] and [ModuleMenuItem#getPosition()].
/// The positions take into account changes of access and of the menu itself:
/// entries that were not there when the user chose the order go last, and those that are no longer there or accessible are not in the menu.
///
/// Favourites are those of the user that are in the menu for the device profile, see [Menu#getFavourites()].
///
/// The menu also has the name of the user and the active roles of the user, see [Menu#getRoles()], which are shown to the user.
///
public class MenuProducer extends DefaultEntityProducerWithContext<Menu> {

    private final AccessibleMenuProvider accessibleMenuProvider;
    private final IUserProvider userProvider;
    private final IDeviceProvider deviceProvider;

    @Inject
    public MenuProducer(
            final AccessibleMenuProvider accessibleMenuProvider,
            final IUserProvider userProvider,
            final IDeviceProvider deviceProvider,
            final ICompanionObjectFinder coFinder,
            final EntityFactory entityFactory) {
        super(entityFactory, Menu.class, coFinder);
        this.accessibleMenuProvider = accessibleMenuProvider;
        this.userProvider = userProvider;
        this.deviceProvider = deviceProvider;
    }

    /// Builds the main menu for the device profile of the current request, as provided by [IDeviceProvider].
    ///
    /// The profile is tested by [IDeviceProvider#isMobile()], as in `StandardMastersWebUiConfig.createMenuMaster`.
    /// The latter resolves the actions of the served menu.
    /// This way, the menu and the actions invoked from it are always resolved against the same profile.
    ///
    @Override
    protected Menu provideDefaultValues(final Menu entity) {
        final var user = userProvider.getUser();
        final var menu = accessibleMenuProvider.menuFor(deviceProvider.isMobile() ? MOBILE : DESKTOP)
                .setUserName(user.getKey())
                .setRoles(findActiveRoles(user));
        applySettings(menu, user);
        return menu.copyTo(entity);
    }

    private List<UserRole> findActiveRoles(final User user) {
        final var query = select(UserRole.class).where()
                .prop(ACTIVE).eq().val(true).and()
                .exists(select(UserAndRoleAssociation.class).where()
                                .prop(ACTIVE).eq().val(true).and()
                                .prop(USER).eq().val(user).and()
                                .prop(USER_ROLE).eq().extProp(ID)
                                .model())
                .model();
        return co(UserRole.class).getAllEntities(from(query).with(fetchKeyAndDescOnly(UserRole.class)).with(orderBy().prop(KEY).asc().model()).model());
    }

    private void applySettings(final Menu menu, final User user) {
        final UserMenuSettingsCo coSettings = co$(UserMenuSettings.class);
        final UserMenuSectionCo coSection = co$(UserMenuSection.class);
        final UserFavouriteMenuItemCo coFavourite = co$(UserFavouriteMenuItem.class);

        final Map<String, UserMenuSection> sections = coSection.findSections(user);
        assignPositions(menu.getMenu(), ModuleMenu::getKey, ModuleMenu::setPosition, MenuSection.STRIP, sections);
        menu.getMenu().forEach(module -> {
            assignPositions(module.getMenu(), AccessibleMenuProvider::entryKey, ModuleMenuItem::setPosition, MenuSection.module(module.getKey()), sections);
            module.getMenu().stream().filter(AccessibleMenuProvider::isGroup).forEach(group -> {
                final var section = MenuSection.group(module.getKey(), group.getKey());
                assignPositions(group.getMenu(), AccessibleMenuProvider::entryKey, ModuleMenuItem::setPosition, section, sections);
                group.setCollapsed(sections.containsKey(section.toString()) && sections.get(section.toString()).isCollapsed());
            });
        });

        final var itemTypes = AccessibleMenuProvider.items(menu).map(ModuleMenuItem::getItemType).collect(toUnmodifiableSet());
        menu.setFavourites(coFavourite.findFavourites(user).stream().filter(itemTypes::contains).toList());
        menu.setClassicNavigation(coSettings.isClassicNavigation(user));
    }

    private static <T> void assignPositions(
            final List<T> entries,
            final Function<? super T, String> keyOf,
            final BiConsumer<T, Integer> setPosition,
            final MenuSection section,
            final Map<String, UserMenuSection> sections)
    {
        final List<String> savedOrder = sections.containsKey(section.toString()) ? sections.get(section.toString()).entryKeys() : List.of();
        final var orderedEntries = MenuOrder.reconcile(entries, keyOf, savedOrder);
        for (int position = 0; position < orderedEntries.size(); position++) {
            setPosition.accept(orderedEntries.get(position), position);
        }
    }

}
