# Web UI — Quick Reference

## Standard Actions (preferred)

```java
StandardActions.NEW_ACTION.mkAction(Entity.class)
StandardActions.DELETE_ACTION.mkAction(Entity.class)
StandardActions.EDIT_ACTION.mkAction(Entity.class)
StandardActions.EXPORT_ACTION.mkAction(Entity.class)
CentreConfigActions.CUSTOMISE_COLUMNS_ACTION.mkAction()
Compound.openEdit(OpenAction.class, ENTITY_TITLE, "Edit Entity", dims)
Compound.openNew(OpenAction.class, "add-circle-outline", ENTITY_TITLE, "Add new Entity", dims)
```

## Criterion Types

- `.asMulti().autocompleter(EntityType.class)` / `.text()` / `.bool()` — multi-value
- `.asSingle().autocompleter(EntityType.class)` / `.text()` / `.integer()` / `.decimal()` / `.date()` / `.dateTime()` — single value (requires `@CritOnly(SINGLE)`)
- `.asRange().integer()` / `.decimal()` / `.date()` / `.dateTime()` / `.time()` — range

## Property Editor Types

`.asSinglelineText()`, `.asMultilineText()`, `.asRichText()`, `.asDslText(IDslSupport.class)`, `.asAutocompleter()`, `.asDateTimePicker()` / `.asDatePicker()` / `.asTimePicker()`, `.asDecimal()` / `.asSpinner()` / `.asMoney()`, `.asCheckbox()`, `.asColour()`, `.asHyperlink()`, `.asCollectionalRepresentor()` / `.asCollectionalEditor()`, `.asFile()`, `.asComponent(importPath)`

## DSL Text Editor

An editor for `String` properties that hold text in a domain-specific language, such as a formula, with completions, marking of problems while typing, and colours:

- `.addProp(Entity_.prop()).asDslText(FormulaSupport.class)`, then optionally `withHeight(px)` (makes it resizable) → `withMinHeight(px)` → `skipValidation()` → `withAction(…)`.
- `FormulaSupport implements IDslSupport<Entity>` (package `ua.com.fielden.platform.dsl`) provides the language: `analyse` returns problems and tokens, and `complete` returns completions; no client-side code is needed.
- Each such class needs a security token `FormulaSupport_CanExecute_Token`, granted together with the right to open the master; without it, the editor is an editor of plain text.
- The editor does not prevent saving a text with problems; to refuse it, declare `DslTextValidator` with the same class on the property, and `@Dependent` on the properties that the language support reads.
- For expressions in the Expression Language, extend `AbstractExpressionSupport`, which only needs the type of entities that expressions refer to.
- Example: `TgEntityWithDslText`, `TgExpressionSupport` and `TgEntityWithDslTextWebUiConfig`.

See `web-ui/reference.md` § *DSL Text Editor*.

## Master Components

Read-only web components in a simple master, bound to the fully-fledged entity:

- `.addProp(Entity_.prop()).asComponent(importPath)` — in place of an editor of the property.
- `.addComponent(importPath)` — bound to the entity rather than to a property, next to the editors.
- `importPath` resolves to `/resources/<importPath>.js`; the element name defaults to its last segment.
- Options, each optional, in this order: `withTitle` → `withDesc` → `withElementName` → `withHeight(px)` (makes it resizable) → `withMinHeight(px)` → `withAttr(name, value)` / `withPropAttr(name, prop)` → `skipBlockingWhenUnsaved()` → `refreshWhen(Condition.class)` → `withAction` / `withMultiAction` → `also()`.
- Blocked by default while the entity is an instance of a persistent type that is new or has unsaved changes.
- Each component takes a layout cell in the order of declaration, as an editor does; a `FLEXIBLE_ROW` lets it grow with the master.
- Platform components: `centre/tg-centre-component` (an embedded centre, attribute `mi-type`; its grid fills the component if the centre declares `fitToHeight()`) and `gis/tg-map-component` (base class `TgMapComponent` of maps; an application subclass returns its GIS component from `gisComponentClass`).
- `tg-centre-component` is the most universal: the alternative views of the centre (`addAlternativeView`, `makePreferred()`) present its data as a chart, a map or otherwise, so consider it before developing an application component.
- Application components: a Polymer element with the client-side contract of `TgMasterComponentBehavior` (`master/tg-master-component-behavior.js`), among the web resources of the application, such as `src/main/web/fielden/components/tg-gauge-component.js` for import path `components/tg-gauge-component`.
- A component implements `refresh()`, which takes place when the master retrieves or saves the entity, after a validation for which `refreshWhen` holds, and, for `asComponent` without `refreshWhen`, when the value of the property changes; it is called with `entity` in place and never while the component is blocked, and work for the master entity on the server takes `masterEntityContext()` as its context.
- A blocked component is refreshed once it is unblocked, which a save or a cancel does, so `refreshWhen` and the refresh on changes of the property take effect with `skipBlockingWhenUnsaved()` or for entity types that are not persistent.

See `web-ui/reference.md` § *Master Components*.

## Layouts

- Uniform N×M grid → `LayoutComposer.mkGridForMasterFitWidth(rows, cols)` / `mkGridForCentre(rows, cols)`.
- Per-row variable column count (still uniform cells) → `mkVarGridForCentre(numColsRow1, numColsRow2, ...)` / `mkVarGridForMasterFitWidth(...)`.
- Anything else — multiline editor needing a flexible-height row, skipped cells (`skip(CELL_LAYOUT)`), subheaders, mixed cell sizes — use `LayoutBuilder.cell(...)` directly.
  See `web-ui/reference.md` § *Layout — direct builder*.

## Master Actions

`MasterActions.SAVE` (ctrl+s), `MasterActions.REFRESH` (ctrl+x), `MasterActions.VALIDATE`, `MasterActions.EDIT`, `MasterActions.VIEW`, `MasterActions.DELETE`, `MasterActions.NEW`

## Centre Options

`.runAutomatically()`, `.hideCheckboxes()`, `.hideToolbar()`, `.setPageCapacity(n)`, `.retrieveAll()`, `.enforcePostSaveRefresh()`, `.hasEventSource(EventSourceClass.class)`, `.withMinAutoRefreshInterval(seconds)`

## Result Property Options

`.order(n).asc()/.desc()`, `.width(px)/.minWidth(px)`, `.withSummary(alias, eqlExpr, titleAndDesc)`, `.withAction(config)`, `.withWordWrap()`

## Dynamic Columns

`.addProps(Entity_.collection(), DynColumnBuilder.class, prepFn, context)` + `.setFetchProvider(...)` including collectional sub-properties.
Requires a one-to-many collectional property and an `IDynamicColumnBuilder` implementation.
See `web-ui/reference.md` § *Dynamic Columns*.

## Context Options

`.withCurrentEntity()`, `.withSelectedEntities()`, `.withSelectionCrit()`, `.withMasterEntity()`, `.withComputation((entity, context) -> value)`

`selectionCrit()` holds the last run for actions on the results view, and the criteria on screen for front actions, which may be invalid.
See `web-ui/reference.md` § *Action Configuration*.

## Master Kinds and Open Tokens

There are exactly two master kinds — **simple** (`SimpleMasterBuilder`) and **compound** (`CompoundMasterBuilder`):

- A **persistent entity** has exactly one master: simple **or** compound, never both.
- An **action entity** is always backed by a simple master (the form/dialog for the action's parameters).

> Nomenclature: TG's older "functional entity" term is being retired in favour of **action entity** — "functional" collides with the functional-programming meaning, whereas TG's action entities are intentionally side-effectful.
> The Java base classes (`AbstractFunctionalEntityWithCentreContext`, `AbstractFunctionalEntityForCompoundMenuItem`) keep their historical names; prose should use "action entity".

Each master kind / entity kind requires a specific `_CanOpen_Token` (or `_CanExecute_Token`) class on the classpath — registering an `EntityMaster<X>` alone is not enough.
The matrix for which token to declare per scenario:

| Scenario | Required token | Conventional package |
|---|---|---|
| Simple master, persistent entity | `<Entity>Master_CanOpen_Token` | `security/tokens/open_simple_master/` |
| Compound master, persistent entity | `Open<Entity>MasterAction_CanOpen_Token` | `security/tokens/open_compound_master/` |
| Simple master, action entity | `<Entity>_CanExecute_Token` | `security/tokens/functional/` (legacy package name) |

The enforcement mechanism differs by master kind — see *Master-open token enforcement* in `security/quick-reference.md`:

- **Simple master:** `EntityManipulationActionProducer` (the producer for `EntityEditAction` / `EntityNewAction`) probes the three names by convention via `TokenUtils.authoriseOpening`. Missing the token → runtime failure when the user attempts to open.
- **Compound master:** the application's `Open<Entity>MasterActionProducer` must explicitly annotate `provideDefaultValues` with `@Authorise(Open<Entity>MasterAction_CanOpen_Token.class)`. Missing the annotation → open is **silently unguarded**, even if the token class exists.

Each new master also needs a corresponding role-association row in the application's release SQL.

A compound master also requires a separate `<Entity>Master_Open<M>_MenuItem_CanAccess_Token` per compound-master menu item `M`, enforced by `@Authorise` on each menu-item DAO's `save()`.
The open token alone does not gate menu-item activation — see *Compound master menu item access* in `security/quick-reference.md`.

## Topic-Specific Gotcha

**Compound master fetch providers**: Menu item entities receive their key from the root entity's companion fetch provider, not their own.
Adding a fetch provider to the menu item's own companion has no effect.

**Master component data must be fetched with the master entity**: a component receives the entity of the master as is, so the property it represents, and properties bound with `withPropAttr`, including dot-notated ones such as `location.gisInfo`, must be in the fetch model of the master.
