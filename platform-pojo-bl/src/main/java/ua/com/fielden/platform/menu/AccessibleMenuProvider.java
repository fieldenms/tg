package ua.com.fielden.platform.menu;

import com.google.inject.Inject;
import jakarta.inject.Singleton;
import ua.com.fielden.platform.security.IAuthorisationModel;
import ua.com.fielden.platform.security.ISecurityToken;
import ua.com.fielden.platform.security.provider.ISecurityTokenProvider;
import ua.com.fielden.platform.security.tokens.Template;
import ua.com.fielden.platform.web.interfaces.DeviceProfile;

import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

import static java.util.stream.Collectors.toCollection;
import static java.util.stream.Collectors.toUnmodifiableSet;
import static ua.com.fielden.platform.security.tokens.Template.MAIN_MENU_ITEM_ACCESS;
import static ua.com.fielden.platform.security.tokens.TokenUtils.findToken;

/// Provides the main menu with the items that are accessible to the current user.
///
/// An item is accessible if its access token ([Template#MAIN_MENU_ITEM_ACCESS]) is authorised.
/// An item without a view has no access token, and so is never accessible.
/// Groups without accessible items are left out.
/// Modules without accessible items are kept without items, so that a client can show them as not available.
///
/// Tile actions of modules are not filtered.
/// An action that the current user may not run fails with an authorisation error when invoked.
///
@Singleton
public class AccessibleMenuProvider {

    private final IMenuRetriever menuRetriever;
    private final IAuthorisationModel authorisationModel;
    private final ISecurityTokenProvider securityTokenProvider;

    @Inject
    public AccessibleMenuProvider(
            final IMenuRetriever menuRetriever,
            final IAuthorisationModel authorisationModel,
            final ISecurityTokenProvider securityTokenProvider)
    {
        this.menuRetriever = menuRetriever;
        this.authorisationModel = authorisationModel;
        this.securityTokenProvider = securityTokenProvider;
    }

    /// Returns the accessible menu for `deviceProfile`, whose modules, groups and items are in the default order.
    ///
    public Menu menuFor(final DeviceProfile deviceProfile) {
        final var menu = menuRetriever.getMenuEntity(deviceProfile);
        final var accessibleItemTypes = accessibleItemTypes(menu);
        menu.getMenu().forEach(module -> module.setMenu(accessibleItems(module.getMenu(), accessibleItemTypes)));
        return menu;
    }

    /// Returns the keys of the accessible entries of `section` in their default order, see [MenuSection].
    ///
    /// The entries of the desktop menu are followed by those that only the mobile menu has, as the settings of a user are shared by all devices.
    /// The result is empty if there is no such section, or no accessible items in it.
    ///
    public List<String> entryKeys(final MenuSection section) {
        final Set<String> keys = Stream.of(DeviceProfile.DESKTOP, DeviceProfile.MOBILE)
                .map(this::menuFor)
                .flatMap(menu -> entryKeys(menu, section))
                .collect(toCollection(LinkedHashSet::new));
        return List.copyOf(keys);
    }

    /// Returns the titles of the entries of the menu with `keys`, see [#entryKey(ModuleMenuItem)], in the order of `keys`, whether or not they are accessible to the current user.
    /// They are for messages about entries that a client still shows, but that are no longer accessible, so the client has had their titles.
    ///
    /// The key of an item is its type, and its title is that of the item in the desktop menu, or in the mobile menu if only the latter has it.
    /// Modules and groups are identified by their titles, and so is a key that is not in the menu.
    ///
    public List<String> entryTitles(final Collection<String> keys) {
        final Map<String, String> titlesByType = new HashMap<>();
        Stream.of(DeviceProfile.DESKTOP, DeviceProfile.MOBILE)
                .map(menuRetriever::getMenuEntity)
                .flatMap(AccessibleMenuProvider::items)
                .filter(item -> item.getItemType() != null)
                .forEach(item -> titlesByType.putIfAbsent(item.getItemType(), item.getKey()));
        return keys.stream().map(key -> titlesByType.getOrDefault(key, key)).toList();
    }

    private static Stream<String> entryKeys(final Menu menu, final MenuSection section) {
        final var modules = menu.getMenu().stream().filter(module -> !module.getMenu().isEmpty());
        return section.maybeModule()
                .map(moduleTitle -> {
                    final var entries = modules.filter(module -> module.getKey().equals(moduleTitle)).flatMap(module -> module.getMenu().stream());
                    return section.maybeGroup()
                            .map(groupTitle -> entries.filter(entry -> isGroup(entry) && entry.getKey().equals(groupTitle)).flatMap(group -> group.getMenu().stream()))
                            .orElse(entries)
                            .map(AccessibleMenuProvider::entryKey);
                })
                .orElseGet(() -> modules.map(ModuleMenu::getKey));
    }

    /// Returns the key of an entry of a module or a group: the type that identifies an item, or the title of a group.
    ///
    static String entryKey(final ModuleMenuItem entry) {
        return isGroup(entry) ? entry.getKey() : entry.getItemType();
    }

    /// Returns the types of those items of `menu`, whose access tokens are authorised for the current user, see [ModuleMenuItem#getItemType()].
    ///
    private Set<String> accessibleItemTypes(final Menu menu) {
        final Map<String, Class<? extends ISecurityToken>> tokensByItemType = new HashMap<>();
        items(menu)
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

    /// Streams the items of `menu`, including those in groups.
    ///
    static Stream<ModuleMenuItem> items(final Menu menu) {
        return menu.getMenu().stream()
                .flatMap(module -> module.getMenu().stream())
                .flatMap(AccessibleMenuProvider::leaves);
    }

    private static Stream<ModuleMenuItem> leaves(final ModuleMenuItem item) {
        return isGroup(item) ? item.getMenu().stream().flatMap(AccessibleMenuProvider::leaves) : Stream.of(item);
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

    static boolean isGroup(final ModuleMenuItem item) {
        return !item.getMenu().isEmpty();
    }

}
