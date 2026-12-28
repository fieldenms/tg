# Fluent Filtering Conditions

The [query guide](query-guide.md) depends on this specification: a change that clients can observe is made to the guide in the same commit.

## 1. Purpose

This specification defines **entity condition types**: GraphQL input object types, one per entity type, accepted through a single argument `where` on every root field, for both data and aggregation queries.
Conditions are independent of the selection: a property need not be selected to be filtered on.

## 2. Terminology

| Term | Meaning |
|------|---------|
| Entity condition type | Input object type `E_Cond` generated for entity type `E`: an entry point for conditions |
| Property condition type | Input object type `E_Cond_cond` generated for entity type `E`: conditions on the properties of `E` |
| Value condition type | Input object type `S_Cond` generated for a value type (GraphQL scalar) `S` used by entity properties |
| Operator | A field of a value condition type, such as `eq` or `ge` |
| Atomic condition | One operator applied to one property, e.g. `key: { eq: "A", iLike: "*B*" }` contributes two atomic conditions |

## 3. Naming

Every condition type is named `E_Cond`, where `E` is the name of the GraphQL type it constrains: `WorkOrder_Cond`, `String_Cond`.
Every property condition type is named `E_Cond_cond`, where `E` is an entity type: `WorkOrder_Cond_cond`.

GraphQL type names are unique within a schema, and an entity type cannot share a name with a scalar (both would be GraphQL types).
Deriving every condition type name from its constrained type name by a fixed suffix is therefore collision-free, provided no entity type name itself contains `_Cond`.

## 4. Root Fields

Every data root field and every aggregation root field has an optional argument `where`, typed by a matching entity condition type.

## 5. Value Condition Types

A value condition type is generated for each value type that occurs as the type of a filterable property.
Its operators depend on the value type `S`:

| `S` | Operators of `S_Cond` |
|-----|-----------------------|
| `String` | `eq`, `ne`, `in`, `notIn`, `like`, `notLike`, `iLike`, `notILike`, `isNull` |
| `Int`, `Long`, `BigDecimal`, `Money` | `eq`, `ne`, `lt`, `le`, `gt`, `ge`, `in`, `notIn`, `isNull` |
| `Date` | `eq`, `ne`, `lt`, `le`, `gt`, `ge`, `isNull` |
| `Boolean` | `eq` |
| `Hyperlink`, `Colour` | `isNull` |

Operators `in` and `notIn` are of type `[S!]`, `isNull` is of type `Boolean`, and the other operators are of type `S`.

The operators of some value condition types are restricted:

- `Boolean_Cond` has no `isNull` because boolean properties in TG are primitive and always assigned.
  It has no `ne`, which would duplicate `eq` with the opposite value.
- `Date_Cond` has no `in`/`notIn`: equality on date-time instants is rarely meaningful, and ranges cover the practical cases.
- `Hyperlink` and `Colour` scalars have no input coercion, so only `isNull` is offered.
  See [§12](#12-open-questions-and-deferred-work).
- The elements of `in` and `notIn` are non-null because, under the semantics of §7.2, a `null` element cannot mean what its author intends.
  `x IN (a, NULL)` is `x = a OR x = NULL`, and `x = NULL` is never true, so the element does not include entities with `x` unassigned.
  `x NOT IN (a, NULL)` is `x <> a AND x <> NULL`, which is never true, so the condition matches no entities at all.
  Unassigned values can be included explicitly with `isNull`, e.g. `or: [{ cond: { status: { in: ["A"] } } }, { cond: { status: { isNull: true } } }]`.
  A `null` element is rejected by GraphQL validation before execution, rather than silently producing such results.

## 6. Entity Condition Types

For every entity type `E`, the schema contains two input types:

```graphql
input E_Cond @oneOf {
  and: [E_Cond!]
  or: [E_Cond!]
  not: E_Cond
  isNull: Boolean
  cond: E_Cond_cond
}

input E_Cond_cond {
  # one field per property of E, see §6.2
  id: Long_Cond
  key: <see §6.3>
  desc: String_Cond        # only if E declares desc
  someString: String_Cond
  someReference: Other_Cond
  someUnion: SomeUnion_Cond
  # ...
}
```

The recursive references are nullable or lists, so the types are valid under the GraphQL input-object circular-reference rule.

### 6.1. Entity condition type

`E_Cond` is a `@oneOf` input type: each object specifies exactly one of its fields, with a non-null value.

Keeping connectives and properties in separate types means that no property name can collide with a connective.
Because each object holds exactly one field, there is no question of how `isNull`, `cond` and the connectives combine within one object; that is expressed with `and`.

### 6.2. Which properties are filterable

`E_Cond_cond` has a field for property `p` if the GraphQL object type `E` has a [field for](schema.md#entity-types-in-the-schema) `p`, and `p` is filterable.
Collectional properties are not filterable, which is to be extended (see §12).

Which fields a given user can see is decided at runtime, not by the structure of the type (see §9).

The type of the field for `p` is the condition type of the type of `p`: `S_Cond` for value type `S`, `R_Cond` for entity type `R`, and `U_Cond` for union type `U`.

### 6.3. Keys

Field `key` of `E_Cond_cond` follows the shape of the key of `E` (see [Keys](schema.md#keys)).
For a composite key, it is a `String_Cond`, matching the concatenation of key members with the key separator, exactly as selecting `key` yields it.

### 6.4. Union condition types

For every union type `U` with members `m1 … mn` of types `M1 … Mn`, the schema contains:

```graphql
input U_Cond @oneOf {
  and: [U_Cond!]
  or: [U_Cond!]
  not: U_Cond
  isNull: Boolean
  cond: U_Cond_cond
}

input U_Cond_cond {
  m1: M1_Cond
  # ...
  mn: Mn_Cond
}
```

`U_Cond` has the same structure and meaning as an entity condition type.

## 7. Semantics

A condition means what the EQL condition that it is compiled to (§10) means.

### 7.1. Combination

`and: []` and `or: []` are ignored, as EQL ignores condition groups whose conditions are all empty.
A property condition or an operator whose value is `null` is also ignored, so `eq: null` does not test for a missing value.
Ignoring propagates: a condition that consists only of ignored conditions is itself ignored.
So `not: { or: [] }`, `cond: { status: { and: [] } }` and `where: { and: [] }` impose no condition; in particular, the second does not mean "`status` is not null".

A *root-level condition* is the value of `where` or any condition reached from it through `and`, `or` and `not` alone.
It constrains the root entity itself rather than a property, so `isNull` in it is an error.

### 7.2. Missing values

Conditions have the semantics of EQL, and hence of SQL, including its treatment of `NULL`.
No condition is extended with tests for missing values: the author of a condition decides how missing values are treated, and expresses that with `isNull`.

If an entity-typed property `p` is required, EQL joins the entity referenced by `p` with an inner join.
This is why a condition on a property of `p` excludes entities without `p` from the result altogether, wherever it occurs in `where`, including under `or` and `not`.

Conditions in `where` are composed explicitly with `and`, `or`, `not` and `isNull`, which makes them closer to EQL than to entity centre criteria.
Following EQL keeps the meaning of a condition the same as that of the EQL it compiles to.

### 7.3. Strings

`*` is translated into `%`, which EQL leaves unescaped, so `%` acts as a wildcard too (see §12.2).
`_` is matched literally, because EQL escapes it.

`eq`, `ne`, `in`, `notIn`, `like`, `notLike` compare according to the database collation: case-insensitive on a typical SQL Server installation, case-sensitive on PostgreSQL.
This keeps the index-friendly operators index-friendly; `iLike` is the portable way to ignore case.

## 8. Validation and Limits

An empty list in `in` or `notIn` is an error for the root field that contains it, and so is `isNull` in a root-level condition (§7.1).

The following limits are defined, each to be reported as an error in `errors`, with no data for the affected root field:

- the maximum length of a property path in a condition: 10 properties, where, e.g., `workshop.location.key` has length 3;
- the maximum nesting of `and`, `or` and `not`: 10;
- the maximum number of atomic conditions in one `where`: 200;
- the maximum total number of values across all `in`/`notIn` lists in one `where`: 1000, which keeps a query below SQL Server's limit of 2100 parameters per statement.

These limits are separate from the maximum query depth, which does not count input objects.

## 9. Authorisation

A condition must not reveal more than a selection could.
Otherwise, a user could infer the value of a property they are not authorised to read by filtering on it.

Field visibility for input types mirrors field visibility for output types: a property is visible in `E_Cond_cond` iff it is visible in `E`.
The fields of `E_Cond` (`and`, `or`, `not`, `isNull`, `cond`) are always visible.

## 10. Compilation to EQL

A `where` value is compiled directly into an EQL condition, which becomes the `where` of the EQL query for the root entity type, for both data and [aggregation queries](entity-aggregation.md#4-compilation-to-eql).

### 10.1. Paths

A *path* is a dot-notated property path from the root entity, as accepted by EQL `prop(…)`, e.g. `workshop.location.key`.
The empty path `ε` denotes the root entity itself.
For a path `x` and a property `p`, `x.p` is `x` extended with `p`, and `ε.p` is `p`.

Compilation is defined by three functions:

- `compile(C, x)` compiles an entity or union condition `C` that constrains the entity at path `x`;
- `propCond(y, D)` compiles a condition `D` given in `cond` for the property at path `y`;
- `value(V, y)` compiles a value condition `V` on the property at path `y`.

A `where: C` is compiled as `compile(C, ε)`.
The path `x` is the *prefix* of every property named inside `C`: nesting a condition under a property extends the prefix by that property.

### 10.2. Rules

The rules write EQL conditions with the fluent API, without the enclosing `cond()` and `.model()`.

Entity and union conditions:

| `C` | `compile(C, x)` |
|-----|-----------------|
| `and: [C1, …, Cn]` | `condition(compile(C1, x)).and() … .and().condition(compile(Cn, x))` |
| `or: [C1, …, Cn]` | `condition(compile(C1, x)).or() … .or().condition(compile(Cn, x))` |
| `not: C1` | `negatedCondition(compile(C1, x))` |
| `isNull: true` / `false` | `prop(x).isNull()` / `prop(x).isNotNull()` (`x` is never `ε`, §7.1) |
| `cond: { p1: D1, …, pn: Dn }` | `condition(propCond(x.p1, D1)).and() … .and().condition(propCond(x.pn, Dn))` |

Property conditions:

| Property at `y` | `propCond(y, D)` |
|-----------------|--------------|
| value-typed | `value(D, y)` |
| entity- or union-typed | `compile(D, y)` |

The same rule covers union members, since a union's `cond` names a member like any other property: `asset: { cond: { equipment: D } }` at prefix `ε` becomes `compile(D, asset.equipment)`.

Value conditions: each operator `op` given in `V` contributes one atomic condition, and the atomic conditions are combined with `and()`.

| Operator in `V` | Atomic condition in `value(V, y)` |
|-----------------|-----------------------------------|
| `eq: v`, `ne: v`, `lt: v`, `le: v`, `gt: v`, `ge: v` | `prop(y).op().val(v)` |
| `in: [v…]`, `notIn: [v…]` | `prop(y).op().values(v…)` |
| `like: s`, `notLike: s`, `iLike: s`, `notILike: s` | `prop(y).op().val(s′)`, where `s′` is `s` with `*` replaced by `%` |
| `isNull: true` / `false` | `prop(y).isNull()` / `prop(y).isNotNull()` |

If the property at `y` is a date stored in UTC, `v` is adjusted so that the condition compares instants, because EQL interprets a date given to `val` in the time zone of the server.
The exception is `v` whose date-time in UTC is skipped in that time zone by a daylight saving transition: it is compared as if it were later by the length of the transition.

### 10.3. Notes

- Ignored conditions (§7.1) are removed before compilation and produce no EQL.
- No tests for missing values are added to the compiled conditions (§7.2).

### 10.4. Example

```graphql
workOrder(where: { or: [
  { cond: { status: { cond: { key: { in: ["B", "F"] } } } } },
  { not: { cond: { technician: { isNull: true } } } }
] })
```

compiles to:

```java
cond()
.condition(cond().prop("status.key").in().values("B", "F").model())
.or()
.negatedCondition(cond().prop("technician").isNull().model())
.model()
```

Here the first alternative is `propCond(status, …)` at prefix `ε`, which is `value({ in: … }, status.key)`.

## 11. Example: `Person_Cond` (excerpt)

```graphql
input Person_Cond @oneOf {
  and: [Person_Cond!]
  or: [Person_Cond!]
  not: Person_Cond
  isNull: Boolean
  cond: Person_Cond_cond
}

input Person_Cond_cond {
  id: Long_Cond
  key: String_Cond
  email: String_Cond

  active: Boolean_Cond
  contractor: Boolean_Cond

  normalWeeklyHours: BigDecimal_Cond
  createdDate: Date_Cond

  personType: PersonType_Cond
  costCentre: CostCentre_Cond
}
```

A query using it: active non-contractors in cost centre `A` or `B`, whose email is not on `example.com`, or who have no person type.

```graphql
{
  person(where: {
    and: [
      { cond: {
          active: { eq: true }
          contractor: { eq: false }
          costCentre: { cond: { key: { in: ["A", "B"] } } }
      } }
      { or: [
          { cond: { email: { notILike: "*@example.com" } } }
          { cond: { personType: { isNull: true } } }
      ] }
    ]
  })
  {
    key desc email
    costCentre { key }
  }

  person_agg(where: { cond: { active: { eq: true } } })
  {
    groupBy { costCentre { key } }
    count
    avg { normalWeeklyHours }
  }
}
```

## 12. Open Questions and Deferred Work

1. **`@CritOnly` properties.**
   A crit-only property is a parameter of the query rather than a predicate on data, so it fits neither `or`/`not` nor nested conditions.
   One option is a separate root argument, e.g. `params: E_Params`, leaving `E_Cond_cond` with predicates only.
2. **Literal `%`.**
   Making `%` literal in patterns requires support from EQL.
   EQL escapes the characters that the databases use to escape `%` (`[` on SQL Server, `\` on PostgreSQL), so an escape added by the Web API before EQL is itself escaped, and the `%` remains a wildcard.
3. **Collections.**
   A natural extension is quantifiers on collectional properties, `p: { _some: C }`, `_every`, `_none`, compiled to `EXISTS`/`NOT EXISTS` subqueries in the manner of `DynamicQueryBuilder.buildCollection`.
   That would change the type of a collectional property's field from the element condition type to a quantifier type, which is a breaking change for clients.
4. **Hyperlink and Colour.**
   Adding input coercion to their scalars would permit `eq`/`in`.
5. **Common properties of unions.**
   EQL supports paths through the common properties of a union (`asset.key`); the output types do not expose them, so the condition types do not either.
   Exposing both would be one change.
