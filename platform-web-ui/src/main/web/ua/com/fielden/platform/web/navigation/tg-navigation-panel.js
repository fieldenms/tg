import '/resources/polymer/@polymer/polymer/polymer-legacy.js';

import '/resources/polymer/@polymer/iron-icon/iron-icon.js';
import '/resources/polymer/@polymer/iron-icons/iron-icons.js';
import '/resources/polymer/@polymer/paper-icon-button/paper-icon-button.js';
import '/resources/polymer/@polymer/paper-styles/color.js';

import '/resources/images/tg-icons.js';
import '/resources/navigation/tg-record-mark.js';
import '/resources/navigation/tg-tile-actions.js';

import { Polymer } from '/resources/polymer/@polymer/polymer/lib/legacy/polymer-fn.js';
import { html } from '/resources/polymer/@polymer/polymer/lib/utils/html-tag.js';

import { TgRecentRecordsBehavior } from '/resources/navigation/tg-recent-records-behavior.js';
import { TgReorderingBehavior } from '/resources/navigation/tg-reordering-behavior.js';
import { areEntriesReordered, isFavourite, itemsByTypes, itemsOf, moved } from '/resources/navigation/tg-navigation-model.js';
import { deepestActiveElement, tearDownEvent } from '/resources/reflection/tg-polymer-utils.js';

/**
 * The views that a panel can show.
 */
export const FAVOURITES = 'favourites', RECENT = 'recent';

const MODULE_PREFIX = 'module:';

/**
 * Returns the view that shows the items of the module with `key`.
 */
export const moduleView = key => MODULE_PREFIX + key;

/**
 * Returns the module that is shown by `view`, or `undefined` if it shows something else, or if the module is not in the menu.
 */
export const moduleOfView = function (navigation, view) {
    return navigation && view && view.startsWith(MODULE_PREFIX) ? navigation.modules.find(module => moduleView(module.key) === view) : undefined;
};

/** The scopes of reordering. The items of a group have the key of that group as their scope, with this prefix. */
const ENTRIES = 'entries', GROUP_PREFIX = 'group:';

const template = html`
    <style>
        :host {
            display: flex;
            flex-direction: column;
            box-sizing: border-box;
            width: var(--tg-navigation-panel-width, 264px);
            overflow: hidden;
            background-color: white;
            color: var(--paper-grey-900);
            font-size: 14px;
        }
        [hidden] {
            display: none !important;
        }
        .header {
            position: relative;
            flex: none;
            display: flex;
            flex-direction: column;
            justify-content: flex-end;
            box-sizing: border-box;
            height: 112px;
            padding: 14px 16px 12px;
            overflow: hidden;
            color: white;
        }
        .header.plain {
            height: 56px;
            justify-content: center;
            color: inherit;
            border-bottom: 1px solid var(--paper-grey-300);
        }
        .illustration {
            position: absolute;
            right: -24px;
            top: -29px;
            width: 170px;
            height: 170px;
            pointer-events: none;
        }
        .shade {
            position: absolute;
            top: 0;
            right: 0;
            bottom: 0;
            left: 0;
            pointer-events: none;
            background: linear-gradient(90deg, rgba(0, 0, 0, .28) 0%, rgba(0, 0, 0, .08) 55%, rgba(0, 0, 0, 0) 100%);
        }
        .module-title {
            position: relative;
            width: 190px;
            font-size: 18px;
            font-weight: 500;
            line-height: 1.2;
            text-shadow: 0 1px 2px rgba(0, 0, 0, .3);
        }
        .plain .module-title {
            font-size: 16px;
            text-shadow: none;
        }
        .actions {
            position: relative;
            margin: 4px 0 -8px -8px;
            --tg-ui-action-icon-button-width: 34px;
            --tg-ui-action-icon-button-height: 34px;
            --tg-ui-action-icon-button-padding: 7px;
            --tg-ui-action-spinner-width: 18px;
            --tg-ui-action-spinner-height: 18px;
            --tg-ui-action-spinner-padding: 8px;
        }
        .mode-button {
            position: absolute;
            top: 4px;
            right: 4px;
            width: 32px;
            height: 32px;
            padding: 6px;
        }
        .plain .mode-button {
            top: 12px;
            color: var(--paper-grey-700);
        }
        #body {
            flex: 1;
            min-height: 0;
            overflow: auto;
            padding: 6px 0 16px;
            touch-action: pan-y pinch-zoom; /* a swipe is for the drawer */
        }
        .row {
            position: relative;
            display: flex;
            align-items: center;
            box-sizing: border-box;
            height: 36px;
            padding: 0 12px 0 4px;
            cursor: pointer;
            outline: none;
            /* Selecting the text of a row and the long-press menu compete with a drag on touch devices, see #2819. */
            -webkit-user-select: none;
            user-select: none;
            -webkit-touch-callout: none;
        }
        .row:hover, .row:focus-visible {
            background-color: rgba(0, 0, 0, .04);
        }
        .row:focus-visible {
            box-shadow: inset 0 0 0 2px var(--paper-light-blue-200);
        }
        .row.nested {
            padding-left: 14px;
        }
        .row.located {
            height: auto;
            min-height: 44px;
            padding-top: 5px;
            padding-bottom: 5px;
        }
        .row.current {
            color: var(--paper-light-blue-800);
            background-color: var(--paper-light-blue-50);
            font-weight: 500;
        }
        .row.current::before {
            content: "";
            position: absolute;
            left: 0;
            top: 4px;
            bottom: 4px;
            width: 3px;
            border-radius: 0 3px 3px 0;
            background-color: var(--paper-light-blue-700);
        }
        .group-header {
            height: 34px;
            font-size: 11px;
            font-weight: 500;
            letter-spacing: .07em;
            text-transform: uppercase;
            color: var(--paper-grey-600);
        }
        .group-header:hover {
            color: var(--paper-grey-800);
        }
        .subsection {
            padding: 4px 16px 2px;
            font-size: 11px;
            font-weight: 500;
            letter-spacing: .07em;
            text-transform: uppercase;
            color: var(--paper-grey-600);
        }
        #records {
            margin-top: 10px;
        }
        .record {
            padding-left: 14px;
        }
        .record .key {
            font-weight: 500;
        }
        .record .desc {
            margin-left: 5px;
            color: var(--paper-grey-700);
        }
        .record[refused] {
            opacity: .55;
        }
        tg-record-mark {
            margin-right: 10px;
            --tg-record-mark-size: 24px;
            --tg-record-mark-radius: 6px;
        }
        .retry {
            margin-left: 4px;
            color: var(--paper-light-blue-700);
            cursor: pointer;
        }
        .handle {
            flex: none;
            width: 18px;
            height: 18px;
            margin-right: 2px;
            color: var(--paper-blue-grey-200);
            cursor: grab;
            visibility: hidden;
        }
        .handle:hover {
            color: var(--paper-grey-700);
        }
        .row:hover > .handle {
            visibility: visible;
        }
        /* With touch, rows are dragged by any point. */
        :host([touch]) .handle, .fixed .handle {
            visibility: hidden !important;
        }
        .chevron {
            flex: none;
            width: 16px;
            height: 16px;
            margin-right: 2px;
            transition: transform .15s;
        }
        .chevron[collapsed] {
            transform: rotate(-90deg);
        }
        .icon {
            flex: none;
            width: 18px;
            height: 18px;
            margin-right: 10px;
            color: var(--paper-blue-grey-500);
        }
        .dot {
            flex: none;
            width: 6px;
            height: 6px;
            margin-right: 10px;
            border-radius: 50%;
        }
        .label {
            flex: 1;
            min-width: 0;
            display: flex;
            flex-direction: column;
            line-height: 1.3;
        }
        .title {
            white-space: nowrap;
            overflow: hidden;
            text-overflow: ellipsis;
        }
        .location {
            display: -webkit-box;
            -webkit-box-orient: vertical;
            -webkit-line-clamp: 2;
            overflow: hidden;
            font-size: 12px;
            font-weight: 400;
            color: var(--paper-grey-500);
        }
        .details {
            display: flex;
            align-items: baseline;
        }
        .details .location {
            flex: 1;
            min-width: 0;
        }
        .time {
            flex: none;
            margin-left: 10px;
            font-size: 12px;
            font-weight: 400;
            color: var(--paper-grey-700);
        }
        .count {
            flex: none;
            margin-left: 4px;
            font-weight: 400;
            letter-spacing: 0;
            color: var(--paper-grey-400);
        }
        .star {
            flex: none;
            box-sizing: content-box;
            width: 18px;
            height: 18px;
            padding: 3px;
            border-radius: 50%;
            color: var(--paper-grey-400);
            visibility: hidden;
        }
        .star:hover {
            color: var(--paper-grey-700);
            background-color: rgba(0, 0, 0, .06);
        }
        .row:hover > .star, .row:focus-visible > .star, .star[favourite], :host([touch]) .star {
            visibility: visible;
        }
        .star[favourite] {
            color: var(--paper-yellow-800);
        }
        [dragged] {
            opacity: .35;
            background-color: var(--paper-blue-grey-50);
        }
        .drag-image .row, .drag-image .entry {
            background-color: white;
        }
        .empty {
            padding: 6px 22px;
            font-size: 12px;
            line-height: 1.5;
            color: var(--paper-grey-600);
        }
        .footer {
            flex: none;
            display: flex;
            align-items: center;
            gap: 8px;
            padding: 8px 14px;
            border-top: 1px solid var(--paper-grey-300);
            font-size: 12px;
            color: var(--paper-grey-600);
        }
        .footer > :first-child {
            flex: 1;
        }
        .reset {
            color: var(--paper-light-blue-700);
            cursor: pointer;
            white-space: nowrap;
        }
        /* Rows are taller on devices that are used mostly by touch. This is the primary pointer rather than the one in use, as rows should not move under a finger. */
        @media (pointer: coarse) {
            .row {
                height: 46px;
                font-size: 15px;
            }
            .row.located {
                min-height: 54px;
            }
            .row .location, .row .time {
                font-size: 13px;
            }
            .group-header {
                height: 42px;
                font-size: 12px;
            }
            .star {
                padding: 11px;
                margin-right: -8px;
            }
            .footer {
                padding: 12px 16px;
            }
            .reset {
                margin: -12px -16px;
                padding: 12px 16px;
            }
        }
    </style>
    <div class$="[[_calcHeaderClass(_module)]]" style$="[[_calcHeaderStyle(_module)]]">
        <iron-icon class="illustration" hidden$="[[!_module]]" icon="[[_module.icon]]" style$="[[_calcIllustrationStyle(_module)]]"></iron-icon>
        <div class="shade" hidden$="[[!_module]]"></div>
        <div class="module-title" tooltip-text$="[[_module.desc]]">[[_title]]</div>
        <!-- An action is bound to its dialog for as long as that is open, so each module retains its own actions once they have been shown. -->
        <template is="dom-repeat" items="[[_shownModules]]" as="module">
            <tg-tile-actions class="actions" plain hidden$="[[!_isShown(module, _module)]]" actions="[[module.actions]]"></tg-tile-actions>
        </template>
        <paper-icon-button id="modeButton" class="mode-button" hidden$="[[!_hasModeButton(mode)]]" icon="[[_calcModeIcon(mode)]]" tooltip-text$="[[_calcModeTooltip(mode)]]" on-tap="_modeTapped"></paper-icon-button>
    </div>
    <div id="body" on-keydown="_keyDown">
        <div class="subsection" hidden$="[[!_hasSubsections(_isRecent, _recordsIncluded)]]">Menu items</div>
        <template is="dom-repeat" items="[[_rows]]" as="entry" index-as="entryIndex">
            <div class="entry" reorder-scope="entries" reorder-index$="[[entryIndex]]" draggable$="[[_calcEntryDraggable(_reorderable, _touchInUse)]]" dragged$="[[_isDraggedRow('entries', entryIndex, _draggedRow)]]">
                <div class$="[[_calcRowClass(entry, currentPath, _reorderable)]]" tabindex="0" role="button" aria-expanded$="[[_calcExpanded(entry)]]" tooltip-text$="[[entry.desc]]" on-tap="_entryTapped">
                    <iron-icon class="handle" icon="tg-icons:dragVertical" draggable$="[[_calcEntryHandleDraggable(_reorderable, _touchInUse)]]" on-tap="_ignoreTap"></iron-icon>
                    <iron-icon class="chevron" hidden$="[[!entry.isGroup]]" icon="icons:expand-more" collapsed$="[[entry.collapsed]]"></iron-icon>
                    <iron-icon class="icon" hidden$="[[!_hasIcons(_rows, _located)]]" icon$="[[entry.icon]]"></iron-icon>
                    <span class="dot" hidden$="[[!_located]]" style$="[[_calcDotStyle(entry)]]"></span>
                    <span class="label">
                        <span class="title">[[entry.title]]</span>
                        <span class="location" hidden$="[[!_located]]">[[entry.location]]</span>
                    </span>
                    <span class="count" hidden$="[[!entry.isGroup]]">[[entry.items.length]]</span>
                    <iron-icon class="star" hidden$="[[entry.isGroup]]" icon$="[[_calcStarIcon(entry, navigation)]]" favourite$="[[_isFavourite(entry, navigation)]]" tooltip-text$="[[_calcStarTooltip(entry, navigation)]]" on-tap="_entryStarTapped"></iron-icon>
                </div>
                <div hidden$="[[_areItemsHidden(entry)]]">
                    <template is="dom-repeat" items="[[entry.items]]" index-as="itemIndex">
                        <div class$="[[_calcItemRowClass(item, currentPath)]]" reorder-scope$="[[_calcGroupScope(entry)]]" reorder-index$="[[itemIndex]]" draggable$="[[_calcRowDraggable(_touchInUse)]]" dragged$="[[_isDraggedItem(entry, itemIndex, _draggedRow)]]" tabindex="0" role="button" tooltip-text$="[[item.desc]]" on-tap="_itemTapped">
                            <iron-icon class="handle" icon="tg-icons:dragVertical" draggable$="[[_calcHandleDraggable(_touchInUse)]]" on-tap="_ignoreTap"></iron-icon>
                            <iron-icon class="icon" hidden$="[[!_hasIcons(entry.items)]]" icon$="[[item.icon]]"></iron-icon>
                            <span class="label"><span class="title">[[item.title]]</span></span>
                            <iron-icon class="star" icon$="[[_calcStarIcon(item, navigation)]]" favourite$="[[_isFavourite(item, navigation)]]" tooltip-text$="[[_calcStarTooltip(item, navigation)]]" on-tap="_itemStarTapped"></iron-icon>
                        </div>
                    </template>
                </div>
            </div>
        </template>
        <div class="empty" hidden$="[[!_emptyText]]">[[_emptyText]]</div>
        <div id="records" hidden$="[[!_hasSubsections(_isRecent, _recordsIncluded)]]">
            <div class="subsection">Records</div>
            <template is="dom-repeat" items="[[_records]]" as="record">
                <div class="row located record" refused$="[[record.isRefused]]" tabindex="0" role="button" tooltip-text$="[[_calcRecordTooltip(record)]]" on-tap="_recordTapped">
                    <tg-record-mark entity-title="[[record.location]]"></tg-record-mark>
                    <span class="label">
                        <span class="title"><span class="key">[[record.title]]</span> <span class="desc">[[record.desc]]</span></span>
                        <span class="details">
                            <span class="location">[[_calcRecordLocation(record)]]</span>
                            <span class="time">[[_calcRecordTime(record, _recordsNow)]]</span>
                        </span>
                    </span>
                </div>
            </template>
            <div class="empty" hidden$="[[!_recordsNote]]">[[_recordsNote]]<span class="retry" role="button" hidden$="[[!_recordsFailed]]" on-tap="_requestRecords">Try again</span></div>
        </div>
    </div>
    <div class="footer">
        <span>[[_calcSummary(view, _module, _rows)]]</span>
        <span hidden$="[[!_calcHint(_reorderable, _canReset, _rows, _touchInUse)]]">[[_calcHint(_reorderable, _canReset, _rows, _touchInUse)]]</span>
        <span id="resetButton" class="reset" role="button" hidden$="[[!_canReset]]" on-tap="_resetTapped">Reset order</span>
    </div>`;

template.setAttribute('strip-whitespace', '');

/**
 * A panel of the navigation, which shows the items of a module, favourites, or recently opened items.
 * The same element is used for the panel that is shown on hover, the pinned one, the one in the drawer on phones, and the lists of the classic navigation, see `mode`.
 *
 * The panel does not change the model. It reports what the user does with events, which are handled by `TgNavigationBehavior`:
 *
 * - `tg-navigation-item-selected`: `item` has been selected.
 * - `tg-navigation-record-selected`: `record` has been selected.
 * - `tg-navigation-records-needed`: recent records are shown, and their details are needed.
 * - `tg-navigation-favourite-changed`: the item of type `menuItem` is to be a favourite or not, depending on `favourite`.
 * - `tg-navigation-favourites-reordered`: `menuItems` are the types of favourites in a new order.
 * - `tg-navigation-order-changed`: `entryKeys` is a new order of the entries of `module`, or of the items of its `group`.
 * - `tg-navigation-order-reset`: the default order of `module` is to be restored.
 * - `tg-navigation-group-collapsed`: `group` of `module` is to be collapsed or expanded, depending on `collapsed`.
 *
 * The following events are for `tg-navigation`:
 *
 * - `tg-navigation-panel-mode-tapped`: the button that pins or closes the panel has been tapped.
 * - `tg-navigation-panel-drag-ended`: the pointer is at `x` and `y` at the end of a drag.
 * - `tg-navigation-action-tapped`: a tile action has been started.
 */
Polymer({
    _template: template,

    is: 'tg-navigation-panel',

    behaviors: [TgReorderingBehavior, TgRecentRecordsBehavior],

    properties: {
        /**
         * The navigation model, see `tg-navigation-model.js`.
         */
        navigation: Object,

        /**
         * What this panel shows: `FAVOURITES`, `RECENT`, or a view created with `moduleView`.
         */
        view: String,

        /**
         * Where the panel is: `hover`, `pinned`, `drawer` or `dropdown`.
         * The first two can be changed to one another, and closed, with the button in the header.
         */
        mode: String,

        /**
         * Determines whether the panel is visible, which the element that has it knows.
         */
        shown: Boolean,

        /**
         * The path of the menu item that is currently open.
         */
        currentPath: String,

        /**
         * The module that is shown, or `null` for other views: bindings are not evaluated for `undefined`.
         */
        _module: Object,

        _title: String,

        /**
         * The rows of this panel: the entries of the module, or items for the other views.
         * They differ from the model only for the time of a drag.
         */
        _rows: Array,

        /**
         * Determines whether rows show their location in the menu, as they come from different modules.
         */
        _located: Boolean,

        _reorderable: Boolean,

        /**
         * Determines whether recent items and records are shown.
         */
        _isRecent: {
            type: Boolean,
            value: false
        },

        _canReset: Boolean,

        _emptyText: String,

        /**
         * The modules that have been shown by this panel, as entities of type `ModuleMenu`.
         */
        _shownModules: {
            type: Array,
            value: () => []
        }
    },

    observers: ['_contentChanged(navigation, view)', '_recordsChanged(navigation, view, shown)'],

    ready: function () {
        // A tap on an action does not leave it, and by touch, it is not followed by a click, so it can only be captured.
        this.shadowRoot.addEventListener('tap', event => this._tapCaptured(event), true);
    },

    /**
     * Moves focus to the row of the current item, or to the first row.
     */
    focusRow: function () {
        this.async(() => {
            const rows = this._focusableRows();
            (rows.find(row => row.classList.contains('current')) || rows[0] || this).focus();
        });
    },

    get scrollPosition () {
        return this.$.body.scrollTop;
    },

    set scrollPosition (position) {
        this.$.body.scrollTop = position;
    },

    // Content

    _contentChanged: function (navigation, view) {
        if (!navigation || !view || this._draggedRow) {
            return;
        }
        this._module = moduleOfView(navigation, view) || null;
        this._title = this._module ? this._module.key : view === FAVOURITES ? 'Favourites' : 'Recent';
        this._rows = this._module ? this._module.entries : itemsByTypes(navigation, view === FAVOURITES ? navigation.favourites : navigation.recent);
        this._located = !this._module;
        this._isRecent = view === RECENT;
        this._reorderable = !this._isRecent;
        this._canReset = !!this._module && areEntriesReordered(this._module);
        this._emptyText = this._rows.length > 0 ? ''
            : view === FAVOURITES ? 'Tap the star on the right of a menu item to keep the item here.'
            : 'Menu items that you open on this device appear here.';
        if (this._module && !this._shownModules.includes(this._module.source)) {
            this.push('_shownModules', this._module.source);
        }
    },

    _recordsChanged: function (navigation, view, shown) {
        this._recordsShown(navigation, view === RECENT && shown);
    },

    _hasSubsections: function (_isRecent, _recordsIncluded) {
        return _isRecent && _recordsIncluded;
    },

    _isShown: function (moduleEntity, _module) {
        return !!_module && _module.source === moduleEntity;
    },

    _calcHeaderClass: function (_module) {
        return _module ? 'header' : 'header plain';
    },

    _calcHeaderStyle: function (_module) {
        return _module ? `background-color: ${_module.bgColor};` : '';
    },

    _calcIllustrationStyle: function (_module) {
        return _module ? `color: ${_module.bgColor};` : '';
    },

    _hasModeButton: function (mode) {
        return mode === 'hover' || mode === 'pinned';
    },

    _calcModeIcon: function (mode) {
        return mode === 'hover' ? 'tg-icons:pin' : 'icons:chevron-left';
    },

    _calcModeTooltip: function (mode) {
        return mode === 'hover' ? 'Keep open' : 'Hide the panel (tap or hit F2).';
    },

    _calcRowClass: function (entry, currentPath, _reorderable) {
        return 'row' + (entry.isGroup ? ' group-header' : '') + (entry.path && entry.path === currentPath ? ' current' : '')
            + (this._module ? '' : ' located') + (_reorderable ? '' : ' fixed');
    },

    _calcItemRowClass: function (item, currentPath) {
        return 'row nested' + (item.path === currentPath ? ' current' : '');
    },

    /**
     * Determines whether the rows of a list have icons, for which a row without an icon leaves space.
     * Favourites and recent items come from different lists, so they have none.
     */
    _hasIcons: function (entries, _located) {
        // An entry has no items once it changes from a group to an item, while its former rows are still there.
        return !!entries && !_located && entries.some(entry => entry.icon);
    },

    _calcDotStyle: function (entry) {
        return `background-color: ${entry.captionBgColor};`;
    },

    _calcExpanded: function (entry) {
        return entry.isGroup ? String(!entry.collapsed) : null;
    },

    _areItemsHidden: function (entry) {
        return !entry.isGroup || entry.collapsed;
    },

    _isFavourite: function (item, navigation) {
        return isFavourite(navigation, item.key);
    },

    _calcStarIcon: function (item, navigation) {
        return this._isFavourite(item, navigation) ? 'icons:star' : 'icons:star-border';
    },

    _calcStarTooltip: function (item, navigation) {
        return this._isFavourite(item, navigation) ? 'Remove from favourites' : 'Add to favourites';
    },

    _calcSummary: function (view, _module, _rows) {
        if (!_rows) {
            return '';
        }
        const count = (number, noun) => `${number} ${noun}${number === 1 ? '' : 's'}`;
        return _module ? `${count(itemsOf(_module).length, 'item')} for your roles`
            : view === FAVOURITES ? `${count(_rows.length, 'favourite')} · all devices`
            : 'Last 10 · this device only';
    },

    _calcHint: function (_reorderable, _canReset, _rows, _touchInUse) {
        const hasSeveral = !!_rows && (_rows.length > 1 || _rows.some(entry => entry.isGroup && entry.items.length > 1));
        return _reorderable && hasSeveral && !_canReset ? (_touchInUse ? 'Long-press to reorder' : 'Drag to reorder') : '';
    },

    // Interaction

    _entryTapped: function (event) {
        const entry = event.model.entry;
        if (!entry.isGroup) {
            this.fire('tg-navigation-item-selected', { item: entry });
        } else {
            this.fire('tg-navigation-group-collapsed', { module: this._module.key, group: entry.key, collapsed: !entry.collapsed });
        }
    },

    _itemTapped: function (event) {
        this.fire('tg-navigation-item-selected', { item: event.model.item });
    },

    _entryStarTapped: function (event) {
        this._starTapped(event, event.model.entry);
    },

    _itemStarTapped: function (event) {
        this._starTapped(event, event.model.item);
    },

    _starTapped: function (event, item) {
        tearDownEvent(event);
        this.fire('tg-navigation-favourite-changed', { menuItem: item.key, favourite: !isFavourite(this.navigation, item.key) });
    },

    _ignoreTap: function (event) {
        tearDownEvent(event);
    },

    _resetTapped: function () {
        this.fire('tg-navigation-order-reset', { module: this._module.key });
    },

    _modeTapped: function () {
        this.fire('tg-navigation-panel-mode-tapped', { mode: this.mode, view: this.view });
    },

    /**
     * Reports that a tile action has been tapped, once the action itself has handled the tap, as the panel can be hidden in response.
     */
    _tapCaptured: function (event) {
        if (event.composedPath().some(node => node.localName === 'tg-ui-action')) {
            this.async(() => this.fire('tg-navigation-action-tapped'));
        }
    },

    _focusableRows: function () {
        return [...this.$.body.querySelectorAll('.row')].filter(row => row.offsetParent);
    },

    /**
     * Moves focus between rows with the up and down arrow keys, and taps a row with Enter or Space.
     */
    _keyDown: function (event) {
        const step = { ArrowDown: 1, ArrowUp: -1 }[event.key];
        const row = deepestActiveElement();
        if (step) {
            const rows = this._focusableRows();
            const next = rows[rows.indexOf(row) + step];
            if (next) {
                next.focus();
            }
            tearDownEvent(event);
        } else if ((event.key === 'Enter' || event.key === ' ') && row && row.classList.contains('row')) {
            row.click();
            tearDownEvent(event);
        }
    },

    // Reordering

    _reorderingScrollContainer: function () {
        return this.$.body;
    },

    _calcEntryDraggable: function (_reorderable, _touchInUse) {
        return _reorderable ? this._calcRowDraggable(_touchInUse) : 'false';
    },

    _calcEntryHandleDraggable: function (_reorderable, _touchInUse) {
        return _reorderable ? this._calcHandleDraggable(_touchInUse) : 'false';
    },

    _calcGroupScope: function (entry) {
        return GROUP_PREFIX + entry.key;
    },

    _isDraggedItem: function (entry, index, _draggedRow) {
        return this._isDraggedRow(GROUP_PREFIX + entry.key, index, _draggedRow);
    },

    _moveRow: function (scope, from, to) {
        this._rows = scope === ENTRIES ? moved(this._rows, from, to)
            : this._rows.map(entry => entry.isGroup && this._calcGroupScope(entry) === scope ? { ...entry, items: moved(entry.items, from, to) } : entry);
    },

    _commitOrder: function (scope) {
        const keys = entries => entries.map(entry => entry.key);
        const order = scope === ENTRIES ? keys(this._rows) : keys(this._rows.find(entry => this._calcGroupScope(entry) === scope).items);
        // The changed model arrives synchronously, and it has the same order as the rows.
        this._draggedRow = null;
        if (this.view === FAVOURITES) {
            this.fire('tg-navigation-favourites-reordered', { menuItems: order });
        } else {
            this.fire('tg-navigation-order-changed', { module: this._module.key, group: scope === ENTRIES ? null : scope.substring(GROUP_PREFIX.length), entryKeys: order });
        }
    },

    _endReordering: function (event) {
        this._contentChanged(this.navigation, this.view);
        this.fire('tg-navigation-panel-drag-ended', { x: event.clientX, y: event.clientY });
    }
});
