package ua.com.fielden.platform.security.tokens;

import ua.com.fielden.platform.security.ISecurityToken;

import java.util.Optional;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/// Various standard templates for class names, titles and descriptions of security tokens.
///
/// The class name of a security token identifies its template, see [#of(Class)].
/// Hence, a class name must match [#forClassName()] of one template only.
///
/// The Security Matrix lists templates in the order of their declaration, see [#label()].
///
public enum Template {

    // UI security tokens.
    /// A token of this template is generated for each item of the main menu that has none, see [ISecurityTokenGenerator#generateMainMenuItemToken].
    MAIN_MENU_ITEM_ACCESS ("%s_MainMenuCanAccess_Token", "Main Menu: %s Can Access", "Authorises access to an item of the main menu.", "Can Access · main menu"),
    MASTER_MENU_ITEM_ACCESS ("%s_CanAccess_Token", "%s Can Access", "Authorises access to a menu item of a compound master.", "Can Access · master menu"),
    MASTER_OPEN ("%s_CanOpen_Token", "%s Can Open", "Authorises opening of a master.", "Can Open"),

    // Entity security tokens.
    READ ("%s_CanRead_Token", "%s Can Read", "Authorises reading of data.", "Can Read"),
    READ_MODEL ("%s_CanReadModel_Token", "%s Can Read Model", "Authorises reading of data model.", "Can Read Model"),
    SAVE ("%s_CanSave_Token", "%s Can Save", "Authorises saving of new or modified data.", "Can Save"),
    SAVE_NEW ("%s_CanSaveNew_Token", "%s Can Save New", "Authorises saving of new data.", "Can Save New"),
    SAVE_MODIFIED ("%s_CanSaveModified_Token", "%s Can Save Modified", "Authorises saving of modified data.", "Can Save Modified"),
    DELETE ("%s_CanDelete_Token", "%s Can Delete", "Authorises deletion of data.", "Can Delete"),
    EXECUTE ("%s_CanExecute_Token", "%s Can Execute", "Authorises action execution.", "Can Execute"),

    // Property security tokens.
    MODIFY ("%s_CanModify_%s_Token", "%s Can Modify property [%s]", "Authorises modification of the specified property.", "Can Modify property"),
    READ_PROP ("%s_CanRead_%s_Token", "%s Can Read property [%s]", "Authorises reading of the specified property.", "Can Read property");

    private final String forClassName;
    private final String forTitle;
    private final String forDesc;
    private final String label;
    private final Pattern classNamePattern;

    public final String forClassName() {
        return forClassName;
    }

    public final String forTitle() {
        return forTitle;
    }

    public final String forDesc() {
        return forDesc;
    }

    /// The name of this template for users, e.g., in the Security Matrix, where tokens can be filtered by template.
    ///
    public final String label() {
        return label;
    }

    /// Returns the template of a security token, which is identified by the simple name of the token's class.
    /// The result is empty for a token whose name matches no template, such as a module token or a token written for a specific purpose.
    ///
    public static Optional<Template> of(final Class<? extends ISecurityToken> tokenType) {
        final var className = tokenType.getSimpleName();
        return Stream.of(values()).filter(template -> template.matches(className)).findFirst();
    }

    /// Tests whether `className` is the simple name of a token with this template.
    /// A token that applies to any entity has nothing in place of the entity name, see [TokenUtils#findDefaultToken].
    ///
    final boolean matches(final String className) {
        return classNamePattern.matcher(className).matches();
    }

    private Template(final String forClassName, final String forTitle, final String forDesc, final String label) {
        this.forClassName = forClassName;
        this.forTitle = forTitle;
        this.forDesc = forDesc;
        this.label = label;
        this.classNamePattern = Pattern.compile(forClassName.replace("%s", ".*"));
    }

}
