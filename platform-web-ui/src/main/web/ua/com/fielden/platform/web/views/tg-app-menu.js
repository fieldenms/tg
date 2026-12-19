import '/resources/polymer/@polymer/polymer/polymer-legacy.js';

import '/resources/polymer/@polymer/iron-flex-layout/iron-flex-layout.js';
import '/resources/polymer/@polymer/iron-flex-layout/iron-flex-layout-classes.js';
import '/resources/polymer/@polymer/iron-icon/iron-icon.js';
import '/resources/polymer/@polymer/iron-icons/iron-icons.js';
import '/resources/polymer/@polymer/iron-icons/av-icons.js';
import '/resources/polymer/@polymer/iron-icons/editor-icons.js';
import '/resources/polymer/@polymer/iron-icons/hardware-icons.js';
import '/resources/polymer/@polymer/iron-icons/image-icons.js';

import '/resources/polymer/@polymer/paper-icon-button/paper-icon-button.js';

import '/resources/polymer/@polymer/neon-animation/animations/hero-animation.js';
import '/resources/polymer/@polymer/neon-animation/animations/cascaded-animation.js';
import '/resources/polymer/@polymer/neon-animation/animations/transform-animation.js';
import '/resources/polymer/@polymer/neon-animation/animations/slide-from-top-animation.js';
import '/resources/polymer/@polymer/neon-animation/animations/fade-in-animation.js';
import '/resources/polymer/@polymer/neon-animation/animations/fade-out-animation.js';

import '/resources/layout/tg-tile-layout.js';
import '/resources/images/tg-icons.js';
import '/resources/navigation/tg-home.js';
import '/resources/navigation/tg-navigation-lists.js';
import '/resources/navigation/tg-tile-actions.js';
import '/resources/navigation/tg-user-menu.js';

import { Polymer } from '/resources/polymer/@polymer/polymer/lib/legacy/polymer-fn.js';
import { html } from '/resources/polymer/@polymer/polymer/lib/utils/html-tag.js';
import { IronResizableBehavior } from '/resources/polymer/@polymer/iron-resizable-behavior/iron-resizable-behavior.js';
import { NeonAnimatableBehavior } from '/resources/polymer/@polymer/neon-animation/neon-animatable-behavior.js';

import { TgAppAnimationBehavior } from '/resources/views/tg-app-animation-behavior.js'; 
import { TgWatermarkBehavior } from '/resources/navigation/tg-watermark-behavior.js';
import { isMobileApp, isIPhoneOs} from '/resources/reflection/tg-polymer-utils.js';
import { checkLinkAndOpen } from '/resources/components/tg-link-opener.js';

const template = html`
    <style>
        :host {
            overflow: hidden;
        }
        .tool-bar {
            padding: 0 8px 0 16px;
            height: 44px;
            font-size: 18px;
            color: white;
            background-color: var(--tg-main-pannel-color, var(--paper-light-blue-700));
            @apply --layout-horizontal;
            @apply --layout-center;
            @apply --layout-justified;
        }
        a paper-icon-button,
        a:active paper-icon-button,
        a:visited paper-icon-button {
            color: white;
        }
        .item-name {
            height: 48px;
            min-height: 48px;
            padding: 0 16px;
            font-size: 14px;
            color: white;
        }
        .item-icon-bg {
            width: 100%;
            height: 100%;
        }
        .item-icon-bg iron-icon {
            width: 100%;
            height: 100%;
        }
        .item {
            margin: 4px;
        }
        .items {
            position: absolute;
            top: 44px;
            right: 0;
            bottom: 0;
            left: 0;
            margin: 4px -4px;
            overflow: auto;
        }
        .truncate {
            white-space: nowrap;
            overflow: hidden;
            text-overflow: ellipsis;
        }
        /* The watermark is purely decorative and must never intercept pointer events. */
        /* Its style is application-specific and may position it over any part of the application. */
        /* Without this rule it would swallow taps that are meant for whatever it happens to overlay. */
        #watermark {
            pointer-events: none;
        }
        #watermark[covered] {
            visibility: hidden;
        }
        #paletteButton {
            margin-left: -8px;
        }
        /* A long name of the user is shortened rather than the buttons moved out of the window. */
        #logoutContainer {
            min-width: 0;
        }
        #toolbar paper-icon-button, #toolbar ::slotted(paper-icon-button) {
            flex: none;
        }
        /* In the new navigation, the application has one title bar for all pages, see tg-title-bar, and Home takes the place of tiles. */
        :host([new-navigation]) #toolbar, :host([new-navigation]) .items {
            display: none;
        }
    </style>
    <style include="iron-flex iron-flex-reverse iron-flex-alignment iron-flex-factors iron-positioning"></style>

    <div id="toolbar" class="tool-bar">
        <paper-icon-button id="paletteButton" icon="icons:search" tooltip-text$="[[_paletteTooltip]]" on-click="_paletteTapped"></paper-icon-button>
        <div id="watermark" hidden$="[[!_watermark]]" style$="[[_watermarkCss]]">[[_watermark]]</div>
        <div id="logoutContainer" class="layout horizontal center">
            <tg-navigation-lists navigation="[[navigation]]"></tg-navigation-lists>
            <tg-user-menu user-name="[[menuConfig.userName]]" classic-navigation="[[navigation.classicNavigation]]"></tg-user-menu>
            <paper-icon-button id="ideaButton" hidden$="[[!ideaUri]]" icon="icons:lightbulb-outline" tooltip-text$="[[_getIdeaTooltip(ideaUri)]]" on-tap="_showIdeas"></paper-icon-button>
            <slot name="helpAction"></slot>
            <paper-icon-button id="logoutButton" icon="tg-icons:logout" tooltip-text="Logout" on-tap="_logout"></paper-icon-button>
        </div>
    </div>

    <!-- Once created, Home is hidden rather than removed, as a template whose condition is no longer met does not pass changes of properties on, and Home has to know that it is not active. -->
    <template is="dom-if" if="[[_homeCreated]]">
        <tg-home class="fit" hidden$="[[!newNavigation]]" navigation="[[navigation]]" user-name="[[menuConfig.userName]]" roles="[[menuConfig.roles]]" active="[[homeActive]]" opened-item="[[openedItem]]"></tg-home>
    </template>

    <div class="items">
        <tg-tile-layout class="fit" when-desktop="[[menuConfig.whenDesktop]]" when-tablet="[[menuConfig.whenTablet]]" when-mobile="[[menuConfig.whenMobile]]" min-cell-height="[[menuConfig.minCellHeight]]" min-cell-width="[[menuConfig.minCellWidth]]">
            <template is="dom-repeat" items="[[menuConfig.menu]]">
                <div slot="tile" class="tile layout vertical" style$="[[_calcTileStyle(item)]]">
                    <div class="hero-animatable item fit" name$="[[item.key]]" style$="[[_calcStyleForItem(item)]]" on-tap="_itemSelected"></div>
                    <div class="item relative layout vertical flex-auto" name$="[[item.key]]" on-tap="_itemSelected">
                        <div class="flex-auto relative">
                            <div class="fit layout vertical center-center">
                                <div class="item-icon-bg relative flex-auto" style$="[[_calcStyleForItem(item)]]">
                                    <iron-icon class="fit" style$="[[_calcIconStyleForItem(item)]]" icon="[[item.icon]]"></iron-icon>
                                </div>
                            </div>
                            <!-- A read-only tile does not let its actions be used, with the keyboard either. -->
                            <div class="tile-toolbar layout horizontal wrap" inert$="[[_isDisabled(item)]]">
                                <tg-tile-actions actions="[[item.actions]]"></tg-tile-actions>
                            </div>
                        </div>

                        <div class="item-name layout horizontal center" style$="[[_calcCaptionStyleForItem(item)]]">
                            <div class="flex">
                                <span tooltip-text$="[[item.desc]]">[[item.key]]</span>
                            </div>
                            <iron-icon icon="av:play-arrow"></iron-icon>
                        </div>
                    </div>
                </div>
            </template>
        </tg-tile-layout>
    </div>`;

template.setAttribute('strip-whitespace', '');

function isMenuPresent (menu) {
    return menu && menu.length > 0;
};

Polymer({

    _template: template,

    is: "tg-app-menu",

    hostAttributes: {
        "class": "layout vertical"
    },

    properties: {
        menuConfig: Object,
        appTitle: String,
        ideaUri: String,
        /**
         * Determines whether the new navigation is used rather than the classic one.
         */
        newNavigation: {
            type: Boolean,
            value: false,
            reflectToAttribute: true,
            observer: '_newNavigationChanged'
        },
        /**
         * Home is created when the new navigation is used for the first time.
         */
        _homeCreated: {
            type: Boolean,
            value: false
        },
        /**
         * The navigation model, see `tg-navigation-model.js`.
         */
        navigation: Object,
        /**
         * Determines whether Home is the current page of the application.
         */
        homeActive: {
            type: Boolean,
            value: false
        },
        /**
         * The type of the menu item that is currently open, or `null` if there is none.
         */
        openedItem: String,
        /**
         * Phones do not have the key.
         */
        _paletteTooltip: {
            type: String,
            value: () => isMobileApp() ? 'Search menu items and actions.' : 'Search menu items and actions (tap or hit F3 to invoke).'
        },
        animationConfig: {
            value: function () {
                return {};
            }
        }
    },

    behaviors: [
        IronResizableBehavior,
        NeonAnimatableBehavior,
        TgAppAnimationBehavior,
        TgWatermarkBehavior
    ],
    
    ready: function () {
        if (isMobileApp() && isIPhoneOs()) {
            // The margin is for the left edge of the toolbar.
            this.$.paletteButton.style.marginLeft = 0;
            this.$.logoutContainer.insertBefore(this.$.paletteButton, this.$.logoutButton);
        }
    },
    
    _watermarkBar: function () {
        return this.$.toolbar;
    },

    _watermarkNeighbours: function () {
        return [this.$.paletteButton, this.$.logoutContainer];
    },

    /**
     * Is called before moving on to page that implements this behavior. Prev - the name of previously selected page.
     */
    configureEntryAnimation: function (prev) {
        var nodeList;
        // Home has no tiles that the previous page could shrink to.
        if (this.newNavigation) {
            this.animationConfig['entry'] = [
                {
                    name: 'fade-in-animation',
                    node: this
                }];
            this.sharedElements = {};
        } else if (prev) {
            this.animationConfig['entry'] = [
                {
                    name: 'hero-animation',
                    id: 'hero',
                    toPage: this
                }];
            this.sharedElements = {
                'hero': this.shadowRoot.querySelector('.hero-animatable[name="' + prev + '"]')
            };
        } else {
            nodeList = this.shadowRoot.querySelectorAll('.tile');
            this.animationConfig['entry'] = [
                {
                    name: 'slide-from-top-animation',
                    node: this.$.toolbar
                }, {
                    name: 'cascaded-animation',
                    animation: 'transform-animation',
                    nodes: Array.prototype.slice.call(nodeList),
                    transformFrom: 'translateY(50%)',
                    transformTo: 'none'
                }, {
                    name: 'cascaded-animation',
                    animation: 'fade-in-animation',
                    nodes: Array.prototype.slice.call(nodeList)
                }];
        }
    },

    getSelectedPageTitle: function () {
        return this.appTitle;
    },

    /**
     * Is called before moving out of the page that implements this behavior. Next - the name of next selected page.
     */
    configureExitAnimation: function (next) {
        if (this.newNavigation) {
            this.animationConfig['exit'] = [
                {
                    name: 'fade-out-animation',
                    node: this
                }];
            this.sharedElements = {};
            return;
        }
        this.animationConfig['exit'] = [
            {
                name: 'hero-animation',
                id: 'hero',
                fromPage: this
            }];
        this.sharedElements = {
            'hero': this.shadowRoot.querySelector('.hero-animatable[name="' + next + '"]')
        };
    },

    _newNavigationChanged: function (newNavigation) {
        this._homeCreated = this._homeCreated || newNavigation;
    },

    _paletteTapped: function () {
        this.fire('tg-palette-requested');
    },

    _itemSelected: function (e, detail) {
        var model = e.model;
        if (isMenuPresent(model.item.menu)) {
            this.fire("menu-item-selected", encodeURIComponent(model.item.key));
        }
    },
    _calcTileStyle: function (item) {
        return isMenuPresent(item.menu) ? "cursor:pointer;" : "filter: grayscale(1);";
    },
    _calcStyleForItem: function (item) {
        return "background-color: " + item.bgColor + ";";
    },
    _calcIconStyleForItem: function (item) {
        return "color: " + item.bgColor + ";";
    },
    _calcCaptionStyleForItem: function (item) {
        return "background-color: " + item.captionBgColor + ";";
    },
    _isDisabled: function(item) {
        return !isMenuPresent(item.menu);
    },
    _getIdeaTooltip: function (ideaUri) {
        if (ideaUri) {
            return `Tap to share your ideas!<br>${ideaUri}`;
        }
    },
    _showIdeas: function (e) {
        if (this.ideaUri && (!e.detail.sourceEvent.detail || e.detail.sourceEvent.detail < 2)) {
            checkLinkAndOpen(this.ideaUri);
        }
    },
    _logout: function (e) {
        if (!e.detail.sourceEvent.detail || e.detail.sourceEvent.detail < 2) {
            window.location.href = '/logout';
        }
    }
});