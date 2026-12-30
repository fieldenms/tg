# Web UI — Detailed Reference

For standard actions, criterion/editor types, and centre/master options, see `quick-reference.md` in this directory.

Web UI is built around three component types configured via fluent DSL builders.
All components must be registered with `IWebUiBuilder` (via `configApp()` in `IWebUiConfig`).

## Application Configuration Entry Point

```java
public class AppWebUiConfig extends AbstractWebUiConfig {
    @Override
    public void initConfiguration() {
        final IWebUiBuilder builder = configApp();
        VehicleWebUiConfig.register(injector, builder);
        configDesktopMainMenu()
            .addModule("Fleet").description("Fleet Management").icon("menu:fleet")
                .bgColor("#00D4AA").captionBgColor("#00AA88")
                .menu()
                    .addMenuItem("Vehicles").centre(vehicleCentre).done()
                .done()
            .done()
            .setLayoutFor(Device.DESKTOP, null, "[[], [], []]");
    }
}
```

## Entity Centre

Grid/listing component via `EntityCentreBuilder`:

```java
final var standardNewAction = StandardActions.NEW_ACTION.mkAction(PmTask.class);
final var standardDeleteAction = StandardActions.DELETE_ACTION.mkAction(PmTask.class);
final var standardEditAction = StandardActions.EDIT_ACTION.mkAction(PmTask.class);

final EntityCentreConfig<PmTask> ecc = EntityCentreBuilder.centreFor(PmTask.class)
    // Front and top toolbar actions
    .addFrontAction(standardNewAction)
    .addTopAction(standardNewAction).also()
    .addTopAction(standardDeleteAction).also()
    .addTopAction(CentreConfigActions.CUSTOMISE_COLUMNS_ACTION.mkAction()).also()
    .addTopAction(StandardActions.EXPORT_ACTION.mkAction(PmTask.class))
    // Selection criteria (using metamodel references)
    .addCrit(PmTask_.pmRoutine()).asMulti().autocompleter(PmRoutine.class).also()
    .addCrit(PmTask_.task()).asMulti().autocompleter(Task.class).also()
    .addCrit(PmTask_.active()).asMulti().bool()
    // Criteria layout
    .setLayoutFor(Device.DESKTOP, Optional.empty(), LayoutComposer.mkVarGridForCentre(2, 1))
    .withScrollingConfig(standardStandaloneScrollingConfig(0))
    // Result set properties (using metamodel references)
    .addProp(PmTask_.pmRoutine()).order(1).asc().minWidth(80)
        .withSummary("total_count_", "COUNT(SELF)",
            format("Count:Total number of matching %ss.", PmTask.ENTITY_TITLE))
        .withAction(standardEditAction).also()
    .addProp(PmTask_.task()).order(2).asc().minWidth(80).also()
    .addProp(PmTask_.task().desc()).minWidth(160).also()
    .addProp(PmTask_.active()).width(50)
    // Primary action (row click)
    .addPrimaryAction(standardEditAction)
    .build();

final EntityCentre<PmTask> centre = new EntityCentre<>(MiPmTask.class, ecc, injector);
builder.register(centre);
```

**Criterion types:**
- `.asMulti().autocompleter(EntityType.class)` / `.text()` / `.bool()` — multi-value
- `.asSingle().autocompleter(EntityType.class)` / `.text()` / `.integer()` / `.decimal()` / `.date()` / `.dateTime()` — single value (requires `@CritOnly(SINGLE)`)
- `.asRange().integer()` / `.decimal()` / `.date()` / `.dateTime()` / `.time()` — range

**Result property options:** `.order(n).asc()/.desc()`, `.width(px)/.minWidth(px)`, `.withSummary(alias, eqlExpr, titleAndDesc)`, `.withAction(config)`, `.withWordWrap()`

**Centre options:** `.runAutomatically()`, `.hideCheckboxes()`, `.hideToolbar()`, `.setPageCapacity(n)`, `.retrieveAll()`, `.enforcePostSaveRefresh()`, `.hasEventSource(EventSourceClass.class)`, `.withMinAutoRefreshInterval(seconds)`

## Entity Master

Form-based editing via `SimpleMasterBuilder`:

```java
final String layout = LayoutComposer.mkVarGridForMasterFitWidth(2, 1, 2, 1);
final IMaster<PmTask> masterConfig = new SimpleMasterBuilder<PmTask>()
    .forEntity(PmTask.class)
    // Property editors (using metamodel references)
    .addProp(PmTask_.pmRoutine()).asAutocompleter().also()
    .addProp(PmTask_.task()).asAutocompleter().also()
    .addProp(PmTask_.assetClass()).asAutocompleter()
        .withMatcher(PmTaskAssetClassMatcher.class).also()  // Custom value matcher
    .addProp(PmTask_.assetMake()).asAutocompleter().also()
    .addProp(PmTask_.active()).asCheckbox()
    // Standard actions
    .addAction(MasterActions.REFRESH).shortDesc("Cancel").longDesc("Cancel action")
    .addAction(MasterActions.SAVE)
    // Layouts
    .setActionBarLayoutFor(Device.DESKTOP, Optional.empty(), LayoutComposer.mkActionLayoutForMaster())
    .setLayoutFor(Device.DESKTOP, Optional.empty(), layout)
    .setLayoutFor(Device.TABLET, Optional.empty(), layout)
    .setLayoutFor(Device.MOBILE, Optional.empty(), layout)
    .withDimensions(mkDim(SIMPLE_ONE_COLUMN_MASTER_DIM_WIDTH, 540, Unit.PX))
    .done();

final EntityMaster<PmTask> master = new EntityMaster<>(
    PmTask.class, PmTaskProducer.class, masterConfig, injector);
builder.register(master);
```

**Property editor types:** `.asSinglelineText()`, `.asMultilineText()`, `.asRichText()`, `.asDslText(supportType)` (see *DSL Text Editor*), `.asAutocompleter()`, `.asDateTimePicker()/.asDatePicker()/.asTimePicker()`, `.asDecimal()/.asSpinner()/.asMoney()`, `.asCheckbox()`, `.asColour()`, `.asHyperlink()`, `.asCollectionalRepresentor()/.asCollectionalEditor()`, `.asFile()`, `.asComponent(importPath)` (see *Master Components*)

**Standard actions:** `MasterActions.SAVE` (ctrl+s), `MasterActions.REFRESH` (ctrl+x), `MasterActions.VALIDATE`, `MasterActions.EDIT`, `MasterActions.VIEW`, `MasterActions.DELETE`, `MasterActions.NEW`

### Layout — direct builder

The `LayoutComposer.mkGrid*` helpers (`mkGridForMasterFitWidth`, `mkGridForCentre`, `mkGridForMaster`) produce a uniform N×M grid; `mkVarGrid*` lets each row pick its own column count but still constrains every cell to the same shape.
For anything beyond that — **skipped cells, variable-height rows (e.g. for `asMultilineText` / `asRichText`), subheaders, or mixed cell sizes within a row** — reach for `LayoutBuilder.cell(...)` directly.
A practical rule: if any property is multiline (and you want the editor to grow with the master's height), or any row needs a skipped slot, a per-row gap/padding override, or a subheader between groups, the helpers won't fit and you should switch to the builder.

**Variable-height row for a multiline editor.**
Tag the row carrying the multiline editor with `FLEXIBLE_ROW` so it expands to fill remaining vertical space; the surrounding `FLEXIBLE_LAYOUT_WITH_PADDING` makes the master itself stretch to its dimensions.
`skip(CELL_LAYOUT)` leaves a blank slot in an otherwise-3-cell row.

```java
final var layout = cell(
        cell(cell(CELL_LAYOUT).repeat(3).withGapBetweenCells(MARGIN))
        .cell(cell(CELL_LAYOUT).repeat(3).withGapBetweenCells(MARGIN))
        .cell(cell(CELL_LAYOUT).repeat(2).skip(CELL_LAYOUT).withGapBetweenCells(MARGIN))
        .cell(cell(CELL_LAYOUT), FLEXIBLE_ROW)            // multiline editor row
    , FLEXIBLE_LAYOUT_WITH_PADDING).toString();
```

**Subheaders.**
For masters with many properties, use `.subheader(title, SUBHEADER_LAYOUT)` to group them semantically:

```java
final String layout = cell(
    cell(cell(CELL_LAYOUT).repeat(2).withGapBetweenCells(MARGIN), ROW_LAYOUT).repeat(4)
    .subheader("Common", SUBHEADER_LAYOUT)
        .cell(cell(CELL_LAYOUT).skip(CELL_LAYOUT).withGapBetweenCells(MARGIN), ROW_LAYOUT)
    .subheader("Time-based", SUBHEADER_LAYOUT)
        .cell(cell(CELL_LAYOUT).repeat(2).withGapBetweenCells(MARGIN), ROW_LAYOUT).repeat(2)
    .subheader("Meter-based", SUBHEADER_LAYOUT)
        .cell(cell(CELL_LAYOUT).repeat(2).withGapBetweenCells(MARGIN), ROW_LAYOUT).repeat(2),
    PADDING_LAYOUT).toString();
```

All constants (`CELL_LAYOUT`, `MARGIN`, `ROW_LAYOUT`, `PADDING_LAYOUT`, `SUBHEADER_LAYOUT`, `FLEXIBLE_ROW`, `FLEXIBLE_LAYOUT_WITH_PADDING`) live on `LayoutComposer`; `cell(...)` is `LayoutBuilder.cell` (`ua.com.fielden.platform.web.layout.api.impl`).

## DSL Text Editor

`asDslText` declares an editor for a property that holds text in a domain-specific language (DSL): a formula, a condition or a rule.
It offers completions, marks problems while the user types, and colours the text.
The language is provided by a Java class, an implementation of `IDslSupport`, so an application needs no client-side code, and the same class can serve the editor and the validator of the property.

```java
.addProp(Tariff_.formula()).asDslText(FormulaSupport.class)
    .withHeight(120)            // resizable by the user; without it, the height follows the text
    .withMinHeight(60)
    .withAction(helpAction)     // a property action, as for other editors
    .also()
```

The property must be of type `String`; `asDslText` is refused for any other type when the master is configured.
Declare its length with `@IsProperty(length = …)`, up to `MAX_LENGTH`.

### Language support

Implementations of `IDslSupport<T>` (package `ua.com.fielden.platform.dsl`, module `platform-pojo-bl`) are created with the injector, so companions and other services can be injected.
`T` is the entity type of the master or its supertype.
`entity` is the entity of the master with its unsaved changes, so the names that are available can depend on its other properties; `property` tells apart the properties that share an implementation.
The value of `property` in `entity` is the last accepted one, while `text` is what the user has typed so far.

```java
/// Support for formulas such as `distance * price + 10`.
public class FormulaSupport implements IDslSupport<Tariff> {

    private static final DslCompletionKind PARAMETER = new DslCompletionKind("Parameter", NAME);

    private static final Map<String, String> PARAMETERS = new TreeMap<>(Map.of(
            "distance", "The distance of a trip. It is taken from the odometer.",
            "price", "The price for a kilometre."));

    // possessive quantifiers prevent excessive backtracking
    private static final Pattern TOKEN = Pattern.compile("(?<name>[a-z]++)|(?<number>[0-9]++)|(?<operator>[-+*/])|(?<unknown>\\S)");

    @Override
    public DslAnalysis analyse(final Tariff tariff, final CharSequence property, final String text) {
        final var problems = new ArrayList<DslProblem>();
        final var tokens = new ArrayList<DslToken>();
        for (final var matcher = TOKEN.matcher(text); matcher.find();) {
            final var range = new DslRange(matcher.start(), matcher.end());
            if (matcher.group("unknown") != null) {
                problems.add(new DslProblem(range, "“%s” is not a part of the language.".formatted(matcher.group()), "")); // the replacement removes it
            }
            else {
                tokens.add(new DslToken(range, matcher.group("name") != null ? NAME : matcher.group("number") != null ? NUMBER : OPERATOR));
                if (matcher.group("name") != null && !PARAMETERS.containsKey(matcher.group())) {
                    problems.add(new DslProblem(range, "Parameter “%s” does not exist.".formatted(matcher.group())));
                }
            }
        }
        return new DslAnalysis(problems, tokens);
    }

    @Override
    public List<DslCompletion> complete(final Tariff tariff, final CharSequence property, final String text, final int caret) {
        int start = caret;
        while (start > 0 && Character.isLetter(text.charAt(start - 1))) {
            start--;
        }
        final var range = new DslRange(start, caret);
        final var beginning = text.substring(start, caret);
        return PARAMETERS.entrySet().stream()
               .filter(parameter -> parameter.getKey().startsWith(beginning))
               .map(parameter -> new DslCompletion(range, parameter.getKey(), PARAMETER)
                       .withType("Number")
                       .withDescription(parameter.getValue())
                       .withExample(parameter.getKey() + " * 2"))
               .toList();
    }

}
```

- Ranges (`DslRange`) are positions of `char` values in exactly the `text` that was passed, as in `String.substring`; an empty range, `DslRange.at(position)`, designates a place where something is missing.
- `DslToken`: tokens determine the colours by `DslTokenKind` (`NUMBER`, `STRING`, `KEYWORD`, `NAME`, `FUNCTION`, `OPERATOR`, `COMMENT`), and should not overlap.
- `DslProblem`: a message with an optional replacement for the range; return all problems, in the order of display.
- `DslCompletion`: `range` is replaced with `text`; the range can include text after the caret, e.g., to replace a whole dot-notated name.
  Kinds of completions (`DslCompletionKind`) are declared by the language, with a title and the kind of tokens whose colour the title takes.
  `withLabel`, `withType`, `withDescription`, `withExample` and `withAlias` are optional.
  The first sentence of a description should suffice to choose a completion, as the list has a line of it for every completion, and all of it only for the selected one.
- Return only completions that match the text before the caret, in the order of display, as the editor displays all that it receives.
  The first one is the selected one, which Enter inserts, so a name that is typed in full should come first, even if a longer one is more suitable.
  While the user goes on typing, it narrows them down to those whose `text` or alias contains what is typed, ignoring case, until it receives the next ones.
  Meanwhile, the name that is typed in full comes first, followed by those whose `text` begins with what is typed, and by those whose `text` contains it.
  Therefore, a completion that is found by something other than its `text`, e.g., by the title of a property, should have that as its alias, which is not displayed.
  In a dot-notated name, the part after the last dot is matched, e.g., `day.oli` with `day.holiday`.
- Completions are also requested after opening brackets and quotes, and after commas, whether they are typed or inserted with a completion such as `min(`, so return what can follow for such a caret position, incl. after a space.
  Override `triggerCharacters` to return only those that are a part of the language and have something to offer after them, or to add other separators, e.g., `"(;"`; by default, they are `,`, `(`, `[`, `{`, `"`, `'` and `` ` ``.
- Messages, labels, descriptions and examples are displayed as text, so HTML has no effect.
- The text is arbitrary: it is often incomplete, and may be deeply nested, so protect recursive parsers, and write regular expressions without excessive backtracking.
- An implementation keeps no state between calls, as `DslTextValidator` shares an instance between threads.
- Data found by values of an unsaved entity, which come from the client, is retrieved with the data filter; see *Language support of DSL text editors* in `security/reference.md`.

An application declares a security token for each implementation, `FormulaSupport_CanExecute_Token`; see the same section.

### Validation

The editor marks problems, but does not decide whether a value is acceptable, which is up to the validators of the property.
`DslTextValidator` refuses a text with problems, using the same implementation of `IDslSupport`:

```java
@IsProperty(length = 255)
@MapTo
@Title(value = "Formula", desc = "Determines the amount.")
@BeforeChange(@Handler(value = DslTextValidator.class, non_ordinary = @ClassParam(name = "support", value = FormulaSupport.class)))
private String formula;

@IsProperty
@MapTo
@Title(value = "Tariff Type", desc = "Determines the parameters that are available in the formula.")
@Dependent("formula")       // the formula is validated again when this property changes
private TariffType type;
```

- Its message names the property and tells the number of problems, such as “2 problems in Formula.”, and its extended message lists them.
- It applies to every assignment, such as in data import, and does not depend on the security token.
- As any other validator, it is not applied upon retrieval, so a text that has become incorrect since it was saved does not prevent saving other changes.
- It refuses a text that cannot be checked: one that is longer than supported, or for which the implementation throws an exception, which is logged.
- After a refusal, the editor commits the text again as soon as its analysis finds no problems, so the error disappears while the user is still in the editor.
  The user can go on typing: the focus does not move to the preferred property, and what is typed in the meantime is kept even if a definer changes the committed text.
  If the property is required and the text was removed, the editor waits for another one.
- The default validator of `String` properties, `SanitiseHtmlValidator`, comes first, and refuses what looks like an HTML tag, such as `price<discount`, while `price < discount` is accepted.
  If a language has the operator `<`, tell its users to put a space after it.

### Expression Language

`AbstractExpressionSupport` (package `ua.com.fielden.platform.expression.dsl`) supports the language of calculated properties:

```java
public class VehicleFormulaSupport extends AbstractExpressionSupport<Tariff> {

    /// Expressions refer to properties of vehicles.
    @Override
    protected Optional<Class<? extends AbstractEntity<?>>> contextType(final Tariff tariff, final CharSequence property) {
        return Optional.of(Vehicle.class);
    }

}
```

- `contextType` can depend on the values of the entity; if it is empty, names of properties are neither offered nor checked.
- Override `check` for requirements beyond the language, e.g., that an expression yields a condition; see `TgExpressionSupport`.
- Completions open by themselves for every argument of a function, i.e., after `(` and `,`, but not inside quotes, where there is nothing to offer.
- Where an argument of a function starts, suitable completions come first, e.g., after `MONTH(`: dates and `NOW`, then entities, which may have dates, then functions that can return a date and `CASE`, and then all others.
  A property that is already another argument of the same function comes after the other suitable values, e.g., after `DAYS(date, `, as such a difference is always 0.
  Names that match the typed text better still come before the others, and nothing is left out: first the name that is typed in full, then those that start with the typed text, then those that contain it, and then properties whose titles contain it.
  Case makes no difference to this, except between names that are otherwise the same, e.g., for `YEAR` the function comes before property `year`.
  After operators and in `CASE`, types make no difference to the order.
- It offers properties that are persistent or calculated, or belong to a synthetic entity, and reports properties that users cannot see as non-existent.
  - Of a `Money` property, it offers the parts that are stored, which depend on its `@PersistentType`, e.g., `price.amount` and `price.taxAmount`.
    If there are several, the property cannot be used by itself, and the reported problem suggests one of them.
  - A property whose type is a synthetic entity can be used only by itself, as queries cannot use the properties of its value.
  - A property that the model of a synthetic entity does not yield is accepted, but fails in queries.

### Behaviour of the editor

- Completions open while a name is typed, after one of `triggerCharacters` of the language, and with Ctrl+Space (also Alt+\` or Alt+i on macOS, where the system may take Ctrl+Space); Enter inserts the selected one, also right after typing, and Escape closes the list, but not the dialog.
  A completion that was selected with the arrow keys stays selected while the user goes on typing, as long as it matches.
  Such a character can be typed, or come with an inserted completion, so what can go inside is offered right after inserting `min(`.
  Whitespace after it makes no difference, so the next argument is offered after a comma both with and without a space.
  A quote that closes another one on the same line has no such effect.
  Completions are also displayed for a name that is already there, with its type, description and example.
  If the selected completion would change neither the text nor the position of the caret, Enter closes the list and starts a new line; if it was selected with the arrow keys, Enter only closes the list.
- Problems are marked after a pause in typing of half a second, and are listed below the text; a click goes to the problem, and a click on the replacement, or Alt+Enter at the problem, applies it.
  A replacement that is empty is displayed as “remove”, and spaces at the beginning and the end of a replacement as `␣`, which is read as “space” by screen readers.
- Ctrl/Cmd+Enter commits the text, Enter starts a new line, Tab moves to the next editor, and the shortcuts of the master remain available.
- Displaying a text does not change it, incl. its line breaks, tabs and trailing spaces.
- A read-only editor has colours; its text can be selected and copied.
- Support is requested for a text of up to the length of the property, or 20,000 characters if the length is not limited (`IDslSupport.maxSupportedLength`).
- If the support is not available (a failure, no response in 10 seconds, no token), the editor works as an editor of plain text; failures are logged in the browser console, and those of an implementation with their cause on the server.

### Implementation

- `DslResource` serves `POST /dsl/{entityType}/{property}/analysis` and `…/completion`, and finds the implementation by the registered master for the entity type and property.
  The body has the context of the master, from which the entity is restored as for autocompletion, and the text being typed separately from the entity.
- The client side is `editors/tg-dsl-text-editor.js` (the editor), `components/dsl-text/tg-dsl-text-input.js` (the input, which makes no requests) and `components/dsl-text/tg-dsl-text-requests.js` (the requests, of which at most one of each kind is in progress).
- The input is based on [CodeMirror 6](https://codemirror.net), whose modules are available from `polymer/lib/codemirror-lib.js`; add an export to `platform-web-ui/src/main/resources/lib/codemirror-lib.js` to use more of it.
- Applications have to vulcanise their resources to get the editor in the `deployment` workflow, as for any other change of client-side resources.

## Master Components

A simple master can contain read-only web components next to its editors, such as a chart, a map or an embedded centre.
A component is bound to the fully-fledged entity of the master; it displays data and invokes actions, but does not change property values.
There are two forms:

- `.addProp(prop).asComponent(importPath)` — a component in place of an editor of the property, which may be dot-notated.
  It receives the title and description of the property, and its property actions are declared as those of editors.
- `.addComponent(importPath)` — a component bound to the entity rather than to a property, placed next to the editors.
  It has no title or description unless declared, and its action has no chosen property.

`importPath` is resolved as `/resources/<importPath>.js`, and the element name defaults to its last segment, such as `tg-location-map-component` for `gis/location/tg-location-map-component`.

```java
final IMaster<Location> masterConfig = new SimpleMasterBuilder<Location>()
    .forEntity(Location.class)
    .addProp(Location_.key()).asSinglelineText().also()
    .addProp(Location_.desc()).asMultilineText().also()
    // a map in place of an editor of the GIS information of the location, a subclass of `TgMapComponent`
    .addProp(Location_.gisInfo()).asComponent("gis/location/tg-location-map-component")
        .withAttr("labels-toggle", "")
        .skipBlockingWhenUnsaved()          // the map shows a value of the entity itself, which is consistent while it is unsaved
        .withAction(editGisInfoAction)      // a property action, as for editors
        .also()
    // an embedded centre bound to the entity
    .addComponent("centre/tg-centre-component")
        .withTitle("Active Work Orders by Status")
        .withHeight(300)                    // resizable by the user, and kept at least
        .withMinHeight(200)
        .withAttr("mi-type", MiLocationMaster_ActiveWorkOrders.class.getName())
        .also()
    .addAction(MasterActions.REFRESH)
    .addAction(MasterActions.SAVE)
    .setLayoutFor(Device.DESKTOP, Optional.empty(), layout)
    .done();
```

### Configuration

The options are declared in this order, and each of them is optional:

| Method | Purpose |
|---|---|
| `withTitle(title)` / `withDesc(desc)` | The caption and its tooltip, in place of the title and description of the property for `asComponent`. `withTitle("")` leaves a component without a title, such as a map whose purpose is evident. |
| `withElementName(name)` | The element name, in place of the last segment of the import path. |
| `withHeight(px)` | Makes the component resizable with a resizer at its bottom right corner; the component keeps this height, or the height set by the user, at least. The height set by the user is remembered in the browser for the user, the entity type of the master and the component; a double tap on the resizer restores the declared height. |
| `withMinHeight(px)` | The least height, below which the component is not shrunk or resized; it cannot be greater than the declared height. By default, it is that of the component itself, such as 200 pixels for a map. |
| `withAttr(name, value)` | An attribute of the element, in dash-case, with a static value or a pass-through binding expression over the master, such as `[[centreUuid]]`. Declaring an attribute again replaces its value. |
| `withPropAttr(name, prop)` | An attribute bound to the value of a property of the master entity, which may be dot-notated or a metamodel reference; the value follows the entity and is passed as is, such as an entity or a collection. |
| `skipBlockingWhenUnsaved()` | Keeps the component interactive while the entity is unsaved (see *Blocking*). |
| `refreshWhen(Condition.class)` | The condition for refreshing the component after a validation of the master entity (see *Refreshing*). |
| `withAction(config)` / `withMultiAction(config)` | A property action of a component in place of an editor, or the action of a component bound to the entity; in both forms, it is shown where the component places slot `property-action`, such as in its caption or toolbar. |

A component has no height of its own, and fills the height of its layout cell.
Each component takes a layout cell in the order of declaration, as an editor does.
In a `FLEXIBLE_ROW` of the master layout, a component grows with the master, and shrinks with the master down to the height that it keeps at least; in a row that takes the height of its content, it has that height.

The element id is `component_4_<property>` for a component in place of an editor, and `component-<n>` for the `n`-th component bound to the entity, counted from `0`.
The height set by the user is remembered under the element id, so for a component bound to the entity it follows the position of the component among such components: once components bound to the entity are added, removed or reordered in the master, a remembered height applies to the component that takes that position, until the user restores the declared height with a double tap on the resizer.

The configuration is validated as it is declared, except for an element name derived from the import path, which is validated when the master is built, and errors are reported with `EntityMasterConfigurationException`, with messages that are public constants of `AbstractComponentWidget` and `WidgetSelector`:

- the import path must be a path relative to `/resources/` without the `.js` extension, and the element name must be a valid custom element name;
- the property of `asComponent` and of `withPropAttr` must exist;
- attribute names must be in lowercase dash-case, and the attributes that the platform renders, such as `id`, `entity`, `prop-title`, `height` and `block-when-unsaved`, cannot be declared, and neither can `property-name` and `refresh-on-property-change` for a component bound to the entity, as the client interprets them for any component;
- binding expressions must be balanced, heights must be positive, and the height cannot be less than the minimum height;
- titles, descriptions and attribute values cannot be null or contain a straight single quote, a backtick, `${` or a backslash, which cannot be rendered, and a refresh condition cannot be null.

### Blocking

A component is visible as soon as the master is loaded, so, unlike a section of a compound master, nothing would prevent interaction with it while the entity is unsaved.
By default, a component is therefore blocked while the master entity is an instance of a persistent type that is new or has changes that are not yet saved, including edits in progress.
A pane covers the component with a message to save or cancel the changes, and the component is made `inert`, so that neither the component nor its actions can be interacted with, including through the shortcuts of the actions.
A shortcut of the master runs the master's own action rather than an action with the same shortcut in a component, whether the component is blocked or not.
`skipBlockingWhenUnsaved()` opts out, for components that display values of the master entity itself, or data that depends on them, such as an embedded centre restricted by a property of the entity, which stay consistent with the entity while it is unsaved.

The same pane covers a component whose content has failed to load after a refresh, with the error in place of the message, and the component is inert as well.
The error is shown as HTML, as in the toast, unless it contains restricted tags, such as `<img`, in which case it is shown as text (`setHtmlOrText`).
For example, the pane of `centre/tg-centre-component` shows the refusal to run its centre for a user without the right to read its entities, besides the toast.
The content reports the error with `tg-error-happened`, as a binder does with the toast, and reports that it has loaded with `data-loaded-and-focused`.
An embedded centre reports that it has loaded after each run, including a refused one, so the error stays if it was reported since the previous report of loading, and a report without an error since then removes it, as after a successful run.
Both events stop at the component, so that neither the master nor a dialog or a section of a compound master that holds it takes them as its own.

### Refreshing

The master asks its components to refresh whenever it retrieves the entity, as when it is opened or its changes are cancelled, and whenever it saves the entity.
Between these, a component in place of an editor is refreshed whenever the value of its property changes, whether the user or a definer changed it, while a component bound to the entity is not refreshed.
`refreshWhen` replaces this with a condition, evaluated on the server after each validation of a change made by the user:

```java
public class VehicleModelChanged implements IComponentRefreshCondition<Vehicle> {
    @Override
    public boolean shouldRefresh(final ComponentRefreshContext<Vehicle> context) {
        return context.isChanged(Vehicle_.model());
    }
}
```

`ComponentRefreshContext` provides the validated entity, with the changes of the user and the values that definers set in turn, and the properties whose values the user changed since the previous validation, which the dirtiness of properties does not tell.
The changed properties are the top-level properties of the master entity, which its editors represent, so `isChanged` of a dot-notated property, such as `Vehicle_.model().make()`, is always false.
The condition is created with the injector, so its dependencies are injected.
The keys of the components whose conditions hold are returned with the validation result, and the master asks those components to refresh.
What refreshing does is up to the component, which implements `refresh()` (see *Application components*), such as running an embedded centre again.
A refresh asked for while the component is blocked takes place once it is unblocked.

A component that blocks while the entity is unsaved is blocked whenever the user has changed a persisted entity, and is unblocked when the changes are saved or cancelled, which refreshes all components anyway.
So `refreshWhen`, and the refresh of a component in place of an editor on changes of its property, take effect for components declared with `skipBlockingWhenUnsaved()`, such as an embedded centre that follows a property as the user changes it, and in masters of entity types that are not persistent.

### Platform components

**`centre/tg-centre-component`** embeds an entity centre whose query depends on the master entity, usually with `addComponent`.

- It is the most universal component: besides the grid, the centre presents its data in alternative views declared with `addAlternativeView`, such as a chart or a map, and an alternative view made preferred with `makePreferred()` is shown in place of the grid.
  So it is considered first, before developing an application component.
- Attribute `mi-type` is the class name of the menu item type of the centre, a `MiWithConfigurationSupport` subclass; the centre is registered with `builder.register(centre)` as any other centre.
- The context of the centre includes the master entity with its unsaved changes, so a query enhancer with `context().withMasterEntity()` restricts the query by it.
- The centre runs whenever the component is refreshed, and not while the component is blocked.
- The centre has its own uuid, so its actions do not refresh the master.
- The selection view fills the component. The grid has the height that the centre declares: with `fitToHeight()`, it fills the component, stretched to its full height with its rows scrolled within it, and otherwise it has the height of its rows or of its visible rows, which leaves room for insertion points of the centre.
  A grid that fits to height covers the insertion points at the top, bottom, left or right of its centre, as anywhere else, so a centre with such insertion points does not declare `fitToHeight()`.
  This applies to the embedded centre only; the centres in its insertion points, with their selection views and grids, are laid out as anywhere else.
- The views of the centre, such as a chart in an alternative view, follow every change of size of the component, including one by the user.
- The centre and the masters of its views do not take the focus from the master when they load or refresh, only when the user acts on them.
- A toolbar without selection criteria suits a centre restricted to the master entity, such as `CentreToolbar.withTopActionsViewSwitchPaginationAndRefresh()`, with `standardEmbeddedScrollingConfig(0)`.

**`gis/tg-map-component`** exports `TgMapComponent`, the base class of map components, which is not a custom element by itself.
A map component draws the value of its property, an entity or a collection of entities, with `asComponent`, or the master entity itself with `addComponent`.

- An application defines a map component in its own module: a subclass that overrides getter `gisComponentClass` to return its GIS component, which the module imports statically.
- The master imports that module statically, so the GIS component is vulcanised into the startup resources with the master, as for centre maps of `AbstractMapMaster`.

```js
import { TgMapComponent } from '/resources/gis/tg-map-component.js';
import { LocationGisMasterComponent } from '/resources/gis/location/tg-location-gis-master-component.js';

class TgLocationMapComponent extends TgMapComponent {

    get gisComponentClass() {
        return LocationGisMasterComponent;
    }
}

customElements.define('tg-location-map-component', TgLocationMapComponent);
```

- The GIS component is a subclass of `MasterGisComponent` (`gis/tg-master-gis-component.js`), with the extension points of `GisComponent`, such as `featureType`, `createGeometry`, `createMarkerFactory` and `createBaseLayers`, so the methods of a centre map for the same entity types can be reused; clustering is declared with `createMarkerClusterGroup`.
- `MasterGisComponent` and `GisComponent` of centre maps have `showLabels(show)`, `pickCoordinates(onPick)` and `titleFor` with the same meaning, so a property action can work with the GIS component of either map.
  `pickCoordinates` passes each clicked `L.LatLng` to `onPick`, marks it with `createPreliminaryMarker(latlng)` of the marker factory, and returns a picker with `clear()` and `stop()`.
- Both maps share the name of the default base layer, `OPEN_STREET_MAP` (`gis/tg-base-layers.js`), and their standard controls, `addStandardControls` (`gis/tg-controls.js`).
  They also share their common styles, the way popups show values, and the picking of points (`gis/tg-gis-utils.js`).
- Boolean attribute `labels-toggle` adds a toggle of the labels of map features to its toolbar, and `zoom` is the zoom for a single point, and the greatest zoom when the map fits several features into view, `14` by default.
  Toolbars of centre maps have the same toggle with `CentreToolbar.mapLabelsToggleButton()` and `CentreToolbar.mapLabelsToggleStyles()`.
- A Fit to bounds button fits the drawn features into view.
- A tap on a marker selects it, and a tap elsewhere on the map deselects it; the marker looks selected as on centre maps (`setLayerSelected` of `gis/tg-gis-utils.js`).
  While `pickCoordinates` picks coordinates, the marker of a single drawn entity is selected, as the entity being edited on a centre map.
- The property actions are in the toolbar of the map, and reach the map as `action.mapComponent`, and the GIS component as `action.mapComponent.gisComponent`.
- The map zooms with its controls and with the mouse wheel with Option (Alt); the mouse wheel alone scrolls the master.

### Application components

An application component is a Polymer element with the client-side contract of `TgMasterComponentBehavior` (`master/tg-master-component-behavior.js`), for data that needs a presentation that an embedded centre with its alternative views does not provide, such as a gauge of a value of the master entity.
Its module is placed among the web resources of the web UI module of the application, such as `src/main/web/fielden/components/tg-gauge-component.js`, which is served as `/resources/components/tg-gauge-component.js`, and the component is declared in the master by that import path:

```java
.addProp(Location_.capacityUsage()).asComponent("components/tg-gauge-component")
    .withHeight(160)
    .withAttr("max", "100")
    .skipBlockingWhenUnsaved()          // the gauge shows a value of the entity itself
    .also()
```

```js
import { html, PolymerElement } from '/resources/polymer/@polymer/polymer/polymer-element.js';
import { mixinBehaviors } from '/resources/polymer/@polymer/polymer/lib/legacy/class.js';
import { TgMasterComponentBehavior } from '/resources/master/tg-master-component-behavior.js';

const template = html`
    <style>
        :host {
            display: flex;
            flex-direction: column;
        }
        #content {
            flex: 1;
        }
        .gauge {
            height: 24px;
            background-color: #03a9f4;
        }
    </style>
    <div class="tg-component-title" hidden$="[[!propTitle]]" tooltip-text$="[[propDesc]]">[[propTitle]]</div>
    <div id="content" tabindex="0">
        <div class="gauge" style$="[[_gaugeStyle(_value, max)]]"></div>
    </div>
    <slot name="property-action"></slot>
`;

class TgGaugeComponent extends mixinBehaviors([TgMasterComponentBehavior], PolymerElement) {

    static get template() {
        return template;
    }

    static get properties() {
        return {
            // declared with withAttr("max", "100")
            max: {
                type: Number,
                value: 100
            },
            // the default least height, unless declared with withMinHeight
            minHeight: {
                type: String,
                value: '120px'
            },
            // the value that the gauge shows, taken from the entity at each refresh
            _value: {
                type: Number,
                value: 0
            }
        };
    }

    // the element at which the component is focused as a whole
    component() {
        return this.$.content;
    }

    // called with the entity in place whenever the master retrieves or saves the entity, and whenever the value of the property changes
    refresh() {
        this._value = this.entity.get(this.propertyName) || 0;
    }

    _gaugeStyle(value, max) {
        return `width: ${Math.min(100, 100 * value / max)}%;`;
    }
}

customElements.define('tg-gauge-component', TgGaugeComponent);
```

- The behaviour provides `entity`, `propertyName`, `propTitle`, `propDesc` and the index of the property action to show, and adds the resizer, the blocking pane and the common styles to the shadow tree, such as a margin of `8px` above and below, as for editors.
  Attribute `resizable` is set while the component is resizable, so that the component can keep its content clear of the resizer.
- A component gives `minHeight` a default value by declaring the property with that value, which `withMinHeight` replaces.
- The property actions are the children slotted into `property-action`, of which only the action for the entity is shown.
- The component is focused as a whole at `component()`, the component itself by default, which needs `tabindex="0"`: Tab moves among the editors to it and on, Enter moves into its content, where Tab and Shift+Tab cycle, and Esc moves back; an Esc that cancels an overlay, such as the result list of an autocompleter, the dropdown of a responsive toolbar or a toast, does not move back, so that the next Esc does; and when an element of the content has nothing more to focus, such as a grid whose inline editing ends at its last row, the focus goes round within the content as with Tab.
  The element has a focus ring, and the element with class `tg-component-title` looks as the title of a focused editor while the focus is within the component.
  Without `tabindex`, the focusable elements of the component take part in the focus traversal of the master in their place among the editors.
  The master focuses a component when it shows the entity, as it focuses an editor: as the preferred input if the component represents the preferred property, as the first input of a new entity, and as the input that the user focused last, unless the component is blocked, as a component of a new persistent entity is by default.
- `isInMasterComponent(element)`, a function exported by the module of the behaviour, tells whether an element is in the content of a master component, as the centres and masters in it are, so that they do not take the focus by themselves.

#### `refresh()`

`refresh()` loads or presents the data of the component for the master entity; the behaviour implements it as doing nothing.

- The master asks for a refresh with `requestRefresh()` whenever it retrieves or saves the entity, and after each validation for which the `refreshWhen` condition holds, as described in *Refreshing*.
- A component in place of an editor without `refreshWhen` is also refreshed whenever the value of its property differs from the value for which the component was last refreshed, compared as values of properties are, such as entities by their keys, which the behaviour tracks itself.
- `refresh()` is called with `entity` in place, and never while the component is blocked: a refresh asked for while the component is blocked takes place once it is unblocked.
  A component that blocks is blocked whenever the user has changed a persisted entity, so the refreshes after validations and on changes of its property take effect with `skipBlockingWhenUnsaved()`, as for the gauge, or in masters of entity types that are not persistent.
- It is called at microtask timing, so that refreshes asked for at once, such as when a save also unblocks the component, result in a single call.
- A component may call `requestRefresh()` itself, such as from a button of its own, to refresh on the same terms.
- Work for the master entity on the server takes `masterEntityContext()` as its context, which returns the master entity with its unsaved changes, in the form in which the contexts of the master carry it, as for property and entity actions.
  `tg-centre-component` gives its centre a new function at each refresh, which loads the centre the first time and runs it again afterwards:
  ```js
  refresh() {
      this._getMasterEntity = () => this.masterEntityContext();
  }
  ```
- Binding to `entity` follows every change of the master entity, including each validation of a change made by the user, as map components (`TgMapComponent`) do, while `refresh()` takes place only at the moments above, which suits work such as a request to the server, or presenting the value of the property of the component, as the gauge does.
- The values that a component reads from the entity must be fetched with the master entity.

## Master With Centre

`MasterWithCentreBuilder` embeds an Entity Centre inside a master.
Typically used for insertion points and special views where a centre needs to appear as a master's content.
To show a centre next to the editors of a simple master, use component `centre/tg-centre-component` instead (see *Master Components*).

```java
final IMaster<OpenAction> masterConfig = new MasterWithCentreBuilder<OpenAction>()
    .forEntityWithSaveOnActivate(OpenAction.class)  // Auto-saves on activation to trigger data load
    .withCentre(embeddedCentre)
    .done();
return new EntityMaster<>(OpenAction.class, OpenActionProducer.class, masterConfig, injector);
```

## Compound Master

Multi-menu-item master via `CompoundMasterBuilder`:

```java
final EntityMaster<OpenVehicleMasterAction> compoundMaster =
    CompoundMasterBuilder.<Vehicle, OpenVehicleMasterAction>create(injector, builder)
        .forEntity(OpenVehicleMasterAction.class)
        .withProducer(OpenVehicleMasterActionProducer.class)
        .addMenuItem(VehicleMaster_OpenMain_MenuItem.class)
            .icon("icons:picture-in-picture")
            .shortDesc("Main")
            .longDesc("Vehicle details")
            .withView(mainMaster)                       // Embed a master
        .also()
        .addMenuItem(VehicleMaster_OpenFuelUsages_MenuItem.class)
            .icon("icons:view-module")
            .shortDesc("Fuel Usages")
            .longDesc("Fuel usage records")
            .withView(fuelUsageCentre)                  // Embed a centre
        .andDefaultItemNumber(0)                        // Default menu item (0-based)
        .done();
builder.register(compoundMaster);
```

Requires:
- Action entity extending `AbstractFunctionalEntityWithCentreContext<T>` (the Java class keeps its historical name; the conceptual term is "action entity")
- Menu item classes extending `AbstractFunctionalEntityForCompoundMenuItem<T>`
- A producer class for the action entity

**Key fetch provider note:** Menu item entities receive their key from the compound master's root entity.
If a menu item DAO needs a key property, the fetch provider on the **root entity's companion** must include it — adding one to the menu item's own companion has no effect.

## Action Configuration

**Standard helpers** (preferred):
```java
StandardActions.NEW_ACTION.mkAction(Entity.class)
StandardActions.DELETE_ACTION.mkAction(Entity.class)
StandardActions.EXPORT_ACTION.mkAction(Entity.class)
StandardActions.EDIT_ACTION.mkAction(Entity.class)
CentreConfigActions.CUSTOMISE_COLUMNS_ACTION.mkAction()
Compound.openEdit(OpenAction.class, ENTITY_TITLE, "Edit Entity", dims)
Compound.openNew(OpenAction.class, "add-circle-outline", ENTITY_TITLE, "Add new Entity", dims)
```

`CUSTOMISE_COLUMNS_ACTION.mkAction(excludeInsertionPoints, postRequery)` is for a centre with insertion points that do not depend on sorting and page capacity.
After a change of sorting or page capacity, it queries the results again without refreshing `excludeInsertionPoints`.
Then it runs `postRequery`, with `self` referencing the centre, unless the server refused the query:

```java
CUSTOMISE_COLUMNS_ACTION.mkAction(
    Set.of(SchedulingProfileInsertionPoint.class, OpenSchedulingWorkOrderInsertionPointAction.class),
    new JsCode("self._getInsertionPoint('top')._element.$.scheduling.updateSchedProfileColours(self);\n")
)
```

**Custom actions:**
```java
action(CopyWorkOrderAction.class)
    .withContext(context().withSelectedEntities().build())
    .icon("ports-menu-actions:wa-copy")
    .shortDesc("Copy Work Order")
    .prefDimForView(mkDim(960, 600, Unit.PX))
    .withNoParentCentreRefresh()
    .build();
```

**Context options:** `.withCurrentEntity()`, `.withSelectedEntities()`, `.withSelectionCrit()`, `.withMasterEntity()`, `.withComputation((entity, context) -> value)`

**Selection criteria in a context** — what `selectionCrit()` holds in a producer or companion depends on where the action is:
- Actions on the results view (top-level, row, property and insertion point actions) get the criteria of the last run in that browser tab or device, which produced the visible results.
  Those criteria may have become invalid after the run.
- Front actions (`addFrontAction`) get the criteria that the user sees: FRESH centre with the edits not yet validated applied.
  Such edits may be invalid, and FRESH may hold an invalid criterion too.
- When a front action is opened from a tiny hyperlink, it gets FRESH centre of the user who opens the link, if that user has the configuration, and the default centre otherwise.
  The edits stored in the link are applied to it, except those of criteria that the centre no longer has, or whose type no longer fits the stored value.
  These are ignored with a warning in the log.

Creating a query from invalid criteria fails with their validation result, while actions that do not query them work.
A producer that reads criteria values without a query should check `selectionCrit().isValid()` first.

**Post-actions** — execute JS after action completes:
```java
action(MyAction.class)
    .withContext(context().withCurrentEntity().build())
    .postActionSuccess(myPostAction())    // IPostAction — runs on success
    .postActionError(myErrorAction())     // IPostAction — runs on error
    .build();
```

## Rendering Customiser

`IRenderingCustomiser` allows backend-driven CSS styling of Entity Centre rows based on entity state.
Returns a nested map structure: `property path → CSS property → CSS value`.

```java
public class WorkOrderRenderingCustomiser implements IRenderingCustomiser<Map<String, Map<String, Map<String, String>>>> {
    @Override
    public Optional<Map<String, Map<String, Map<String, String>>>> getCustomRenderingFor(final AbstractEntity<?> entity) {
        final var res = new HashMap<String, Map<String, Map<String, String>>>();
        final WorkOrder wo = (WorkOrder) entity;
        final Colour statusColour = wo.get(WorkOrder_.status().colour());
        if (statusColour != null) {
            setBackgroundColour(res, WorkOrder_.status().toPath(), statusColour.getColourValue());
        }
        return of(res);
    }
}
```

Register in centre config: `.setRenderingCustomiser(WorkOrderRenderingCustomiser.class)`

**Important:** The fetch provider for the centre must include any properties accessed by the customiser (e.g., colour properties).

## Dynamic Columns

Dynamic columns add extra result-set columns to an entity centre at run-time — one column per "group" produced by a collectional property.
The wiring is uniform — a one-to-many association, an `addProps` registration, a fetch provider, an `IDynamicColumnBuilder` implementation — but **how the column set is decided** splits cleanly into two patterns.
Both are equally important and routinely deployed.

| | Pattern A — criteria-driven | Pattern B — data-driven |
|---|---|---|
| "One" entity | Synthetic (`model_` over an existing table) | Generative (persistent + `WithCreatedByUser`, populated by `IGenerator`) |
| Column source | Computed deterministically from selection criteria (e.g. iterate dates between `fromDate` and `toDate`) | Discovered post-generation by aggregate-querying the "many" table |
| Group key shape | Always present, deterministic format (`yyyyMMdd`, `yyyyMM`, `yyyy`, …) | May be null — handled with a sentinel UUID and a calculated `dynColumnKey` helper |
| Pre-processor work | Often substantial — composes a display string from each collectional element | Usually a no-op |
| Typical use | Calendars, time-series grids, period-over-period | Distribution / breakdown reports with user-driven facets |

### Common prerequisites

A **one-to-many association** between the centre's entity (the "one" side) and a collectional element entity (the "many" side).
The "many" entity carries three roles:

- **group key** — determines which column a value belongs to; each distinct key becomes one column.
- **display value** — what the cell renders.
- **link property** — references the "one" side via `@IsProperty(linkProperty = "...")` on the collection.

```java
// "One" side — the entity shown in the centre.
@IsProperty(value = MyGroup.class, linkProperty = "parent")
@Title("Groups")
private final Set<MyGroup> groups = new TreeSet<>();
```

**The matching contract.** The string passed to `builder.addColumn(id)` and the row's group-key value are compared as strings; if they don't match exactly, the cell stays blank.
This is the most common cause of "all my dynamic cells are empty" — the format used to yield the row's group key (in EQL or in a calculated property) and the column-builder's id format must agree.

### Pattern A — criteria-driven (synthetic)

The centre's entity is synthetic; its `model_` joins the source table and emits one collectional row per `(parent, groupKey)` pair, with `groupKey` formatted in EQL according to whichever bucketing the criteria selected (year, month, week, …).
Every row has a deterministic bucket, so nulls don't arise.

**The "many" entity** is a synthetic entity whose `model_` projects the bucketed rows; its `groupKey` is a plain `String` formatted to match the column ids the builder will produce, and its display string is computed by the pre-processor:

```java
@IsProperty @CompositeKeyMember(1) private MyParent parent;
@IsProperty @CompositeKeyMember(2) private String groupKey;        // e.g. "20260302" (week), "202603" (month), "2026" (year)
@IsProperty                        private String valueToDisplay;  // computed by the pre-processor
```

**The pre-processor** is where most of the per-row work lives — combine the collectional element's data with selection criteria into the display string:

```java
private static void prepCollectionalElements(final MyParent entity, final Optional<CentreContext<MyParent, ?>> maybeContext) {
    final var ctx = decompose(maybeContext);
    if (ctx.contextNotEmpty() && ctx.selectionCritNotEmpty()) {
        final var params = ctx.selectionCrit();
        final boolean showDuplicates = params.get(critName(MyParent.class, "showDuplicates"));
        entity.getGroups().forEach(g -> g.setValueToDisplay(/* derived from g + criteria */));
    }
}
```

**The column builder** asks a typed companion for the actual data window (so columns aren't rendered for empty stretches), then iterates buckets between the criteria-supplied bounds, calling `addColumn(...)` with an id that matches the EQL-produced group key:

```java
private static class DynColumnsByPeriod implements IDynamicColumnBuilder<MyParent> {

    private final IMyParent co;

    @Inject
    public DynColumnsByPeriod(final IMyParent co) { this.co = co; }

    @Override
    public Optional<IDynamicColumnConfig> getColumnsConfig(final Optional<CentreContext<MyParent, ?>> context) {
        final var ctx = decompose(context);
        if (ctx.contextEmpty() || ctx.selectionCritEmpty()) return empty();

        final var params = ctx.selectionCrit();
        final IDynamicColumnBuilderAddPropWithDone propBuilder =
                DynamicColumnBuilder.forProperty(MyParent.class, MyParent_.groups())
                        .withGroupProp(MyGroup_.groupKey())
                        .withDisplayProp(MyGroup_.valueToDisplay());

        // Clamp the criteria range to the data window.
        final Date fromDate = params.get(critName(MyParent.class, "fromDate"));
        final Date toDate   = params.get(critName(MyParent.class, "toDate"));
        final Date startDate = co.getFirstGroupDate().filter(d -> fromDate == null || d.after(fromDate)).orElse(fromDate);
        final Date endDate   = co.getLastGroupDate() .filter(d -> toDate   == null || d.before(toDate)).orElse(toDate);

        final var grouping = params.<MyGroupingProperty>get(critName(MyParent.class, MyParent_.groupingProperty()));
        return switch (MyGroupingProperty.GroupingProperty.fromValue(grouping)) {
            case YEAR  -> Optional.of(buildYearColumns (startDate, endDate, propBuilder));
            case MONTH -> Optional.of(buildMonthColumns(startDate, endDate, propBuilder));
            case WEEK  -> Optional.of(buildWeekColumns (startDate, endDate, propBuilder));
            default    -> throw new MyModuleException("Grouping property must be specified.");
        };
    }

    private IDynamicColumnConfig buildMonthColumns(final Date from, final Date to, final IDynamicColumnBuilderAddPropWithDone propBuilder) {
        // Iterate months between from and to; the addColumn id MUST match the EQL groupKey format.
        // propBuilder.addColumn("202603").title("Mar 2026").desc("March 2026").minWidth(100);
        return propBuilder.done();
    }
    // buildYearColumns / buildWeekColumns — analogous.
}
```

The intermediate type returned by `DynamicColumnBuilder.forProperty(...).withGroupProp(...).withDisplayProp(...)` is `IDynamicColumnBuilderAddPropWithDone` — name it explicitly when factoring out helper methods like `buildMonthColumns`.

### Pattern B — data-driven (generative)

The centre's entity is generative; `IGenerator.gen()` writes both the "one" rows and the "many" rows into persistent tables.
Group keys originate in user data and may be null, so the "many" entity needs a sentinel-based workaround.

**Sentinel + calculated `dynColumnKey`.**
The Web UI silently skips rows whose group property is null, so a calculated property substitutes a UUID literal for `null`; the literal cannot collide with any real key:

```java
public static final String NULL_GROUP_KEY = "68ef4daf-4bf7-4b56-8797-4d7c50750afa";

@IsProperty @CompositeKeyMember(1) @MapTo
private MyParent parent;

@IsProperty @CompositeKeyMember(2) @MapTo @Optional
private String groupKey;        // user-supplied, may be null

@IsProperty @Calculated
@Title(value = "Dynamic Column Key", desc = "Helper property based on Group Key but with a default value instead of null.")
private String dynColumnKey;
protected static final ExpressionModel dynColumnKey_ = expr().ifNull().prop(MyGroup_.groupKey()).then().val(NULL_GROUP_KEY).model();

@IsProperty @MapTo
private BigDecimal compliancePercent;   // shown in the cell
```

Use `dynColumnKey` (not `groupKey`) as the dynamic-columns group property and map the sentinel back to a readable title in the column builder.
The pre-processor for this pattern is typically a no-op — display values are already in `@MapTo` columns written by `gen()`.

**The column builder** discovers distinct groups by aggregate-querying the just-generated table and maps the sentinel back to a readable title:

```java
public static final String GROUP_KEY_NULL_TITLE = "Unassigned";
public static final String GROUP_KEY_NULL_DESC = "A group for entries with unassigned %s";

private record DynColumnsByGroup(IUserProvider userProvider, ICompanionObjectFinder coFinder)
        implements IDynamicColumnBuilder<MyParent> {

    @Inject DynColumnsByGroup {}

    @Override
    public Optional<IDynamicColumnConfig> getColumnsConfig(final Optional<CentreContext<MyParent, ?>> context) {
        final var ctx = decompose(context);
        if (ctx.contextEmpty() || ctx.selectionCritEmpty()) return empty();

        final var params = ctx.selectionCrit();
        return Optional.ofNullable(params.<MyGroupingProperty>get(critName(MyParent.class, MyParent_.groupingProperty())))
                .map(MyGroupingProperty.GroupingProperty::fromValue)
                .flatMap(groupingProp -> {
                    final var builder = DynamicColumnBuilder.forProperty(MyParent.class, MyParent_.groups())
                            .withGroupProp(MyGroup_.dynColumnKey())
                            .withDisplayProp(MyGroup_.compliancePercent());

                    // Aggregate-query the just-generated rows for distinct (dynColumnKey, groupDesc).
                    final var query = select(select(MyGroup.class).where()
                                                .prop(MyGroup_.parent().createdBy()).eq().val(userProvider.getUser())
                                                .yield().prop(MyGroup_.dynColumnKey()).as("dynColumnKey")
                                                .yield().prop(MyGroup_.groupDesc()).as("groupDesc")
                                                .modelAsAggregate())
                            .groupBy().prop("dynColumnKey")
                            .orderBy().caseWhen().prop("dynColumnKey").eq().val(NULL_GROUP_KEY).then().val(1).otherwise().val(0).end().asc()
                                      .prop("dynColumnKey").asc()
                            .yield().prop("dynColumnKey").as("dynColumnKey")
                            .yield().maxOf().prop("groupDesc").as("groupDesc")
                            .modelAsAggregate();

                    final var aggs = coFinder.find(EntityAggregates.class, true).getAllEntities(from(query).model());
                    if (aggs.isEmpty()) return empty();

                    aggs.forEach(agg -> {
                        final String dynColumnKey = agg.get("dynColumnKey");
                        final String groupTitle = NULL_GROUP_KEY.equals(dynColumnKey) ? GROUP_KEY_NULL_TITLE : dynColumnKey;
                        final String groupDesc  = NULL_GROUP_KEY.equals(dynColumnKey)
                                ? GROUP_KEY_NULL_DESC.formatted(groupingProp.key)
                                : agg.<String>get("groupDesc");
                        builder.addColumn(dynColumnKey).title(groupTitle).desc(groupDesc);
                    });
                    return Optional.of(builder.done());
                });
    }
}
```

Note the `.map(...::fromValue)` step: `params.get(...)` returns the `@CritOnly` *entity* (`MyGroupingProperty`), not its inner enum value — convert via the entity's `fromValue` adapter before reading enum metadata fields like `groupingProp.key`.

### Centre wiring — common to both patterns

Two pieces on the centre config, identical in shape regardless of which pattern is used:

```java
.addProps(MyParent_.groups(), DynColumnsByX.class,
          MyWebUiConfig::prepCollectionalElements,
          context().withSelectionCrit().build())

.setFetchProvider(fetchWithKeyAndDesc(MyParent.class)
                  .with(MyParent_.groups(),
                        fetchWithKeyAndDesc(MyGroup.class)
                                .with(MyGroup_.groupKey(), MyGroup_.valueToDisplay())))
```

- `addProps(propName, dynColBuilderType, entityPreProcessor, contextConfig)` — there is also a 5-arg overload taking a rendering-hints provider before `contextConfig`.
- The fetch provider must include the collectional property *and* the sub-properties read for both the group key and the display (e.g. `dynColumnKey`, `groupDesc`, `compliancePercent` for pattern B).
- Style each column via the chained calls on `addColumn(...)` — `.title(...)`, `.desc(...)`, `.minWidth(px)`.

### Runtime flow

1. The user populates selection criteria and clicks *Run*.
2. **Pattern B only:** the centre invokes `IGenerator.gen()`, which clears the previous run for this user and writes fresh "one" / "many" rows.
   **Pattern A:** no generator step — the centre executes the synthetic `model_` to produce the result set.
3. The centre invokes `getColumnsConfig()` on the `IDynamicColumnBuilder`, passing the selection-crit context.
4. The builder returns an `IDynamicColumnConfig`: pattern A enumerates buckets from the criteria; pattern B aggregate-queries the "many" table for distinct group values.
5. For each row, the centre matches the row's group-key value to a column id and renders the display property in that column's cell.

### Key imports

```java
import ua.com.fielden.platform.web.centre.api.IDynamicColumnConfig;
import ua.com.fielden.platform.web.centre.api.impl.DynamicColumnBuilder;
import ua.com.fielden.platform.web.centre.api.resultset.IDynamicColumnBuilder;
import ua.com.fielden.platform.web.centre.api.dynamic_columns.IDynamicColumnBuilderAddPropWithDone;
import static ua.com.fielden.platform.entity.IContextDecomposer.decompose;
import static ua.com.fielden.platform.criteria.generator.impl.CriteriaReflector.critName;
```

## Insertion Points

Insertion points inject additional views (typically centres) into an Entity Centre, shown as alternative panels.

```java
EntityCentreBuilder.centreFor(MyWorkOrder.class)
    // ... standard centre config ...
    .addInsertionPoint(
        action(MyWorkPotentialsInsertionPoint.class)
            .withContext(context().withSelectionCrit().build())
            .icon("stub")
            .shortDesc("Unassigned Scheduled WOs")
            .longDesc("Scheduled work orders not assigned to anybody.")
            .prefDimForView(mkDim(1024, 300, Unit.PX))
            .withNoParentCentreRefresh()
            .build(),
        InsertionPoints.ALTERNATIVE_VIEW)
    .build();
```

Each insertion point needs:
- An action entity (the insertion point action)
- A master wrapping the embedded centre, built via `MasterWithCentreBuilder`:

```java
final IMaster<OpenInsertionPointAction> masterConfig = new MasterWithCentreBuilder<OpenInsertionPointAction>()
    .forEntityWithSaveOnActivate(OpenInsertionPointAction.class)
    .withCentre(embeddedCentre)
    .done();
```

`.forEntityWithSaveOnActivate()` auto-saves the entity when the insertion point becomes active, triggering data load.

## Custom Code Injection

For advanced scenarios, inject custom JavaScript into masters:

```java
new MasterWithCentreBuilder<OpenAction>()
    .injectCustomCode(new JsCode("self.$.egi.refreshEntities()"))           // Runs during initialisation
    .injectCustomCodeOnAttach(new GuardCentreRegenerationPostAction(...))    // Runs when element attaches to DOM
    .forEntityWithSaveOnActivate(OpenAction.class)
    .withCentre(centre)
    .done();
```

Use sparingly — prefer declarative configuration.
Typical uses: coordinating refresh between insertion points and parent centres, custom DOM manipulation.

**Entities selected outside of EGI** — an action on entities selected elsewhere, such as on a map in an alternative view, needs its own context holder creator.
The centre function `createContextHolderWithSelectedEntities(getSelectedEntities)` creates it.
Its context holders carry everything that the standard ones do, including the criteria of the last run, with selected entities from `getSelectedEntities`.
Assign it to a centre property in `injectCustomCode`, and bind the `create-context-holder` attribute of the action to that property:

```java
entityCentre.injectCustomCode(jsCode("""
    self.createContextHolderForAction = self.createContextHolderWithSelectedEntities(() => self._getSelectedEntitiesForAction());
    """));
// The action element (e.g. in a custom toolbar) binds `t2("create-context-holder", "[[createContextHolderForAction]]")`.
```

Copying the context creation of the centre into an application instead would miss later additions to the context.

## Query Enhancer Pattern

`IQueryEnhancer` lets a centre configuration mutate the final query after `DynamicQueryBuilder` has finished building it.
Its primary legitimate use is **master-context binding in embedded centres** — making an embedded centre filter by the root Entity Master's key or other context values.

**When NOT to use `IQueryEnhancer`.**
For correlated filters over cross-reference tables driven by the user's selection criteria (the classic Entity Centre filtering scenario), use the declarative `@CritOnly(entityUnderCondition, propUnderCondition)` + `{propName}_` stem pattern on a synthetic `Re*` entity instead — see *Declarative correlated filters* in `entity-model/reference.md`.
That style was added later to TG; historically `IQueryEnhancer` was the only option for correlated filters, but placing correlation logic in the Web UI config layer is against TG's model-driven philosophy.
Use `IQueryEnhancer` for master-context propagation into embedded centres (where the filter genuinely belongs to the UI-composition layer), and use the declarative crit-only pattern for everything else.

**Master-context binding in an embedded centre** (the canonical `IQueryEnhancer` use case):
```java
private static class FuelUsageCentre_QueryEnhancer implements IQueryEnhancer<FuelUsage> {
    @Override
    public ICompleted<FuelUsage> enhanceQuery(IWhere0<FuelUsage> where, Optional<CentreContext<FuelUsage, ?>> context) {
        return enhanceEmbededCentreQuery(where,
            createConditionProperty(FuelUsage_.vehicle()),
            context.get().getMasterEntity().getKey());
    }
}
```

For centres that also need named query parameters, override `enhanceQueryParams()` alongside `enhanceQuery()`:
```java
private static class LabourHoursCentre_QueryEnhancer implements IQueryEnhancer<LabourHours> {
    @Override
    public ICompleted<LabourHours> enhanceQuery(IWhere0<LabourHours> where, Optional<CentreContext<LabourHours, ?>> context) {
        return enhanceEmbededCentreQuery(where, LabourHours_.workOrder(), context.get().getMasterEntity().getKey());
    }

    @Override
    public Map<String, Object> enhanceQueryParams(Map<String, Object> queryParams, Optional<CentreContext<LabourHours, ?>> context) {
        queryParams.put("selectedWA", context.get().getMasterEntity().getKey());
        return queryParams;
    }
}
```

## Audit UI

For the full audit Web UI reference — `IAuditWebUiConfigFactory`, `PersistentEntityInfo` compound master, and the "do not hand-wire audit menu items" rule — see `auditing/reference.md`.

## Server-Sent Events (SSE)

- `IEventSource` / `AbstractEventSource<T, OK>` — implement `eventToData(T event)`
- `SseServlet` — separate Jetty server (default port 8092), configurable via `sse.*` properties
- Integration: `.hasEventSource(EventSourceClass.class).withMinAutoRefreshInterval(300).withCountdownRefreshPrompt(5)`
- A started data load (Run, paging, refresh) supersedes a pending SSE-driven auto-refresh and any SSE events still awaiting their delayed (`minDelay`/`delay`) handling — the auto-refresh is skipped as redundant; only the next SSE event can instigate one again.
  Applies to all SSE-enabled centres, with or without `withMinAutoRefreshInterval`.
  Events arriving while the load is in progress are not superseded (their changes may postdate the load's query) and prompt after it completes, subject to the quiet window.
- `.withMinAutoRefreshInterval(seconds)` (optional, follows `hasEventSource`) — the "refresh governor": a minimum interval between SSE-driven refreshes.
  An event arriving inside the quiet window defers the refresh (trailing edge) instead of dropping it.
  Any completed data load restarts the window, and so does Skip in the refresh prompt.
  The window governs only refreshes instigated by subsequent SSE events — a pending auto-refresh is not deferred to the new window edge, but cancelled outright by a load (previous bullet).
  Combined effect: an actively working user is never auto-refreshed — each load cancels the pending refresh and pushes the window out for the next one.
  Without it, every SSE event may trigger a refresh (subject to payload `minDelay`/`delay` and the prompt); the load-supersedes-pending cancellation (previous bullet) still applies.
- Application update notification: upon each (re)connection the server sends an `application-version` event (`EventSourceDispatchingEmitter.APP_VERSION_EVENT_NAME`), whose data has two lines — the version to display and the deployment id to compare.
  The client compares the deployment id with `deploymentId` from `/app/configuration`, and prompts to reload in the sticky toast (see below) when they differ.
  `IWebUiConfig.appVersion()` defaults to `title()`; `AbstractWebUiConfig.deploymentId()` combines it with a hash of `checksums.json`, so a release that rebuilds client resources is announced even if the title stays unchanged.
  An override of `appVersion()` must yield the same value for the lifetime of the server process; override it when the title does not carry the version, as the prompt names `appVersion()` as the new version.
  An override of `deploymentId()` should add to `super.deploymentId()` (e.g. a build number), as replacing it loses the detection of rebuilt client resources.
  Neither may contain a line break: `AbstractWebUiConfig` rejects such values, and the version is then not announced.
  - The announcement needs a working SSE connection, which every client opens, whether or not any centre uses event sources; a reverse proxy must pass `/sse/` requests through.
    To verify, look for an `application-version` event on the `sse/…` request in the browser developer tools.
  - Clients loaded from a build that predates this feature have no listener for it, so prompts start with the release that follows the platform upgrade.
  - All servers of one deployment must run the same build; otherwise `/app/configuration` and SSE report different deployment ids, and a client is prompted upon every reconnect.

## Sticky Toast

`tg-sticky-toast.js` exports `showStickyMessage(message)` and `dismissStickyMessage()`, for messages a user must not miss.

- A sticky message stays until dismissed, sits below transient toasts, and neither replaces them nor gets replaced by them.
- `message`: `text` (emphasised first line), optional `detail` (second line), optional `actions` (markup, where an element with `data-tap="key"` invokes `handlers[key]`), `handlers`, and `id` (defaults to `text`).
- Markup is assigned with `setHtmlOrText`, so a value with restricted tags is displayed as plain text.
- Messages stack: the most recent is displayed, and `dismissStickyMessage()` (invoked from a `Close` or `Later` handler) reveals the one beneath.
  A message whose `id` is already displayed or waiting replaces that one in its place, e.g. the update prompt (`id` `application-update`) upon a yet newer deployment.
- Actions carry class `action` plus `primary` (with `raised` on a `paper-button`) or `secondary`; the calling module imports `paper-button.js` itself.
