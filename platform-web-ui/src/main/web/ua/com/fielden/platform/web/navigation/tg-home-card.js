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
import { TgSseBehavior } from '/resources/sse/tg-sse-behavior.js';
import { ageOf, hasValues, presentValues } from '/resources/navigation/tg-home-summaries.js';
import moment from '/resources/polymer/lib/moment-lib.js';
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
        .main-footer {
            display: flex;
            align-items: center;
            gap: 8px;
            margin-bottom: 4px;
            font-size: 12px;
        }
        .main-label {
            flex: 1;
            min-width: 0;
            color: var(--paper-grey-700);
        }
        .age {
            flex: none;
            display: flex;
            align-items: center;
            gap: 4px;
            font-size: 11px;
            color: var(--paper-grey-600);
        }
        .age iron-icon {
            width: 14px;
            height: 14px;
            color: var(--paper-orange-700);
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
            <paper-icon-button id="refreshButton" hidden$="[[!_canReload(item, state)]]" icon="icons:refresh" tooltip-text="Refresh this favourite" on-tap="_reloadTapped"></paper-icon-button>
            <iron-icon class="star" icon="icons:star" tooltip-text="Remove from favourites" on-tap="_starTapped"></iron-icon>
        </div>
        <div class="content">
            <paper-spinner active="[[_isWaiting(state)]]" hidden$="[[!_isWaiting(state)]]" alt="Loading the summaries"></paper-spinner>
            <div class="values" hidden$="[[!_main]]">
                <div tooltip-text$="[[_calcTooltip(_main.desc)]]">
                    <div class="main-value truncate" long$="[[_isLong(_main)]]">[[_main.value]]</div>
                    <div class="main-footer">
                        <div class="main-label truncate">[[_main.label]]</div>
                        <div class="age" tooltip-text$="[[_calcAgeTooltip(state)]]">
                            <iron-icon icon="icons:cloud-off" hidden$="[[!state.isFailed]]"></iron-icon>
                            <span>[[_calcAge(state, now)]]</span>
                        </div>
                    </div>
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
    TIME_BUDGET_EXCEEDED: { icon: 'icons:hourglass-empty', text: 'The summaries take too long.', canRetry: true },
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
 * - `tg-navigation-item-selected`: `item` has been selected, and its centre should be run if the card shows values (`run`).
 * - `tg-navigation-favourite-changed`: the item of type `menuItem` is no longer to be a favourite.
 *
 * Events with `menuItem` for `tg-home`:
 *
 * - `tg-home-card-reload-requested`: the summaries are to be computed again.
 * - `tg-home-card-outdated`: the data of the centre have changed, which an SSE event with `eventSourceClass` has told. The summaries are to be computed again in `delay` milliseconds or later.
 */
Polymer({
    _template: template,

    is: 'tg-home-card',

    behaviors: [TgSseBehavior],

    properties: {
        /**
         * Events are passed on at once, as it is Home that decides when to react.
         */
        useTimerBasedScheduling: {
            type: Boolean,
            value: false
        },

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
         * The current time in milliseconds, which the age of the values is calculated for.
         */
        now: Number,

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
        this.dataHandler = msg => this.fire('tg-home-card-outdated', { menuItem: this.item.key, delay: this.calcSseDelay(msg) });
    },

    ready: function () {
        this.toggleAttribute('touch', isTouchEnabled());
    },

    _stateChanged: function (state) {
        const values = state && state.values;
        const [main = null, ...others] = hasValues(state) ? presentValues(values, this._reflector.tg_valueToString.bind(this._reflector)) : [];
        this._main = main;
        this._others = others;
        this._note = state && state.isFailed && !main ? FAILURE
            : values && NOTES[values.noValuesReason] ? { ...NOTES[values.noValuesReason], desc: values.noValuesMessage }
            : null;
        this._configuration = values && values.configTitle || '';
    },

    _isLoading: function (state) {
        return !!state && !!state.isLoading;
    },

    /**
     * Values are shown while they are being computed again.
     */
    _isWaiting: function (state) {
        return this._isLoading(state) && !hasValues(state);
    },

    _calcAge: function (state, now) {
        return !hasValues(state) ? '' : state.isLoading ? 'updating…' : ageOf(state.time, now);
    },

    /**
     * The time is that of the user, also if the application works in the time zone of the server.
     */
    _calcAgeTooltip: function (state) {
        return !hasValues(state) ? '' : `${state.isFailed ? 'The summaries could not be refreshed.<br>' : ''}Last refreshed at ${moment(state.time).tz(moment.tz.guess(true)).format('L LT')}.`;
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

    /**
     * The records behind the values are shown right away, for which the centre needs to be run.
     * Without values, running it could fail or replace generated data, and if they have taken too long to compute, so would the records.
     */
    _cardTapped: function () {
        this.fire('tg-navigation-item-selected', { item: this.item, run: hasValues(this.state) && !this.state.isTimedOut });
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
