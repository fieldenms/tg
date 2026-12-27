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

`.asSinglelineText()`, `.asMultilineText()`, `.asRichText()`, `.asAutocompleter()`, `.asDateTimePicker()` / `.asDatePicker()` / `.asTimePicker()`, `.asDecimal()` / `.asSpinner()` / `.asMoney()`, `.asCheckbox()`, `.asColour()`, `.asHyperlink()`, `.asCollectionalRepresentor()` / `.asCollectionalEditor()`, `.asFile()`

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

`.withSummary(...).showOnHome()` marks a summary for the Home card of the centre's menu item.
Without marks, the card shows the first three summaries; mark them where those do not represent the centre (see *Home cards* in `reference.md`).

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

## Main Menu

```java
configDesktopMainMenu()
    .addModule("Assets & Fleet").description("…").securityToken(AssetModuleToken.class)       // parent of the items' access tokens
        .icon(…).detailIcon(…).glyph("tg-glyphs:cube").bgColor(…).captionBgColor(…)              // the glyph is optional
        .menu()
            .addMenuItem("Asset").description("…").centre(assetCentre).done()
            .addMenuItem("Fleet").description("…").securityToken(FleetModuleToken.class)      // a group with a module token of its own
                .addMenuItem("Vehicle").description("…").centre(vehicleCentre).done()
            .done()
        .done()
    .done()
```

Each menu item gets a generated access token (e.g. `MiVehicle_MainMenuCanAccess_Token`), and the menu contains only the items whose tokens are granted to the user's roles.
The same token alone decides whether the role can run the centre; `CanRead` applies to centres outside the main menu and to the Web API.
`.securityToken(...)` is declared on modules and groups, never on items: it places the items' tokens in the Security Matrix.
When adding a menu item, grant its token to the relevant roles in the release SQL, otherwise nobody sees it.
See *Main menu item access* in `security/quick-reference.md`.

The order of menu entries, collapsed groups, favourites and the choice of navigation are settings of each user, stored by item type (`MiVehicle`), and by title for modules and groups.
`MenuProducer` serves them with the menu, and action entities (`MenuOrderSaveAction`, `MenuFavouriteAction` etc.) save them.
Applications can provide initial favourites with `UserFavouriteMenuItemCo.seedFavourites(user, itemTypes)`.
See *Menu settings of a user* in `reference.md`.

`.glyph(...)` names the single-colour icon of a module on the strip of the new navigation.
The platform icon set `tg-glyphs` has `cube`, `wrench`, `warehouse`, `checklist-clock`, `clipboard-wrench`, `people`, `documents`, `cog`, `person-clock` and `chart`; an icon of the application's own icon set works too.
A module without a glyph is shown with its illustration, and so is one with an unknown glyph, which is reported with a warning in the browser console.
See *Module icons and glyphs* in `reference.md`.

**New and classic navigation:** the new navigation (a strip of modules with hover and pinned panels, and Home with summaries of favourite centres) is the default, and *New navigation* in the user menu switches to the classic tiles and module drawer on all devices of the user.
On phones, and in windows up to 900 pixels wide, the strip and a panel are in a drawer, which the hamburger button or a swipe from the left side opens.
On iPhones, the hamburger button and the drawer are on the right, with a Back button on the left; on iPhones and iPads, swipes go back and forward, and do not open the drawer.
The classic navigation has buttons for favourites and recent items in the toolbars, and stars in the module drawer.
Recent also has the last 10 records that the user opened, such as a particular work order, of the persistent types that the application includes with `IWebUiBuilder.includeIntoRecentRecords(entityTypes)` (see *Recent records* in `reference.md`).
If it includes none, Recent has only menu items.
`IWebUiBuilder.withHomeBackground(image, colour, cssImage)` gives Home an image behind the greeting and a page colour, and CSS adjusts the placement of the image (see *Navigation* in `reference.md`).

| Key | New navigation | Classic navigation |
|---|---|---|
| F2 | Shows or hides the pinned panel, or the drawer | Opens the module drawer |
| F3, Ctrl+K, ⌘K | Palette: search of menu items, tile actions and recent records | The same |
| F10 | Home | Main menu |
| Esc | Closes the panel shown on hover, or the drawer | Closes the module drawer |

Client code gets the menu, favourites, and recent items and records from `tg-app-template.navigation`, and changes them by firing `tg-navigation-…` events, see *Navigation* in `reference.md`.

## Topic-Specific Gotcha

**Compound master fetch providers**: Menu item entities receive their key from the root entity's companion fetch provider, not their own.
Adding a fetch provider to the menu item's own companion has no effect.
