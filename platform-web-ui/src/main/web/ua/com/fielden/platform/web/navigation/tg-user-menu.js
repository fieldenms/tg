import '/resources/polymer/@polymer/polymer/polymer-legacy.js';

import '/resources/polymer/@polymer/iron-dropdown/iron-dropdown.js';
import '/resources/polymer/@polymer/iron-icon/iron-icon.js';
import '/resources/polymer/@polymer/iron-icons/iron-icons.js';
import '/resources/polymer/@polymer/paper-styles/color.js';

import '/resources/images/tg-icons.js';

import { Polymer } from '/resources/polymer/@polymer/polymer/lib/legacy/polymer-fn.js';
import { html } from '/resources/polymer/@polymer/polymer/lib/utils/html-tag.js';

import { isMobileApp, offsetWithinWindow, tearDownEvent } from '/resources/reflection/tg-polymer-utils.js';

/** The width of `.content` in pixels. */
const WIDTH = 300;

const template = html`
    <style>
        :host {
            display: flex;
            align-items: center;
            min-width: 0;
        }
        [hidden] {
            display: none !important;
        }
        #trigger {
            display: flex;
            align-items: center;
            min-width: 0;
            height: 32px;
            padding: 0 4px 0 10px;
            border-radius: 16px;
            font-size: 1rem;
            cursor: pointer;
            outline: none;
        }
        #trigger:hover, #trigger:focus-visible {
            background-color: rgba(255, 255, 255, .16);
        }
        #trigger iron-icon {
            flex: none;
            width: 18px;
            height: 18px;
        }
        .truncate {
            white-space: nowrap;
            overflow: hidden;
            text-overflow: ellipsis;
        }
        .content {
            width: 300px;
            padding: 6px 0;
            border-radius: 4px;
            background-color: white;
            color: var(--paper-grey-900);
            font-size: 14px;
            box-shadow: 0 12px 32px rgba(0, 0, 0, .28), 0 4px 10px rgba(0, 0, 0, .16);
        }
        .user {
            padding: 8px 16px 10px;
            border-bottom: 1px solid var(--paper-grey-200);
            font-weight: 500;
            overflow-wrap: anywhere;
        }
        .option {
            display: flex;
            align-items: center;
            gap: 12px;
            min-height: 42px;
            box-sizing: border-box;
            padding: 6px 16px;
            cursor: pointer;
            outline: none;
        }
        .option:hover, .option:focus-visible {
            background-color: var(--paper-grey-100);
        }
        .option > span {
            flex: 1;
        }
        .option > iron-icon {
            width: 18px;
            height: 18px;
            color: var(--paper-grey-700);
        }
        .note {
            margin: -4px 0 4px;
            padding: 0 16px 10px;
            border-bottom: 1px solid var(--paper-grey-200);
            font-size: 12px;
            color: var(--paper-grey-600);
        }
        .switch {
            position: relative;
            flex: none;
            width: 36px;
            height: 14px;
            border-radius: 7px;
            background-color: var(--paper-grey-400);
            transition: background-color .15s;
        }
        .switch::after {
            content: "";
            position: absolute;
            left: -2px;
            top: -3px;
            width: 20px;
            height: 20px;
            border-radius: 50%;
            background-color: var(--paper-grey-50);
            box-shadow: 0 1px 3px rgba(0, 0, 0, .12), 0 1px 2px rgba(0, 0, 0, .18);
            transition: left .15s, background-color .15s;
        }
        [aria-checked="true"] > .switch {
            background-color: var(--paper-light-blue-200);
        }
        [aria-checked="true"] > .switch::after {
            left: 18px;
            background-color: var(--paper-light-blue-700);
        }
    </style>
    <div id="trigger" role="button" tabindex="0" aria-haspopup="true" tooltip-text="User menu" on-pointerdown="_triggerPressed" on-tap="_triggerTapped" on-keydown="_keyDown">
        <span class="truncate">[[userName]]</span>
        <iron-icon icon="icons:arrow-drop-down"></iron-icon>
    </div>
    <iron-dropdown id="dropdown" horizontal-align="right" vertical-align="top" vertical-offset="36" restore-focus-on-close>
        <div slot="dropdown-content" class="content" role="menu" on-keydown="_keyDown">
            <div id="user" class="user" hidden$="[[!mobile]]">[[userName]]</div>
            <div id="navigationSwitch" class="option" role="menuitemcheckbox" aria-checked$="[[_calcChecked(classicNavigation)]]" tabindex="0" on-tap="_navigationTapped">
                <span>New navigation</span>
                <div class="switch"></div>
            </div>
            <div class="note">[[_calcNote(classicNavigation)]] The choice is remembered for you on all devices.</div>
            <div id="resetStrip" class="option" role="menuitem" tabindex="0" hidden$="[[!canResetStrip]]" on-tap="_resetStripTapped">
                <iron-icon icon="icons:refresh"></iron-icon>
                <span>Reset the order of modules</span>
            </div>
            <div id="logout" class="option" role="menuitem" tabindex="0" on-tap="_logoutTapped">
                <iron-icon icon="tg-icons:logout"></iron-icon>
                <span>Logout</span>
            </div>
        </div>
    </iron-dropdown>`;

template.setAttribute('strip-whitespace', '');

/**
 * The menu of the current user, which opens by tapping the name of the user: the choice between the new and the classic navigation, the order of modules, and logging out.
 *
 * Events, which are handled by `TgNavigationBehavior`:
 *
 * - `tg-navigation-switched`: the classic navigation is to be used or not, depending on `classicNavigation`.
 * - `tg-navigation-order-reset`: the default order of modules is to be restored.
 */
Polymer({
    _template: template,

    is: 'tg-user-menu',

    properties: {
        userName: String,

        classicNavigation: {
            type: Boolean,
            value: false
        },

        /**
         * On phones, the name of the user can be shortened in the title bar, and so it is repeated in the menu.
         */
        mobile: {
            type: Boolean,
            value: isMobileApp
        },

        /**
         * Determines whether the order of modules can be reset.
         */
        canResetStrip: {
            type: Boolean,
            value: false
        }
    },

    _calcChecked: function (classicNavigation) {
        return String(!classicNavigation);
    },

    _calcNote: function (classicNavigation) {
        return classicNavigation ? 'Modules on a strip with panels, favourites and recent items.' : 'Switch back to the classic menu at any time.';
    },

    /**
     * The dropdown closes upon a tap outside of it, including one on the trigger, and this happens before that tap is handled.
     * So, whether it was opened is recorded beforehand, as otherwise the tap would open it again.
     */
    _triggerPressed: function () {
        this._wasOpened = this.$.dropdown.opened;
    },

    _triggerTapped: function () {
        if (this._wasOpened) {
            this.$.dropdown.close();
        } else {
            this.$.dropdown.horizontalOffset = offsetWithinWindow(this, WIDTH);
            this.$.dropdown.open();
        }
        this._wasOpened = false;
    },

    _navigationTapped: function () {
        this.$.dropdown.close();
        this.fire('tg-navigation-switched', { classicNavigation: !this.classicNavigation });
    },

    _resetStripTapped: function () {
        this.$.dropdown.close();
        this.fire('tg-navigation-order-reset', { module: null });
    },

    _logoutTapped: function () {
        this.$.dropdown.close();
        window.location.href = '/logout';
    },

    _keyDown: function (event) {
        if (event.key === 'Enter' || event.key === ' ') {
            event.composedPath()[0].click();
            tearDownEvent(event);
        }
    }
});
