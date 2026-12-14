import '/resources/polymer/@polymer/polymer/polymer-legacy.js';

import { areModulesReordered, createNavigation, locate, parseRecent, parseRecentRecords, withClassicNavigation, withDefaultOrder, withFavourite, withFavourites, withGroupCollapsed, withOrder, withoutRecentRecords, withRecentItem, withRecentRecord, withRecordDetails, withRefusedRecord } from '/resources/navigation/tg-navigation-model.js';
import { RecentRecords } from '/resources/navigation/tg-recent-records.js';
import { addRightSwipeListener } from '/resources/navigation/tg-swipe.js';
import { processResponseError } from '/resources/reflection/tg-ajax-utils.js';
import { UnreportableError } from '/resources/components/tg-global-error-handler.js';
import { isIos, isMobileApp, localStorageKey } from '/resources/reflection/tg-polymer-utils.js';

const ACTION_PACKAGE = 'ua.com.fielden.platform.menu';

/**
 * The subject of the local storage key for the types of recently opened items.
 */
const RECENT_ITEMS = 'recentMenuItems';

/**
 * The subject of the local storage key for recently opened records.
 */
const RECENT_RECORDS = 'recentRecords';

/**
 * The names of the entity types that the application includes into recent records.
 */
const typesOfRecentRecords = () => window.TG_APP && window.TG_APP.typesIncludedIntoRecentRecords || [];

/**
 * The navigation of `tg-app-template`: holds the navigation model, and handles the events of the elements that present it.
 *
 * `navigation`, the model, is the place where favourites, recently opened items, the order of the menu and collapsed groups are found, see `tg-navigation-model.js`.
 * Elements receive it by binding, and request changes with events, which they fire from anywhere within `tg-app-template`:
 *
 * | Event | Detail | Effect |
 * |---|---|---|
 * | `tg-navigation-item-selected` | `item` of the model, and `run` | Opens the item with the centre configuration that was last loaded for it, and runs the centre if `run`. |
 * | `tg-navigation-record-selected` | `record` of the model | Opens the record in a dialog over the current page. |
 * | `tg-navigation-records-needed` | | Obtains the details of recent records, unless they are up to date. |
 * | `tg-navigation-home-tapped` | | Opens Home. |
 * | `tg-navigation-panel-toggled` | | Shows or hides the pinned panel, or the drawer where it is used. |
 * | `tg-navigation-back-tapped` | | Goes back, or only closes the drawer if it is opened. |
 * | `tg-navigation-favourite-changed` | `menuItem`, `favourite` | Adds the item of type `menuItem` to favourites, or removes it. |
 * | `tg-navigation-favourites-reordered` | `menuItems` | Reorders favourites. |
 * | `tg-navigation-order-changed` | `module`, `group`, `entryKeys` | Reorders modules (without `module`), the entries of a module, or the items of a group. |
 * | `tg-navigation-order-reset` | `module` | Restores the default order of a module, or of modules (without `module`). |
 * | `tg-navigation-group-collapsed` | `module`, `group`, `collapsed` | Collapses or expands a group. |
 * | `tg-navigation-switched` | `classicNavigation` | Chooses the classic or the new navigation. |
 * | `tg-navigation-action-selected` | `action`, an entity of type `Action` | Runs a tile action. |
 * | `tg-palette-requested` | | Opens the palette. |
 * | `tg-action-spinner-changed` | `active` | Shows the progress of an action without a dialog, if the element of the action is not visible itself. |
 *
 * A change is shown at once, and saved by one of the actions described in *Menu settings of a user* of `platform-doc/claude/web-ui/reference.md`.
 * If it cannot be saved, the error is reported, and the change is undone, see `_changeNavigation`.
 * Recently opened items and records are kept in the local storage of the device.
 *
 * Records are reported by dialogs with events `tg-record-shown` and `tg-record-refused`, see `tg-custom-action-dialog`.
 * Dialogs are outside of `tg-app-template`, and so these events are listened to on `window`.
 * Only records of the types that the application includes are kept, see `IWebUiBuilder.includeIntoRecentRecords`.
 *
 * The new navigation is used unless the user has chosen the classic one, see `_newNavigation`.
 * It has a strip with panels beside the page, or a drawer over the page where there is little space, see `_usesDrawer`.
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

        _mobile: {
            type: Boolean,
            value: isMobileApp
        },

        /**
         * Determines whether a swipe to the right goes back, and so should not open the drawer.
         */
        _ios: {
            type: Boolean,
            value: isIos
        },

        /**
         * Determines whether the window is narrow, as on a tablet in portrait orientation.
         */
        _narrow: {
            type: Boolean,
            value: false
        },

        /**
         * Determines whether the new navigation has a drawer (`tg-navigation-drawer`) rather than a strip with panels beside the page (`tg-navigation`).
         * Phones always have it, as in landscape orientation they are wide but low.
         */
        _usesDrawer: {
            type: Boolean,
            computed: '_calcUsesDrawer(_mobile, _narrow)',
            observer: '_usesDrawerChanged'
        },

        /**
         * The state of the panel, which the drawer and the strip with panels share, see `TgPanelStateBehavior`.
         */
        _panelState: Object,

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
         * The elements of actions without dialogs that are in progress and not visible themselves.
         */
        _hiddenActions: {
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
        'tg-navigation-record-selected': '_openRecord',
        'tg-navigation-records-needed': '_loadRecordDetails',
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
        'tg-navigation-back-tapped': '_goBack',
        'tg-navigation-resized': '_navigationResized',
        'tg-module-menu-requested': '_pinModule',
        'tg-page-title-changed': '_pageTitleChanged',
        'tg-action-spinner-changed': '_actionSpinnerChanged'
    },

    created: function () {
        this._settingsSaved = Promise.resolve();
        // The model as the server has it, and the changes that are yet to be saved, see `_changeNavigation`.
        this._savedNavigation = null;
        this._unsavedChanges = [];
        this._recordShown = this._recordShown.bind(this);
        this._recordRefused = this._recordRefused.bind(this);
        this._recentRecords = new RecentRecords({
            request: records => this._requestRecordDetails(records),
            changed: () => this._changeBoth(navigation => withRecordDetails(navigation, this._recentRecords.details, this._recentRecords.state)),
            dropped: records => this._changeRecords((navigation, saved) => withoutRecentRecords(navigation, saved, records))
        });
        addRightSwipeListener(this, () => !this._ios && this._isDrawerShown(this._newNavigation, this._usesDrawer), () => this._navigationElement().showPanel());
    },

    attached: function () {
        window.addEventListener('tg-record-shown', this._recordShown);
        window.addEventListener('tg-record-refused', this._recordRefused);
    },

    detached: function () {
        window.removeEventListener('tg-record-shown', this._recordShown);
        window.removeEventListener('tg-record-refused', this._recordRefused);
    },

    // The model

    _menuLoaded: function (menuConfig) {
        if (menuConfig) {
            this._savedNavigation = createNavigation(
                menuConfig,
                parseRecent(localStorage.getItem(localStorageKey(RECENT_ITEMS))),
                parseRecentRecords(localStorage.getItem(localStorageKey(RECENT_RECORDS))),
                typesOfRecentRecords().length > 0
            );
            this.navigation = this._savedNavigation;
        }
    },

    _calcNewNavigation: function (navigation) {
        return !!navigation && !navigation.classicNavigation;
    },

    _calcUsesDrawer: function (_mobile, _narrow) {
        return _mobile || _narrow;
    },

    _isStripShown: function (_newNavigation, _usesDrawer) {
        return _newNavigation && !_usesDrawer;
    },

    _isDrawerShown: function (_newNavigation, _usesDrawer) {
        return _newNavigation && _usesDrawer;
    },

    /**
     * Once the drawer and the strip take the place of one another, what the former one has shown over the page would remain, and the page has another width.
     */
    _usesDrawerChanged: function (_usesDrawer, previously) {
        if (previously === undefined) {
            return;
        }
        const formerElement = this._navigationElementFor(previously);
        if (formerElement) {
            formerElement.hideFloatingPanel();
        }
        const slideStrip = () => {
            const elementWithStrip = this._navigationElementFor(false);
            if (elementWithStrip) {
                elementWithStrip.setReplaced(_usesDrawer);
            }
        };
        if (_usesDrawer) {
            slideStrip();
        } else {
            // The template displays the strip, or creates it, right after this method.
            this.async(slideStrip);
        }
        this.async(() => this.notifyResize(), 1);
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
            this._changeOnDevice(RECENT_ITEMS, parseRecent, (navigation, recent) => withRecentItem(navigation, recent, item.key), navigation => navigation.recent);
        }
    },

    // Recent records

    /**
     * Makes the record that a dialog shows the latest of recent ones, whichever way it has been opened.
     */
    _recordShown: function (event) {
        const { type, id } = event.detail;
        if (typesOfRecentRecords().includes(type)) {
            // The record may have been saved.
            this._recentRecords.outdate({ type, id });
            this._changeRecords((navigation, records) => withRecentRecord(navigation, records, { type, id, time: Date.now() }));
        }
    },

    /**
     * Marks a record that could not be opened, e.g. because the user can no longer access it.
     * This applies to records opened with their links too, as the same action opens both.
     */
    _recordRefused: function (event) {
        if (event.detail.action === this.tgOpenMasterAction) {
            const entity = this.tgOpenMasterAction.currentEntity();
            this._changeRecords((navigation, records) => withRefusedRecord(navigation, records, { type: entity.type().fullClassName(), id: entity.get('id') }));
        }
    },

    /**
     * Opens a record in a dialog over the current page, as centres do, so neither the page nor the history of the browser changes.
     * If the dialog of another record is open, the user is asked to close it first, which is also the same as in centres.
     */
    _openRecord: function (event) {
        const action = this.tgOpenMasterAction;
        const isDialogOpened = !!this._actionDialog && this._actionDialog.opened;
        // Another record may still be being opened, e.g. after a double tap.
        if (isDialogOpened || !action.isActionInProgress) {
            const { type, id } = event.detail.record;
            const entity = this._reflector().newEntity(type);
            entity.id = id;
            // A link can specify a menu item of a compound master, which is not for this record.
            delete action.modifyFunctionalEntity;
            action._runDynamicAction(() => entity, null);
        }
    },

    /**
     * The event comes from elements that are being updated, and the model should not change until that is finished.
     */
    _loadRecordDetails: function () {
        this.async(() => this._recentRecords.load(this.navigation.records));
    },

    _requestRecordDetails: function (records) {
        const retriever = this.$.recordRetriever;
        retriever.body = JSON.stringify({ records: records.map(({ type, id }) => ({ type, id })) });
        return retriever.generateRequest().completes.then(({ response }) => {
            const result = this._serialiser().deserialise(response);
            // There is no result if the response is something else, e.g. the login page.
            if (!result || this._reflector().isError(result)) {
                throw new Error('Recent records could not be obtained.');
            }
            return result.instance.map(entity => ({
                type: entity.type().fullClassName(),
                id: entity.get('id'),
                title: entity.toString(),
                desc: entity.get('desc') || '',
                location: entity.type().entityTitle()
            }));
        });
    },

    _changeRecords: function (change) {
        this._changeOnDevice(RECENT_RECORDS, parseRecentRecords, change, navigation => navigation.records);
    },

    // What is kept on the device

    /**
     * Shows the model that results from `change` of what is kept in the local storage under `subject`, and saves it there.
     *
     * `change` is a function from a model and the saved value, which is parsed with `parse`, to the changed model.
     * The application may be open in several tabs, and so the saved value is read anew.
     *
     * @param valueOf - returns the value to save from a model
     */
    _changeOnDevice: function (subject, parse, change, valueOf) {
        const key = localStorageKey(subject);
        const value = parse(localStorage.getItem(key));
        this._changeBoth(navigation => change(navigation, value));
        localStorage.setItem(key, JSON.stringify(valueOf(this.navigation)));
    },

    /**
     * Applies `change` to the model in a way that undoing other changes does not affect it, as it is not for the server.
     */
    _changeBoth: function (change) {
        this._savedNavigation = change(this._savedNavigation);
        this.navigation = change(this.navigation);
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
     * Returns the element with the strip and the panels, or the drawer with them, whichever is used.
     * It exists only once the new navigation has been used.
     */
    _navigationElement: function () {
        return this._navigationElementFor(this._usesDrawer);
    },

    _navigationElementFor: function (_usesDrawer) {
        return this.shadowRoot.querySelector(_usesDrawer ? 'tg-navigation-drawer' : 'tg-navigation');
    },

    /**
     * Opens a menu item that has been selected in a panel, on Home, in the palette, or in a list of the classic navigation, unless it is the current one.
     *
     * The menu path of the item is recorded in `_pendingMenuSearchPath`, and `tg-view-with-menu._updatePage` reaches it via `getParentAnd`.
     * It uses the recorded path to verify that the URI change it is currently processing corresponds to this selection.
     * Only after that verification does it restore the centre configuration that was last loaded for the item.
     * Other transitions, such as Back and Forward, or a tile of the classic navigation, leave the configuration to the URI.
     *
     * A path that is left over, because the URI change did not reach `_updatePage`, cannot be wrongly consumed by an unrelated later change.
     * The path comparison in `_updatePage` simply does not match then, and the staleness self-heals on the next `_updatePage`.
     *
     * If the centre of the item should also be run (`run`), the path is recorded in `_pendingRunPath` too, and is used in the same way.
     *
     * The path is held here, i.e., on the single `tg-app-template` instance, rather than on a `tg-view-with-menu` instance, as the item can belong to another module than the current page.
     */
    _openItem: function (event) {
        const path = event.detail.item.path;
        if (path !== this._calcCurrentPath(this._currentPlace)) {
            this._pendingMenuSearchPath = path;
            this._pendingRunPath = event.detail.run ? path : null;
            this._showView({ detail: path });
        }
    },

    _openPalette: function () {
        const navigationElement = this._navigationElement();
        if (navigationElement) {
            navigationElement.hideFloatingPanel();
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

    /**
     * An action without a dialog has a spinner, which appears if the action takes a while.
     * It cannot be seen if the action was chosen in the palette, or in a panel that has closed since, and the application shows the progress instead.
     */
    _actionSpinnerChanged: function (event) {
        const action = event.composedPath()[0];
        const others = this._hiddenActions.filter(other => other !== action);
        this._hiddenActions = event.detail.active && !action.offsetParent ? [...others, action] : others;
    },

    _isEmpty: function (list) {
        return list.length === 0;
    },

    /**
     * Goes back, which closes dialogs, see `_routeChanged` of `tg-app-template`.
     * The drawer is closed by the tap itself, before this method is called.
     */
    _goBack: function () {
        const navigationElement = this._navigationElement();
        if (!navigationElement || !navigationElement.closedByTap) {
            history.back();
        }
    },

    _togglePanel: function () {
        this._navigationElement().togglePanel();
    },

    _pinModule: function (event) {
        const navigationElement = this._navigationElement();
        if (navigationElement) {
            navigationElement.showModule(event.detail.module);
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
