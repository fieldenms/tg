import '/resources/polymer/@polymer/polymer/polymer-legacy.js';

import { areModulesReordered, createNavigation, locate, parseRecent, withClassicNavigation, withDefaultOrder, withFavourite, withFavourites, withGroupCollapsed, withOrder, withRecentItem } from '/resources/navigation/tg-navigation-model.js';
import { processResponseError } from '/resources/reflection/tg-ajax-utils.js';
import { UnreportableError } from '/resources/components/tg-global-error-handler.js';
import { isMobileApp, localStorageKey } from '/resources/reflection/tg-polymer-utils.js';

const ACTION_PACKAGE = 'ua.com.fielden.platform.menu';

/**
 * The subject of the local storage key for the types of recently opened items.
 */
const RECENT_ITEMS = 'recentMenuItems';

/**
 * The navigation of `tg-app-template`: holds the navigation model, and handles the events of the elements that present it.
 *
 * `navigation`, the model, is the place where favourites, recently opened items, the order of the menu and collapsed groups are found, see `tg-navigation-model.js`.
 * Elements receive it by binding, and request changes with events, which they fire from anywhere within `tg-app-template`:
 *
 * | Event | Detail | Effect |
 * |---|---|---|
 * | `tg-navigation-item-selected` | `item` of the model | Opens the item with the centre configuration that was last loaded for it. |
 * | `tg-navigation-home-tapped` | | Opens Home. |
 * | `tg-navigation-panel-toggled` | | Shows or hides the pinned panel. |
 * | `tg-navigation-favourite-changed` | `menuItem`, `favourite` | Adds the item of type `menuItem` to favourites, or removes it. |
 * | `tg-navigation-favourites-reordered` | `menuItems` | Reorders favourites. |
 * | `tg-navigation-order-changed` | `module`, `group`, `entryKeys` | Reorders modules (without `module`), the entries of a module, or the items of a group. |
 * | `tg-navigation-order-reset` | `module` | Restores the default order of a module, or of modules (without `module`). |
 * | `tg-navigation-group-collapsed` | `module`, `group`, `collapsed` | Collapses or expands a group. |
 * | `tg-navigation-switched` | `classicNavigation` | Chooses the classic or the new navigation. |
 * | `tg-navigation-action-selected` | `action`, an entity of type `Action` | Runs a tile action. |
 * | `tg-palette-requested` | | Opens the palette. |
 *
 * A change is shown at once, and saved by one of the actions described in *Menu settings of a user* of `platform-doc/claude/web-ui/reference.md`.
 * If it cannot be saved, the error is reported, and the change is undone, see `_changeNavigation`.
 * Recently opened items are kept in the local storage of the device.
 *
 * The new navigation is used unless the user has chosen the classic one, see `_newNavigation`.
 * It is not available on phones.
 */
export const TgNavigationBehavior = {

    properties: {
        /**
         * The navigation model, which is created once the menu is loaded.
         */
        navigation: Object,

        _newNavigation: {
            type: Boolean,
            computed: '_calcNewNavigation(navigation)'
        },

        /**
         * The place in the menu that is currently open: `module` and `item`, both of which may be missing.
         */
        _currentPlace: {
            type: Object,
            computed: '_calcCurrentPlace(navigation, _route.path)',
            observer: '_currentPlaceChanged'
        },

        /**
         * The tile actions that have been run with event `tg-navigation-action-selected`, as `tg-tile-actions` expects them.
         * An action is added once, and remains, as it is bound to its dialog for as long as that is open.
         */
        _selectedActions: {
            type: Array,
            value: () => []
        },

        /**
         * The titles of the pages that are selected in modules, by the keys of modules, as they were reported by `tg-view-with-menu`.
         */
        _pages: {
            type: Object,
            value: () => ({})
        }
    },

    observers: ['_menuLoaded(menuConfig)'],

    listeners: {
        'tg-navigation-item-selected': '_openItem',
        'tg-navigation-home-tapped': '_showMainMenu',
        'tg-navigation-panel-toggled': '_togglePanel',
        'tg-navigation-favourite-changed': '_changeFavourite',
        'tg-navigation-favourites-reordered': '_reorderFavourites',
        'tg-navigation-order-changed': '_changeOrder',
        'tg-navigation-order-reset': '_resetOrder',
        'tg-navigation-group-collapsed': '_collapseGroup',
        'tg-navigation-switched': '_switchNavigation',
        'tg-navigation-action-selected': '_runTileAction',
        'tg-palette-requested': '_openPalette',
        'tg-navigation-resized': '_navigationResized',
        'tg-module-menu-requested': '_pinModule',
        'tg-page-title-changed': '_pageTitleChanged'
    },

    created: function () {
        this._settingsSaved = Promise.resolve();
        // The model as the server has it, and the changes that are yet to be saved, see `_changeNavigation`.
        this._savedNavigation = null;
        this._unsavedChanges = [];
    },

    // The model

    _menuLoaded: function (menuConfig) {
        if (menuConfig) {
            this._savedNavigation = createNavigation(menuConfig, parseRecent(localStorage.getItem(localStorageKey(RECENT_ITEMS))));
            this.navigation = this._savedNavigation;
        }
    },

    _calcNewNavigation: function (navigation) {
        return !!navigation && !navigation.classicNavigation && !isMobileApp();
    },

    _calcCurrentPlace: function (navigation, path) {
        return navigation ? locate(navigation, path) : {};
    },

    /**
     * Opening an item makes it the latest of recent ones, however it has been opened.
     */
    _currentPlaceChanged: function (_currentPlace) {
        const item = _currentPlace && _currentPlace.item;
        if (item && item.key && item.key !== this.navigation.recent[0]) {
            const key = localStorageKey(RECENT_ITEMS);
            // The application may be open in several tabs, and so the saved items are read anew.
            const recent = parseRecent(localStorage.getItem(key));
            // Recent items are not saved on the server, so undoing other changes should not affect them.
            this._savedNavigation = withRecentItem(this._savedNavigation, recent, item.key);
            this.navigation = withRecentItem(this.navigation, recent, item.key);
            localStorage.setItem(key, JSON.stringify(this.navigation.recent));
        }
    },

    // Title

    _pageTitleChanged: function (event) {
        const { module, page, title, desc } = event.detail;
        this._pages = { ...this._pages, [module]: { page, title, desc } };
    },

    /**
     * Returns the selected page of the current module if it is the page for the current item, which is not the case while the page is being changed.
     */
    _currentPage: function (_currentPlace, _pages) {
        const { module, item } = _currentPlace || {};
        const page = item && _pages[module.key];
        return page && decodeURIComponent(item.path) === `${module.key}/${decodeURIComponent(page.page)}` ? page : null;
    },

    _calcModuleTitle: function (_currentPlace) {
        return _currentPlace && _currentPlace.item ? _currentPlace.module.key : '';
    },

    _calcPageTitle: function (_currentPlace, _pages) {
        const { module, item } = _currentPlace || {};
        const page = this._currentPage(_currentPlace, _pages);
        return page ? page.title : item ? item.title : module ? module.key : 'Home';
    },

    _calcPageDesc: function (_currentPlace, _pages) {
        const page = this._currentPage(_currentPlace, _pages);
        return page ? page.desc : '';
    },

    _calcCurrentModule: function (_currentPlace) {
        return _currentPlace && _currentPlace.module ? _currentPlace.module.key : null;
    },

    _calcCurrentPath: function (_currentPlace) {
        return _currentPlace && _currentPlace.item ? _currentPlace.item.path : null;
    },

    /**
     * The type of the menu item that is currently open.
     */
    _calcOpenedItem: function (_currentPlace) {
        return _currentPlace && _currentPlace.item ? _currentPlace.item.key : null;
    },

    _areModulesReordered: function (navigation) {
        return !!navigation && areModulesReordered(navigation);
    },

    // Moving around

    /**
     * Returns the element with the strip and the panels, which exists only in the new navigation.
     */
    _navigationElement: function () {
        return this.shadowRoot.querySelector('tg-navigation');
    },

    _openItem: function (event) {
        const path = event.detail.item.path;
        if (path !== this._calcCurrentPath(this._currentPlace)) {
            // Restores the configuration that was last loaded, the same as for the menu search, see `_onMenuSearchItemSelected`.
            this._pendingMenuSearchPath = path;
            this._showView({ detail: path });
        }
    },

    _openPalette: function () {
        const navigationElement = this._navigationElement();
        if (navigationElement) {
            navigationElement.hideHoverPanel();
        }
        this.$.palette.open();
    },

    _runTileAction: function (event) {
        const { action } = event.detail;
        if (!this._selectedActions.includes(action)) {
            this.push('_selectedActions', action);
        }
        this.$.selectedActions.run(action);
    },

    _togglePanel: function () {
        this._navigationElement().togglePinnedPanel();
    },

    _pinModule: function (event) {
        const navigationElement = this._navigationElement();
        if (navigationElement) {
            navigationElement.pinModule(event.detail.module);
        }
    },

    _navigationResized: function () {
        this.notifyResize();
    },

    // Settings

    _changeFavourite: function (event) {
        const { menuItem, favourite } = event.detail;
        this._changeNavigation(navigation => withFavourite(navigation, menuItem, favourite), 'MenuFavouriteAction', { menuItem, favourite });
    },

    _reorderFavourites: function (event) {
        const { menuItems } = event.detail;
        this._changeNavigation(navigation => withFavourites(navigation, menuItems), 'MenuFavouritesOrderAction', { menuItems });
    },

    _changeOrder: function (event) {
        const { module, group, entryKeys } = event.detail;
        this._changeNavigation(navigation => withOrder(navigation, module, group, entryKeys), 'MenuOrderSaveAction', { module, group, entryKeys });
    },

    _resetOrder: function (event) {
        const { module } = event.detail;
        this._changeNavigation(navigation => withDefaultOrder(navigation, module), 'MenuOrderSaveAction', { module, entryKeys: [] });
    },

    _collapseGroup: function (event) {
        const { module, group, collapsed } = event.detail;
        this._changeNavigation(navigation => withGroupCollapsed(navigation, module, group, collapsed), 'MenuGroupCollapseAction', { module, group, collapsed });
    },

    _switchNavigation: function (event) {
        const { classicNavigation } = event.detail;
        this._changeNavigation(navigation => withClassicNavigation(navigation, classicNavigation), 'MenuNavigationAction', { classicNavigation });
        this.async(() => this.notifyResize(), 1);
    },

    /**
     * Shows the model that results from `change`, a function from a model to the changed one, and saves the change with the action.
     *
     * If this fails, the model returns to what the server has, followed by the other changes that are yet to be saved.
     * Both are known here, as changes are saved in the order they were made, which the retained functions are applied in.
     * This is preferred to loading the settings again, which is not possible without a connection, one of the reasons for a failure.
     */
    _changeNavigation: function (change, actionType, values) {
        this._unsavedChanges.push(change);
        this.navigation = change(this.navigation);
        this._saveSetting(actionType, values).then(
            () => this._savedNavigation = this._unsavedChanges.shift()(this._savedNavigation),
            () => {
                this._unsavedChanges.shift();
                this.navigation = this._unsavedChanges.reduce((navigation, change) => change(navigation), this._savedNavigation);
            });
    },

    /**
     * Saves an action entity of the specified type with `values` of its properties, after those that are already being saved, so that they take effect in the same order.
     * Returns a promise that is rejected if the action has failed, which by then has been reported to the user.
     */
    _saveSetting: function (actionType, values) {
        const saved = this._settingsSaved.then(() => this._runAction(`${ACTION_PACKAGE}.${actionType}`, values));
        this._settingsSaved = saved.catch(() => {});
        return saved;
    },

    _runAction: function (actionType, values) {
        const modifiedProperties = { id: null, version: 0 };
        Object.entries(values).forEach(([property, value]) => modifiedProperties[property] = { val: value, origVal: null });

        const saver = this.$.menuSettingSaver;
        saver.url = `/entity/${actionType}/new`;
        saver.body = JSON.stringify(this._serialiser().serialise(this._reflector().createSavingInfoHolder(null, modifiedProperties)));
        return saver.generateRequest().completes.then(
            request => {
                const result = this._serialiser().deserialise(request.response);
                if (this._reflector().isError(result)) {
                    this.toaster && this.toaster.openToastForErrorResult(result, true);
                    throw new UnreportableError(result.message);
                }
            },
            ({ request, error }) => {
                processResponseError(request, error, this._reflector(), this._serialiser(), null, this.toaster);
                throw error;
            });
    }
};
