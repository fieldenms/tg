# Navigation prototype

An interactive prototype of the navigation described in issue #2915: menu-item `CanAccess` tokens in the Security Matrix, the module strip with hover and pinned panels, favourites, recent items, Home, the palette, the classic menu and the mobile layout.
It reuses the menu, centres, compound-master menus, icons and security tokens of a typical complex TG-based application.
All data values are mocked.

## Running

Serve this directory over HTTP and open it in a browser:

```bash
cd platform-doc/doc/web-ui-navigation/prototype
python3 -m http.server 8765
```

Then open <http://localhost:8765/>.
Opened directly as a file, the page runs, but the module glyphs are not shown, because browsers do not load CSS masks from `file://` URLs.

The **Prototype** button at the bottom right switches the persona, device (desktop or mobile) and navigation (new or classic), and resets the prototype.
State is kept in the browser’s local storage.

## Linking to a view

URL parameters open a specific view, e.g. `?as=sue&device=mobile`, followed by a hash route such as `#/matrix`.

| Parameter | Values | Effect |
|---|---|---|
| `as` | `sue`, `tom`, `mia`, `raj`, `wil`, `fay`, `ada` | Persona |
| `device` | `desktop`, `mobile` | Device |
| `nav` | `new`, `classic` | Navigation for the persona |
| `panel` | `closed` | Starts with the pinned panel closed |
| `hover` | `mod:<n>` (module position in the menu, from 0), `fav`, `recent` | Shows that hover panel |
| `pal` | text | Opens the palette with the text as the query |
| `mxq` | text | Security Matrix token filter |
| `mxtpl` | template names, comma-separated, e.g. `MAIN_MENU_ITEM_ACCESS` | Security Matrix template filter |
| `expand` | a module token, e.g. `WorkOrderModuleToken` | Expands that module token in the Security Matrix |
| `static` | — | Turns off transitions and animations, for screenshots |

## Files

- `index.html`, `app.js`, `styles.css`: the prototype.
- `data.js`: the menu, centres, compound-master menus, tile actions and aggregated usage figures.
- `tokens.js`: the security tokens per module token.
- `img/`: module illustrations; `glyphs/`: module glyphs.
