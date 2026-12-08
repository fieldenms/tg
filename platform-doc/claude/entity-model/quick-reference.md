# Entity Model — Quick Reference

## Entity Hierarchy

| Base Class | Purpose |
|---|---|
| `AbstractEntity` | Root of all domain entities |
| `AbstractPersistentEntity` | Adds `createdBy`, `createdDate`, `createdTransactionGuid`, `lastUpdatedBy`, `lastUpdatedDate`, `lastUpdatedTransactionGuid` |
| `ActivatableAbstractEntity` | Adds `active` property with reference counting |
| `AbstractFunctionalEntityWithCentreContext` | Action entities (non-persistent); `save` "executes" the action |

Entities annotated with `@MapEntityTo` are persistent.

## Core Annotations

**Entity-level:** `@MapEntityTo`, `@KeyType`, `@CompanionObject`, `@EntityTitle(value, desc)`, `@DisplayDescription`, `@DescRequired`, `@DescTitle`, `@Subtitles`, `@DeactivatableDependencies`, `@DomainEntity`, `@WithMetaModel`, `@WithoutMetaModel`, `@SupportsEntityExistsValidation`, `@Audited`

**Property-level:** `@IsProperty`, `@MapTo`, `@Title`, `@Observable` (required on all setters), `@Calculated`, `@Required`, `@Final`, `@Readonly`, `@UpperCase`, `@DateOnly`, `@TimeOnly`, `@Dependent`, `@CompositeKeyMember(n)`, `@SkipEntityExistsValidation`, `@LeProperty`, `@GeProperty`, `@CritOnly`, `@DisableAuditing`, `@Invisible`

**`@IsProperty` parameters:** `(Long.class)` for collection element type, `(length = 8000)` for string length, `(assignBeforeSave = true)` for auto-assigned values.
`MaxLengthValidator` is implicit for `String` properties — do not declare it manually.

**`@Dependent` must use metamodel constants**, not string literals.

**`@CritOnly` on persistent entities is an anti-pattern** — use a synthetic `Re*` wrapper.
Exception: generative entities (implement `WithCreatedByUser<T>`).

**`@Invisible` keeps the value of a property on the server**: it is never serialised, a value supplied by a client is not applied, and the property is excluded from entity centres, the Web API (GraphQL) and the Domain Explorer.
The property is an ordinary one for the server-side logic.
`@Invisible(centreOnly = true)` only excludes a property from entity centres, the Web API and the Domain Explorer.
None of `key`, a composite key member and a union property of a union entity can be invisible (`EntityDefinitionException`).
See *Values That Stay on the Server* in `security/quick-reference.md`.

## Property Declaration

```java
@IsProperty @MapTo @Title("Description") @Readonly
private String someProperty;

@Observable
public MyEntity setSomeProperty(final String value) {
    this.someProperty = value;
    return this;
}
```

Property setter calls are intercepted; validators and definers fire synchronously per setter call (no `save()` needed):
- Validators: `@BeforeChange(@Handler(ValidatorClass.class))` — run **before** the setter; chain in declaration order; can prevent the assignment by returning `Result.failure()`.
  Validators do **not** run at DB load (load uses direct field writes that bypass `ObservableMutatorInterceptor`).
  Use a definer with `metaProp.setDomainValidationResult(...)` to surface a load-time message.
- Definers: `@AfterChange(DefinerClass.class)` — run **after** the setter; also execute at DB retrieval, but *not* per-property during the load itself — TG sets every field directly, then `DefinersExecutor` walks the graph and fires each definer with all sibling properties already populated (so cross-property reads from a definer at load time are safe; check `entity.isInitialising()` to distinguish load from user mutation).
- **No-op setters short-circuit both.** When the new value equals the current (`equalsEx`), `ObservableMutatorInterceptor` skips validation and the `@AfterChange` handler entirely. Tests that try to provoke a validator on the loaded value must set a different value first to clear, then re-set.
- **Chained reads in a definer:** prefer the dot-path idiom — `Reflector.isPropertyProxied(entity, MetaModel_.a().b().c())` to short-circuit when programmatic flows passed a thinly-fetched ref, then `entity.get(MetaModel_.a().b().c())` for a null-safe traversal that returns `null` on any missing link. See `entity-model/reference.md` § *Chained reads in definers*.

**Anti-pattern: definer as save-time hook.**
A definer is not a save-time hook — it fires per setter call and per loaded property.
If you want a value computed *once per save* (e.g., expensive aggregation over a date range, multi-property snapshot), compute it in the DAO's `save()` method just before `super.save(entity)`.
In many situations it is worth defining the destination property `@Readonly` so the master form doesn't expose it as editable.
Symptom of misuse: the computation runs many times during edit, sees inconsistent intermediate states, or you find yourself reaching for `isInitialising()` to suppress unwanted firings.

## Companion Objects

| Method | Returns | Use Case |
|---|---|---|
| `co(Type.class)` | `IEntityReader<T>` (uninstrumented) | Read-only queries, exports |
| `co$(Type.class)` | `IEntityDao<T>` (instrumented) | Full CRUD with change tracking |

**The companion of a persistent entity extends `ISaveWithFetch<T>`.**
Its DAO overrides the two-parameter `save(entity, maybeFetch)`, which is the only place for custom saving logic, and leaves the one-parameter `save(entity)` alone:
```java
public interface VehicleCo extends IEntityDao<Vehicle>, ISaveWithFetch<Vehicle> { ... }

// VehicleDao
@Override
@SessionRequired
public Either<Long, Vehicle> save(final Vehicle entity, final Optional<fetch<Vehicle>> maybeFetch) {
    return super.save(entity, maybeFetch);
}
```
Callers pass the fetch model of the instance they need back, or `Optional.empty()` when they need only the ID.
See `reference.md` § *Companion Object Pattern — Advanced*.

**Use `FETCH_PROVIDER` / `FETCH_MODEL` when retrieving for editing:**
```java
co$(Vehicle.class).findByKeyAndFetch(VehicleCo.FETCH_MODEL, key);
```
Narrower fetches are fine for read-only access but never for the write path.

**After `save`, use the returned instance — never the one you passed in.**
The refetch refreshes the entire fetched subtree so every relationship carries its current `version`; the passed-in entity is left holding the old one.
Reusing it, or anything reachable from it, risks `EntityWasUpdatedOrDeletedConcurrently` against a change your own save caused.
`save(entity, Optional.empty())` and `quickSave` skip the refetch and return only an ID — after either, re-read before mutating anything from that graph.
See `entity-model/reference.md` § *Why the refetch after save exists*.

## Calculated Properties

```java
@IsProperty @Readonly @Calculated
private BigDecimal totalCost;
protected static final ExpressionModel totalCost_ = expr().prop(X_.hours()).mult().prop(X_.rate()).model();
```

Used in aggregations, EQL expands the expression inline (e.g., `SUM(hours * rate)`).

**Calculated properties of an entity must not depend on each other cyclically**, whatever their types.
A cycle is a domain-definition error, and `DependentCalcPropsVerifier` rejects it at application startup with a message naming the entity and the offending cycle, e.g. `[i1 -> i2 -> i1]`.
A dependency is any reference an expression makes to another calculated property of the same entity, whether to its value or by navigating into it (`otherCalc.someProp`).

For `BigDecimal` calculated properties, any literal default (`then().val(...)`) — and any consumer literal such as a test assertion — must match the declared `@IsProperty(scale = N)`.
`BigDecimal.equals` is scale-sensitive, so `BigDecimal.ZERO` (scale 0) does not equal `0.00` (scale 2) returned from the DB.
See *Calculated Properties — Subquery Patterns* in `reference.md` for the recommended scale-matching constant pattern.

## Synthetic / Report Entities

Non-persistent entities with a `model_` query.
Annotated with `@DomainEntity` (+ often `@WithMetaModel`), not `@MapEntityTo`.

```java
protected static final EntityResultQueryModel<T> model_ = select(Source.class)
    .groupBy().prop(Source_.key())
    .yield().prop(Source_.key()).as(T_.key())
    .yield().sumOf().prop(Source_.amount()).as(T_.total())
    .modelAsEntity(T.class);
```

**Synthetic grouping property entities** — fixed-option selectors for report grouping/distribution.
Use `models_` (plural `List`), inner `enum`, `@SupportsEntityExistsValidation`.
See `entity-model/reference.md` § *Synthetic Grouping Property Entities*.

## Fixed Entity Instances

Protect specific records of a user-maintained *persistent* entity that business logic references by key.
An inner `enum Fixed` lists the protected keys and is the single source of truth; the rows are created by migration/population, not by the enum.
Four parts: (1) the `Fixed` enum with `matches` / `fromValue` / `isOneOf`; (2) a key+desc `@BeforeChange` validator — **fail** on key rename, **warn** on desc change, guarded by `isPersisted() && Fixed.isOneOf(entity)`; (3) an `IRenderingCustomiser` that italicises fixed rows; (4) a `batchDelete` override rejecting fixed rows.
See `entity-model/reference.md` § *Fixed Entity Instances*.

## Metamodel References

Always use metamodel references instead of string literals:
```java
.prop(Vehicle_.model())                              // Simple
.prop(PmXref_.asset().equipment().avgReading())      // Deep chain
```

Generated in `target/generated-sources/` by `MetaModelProcessor`.

## Topic-Specific Gotcha

**DeleteOperations patterns:**
Pessimistic locking with `UPGRADE` lock mode for activatable entities.
Deliberately catches only `PersistenceException` for referential integrity violations.
`case null, default -> null` in switch expressions is conventional TG shorthand.

**`@Dependent` revalidation: single-source cross-property validation; declare the dependency in the read direction.**
When two properties must stay consistent, implement the cross-property check once — whether it produces a failure or a warning (e.g. a warning that `waType` differs from the WO type implied by `projectLine.expenditureType`) — in the validator of the property whose validator reads the sibling, and declare that property in the sibling's `@Dependent` list.
Changing the sibling then revalidates the owning property with the new sibling value already applied, refreshing or clearing the single result; duplicating the check in both validators double-displays it.
For failures there is also the recovery direction: while the owning property is invalid, a change of the sibling re-attempts the last attempted value (`setValue(lastAttemptedValue, true)`), so the error clears automatically once the sibling change cures it.
This works for restored/persisted entities too: retrieval completes with `setOriginalValue` per property, which marks them `assigned`, so `MetaProperty.revalidate` genuinely re-runs the validators; web validation cycles apply touched properties via the enforced `setValue(value, true)`, running the full interceptor chain including dependent revalidation, and validation results serialise for all properties, not only touched ones.
The dependency direction must mirror the read direction: `B`'s validator reads `A` ⟹ `A` declares `@Dependent(B)`.
Do not add the reverse declaration for symmetry — revalidating the sibling re-fires its entry-oriented failure checks (e.g. a restricted-creation check) upon unrelated changes.
Mutual `@Dependent` (the `@LeProperty`/`@GeProperty` date-pair pattern) is for genuinely mutual constraints where each side carries its own validator.

**`@DateOnly` and `@TimeOnly` are semantic markers, not data transformations.**
Both apply to `java.util.Date` properties and signal the UI to render only the relevant portion.
The other portion of the underlying `Date` is **not** truncated or zeroed automatically — it is up to domain logic to handle it as appropriate.
A `@TimeOnly` property whose setter has been given a full `Date` retains both the date and time parts in storage; reading the value returns the full datetime.
Do not write date-composition or anchoring code (e.g. `entity.getDate()` + `entity.getTimeOnlyField()`) to "reconstruct" a datetime — the field already has it.
The reverse holds for `@DateOnly`: the time portion is preserved unless the upstream code zeroed it.
