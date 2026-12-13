import '/resources/polymer/@polymer/polymer/polymer-legacy.js';

import '/resources/polymer/@polymer/iron-icon/iron-icon.js';
import '/resources/polymer/@polymer/iron-icons/iron-icons.js';
import '/resources/polymer/@polymer/paper-icon-button/paper-icon-button.js';
import '/resources/polymer/@polymer/paper-styles/color.js';

import '/resources/navigation/tg-module-glyph.js';

import { Polymer } from '/resources/polymer/@polymer/polymer/lib/legacy/polymer-fn.js';
import { html } from '/resources/polymer/@polymer/polymer/lib/utils/html-tag.js';
import { flush } from '/resources/polymer/@polymer/polymer/lib/utils/flush.js';
import { IronA11yKeysBehavior } from '/resources/polymer/@polymer/iron-a11y-keys-behavior/iron-a11y-keys-behavior.js';
import { IronOverlayBehavior, IronOverlayBehaviorImpl } from '/resources/polymer/@polymer/iron-overlay-behavior/iron-overlay-behavior.js';

import { isFavourite } from '/resources/navigation/tg-navigation-model.js';
import { highlightedParts, resultsFor } from '/resources/navigation/tg-palette-model.js';
import { hideTooltip } from '/resources/components/tg-tooltip-behavior.js';
import { deepestActiveElement, isInHierarchy, isMobileApp, tearDownEvent } from '/resources/reflection/tg-polymer-utils.js';

/**
 * The keys that open and close the palette.
 */
export const PALETTE_KEYS = 'f3 ctrl+k meta+k';

const template = html`
    <style>
        :host {
            position: fixed;
            top: 64px;
            left: 0;
            right: 0;
            display: flex;
            flex-direction: column;
            box-sizing: border-box;
            width: min(700px, 94%);
            max-height: min(640px, calc(100% - 96px));
            margin: 0 auto;
            overflow: hidden;
            border-radius: 8px;
            background-color: white;
            color: var(--paper-grey-900);
            font-size: 14px;
            box-shadow: 0 16px 48px rgba(0, 0, 0, .32), 0 4px 12px rgba(0, 0, 0, .2);
        }
        [hidden] {
            display: none !important;
        }
        .search {
            flex: none;
            display: flex;
            align-items: center;
            gap: 10px;
            padding: 0 16px;
            border-bottom: 1px solid var(--paper-grey-300);
            color: var(--paper-grey-600);
        }
        .search iron-icon {
            flex: none;
        }
        #input {
            flex: 1;
            min-width: 0;
            height: 54px;
            padding: 0;
            border: none;
            outline: none;
            background: none;
            font: inherit;
            font-size: 17px;
            color: var(--paper-grey-900);
        }
        #results {
            flex: 1;
            min-height: 0;
            overflow: auto;
            padding: 4px 0 8px;
        }
        .section {
            padding: 12px 18px 4px;
            font-size: 11px;
            font-weight: 500;
            letter-spacing: .07em;
            text-transform: uppercase;
            color: var(--paper-grey-600);
        }
        .result {
            display: flex;
            align-items: center;
            gap: 12px;
            padding: 6px 18px;
            cursor: pointer;
        }
        .result[aria-selected="true"] {
            background-color: var(--paper-light-blue-50);
        }
        tg-module-glyph {
            --tg-module-glyph-size: 30px;
            --tg-module-glyph-radius: 7px;
        }
        .label {
            flex: 1;
            min-width: 0;
            line-height: 1.35;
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
        .matched {
            font-weight: 500;
            color: var(--paper-light-blue-800);
        }
        .mark {
            flex: none;
            width: 18px;
            height: 18px;
            color: var(--paper-grey-500);
        }
        .mark[favourite] {
            color: var(--paper-yellow-800);
        }
        .empty {
            padding: 14px 18px;
            color: var(--paper-grey-600);
        }
        .footer {
            flex: none;
            display: flex;
            gap: 16px;
            padding: 8px 18px;
            border-top: 1px solid var(--paper-grey-300);
            font-size: 12px;
            color: var(--paper-grey-600);
        }
        .key {
            font-weight: 500;
            color: var(--paper-grey-800);
        }
        #closeButton {
            flex: none;
            margin-left: -12px;
        }
        /* On phones, the palette takes the part of the screen that is not covered by the keyboard, see _fitViewport. */
        :host([mobile]) {
            top: var(--tg-palette-top, 0);
            width: 100%;
            height: var(--tg-palette-height, 100%);
            max-height: none;
            border-radius: 0;
        }
        :host([mobile]) #results {
            overscroll-behavior: contain;
        }
        :host([mobile]) .result {
            min-height: 54px;
            box-sizing: border-box;
        }
    </style>
    <div class="search">
        <iron-icon icon="icons:search" hidden$="[[mobile]]"></iron-icon>
        <paper-icon-button id="closeButton" icon="icons:arrow-back" aria-label="Close" hidden$="[[!mobile]]" on-tap="close" on-mousedown="_closePressed"></paper-icon-button>
        <input id="input" type="text" value="{{_query::input}}" placeholder="Search menu items and actions…" autocomplete="off" spellcheck="false"
               role="combobox" aria-label="Search menu items and actions" aria-autocomplete="list" aria-expanded="true" aria-controls="results" aria-activedescendant$="[[_calcOptionId(_selected)]]">
    </div>
    <div id="results" role="listbox" aria-label="Results">
        <template id="resultList" is="dom-repeat" items="[[_results]]" as="result">
            <div class="section" role="presentation" hidden$="[[!_startsSection(result, index, _results)]]">[[result.section]]</div>
            <div class="result" id$="[[_calcOptionId(index)]]" role="option" aria-selected$="[[_calcSelected(index, _selected)]]" tooltip-text$="[[result.desc]]" on-tap="_resultTapped" on-mousedown="_resultPressed" on-pointermove="_pointerMoved">
                <tg-module-glyph glyph="[[result.module.glyph]]" icon="[[result.module.icon]]" bg-color="[[result.module.bgColor]]" caption-bg-color="[[result.module.captionBgColor]]"></tg-module-glyph>
                <div class="label">
                    <div class="title"><template is="dom-repeat" items="[[_calcParts(result.title, _shownQuery)]]"><span class$="[[_calcPartClass(item)]]">[[item.part]]</span></template></div>
                    <div class="location"><template is="dom-repeat" items="[[_calcParts(result.location, _shownQuery)]]"><span class$="[[_calcPartClass(item)]]">[[item.part]]</span></template></div>
                </div>
                <iron-icon class="mark" icon="[[_calcMark(result, navigation)]]" favourite$="[[!result.action]]"></iron-icon>
            </div>
        </template>
        <div class="empty" hidden$="[[!_emptyText]]">[[_emptyText]]</div>
    </div>
    <div class="footer" hidden$="[[mobile]]">
        <span><span class="key">↑↓</span> move</span>
        <span><span class="key">↵</span> open</span>
        <span><span class="key">Esc</span> close</span>
    </div>`;

template.setAttribute('strip-whitespace', '');

/**
 * The palette: a search over the menu items that the user can open, and the tile actions of their modules.
 * Without a query, it shows favourites and recently opened items. What is found, and in which order, is determined by `tg-palette-model.js`.
 *
 * The palette opens over the page and its dialogs with `open()`, and takes focus.
 * The arrow keys select a result, and Enter or a tap chooses it. Esc, `PALETTE_KEYS`, and a tap outside close the palette.
 * Focus then returns to where it was.
 * On phones, the palette takes the whole screen above the keyboard, and has a button that closes it.
 *
 * Events, which are handled by `TgNavigationBehavior`, are fired after the palette has closed, so that a dialog of an action does not open under it:
 *
 * - `tg-navigation-item-selected`: `item` of the model has been chosen.
 * - `tg-navigation-action-selected`: `action`, a tile action, has been chosen.
 */
Polymer({
    _template: template,

    is: 'tg-palette',

    behaviors: [IronOverlayBehavior],

    hostAttributes: {
        role: 'dialog',
        'aria-label': 'Search menu items and actions'
    },

    properties: {
        /**
         * The navigation model, see `tg-navigation-model.js`.
         */
        navigation: Object,

        mobile: {
            type: Boolean,
            value: isMobileApp,
            reflectToAttribute: true
        },

        /**
         * The part of the page that is visible, which the keyboard of a phone reduces.
         */
        _viewport: {
            type: Object,
            value: () => window.visualViewport
        },

        _query: {
            type: String,
            value: ''
        },

        _results: {
            type: Array,
            value: () => []
        },

        /**
         * The query that `_results` are for.
         */
        _shownQuery: String,

        /**
         * The index of the selected result.
         */
        _selected: {
            type: Number,
            value: 0
        },

        _emptyText: String
    },

    observers: ['_updateResults(navigation, _query, opened)', '_trackViewport(mobile, opened)'],

    listeners: {
        'pointerdown': '_pointerDown',
        'keydown': '_keyDown',
        'iron-overlay-closed': '_closed'
    },

    created: function () {
        this._fitViewport = this._fitViewport.bind(this);
    },

    ready: function () {
        // Toasts that remain open are overlays on top too, and keys are not for them.
        this.alwaysOnTop = true;
        this.withBackdrop = true;
    },

    /**
     * Opens the palette, and moves focus to the search at once.
     *
     * iOS shows the keyboard only if focus moves while a `click` is being handled, whereas an overlay appears and receives focus in the next frame.
     * So the palette is displayed beforehand, and where focus returns to is recorded here rather than by the overlay.
     * For the same reason, buttons that open the palette should listen to `click` rather than to `tap` of Polymer, which is fired at the end of a touch.
     */
    open: function () {
        if (!this.opened) {
            this._elementToFocus = deepestActiveElement();
            IronOverlayBehaviorImpl.open.call(this);
            this.style.display = '';
            this.$.input.focus();
        }
    },

    /**
     * The element that receives focus when the palette opens.
     */
    get _focusNode () {
        return this.$.input;
    },

    /**
     * The position is determined by styles, so it needs no preparation, during which the palette would be hidden and could lose focus.
     */
    refit: function () {},
    _preparePositioning: function () {},
    _finishPositioning: function () {},

    _trackViewport: function (mobile, opened) {
        if (this._viewport) {
            const toggleListener = mobile && opened ? 'addEventListener' : 'removeEventListener';
            this._viewport[toggleListener]('resize', this._fitViewport);
            this._viewport[toggleListener]('scroll', this._fitViewport);
            if (mobile && opened) {
                this._fitViewport();
            }
        }
    },

    /**
     * The keyboard of a phone covers the bottom of the page without changing its size, and may move the page up.
     * The palette takes the part that remains visible, so that the search and the results are there.
     */
    _fitViewport: function () {
        this.style.setProperty('--tg-palette-top', `${this._viewport.offsetTop}px`);
        this.style.setProperty('--tg-palette-height', `${this._viewport.height}px`);
    },

    _updateResults: function (navigation, _query, opened) {
        if (navigation && opened) {
            this._shownQuery = _query;
            this._results = resultsFor(navigation, _query);
            this._emptyText = this._results.length > 0 ? ''
                : _query.trim() ? 'No menu items or actions match.'
                : 'Type to search the menu items and actions that are available to you.';
            this._selected = 0;
            this.$.results.scrollTop = 0;
        }
    },

    // Presentation

    _startsSection: function (result, index, _results) {
        return index === 0 || !_results[index - 1] || _results[index - 1].section !== result.section;
    },

    _calcOptionId: function (index) {
        return `result${index}`;
    },

    _calcSelected: function (index, _selected) {
        return String(index === _selected);
    },

    _calcParts: function (text, _shownQuery) {
        return highlightedParts(text, _shownQuery);
    },

    _calcPartClass: function ({ matched }) {
        return matched ? 'matched' : '';
    },

    /**
     * A menu item is marked if it is a favourite, and an action is marked with its own icon.
     */
    _calcMark: function (result, navigation) {
        return result.action ? result.action.icon : isFavourite(navigation, result.item.key) ? 'icons:star' : '';
    },

    // Interaction

    /**
     * Keys are not for the page, or a dialog, that the palette is shown over.
     */
    _keyDown: function (event) {
        event.stopPropagation();
        const step = { ArrowDown: 1, ArrowUp: -1 }[event.key];
        if (step) {
            this._select(step);
        } else if (event.key === 'Enter') {
            this._choose(this._results[this._selected]);
        } else if (IronA11yKeysBehavior.keyboardEventMatchesKeys(event, PALETTE_KEYS)) {
            this.close();
        } else {
            return;
        }
        tearDownEvent(event);
    },

    /**
     * Selects the next or the previous result, where the first one follows the last one.
     */
    _select: function (step) {
        const count = this._results.length;
        if (count > 0) {
            this._selected = (this._selected + step + count) % count;
            flush(); // renders the results, if they have just changed
            this.$.results.querySelector('[aria-selected="true"]').scrollIntoView({ block: 'nearest' });
        }
    },

    _pointerMoved: function (event) {
        this._selected = event.model.index;
    },

    _resultTapped: function (event) {
        this._choose(event.model.result);
    },

    _pointerDown: function (event) {
        this._isTouched = event.pointerType !== 'mouse';
    },

    /**
     * A touch counts as a tap once it has ended.
     * However, while the search has focus, iOS reports the end of a touch of anything else only with the next touch.
     * It fires the mouse events of a tap in time, and `mousedown` even if the keyboard disappears, unlike `click`.
     * So `mousedown` after a touch closes the palette too, and the tap that is reported later finds it closed.
     */
    _closePressed: function () {
        if (this._isTouched) {
            this.close();
        }
    },

    /**
     * See `_closePressed`.
     */
    _resultPressed: function (event) {
        if (this._isTouched) {
            this._choose(event.model.result);
        }
    },

    /**
     * Returns focus to where it was when the palette was opened, unless it has been moved elsewhere meanwhile.
     */
    _restoreFocus: function () {
        const activeElement = deepestActiveElement();
        if (this._elementToFocus && (!activeElement || activeElement === document.body || isInHierarchy(this, activeElement))) {
            this._elementToFocus.focus();
        }
        this._elementToFocus = null;
    },

    _choose: function (result) {
        if (result && this.opened) {
            this._chosen = result;
            this.close();
        }
    },

    _closed: function () {
        hideTooltip();
        this._restoreFocus();
        const result = this._chosen;
        this._chosen = null;
        this._query = '';
        if (result && result.action) {
            this.fire('tg-navigation-action-selected', { action: result.action });
        } else if (result) {
            this.fire('tg-navigation-item-selected', { item: result.item });
        }
    }
});
