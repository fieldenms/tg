# GraphQL Schema

The GraphQL schema of the Web API is created from the domain entity types.

The [query guide](query-guide.md) depends on this specification: a change that clients can observe is made to the guide in the same commit.

Entity type `E` is queryable if all of the following hold:
* `E` is persistent or synthetic.
* Introspection is allowed for `E`.

For each queryable entity type `E`, the schema contains:
* Root entity type `E` -- an object type that directly corresponds to the entity type.
  Its structure directly reflects that of the entity type.
  Besides the fields for its properties, it has field `_url`, unless `E` is a union type, as described in [Links to Entity Masters](#links-to-entity-masters).
* Aggregation entity type `E_Agg` -- an object type that enables aggregation over the entity type.
* Condition entity type `E_Cond` -- an input object type that enables fluent expression of conditions for the entity type.
* Root field whose type is `[E]`, named by uncapitalising the name of `E`, e.g., `workOrder` for `WorkOrder`.
  * Argument `where : E_Cond`.
  * Argument `order : Order`, specified in [Ordering](#ordering).
  * Arguments `pageNumber : Int` and `pageCapacity : Int`, specified in [Pagination](#pagination).
* Root field whose type is `[E_Agg]`, named after the root field for `E` with suffix `_agg`, e.g., `workOrder_agg`.
  * Argument `where : E_Cond`.

Aggregation entity types are specified in [Entity Aggregation](entity-aggregation.md).
Condition entity types are specified in [Fluent Filtering Conditions](fluent-filtering-conditions.md).

## Entity Types in the Schema

The schema also contains a GraphQL type for each union type that does not deny introspection.
An entity type has no GraphQL type if it is excluded from domain trees, e.g., because it is abstract, or if it is left without fields.

GraphQL type `E` of a union type has a field for each member of `E`.

GraphQL type `E` of any other entity type has a field for each of the following properties of `E`:
* a property whose value a query retrieves: for a persistent type, a persistent or calculated property; for a synthetic type, a property that its models yield, or a calculated property;
* a collectional property;
* `id`.

`id` has a field even for a synthetic type whose models do not yield it, because [field visibility](#field-visibility) keeps `id` visible to a user who may not read the model of `E`, and a type cannot be left without fields.
For such a type, `id` is always `null`, and ordering by `id`, conditions on it and aggregation of it fail with an error.

In either case, a property has no field if it is:
* excluded from domain trees, e.g., annotated with `@Invisible` or `@Ignore`, or of an excluded type;
* crit-only, being a parameter of a query rather than a value of an entity, even if the models of a synthetic type yield it;
* of a type that the Web API does not support.

The fields for properties carry directive `@property`, which the schema defines; no other field carries it.

## Value Types

The field for a property of a value type has a scalar type, which determines the input values that denote its values, and the output values that represent them in a response.
`String`, `Boolean` and `Int` are built-in scalar types of GraphQL; the others are defined by TG.

An input value is written either in the GraphQL document, or in the JSON of the request, as the value of a variable.
Input values are of the following kinds:

| Kind | In the GraphQL document | In JSON |
|------|-------------------------|---------|
| String | [String Value](https://spec.graphql.org/October2021/#sec-String-Value), e.g. `"abc"` | String, e.g. `"abc"` |
| Boolean | [Boolean Value](https://spec.graphql.org/October2021/#sec-Boolean-Value): `true` or `false` | `true` or `false` |
| Number | [Int Value](https://spec.graphql.org/October2021/#sec-Int-Value) or [Float Value](https://spec.graphql.org/October2021/#sec-Float-Value), e.g. `42` or `4.2` | Number, e.g. `42` or `4.2` |
| Integer | Int Value, e.g. `42` | Number whose value is an integer, e.g. `42` or `42.0` |

An output value is a JSON value in the response.

| Property type | GraphQL type | Input values | Output values |
|---------------|--------------|--------------|---------------|
| `String` | `String` | Strings. | JSON strings. |
| `boolean` | `Boolean` | Booleans. | JSON booleans. |
| `Integer` | `Int` | Integers in the 32-bit range. | JSON numbers. |
| `Long` | `Long` | Integers in the 64-bit range. | JSON numbers. |
| `BigDecimal` | `BigDecimal` | Numbers. | JSON numbers. |
| `Money` | `Money` | Numbers, the amount. | JSON numbers, the amount. |
| `Date` | `Date` | Strings and integers, see [Dates](#dates). | JSON objects, see [Dates](#dates). |
| `Hyperlink` | `Hyperlink` | None. | JSON strings, the hyperlink. |
| `Colour` | `Colour` | None. | JSON strings, `#` followed by the hexadecimal colour value, e.g. `#FF0000`. |

### Dates

A `Date` input value is one of the following:
* String of the form `yyyy[-MM[-dd[ HH[:mm[:ss[.SSS]]]]]]`, e.g. `"2025-03-15 14:30"`. 
  The omitted fields of a string take their least values, so that a string denotes an instant: `"2025-03"` is `2025-03-01 00:00:00.000`.
* Integer of the form `yyyyMMdd`, e.g. `20250315`.

A `Date` output value is a JSON object with two fields:
* `value` -- a JSON string, the date-time of the form `yyyy-MM-dd HH:mm:ss.SSS`, followed by its offset from UTC: `Z` for none, otherwise `+HH:mm` or `-HH:mm`.
* `millis` -- a JSON number, the number of milliseconds since the epoch.

E.g., `{ "value": "2025-03-15 14:30:00.000+10:00", "millis": 1742013000000 }`.

Input and output values are in the time zone of the request.
An input value that does not exist in this time zone, because a daylight saving transition skips it, is rejected; one that occurs twice denotes the earlier instant.

## Keys

For entity type `E` with a composite key, GraphQL type `E` has field `key : String`.
Its value is the key of an entity: its key members concatenated with the key member separator of `E`.

## Links to Entity Masters

Root entity type `E` has field `_url : String`, in addition to the fields for its properties, unless `E` is a union type, which exposes only its members.
Its value is the URL of the entity master for an entity, as produced by `IEntityMasterUrlProvider`, which a web application binds to an implementation that knows its entity masters.
It is `null` where the provider produces no URL, and for an entity without `id`, which cannot be opened in an entity master.

No property token governs `_url`, so it is visible wherever the model of `E` is readable.

## Authorisation

What a user can see of the schema, and which data they can query through it, depends on the security tokens they hold.
These rules also govern what [entity type introspection](entity-type-introspection.md#authorisation) describes.

### Field visibility

Field visibility decides which fields of root entity type `E` are visible to a user, and so can be selected.
* If the user may not read the model of `E` (defined below), access to GraphQL type `E` is restricted.
  The GraphQL specification does not permit a type without fields, so in practice only field `id` is made visible.
* Otherwise, the field for a property of `E` is visible, unless the property is guarded by a token that the user does not hold.

The user may read the model of `E` if they hold `E_CanReadModel_Token` or, if there is no such token, the default `_CanReadModel_Token`.

Condition types follow the same field visibility: a property can be used in a condition only if its field is visible in `E`; see [Fluent Filtering Conditions](fluent-filtering-conditions.md#9-authorisation).

Field visibility applies only to queryable types.
It therefore does not apply to union types, for instance.

Field visibility does not apply to root fields: they are always visible.

### Data access

Querying a root field for entity type `E` requires `E_CanRead_Token` or, if there is no such token, the default `_CanRead_Token`.
Without it, the root field fails with an error.
Root fields for aggregation entity types are authorised as specified in [Entity Aggregation](entity-aggregation.md#6-authorisation).

## User Data Filtering

An application can restrict the data available to each user with UDF (user-data filtering) by implementing `IFilter`.
The system always applies UDF conditions to queries of the root fields for `E` and `E_Agg`.

## Entity Type Introspection

TG defines a GraphQL object type named `_EntityType` which represents the domain schema, enabling expressive introspection queries on entity types.
Root field `_entityType` returns it.

Introspection covers all entity types in the schema.
It is specified in [Entity Type Introspection](entity-type-introspection.md).

## Ordering

The field for each property of an entity type has argument `order : Order`, except the fields for collectional and union-typed properties.
Enum `Order` has values `ASC_n` and `DESC_n` for `n` from 1 to 9, which denote ascending and descending order with priority `n`.

In a data query, each `order` other than `null` orders the entities of its root field:
* `order` of the root field orders them by key;
* `order` of the field for a property orders them by the property at the path of the field, e.g., `model { make(order: ASC_1) }` orders by `model.make`, and an entity-typed property orders by its key.

The order with the least priority number is applied first, and each next one orders the entities that the previous ones leave equal.
Orders with the same priority are applied in an unspecified order, and the root field has an error that warns of it, in addition to its data.
Without any order, the entities are ordered by key, ascending.

A field under the field for a collectional property, at any depth, cannot have `order` other than `null`, as in `{ user { activeRoles { userRole { key(order: ASC_1) } } } }`.
Such a query is rejected with an error for its root field, which fails that root field only.
`order` orders the entities of the root field, not the elements of a collection, and a property under a collectional property has a value for each element of the collection rather than one for the entity.

Argument `order` in aggregation queries is specified in [Entity Aggregation](entity-aggregation.md#3-selected-properties).

## Pagination

The root field for `E` returns a page of its ordered entities: `pageNumber * pageCapacity` entities are skipped, and at most `pageCapacity` of the next ones are returned.

* `pageNumber` is `0` if it is absent, `null` or negative.
* `pageCapacity` is `25` if it is absent, `null` or less than `1`.

Application property `web.api.maxPageCapacity`, a positive integer, specifies the maximum page capacity, `100` by default, which replaces a greater `pageCapacity`.
If the greater `pageCapacity` was requested, rather than being the default, the root field has an error that warns of the replacement, in addition to its data.

## Duplicate Fields in Sub-Selections

Aliases are meaningful on root fields, where each aliased root field is a query of its own, with its own `where`, ordering and pagination.
Below root fields, in both data and aggregation queries, a field may be selected under at most one response key per selection set.
The response key is the alias, or the field name if there is no alias.
Fields selected through fragments belong to the selection set that contains the fragment.

Repeated selections of a field under the same response key are merged into one, as the GraphQL specification requires.
For example, `{ workOrder { key ...F } } fragment F on WorkOrder { key }` returns `key` once.
Merging is possible only if the selections have the same arguments.
graphql-java checks this when it validates the query, so `{ workOrder { key(order: ASC_1) key(order: DESC_1) } }` fails the whole request before any data is fetched.

Selections of a field under different response keys, as in `{ workOrder { a: key b: key } }`, are rejected with an error for the root field that contains them, which fails that root field only.

In data queries, rejecting selections under different response keys prevents confusion.
A field for an entity property always returns the same value, and its only argument, `order`, does not affect that value but orders the result set.
A second selection of the same property can therefore differ from the first only in `order`, as in `{ workOrder { a: key(order: ASC_1) b: key(order: DESC_1) } }`.
The result set has a single order, so such a query cannot be honoured as written, and silently applying one of the orderings could return something other than what was asked for.
Rejecting the query makes the conflict explicit.

In aggregation queries, the rule is applied for consistency, so that one rule governs every sub-selection.
A duplicate there is equally without use: each property is grouped by or aggregated once, so `a: sum { intProp } b: sum { longProp }` is the same as `sum { intProp longProp }`.
