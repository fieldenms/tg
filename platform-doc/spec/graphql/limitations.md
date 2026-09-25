# Limitations: GraphQL vs EQL

This document lists the EQL features that the TG GraphQL Web API does not expose.

The [query guide](query-guide.md) depends on this specification: a change that clients can observe is made to the guide in the same commit.

## 1. TG GraphQL Limitations vs EQL

The following EQL features are not exposed through the current GraphQL integration.
These are limitations of the current implementation, not inherent to GraphQL.

### 1.1. Condition Logic

**No OR conditions.**
All GraphQL property filters are combined with AND.
A query cannot express "status is IP OR priority is HIGH".

EQL supports full boolean logic: `and`, `or`, `begin`/`end` for grouping, `notBegin`/`end` for negation.

**No negation.**
There is no way to negate a condition.
A query cannot express "status is NOT IP".

EQL supports: `ne` (not equal), `notLike`, `notILike`, `notIn`, `notExists`, `negatedCondition`, and `notBegin...end`.

**No nested condition grouping.**
Conditions cannot be parenthesised to control precedence.

EQL supports: `begin`/`end` for grouping (up to 3 nesting levels in the fluent API).

### 1.2. Comparison Operators

The GraphQL integration supports:
- `eq` — exact match
- `like` — pattern match
- `from`/`to` — range (inclusive, i.e., `>=` and `<=`)
- `value` — boolean filter

EQL additionally supports:
- `gt` — strictly greater than
- `lt` — strictly less than
- `ne` — not equal
- `isNull` / `isNotNull` — null testing
- `all(subquery)` / `any(subquery)` — quantified comparison

### 1.3. LIKE Variants

The GraphQL integration supports only basic `like` (with wildcard `*`).

EQL additionally supports:
- `iLike` / `notILike` — case-insensitive matching
- `notLike` — negated pattern matching

### 1.4. Membership and Existence Predicates

The GraphQL integration has limited membership support: `like` with comma-separated values approximates `IN` for entity-typed properties.

EQL additionally supports:
- `in().values(...)` / `in().model(subquery)` — set membership
- `notIn().values(...)` — negated set membership
- `exists(subquery)` / `notExists(subquery)` — existence checks
- `existsAnyOf` / `notExistsAnyOf` / `existsAllOf` / `notExistsAllOf` — quantified existence
- `anyOfProps` / `allOfProps` — multi-property predicates (e.g., "any of these properties is not null")

### 1.5. Functions

The GraphQL integration does not expose any EQL functions.

**String functions:** `upperCase`, `lowerCase`, `concat`.

**Date extraction:** `yearOf`, `monthOf`, `dayOf`, `hourOf`, `minuteOf`, `secondOf`, `dayOfWeekOf`, `dateOf`.

**Date arithmetic:** `addTimeIntervalOf` — add an interval (`seconds`, `minutes`, `hours`, `days`, `months`, `years`) to a date.

**Date difference:** `count().days().between()` — compute the difference between two dates in a chosen unit.

**Numeric functions:** `absOf`, `round`.

**Null handling:** `ifNull` — coalesce (return alternative value when null).

**Conditional expressions:** `caseWhen...when...then...otherwise...end` — with typed endings (`endAsInt`, `endAsBool`, `endAsStr`, `endAsDecimal`).

**Current timestamp:** `now` — reference to the current date/time.

**Arithmetic:** `add`, `sub`, `mult`, `div`, `mod` with `beginExpr`/`endExpr` for grouping.

### 1.6. Aggregation and Yields

The GraphQL integration returns entity properties as declared in the schema.
Aggregation root fields group by properties, and yield the number of entities in each group (`count`) and the aggregates `sum`, `avg`, `max` and `min` of properties.
There is no mechanism for custom yields.
Aggregated values cannot be used in conditions (SQL `HAVING`), which EQL does not support either.

EQL additionally supports:
- Grouping by expressions
- `countOf` — the number of assigned values of a property
- Distinct aggregates: `sumOfDistinct`, `countOfDistinct`, `avgOfDistinct`
- `concatOf` — string aggregation with ordering and separator
- Custom yield aliases: `yield().prop("x").as("alias")`
- Yield expressions: arithmetic and functions in yields
- `yieldAll` — yield all properties

### 1.7. Joins and Subqueries

The GraphQL integration resolves dot-notation property paths automatically (e.g., `workOrder { costCentre { key } }`), but provides no control over join strategy.

EQL additionally supports:
- Explicit `join` / `leftJoin` with `on` conditions
- Subqueries in conditions: `model(subquery)` as an operand
- Subqueries in yields: `modelAsEntity`, `modelAsPrimitive`
- Correlated subqueries via `extProp` (reference to outer query properties)
- Source subqueries: `select(select(...).model())` — query from a subquery

### 1.8. Pagination

The GraphQL integration uses `pageNumber`/`pageCapacity` (default: page 0, 25 per page).

EQL additionally supports:
- Direct `limit`/`offset` control
