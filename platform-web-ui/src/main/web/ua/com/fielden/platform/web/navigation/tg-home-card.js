import '/resources/polymer/@polymer/polymer/polymer-legacy.js';

import '/resources/polymer/@polymer/iron-icon/iron-icon.js';
import '/resources/polymer/@polymer/iron-icons/iron-icons.js';
import '/resources/polymer/@polymer/paper-icon-button/paper-icon-button.js';
import '/resources/polymer/@polymer/paper-spinner/paper-spinner.js';
import '/resources/polymer/@polymer/paper-styles/color.js';

import '/resources/navigation/tg-module-glyph.js';

import { Polymer } from '/resources/polymer/@polymer/polymer/lib/legacy/polymer-fn.js';
import { html } from '/resources/polymer/@polymer/polymer/lib/utils/html-tag.js';

import { TgReflector } from '/app/tg-reflector.js';
import { presentValues } from '/resources/navigation/tg-home-summaries.js';
import { escapeHtmlText, isTouchEnabled, tearDownEvent } from '/resources/reflection/tg-polymer-utils.js';

const template = html`
    <style>
        :host {
            display: block;
            min-width: 0;
        }
        [hidden] {
            display: none !important;
        }
        .truncate {
            white-space: nowrap;
            overflow: hidden;
            text-overflow: ellipsis;
        }
        #card {
            position: relative;
            display: flex;
            flex-direction: column;
            box-sizing: border-box;
            height: 100%;
            min-height: 164px;
            padding: 12px 8px 12px 14px;
            border-radius: 4px;
            background-color: white;
            box-shadow: 0 1px 3px rgba(0, 0, 0, .16), 0 1px 2px rgba(0, 0, 0, .12);
            cursor: pointer;
            outline: none;
            transition: box-shadow .15s;
        }
        #card:hover {
            box-shadow: 0 4px 10px rgba(0, 0, 0, .18), 0 2px 4px rgba(0, 0, 0, .12);
        }
        #card:focus-visible {
            box-shadow: 0 0 0 2px var(--paper-light-blue-200);
        }
        .header {
            display: flex;
            align-items: flex-start;
        }
        tg-module-glyph {
            margin-right: 10px;
            --tg-module-glyph-size: 32px;
            --tg-module-glyph-radius: 8px;
        }
        .heading {
            flex: 1;
            min-width: 0;
        }
        .title {
            font-size: 14px;
            font-weight: 500;
            line-height: 1.3;
        }
        .location {
            font-size: 12px;
            line-height: 1.3;
            color: var(--paper-grey-600);
        }
        #refreshButton, .star {
            flex: none;
            box-sizing: border-box;
            width: 28px;
            height: 28px;
            padding: 5px;
            color: var(--paper-grey-500);
        }
        /* Below the star, where it does not take any space from the title. */
        #refreshButton {
            position: absolute;
            top: 42px;
            right: 8px;
            border-radius: 50%;
            background-color: white;
            visibility: hidden;
        }
        #card:hover #refreshButton, #card:focus-within #refreshButton, :host([touch]) #refreshButton {
            visibility: visible;
        }
        .star {
            border-radius: 50%;
            color: var(--paper-yellow-800);
        }
        .star:hover {
            background-color: rgba(0, 0, 0, .06);
        }
        .content {
            flex: 1;
            display: flex;
            flex-direction: column;
            justify-content: flex-end;
            padding: 10px 6px 0 0;
        }
        paper-spinner {
            width: 24px;
            height: 24px;
        }
        .main-value {
            font-size: 30px;
            font-weight: 300;
            line-height: 1.2;
        }
        .main-value[long] {
            font-size: 22px;
        }
        .main-label {
            margin-bottom: 4px;
            font-size: 12px;
            color: var(--paper-grey-700);
        }
        .other {
            display: flex;
            gap: 8px;
            border-top: 1px solid var(--paper-grey-200);
            font-size: 12px;
            line-height: 1.7;
            color: var(--paper-grey-700);
        }
        .other > :first-child {
            flex: 1;
            min-width: 0;
        }
        .other-value {
            flex: none;
            font-weight: 500;
            font-variant-numeric: tabular-nums;
            color: var(--paper-grey-900);
        }
        .note {
            display: flex;
            align-items: center;
            gap: 8px;
            font-size: 12px;
            line-height: 1.4;
            color: var(--paper-grey-700);
        }
        .note iron-icon {
            flex: none;
            width: 18px;
            height: 18px;
            color: var(--paper-grey-500);
        }
        .note[warning] iron-icon {
            color: var(--paper-orange-700);
        }
        #retryButton {
            flex: none;
            padding: 0;
            border: none;
            background: none;
            font: inherit;
            color: var(--paper-light-blue-700);
            cursor: pointer;
        }
        .configuration {
            margin-top: 2px;
            font-size: 12px;
            font-style: italic;
            color: var(--paper-grey-600);
        }
    </style>
    <div id="card" role="link" tabindex="0" aria-label$="[[item.title]]" on-tap="_cardTapped" on-keydown="_keyDown">
        <div class="header">
            <tg-module-glyph glyph="[[module.glyph]]" icon="[[module.icon]]" bg-color="[[module.bgColor]]" caption-bg-color="[[module.captionBgColor]]"></tg-module-glyph>
            <div class="heading" tooltip-text$="[[item.desc]]">
                <div class="title truncate">[[item.title]]</div>
                <div class="location truncate">[[item.location]]</div>
            </div>
            <paper-icon-button id="refreshButton" hidden$="[[!_canReload(item, state)]]" icon="icons:refresh" tooltip-text="Compute the summaries again" on-tap="_reloadTapped"></paper-icon-button>
            <iron-icon class="star" icon="icons:star" tooltip-text="Remove from favourites" on-tap="_starTapped"></iron-icon>
        </div>
        <div class="content">
            <paper-spinner active="[[_isLoading(state)]]" hidden$="[[!_isLoading(state)]]" alt="Computing the summaries"></paper-spinner>
            <div class="values" hidden$="[[!_main]]">
                <div tooltip-text$="[[_calcTooltip(_main.desc)]]">
                    <div class="main-value truncate" long$="[[_isLong(_main)]]">[[_main.value]]</div>
                    <div class="main-label truncate">[[_main.label]]</div>
                </div>
                <template is="dom-repeat" items="[[_others]]">
                    <div class="other" tooltip-text$="[[_calcTooltip(item.desc)]]">
                        <span class="truncate">[[item.label]]</span>
                        <span class="other-value">[[item.value]]</span>
                    </div>
                </template>
            </div>
            <div class="note" hidden$="[[!_note]]" warning$="[[_note.isWarning]]" tooltip-text$="[[_calcTooltip(_note.desc)]]">
                <iron-icon icon="[[_note.icon]]"></iron-icon>
                <span>[[_note.text]]</span>
                <button id="retryButton" type="button" hidden$="[[!_note.canRetry]]" on-tap="_reloadTapped">Try again</button>
            </div>
            <div class="configuration truncate" hidden$="[[!_configuration]]">[[_configuration]]</div>
        </div>
    </div>`;

template.setAttribute('strip-whitespace', '');

/**
 * What a card shows if there are no values, by the reason that the server has provided.
 * An item without a centre has no values by its nature, and so nothing is shown for it.
 */
const NOTES = {
    INVALID_CRITERIA: { icon: 'icons:error-outline', text: 'Selection criteria need attention.', isWarning: true },
    TIME_LIMIT_EXCEEDED: { icon: 'icons:hourglass-empty', text: 'The summaries take too long.', canRetry: true },
    ACCESS_DENIED: { icon: 'icons:lock-outline', text: 'You have no access to the summaries.' },
    GENERATED_DATA: { icon: 'icons:info-outline', text: 'The summaries are available upon running the view.' }
};

const FAILURE = { icon: 'icons:cloud-off', text: 'The summaries could not be obtained.', canRetry: true, isWarning: true };

/**
 * The number of characters, from which the main value is shown in a smaller font.
 */
const LONG_VALUE_LENGTH = 12;

/**
 * A card on Home, which presents a favourite menu item: its module, title and location, and the summaries of its centre.
 *
 * Tapping the card opens the item.
 *
 * Events, which are handled by `TgNavigationBehavior`:
 *
 * - `tg-navigation-item-selected`: `item` has been selected.
 * - `tg-navigation-favourite-changed`: the item of type `menuItem` is no longer to be a favourite.
 *
 * Event `tg-home-card-reload-requested`, with `menuItem`, is for `tg-home`: the summaries are to be computed again.
 */
Polymer({
    _template: template,

    is: 'tg-home-card',

    properties: {
        /**
         * An item of the navigation model, see `tg-navigation-model.js`.
         */
        item: Object,

        /**
         * The module of the item.
         */
        module: Object,

        /**
         * The state of the summaries, as returned by `HomeSummaries.stateOf`.
         */
        state: {
            type: Object,
            value: null,
            observer: '_stateChanged'
        },

        /**
         * The main value, the other ones, the note that is shown in place of them, and the title of the centre configuration, unless it is the default one.
         */
        _main: Object,

        _others: Array,

        _note: Object,

        _configuration: String
    },

    created: function () {
        this._reflector = new TgReflector();
    },

    ready: function () {
        this.toggleAttribute('touch', isTouchEnabled());
    },

    _stateChanged: function (state) {
        const values = state && state.values;
        const hasValues = !!values && !values.noValuesReason;
        const [main = null, ...others] = hasValues ? presentValues(values, this._reflector.tg_valueToString.bind(this._reflector)) : [];
        this._main = main;
        this._others = others;
        this._note = state && state.isFailed ? FAILURE
            : values && NOTES[values.noValuesReason] ? { ...NOTES[values.noValuesReason], desc: values.noValuesMessage }
            : null;
        this._configuration = values && values.configTitle || '';
    },

    _isLoading: function (state) {
        return !!state && !!state.isLoading;
    },

    _canReload: function (item, state) {
        return item.isCentre && !this._isLoading(state);
    },

    _isLong: function (_main) {
        return !!_main && _main.value.length >= LONG_VALUE_LENGTH;
    },

    /**
     * Tooltips are rendered as HTML, while these texts may contain what users have entered.
     */
    _calcTooltip: function (desc) {
        return desc ? escapeHtmlText(desc) : '';
    },

    _cardTapped: function () {
        this.fire('tg-navigation-item-selected', { item: this.item });
    },

    _starTapped: function (event) {
        tearDownEvent(event);
        this.fire('tg-navigation-favourite-changed', { menuItem: this.item.key, favourite: false });
    },

    _reloadTapped: function (event) {
        tearDownEvent(event);
        this.fire('tg-home-card-reload-requested', { menuItem: this.item.key });
    },

    _keyDown: function (event) {
        if ((event.key === 'Enter' || event.key === ' ') && event.composedPath()[0] === this.$.card) {
            this.$.card.click();
            tearDownEvent(event);
        }
    }
});
