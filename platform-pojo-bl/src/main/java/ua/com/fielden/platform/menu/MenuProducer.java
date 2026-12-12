package ua.com.fielden.platform.menu;

import com.google.inject.Inject;
import ua.com.fielden.platform.entity.DefaultEntityProducerWithContext;
import ua.com.fielden.platform.entity.factory.EntityFactory;
import ua.com.fielden.platform.entity.factory.ICompanionObjectFinder;
import ua.com.fielden.platform.security.IAuthorisationModel;
import ua.com.fielden.platform.security.ISecurityToken;
import ua.com.fielden.platform.security.provider.ISecurityTokenProvider;
import ua.com.fielden.platform.security.tokens.Template;
import ua.com.fielden.platform.security.user.IUserProvider;
import ua.com.fielden.platform.web.interfaces.IDeviceProvider;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

import static java.util.stream.Collectors.toUnmodifiableSet;
import static ua.com.fielden.platform.security.tokens.Template.MAIN_MENU_ITEM_ACCESS;
import static ua.com.fielden.platform.security.tokens.TokenUtils.findToken;
import static ua.com.fielden.platform.web.interfaces.DeviceProfile.DESKTOP;
import static ua.com.fielden.platform.web.interfaces.DeviceProfile.MOBILE;

/// Produces the main menu with the items that are accessible to the current user.
///
/// An item is accessible if its access token ([Template#MAIN_MENU_ITEM_ACCESS]) is authorised.
/// An item without a view has no access token, and so is never accessible.
/// Groups without accessible items are left out.
/// Modules without accessible items are kept without items, so that a client can show them as not available.
///
/// Tile actions of modules are not filtered.
/// An action that the current user may not run fails with an authorisation error when invoked.
///
public class MenuProducer extends DefaultEntityProducerWithContext<Menu> {

    private final IMenuRetriever menuRetriever;
    private final IUserProvider userProvider;
    private final IDeviceProvider deviceProvider;
    private final IAuthorisationModel authorisationModel;
    private final ISecurityTokenProvider securityTokenProvider;

    @Inject
    public MenuProducer(
            final IMenuRetriever menuRetriever,
            final IUserProvider userProvider,
            final IDeviceProvider deviceProvider,
            final IAuthorisationModel authorisationModel,
            final ISecurityTokenProvider securityTokenProvider,
            final ICompanionObjectFinder coFinder,
            final EntityFactory entityFactory) {
        super(entityFactory, Menu.class, coFinder);
        this.menuRetriever = menuRetriever;
        this.userProvider = userProvider;
        this.deviceProvider = deviceProvider;
        this.authorisationModel = authorisationModel;
        this.securityTokenProvider = securityTokenProvider;
    }

    /// Builds the main menu for the device profile of the current request, as provided by [IDeviceProvider].
    ///
    /// The profile is tested by [IDeviceProvider#isMobile()], as in `StandardMastersWebUiConfig.createMenuMaster`.
    /// The latter resolves the actions of the served menu.
    /// This way, the menu and the actions invoked from it are always resolved against the same profile.
    ///
    @Override
    protected Menu provideDefaultValues(final Menu entity) {
        final var menu = menuRetriever.getMenuEntity(deviceProvider.isMobile() ? MOBILE : DESKTOP).setUserName(userProvider.getUser().getKey());
        final var accessibleItemTypes = accessibleItemTypes(menu);
        menu.getMenu().forEach(module -> module.setMenu(accessibleItems(module.getMenu(), accessibleItemTypes)));
        return menu.copyTo(entity);
    }

    /// Returns the types of those items of `menu`, whose access tokens are authorised for the current user, see [ModuleMenuItem#getItemType()].
    ///
    private Set<String> accessibleItemTypes(final Menu menu) {
        final Map<String, Class<? extends ISecurityToken>> tokensByItemType = new HashMap<>();
        menu.getMenu().stream()
                .flatMap(module -> module.getMenu().stream())
                .flatMap(MenuProducer::leaves)
                .map(ModuleMenuItem::getItemType)
                .filter(itemType -> itemType != null)
                .forEach(itemType -> findToken(itemType, MAIN_MENU_ITEM_ACCESS, securityTokenProvider)
                                     .ifPresent(token -> tokensByItemType.put(itemType, token)));
        final var authorisedTokens = authorisationModel.authorised(tokensByItemType.values());
        return tokensByItemType.entrySet().stream()
                .filter(entry -> authorisedTokens.contains(entry.getValue()))
                .map(Map.Entry::getKey)
                .collect(toUnmodifiableSet());
    }

    private static Stream<ModuleMenuItem> leaves(final ModuleMenuItem item) {
        return isGroup(item) ? item.getMenu().stream().flatMap(MenuProducer::leaves) : Stream.of(item);
    }

    /// Returns `items` without inaccessible ones, and without groups that have no accessible items.
    ///
    private static List<ModuleMenuItem> accessibleItems(final List<ModuleMenuItem> items, final Set<String> accessibleItemTypes) {
        return items.stream()
                .filter(item -> isGroup(item)
                                ? !item.setMenu(accessibleItems(item.getMenu(), accessibleItemTypes)).getMenu().isEmpty()
                                : item.getItemType() != null && accessibleItemTypes.contains(item.getItemType()))
                .toList();
    }

    private static boolean isGroup(final ModuleMenuItem item) {
        return !item.getMenu().isEmpty();
    }

}
