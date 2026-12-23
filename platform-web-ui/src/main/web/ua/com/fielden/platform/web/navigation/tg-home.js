import '/resources/polymer/@polymer/polymer/polymer-legacy.js';

import '/resources/polymer/@polymer/iron-ajax/iron-ajax.js';
import '/resources/polymer/@polymer/iron-icon/iron-icon.js';
import '/resources/polymer/@polymer/iron-icons/iron-icons.js';
import '/resources/polymer/@polymer/paper-icon-button/paper-icon-button.js';
import '/resources/polymer/@polymer/paper-styles/color.js';

import '/resources/navigation/tg-home-card.js';
import '/resources/navigation/tg-module-glyph.js';
import '/resources/navigation/tg-record-mark.js';
import '/resources/navigation/tg-tile-actions.js';

import { Polymer } from '/resources/polymer/@polymer/polymer/lib/legacy/polymer-fn.js';
import { html } from '/resources/polymer/@polymer/polymer/lib/utils/html-tag.js';
import { afterNextRender } from '/resources/polymer/@polymer/polymer/lib/utils/render-status.js';

import { TgReflector } from '/app/tg-reflector.js';
import { TgSerialiser } from '/resources/serialisation/tg-serialiser.js';
import { HomeSummaries } from '/resources/navigation/tg-home-summaries.js';
import { isFavourite, itemsByTypes, moduleOf } from '/resources/navigation/tg-navigation-model.js';
import { TgRecentRecordsBehavior } from '/resources/navigation/tg-recent-records-behavior.js';
import { _requestHeaders } from '/resources/reflection/tg-request-headers.js';
import { escapeHtmlText, tearDownEvent } from '/resources/reflection/tg-polymer-utils.js';

const template = html`
    <style>
        :host {
            display: block;
            position: relative;
            isolation: isolate; /* keeps the image between the background of the page and its content */
            box-sizing: border-box;
            overflow: auto;
            padding: 24px 24px 32px;
            background-color: var(--paper-grey-100);
            color: var(--paper-grey-900);
            font-size: 14px;
        }
        :host([hidden]), [hidden] {
            display: none !important;
        }
        #image {
            position: absolute;
            z-index: -1;
            top: 0;
            right: 0;
            width: min(60%, 620px);
            height: 230px;
            background: center / cover no-repeat;
            pointer-events: none;
            -webkit-mask-image: linear-gradient(90deg, transparent, #000 35%), linear-gradient(#000 60%, transparent);
            -webkit-mask-composite: source-in;
            mask-image: linear-gradient(90deg, transparent, #000 35%), linear-gradient(#000 60%, transparent);
            mask-composite: intersect;
        }
        :host([with-image]) #header {
            display: flex;
            flex-direction: column;
            justify-content: flex-end;
            min-height: 140px;
        }
        #greeting {
            margin: 0;
            font-size: 26px;
            font-weight: 400;
            line-height: 1.3;
        }
        .roles {
            display: flex;
            flex-wrap: wrap;
            gap: 6px;
            margin-top: 10px;
        }
        .role {
            padding: 4px 10px;
            border-radius: 12px;
            font-size: 12px;
            font-weight: 500;
            line-height: 16px;
            color: white;
            background-color: var(--paper-light-blue-700);
        }
        .section-title {
            display: flex;
            align-items: center;
            height: 40px;
            margin: 16px 0 0;
            font-size: 16px;
            font-weight: 500;
        }
        .note {
            margin-left: 6px;
            font-size: 12px;
            font-weight: 400;
            color: var(--paper-grey-600);
        }
        #reloadButton {
            width: 34px;
            height: 34px;
            padding: 7px;
            margin-left: 2px;
            color: var(--paper-grey-700);
        }
        .cards {
            display: grid;
            grid-template-columns: repeat(auto-fill, minmax(230px, 1fr));
            gap: 12px;
        }
        /* The lists are arranged by the width of Home, which depends on the window and on whether a panel is pinned. */
        #listArea {
            container-type: inline-size;
        }
        .lists {
            display: grid;
            grid-template-columns: minmax(0, 1fr);
            align-items: start;
            column-gap: 20px;
        }
        /* Two columns: actions remain visible on the right, however long the lists on the left are. The last row takes the rest of their height. */
        @container (min-width: 780px) {
            .lists {
                grid-template-columns: repeat(2, minmax(0, 1fr));
                grid-template-rows: auto 1fr;
            }
            #actions {
                grid-column: 2;
                grid-row: 1 / span 2;
            }
        }
        /* A column per list. */
        @container (min-width: 1180px) {
            .lists {
                grid-template-columns: repeat(auto-fit, minmax(380px, 1fr));
                grid-template-rows: none;
            }
            #actions {
                grid-column: auto;
                grid-row: auto;
            }
        }
        /* One column: only the first rows are shown until the user asks for all of them, as actions follow the lists. */
        @container (max-width: 779.98px) {
            .list:not([expanded]) .row[extra] {
                display: none;
            }
            .list .expander {
                display: flex;
            }
        }
        .list {
            display: flex;
            flex-direction: column;
            border-radius: 4px;
            background-color: white;
            box-shadow: 0 1px 3px rgba(0, 0, 0, .16), 0 1px 2px rgba(0, 0, 0, .12);
        }
        .row {
            display: flex;
            align-items: center;
            box-sizing: border-box;
            min-height: 48px;
            padding: 6px 10px 6px 14px;
            cursor: pointer;
            outline: none;
        }
        .row:hover, .row:focus-visible {
            background-color: rgba(0, 0, 0, .04);
        }
        .row:focus-visible {
            box-shadow: inset 0 0 0 2px var(--paper-light-blue-200);
        }
        .row + .row {
            border-top: 1px solid var(--paper-grey-200);
        }
        /* The lines between modules are the gaps, as modules are placed in the order of the user with styles. */
        #actions .list {
            gap: 1px;
            overflow: hidden;
            background-color: var(--paper-grey-200);
        }
        tg-module-glyph {
            margin-right: 12px;
            --tg-module-glyph-size: 28px;
            --tg-module-glyph-radius: 7px;
        }
        tg-record-mark {
            margin-right: 12px;
        }
        .label {
            flex: 1;
            min-width: 0;
            line-height: 1.3;
        }
        .key {
            font-weight: 500;
        }
        .desc {
            margin-left: 5px;
            color: var(--paper-grey-700);
        }
        .row[refused] > * {
            opacity: .55;
        }
        .expander {
            display: none;
            align-items: center;
            min-height: 44px;
            padding: 0 14px;
            border-top: 1px solid var(--paper-grey-200);
            color: var(--paper-light-blue-700);
            cursor: pointer;
            outline: none;
        }
        .expander:hover, .expander:focus-visible {
            background-color: rgba(0, 0, 0, .04);
        }
        .expander:focus-visible {
            box-shadow: inset 0 0 0 2px var(--paper-light-blue-200);
        }
        .retry {
            margin-left: -6px;
            color: var(--paper-light-blue-700);
            cursor: pointer;
        }
        .label > div {
            white-space: nowrap;
            overflow: hidden;
            text-overflow: ellipsis;
        }
        .location {
            font-size: 12px;
            color: var(--paper-grey-600);
        }
        .details {
            display: flex;
            align-items: baseline;
        }
        .details .location {
            flex: 1;
            min-width: 0;
            overflow: hidden;
            text-overflow: ellipsis;
        }
        .time {
            flex: none;
            margin-left: 12px;
            font-size: 12px;
            color: var(--paper-grey-700);
        }
        .star {
            flex: none;
            box-sizing: border-box;
            width: 28px;
            height: 28px;
            padding: 5px;
            border-radius: 50%;
            color: var(--paper-grey-400);
        }
        .star:hover {
            background-color: rgba(0, 0, 0, .06);
        }
        .star[favourite] {
            color: var(--paper-yellow-800);
        }
        .module-actions {
            display: flex;
            align-items: center;
            padding: 10px 14px;
            background-color: white;
        }
        .module-actions tg-tile-actions {
            flex: 1;
            min-width: 0;
        }
        .empty {
            display: flex;
            align-items: center;
            gap: 12px;
            padding: 16px;
            border-radius: 4px;
            background-color: white;
            box-shadow: 0 1px 3px rgba(0, 0, 0, .16), 0 1px 2px rgba(0, 0, 0, .12);
            color: var(--paper-grey-700);
        }
        .empty iron-icon {
            flex: none;
            color: var(--paper-yellow-800);
        }
        .list .empty {
            box-shadow: none;
        }
        @media (max-width: 600px) {
            :host {
                padding: 16px 12px 24px;
            }
            /* The greeting is over the image here. */
            #image {
                opacity: .45;
            }
        }
        @media (pointer: coarse) {
            .star {
                width: 40px;
                height: 40px;
                padding: 11px;
                margin-right: -6px;
            }
        }
        /* Text is on the left, where the colour of the application is made darker for it. */
        :host([with-color]) {
            background: linear-gradient(90deg, rgba(0, 0, 0, .34), rgba(0, 0, 0, .1) 45%, transparent 75%), var(--tg-home-background-color);
        }
        :host([with-color]) #greeting, :host([with-color]) .section-title, :host([with-color]) #reloadButton {
            color: white;
        }
        :host([with-color]) .note {
            color: rgba(255, 255, 255, .85);
        }
        :host([with-color]) .role {
            color: var(--paper-light-blue-900);
            background-color: rgba(255, 255, 255, .92);
        }
    </style>
    <iron-ajax id="summaryRetriever" headers="[[_headers]]" method="GET" handle-as="json" reject-with-request></iron-ajax>
    <div id="image"></div>
    <div id="header">
        <h1 id="greeting">[[_greeting]], [[userName]]</h1>
        <div class="roles" hidden$="[[_isEmpty(roles)]]">
            <template is="dom-repeat" items="[[roles]]" as="role">
                <span class="role" tooltip-text$="[[_calcRoleTooltip(role)]]">[[role.key]]</span>
            </template>
        </div>
    </div>

    <h2 class="section-title">
        <span>Favourites</span>
        <paper-icon-button id="reloadButton" hidden$="[[!_hasCentres(_favourites)]]" icon="icons:refresh" tooltip-text="Refresh all favourites.<br>Each one uses the configuration that was last loaded on this device." on-tap="_reloadTapped"></paper-icon-button>
    </h2>
    <div class="cards">
        <template id="cards" is="dom-repeat" items="[[_favourites]]">
            <tg-home-card item="[[item]]" module="[[_moduleOf(item, navigation)]]" state="[[_stateOf(item, _states)]]" now="[[_now]]" event-source-class="[[item.eventSourceClass]]"></tg-home-card>
        </template>
    </div>
    <div id="noFavourites" class="empty" hidden$="[[!_isEmpty(_favourites)]]">
        <iron-icon icon="icons:star-border"></iron-icon>
        <span>Tap the star on the right of a menu item, in the panel of its module or among recent items, to keep the item here.</span>
    </div>

    <div id="listArea"><div class="lists">
        <section id="recent">
            <h2 class="section-title"><span>[[_calcRecentTitle(_recordsIncluded)]]</span><span class="note">this device</span></h2>
            <div class="list" expanded$="[[_allItemsShown]]">
                <template is="dom-repeat" items="[[_recent]]">
                    <div class="row" extra$="[[_isExtra(index)]]" role="link" tabindex="0" tooltip-text$="[[item.desc]]" on-tap="_recentTapped" on-keydown="_rowKeyDown">
                        <tg-module-glyph glyph="[[_glyphOf(item, 'glyph', navigation)]]" icon="[[_glyphOf(item, 'icon', navigation)]]" bg-color="[[_glyphOf(item, 'bgColor', navigation)]]" caption-bg-color="[[item.captionBgColor]]"></tg-module-glyph>
                        <div class="label">
                            <div class="title">[[item.title]]</div>
                            <div class="location">[[item.location]]</div>
                        </div>
                        <iron-icon class="star" icon="[[_calcStarIcon(item, navigation)]]" favourite$="[[_isFavourite(item, navigation)]]" tooltip-text$="[[_calcStarTooltip(item, navigation)]]" on-tap="_starTapped"></iron-icon>
                    </div>
                </template>
                <div class="expander" hidden$="[[!_hasExtra(_recent)]]" role="button" tabindex="0" aria-expanded$="[[_calcExpanded(_allItemsShown)]]" on-tap="_toggleItems" on-keydown="_rowKeyDown">[[_calcExpanderText(_allItemsShown)]]</div>
                <div class="empty" hidden$="[[!_isEmpty(_recent)]]">Menu items that you open on this device appear here.</div>
            </div>
        </section>
        <section id="records" hidden$="[[!_recordsIncluded]]">
            <h2 class="section-title"><span>Recent records</span><span class="note">this device</span></h2>
            <div class="list" expanded$="[[_allRecordsShown]]">
                <template is="dom-repeat" items="[[_records]]" as="record">
                    <div class="row" extra$="[[_isExtra(index)]]" role="link" tabindex="0" refused$="[[record.isRefused]]" tooltip-text$="[[_calcRecordTooltip(record)]]" on-tap="_recordTapped" on-keydown="_rowKeyDown">
                        <tg-record-mark entity-title="[[record.location]]"></tg-record-mark>
                        <div class="label">
                            <div class="title"><span class="key">[[record.title]]</span> <span class="desc">[[record.desc]]</span></div>
                            <div class="details">
                                <div class="location">[[_calcRecordLocation(record)]]</div>
                                <div class="time">[[_calcRecordTime(record, _recordsNow)]]</div>
                            </div>
                        </div>
                    </div>
                </template>
                <div class="expander" hidden$="[[!_hasExtra(_records)]]" role="button" tabindex="0" aria-expanded$="[[_calcExpanded(_allRecordsShown)]]" on-tap="_toggleRecords" on-keydown="_rowKeyDown">[[_calcExpanderText(_allRecordsShown)]]</div>
                <div class="empty" hidden$="[[!_recordsNote]]"><span>[[_recordsNote]]</span><span class="retry" role="button" hidden$="[[!_recordsFailed]]" on-tap="_requestRecords">Try again</span></div>
            </div>
        </section>
        <section id="actions" hidden$="[[_isEmpty(_actionModules)]]">
            <h2 class="section-title"><span>Actions</span></h2>
            <div class="list">
                <template is="dom-repeat" items="[[_actionModules]]" as="module">
                    <div class="module-actions" style$="[[_calcModuleStyle(module, navigation)]]">
                        <tg-module-glyph glyph="[[module.glyph]]" icon="[[module.icon]]" bg-color="[[module.bgColor]]" caption-bg-color="[[module.captionBgColor]]" tooltip-text$="[[module.key]]"></tg-module-glyph>
                        <tg-tile-actions plain labelled actions="[[module.source.actions]]"></tg-tile-actions>
                    </div>
                </template>
            </div>
        </section>
    </div></div>`;

template.setAttribute('strip-whitespace', '');

/**
 * The number of rows of a list that are always shown.
 * The others are hidden until the user asks for them, where the lists and actions are in one column.
 */
const MAX_INITIAL_ROWS = 5;

/**
 * Returns the greeting for `hour` of the day.
 */
export const greetingFor = hour => hour < 12 ? 'Good morning' : hour < 18 ? 'Good afternoon' : 'Good evening';

/**
 * How often the age of values is updated, and outdated values are looked for, in milliseconds.
 */
const TICK = 10 * 1000;

/**
 * Home, the starting page of the new navigation: a greeting with the roles of the user, favourites as cards with the summaries of their centres, recent menu items and records, and the tile actions of the modules that have items for the user.
 *
 * Summaries are requested once Home has been rendered, see `HomeSummaries`.
 * When the user leaves Home, requests in progress are aborted, and the remaining ones are abandoned.
 * The values are not computed again for a short while after that, so returning to Home does not do it, except for an item that has been opened meanwhile, as its criteria may have changed.
 * Returning to the browser tab with Home is the same as returning to Home from another page.
 * The former values are shown with their age while new ones are being computed.
 * While Home is visible, values are also refreshed if the data of their centres have changed, which SSE events tell about.
 *
 * Events, which are handled by `TgNavigationBehavior`:
 *
 * - `tg-navigation-item-selected`: `item` has been selected.
 * - `tg-navigation-record-selected`: `record` has been selected.
 * - `tg-navigation-records-needed`: Home is shown, and the details of recent records are needed.
 * - `tg-navigation-favourite-changed`: the item of type `menuItem` is to be a favourite or not, depending on `favourite`.
 */
Polymer({
    _template: template,

    is: 'tg-home',

    behaviors: [TgRecentRecordsBehavior],

    properties: {
        /**
         * The navigation model, see `tg-navigation-model.js`.
         */
        navigation: {
            type: Object,
            observer: '_navigationChanged'
        },

        userName: String,

        /**
         * The roles of the user, each with its title (`key`) and description (`desc`).
         */
        roles: Array,

        /**
         * Determines whether Home is the current page.
         */
        active: {
            type: Boolean,
            value: false,
            observer: '_activeChanged'
        },

        /**
         * The type of the menu item that is currently open, or `null` if there is none.
         */
        openedItem: {
            type: String,
            value: null,
            observer: '_openedItemChanged'
        },

        /**
         * Determines whether the browser tab with the application is visible.
         */
        _tabVisible: {
            type: Boolean,
            value: () => !document.hidden,
            observer: '_tabVisibleChanged'
        },

        /**
         * The current time in milliseconds, which is updated while Home is visible.
         */
        _now: Number,

        _greeting: String,

        _favourites: Array,

        _recent: Array,

        /**
         * Determine whether the user has asked for all recent menu items and records, which matters only in one column.
         */
        _allItemsShown: {
            type: Boolean,
            value: false
        },

        _allRecordsShown: {
            type: Boolean,
            value: false
        },

        /**
         * The modules that have tile actions.
         * Their order does not change, as actions should not be reassigned (see `tg-tile-actions`), and they are placed in the order of the user with styles.
         */
        _actionModules: Array,

        /**
         * The states of the summaries by the types of menu items, as returned by `HomeSummaries.stateOf`.
         */
        _states: {
            type: Object,
            value: () => ({})
        },

        /**
         * Additional headers of requests, see `_requestHeaders`.
         */
        _headers: {
            type: String,
            value: _requestHeaders
        }
    },

    observers: ['_summariesNeeded(active, _favourites)', '_visibilityChanged(active, _tabVisible)', '_recordsChanged(navigation, active, _tabVisible)'],

    listeners: {
        'tg-home-card-reload-requested': '_cardReloadRequested',
        'tg-home-card-outdated': '_cardOutdated'
    },

    created: function () {
        this._reflector = new TgReflector();
        this._serialiser = new TgSerialiser();
        this._tabVisibilityChanged = () => this._tabVisible = !document.hidden;
        this._summaries = new HomeSummaries({
            request: type => this._requestValues(type),
            changed: type => this._states = { ...this._states, [type]: this._summaries.stateOf(type) }
        });
    },

    ready: function () {
        this._showBackground(window.TG_APP || {});
    },

    attached: function () {
        document.addEventListener('visibilitychange', this._tabVisibilityChanged);
        this._tabVisibilityChanged();
        this._visibilityChanged(this.active, this._tabVisible);
    },

    detached: function () {
        document.removeEventListener('visibilitychange', this._tabVisibilityChanged);
        this._visibilityChanged(false, false);
        this._summaries.abandon();
    },

    _navigationChanged: function (navigation) {
        if (navigation) {
            this._favourites = itemsByTypes(navigation, navigation.favourites);
            this._recent = itemsByTypes(navigation, navigation.recent);
            this._actionModules = this._actionModules || navigation.modules.filter(module => module.source.actions.length > 0);
        }
    },

    _recordsChanged: function (navigation, active, _tabVisible) {
        this._recordsShown(navigation, active && _tabVisible);
    },

    _toggleItems: function () {
        this._allItemsShown = !this._allItemsShown;
    },

    _toggleRecords: function () {
        this._allRecordsShown = !this._allRecordsShown;
    },

    _isExtra: function (index) {
        return index >= MAX_INITIAL_ROWS;
    },

    _hasExtra: function (rows) {
        return !!rows && rows.length > MAX_INITIAL_ROWS;
    },

    _calcExpanded: function (allShown) {
        return String(allShown);
    },

    _calcExpanderText: function (allShown) {
        return allShown ? 'Show fewer' : 'Show all';
    },

    _calcRecentTitle: function (_recordsIncluded) {
        return _recordsIncluded ? 'Recent menu items' : 'Recent';
    },

    _activeChanged: function (active) {
        if (active) {
            this._greeting = greetingFor(new Date().getHours());
        }
    },

    // Summaries

    _summariesNeeded: function (active, _favourites) {
        if (!active) {
            this._summaries.abandon();
        } else if (_favourites) {
            afterNextRender(this, () => {
                if (this.active) {
                    this._summaries.load(this._centreTypes());
                }
            });
        }
    },

    _tabVisibleChanged: function (_tabVisible) {
        if (_tabVisible && this.active && this._favourites) {
            this._summaries.load(this._centreTypes());
        }
    },

    _visibilityChanged: function (active, _tabVisible) {
        clearInterval(this._ticker);
        if (active && _tabVisible) {
            this._now = Date.now();
            this._ticker = setInterval(() => this._tick(), TICK);
        }
    },

    _tick: function () {
        this._now = Date.now();
        this._summaries.refreshOutdated();
    },

    /**
     * The types of the favourites that have summaries: those that open an Entity Centre.
     */
    _centreTypes: function () {
        return this._favourites.filter(item => item.isCentre).map(item => item.key);
    },

    _openedItemChanged: function (openedItem) {
        if (openedItem) {
            this._summaries.forget(openedItem);
        }
    },

    /**
     * Requests the values for the card of the menu item of `type`, as `HomeSummaries` expects.
     * Failures are shown on cards rather than reported with toasts, as several requests could fail for the same reason.
     */
    _requestValues: function (type) {
        const retriever = this.$.summaryRetriever;
        retriever.url = `/menu_item_summary/${type}`;
        const request = retriever.generateRequest();
        return {
            completes: request.completes.then(({ response }) => {
                const result = this._serialiser.deserialise(response);
                // There is no result if the response is something else, e.g. the login page.
                if (!result || this._reflector.isError(result)) {
                    throw new Error(`The values for [${type}] could not be obtained.`);
                }
                return result.instance;
            }),
            abort: () => request.abort()
        };
    },

    _stateOf: function (item, _states) {
        return _states[item.key] || null;
    },

    _reloadTapped: function () {
        this._summaries.reload(this._centreTypes());
    },

    _cardReloadRequested: function (event) {
        this._summaries.reload([event.detail.menuItem]);
    },

    _cardOutdated: function (event) {
        const { menuItem, delay } = event.detail;
        this._summaries.outdate(menuItem, delay);
    },

    // Content

    /**
     * Shows the background that the application has for Home, if any (see `IWebUiBuilder.withHomeBackground`).
     */
    _showBackground: function ({ homeBackgroundImage, homeBackgroundColor, homeBackgroundImageStyle }) {
        if (homeBackgroundImage) {
            this.setAttribute('with-image', '');
            // The image is assigned last, as the style may have `background`, which resets it.
            this.$.image.style.cssText = homeBackgroundImageStyle;
            this.$.image.style.backgroundImage = `url("${homeBackgroundImage}")`;
        }
        if (homeBackgroundColor) {
            this.setAttribute('with-color', '');
            this.style.setProperty('--tg-home-background-color', homeBackgroundColor);
        }
    },

    /**
     * The description of a role, which is escaped, as it is entered by users and tooltips are HTML.
     */
    _calcRoleTooltip: function (role) {
        return role.desc ? escapeHtmlText(role.desc) : '';
    },

    _isEmpty: function (list) {
        return !list || list.length === 0;
    },

    _hasCentres: function (_favourites) {
        return !!_favourites && _favourites.some(item => item.isCentre);
    },

    _moduleOf: function (item, navigation) {
        return moduleOf(navigation, item);
    },

    _glyphOf: function (item, property, navigation) {
        return moduleOf(navigation, item)[property];
    },

    _calcModuleStyle: function (module, navigation) {
        return `order: ${navigation.modules.findIndex(other => other.key === module.key)};`;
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

    // Interaction

    _recentTapped: function (event) {
        this.fire('tg-navigation-item-selected', { item: event.model.item });
    },

    _starTapped: function (event) {
        tearDownEvent(event);
        const item = event.model.item;
        this.fire('tg-navigation-favourite-changed', { menuItem: item.key, favourite: !isFavourite(this.navigation, item.key) });
    },

    _rowKeyDown: function (event) {
        if (event.key === 'Enter' || event.key === ' ') {
            event.currentTarget.click();
            tearDownEvent(event);
        }
    }
});
