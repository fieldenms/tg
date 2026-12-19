import '/resources/polymer/@polymer/polymer/polymer-legacy.js';

import '/resources/polymer/@polymer/iron-icons/iron-icons.js';
import '/resources/polymer/@polymer/paper-icon-button/paper-icon-button.js';
import '/resources/polymer/@polymer/paper-styles/color.js';

import '/resources/navigation/tg-user-menu.js';

import { Polymer } from '/resources/polymer/@polymer/polymer/lib/legacy/polymer-fn.js';
import { html } from '/resources/polymer/@polymer/polymer/lib/utils/html-tag.js';

import { checkLinkAndOpen } from '/resources/components/tg-link-opener.js';
import { TgWatermarkBehavior } from '/resources/navigation/tg-watermark-behavior.js';
import { isIos, isMacOs, isMenuOnRight, isMobileApp } from '/resources/reflection/tg-polymer-utils.js';

const template = html`
    <style>
        :host {
            display: flex;
            align-items: center;
            flex: none;
            box-sizing: border-box;
            height: 44px;
            padding: 0 12px;
            font-size: 18px;
            color: white;
            background-color: var(--tg-main-pannel-color, var(--paper-light-blue-700));
        }
        :host([hidden]) {
            display: none !important;
        }
        .truncate {
            white-space: nowrap;
            overflow: hidden;
            text-overflow: ellipsis;
        }
        .flex {
            flex: 1;
            min-width: 0;
        }
        .extra {
            display: flex;
            flex: none;
        }
        paper-icon-button {
            flex: none;
        }
        #title {
            display: flex;
            padding-left: 4px;
        }
        #breadcrumb {
            display: flex;
            align-items: center;
            min-width: 0;
            line-height: 22px; /* letters of different sizes are centred in lines of the same height, which is not subject to rounding */
        }
        /* If there is not enough space, the module is shortened first, and the page only once the module has its least width. */
        .separator {
            flex: none;
            width: 14px;
            text-align: center;
        }
        .page {
            flex: none;
            max-width: calc(100% - 38px); /* the least width of the module and the separator */
        }
        .module[hidden] ~ .page, :host([mobile]) .page {
            max-width: 100%;
        }
        .module, .separator {
            font-size: 15px;
            opacity: .72;
        }
        #paletteButton {
            flex: 0 1 280px;
            min-width: 40px;
            display: flex;
            align-items: center;
            gap: 10px;
            height: 32px;
            margin: 0 8px;
            padding: 0 8px 0 10px;
            border: none;
            border-radius: 16px;
            outline: none;
            font: inherit;
            font-size: 14px;
            color: inherit;
            background-color: rgba(255, 255, 255, .16);
            cursor: pointer;
        }
        #paletteButton:hover, #paletteButton:focus-visible {
            background-color: rgba(255, 255, 255, .26);
        }
        #paletteButton iron-icon {
            flex: none;
            width: 20px;
            height: 20px;
        }
        #paletteButton .flex {
            text-align: left;
        }
        .key {
            flex: none;
            padding: 0 5px;
            border: 1px solid rgba(255, 255, 255, .55);
            border-radius: 4px;
            font-size: 11px;
            line-height: 16px;
        }
        @media (max-width: 1100px) {
            #paletteButton {
                flex: none;
            }
            #paletteButton > span {
                display: none;
            }
        }
        /* On phones, there is space only for the title of the page, and the name of the user is shortened. */
        :host([mobile]) {
            padding: 0 4px;
        }
        :host([mobile]) .module, :host([mobile]) .separator, :host([mobile]) .extra {
            display: none;
        }
        :host([mobile]) #paletteButton {
            flex: none;
            margin: 0;
            background: none;
        }
        :host([mobile]) #paletteButton > span {
            display: none;
        }
        :host([mobile]) tg-user-menu {
            max-width: 120px;
        }
        /* Other buttons are on Home only, where the title is short, as they are only on the main menu in the classic navigation. */
        :host([mobile][home-active]) .extra {
            display: flex;
        }
        /* The same places as in dialogs: Back is on the left, and the menu on the right, see 'isMenuOnRight'. The name of the user is on Home only, which leaves space for the title. */
        :host([menu-on-right]) #menuButton {
            order: 1;
        }
        :host([menu-on-right]:not([home-active])) tg-user-menu {
            display: none;
        }
        :host([menu-on-right][home-active]) #title {
            padding-left: 12px;
        }
        /* The watermark is purely decorative and must never intercept pointer events, see tg-view-with-menu. */
        .watermark {
            pointer-events: none;
        }
        .watermark[covered] {
            visibility: hidden;
        }
        [hidden] {
            display: none !important;
        }
    </style>
    <paper-icon-button id="menuButton" icon="icons:menu" tooltip-text$="[[_calcMenuTooltip(mobile)]]" on-tap="_menuTapped"></paper-icon-button>
    <paper-icon-button id="backButton" hidden$="[[!_hasBackButton(ios, homeActive)]]" icon="icons:arrow-back" aria-label="Back" tooltip-text="Back" on-tap="_backTapped"></paper-icon-button>
    <div id="title" class="flex" tooltip-text$="[[pageDesc]]">
        <div id="breadcrumb"><span class="module truncate" hidden$="[[!moduleTitle]]">[[moduleTitle]]</span><span class="separator" hidden$="[[!moduleTitle]]"> › </span><span class="page truncate">[[pageTitle]]</span></div>
    </div>
    <div id="watermark" class="flex truncate watermark" hidden$="[[!_watermark]]" style$="[[_watermarkCss]]">[[_watermark]]</div>
    <button id="paletteButton" type="button" aria-label="Search menu items and actions" tooltip-text$="[[_calcPaletteTooltip(mobile, _paletteKey)]]" on-click="_paletteTapped">
        <iron-icon icon="icons:search"></iron-icon>
        <span class="flex truncate">Search menu…</span>
        <span class="key">[[_paletteKey]]</span>
    </button>
    <tg-user-menu user-name="[[menuConfig.userName]]" classic-navigation="[[classicNavigation]]" can-reset-strip="[[canResetStrip]]"></tg-user-menu>
    <div class="extra">
        <paper-icon-button id="ideaButton" hidden$="[[!ideaUri]]" icon="icons:lightbulb-outline" tooltip-text$="[[_calcIdeaTooltip(ideaUri)]]" on-tap="_ideasTapped"></paper-icon-button>
        <slot name="helpAction"></slot>
    </div>`;

template.setAttribute('strip-whitespace', '');

/**
 * The title bar of the application in the new navigation, where it is the same bar for all pages.
 *
 * Events, which are handled by `TgNavigationBehavior`:
 *
 * - `tg-navigation-panel-toggled`: the hamburger button has been tapped.
 * - `tg-navigation-back-tapped`: the Back button has been tapped.
 * - `tg-palette-requested`: the search has been tapped.
 */
Polymer({
    _template: template,

    is: 'tg-title-bar',

    behaviors: [TgWatermarkBehavior],

    properties: {
        /**
         * The entity of type `Menu`.
         */
        menuConfig: Object,

        /**
         * The title of the module that the current page belongs to, if it is not the page itself.
         */
        moduleTitle: String,

        pageTitle: String,

        /**
         * The tooltip for the title, which describes the loaded configuration of a centre.
         */
        pageDesc: String,

        ideaUri: String,

        classicNavigation: Boolean,

        canResetStrip: Boolean,

        /**
         * Determines whether Home is the current page.
         */
        homeActive: {
            type: Boolean,
            value: false,
            reflectToAttribute: true
        },

        mobile: {
            type: Boolean,
            value: isMobileApp,
            reflectToAttribute: true
        },

        /**
         * On iPhones and iPads, pages have a Back button, as an application on the home screen has no buttons of the browser.
         */
        ios: {
            type: Boolean,
            value: isIos
        },

        menuOnRight: {
            type: Boolean,
            value: isMenuOnRight,
            reflectToAttribute: true
        },

        /**
         * The key that opens the palette, see `PALETTE_KEYS` in `tg-palette.js`.
         */
        _paletteKey: {
            type: String,
            value: () => isMacOs() ? '⌘K' : 'Ctrl+K'
        }
    },

    _watermarkBar: function () {
        return this;
    },

    _watermarkNeighbours: function () {
        const { watermark, title, breadcrumb } = this.$;
        return [breadcrumb, ...[...this.shadowRoot.children].filter(element => element !== watermark && element !== title)];
    },

    _hasBackButton: function (ios, homeActive) {
        return ios && !homeActive;
    },

    _calcMenuTooltip: function (mobile) {
        return mobile ? 'Menu' : 'Show or hide the menu panel (tap or hit F2).';
    },

    /**
     * Phones do not have the keys.
     */
    _calcPaletteTooltip: function (mobile, _paletteKey) {
        return mobile ? 'Search menu items and actions.' : `Search menu items and actions (tap or hit F3 or ${_paletteKey}).`;
    },

    _menuTapped: function () {
        this.fire('tg-navigation-panel-toggled');
    },

    _backTapped: function () {
        this.fire('tg-navigation-back-tapped');
    },

    _paletteTapped: function () {
        this.fire('tg-palette-requested');
    },

    _calcIdeaTooltip: function (ideaUri) {
        return ideaUri ? `Tap to share your ideas!<br>${ideaUri}` : '';
    },

    _ideasTapped: function (event) {
        // The second tap of a double tap is disregarded.
        if (!event.detail.sourceEvent.detail || event.detail.sourceEvent.detail < 2) {
            checkLinkAndOpen(this.ideaUri);
        }
    }
});
