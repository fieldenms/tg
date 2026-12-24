import '/resources/polymer/@polymer/polymer/polymer-legacy.js';

import '/resources/polymer/@polymer/iron-dropdown/iron-dropdown.js';
import '/resources/polymer/@polymer/iron-icons/iron-icons.js';
import '/resources/polymer/@polymer/paper-icon-button/paper-icon-button.js';

import '/resources/navigation/tg-navigation-panel.js';

import { Polymer } from '/resources/polymer/@polymer/polymer/lib/legacy/polymer-fn.js';
import { html } from '/resources/polymer/@polymer/polymer/lib/utils/html-tag.js';

import { FAVOURITES, RECENT } from '/resources/navigation/tg-navigation-panel.js';
import { hideTooltip } from '/resources/components/tg-tooltip-behavior.js';
import { offsetWithinWindow } from '/resources/reflection/tg-polymer-utils.js';

/** The width of `.content` in pixels. */
const WIDTH = 340;

const template = html`
    <style>
        :host {
            display: flex;
            flex: none;
            align-items: center;
        }
        :host([hidden]) {
            display: none !important;
        }
        .content {
            display: flex;
            flex-direction: column;
            width: 340px;
            max-width: calc(100vw - 16px);
            border-radius: 4px;
            overflow: hidden;
            background-color: white;
            box-shadow: 0 12px 32px rgba(0, 0, 0, .28), 0 4px 10px rgba(0, 0, 0, .16);
        }
        tg-navigation-panel {
            flex: 0 1 auto;
            min-height: 0;
            max-height: 460px;
            --tg-navigation-panel-width: 100%;
        }
    </style>
    <paper-icon-button id="favouritesButton" icon="icons:star-border" aria-label="Favourites" tooltip-text="Favourites" on-pointerdown="_buttonPressed" on-tap="_favouritesTapped"></paper-icon-button>
    <paper-icon-button id="recentButton" icon="icons:history" aria-label="Recent" tooltip-text="Recent" on-pointerdown="_buttonPressed" on-tap="_recentTapped"></paper-icon-button>
    <iron-dropdown id="dropdown" opened="{{_opened}}" horizontal-align="right" vertical-align="top" vertical-offset="40" allow-outside-scroll restore-focus-on-close on-iron-overlay-closed="_closed">
        <div slot="dropdown-content" class="content">
            <template is="dom-if" if="[[_view]]">
                <tg-navigation-panel mode="dropdown" navigation="[[navigation]]" view="[[_view]]" shown="[[_opened]]" current-path="[[currentPath]]"></tg-navigation-panel>
            </template>
        </div>
    </iron-dropdown>`;

template.setAttribute('strip-whitespace', '');

/**
 * Favourites and recent items in the toolbars of the classic navigation: two buttons, each of which opens its list as a dropdown.
 * A list is a panel of the new navigation, so items have their locations and stars, and favourites can be reordered.
 * The panel is created once a list is opened for the first time, as each module page has this element.
 *
 * The events of the panel are handled by `TgNavigationBehavior`. The dropdown closes once an item or a record has been selected.
 */
Polymer({
    _template: template,

    is: 'tg-navigation-lists',

    properties: {
        /**
         * The navigation model, see `tg-navigation-model.js`.
         */
        navigation: Object,

        /**
         * The path of the menu item that is currently open.
         */
        currentPath: String,

        /**
         * The view of the panel in the dropdown, which is retained while the dropdown is closed.
         */
        _view: String,

        _opened: {
            type: Boolean,
            value: false
        }
    },

    listeners: {
        'tg-navigation-item-selected': '_close',
        'tg-navigation-record-selected': '_close'
    },

    /**
     * The dropdown closes upon a tap outside of it, including one on a button, and this happens before that tap is handled.
     * So, the list that was open is recorded beforehand, as otherwise the tap would open it again.
     */
    _buttonPressed: function () {
        this._openedView = this.$.dropdown.opened ? this._view : null;
    },

    _favouritesTapped: function () {
        this._toggle(FAVOURITES, this.$.favouritesButton);
    },

    _recentTapped: function () {
        this._toggle(RECENT, this.$.recentButton);
    },

    _toggle: function (view, button) {
        if (this._openedView === view) {
            this._close();
        } else {
            this._view = view;
            this.$.dropdown.positionTarget = button;
            this.$.dropdown.horizontalOffset = offsetWithinWindow(button, WIDTH);
            this.$.dropdown.open();
        }
        this._openedView = null;
    },

    _close: function () {
        this.$.dropdown.close();
    },

    _closed: function () {
        // A tooltip of the list would otherwise remain until the pointer moves.
        hideTooltip();
    }
});
