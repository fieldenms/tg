# EQL — Detailed Reference

Type-safe fluent query language.
Grammar: `platform-eql-grammar/src/main/antlr4/EQL.g4`.
Utilities: `EntityQueryUtils` (static import).
Multi-stage compilation (EqlStage0-3).
For the operator/function/fetch cheat sheet, see `quick-reference.md` in this directory.

```java
import static ua.com.fielden.platform.entity.query.fluent.EntityQueryUtils.*;
import static metamodels.MetaModels.*;
```

## Query Construction

```
select(Entity.class)                         // FROM entity type
select(select(...).model())                  // FROM subquery
  .join(E.class).as("e").on()...             // JOIN (optional)
  .leftJoin(E.class).on()...
  .where()                                   // WHERE
    .prop(E_.x()).eq().val(v)
    .and().prop(E_.y()).gt().val(n)
    .or().begin()...end()                    // Grouping (up to 3 levels)
  .groupBy().prop(E_.x())                    // GROUP BY
  .yield().prop(E_.x()).as("x")              // YIELD
  .yield().sumOf().prop(E_.y()).as("total")
  .orderBy().prop(E_.x()).asc()              // ORDER BY
  .model()                                   // EntityResultQueryModel<T>
  .modelAsAggregate()                        // AggregatedResultQueryModel
  .modelAsEntity(Other.class)                // Cast to different entity
```

## Operators

**Comparison:** `.eq()`, `.ne()`, `.gt()`, `.lt()`, `.ge()`, `.le()`
**Nullability:** `.isNull()`, `.isNotNull()`
**String:** `.like()`, `.notLike()`, `.iLike()`, `.notILike()`
**Sets:** `.in().values(...)`, `.in().model(subquery)`, `.notIn().values(...)`
**Existence:** `.exists(subquery)`, `.notExists(subquery)`
**Quantified:** `.eq().any(subquery)`, `.eq().all(subquery)`
**Multi-prop:** `.anyOfProps("p1", "p2").isNotNull()`, `.allOfProps("p1", "p2").eq().val(...)`

## Operand Types

| Operand | Behaviour |
|---------|-----------|
| `.val(value)` | Literal value (null → condition fails) |
| `.iVal(value)` | Ignore-if-null (skips condition when null) |
| `.param("name")` / `.iParam("name")` | Named parameter (iParam ignores null) |
| `.prop("name")` | Property reference |
| `.extProp("name")` | Property from outer/master query |
| `.now()` | Current timestamp |
| `.model(subquery)` | Subquery result |
| `.expr(expressionModel)` | Pre-built expression |

## Functions

**Date:** `.yearOf()`, `.monthOf()`, `.dayOf()`, `.hourOf()`, `.minuteOf()`, `.secondOf()`, `.dateOf()`, `.dayOfWeekOf()`
**String:** `.upperCase()`, `.lowerCase()`, `.concat().prop("a").with().val(" ").with().prop("b").end()`
**Numeric:** `.round().to(2)`, `.absOf()`
**Null:** `.ifNull().prop("x").then().val(default)`
**Date arithmetic:** `.addTimeIntervalOf().val(30).days().to().prop("startDate")`
**Date diff:** `.prop("end").count().days().between().prop("start")`

## Aggregates (in yield)

`.countAll()`, `.countOf()`, `.sumOf()`, `.avgOf()`, `.maxOf()`, `.minOf()`

## CASE WHEN

```java
.caseWhen().prop("status").eq().val("ACTIVE").then().val(1)
    .when().prop("status").eq().val("PENDING").then().val(2)
    .otherwise().val(0)
    .end()       // Auto-detect type
    // Or: .endAsInt(), .endAsStr(50), .endAsDecimal(10, 2), .endAsBool()
```

## Arithmetic

`.add()`, `.sub()`, `.mult()`, `.div()`, `.mod()`
Parentheses: `.beginExpr()...endExpr()`

## Fetch Models

Control which properties are loaded.
Core class: `fetch<T>` (immutable).

**FetchCategory hierarchy** (most → least comprehensive):
`ALL_INCL_CALC` → `ALL` → `DEFAULT` → `KEY_AND_DESC` → `ID_AND_VERSION` → `ID_ONLY` → `NONE`

**Factory methods:** `fetch()` (DEFAULT), `fetchAll()`, `fetchAllInclCalc()`, `fetchOnly()` (ID_AND_VERSION), `fetchKeyAndDescOnly()`, `fetchIdOnly()`, `fetchNone()`
**Instrumented variants:** `fetchAndInstrument()`, `fetchAllAndInstrument()`, `fetchOnlyAndInstrument()`, `fetchKeyAndDescOnlyAndInstrument()`

**Preferred pattern — `IFetchProvider`** in companion interfaces with metamodel paths:
```java
static final IFetchProvider<PmXref> FETCH_PROVIDER = EntityUtils.fetch(PmXref.class).with(
        PmXref_.pmRoutine().relatedPriority(),
        PmXref_.asset().equipment().avgReading());
static final fetch<PmXref> FETCH_MODEL = FETCH_PROVIDER.fetchModel();
```

Override `createFetchProvider()` in DAOs.
Raw `fetch<T>` does **not** support dot-notation — use nested fetch models or `IFetchProvider` instead.

**Instrumentation precedence:** Fetch model instrumentation overrides `QueryExecutionModel` lightweightness.

## QueryExecutionModel

```java
from(query)
    .with(fetchModel)                        // Fetch strategy
    .with(orderBy)                           // Ordering
    .with("paramName", paramValue)           // Named parameters
    .lightweight()                           // No instrumentation (unless fetch overrides)
    .model()
```

Execute via: `co(E.class).getAllEntities(qem)`, `.getPage(qem, page, size)`, `.stream(qem)` (use try-with-resources).

### Choosing a retrieval method

Pick the method by the expected size of the result:

- **Small, bounded result** — e.g. the entities a user selected (`where id in (…)`), or a handful of configuration rows: use `getAllEntities(qem)`, and call `.stream()` on the returned list if a stream pipeline reads better.
  A list holds no database resources, so there is nothing to close and no `try` block around the code that consumes it.
- **Large or unbounded result** — e.g. batch processing over a whole table: use `stream(qem)` inside try-with-resources, so that entities are fetched incrementally instead of being materialised all at once.
  The stream holds a database session and cursor until it is closed.
- **One page for display or chunked processing**: use `getPage(qem, page, size)`.

```java
// Small, bounded — the engineer's selection of work orders.
final String woNumbers = co(WorkOrder.class).getAllEntities(from(query).with(orderBy).with(fetch).model()).stream()
        .map(WorkOrder::getNumber).collect(joining(", "));

// Large or unbounded — must be closed.
try (final Stream<WorkOrder> stream = co(WorkOrder.class).stream(from(allOpenWorkOrders).with(fetch).model())) {
    stream.forEach(this::process);
}
```

## Time Budget for Queries

By default, queries are not limited in time.
Where a slow query should not hold a database connection, e.g. for values that are not worth waiting for, execute the queries within `QueryTimeBudget` (`platform-dao`):

```java
final int count = QueryTimeBudget.callWithin(Duration.ofSeconds(10), () -> co(Vehicle.class).count(query));
```

- All EQL queries of the block share the budget, on the current thread.
  Each is executed with the remaining time as its JDBC statement time-out, upon which the database cancels it.
- A query that is cancelled, or has no time left to be executed, fails with `QueryTimeBudgetExceededException`, which may be wrapped by the caller of the query (check the causal chain).
- The time-out is in whole seconds, so a block may take up to a second longer than its budget.
- A JDBC driver times a query until its first results arrive: with PostgreSQL, all rows of a list and the first batch of a stream; with SQL Server (adaptive response buffering by default), the first packet of the response.
  A count, or another query that yields a single row of aggregates, is therefore timed to its end, as the database computes the row before it responds.
- Use a budget only for reading: it does not apply to statements that change data, but it does to the queries that saving makes, and their failure would roll back the transaction.

## Existence Checks: `exists` over `count`

When the goal is to check **whether matching rows exist** — not to obtain their count — prefer `co.exists(model)` over `co.count(model) == 0` (or `> 0`).

```java
// Preferred — short-circuits on the first matching row.
if (!co(RosterProfileDay.class).exists(daysForProfile)) { ... }

// Discouraged — materialises the full count just to compare against zero.
if (co(RosterProfileDay.class).count(daysForProfile) == 0) { ... }
```

`IEntityReader.exists(EntityResultQueryModel)` compiles to a SQL `EXISTS` predicate (`SELECT CASE WHEN EXISTS (...) THEN 1 ELSE 0 END`), letting the database stop after finding the first match.
`count(...)` uses the page-count path (`evalNumOfPages`) and always tallies the full match set, which is wasted work when the caller only branches on zero / non-zero.

Reach for `count` only when the count value is itself part of the result — e.g., a number rendered to the user, an aggregate used in further logic, or a threshold check `count > N` for some `N > 0` (where you genuinely need to know whether the count exceeds the threshold).
Calls of the form `count(...) == 0`, `count(...) > 0`, `count(...) >= 1`, or any presence check should be rewritten as `exists(...)` / `!exists(...)`.

## JOIN to Aggregated Subqueries

`leftJoin` accepts entity classes, `EntityResultQueryModel`, and `AggregatedResultQueryModel`:
```java
select(Entity.class)
    .leftJoin(select(Other.class).where(...)
        .groupBy().prop(Other_.foreignKey())
        .yield().prop(Other_.foreignKey()).as("fk")
        .yield().sumOf().prop(Other_.amount()).as("total")
        .modelAsAggregate()).as("agg")
    .on().prop("agg.fk").eq().prop(AbstractEntity.ID)
    .yield().prop(Entity_.name()).as("name")
    .yield().ifNull().prop("agg.total").then().val(0).as("total")
    ...
```

Joined subquery columns are referenced via the alias: `prop("alias.columnName")`.
`IFNULL` handles the LEFT JOIN no-match case (NULL → default).

## `select(model1, model2, …)` — UNION ALL of Sources

`select(...)` is overloaded with varargs that take multiple `EntityResultQueryModel<T>` or `AggregatedResultQueryModel` sources.
The generated SQL is **`UNION ALL`** of those sources, wrapped as a derived table that the outer query selects FROM.
Use this whenever you need to query across multiple parallel sources in a single round-trip — e.g. union entity members or sibling tables with the same shape — instead of running per-source queries and merging in Java.

```java
// Two like-shaped subqueries against different entity types.
final AggregatedResultQueryModel sourceA = select(EntityA.class).where()
        .prop(EntityA_.someProp()).in().values(keys)
        .yield().prop(EntityA_.someProp()).as("name")
        .modelAsAggregate();
final AggregatedResultQueryModel sourceB = select(EntityB.class).where()
        .prop(EntityB_.someProp()).in().values(keys)
        .yield().prop(EntityB_.someProp()).as("name")
        .modelAsAggregate();
// Outer query: GROUP BY across the union → per-name match count across both sources.
final AggregatedResultQueryModel grouped = select(sourceA, sourceB)
        .groupBy().prop("name")
        .yield().prop("name").as("name")
        .yield().countAll().as("count")
        .modelAsAggregate();
```

Outer-query operations (`where`, `groupBy`, `yield`, `orderBy`, …) operate over the unified row stream and can reference any alias produced by the sources via `prop("aliasName")`.

**Contracts** enforced by the EQL stage-3 compiler:
- All source models must yield the **same number of values**.
- The yielded value **types must be compatible** across sources (Postgres requires explicit casts, which EQL emits automatically).
- The result is `UNION ALL` (duplicates preserved). To deduplicate, add a `groupBy` on the outer query, or use `countOfDistinct`.

**When to reach for this vs. alternatives:**
- `select(sub1, sub2, ...)` — sources are concatenated as one logical input (like-shaped rows from each).
- `leftJoin(aggregateModel)` — one base entity correlated against per-group aggregates of another (§ JOIN to Aggregated Subqueries).
- `select(Union.class)` (where `Union` is an `AbstractUnionEntity`) — the union is *modelled* in the domain; EQL handles member dispatch via `unionProp.id()` (§ Union Entity `.id()` in EQL).

## Union Entity `.id()` in EQL

`union.id()` resolves to `CASE WHEN member1 IS NOT NULL THEN member1 WHEN member2 IS NOT NULL THEN member2 ... END` in the generated SQL (not `COALESCE`).
Because TG uses **contiguous entity IDs** (globally unique across all tables), this produces a collision-free scalar key.

This enables using union entity IDs in `groupBy`, `yield`, and JOIN conditions:
```java
// GROUP BY a union entity's ID — one group per unique entity across all member types
.groupBy().prop(SomeEntity_.unionProp().id())
.yield().prop(SomeEntity_.unionProp().id()).as("unionId")

// JOIN on a union entity's ID
.leftJoin(pivot).as("p").on().prop("p.unionId").eq().prop(SynEntity_.unionProp().id())
```

## Conditional Aggregation (Pivot Pattern)

Replace N correlated scalar subqueries with a single `GROUP BY` + `SUM(CASE WHEN)`.
This is the EQL equivalent of SQL's conditional aggregation / pivot pattern.

**Before** — N correlated subqueries, each scanning the source table **per outer row**:
```java
// Each .model() is a correlated subquery with extProp — executed once per row in the outer query.
// With 7 categories × 1000 assets = 7000 subquery executions.
.yield().ifNull().model(costByCategory(DAMAGE)).then().val(0).as("damageCost")
.yield().ifNull().model(costByCategory(REPAIR)).then().val(0).as("repairCost")
// ... 5 more categories
```

**After** — one aggregated subquery, scanned **once**, LEFT JOINed:
```java
private static AggregatedResultQueryModel costPivot() {
    return select(SourceEntity.class).where(...)
        .groupBy().prop(SourceEntity_.foreignKey().id())
        .yield().prop(SourceEntity_.foreignKey().id()).as("fkId")
        .yield().sumOf().caseWhen().prop(category).eq().val(DAMAGE)
                .then().prop(cost).otherwise().val(0).end().as("damageCost")
        .yield().sumOf().caseWhen().prop(category).eq().val(REPAIR)
                .then().prop(cost).otherwise().val(0).end().as("repairCost")
        // ... one yield per category
        .modelAsAggregate();
}
```

Then LEFT JOIN the pivot and use `IFNULL` for the no-match default:
```java
select(mainQuery)
    .leftJoin(costPivot()).as("cp").on().prop("cp.fkId").eq().prop(MainEntity_.id())
    .yield().ifNull().prop("cp.damageCost").then().val(0).as("damageCost")
    ...
```

`sumOf()` accepts `caseWhen()` directly (no need for an intermediate `ExpressionModel`), or use `sumOf().expr(exprModel)` for reusable CASE expressions.

## `critCondition` in Subqueries

`critCondition(entityProp, critProp)` works inside LEFT JOIN subqueries and correlated subqueries, not just the main query.
Criteria parameter injection applies to the entire query tree:
```java
.leftJoin(select(Timesheet.class).where()
        .critCondition(Timesheet_.date(), SynEntity_.dateRangeCrit())  // works here
        .groupBy()...
        .modelAsAggregate()).as("lc").on()...
```