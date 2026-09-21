# Entity Type Introspection

The domain model is described to clients through the GraphQL schema itself, by root field `_entityType`.

The [query guide](query-guide.md) depends on this specification: a change that clients can observe is made to the guide in the same commit.

## Root Field

Root field `_entityType` is of type `[_EntityType]`.
It describes each entity type that has a GraphQL type in the [schema](schema.md#entity-types-in-the-schema), restricted by its arguments:
* `eq : String` -- the entity type whose `name` is equal to the value, which may not contain `*`.
* `like : String` -- the entity types whose `name` matches one of the comma-separated patterns in the value, where `*` stands for any sequence of characters, and any other character for itself.

Matching is case-sensitive.
Specifying both `eq` and `like`, or `*` in `eq`, is an error for the root field.

## Structure

`_EntityType` describes an entity type.

| Field | Type | Value |
|-------|------|-------|
| `name` | `String` | The name of the GraphQL type for the entity type, which is the simple name of the entity type. |
| `rootField` | `String` | The name of the root field for the entity type if it is queryable, otherwise `null`. |
| `title` | `String` | The title of the entity type. |
| `desc` | `String` | The description of the entity type. |
| `kind` | `_EntityKind` | `UNION` for a union type, `SYNTHETIC` for a synthetic type, even one based on a persistent type, and `PERSISTENT` otherwise. |
| `keyType` | `_KeyType` | The shape of the key if the entity type is queryable: `SIMPLE`, `COMPOSITE` or `NO_KEY`; otherwise `null`. |
| `keyMembers` | `[String]` | The names of the key members if the key is composite, `["key"]` if it is simple, otherwise `null`. |
| `keySeparator` | `String` | The separator of the key members if the key is composite, otherwise `null`. |
| `hasDesc` | `Boolean` | Whether the entity type is queryable and declares a description (`@DescTitle`). |
| `properties` | `[_Property]` | The properties of the entity type that have fields in its GraphQL type. |

`_Property` describes a property.

| Field | Type | Value |
|-------|------|-------|
| `name` | `String` | The name of the property, which is also the name of its field. |
| `title` | `String` | The title of the property. |
| `desc` | `String` | The description of the property. |
| `type` | `String` | The name of the [named type](https://spec.graphql.org/October2021/#sec-Wrapping-Types) of the property's field, which, for a collectional property, is the type of its elements. |
| `typeKind` | `_TypeKind` | The kind of the type that `type` names: `UNION` for a union type, `ENTITY` for another entity type, and `VALUE` otherwise. |
| `collectional` | `Boolean` | Whether the property is collectional. |
| `arguments` | `[String]` | The names of the arguments of the property's field. |
| `required` | `Boolean` | Whether the property is required or boolean. |

`keyType` and `keyMembers` exist because the shape of a key cannot be inferred from the fields of a type: `key` is a field of every type that has a key, but it yields the key itself for a simple key and a concatenated string for a composite one.

`keySeparator` is required by the matching rules for entity-typed properties.
A condition on a property that references a composite-key type matches against its key members concatenated with that type's separator, so the separator must be known before such a condition can be constructed.
The same concatenation is what `key` yields when selected on such a type directly.

## Excluded metadata

Property-level annotations are deliberately **not** exposed.
This covers `@AfterChange`, `@BeforeChange`, `@Dependent`, `@Subtitles`, `@SkipActivatableTracking` and `@SkipEntityExistsValidation`.
They describe mutation-time behaviour and this API is read-only, so they cannot inform a query.
They would also disclose the names of internal handler classes.

## Authorisation

`_entityType` provides introspection as data, so enforcing [authorisation](schema.md#authorisation) means filtering the data:
- An entity type is described only if the user may read its model.
- The properties of a described type are the fields of its GraphQL type that are [visible](schema.md#field-visibility) to the user.
