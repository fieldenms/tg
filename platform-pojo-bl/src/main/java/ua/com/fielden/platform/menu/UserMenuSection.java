package ua.com.fielden.platform.menu;

import ua.com.fielden.platform.entity.AbstractPersistentEntity;
import ua.com.fielden.platform.entity.DynamicEntityKey;
import ua.com.fielden.platform.entity.annotation.*;
import ua.com.fielden.platform.entity.validation.RestrictCommasValidator;
import ua.com.fielden.platform.entity.validation.RestrictExtraWhitespaceValidator;
import ua.com.fielden.platform.security.user.User;

import java.util.List;

/// The settings of a user for a section of the main menu, shared by all devices of the user.
///
/// A section is the strip of modules, a module, or a group within a module, see [MenuSection].
/// There is no record for a section with the default settings.
///
/// Modules and groups are identified by their titles.
/// If one is renamed, it is treated as a new one: its contents appear in the default order, and the record for the former title is ignored.
///
@EntityTitle(value = "User Menu Section", desc = "The settings of a user for a section of the main menu.")
@KeyType(DynamicEntityKey.class)
@MapEntityTo
@CompanionObject(UserMenuSectionCo.class)
@DenyIntrospection
public class UserMenuSection extends AbstractPersistentEntity<DynamicEntityKey> {

    public static final String
            USER = "user",
            SECTION = "section",
            ENTRY_ORDER = "entryOrder",
            COLLAPSED = "collapsed";

    private static final String ENTRY_KEY_SEPARATOR = "\n";

    @IsProperty
    @MapTo
    @CompositeKeyMember(1)
    @Title(value = "User", desc = "The user whose settings these are.")
    private User user;

    /// The string representation of a [MenuSection].
    ///
    @IsProperty
    @MapTo
    @CompositeKeyMember(2)
    @Title(value = "Section", desc = "Identifies a section of the main menu.")
    @SkipDefaultStringKeyMemberValidation({RestrictCommasValidator.class, RestrictExtraWhitespaceValidator.class})
    private String section;

    /// The keys of the entries of this section in the order chosen by the user, separated by line breaks, which neither titles nor names of types have.
    /// It is empty if the entries have their default order.
    ///
    /// An entry may be missing from this order, or no longer be in the section, see [MenuOrder].
    ///
    @IsProperty(length = Integer.MAX_VALUE)
    @MapTo
    @Title(value = "Entry Order", desc = "The order of modules, groups and items in this section.")
    private String entryOrder;

    @IsProperty
    @MapTo
    @Title(value = "Collapsed?", desc = "Determines whether a group is collapsed.")
    private boolean collapsed;

    /// Returns the keys of the entries of this section in the order chosen by the user.
    /// The list is empty if the entries have their default order.
    ///
    public List<String> entryKeys() {
        return entryOrder == null ? List.of() : List.of(entryOrder.split(ENTRY_KEY_SEPARATOR));
    }

    public UserMenuSection setEntryKeys(final List<String> entryKeys) {
        return setEntryOrder(entryKeys.isEmpty() ? null : String.join(ENTRY_KEY_SEPARATOR, entryKeys));
    }

    public boolean isCollapsed() {
        return collapsed;
    }

    @Observable
    public UserMenuSection setCollapsed(final boolean collapsed) {
        this.collapsed = collapsed;
        return this;
    }

    public String getEntryOrder() {
        return entryOrder;
    }

    @Observable
    public UserMenuSection setEntryOrder(final String entryOrder) {
        this.entryOrder = entryOrder;
        return this;
    }

    public String getSection() {
        return section;
    }

    @Observable
    public UserMenuSection setSection(final String section) {
        this.section = section;
        return this;
    }

    public User getUser() {
        return user;
    }

    @Observable
    public UserMenuSection setUser(final User user) {
        this.user = user;
        return this;
    }

}
