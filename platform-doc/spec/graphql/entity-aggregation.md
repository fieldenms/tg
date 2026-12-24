# Entity Aggregation

The [query guide](query-guide.md) depends on this specification: a change that clients can observe is made to the guide in the same commit.

## 1. Purpose

This specification defines **aggregation entity types**, through which a query groups the entities of an entity type and aggregates their properties.
The [schema](schema.md) contains aggregation entity type `E_Agg` and its root field for each queryable entity type `E`.

## 2. Aggregation Entity Types

Aggregation entity type `E_Agg` has these fields:

```graphql
type E_Agg {
  groupBy: E
  count: Int!
  avg: E
  sum: E
  max: E
  min: E
}
```

The root field for `E_Agg` has argument `where`, specified in [Fluent Filtering Conditions](fluent-filtering-conditions.md), and no other arguments.

## 3. Selected Properties

A query selects a property under a field of `E_Agg` by selecting the fields for the properties on its path, the last of them without sub-fields.
E.g., `groupBy { costCentre { key } }` selects property `costCentre.key` under `groupBy`.

A query is rejected with an error for its root field if a field selected under a field of `E_Agg`, at any depth:
- is not for a property, e.g., `__typename` in `groupBy { __typename }`;
- is for a collectional property;
- has argument `order` with a value other than `null`;
- is under `sum` or `avg`, and its type is a scalar other than `Int`, `Long`, `BigDecimal` and `Money`.

A query is also rejected with an error for its root field if it selects neither `count` nor any property.

## 4. Compilation to EQL

A query of the root field for `E_Agg` is compiled into an EQL aggregation query over `E`, which consists of:
- `select(E.class)`;
- `where().condition(C)`, where `C` is the condition [compiled](fluent-filtering-conditions.md#10-compilation-to-eql) from argument `where`;
- `groupBy().prop(p)` for each property `p` selected under `groupBy`;
- a yield for `count`, if it is selected, and for each selected property, as follows;
- `modelAsAggregate()`.

| Selection | Yield |
|-----------|-------|
| property `p` under `groupBy` | `yield().prop(p).as("groupBy.p")` |
| `count` | `yield().countAll().as("count")` |
| property `p` under `avg` | `yield().avgOf().prop(p).as("avg.p")` |
| property `p` under `sum` | `yield().sumOf().prop(p).as("sum.p")` |
| property `p` under `max` | `yield().maxOf().prop(p).as("max.p")` |
| property `p` under `min` | `yield().minOf().prop(p).as("min.p")` |

For example,

```graphql
workOrder_agg(where: { cond: { status: { cond: { key: { eq: "C" } } } } }) {
  groupBy { costCentre { key } }
  count
  avg { actualDuration }
}
```

compiles to:

```java
select(WorkOrder.class)
.where().condition(cond().prop("status.key").eq().val("C").model())
.groupBy().prop("costCentre.key")
.yield().prop("costCentre.key").as("groupBy.costCentre.key")
.yield().countAll().as("count")
.yield().avgOf().prop("actualDuration").as("avg.actualDuration")
.modelAsAggregate()
```

## 5. Result

The value of the root field has an element for each row of the result of the EQL query, in no particular order.
In an element, `count` has the value yielded as `count`, and property `p` selected under field `f` the value yielded as `f.p`.

The precision of an average is up to the database, including whether an average of integers is rounded or truncated to an integer.

## 6. Authorisation

Querying the root field for `E_Agg` requires `E_CanRead_Token` or, if there is no such token, the default `_CanRead_Token`.
Without it, the root field fails with an error.

## 7. Deferred Work

1. **Paging.**
   Paging the rows of the root field for `E_Agg`, with arguments `pageNumber` and `pageCapacity` as for the root field for `E`, requires support from EQL.
