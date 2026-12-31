package ua.com.fielden.platform.security.tokens;

import ua.com.fielden.platform.security.ISecurityToken;
import ua.com.fielden.platform.security.exceptions.SecurityException;

import java.util.Optional;

/// Specifies the security token that authorises access to an item of the main menu.
///
/// @param itemType  the type that identifies the item and names its token:
///                  the menu item type of an entity centre, the entity type of an entity master, or the class of a custom view
/// @param itemTitle  the title of the item, as it appears in the title of the token, e.g., "Cause" or "Administration › Cause"
/// @param maybeParentToken  the token that the token of the item extends, if any
///
public record MainMenuItemTokenSpec(
        Class<?> itemType,
        String itemTitle,
        Optional<Class<? extends ISecurityToken>> maybeParentToken)
{

    public static final String ERR_ITEM_TYPE_WITHOUT_NAME = "Main menu item [%s] is identified by type [%s], which has no simple name to name a security token after.";

    public MainMenuItemTokenSpec {
        if (itemType.getSimpleName().isEmpty()) {
            throw new SecurityException(ERR_ITEM_TYPE_WITHOUT_NAME.formatted(itemTitle, itemType.getName()));
        }
    }

    /// The simple class name of the token.
    ///
    public String tokenSimpleName() {
        return Template.MAIN_MENU_ITEM_ACCESS.forClassName().formatted(itemType.getSimpleName());
    }

}
