import '/resources/polymer/@polymer/polymer/polymer-legacy.js';

import '/resources/polymer/@polymer/iron-icons/iron-icons.js';
import '/resources/polymer/@polymer/paper-icon-button/paper-icon-button.js';
import '/resources/polymer/@polymer/paper-styles/color.js';

import '/resources/components/tg-menu-search-input.js';
import '/resources/navigation/tg-user-menu.js';

import { Polymer } from '/resources/polymer/@polymer/polymer/lib/legacy/polymer-fn.js';
import { html } from '/resources/polymer/@polymer/polymer/lib/utils/html-tag.js';

import { checkLinkAndOpen } from '/resources/components/tg-link-opener.js';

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
        paper-icon-button {
            flex: none;
        }
        #title {
            padding-left: 4px;
        }
        .module {
            font-size: 15px;
            opacity: .72;
        }
        tg-menu-search-input {
            flex: none;
            margin: 0 8px;
            --menu-search-icon-color: white;
            --menu-search-input-color: white;
        }
        /* The watermark is purely decorative and must never intercept pointer events, see tg-view-with-menu. */
        .watermark {
            pointer-events: none;
        }
        [hidden] {
            display: none !important;
        }
    </style>
    <paper-icon-button id="menuButton" icon="icons:menu" tooltip-text="Show or hide the menu panel (tap or hit F2)." on-tap="_menuTapped"></paper-icon-button>
    <div id="title" class="flex truncate" tooltip-text$="[[pageDesc]]"><span class="module" hidden$="[[!moduleTitle]]">[[moduleTitle]] › </span><span>[[pageTitle]]</span></div>
    <div class="flex truncate watermark" hidden$="[[!_watermark]]" style$="[[_watermarkCss]]">[[_watermark]]</div>
    <tg-menu-search-input id="menuSearcher" menu="[[menuConfig.menu]]" tooltip="Application-wide menu search (tap or hit F3 to invoke)."></tg-menu-search-input>
    <tg-user-menu user-name="[[menuConfig.userName]]" classic-navigation="[[classicNavigation]]" can-reset-strip="[[canResetStrip]]"></tg-user-menu>
    <paper-icon-button id="ideaButton" hidden$="[[!ideaUri]]" icon="icons:lightbulb-outline" tooltip-text$="[[_calcIdeaTooltip(ideaUri)]]" on-tap="_ideasTapped"></paper-icon-button>
    <slot name="helpAction"></slot>`;

template.setAttribute('strip-whitespace', '');

/**
 * The title bar of the application in the new navigation, where it is the same bar for all pages.
 *
 * Event `tg-navigation-panel-toggled`, which is handled by `TgNavigationBehavior`, is fired when the hamburger button has been tapped.
 */
Polymer({
    _template: template,

    is: 'tg-title-bar',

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

        canResetStrip: Boolean
    },

    ready: function () {
        this._watermark = window.TG_APP && window.TG_APP.watermark;
        this._watermarkCss = window.TG_APP && window.TG_APP.watermarkStyle;
    },

    searchMenu: function () {
        this.$.menuSearcher.searchMenu();
    },

    _menuTapped: function () {
        this.fire('tg-navigation-panel-toggled');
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
