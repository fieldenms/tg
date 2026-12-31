package ua.com.fielden.platform.entity.annotation;

import ua.com.fielden.platform.audit.annotations.DisableAuditing;
import ua.com.fielden.platform.entity.AbstractEntity;
import ua.com.fielden.platform.entity.exceptions.EntityDefinitionException;
import ua.com.fielden.platform.entity.meta.MetaProperty;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/// Indicates that a property is invisible: its value is not available to clients.
///
/// - The value of an invisible property is not serialised, hence it never reaches a client, even if the property has been fetched.
///   To a client, an invisible property is a property that the entity type does not have.
/// - A value supplied by a client for an invisible property is not applied to an entity.
/// - An invisible property cannot be used in an entity centre (neither as a selection criterion nor in the result set), has no field in the Web API (GraphQL),
///   and is not listed among the properties of its entity type in the Domain Explorer.
/// - On the server, attribute `visible` of its meta-property is `false` ([MetaProperty#isVisible]).
///
/// An invisible property is an ordinary property otherwise: it can be persisted, retrieved, calculated, validated and assigned by the server-side logic.
/// This makes the annotation suitable for values that only the server should know.
///
/// With [#centreOnly()], a property is excluded from entity centres, the Web API and the Domain Explorer only.
/// Such a property is not invisible: its value is serialised, so that it can be used on entity masters.
/// Accordingly, attribute `visible` of its meta-property is `true`.
/// A key member annotated this way is absent from the Domain Explorer, which then lists the key of its entity type without that member.
///
/// ## Properties that cannot be invisible
///
/// Neither property `key`, nor a composite key member, nor a union property of a union entity can be invisible.
/// The key of an entity identifies it to clients, and an entity that returns from a client is represented, compared and hashed by its key on the server.
/// In a union entity, the active property determines the union's `id`, `key` and `desc`.
///
/// All such declarations are considered invalid, and are rejected with [EntityDefinitionException], which occurs when:
/// * An entity is instantiated with strict model verification ([AbstractEntity#isStrictModelVerification]), which is the mode of development.
/// * A serialiser is created for an entity type, which is when an application starts, in any mode.
///
/// A value that only the server should know is declared as a property outside of the key, annotated with [Unique] if it identifies the entity.
/// A key, a key member or a union property is allowed to be annotated with [#centreOnly()], as such a property is serialised.
/// On a union property, [#centreOnly()] excludes the property, and the paths through it, from entity centres and the Web API.
/// The entities of that union member remain values of the union entity (e.g., autocompleters offer them),
/// and the Domain Explorer lists the property among the union properties, under each property typed with the union entity.
///
/// ## Common properties of union entities
///
/// A property that is common to the members of a union entity is declared by each member, so the members may annotate it differently.
/// Clients read a common property from the active entity of a union entity, which may be of any member type.
/// Hence, clients know such a property as a common one only if no union member declares it as invisible.
/// Its value remains available to clients as a property of each member that declares it without this annotation.
/// Entity centres and the Web API exclude a common property if any union member annotates it with [Invisible], with or without [#centreOnly()].
/// The server-side logic (e.g., EQL and fetch models) uses it as a common property regardless.
///
/// ## Generic auditing
///
/// Generic auditing records the values of invisible properties as those of any other property, and keeps them on the server:
/// the audit-property that is generated for an audited property is annotated with [Invisible] as the audited property is.
/// So audit records are not a way to read such values at a client, while changes to them are still reported, by the name of the property.
/// An audited entity type should annotate an invisible property with [DisableAuditing] in addition, if its values should not be recorded in audit records at all.
/// Audit types are generated sources, so they need to be generated again when this annotation is added to, changed on or removed from a property that is, or was, audited.
/// An application with auditing enabled does not start while its audit types disagree with an audited type on this annotation.
///
@Retention(RetentionPolicy.RUNTIME)
@Target({ ElementType.FIELD })
public @interface Invisible {

    /// If `true`, the property is excluded from entity centres, the Web API and the Domain Explorer only, and is otherwise available to clients.
    ///
    boolean centreOnly() default false;

}
