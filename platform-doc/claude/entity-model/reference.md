# Entity Model — Detailed Reference

Detailed patterns and advanced topics for the TG entity model.
For the hierarchy table, annotation lists, companion basics, calculated property syntax, synthetic entity pattern, and metamodel usage, see `quick-reference.md` in this directory.

## Annotation Details

- `@DomainEntity` — marks synthetic entities (union entities, report entities) for metamodel generation and domain registration.
- `@WithMetaModel` — explicitly enables metamodel generation for non-standard entities (e.g., action entities that need metamodel references).
- `@WithoutMetaModel` — explicitly disables compile-time metamodel generation for the annotated entity.
  Used on generated audit types.
- `@SupportsEntityExistsValidation` — enables entity existence validation for non-persistent entities used as criteria grouping properties.
- `@Audited` — marks a persistent entity as audited; the platform generates audit-entity types for it and automatically creates audit records on save.
  See `auditing/reference.md` for the full facility.
- `@DisableAuditing` — on a field of an `@Audited` entity, excludes the property from auditing.
  To opt `key` or `desc` out, redeclare them in the subclass first.

**`@IsProperty` parameters:** `@IsProperty(Long.class)` for collection element type, `@IsProperty(length = 8000)` for string length, `@IsProperty(assignBeforeSave = true)` for auto-assigned values.

**`MaxLengthValidator` is implicit for `String` properties.**
The platform automatically adds `MaxLengthValidator` based on `@IsProperty(length = ...)` — do not declare `@BeforeChange(@Handler(MaxLengthValidator.class))` manually; it is redundant.

**`@Dependent` parameters must use metamodel constants**, not string literals.
Import the constants from the entity's own `MetaModel` class:
```java
import static fielden.personnel.roster.meta.RosterProfileDayMetaModel.shiftFinish_;
import static fielden.personnel.roster.meta.RosterProfileDayMetaModel.shiftStart_;

@Dependent(shiftFinish_)
private Date shiftStart;

@Dependent(shiftStart_)
private Date shiftFinish;
```

**`@CritOnly`** — marks properties as criteria-only (used for filtering, not displayed as result columns):
```java
@CritOnly(RANGE)                                    // Date/numeric range filter
private Date dateRangeCrit;

@CritOnly(SINGLE)                                   // Single entity picker
private Location locationCrit;

@CritOnly(value = MULTI, mnemonics = WITHOUT)        // Multi-select with "without" mnemonic
private InventoryPart inventoryPartCrit;
```

**`@CritOnly` on persistent entities is an anti-pattern.**
A persistent (`@MapEntityTo`) entity models domain state; crit-only properties are filtering criteria for the UI and do not belong there.
Wrap the persistent entity in a synthetic `Re*` entity (inheriting from it or yielding over it) and host the crit-only properties on the synthetic wrapper — see *Synthetic / Report Entities* below.

**Exception — generative entities.**
*Generative entities* (`@MapEntityTo` + `implements WithCreatedByUser<T>`, driven by an `IGenerator<T>` at the Entity Centre `run` phase) legitimately host `@CritOnly` properties.
Their crit-only fields carry generation parameters that drive an on-the-fly computation; they never touch the schema.
See *Generative Entities* below.

### Declarative correlated filters (the `{propName}_` stem pattern)

For filters that correlate against cross-reference tables on Entity Centres, the model-driven style is `@CritOnly(entityUnderCondition = ..., propUnderCondition = ...)` paired with a companion `protected static final ICompoundCondition0<?> {propName}_` stem field on the synthetic entity.
This replaces the older approach of hand-wiring `.critCondition(...)` clauses inside the synthetic entity's `model_`, and it unlocks the full mnemonic matrix (`missing`, `not missing`, negation, empty/non-empty, per-value matching) uniformly for every criterion.

Two cooperating pieces are required on the synthetic entity:

1. The annotation on the `@CritOnly` property, with **both** `entityUnderCondition` and `propUnderCondition` supplied.
2. A companion static field named `{propName}_` holding the **stem** — a subquery "start" that scopes the xref lookup and anchors it to the outer row.

```java
@IsProperty
@CritOnly(value = MULTI,
          entityUnderCondition = Document2WorkActivityXref.class,
          propUnderCondition = Document2WorkActivityXrefMetaModel.workActivity_)
private WorkActivity workActivityCrit;

protected static final ICompoundCondition0<Document2WorkActivityXref> workActivityCrit_ =
    select(Document2WorkActivityXref.class).where()
        .prop(Document2WorkActivityXref_.document()).eq().prop(createConditionProperty(ReDocument_.id()));
```

**How the platform resolves it.**
At Entity Centre query-assembly time, `DynamicQueryBuilder.QueryProperty.findCritOnlySubmodelField` reflects on the entity class looking for a static field whose name is `{propertyName}_`.
If found — and the annotation hints are present and `propUnderCondition` actually resolves on `entityUnderCondition` — the stem is combined with the user-entered values into a real `.critCondition(collectionQueryStart, propName, critPropName)` clause in the final query.
If the criterion has no value and no mnemonic set, it is skipped entirely — nothing lands in the SQL.

**`createConditionProperty(...)` vs `extProp(...)`.**
The stem is built at class-init time, before any outer query exists, so it cannot use `extProp(...)` (which correlates against the *immediate enclosing* query).
Use `createConditionProperty(SyntheticEntity_.id())` from `DynamicQueryBuilder` instead — it resolves to the canonical alias that `DynamicQueryBuilder` always imposes around the managed type when building the Entity Centre query.
Application code references the helper, not the internal alias string — this is the supported encapsulation boundary.

**`entityUnderCondition` rule.**
It must be the source type the stem's `.critCondition(...)` operator iterates over — for a direct xref stem, the xref entity itself; for a *union stem* (multiple xref tables yielding the same type), the **yielded type**, not either underlying table.

**Union stem idiom.**
When one criterion must span two or more xref sources yielding the same type, compose them via `select(query1, query2).where().condition(emptyCondition())`.
The trailing `.where().condition(emptyCondition())` is the no-op continuation that exposes the required `ICompoundCondition0<YieldedType>`:

```java
// ReDocument.locationCrit spans both Document2LocationSubsystemXref and Document2LocationXref,
// both yielding Location.
private static ICompoundCondition0<Location> makeUnifiedLocationModel() {
    final var query1 = select(Document2LocationSubsystemXref.class).where()
            .prop(Document2LocationSubsystemXref_.document()).eq().prop(createConditionProperty(ReDocument_.id()))
            .yield().prop(Document2LocationSubsystemXref_.locationSubsystem().location())
            .modelAsEntity(Location.class);
    final var query2 = select(Document2LocationXref.class).where()
            .prop(Document2LocationXref_.document()).eq().prop(createConditionProperty(ReDocument_.id()))
            .yield().prop(Document2LocationXref_.location())
            .modelAsEntity(Location.class);
    return select(query1, query2).where().condition(emptyCondition());
}

@IsProperty
@CritOnly(value = MULTI, entityUnderCondition = Location.class, propUnderCondition = LocationMetaModel.key_)
private Location locationCrit;
protected static final ICompoundCondition0<Location> locationCrit_ = makeUnifiedLocationModel();
```

**Silent-typo gotcha.**
If `propUnderCondition` does not resolve to a real property on `entityUnderCondition`, `findCritOnlySubmodelField` silently skips the stem and the criterion is disabled — there is no runtime error.
Use metamodel constants for every path segment (e.g., `Document2LocationSubsystemXrefMetaModel.locationSubsystem_ + "." + LocationSubsystemMetaModel.subsystem_`) — compile-time safety for each segment closes most of the gap.
Invalid *chaining* across segments (each segment valid on its own, but the chain not forming a real path on `entityUnderCondition`) must still be caught by interactive testing.

**Mnemonic matrix.**
Because the resolved clause routes through the `.critCondition(collectionQueryStart, propName, critPropName)` overload, every declarative criterion automatically supports the full v/n/m matrix — values × negation × mnemonics — documented on `EntityQueryProgressiveInterfaces.critCondition`.

**See also.** For a "when to use which" between this declarative style and `IQueryEnhancer`, see *Query Enhancer Pattern* in `web-ui/reference.md`.
For testing such criteria without an actual Entity Centre, see *Testing Entity Centre criteria via `DynamicQueryBuilder`* in `testing/reference.md`.

## Composite Keys

Entities with multi-part business keys use `@KeyType(DynamicEntityKey.class)` and annotate each key member with `@CompositeKeyMember(n)` where `n` determines the order.
Key members are typically `@Final` to prevent modification after creation.

```java
@KeyType(DynamicEntityKey.class)
@MapEntityTo
@CompanionObject(PmTaskCo.class)
public class PmTask extends ActivatableAbstractEntity<DynamicEntityKey> {
    @IsProperty @MapTo @Final @CompositeKeyMember(1) @SkipActivatableTracking
    private PmRoutine pmRoutine;

    @IsProperty @MapTo @Final @CompositeKeyMember(2)
    private Task task;

    @IsProperty @MapTo @Final @CompositeKeyMember(3)
    private AssetClass assetClass;
}
```

**`.getKey()` on composite-key entities returns `DynamicEntityKey`, not a scalar.**
For an entity with `@KeyType(DynamicEntityKey.class)`, `getKey()` returns the composite-key object whose `toString()` joins the members with the key-member separator.
It is **not** interchangeable with any single member's value, even when there is only one composite member.
In code — and especially in test assertions — compare against the named member accessor of the composite-key property (e.g., `Priority.getValue()` for `@CompositeKeyMember(1) Integer value`, `Severity.getCode()` for `@CompositeKeyMember(1) String code`), not `getKey()`.
Only entities declared with `@KeyType(String.class)` / `@KeyType(Long.class)` / etc. can have their `getKey()` compared directly to a scalar.

## Activatable Entities and Deactivation Dependencies

`ActivatableAbstractEntity` supports reference counting — the platform tracks how many other entities reference an activatable entity.
Use `@DeactivatableDependencies` to declare which dependent entities should be cascade-deactivated when the parent is deactivated.

```java
@DeactivatableDependencies({ PmXref.class, PmTask.class, PmConsumable.class, PmToolClass.class })
public class PmRoutine extends ActivatableAbstractEntity<String> { ... }
```

When deactivating a `PmRoutine`, the DAO should check `isDirty()` on the `active` property and cascade:
```java
if (pm.getProperty(PmRoutine_.active()).isDirty() && !pm.isActive()) {
    // deactivate dependent PmTasks, PmConsumables, etc.
}
```

**`@SkipEntityExistsValidation(skipActiveOnly = true)` for references to activatable entities.**
When an entity has a property referencing an activatable entity, the standard `EntityExistsValidator` rejects inactive values.
If the referencing entity must accept inactive values for that property (e.g., to populate dependent data before activating the referenced entity), use `@SkipEntityExistsValidation(skipActiveOnly = true)`:
```java
@IsProperty
@SkipEntityExistsValidation(skipActiveOnly = true)
private RosterProfile rosterProfile;
```

## Validators and Definers

Calls to property setters on instrumented entities are intercepted by `ObservableMutatorInterceptor`.
On each setter call:
1. Validators (`@BeforeChange`) run **before** the setter; if any returns `Result.failure()`, the setter is short-circuited and the assignment does **not** happen.
2. The setter executes (when validation passed).
3. Definers (`@AfterChange`) run **after** the setter.

All three steps run synchronously inside the setter call — no `save()` is required to fire validators or definers.
A definer's own setter calls are observed too: definer-initiated mutations re-enter the same interception chain and are **not** silent.

**No-op short-circuit.**
`ObservableMutatorInterceptor` checks `equalsEx(currValue, newValue)` first and skips the entire chain when they match.
So `setX(null)` on an entity whose current `X` is already null fires neither the validator nor the `@AfterChange` definer.
Tests that try to provoke a validator on the loaded value must change the value first to clear, then re-set the value of interest.

### DB load is a separate path

DB load does **not** go through `ObservableMutatorInterceptor`.
`EntityFromContainerInstantiator.instantiateFully` calls `entity.beginInitialising()` and writes every property's value directly to the underlying field — bypassing setters, validators, and the per-call `@AfterChange` firing.
The writes go through a `DynamicPropertyAccess.PropertyWriter` for the runtime type of the entity, which resolves the property index of that type once and writes each field with the `VarHandle` from that index.
The instantiator keeps one writer per runtime type for its own lifetime — one query result, or one batch of a streamed result — so the property index cache is read once per type rather than once per entity or property.
For a union entity, only its union members are written; its other properties, such as `key` and `desc`, are derived from the active member.
`EntityAggregates` keeps its values in a map, so they are assigned with `EntityAggregates.set`; values of collectional properties are also assigned with `set`.
After all entities have been instantiated, `EntityFetcher` calls `DefinersExecutor.execute(...)`, which DFS-walks the loaded object graph and invokes each property's `@AfterChange` handler with the loaded value, then calls `endInitialising()` per entity.

Two practical consequences:
- **Validators do not fire at DB load.** Use a definer that calls `metaProp.setDomainValidationResult(...)` to surface a load-time message (warning, info, error) on a property.
- **All sibling properties are populated by the time any definer fires at load.** There is no per-declaration-order race; chained reads via the dot-path are safe in a load-time definer (subject to fetch model coverage and proxy handling — see *Chained reads in definers* below).

### Chained reads in definers

When a definer dereferences across entity boundaries, prefer the dot-path idiom over manual chained getters: it is null-safe and concise.

```java
final var path = MyEntity_.refA().refB().refC().leafProp();
if (Reflector.isPropertyProxied(entity, path)) {
    // chain not fully fetched — defer to a safe default
    return;
}
final LeafType leaf = entity.get(path);   // null-safe traversal — null if any intermediate is null
```

How the two helpers behave:
- `AbstractEntity.get(CharSequence)` accepts a metamodel reference (it implements `CharSequence`) and walks the dot-path via `DynamicPropertyAccess.lastPropOwner` — returning **null** if any intermediate value is null. No NPE risk on partial chains.
- `Reflector.isPropertyProxied(entity, path)` walks the same path checking each link's `proxiedPropertyNames()` and returns `true` if **any** link is proxied.
- Without the proxy pre-check, `entity.get(path)` itself throws `StrictProxyException` on the first proxied link — `entity.get` calls `Reflector.isPropertyProxied` internally and throws.

**Why the proxy guard matters even when DB load works.**
DB load honours the master's fetch provider, so the chain is typically present at form-load time.
Cross-cutting save flows (cascade saves from another DAO, programmatic `EntityFactory` chains, definer-triggered setter calls on related entities) routinely pass thinly-fetched references whose nested entities are proxies; a definer that ignores this will throw `StrictProxyException` during those flows and break unrelated callers.
When "defer to a safe default" isn't acceptable, re-fetch with a sufficient fetch model: `Reflector.isPropertyProxied(entity, path) ? co.findByEntityAndFetch(adequateFetch, entity) : entity` — heavier per call but guarantees the data is present.

For single-property checks (no dot-path), `entity.getPropertyIfNotProxy(MyEntity_.someProp())` returns `Optional<MetaProperty>` and yields `empty` if the property is proxied — a tidy alternative to the explicit `proxiedPropertyNames` check.

**`@BeforeChange(@Handler(ValidatorClass.class))`** — Validators (integrity constraints):
- Implements `IBeforeChangeEventHandler<T>`
- Returns `Result.failure()` / `Result.warning()` / `Result.informative()` / successful `Result`
- Executed only during property mutation phase
- Multiple validators chain in declaration order
- Validators can be parameterised via `@StrParam` and `@IntParam`:
  ```java
  @BeforeChange(@Handler(value = GreaterValidator.class, str = { @StrParam(name = "limit", value = "0") }))
  private BigDecimal daysDue;

  @BeforeChange(@Handler(value = IntegerRangeValidator.class, integer = {
      @IntParam(name = "rangeStart", value = 0), @IntParam(name = "rangeEnd", value = 24) }))
  private Integer cutoffHour;
  ```

**`@AfterChange(DefinerClass.class)`** — Definers (automatic value calculation):
- Implements `IAfterChangeEventHandler<T>`
- **Executes during database retrieval too** (unlike validators)
- Check `entity.isInitialising()` to distinguish DB load from user mutation
- Cannot reject values; runs after successful validation

#### When NOT to use a definer

Don't use a definer when any of the following hold:
- The computation is heavy (e.g. uses EQL) and depends on **multiple properties whose values must be settled together**.
  A definer fires on each individual setter call, so it sees inconsistent intermediate states and each change performs heavy computations.
  However, in case of light computations, definers for inter-dependent properties make sense.
  Example: an order's `subtotal` that depends on `quantity`, `unitPrice`, `discountRate`, and `taxRate` — putting it in a definer attached to all of those properties means it computes from a partially-updated entity on every edit step, which is okay because these are local computations.
- The computation is **expensive** (DB joins, range walks, EQL queries against other entities) and only needs to settle once per save.
  A definer would re-run on every setter call along the way.
- You only want the value persisted; **intermediate property mutations during edit should not re-trigger** the computation.

In these cases, compute the value in the DAO's `save()` method, immediately before delegating to `super.save(entity)`:

```java
@Override
@SessionRequired
public Order save(final Order entity) {
    entity.setSubtotal(computeSubtotal(entity));
    return super.save(entity);
}
```

In many situations it is worth defining the destination property `@Readonly` so the master form doesn't expose it as user-editable.
The setter call inside `save()` still re-enters the validator/definer chain, so any guards on the `@Readonly` property must allow programmatic mutation (or use `setDomainValidationResult` / a flag-aware validator) — see *MetaProperty*.

**Validation Result Types:** Failure (rejects value), Warning (accepts + warning), Informative (accepts + info), Success (accepts silently)

**Result factory conventions:**
- Use `Result.successful()` (no-arg) — not `Result.successful(newValue)`.
- Use `Result.warningf(format, args...)` — not `Result.warning(format.formatted(args...))`.

## Union Entities (Polymorphic Associations)

Extend `AbstractUnionEntity`.
Model polymorphic references where a property can reference different entity types.

**Constraints:**
- Only one union property can have a value at a time
- All properties must be entity types (unique, no duplicates)
- Must be created via companion `new_()`, never `new`

**Key methods:** `activeEntity()`, `setUnionProperty(entity)`, `isActivePropertyUnionMemberOf(OtherUnion.class)`

**Common properties** (exist on *all* members) can be accessed transparently through dot-notation in EQL, fetch models, and UI configurations — the platform auto-expands to each member.
A common property that any member annotates with `@Invisible` remains a common property for EQL and fetch models, but is excluded from UI configurations (entity centres) and the Web API, and is not known to clients as a common one (see `security/reference.md` § *Invisible properties*).

**Interface contract pattern:** Union members implement a common interface; union entity delegates via `activeEntity()` cast.

**Cross-union conversion:** Companion default methods convert between overlapping union types using `isActivePropertyUnionMemberOf()` + `setUnionProperty()`.

**`@SkipActivatableTracking`:** Use on union members that should be allowed to become inactive while entities referencing the union remain active.

**Union `.id()` in EQL:** `union.id()` resolves to `CASE WHEN member1 IS NOT NULL THEN member1 WHEN member2 IS NOT NULL THEN member2 ... END` (not `COALESCE`).
Because TG uses contiguous entity IDs (globally unique across all tables), this is a collision-free scalar key usable in `groupBy`, `yield`, and JOIN conditions.
See `eql/reference.md` for examples.

## Entity Producer Pattern

Extend `DefaultEntityProducerWithContext<T>` for context-aware entity instantiation.

- Access master entity via `ofMasterEntity()` and selection criteria via `selectionCrit()`
- Set property editability and perform validation during creation
- Support `@Authorise` annotations

**Two usage patterns:**
- **Domain entity producers** — used in Web UI for Entity Masters/Centres to provide default values
- **Action entity producers** — used both in Web UI and programmatically in DAO methods

## Companion Object Pattern — Advanced

For basic `co()` vs `co$()` and `FETCH_MODEL` usage, see `quick-reference.md` in this directory.

**`FETCH_PROVIDER` on companion interfaces.**
Each companion interface declares `IFetchProvider<Entity> FETCH_PROVIDER` — the fetch model required for editing.
To change any property of an entity, it must be fetched with this fetch model.
It includes all properties accessed in validators and definers.
The corresponding DAO class should use `FETCH_PROVIDER` to implement `createFetchProvider()`.

**Why `FETCH_PROVIDER` matters over `fetchAll*`.**
A companion's `FETCH_PROVIDER` / `FETCH_MODEL` enumerates exactly the properties — including the nested paths — that the DAO's save-time logic, validators, and definers touch.
Retrieving with a narrower fetch (e.g., `findByKey` without an explicit fetch) or with a flat `fetchAll*` / `fetchAllInclCalc*` (which does not follow dot-notation into nested references) leaves deeper properties unfetched; any later access on the save path raises `StrictProxyException`.
The rule applies everywhere an entity is loaded for mutation: tests, DAO code, producers.

**`ISaveWithFetch<T>`.**
Prefer `ISaveWithFetch<T>` on companion interfaces.
The DAO then overrides the two-parameter `save(entity, maybeFetch)` instead of the one-parameter `save(entity)`.

**Two-parameter `save()`:** `save(entity, Optional<fetch<T>>)` returns `Either<Long, T>`.
- `Optional.empty()` — entity is **not** refetched after persistence; returns `Either.left(id)` with just the ID.
  Use when the caller doesn't need the saved entity back.
- `Optional.of(fetchModel)` — entity is refetched with the provided fetch model; returns `Either.right(entity)`.
  Use when the caller needs the saved entity with specific properties populated.
```java
// No refetch — just persist and get the ID
final Either<Long, WorkOrder> result = super.save(wo, Optional.empty());
final Long savedId = result.left;

// Refetch with a custom fetch model
final Either<Long, WorkOrder> result = super.save(wo, Optional.of(customFetchModel));
final WorkOrder saved = result.right;
```

### Why the refetch after save exists

The refetch refreshes the whole fetched subtree, not just the saved entity.
Saving an entity changes the persisted state, and therefore the `version`, of *other* entities in the same transaction.
`refCount` is incremented or decremented on every referenced activatable, and deactivating an entity recursively saves its `@DeactivatableDependencies`.
The caller's in-memory graph is therefore stale in exactly the places the save itself touched.

Returning that graph unchanged would hand back related entities carrying superseded versions, and saving any one of them next would fail with `EntityWasUpdatedOrDeletedConcurrently` — against a change the caller had just caused themselves.
The refetch re-reads the entire subtree defined by the fetch model, so every relationship comes back at its current version and the returned graph is safe to save again.
Its scope is self-limiting for the same reason: the reconstructed model mirrors what the caller had fetched, so an association never fetched is neither refreshed nor returned.

**Consequence for `Optional.empty()` and `quickSave`.**
Skipping the refetch is a performance choice that gives up version freshness.
The instance passed in to `save` is *not* updated with the new version either, which is why `save` is documented as: "New or already persisted entity instances should not be reused after successful saving."
After a save without a refetch, treat both the passed-in entity and anything reachable from it as stale — re-read before mutating any of it again.

## Transaction Isolation for Batch Operations

For batch operations where each item must succeed or fail independently (e.g., generating PMs for multiple assets), use the wrapper + non-nested session pattern:

```java
/// Wrapper method — handles exceptions and returns Result for user feedback.
/// Does NOT have @SessionRequired, so it runs outside the caller's transaction.
@Override
public Result generateSinglePm(final PmXref pmXref) {
    try {
        return generateSinglePmInNonNestedSession(pmXref);
    } catch (final Exception ex) {
        return Result.failure(ex);
    }
}

/// Actual implementation — runs in its own transaction.
/// allowNestedScope = false ensures a separate transaction that rolls back independently on failure.
@SessionRequired(allowNestedScope = false)
protected IPm generateSinglePmInNonNestedSession(final PmXref pmXref) {
    // ... business logic that may throw
    return generatedPm;
}
```

**Why this matters:** Without `allowNestedScope = false`, the inner method would join the caller's transaction, and any exception would roll back the entire batch.
The wrapper catches exceptions so that failures for individual items don't prevent processing of remaining items.

## Canonical `batchDelete` Pattern

Custom deletion logic goes in `batchDelete(Collection<Long>)`.
The `batchDelete(List<T>)` overload calls `defaultBatchDelete(entities)`, which delegates to the ID-based overload — so custom logic runs for both paths.
Use `Result.ifFailure(Result::throwRuntime)` to throw on validation failure:
```java
@Override @SessionRequired @Authorise(Entity_CanDelete_Token.class)
public int batchDelete(final Collection<Long> entitiesIds) {
    validateSomething(entitiesIds).ifFailure(Result::throwRuntime);
    return defaultBatchDelete(entitiesIds);
}
```

Only override `batchDelete(Collection<Long>)` — skip `batchDelete(List<T>)`.
The generic delete action in Entity Centres invokes the `Collection<Long>` overload, and having both overrides tends to confuse developers without adding behaviour.

The original intent for `batchDelete(List<T>)` was a marginal convenience in cases where a list of entities is present.
This method will likely be deprecated.
If you must override it, simply invoke `defaultBatchDelete(entities)` as per the example below:
```java
@Override @SessionRequired @Authorise(Entity_CanDelete_Token.class)
public int batchDelete(final List<Entity> entities) {
    return defaultBatchDelete(entities); // delegates to batchDelete(Collection<Long>)
}
```

## MetaProperty System

Access via `entity.getProperty(Entity_.propName())`.
Key methods:

| Method | Purpose |
|--------|---------|
| `isDirty()` | Modified since last save |
| `isValid()` / `validationResult()` | Validation state |
| `setDomainValidationResult(result)` | Set result from definer/DAO |
| `isEditable()` / `setEditable(boolean)` | Control editability |
| `isRequired()` / `setRequired(boolean)` | Control requiredness; failure surfaces as the default "Required" message |
| `setRequired(boolean, String)` | As above, but with a custom failure message; the message is meaningful only when `required` is `true` |
| `getValue()` / `getOriginalValue()` / `getPrevValue()` | Value tracking |
| `isChangedFromOriginal()` | Changed since entity retrieval |

When a definer toggles requiredness based on the state of another property, prefer the 2-arg `setRequired` overload with a contextual message (e.g., `"Shift Finish is required when Shift Start is assigned."`) over the default `"Required"` string — it tells the user *why* the field is required, not just *that* it is.
Property-level requiredness is also generally preferable to an entity-level `validate()` override for both-or-neither / mutual-presence invariants, since the failure surfaces next to the missing field rather than as a top-level entity error.

## Calculated Properties — Subquery Patterns

For basic `@Calculated` syntax and `ExpressionModel` usage, see `quick-reference.md` in this directory.

```java
// Subquery returning an entity — use modelAsEntity()
protected static final ExpressionModel location_ = expr().model(
    select(LocationTimeline.class).where()
        .prop(LocationTimeline_.capable().vehicle()).eq().extProp(Vehicle_.id())
        // ...
        .yield().prop(LocationTimeline_.location()).modelAsEntity(Location.class)).model();

// Subquery returning a scalar — use modelAsPrimitive()
protected static final ExpressionModel numberOfTasks_ = expr()
    .ifNull().model(select(PmTask.class).where()
            .prop(PmTask_.pmRoutine()).eq().extProp(PmRoutine_.id()).and()
            .prop(PmTask_.active()).eq().val(true)
            .yield().countAll()
            .modelAsPrimitive())
    .then().val(0).model();

// Simple dereferencing
protected static final ExpressionModel assetClass_ = expr().prop(Vehicle_.vehicleClass().assetClass()).model();

// Inline (trivial cases only)
@Calculated("price.amount + purchasePrice.amount")
private BigDecimal calc0;
```

**Scale of literal defaults must match `@IsProperty(scale = ...)`.**
For `BigDecimal` properties, the literal value supplied to `then().val(...)` (and to any other place a literal default is needed — DAO defaults, test factories, assertions) must have the same scale as the property's declared `@IsProperty(scale = N)`.
`BigDecimal.equals` compares scale as well as numeric value, so a default of `BigDecimal.ZERO` (scale 0) for a column declared `@IsProperty(precision = 18, scale = 2)` round-trips from the DB as `0.00` and fails `assertEquals(BigDecimal.ZERO, ...)` despite the values being numerically equal.

Define a scale-matching constant on the entity and use it on both sides — the EQL default and any consumer (test assertions, downstream calculations):

```java
@IsProperty(precision = 18, scale = 2)
@Readonly
@Calculated
private BigDecimal totalPaidHoursPerCycle;

public static final BigDecimal ZERO_POINT_ZERO_ZERO = new BigDecimal("0.00");

protected static final ExpressionModel totalPaidHoursPerCycle_ = expr()
        .ifNull().model(select(...).yield().sumOf().prop(...).modelAsPrimitive())
        .then().val(ZERO_POINT_ZERO_ZERO)
        .model();
```

**SQL expansion:** When a `@Calculated` property is used in aggregations (e.g., `sumOf().prop(cost)` where `cost = hours * rate`), EQL expands it to the underlying expression in SQL (e.g., `SUM(hours * rate)`).
The calculated property has no physical column — database covering indexes must include the expression's operand columns, not the calculated property itself.

## Synthetic / Report Entities

Non-persistent entities synthesised from queries over other entities.
Define a `protected static final EntityResultQueryModel<T> model_` field that provides the query.

```java
@DomainEntity
@WithMetaModel
@CompanionObject(WholeLifeCostCo.class)
public class WholeLifeCost extends AbstractEntity<String> {
    protected static final EntityResultQueryModel<WholeLifeCost> model_ = select(WorkOrderCost.class)
        .where().prop(WorkOrderCost_.workOrder().status()).ne().val(CANCELLED)
        .groupBy().prop(WorkOrderCost_.workOrder().asset())
        .yield().prop(WorkOrderCost_.workOrder().asset()).as(WholeLifeCost_.asset())
        .yield().sumOf().prop(WorkOrderCost_.actualTotal()).as(WholeLifeCost_.totalCost())
        .modelAsEntity(WholeLifeCost.class);

    @IsProperty @CritOnly(RANGE)
    private Date dateRangeCrit;

    @IsProperty @Readonly @Calculated
    private Money totalCost;
    // ...
}
```

Key characteristics:
- Annotated with `@DomainEntity` (for domain registration) and often `@WithMetaModel` (for metamodel generation)
- The `model_` field defines the base query; the platform applies criteria and fetch models on top
- Commonly use `@CritOnly` properties for filtering and `@Calculated` properties for derived values
- Not annotated with `@MapEntityTo` (not directly persisted)

**Wrapping a persistent entity as a synthetic `Re*`.**
A common use of synthetic entities is to host crit-only filters that would otherwise pollute a persistent entity.
The wrapper typically inherits from the persistent entity and yields over it (`select(PersistentEntity.class).yieldAll().modelAsEntity(ReEntity.class)`), then adds `@CritOnly` properties with the declarative stem pattern (see *Declarative correlated filters* above).
This is the preferred remedy when a persistent entity otherwise carries `@CritOnly` properties — **except** for generative entities, which have their own pattern (see below).

## Synthetic Grouping Property Entities

A **synthetic grouping property entity** is a non-persistent entity that presents a fixed, enum-backed set of options — typically grouping dimensions or distribution modes — for use as `@CritOnly(SINGLE)` selectors on report centres.

A plain Java `enum` cannot fill this role: `@CritOnly` autocompleters require an `AbstractEntity` subtype, and `EntityExistsValidator` validates references by running EQL queries against the property type.
The grouping property pattern wraps the enum in a non-persistent entity whose `models_` field synthesises one constant-yield query per enum value, so both the autocompleter and the validator have something to talk to while the enum remains the single source of truth.

### Anatomy

```java
@KeyType(String.class)
@KeyTitle("Grouping Property")
@SupportsEntityExistsValidation
@EntityTitle("Report Grouping Property")
@CompanionObject(MyGroupingPropertyCo.class)
public class MyGroupingProperty extends AbstractEntity<String> {

    protected static final List<EntityResultQueryModel<MyGroupingProperty>> models_ = models();

    public enum GroupingProperty {
        OPTION_A(1L, "Option A"),
        OPTION_B(2L, "Option B");

        public final long id;
        public final String key;

        GroupingProperty(final long id, final String key) {
            this.id = id;
            this.key = key;
        }

        public MyGroupingProperty asEntity() {
            final MyGroupingProperty v = new MyGroupingProperty();
            v.setId(id);
            v.setKey(key);
            return v;
        }

        public static GroupingProperty fromValue(final MyGroupingProperty property) {
            return findByKey(property.getKey())
                    .orElseThrow(() -> new MyModuleException("Value [%s] is not supported.".formatted(property.getKey())));
        }

        public static Optional<GroupingProperty> findByKey(final String key) {
            return Arrays.stream(values()).filter(v -> v.key.equals(key)).findFirst();
        }
    }

    @Override
    public Long getId() {
        return GroupingProperty.fromValue(this).id;
    }

    private static List<EntityResultQueryModel<MyGroupingProperty>> models() {
        return Stream.of(GroupingProperty.values())
                .map(gp -> select().yield().val(gp.id).as(ID).yield().val(gp.key).as(KEY).modelAsEntity(MyGroupingProperty.class))
                .toList();
    }
}
```

The non-obvious points:
- **No `@DomainEntity` or `@WithMetaModel`.** Nothing on the entity is worth `prop()`-ing into — the enum is the API.
- **`getId()` is overridden** to derive the id from the enum so it always matches `models_` regardless of how the instance was constructed.
- **`asEntity()` exists for the value matcher**, which materialises every option as a detached entity instance.
- **`fromValue()` throws an application-specific exception** (e.g. `AnalysesModuleException`) when the key is unknown — substitute a real type from your domain.

### Driving query construction (metadata-driven extension)

When the grouping property must do more than be a label — selecting which property a report groups by, or which criterion to apply — extend the same enum with metadata fields naming the relevant property paths.
A typical set is three paths: the `@CritOnly` *criterion* on the report entity, the *group key*, and the *group description*.
A generator or query enhancer reads them at runtime to build the EQL.

The diff against the *Anatomy* example is confined to the enum: three new fields, three new constructor parameters typed `CharSequence`, and updated value declarations that pass the metadata paths (or `null` for options handled by a separate code branch, such as date-truncated time buckets).

```java
public enum GroupingProperty {
    OPTION_A(1L, "Option A",
             MyReport_.optionACrit(),  MySource_.target().key(),    MySource_.target().desc()),
    OPTION_B(2L, "Option B",
             MyReport_.optionBCrit(),  MySource_.workshop().key(),  MySource_.workshop().desc()),
    DAY  (3L, "Day",   null, null, null),  // time-bucket options are computed via date truncation
    MONTH(4L, "Month", null, null, null);  // and read by a separate code branch

    public final long id;
    public final String key;
    public final String groupCrit, groupKey, groupDesc;

    GroupingProperty(final long id, final String key,
                     final CharSequence groupCrit, final CharSequence groupKey, final CharSequence groupDesc) {
        this.id = id;
        this.key = key;
        this.groupCrit = groupCrit == null ? null : groupCrit.toString();
        this.groupKey  = groupKey  == null ? null : groupKey.toString();
        this.groupDesc = groupDesc == null ? null : groupDesc.toString();
    }
    // asEntity(), fromValue(), findByKey() — unchanged.
}
```

The constructor accepts `CharSequence` so callers can pass either a metamodel reference (`Entity_.foo().bar().key()`) or a plain `String`; the field is stored as `String` because downstream EQL builders consume property paths as strings.

### Companion, DAO, and value matcher

A vanilla `IEntityDao<T>` companion and `CommonEntityDao<T>` DAO are sufficient — no overrides.
`EntityExistsValidator` runs the standard EQL query for the entity type, and for a synthetic with `models_` that yields exactly the valid `(id, key)` rows.

The value matcher ignores the search string and returns every option:

```java
public class MyGroupingPropertyMatcher extends AbstractSearchEntityByKeyWithCentreContext<MyGroupingProperty> {
    private static final List<MyGroupingProperty> options =
            Stream.of(GroupingProperty.values()).map(GroupingProperty::asEntity).toList();

    public MyGroupingPropertyMatcher() { super(null); }

    @Override
    public List<MyGroupingProperty> findMatches(final String searchString) { return options; }

    @Override
    public List<MyGroupingProperty> findMatchesWithModel(final String searchString, final int dataPage) {
        return findMatches(searchString);
    }
}
```

### Integration with report entities

The grouping property is hosted as a `@CritOnly(SINGLE)` field on a report or generative entity, and the matcher is wired up on the criterion builder:

```java
@IsProperty @CritOnly(SINGLE)
@Title("Group By")
private MyGroupingProperty groupingProperty;
```

```java
.addCrit(MyReport_.groupingProperty()).asSingle().autocompleter(MyGroupingProperty.class)
    .withMatcher(MyGroupingPropertyMatcher.class)
```

### Comparison with other synthetic entity shapes

Both the regular synthetic / report shape and the grouping property shape are synthetic entities; either may use `model_` (single query) or `models_` (list of queries).
The distinguishing line is *what kind of data they present*, not the field shape:

| | Synthetic / report | Synthetic grouping property |
|---|---|---|
| Source of rows | Computed from existing tables | Hard-coded enum values, one constant-yield query per option |
| Class-level annotations | `@DomainEntity` (+ optionally `@WithMetaModel`) | `@SupportsEntityExistsValidation`; no `@DomainEntity` |
| Typical use | Report data, `Re*` and `Syn*` wrappers | `@CritOnly(SINGLE)` selectors |

Grouping property entities pair naturally with **generative entities** below — the latter typically host them as `@CritOnly(SINGLE)` selection criteria that drive the data generator.

## Fixed Entity Instances

The **fixed entity instances** pattern protects a subset of records in an otherwise user-maintained reference (lookup) entity.
The table supports full CRUD through its Entity Centre and Master, but a few specific records are referenced by key from business logic, so they must not be renamed or deleted — and their descriptions must not silently drift.
The protected records are declared as an inner `enum` (named `Fixed`), which is the single source of truth for their keys.

The enum **identifies** fixed records; it does not create them.
The records themselves are inserted by the usual means — a data-migration retriever, a release script, or test data population.
Each fixed record's key must equal the key value its enum member declares. 
This is the value that the conventional enum method `matches` compares against. 
It could be the enum member's name or one of its fields (e.g., `HIGH_PRIORITY("High Priority")`
carries the key `"High Priority"`.).
Unlike a *synthetic grouping property entity*, which synthesises its records from the enum at query time, a fixed-instance entity is an ordinary persistent entity whose records live in the database; the enum merely flags which of them are protected.

The code blocks below are reproduced verbatim from a representative implementation; the pattern itself is independent of any particular entity.

### The `Fixed` enum — conventional methods

```java
public enum Fixed {
    NONE("NONE", "No Meter");

    public final String unit;
    public final String desc;

    Fixed(final String unit, final String desc) {
        this.unit = unit;
        this.desc = desc;
    }

    public boolean matches(final String unit) {
        return this.unit.equalsIgnoreCase(unit);
    }

    public boolean matches(final MeasurementUnit unit) {
        return unit != null && matches(unit.getUnit());
    }

    public static Fixed fromValue(final MeasurementUnit unit) {
        return unit != null ? fromValue(unit.getUnit()) : null;
    }

    public static Fixed fromValue(final String unit) {
        for (final var fixed : Fixed.values()) {
            if (fixed.matches(unit)) {
                return fixed;
            }
        }
        return null;
    }

    public static boolean isOneOf(final MeasurementUnit unit) {
        return fromValue(unit) != null;
    }

    public static boolean isOneOf(final String unit) {
        return fromValue(unit) != null;
    }
}
```

The contract every `Fixed` enum provides:
- A field per key-defining property — at minimum the natural key (`unit`), usually the description too.
- `matches(String)` — case-insensitive comparison against the key.
  The `String` overload is the primitive; the entity overload is a null-safe convenience.
- `fromValue(...)` — resolve the enum constant from a key or entity, returning `null` when none matches (paired `String` and entity overloads).
- `isOneOf(...)` — membership test built on `fromValue`.

Business logic consumes these directly — e.g. `Fixed.NONE.matches(unit)` to special-case a particular record, or `Fixed.isOneOf(unit)` to ask "is this a protected record?".

### Validation of key and desc

A single validator guards both the key and the description, attached to each via `@BeforeChange(@Handler(...))`:

```java
@IsProperty
@MapTo
@CompositeKeyMember(1)
@BeforeChange(@Handler(MeasurementUnitKeyAndDescValidator.class))
private String unit;

@IsProperty
@MapTo
@BeforeChange(@Handler(MeasurementUnitKeyAndDescValidator.class))
private String desc;
```

```java
public class MeasurementUnitKeyAndDescValidator implements IBeforeChangeEventHandler<String> {

    public static final String 
        ERR_FIXED_MEASUREMENT_UNIT = MeasurementUnit.ENTITY_TITLE + " [%s] is used in the business logic and cannot be modified.",
        WARN_FIXED_MEASUREMENT_UNIT = MeasurementUnit.ENTITY_TITLE + " [%s] is used in the business logic — please make sure that overall meaning remains the same if the description is changed.";

    @Override
    public Result handle(final MetaProperty<String> property, final String newValue, final Set<Annotation> mutatorAnnotations) {
        final MeasurementUnit unit = property.getEntity();
        if (unit.isPersisted() && Fixed.isOneOf(unit)) {
            if (property.getName().contentEquals(MeasurementUnit_.unit()) && fromValue(unit) != fromValue(newValue)) {
                return failuref(ERR_FIXED_MEASUREMENT_UNIT, unit.getUnit());
            } 
            else if (property.getName().contentEquals(MeasurementUnit_.desc()) && !EntityUtils.equalsEx(property.getValue(), newValue)) {
                return warningf(WARN_FIXED_MEASUREMENT_UNIT, unit.getUnit());
            }
        }
        return successful();
    }

}
```

The rules encoded here:
- **Guard on `isPersisted() && Fixed.isOneOf(entity)`.**
  Restrictions apply only to a persisted record that *is* one of the fixed instances.
  New entities are unrestricted — which is what lets migration/population create the fixed records in the first place — and non-fixed records are never touched.
- **Key change is a hard failure.**
  Renaming a fixed record to a different identity (`fromValue(current) != fromValue(newValue)`) returns `failuref(...)`, blocking the assignment.
  Comparing fixed *identities* rather than raw strings means a case-only or no-op re-set of the same key is allowed.
- **Description change is a warning, not a failure.**
  A genuine description change produces a warning — the edit is permitted but the user is warned that the record carries business meaning.

**Deactivation (activatable reference entities).**
When the entity extends `ActivatableAbstractEntity`, protect the `active` flag too: add a separate validator on `active` that *warns* when a fixed record is deactivated, chained after `ActivePropertyValidator`.

### Rendering in the Entity Centre

Fixed records are rendered italic and in the "required" colour so users can distinguish protected records from their own.
Implement an `IRenderingCustomiser` whose `getCustomRenderingFor` returns value styles for the key column (keyed by `""`, which stands for "this") when the entity is a fixed record, and register it on the centre via `.setRenderingCustomiser(...)`.

```java
private static class MeasurementUnitRenderingCustomiser implements IRenderingCustomiser<Map<String, Object>> {

    @Override
    public Optional<Map<String, Object>> getCustomRenderingFor(final AbstractEntity<?> entity) {
        return RenderingCustomiserUtils.getCustomRenderingForFixedValue((MeasurementUnit) entity, MeasurementUnit.Fixed::isOneOf);
    }

}
```

The customiser delegates to a small shared helper that holds the two non-obvious details — the italic + required-colour styling, and a workaround for a platform bug that unwraps an empty `Optional` (so it returns an empty map, never `Optional.empty()`):

```java
public static <T extends AbstractEntity<?>> Optional<Map<String, Object>> getCustomRenderingForFixedValue(final T entity, final Predicate<T> isFixed) {
    if (isFixed.test(entity)) {
        final Map<String, String> valueStyles = new HashMap<>();
        valueStyles.put("font-style", "italic");
        valueStyles.put("color", REQUIRED_PROPERTY_COLOUR);

        final Map<String, Map<String, String>> keyStyles = new HashMap<>();
        keyStyles.put("valueStyles", valueStyles);

        final Map<String, Object> styles = mapOf(t2("" /* stands for "this" */, keyStyles));

        return Optional.of(styles);
    }

    return Optional.of(Map.of());
}
```

Pass the membership predicate as a method reference (`Fixed::isOneOf`); `REQUIRED_PROPERTY_COLOUR` is `#03A9F4`.

### Deletion rules

Block deletion of fixed records in the DAO by overriding `batchDelete(Collection<Long>)` (see *Canonical `batchDelete` Pattern*):

```java
public static final String ERR_FIXED_UNIT_CANNOT_BE_DELETED = MeasurementUnit.ENTITY_TITLE + " [%s] is used in the business logic and cannot be deleted.";

@Override
@SessionRequired
@Authorise(MeasurementUnit_CanDelete_Token.class)
public int batchDelete(final Collection<Long> entitiesIds) {
    validateDeletion(entitiesIds).ifFailure(Result::throwRuntime);

    return defaultBatchDelete(entitiesIds);
}

private Result validateDeletion(final Collection<Long> entitiesIds) {
    final var query = select(MeasurementUnit.class).where()
            .prop(MeasurementUnit_.id()).in().values(entitiesIds)
            .and().prop(MeasurementUnit_.unit()).in().values(Arrays.stream(MeasurementUnit.Fixed.values()).map(it -> it.unit).toList())
            .model();
    final var maybeUnit = first(co(MeasurementUnit.class).getFirstEntities(from(query).model(), 1));
    if (maybeUnit.isPresent()) {
        return failuref(ERR_FIXED_UNIT_CANNOT_BE_DELETED, maybeUnit.get());
    }

    return successful();
}
```

- The check is a single DB query intersecting the requested IDs with the set of fixed keys (`Fixed.values()` mapped to keys), asking for at most one hit (`getFirstEntities(..., 1)`).
  This avoids loading every requested entity and short-circuits on the first protected record.
- This key comparison runs in the database, so its case sensitivity follows the column's collation — unlike method `matches`, which may be case-insensitive via `equalsIgnoreCase`. Store fixed keys in their canonical case so the two sites cannot diverge.
- Only override the `Collection<Long>` overload; leave `batchDelete(List<T>)` delegating to `defaultBatchDelete`.

## Generative Entities

A **generative entity** is a persistent entity whose rows are computed ad hoc at Entity Centre `run` phase rather than maintained by normal CRUD.
The user enters selection criteria; when the centre is run, a data generator clears any previously generated rows for the current user, computes new ones from the criteria, persists them, and the centre then queries the persistent table as usual.

**Typical use cases** (from `IGenerator`'s javadoc):
- Analysis / reporting where the data must be derived on demand from user-supplied parameters (date ranges, grouping choices, filters).
- "Wizard" flows where a later step operates over data computed from earlier selection criteria.

### Anatomy

**Entity side.** A generative entity is persistent, implements `WithCreatedByUser<T>`, and mixes two kinds of fields: `@MapTo` fields holding the *shape of the generated data*, and `@CritOnly` fields holding the *generation parameters*.
The composite key conventionally places `createdBy` as the first member so rows are naturally scoped per user.

```java
import ua.com.fielden.platform.data.generator.WithCreatedByUser;

@EntityTitle("Reliability Analysis")
@KeyType(DynamicEntityKey.class)
@CompanionObject(IReReliability.class)
@MapEntityTo
public class ReReliability extends AbstractPersistentEntity<DynamicEntityKey>
                           implements WithCreatedByUser<ReReliability> {

    // Composite key member 1: the user for whom the rows were generated.
    @IsProperty(assignBeforeSave = true)
    @MapTo
    @CompositeKeyMember(1)
    @SkipEntityExistsValidation    // assigned by the platform at save time
    private User createdBy;

    @IsProperty @MapTo @CompositeKeyMember(2)
    private String group;

    // ... more @MapTo fields describing the generated-data shape:
    // MTBF, MTTR, MDT, waCount, etc.

    // Selection-criteria fields — drive generation, never persisted.
    @IsProperty @CritOnly(SINGLE) @DateOnly
    private Date dateFrom;

    @IsProperty @CritOnly(MULTI)
    private Service serviceCrit;
    // ...
}
```

**Marker interface.** `WithCreatedByUser<T>` (in `ua.com.fielden.platform.data.generator`) is a minimal type-safety marker declaring a `User getCreatedBy()` contract.
Implementing it signals to the platform that the entity's rows are per-user and that a `createdBy:User` property exists for scoping.

**Generator side.** The generator implements `IGenerator<T extends AbstractEntity<?> & WithCreatedByUser<T>>`.
**Important:** the `IGenerator<T>` contract is almost always inherited via the companion interface, not declared on the DAO class directly:

```java
public interface IReReliability extends IEntityDao<ReReliability>, IGenerator<ReReliability> {}

@EntityType(ReReliability.class)
public class ReReliabilityDao extends CommonEntityDao<ReReliability> implements IReReliability {

    @Override @SessionRequired
    public Result gen(final Class<ReReliability> type, final Map<String, Optional<?>> params) {
        // 1. Remove any previously generated rows for the current user.
        // 2. Read selection-criteria values from params.
        // 3. Compute the analysis and persist new rows.
        return successful("Generated.");
    }
}
```

The generator is responsible for both **clearing** this user's previously generated rows and **writing** fresh ones.
`@SessionRequired` is expected (per the javadoc of `IGenerator`) so clear + insert happen in a single transaction.

**Centre side.** The Entity Centre config registers the generator via `.withGenerator(entityTypeToBeGenerated, generatorType)` on the criteria-layout stage (see `ILayoutConfigWithResultsetSupport.withGenerator`):

```java
EntityCentreBuilder.centreFor(ReReliability.class)
    .addCrit(ReReliability_.dateFrom()).asSingle().date().also()
    .addCrit(ReReliability_.serviceCrit()).asMulti().autocompleter(Service.class)
    // ... more criteria ...
    .setLayoutFor(Device.DESKTOP, ...)
    .withGenerator(ReReliability.class, ReReliabilityDao.class)   // wire the generator
    // ... result set definition ...
    .build();
```

### Runtime flow

1. User populates selection criteria on the centre and clicks *Run*.
2. The centre's `run` phase locates the registered `IGenerator` (resolved from the Guice injector via the generator class passed to `.withGenerator`) and invokes `gen(Class, params)`.
   `params` is a `Map<String, Optional<?>>` whose keys follow the `<entityTypeCamelCase>_<criteriaPropertyName>` convention (e.g., `leaveRequest_payrollCodeCrit`), and whose values are the criteria values wrapped in `Optional`.
3. The generator clears any previously generated rows for the current user, computes the analysis from the criteria, and persists new rows to the entity's table.
4. The centre then queries the persistent table as for any other entity.
   Rows are automatically filtered to the current user because `createdBy` is a composite-key member and the centre's query includes the standard per-user restriction.

**Forced regeneration.** `IGenerator.shouldForceRegeneration(params)` returns `true` when the params map contains the key `IGenerator.FORCE_REGENERATION_KEY` (`"@@forceRegeneration"`).
Use this when the generator should regenerate even if it would otherwise consider the data up-to-date.

### `@CritOnly` on generative entities is legitimate

Generative entities are the **sole exemption** from the "no `@CritOnly` on persistent entities" anti-pattern.
Their `@CritOnly` fields carry user-entered parameters that flow from the centre to the generator and are discarded — they are not `@MapTo` and never touch the schema.
The class deliberately co-locates the *shape of the generated data* (the `@MapTo` fields) and the *parameters that drive generation* (the `@CritOnly` fields) because both are facets of the same analysis.

When auditing a codebase for the `@CritOnly`-on-persistent-entities anti-pattern, `implements WithCreatedByUser<T>` on the entity itself is a cheap and definitive marker for "exempt" — no need to trace companion-interface inheritance or DAO generator implementations.

### Relationship to synthetic / report entities

Generative entities and synthetic entities both present computed data via Entity Centres but differ structurally:

| | Synthetic / report | Generative |
|---|---|---|
| `@MapEntityTo` | No | Yes |
| `model_` / `models_` | Required (defines the base EQL query) | Not used — the centre queries the persistent table directly after `gen()` |
| Where the data comes from | An EQL query composed on the fly | Rows persisted by `IGenerator.gen(...)` during the centre's `run` phase |
| `@CritOnly` status | Normal rules apply (declarative stems etc.) | Legitimate as generation parameters |
| `WithCreatedByUser` | Not required | Required (enables per-user row scoping) |

Choose the synthetic pattern when the computation can be expressed purely as a query over existing tables.
Choose the generative pattern when the computation is too complex or iterative to express as EQL, or when it involves side effects that must be materialised before the centre queries.

## Audited Entities

Add `@Audited` to a persistent entity to enable automatic audit-record creation on save.
Use `@DisableAuditing` on individual fields to exclude them from auditing.

For the full auditing facility — generated types, versioning, runtime plumbing (`IAuditTypeFinder`, `ICompanionGenerator`), auditing modes, source generation (`GenAudit`), and Web UI integration — see `auditing/reference.md`.
