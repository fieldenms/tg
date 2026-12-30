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
            .addModule("Fleet").description("Fleet Management").securityToken(FleetModuleToken.class)
                .icon("menu:fleet").detailIcon("menu-detailed:fleet").glyph("tg-glyphs:cube")
                .bgColor("#00D4AA").captionBgColor("#00AA88")
                .menu()
                    .addMenuItem("Vehicles").description("Vehicle Centre").centre(vehicleCentre).done()
                    .addMenuItem("Facilities").description("Facilities").securityToken(FacilitiesModuleToken.class)
                        .addMenuItem("Buildings").description("Building Centre").centre(buildingCentre).done()
                    .done()
                .done()
            .done()
            .setLayoutFor(Device.DESKTOP, null, "[[], [], []]");
    }
}
```

### Main menu and security tokens

Each menu item gets a generated security token, and the menu that a user receives contains only the items whose tokens are granted to the user's roles.
`.securityToken(...)` declares the parent of these tokens, i.e., where they are placed in the Security Matrix:

- on a module, after `.description(...)`, for all items of the module;
- on a group, after `.description(...)` or `.icon(...)`, for the items of that group, instead of the token of the module.
  It suits a menu module that spans several module tokens, such as a module for equipment, fleet and facilities.

A module and a group can be followed by `.securityToken(...)`, but not a menu item with a view, as its own token is generated.
A module without items that are accessible to a user is a read-only tile in the classic navigation, whose actions cannot be used, and is not shown in the new one.
The actions of other modules are shown whether or not the user may run them.
See *Main Menu Item Access* in `security/reference.md` for the names, titles and rules of these tokens.

### Module icons and glyphs

| Builder method | Shown |
|---|---|
| `.icon(...)` | An illustration on the tile of the module, and in the header of its panel. |
| `.detailIcon(...)` | A large illustration on the page of the module while no item is selected. |
| `.glyph(...)`, optional | A single-colour icon on the strip of modules, in white on a rounded tile in the caption colour of the module (`.captionBgColor(...)`). |

A module without a glyph is shown on the strip with its illustration on the background colour (`.bgColor(...)`).

The platform icon set `tg-glyphs` has glyphs for common modules, named after what they show:

| Glyph | Suits |
|---|---|
| `tg-glyphs:cube` | Assets |
| `tg-glyphs:wrench` | Tools |
| `tg-glyphs:warehouse` | Stores |
| `tg-glyphs:checklist-clock` | Preventive maintenance |
| `tg-glyphs:clipboard-wrench` | Work orders |
| `tg-glyphs:people` | Personnel |
| `tg-glyphs:documents` | Documents |
| `tg-glyphs:cog` | Administration |
| `tg-glyphs:person-clock` | Timesheets |
| `tg-glyphs:chart` | Analysis and reporting |

A glyph can also come from an icon set of the application, e.g. `.glyph("app-menu:crane")`, whose script is imported by `application-startup-resources.js` as for other icons.
Such an icon should take the current colour, i.e., have no `fill` of its own, or `fill="currentColor"`.

If a glyph is not in any of the icon sets that the application has loaded, e.g. because its name is mistyped, the illustration is shown in its place, and the browser console has a warning: `Glyph [tg-glyphs:wrnch] is not in any of the loaded icon sets.`

Icon set `tg-glyphs` is generated from `src/main/resources/images/glyphs/*.svg` of `platform-web-ui` by `GlyphIconsetCreator`.
A glyph is an SVG of 48 by 48 with its name as `id`; where parts are cut out with a mask, the identifier of the mask has to be unique in the icon set.

In client code, `tg-module-glyph` shows the glyph of a module, or its illustration, in a given size.

### Navigation

This section is for developers.
The guide for users and administrators is `platform-doc/doc/main-menu-user-guide`, and the technical guide, on how the main menu works as a whole, is `platform-doc/doc/main-menu-guide`.

A user has one of two navigations:

- The **new** navigation, which is the default: a strip on the left with Home, Favourites, Recent and the modules, and panels with their items.
  On phones, on tablets in portrait orientation and in narrow windows, the strip and a panel are in a drawer.
- The **classic** navigation: the tiles, and the drawer of each module, with favourites, and recent items and records in the toolbars.

*New navigation* in the user menu, which opens by tapping the user name, switches between them.
The choice applies to all devices of the user.
In the classic navigation, the user menu is in the toolbar of the tiles.
Module pages and `#/Module/Group/Item` URIs are the same in both.
Page `#/menu` is Home in the new navigation, and the tiles in the classic one.
It is also the page for links to Entity Masters (`#/master/...` and `#/tiny/...`), which open over it.

**Behaviour of the new navigation:**

- Hovering over a module, Favourites or Recent shows its panel over the page after 180 ms, and it closes 280 ms after the pointer has left both the strip widget and the panel.
- Clicking a widget pins its panel beside the strip, and clicking it again closes the panel.
  After a click, and after dragging a module, hovering has no effect on that widget until the pointer leaves it.
  On touch, there is no hover, and a tap does the same as a click.
- The pinned panel follows the current item to its module, unless it shows Favourites or Recent.
  Whether it is open, and what it shows, is kept in the local storage of the device.
- Modules are reordered on the strip, groups and top-level items within a panel, items within their group, and favourites within their panel.
  With a mouse, rows are dragged by the handle on their left, and with a finger or a pen, by any point after a long press.
  This depends on the pointer in use rather than on the device, so a laptop with a touch screen has both.
  Modules are dragged by any point with any pointer.
- On devices that are used mostly by touch, rows are taller, and stars are visible at all times.
- If there is no space for all modules on the strip, they scroll, and an edge that has more modules beyond it fades out.
- Recent has two subsections: the last 10 menu items, and the last 10 records, such as a particular work order, see *Recent records*.
  Both are kept per user in the local storage of the device, however they were opened, and cannot be reordered.
  Menu items that the user can no longer access are not shown.

**The drawer** takes the place of the strip and the panels on phones, and in windows up to 900 pixels wide on any device, such as a tablet in portrait orientation or a narrow window on a desktop.
A strip with a pinned panel would take over a third of such a window.
The drawer slides in from the left under the title bar, or from the right on iPhones:

- The hamburger button opens and closes it.
  It also closes upon opening Home, an item or a record, starting a tile action, a tap outside, Esc, and Back of the browser, which then does not leave the page.
- With a finger, the drawer is closed by swiping it away, where it follows the finger.
  A swipe that starts at the very edge of the screen is left to the system, which goes back or forward.
- Except on iPhones and iPads, it is also opened by swiping to the right from the left side of the page, where a swipe starts within 100 pixels of the edge.
  A swipe is left to what is under the finger if that can use it: a grid that can scroll back, or anything that is dragged.
- Tapping a widget of the strip shows its panel beside the strip, and the drawer remains open.
  A ring marks the module whose panel is shown, and a bar on the left marks the current module.
- With a mouse, hovering over a widget shows its panel there too, after the same delay, and it remains once the pointer has left the widget.
  Only a click makes it the panel that is shown the next time, and that is pinned in a wide window.
- When the width of the window changes, the drawer and the strip take the place of one another.
  The strip and the pinned panel slide away to the left, or back, and the page moves along with them.
  They show the same panel, and a panel that was pinned beside the strip is pinned there again.

**On iPhones and iPads**, a swipe from the left edge goes back, and one from the right edge goes forward, so nothing else is assigned to these movements:

- Pages have a Back button in the title bar, as an application on the home screen has no buttons of the browser.
  While the drawer is opened, Back only closes it.
- On iPhones, Back is on the left, and the hamburger button, the drawer and its strip are on the right, as in the classic navigation and in dialogs with a menu (see `isMenuOnRight`).
  The drawer is therefore closed by swiping to the right, the same direction as that of Back.
  The user menu is on Home only, which leaves space for the title.
- On iPads, the drawer is on the left, where the strip is in landscape orientation, and Back is next to the hamburger button.

**On phones**, the title bar has the title of the page, the palette and, except on iPhones, the user menu.
On Home, it also has the idea and help buttons and, on iPhones, the user menu.
Phones have the mobile menu, which is configured separately (`configMobileMainMenu`), and is filtered by the same access tokens as the desktop one.
The settings of the user are the same for both menus, see *Menu settings of a user*.

**The classic navigation** is the tiles and the drawer of each module, where:

- Two buttons in the toolbars show favourites, and recent items and records, with their locations.
  On phones, these buttons are only in the toolbar of the tiles, as module pages have space only for the title; the palette, when it opens, shows the same items.
- Items in the drawer of a module have stars.
- A module without items that are accessible to the user is a read-only tile, whose actions cannot be used.

**Links that lead to nothing in the menu** are reported with a message in both navigations, whether they come from a bookmark, an email or a typed address (`TgNavigationBehavior._pathOpened`, `isMissing` of `tg-navigation-model.js`).
The client has only the items that are accessible, and so the message covers an item without access and one that has been renamed or removed, and, on phones, one that is only in the desktop menu.
What is shown is an empty page if the module has no other items for the user, the menu of the module if it has, or the main menu if there is no such module.

**Home** is the starting page of the new navigation:

- A greeting, with the active roles of the user (`Menu.roles`), whose descriptions are in tooltips.
- Favourites as cards in the order of the user, each with the mark of its module, its title and location, and the summaries of its centre, see *Home cards*.
  A card opens its item with the configuration that was last loaded, as panels do, and runs the centre if it shows values, see *Home cards*.
- Recent menu items with their locations, and recent records.
- The tile actions of the modules that have items for the user, grouped by module.

Recent menu items, recent records and actions are arranged by the width of Home, and so a pinned panel matters as much as the window:

- A column each from 1180 pixels, without the padding of Home.
- Two columns from 780 pixels: records go below menu items, and actions remain at the top on the right, where new users can find them.
- Otherwise, one column with actions at the end.
  Menu items and records are limited to the first five each, with *Show all* for the others, which lasts until the application is loaded again.

An application can give Home a background with `IWebUiBuilder.withHomeBackground(image, colour, cssImage)`, where all are optional:

```java
builder.withHomeBackground(Optional.of("/resources/images_menu/Equipment.svg"), Optional.of("#4485B1"), Optional.of("top:16px;background-position:top"));
```

- The image is shown behind the greeting, at the top right corner of the page, and fades out towards the left and the bottom.
  It covers an area of up to 620 by 230 pixels and is centred there, so an image with other proportions is cropped.
- `cssImage` adjusts the area of the image, and the position and the size of the image in it.
  The area is an absolutely positioned element with the image as its `background`, so these are the properties to use:

  | CSS | Effect |
  |---|---|
  | `background-position:center 40%` | Shows another part of an image that is cropped. |
  | `top:16px;background-position:top` | Starts the image 16 pixels below the title bar, without cutting its upper edge off. |
  | `top:16px;height:204px;background-position:right;background-size:contain` | Shows the whole image between the title bar and the cards. |
  | `right:24px` | Moves the image to the left, to be aligned with the cards. |

- The image is a web resource, whose path starts with `/resources/`.
  Vulcanisation adds its checksum to `checksums.json`, without which a service worker does not provide the image in deployment mode, so applications need to be vulcanised after a change of the image.
  The colour and the CSS come with `/app/configuration`, so a restart of the server is enough after a change of them.
  Any other image, e.g. one that `IUserPreferencesProvider` returns as `homeBackgroundImage` for some users, has to be among `externalResources` of `VulcanizingUtility.vulcanize`.
- The colour fills the whole page, and text on it becomes white, so it should be dark enough, e.g. `captionBgColor` of a module.
  Without a colour, the page is light grey and its text is dark.

**The palette** searches the menu items that the user can open, the tile actions of their modules, and recent records.
It opens over the page with F3, Ctrl+K or ⌘K, and with the search button of the title bar or the toolbar, in both navigations.
On phones, it takes the whole screen above the keyboard, and the button at its top left closes it.

- Without a query, it shows favourites, and then all recent items, favourites included, and recent records.
  A favourite opened recently is therefore listed in both sections; the Recent panel and Home list all recent items too.
- Menu items are followed by actions, and then by recent records.
  In each section, titles that start with the query go first, then those where another word does, then those that contain it, and then items and actions found by their module or group.
  Favourites precede other items that match equally well, and the rest is in the order of titles.
- Of records, only the recent ones are searched, and not the database.
  They are found by their keys, and then by their descriptions and the titles of their types, and those that match equally well remain in their order.
- A query with several words finds what has all of them, in any order: in the title, the module and group, or the description and the type of a record.
  Titles that have the query as it was typed go before those that have its words apart, and matches in other places follow.
- `*` and `%` stand for any characters, e.g. `ord*line` finds *Purchase Order Line*.
  Unlike in the filters of the Security Matrix, they do not need to cover the whole title.
- What matches the query has the background of matches in the autocompleter of entity editors, collectional editors and the Security Matrix: `--tg-search-match-background`, which `tg-highlighter.js` defines on the document, and `SEARCH_MATCH_BACKGROUND` for styles assigned in code.
- An item that is in several places of the menu is listed once, with its first place.
  An action that several modules have is listed once, under the first of them in the order of the user.
  Actions are the same if they have the same element, title and description, so actions that do different things should have different titles or descriptions.
- A chosen action runs once the palette has closed, in the same way as from a tile.
  If an action without a dialog takes a while, a line at the bottom of the title bar shows its progress.
  This is also the case for an action that is started in a panel which then closes.

**Keys:**

| Key | Action |
|---|---|
| F2 | Shows or hides the pinned panel or the drawer, the same as the hamburger button. Focus moves to the panel, where the arrow keys move between rows and Enter opens an item, and returns when the panel is hidden. In the classic navigation, opens the drawer of the module. |
| F3, Ctrl+K, ⌘K | Opens or closes the palette, in both navigations. |
| Up, Down, Enter, Esc | In the palette: selects a result, opens it, and closes the palette. |
| F10 | Opens Home, or the tiles in the classic navigation. |
| Esc | Closes the panel shown on hover, or the drawer. |

- While focus is in the drawer of a module in the classic navigation, only the arrow keys, Enter and Esc have an effect, as `paper-listbox` uses letters to move between items and lets no key through.
- The palette opens from any other place, including editors and dialogs, which remain as they are.
  It takes focus, which returns to where it was when the palette closes, and the page and dialogs do not receive keys meanwhile.
  On iOS, the keyboard appears only if the palette is opened while a `click` is being handled, so a button that requests it with `tg-palette-requested` should use `on-click` rather than `on-tap`.
- On macOS, Ctrl+K in a text field deletes the text to the end of the line, and does not open the palette there; ⌘K and F3 do.
- Applications should not use these keys for shortcuts of their own actions.

**Client components** (`/resources/navigation/`):

| File | Contents |
|---|---|
| `tg-navigation-model.js` | The navigation model and functions that produce its changed versions. They have no dependencies. |
| `tg-navigation-behavior.js` | `TgNavigationBehavior` of `tg-app-template`: holds the model, saves the settings, keeps recent items and records, and determines the current place in the menu. |
| `tg-navigation.js` | The strip with its two panels: hovering, pinning and focus. |
| `tg-navigation-drawer.js` | The drawer with the strip and a panel, which takes the place of `tg-navigation` where there is little space, see `TgNavigationBehavior._usesDrawer`. Both have the same properties, and methods `togglePanel`, `showModule` and `hideFloatingPanel`. |
| `tg-navigation-strip.js`, `tg-navigation-panel.js` | The strip, and a panel, which is the same element wherever it is: shown on hover, pinned, in the drawer, or in a dropdown of the classic navigation. |
| `tg-swipe.js` | `addRightSwipeListener`, which recognises the swipe from the left side that opens the drawer, and `isForContent`, which tells whether a movement belongs to what is under the finger. |
| `tg-panel-state-behavior.js` | `TgPanelStateBehavior`: what the panel shows and whether it is pinned, which the strip with panels and the drawer share, and which is kept in the local storage of the device. |
| `tg-navigation-lists.js` | The buttons with favourites, and recent items and records, in the toolbars of the classic navigation. |
| `tg-reordering-behavior.js` | `TgReorderingBehavior`: reordering of rows that are rendered from data, with native drag events. |
| `tg-title-bar.js`, `tg-user-menu.js` | The title bar of the application in the new navigation, and the user menu of both. If a title does not fit, the module is shortened before the page. |
| `tg-watermark-behavior.js` | `TgWatermarkBehavior` of the title bar and of the toolbars of the classic navigation: hides the watermark of the application where the title or a button needs its place, as the style of the watermark usually fixes it in the middle of the window. |
| `tg-home.js`, `tg-home-card.js` | Home, which `tg-app-menu` shows in place of tiles, and a card on it. |
| `tg-home-summaries.js` | `HomeSummaries`: when the values of cards are requested, and for how long they are kept, without dependencies on elements. `ageOf(time, now)` words the age of values. |
| `tg-recent-records.js` | `RecentRecords`: when the details of recent records are requested, and that they are kept only for records that are recent, without dependencies on elements. |
| `tg-recent-records-behavior.js` | `TgRecentRecordsBehavior` of the elements that show recent records: the panel, Home and the palette. |
| `tg-record-mark.js` | The mark of a record, which takes the place of the glyph of a module: two letters of the title of its type. |
| `tg-palette.js`, `tg-palette-model.js` | The palette, and functions that determine its results. |
| `tg-module-glyph.js`, `tg-tile-actions.js` | The glyph, and the tile actions of a module. With attribute `plain`, actions take the current colour rather than the icon style that is declared for the tile, and with `labelled`, they are shown with their titles. Method `run(action)` runs an action from code. |

`tg-app-template.navigation` is the model: `modules` in the order of the user with their entries, `items` by type, `favourites` and `recent` as types, recent `records`, and `classicNavigation`.
`itemsByTypes(navigation, navigation.favourites)` returns the items to show, and omits those that are not in the menu.
`recordsOf(navigation)` returns the records to show, and omits those whose details are not known yet.
The model is never changed in place, and reaches elements by binding.

A component that handles horizontal movements of a finger itself, e.g. by panning or dragging, has to declare this with CSS `touch-action`, such as `none` or `pan-y`.
Otherwise, the same movement to the right also opens the drawer.
Elements with Polymer's `on-track` have it already, and so do Leaflet maps; charts with the zoom or drag behaviours of d3 need nothing, as d3 does not let such events propagate.

Elements anywhere within `tg-app-template` request changes with events, which bubble to `TgNavigationBehavior`:

| Event | Detail |
|---|---|
| `tg-navigation-item-selected` | `item`, an item of the model, to be opened with the centre configuration that was last loaded for it, and `run`, which is `true` if its centre should also be run |
| `tg-navigation-record-selected` | `record` of the model, to be opened in a dialog over the current page |
| `tg-navigation-records-needed` | none; recent records have become visible, and their details are needed |
| `tg-navigation-home-tapped`, `tg-navigation-panel-toggled`, `tg-navigation-back-tapped` | |
| `tg-navigation-favourite-changed` | `menuItem`, `favourite` |
| `tg-navigation-favourites-reordered` | `menuItems` |
| `tg-navigation-order-changed` | `module`, `group`, `entryKeys`; without `module`, the order of modules |
| `tg-navigation-order-reset` | `module`; without it, the default order of modules is restored |
| `tg-navigation-group-collapsed` | `module`, `group`, `collapsed` |
| `tg-navigation-switched` | `classicNavigation` |
| `tg-navigation-action-selected` | `action`, a tile action (`ModuleMenu.actions`) to be run |
| `tg-palette-requested` | |

A change is shown at once and saved with the respective action, see *Menu settings of a user*.
Changes are saved one after another, and one that cannot be saved is reported and undone, while other changes remain, whether they were made before it or since.

Event `tg-action-spinner-changed` with `active` is fired by `tg-ui-action` when the spinner of an action without a dialog appears and disappears.
`TgNavigationBehavior` shows the progress line for those actions whose elements are not visible.

### Recent records

Recent lists the last 10 records that a user has opened, of the types that the application includes, in addition to menu items: the Recent panel, Home, the toolbar of the classic navigation, the drawer and the palette.
Each is shown with its key and description, the title of its entity type, and a mark with two letters of that title.

On the right is when the user opened the record last: the age within the same day, *yesterday*, the weekday, or the date from a week ago, with the date and time in the tooltip.
Saving a record counts as opening it.
A record that could not be opened is marked as *not accessible* instead.

A record opens in a dialog over the current page, as it does from a centre: the page, the address and the history of the browser remain as they are.
A compound master opens on its default menu item.
Only one recent record can be open at a time, and the user is asked to close its dialog before opening another one, which is also the same as in a centre.
A centre under the dialog is not refreshed when the record is saved, unless the centre has an event source.

**Including types.** Only the entity types that an application includes are recorded:

```java
builder.includeIntoRecentRecords(Set.of(WorkOrder.class, PurchaseOrder.class, Equipment.class));
```

- Include the types whose entities people return to in their work.
  Table codes and the details of one-to-many associations would take the places of more important records.
- The types need to be persistent, which is verified, and to have masters.
  An inclusion does not apply to subtypes.
- The method can be called several times, e.g. next to the registration of masters.
- If no types are included, nothing that is shown refers to records, and Recent has only menu items.
- Clients receive the types with `/app/configuration`, so a restart of the server is enough after a change.
  Records of a type that is no longer included disappear.

**What is recorded.** A persisted entity of an included type is recorded when a dialog shows it, whichever way it was opened: from a centre, an entity editor, a link or Recent itself.
This includes moving to another entity within the dialog, and a new entity once it has been saved.

- For a compound master, the record is the entity that the master is for, and not the entities of its menu items.
- Synthetic entities, and masters that are embedded in other views, such as insertion points and the cells of a grid, are not recorded.
- A new entity is not recorded if its companion returns yet another new entity upon saving, as the client does not receive the saved one then.

`tg-custom-action-dialog` is the only place that reports records, with these events on `window`, which `TgNavigationBehavior` handles:

| Event | Detail | When |
|---|---|---|
| `tg-record-shown` | `type`, the full name of the entity type, and `id` | The dialog shows a persisted entity, or the one that it shows has been saved. |
| `tg-record-refused` | `action` that was to open the dialog | The server has refused to provide the entity. A failure to reach the server is not reported. |

**On the device**, only the type and the id of each record, the time of opening, and a mark if the server has refused to open it are kept, in the local storage under `<user name>_recentRecords`, as a JSON array with the latest record first.
Keys and descriptions are not, as they may change, and may be confidential.

**`RecentRecordsResource`** provides the current keys and descriptions: `POST /recent_records` with

```json
{ "records": [{ "type": "fielden.work.WorkOrder", "id": 1042 }, { "type": "fielden.purchasing.PurchaseOrder", "id": 318 }] }
```

- The instance of a successful result is a list of entities with their keys and descriptions, in the order of the request.
  The client converts keys to strings as it does elsewhere, which matters for composite keys with dates and numbers.
- Records that are missing from the list are not available to the user: they were deleted, their type is not included or has no master, the user may not open the master, or the data filter (`IFilter`) hides them.
  See *Recent records* in `security/reference.md` for what is authorised.
- There is one query per entity type.
  The queries of a request together are limited to 10 seconds, or the value of the application property `recent.records.queryTimeBudgetInSeconds` (see *Time budget for queries* in `eql/reference.md`).
- A failure, such as exceeding this limit, is an unsuccessful result with an error status, and tells nothing about the records.
- A request may have at most 50 records (`RecentRecordsResource.MAX_RECORDS`), and one with more fails with status 400, see *Recent records* in `security/reference.md`.

**On the client**, the details are requested when Recent becomes visible, and when a record is added while it is visible:

- Only the records whose details are older than a minute, or that have been opened or saved since, are requested.
  The former details are shown meanwhile.
- Records that are not available to the user are removed, also from the local storage, so they do not take places.
- Details are kept in the memory of the tab only for records that are recent: those of records that are no longer recent are removed as soon as the recent records change, whether in this tab or in another one of the device, and those of records that are not available once the server has said so.
- If the request fails, nothing is removed, and *Records* has a note with *Try again*, without a toast.
- A record that the server refuses to open, e.g. because its producer does not let the user edit it, is marked as *not accessible*.
  The mark remains until the record is opened successfully, or is replaced by more recent ones.

### Menu settings of a user

A user can reorder modules, groups and items, collapse groups, keep favourites, and choose between the new and the classic navigation.
These settings are stored on the server, and shared by all devices of the user.

| Entity | Key | Settings |
|---|---|---|
| `UserMenuSettings` | user | `classicNavigation`; the new navigation is the default |
| `UserMenuSection` | user, section | `entryOrder` and `collapsed` of the strip of modules (`*`), a module (`Work Orders`) or a group (`Work Orders > Administration`), see `MenuSection` |
| `UserFavouriteMenuItem` | user, menu item | `ordinal` |

Entries are identified by keys:

- An item is identified by the simple name of the type that names its access token, e.g. `MiWorkOrder` (`ModuleMenuItem.itemType`), so its settings survive changes of its title.
  Renaming that type loses them, unless a release script renames the type in `USERFAVOURITEMENUITEM_.MENUITEM_` and `USERMENUSECTION_.ENTRYORDER_`.
- Modules and groups are identified by their titles.
  A renamed module or group is treated as a new one: it goes last in a saved order, and its own contents return to the default order.

**Reading.** The settings are served with the menu by `MenuProducer`, which is the only place that applies them to the menu that is served.
Modules, groups and items are in the default order, which is the order of the classic menu, and the settings are provided by additional properties:

- `position` of each `ModuleMenu` and `ModuleMenuItem`: its place among its siblings in the order of the user, starting from 0.
  Entries that are missing from the saved order, e.g. newly accessible ones, go last.
- `collapsed` of each group.
- `favourites` of `Menu`: the item types of favourites in their order, limited to the items of this menu.
  The mobile menu usually has fewer items, and an item that is no longer accessible is left out until it is accessible again.
  Reordering favourites on a phone therefore rearranges those that the phone has, while the others stay in their places.
- `classicNavigation` of `Menu`.

**Saving.** Clients save each change with an action entity, as any other entity is saved (`POST /entity/<type>/new`).
The actions affect only the current user.

| Action | Properties | Effect |
|---|---|---|
| `MenuOrderSaveAction` | `module`, `group`, `entryKeys` | Saves the order of modules (without `module`), of the entries of a module, or of the items of a group. Without `entryKeys`, the default order is restored; for a module, this includes its groups. |
| `MenuGroupCollapseAction` | `module`, `group`, `collapsed` | Collapses or expands a group. |
| `MenuFavouriteAction` | `menuItem`, `favourite` | Adds an item to the end of favourites, or removes it. |
| `MenuFavouritesOrderAction` | `menuItems` | Reorders favourites. |
| `MenuNavigationAction` | `classicNavigation` | Chooses the navigation. |

A request needs neither a preceding retrieval nor a context: a `SavingInfoHolder` with the changed properties is sufficient, e.g.

```json
{ "@id": "ua.com.fielden.platform.entity.functional.centre.SavingInfoHolder#1", "id": null, "key": "NO_KEY", "version": 0,
  "modifHolder": { "id": null, "version": 0, "menuItem": { "val": "MiWorkOrder", "origVal": null }, "favourite": { "val": true, "origVal": null } } }
```

As for any other action, a failure is an unsuccessful result with status 200.
Saving an order, collapsing a group and adding a favourite fail for what the user cannot access, see *Main Menu Item Access* in `security/reference.md`.
An order that has entries which are no longer accessible is refused as a whole (`ERR_NO_ENTRIES`, or `ERR_NO_MODULES` for the order of modules), and the message names them by their titles (`AccessibleMenuProvider.entryTitles`), which the client has shown.

A new order needs only the entries that the user sees: the others, such as those that only the desktop menu has, stay in their places.
The order of modules, groups and items is therefore shared by the desktop and the mobile menus for as long as their modules and groups have the same titles.
A module with another title in the mobile menu has an order of its own.

**Other tabs and devices.** A tab shows the settings saved elsewhere once it loads the menu again (`TgNavigationBehavior._reloadMenu`), as `tg-app-template` does when the application is loaded:

- once another tab of the user on the device has saved a setting other than the choice of navigation: at once if the tab is shown, and once it is shown otherwise.
  The tab that has saved the setting writes the key `<user>_menuSettingSaved` of the local storage and removes it at once, and the browser reports that with `storage` events to the other tabs.
- whenever the tab is shown after being hidden for a minute or more (`MENU_RELOAD_AFTER_HIDDEN`), which brings settings saved on other devices, and changes of access, such as revoked tokens.
- once a change of the tab has been refused and undone, as the tab may show what is no longer accessible, e.g. an item whose token has been revoked, which then disappears, so that the change can be made again without it.

The menu loaded again replaces the items, favourites, order and collapsed groups of the navigation model, and the changes of the tab that are still being saved are applied to it again (`withMenu` of `tg-navigation-model.js`).
It can remove items, e.g. those whose tokens have been revoked, but adds none: the pages of modules are created from `menuConfig` when the application is loaded, so a tab has no page for an item that has become accessible since, and such an item, with its favourite, appears once the application is loaded again.
The choice of the classic or the new navigation is not taken from it: a tab keeps the navigation that it was loaded with until the application is loaded again, so that people can compare the two navigations side by side.
`menuConfig`, from which `tg-app-template` creates the pages of modules, is not replaced, so the classic menus of module pages keep the items that they were loaded with.
A menu that cannot be loaded, e.g. without a connection, leaves the tab as it is, and is loaded once the tab is shown again; the menu of another user, as when another user has signed in on the device in another tab, is disregarded.
Recent items and records, which tabs keep in the local storage, are shown by other tabs of the device at once, as `storage` events report them too.
A menu item becomes the latest of recent ones when a tab opens it, which includes loading the application with that item, but not when the model of a tab where it remains open changes (`_currentPlaceChanged`).
Tabs with different items therefore do not reorder recent items in response to one another.

**Seeding.** An application can provide users with initial favourites, e.g. by role, or from the most used items of each user:

```java
final UserFavouriteMenuItemCo co$Favourite = co$(UserFavouriteMenuItem.class);
co$Favourite.seedFavourites(user, List.of("MiWorkOrder", "MiPurchaseOrder"));
```

Favourites are seeded only for a user who has none, so the method can be called repeatedly, except that it restores the initial favourites for a user who has removed all of them.

The tables are created by the scripts `20261213-#2915-*.sql` in `platform-db-evolution`.
Deleting a user (`UserDao.batchDelete`) deletes the settings of that user.

### Home cards

On Home, a favourite menu item is shown as a card with the summaries of its centre.
Mark the summaries to show on the card with `.showOnHome()`, which follows the declaration of a summary:

```java
.addProp(PurchaseOrder_.costReceived()).minWidth(80)
    .withSummary("cost_received_total_", "SUM(costReceived)", "Sum:Cost Received Total.").showOnHome()
```

- Without marks, the card shows the first three summaries in the order of declaration (`HomeSummary.MAX_UNMARKED`), and the number of matching entities if the centre has no summaries.
  Mark summaries where the first three do not represent the centre.
- A summary is labelled with the title of its column followed by its own title, e.g. *Cost Received Sum*.
  The number of all records (`COUNT(SELF)`), and a summary whose title already contains the title of its column, are labelled with their own titles alone.
  `HomeSummary` is the only place with these rules.

`MenuItemSummaryResource` provides the values for a card: `GET /menu_item_summary/<itemType>`, e.g. `/menu_item_summary/MiPurchaseOrder`.

- The values are computed for the configuration that the centre would open with on the device profile of the request, including unsaved changes of criteria (`PreferredCentreReader`).
- Only the number of matching entities and the summaries are computed, with one query if the centre declares a summary `COUNT(SELF)`, whether or not it is shown, or has no summaries to show, and two otherwise.
  Entities are not retrieved, and no saved state of the centre is changed.
- The queries that compute the count and the summaries of a card together are limited to 10 seconds, or the value of the application property `home.summaries.queryTimeBudgetInSeconds` (see *Time budget for queries* in `eql/reference.md`).
- The values are not cached by the server.
  Requests are independent and idempotent, so a client may cache the values, and repeat or abandon requests.

The instance of a successful result is a map:

| Key | Value |
|---|---|
| `itemType` | The type that identifies the menu item. |
| `configTitle` | The title of the configuration, `null` for the default one. |
| `count` | The number of matching entities. |
| `summaries` | The summaries to show; empty for a centre without summaries. Each has `alias`, `columnTitle` and `title` (the parts of the label, the former may be `null`), `desc` (the tooltip), `value`, `type`, `precision` and `scale` (`null` where the default applies). A client formats `value` as the summary row of the centre does. |
| `minAutoRefreshInterval` | The minimum interval between automatic refreshes of the centre in seconds, `null` if it has none. |
| `noValuesReason`, `noValuesMessage` | Present instead of the above, other than `itemType` and `configTitle`, if there are no values to show for an expected reason. |

| Reason | When |
|---|---|
| `NO_CENTRE` | The item opens a master or a custom view. |
| `ACCESS_DENIED` | The user has no access to the item, or to a property with a criterion. |
| `INVALID_CRITERIA` | The criteria are not valid, e.g. a required one is missing. |
| `GENERATED_DATA` | The centre has a generator (`.withGenerator(...)`), and running it would replace the data of the last run. |
| `TIME_BUDGET_EXCEEDED` | The queries did not complete in time. |

Errors are reported as by other resources, with an unsuccessful result and an error status: 404 if there is no such item in the main menu, and 500 for an unexpected failure.

**On the client**, `tg-home` requests the values of the cards for items that open a centre:

- Requests are sent once Home has been rendered, two at a time, in the order of cards.
  They are aborted when the user leaves Home.
- Values that were obtained over a minute ago are computed again when the user returns to Home from another page, or to the browser tab with Home.
  The values of an item that has been opened meanwhile are forgotten, as its criteria or configuration may have changed.
- The values for a centre with an event source (`.hasEventSource(...)`) are refreshed when an event tells that its data have changed, without a prompt and only while Home is visible.
  Otherwise, they are refreshed upon returning to Home.
  Events are handled after their `minDelay` and `delay`, and not sooner than the minimum interval of the centre (`.withMinAutoRefreshInterval(...)`) after the values were last computed, or 2 minutes if the centre has none.
  Values that exceeded the time budget are not refreshed in this way.
- The user can refresh a card, or all cards with the button next to *Favourites*, at any time.
- The card shows when its values were computed: *just now*, or the number of minutes, hours or days ago, with the time in the tooltip.
- Values remain on the card while they are being computed again, with *updating…* in place of their age.
  They also remain, with an icon next to their age, if that fails or exceeds the time budget.
  They give way to a note for any other reason for their absence, e.g. if the user no longer has access.
- A value is formatted with `tg_valueToString` of the reflector, which is the conversion that the summary row uses, for a type and a scale rather than for a property of an entity type.
- The first summary is the main value of the card.
  The title of the configuration is shown unless it is the default one.

**Opening.** A card opens its centre in the same way as panels, recent items and the palette do.
If the centre is not open yet, its configuration is loaded, and is then run if it is set to run automatically.
If it is open, it is shown as the user left it.

In addition, a card that shows values runs the centre, so that the user sees the records behind the values:

- The centre is run even if its configuration is not set to run automatically; that setting is not changed.
- A centre that is open already is run again, so that its results correspond to the card, unless it is being run, or there are unsaved changes in its grid.
- Values that could not be refreshed within the time budget are an exception: the card only opens the centre, as running it is likely to take long too.

A card without values only opens the centre, as running it could fail (`INVALID_CRITERIA`), replace generated data (`GENERATED_DATA`), or take too long (`TIME_BUDGET_EXCEEDED`).
This is also the case while the values are being computed for the first time, and if they could not be obtained.

If there are no values to show, a card has a short note with `noValuesMessage` as its tooltip.
Where the time budget was exceeded, and where a request has failed, the note has *Try again*; failures are not reported with toasts.
A card without a centre has neither values nor a note.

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

**Result property options:** `.order(n).asc()/.desc()`, `.width(px)/.minWidth(px)`, `.withSummary(alias, eqlExpr, titleAndDesc)` (optionally followed by `.showOnHome()`, see *Home cards*), `.withAction(config)`, `.withWordWrap()`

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
  - Its data is sent to all connected clients, whatever their users may access.
    So it should only tell what has changed by its ID (`id`, optional), and when to respond (`minDelay` and `delay`, in milliseconds), and have no other values of entities.
    Clients request the values that they need, e.g., by refreshing a centre, which is subject to authorisation.
- `SseServlet` — separate Jetty server (default port 8092), configurable via `sse.*` properties.
  An application creates it with `SseServlet.createSseService`, and starts it along with itself, as `TgTestApplicationConfiguration` of the TG test application does.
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
- Home cards of centres with an event source are refreshed upon its events too, see *Home cards*.
  Every client with such a card on a visible Home sends a request, at most once in the minimum interval, so centres with frequent events or costly summaries should have one.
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
- `message`: `text` (emphasised first line), optional `detail` (second line), optional `actions` (markup, where an element with `data-tap="key"` invokes `handlers[key]` with the tap event and that element), `handlers`, and `id` (defaults to `text`).
- A handler that stops the page, such as a reload with the confirmation of the browser, waits for `rippleFaded(element)` of `tg-polymer-utils.js`, as the ripple of its action would otherwise freeze midway; `Reload` of the update prompt does so.
- Markup is assigned with `setHtmlOrText`, so a value with restricted tags is displayed as plain text.
- Messages stack: the most recent is displayed, and `dismissStickyMessage()` (invoked from a `Close` or `Later` handler) reveals the one beneath.
  A message whose `id` is already displayed or waiting replaces that one in its place, e.g. the update prompt (`id` `application-update`) upon a yet newer deployment.
- Actions carry class `action` plus `primary` (with `raised` on a `paper-button`) or `secondary`; the calling module imports `paper-button.js` itself.
