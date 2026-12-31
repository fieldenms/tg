import '/resources/polymer/@polymer/polymer/polymer-legacy.js';

import '/resources/polymer/@polymer/iron-flex-layout/iron-flex-layout.js';
import '/resources/polymer/@polymer/iron-icon/iron-icon.js';
import '/resources/polymer/@polymer/iron-icons/iron-icons.js';

import '/resources/polymer/@polymer/paper-styles/paper-styles.js';
import '/resources/polymer/@polymer/paper-icon-button/paper-icon-button.js';
import '/resources/polymer/@polymer/paper-item/paper-item.js';
import '/resources/polymer/@polymer/paper-listbox/paper-listbox.js';

import '/resources/components/tg-app-drawer.js';
import '/resources/polymer/@polymer/app-layout/app-drawer-layout/app-drawer-layout.js';

import '/resources/polymer/@polymer/neon-animation/neon-animated-pages.js';
import '/resources/polymer/@polymer/neon-animation/animations/slide-from-top-animation.js';
import '/resources/polymer/@polymer/neon-animation/animations/slide-from-bottom-animation.js';
import '/resources/polymer/@polymer/neon-animation/animations/slide-up-animation.js';
import '/resources/polymer/@polymer/neon-animation/animations/slide-down-animation.js';

import '/resources/navigation/tg-navigation-lists.js';
import '/resources/views/tg-menu-item-view.js';
import '/resources/components/tg-sublistbox.js'

import { Polymer } from '/resources/polymer/@polymer/polymer/lib/legacy/polymer-fn.js';
import { html } from '/resources/polymer/@polymer/polymer/lib/utils/html-tag.js';

import { TgReflector } from '/app/tg-reflector.js';
import { TgFocusRestorationBehavior } from '/resources/actions/tg-focus-restoration-behavior.js';
import {TgBackButtonBehavior} from '/resources/views/tg-back-button-behavior.js';
import { isFavourite } from '/resources/navigation/tg-navigation-model.js';
import { TgWatermarkBehavior } from '/resources/navigation/tg-watermark-behavior.js';
import { allDefined, isMobileApp, isIPhoneOs, isTouchEnabled, getParentAnd, rewriteHistoryEntryUri, tearDownEvent } from '/resources/reflection/tg-polymer-utils.js';

import { NeonAnimatableBehavior } from '/resources/polymer/@polymer/neon-animation/neon-animatable-behavior.js';

const template = html`
    <style>
        :host {
            @apply --layout-vertical;
            --paper-listbox: {
                padding: 0;
                margin: 0;
                overflow: auto;
            };
            --paper-item: {
                padding: 0;
                font-size: 16px;
                cursor: pointer;
                transition: all 300ms ease-in-out;
            };
            --app-drawer-width: 356px;
            --app-drawer-content-container: {
                max-width: 100%;
                @apply --layout-vertical;
            };
        }
        
        paper-listbox {
            @apply --layout-flex;
        }

        paper-item.iron-selected:before {
            @apply --layout-fit;
            content: "";
            background-color: currentColor;
            opacity: var(--dark-divider-opacity);
            pointer-events: none;
        }

        tg-sublistbox {
            display: block;
        }
        tg-sublistbox[opened] {
            border-top: 2px solid var(--paper-blue-grey-100);
            border-bottom: 2px solid var(--paper-blue-grey-100);
        }
        .main-content {
            @apply --layout-vertical;
        }
        paper-item {
            color: var(--paper-blue-grey-500);
        }
        paper-item.iron-selected:not([focused]) {
            color: var(--paper-light-blue-700);
        }
        neon-animated-pages {
            position: absolute;
            bottom: 0;
            left: 0;
            right: 0;
            top: 44px;
        }
        iron-icon.menu-icon {
            padding: 0 16px;
        }
        iron-icon.submenu-trigger-icon {
            padding-left: 8px;
            padding-right: 16px; 
        }
        iron-icon[has-no-icon] {
            visibility: hidden;
        }
        iron-icon[has-no-any-icon] {
            display: none;
        }
        .menu-item-view {
            overflow: auto;
        }
        .menu-item-title {
            white-space: nowrap;
            overflow: hidden;
            text-overflow: ellipsis;
            padding: 0 16px;
        }
        .tool-bar {
            padding: 0 12px;
            height: 44px;
            font-size: 18px;
            color: white;
            background-color: var(--tg-main-pannel-color, var(--paper-light-blue-700));
            @apply --layout-horizontal;
            @apply --layout-center;
        }
        #viewToolbarContainer {
            @apply --layout-horizontal;
            @apply --layout-center;
            @apply --layout-flex;
        }
        #drawerPanel:not([narrow]) #menuButton {
            display: none;
        }
        #paletteButton {
            margin-left: -8px;
        }
        .star {
            flex: none;
            box-sizing: content-box;
            width: 20px;
            height: 20px;
            margin-right: 10px;
            padding: 6px;
            border-radius: 50%;
            color: var(--paper-grey-400);
            visibility: hidden;
        }
        .star:hover {
            color: var(--paper-grey-700);
            background-color: rgba(0, 0, 0, .06);
        }
        paper-item:hover > .star, paper-item[focused] > .star, .star[favourite] {
            visibility: visible;
        }
        .star[favourite] {
            color: var(--paper-yellow-800);
        }
        /* Some phones report that they can hover. */
        @media (hover: none), (pointer: coarse) {
            .star {
                visibility: visible;
            }
        }
        .truncate {
            white-space: nowrap;
            overflow: hidden;
            text-overflow: ellipsis;
        }
        .reverse {
            flex-direction: row-reverse;
        }
        /* The watermark is purely decorative and must never intercept pointer events. */
        /* Its style is application-specific and may position it over any part of the application. */
        /* Without this rule it would swallow taps that are meant for whatever it happens to overlay. */
        .watermark {
            pointer-events: none;
        }
        .watermark[covered] {
            visibility: hidden;
        }
        #title {
            min-width: 0;
        }
        #titleText {
            width: fit-content;
            max-width: 100%;
        }
        /* In the new navigation, the application has one title bar for all pages, see tg-title-bar. */
        :host([new-navigation]) #viewToolBar {
            display: none;
        }
        :host([new-navigation]) neon-animated-pages {
            top: 0;
        }
    </style>
    <style include="iron-flex iron-flex-reverse iron-flex-alignment iron-flex-factors iron-positioning"></style>
    <app-drawer-layout id="drawerPanel" fullbleed force-narrow>

        <tg-app-drawer disable-swipe="[[_calcSwipeDisabled(touchEnabled, newNavigation)]]" slot="drawer" on-app-drawer-transitioned="_appDrawerTransitioned">
            <div id="menuToolBar" class="tool-bar layout horizontal center">
                <div class="flex">[[menuItem.key]]</div>
            </div>
            <paper-listbox id="menu" attr-for-selected="name" on-iron-activate="_itemActivated" style="overflow:auto;">
                <template is="dom-repeat" items="[[menuItem.menu]]" as="firstLevelItem">
                    <tg-sublistbox name$="[[_calcItemPath(firstLevelItem)]]" opened={{firstLevelItem.opened}} on-focus="_focusSubmenu" on-focus-next-parent-item="_focusNextMenuItem" on-tg-submenu-module-esc="_closeDrawerOnEsc">
                        <paper-item tooltip-text$="[[firstLevelItem.desc]]" slot="trigger">
                            <iron-icon class="menu-icon" icon="[[firstLevelItem.icon]]" has-no-any-icon$="[[!_hasSomeIcon]]" has-no-icon$="[[_calcHasNoIcon(firstLevelItem.icon)]]"></iron-icon>
                            <span class="flex menu-item-title">[[firstLevelItem.key]]</span>
                            <iron-icon class="submenu-trigger-icon" icon="[[_calcExpandCollapseIcon(firstLevelItem.opened)]]" opened$="[[firstLevelItem.opened]]" has-no-any-icon$="[[!_hasSomeMenu]]" hidden$="[[!_isMenuPresent(firstLevelItem.menu)]]"></iron-icon>
                            <iron-icon class="star" hidden$="[[_isMenuPresent(firstLevelItem.menu)]]" icon="[[_calcStarIcon(firstLevelItem, navigation)]]" favourite$="[[_isFavourite(firstLevelItem, navigation)]]" tooltip-text$="[[_calcStarTooltip(firstLevelItem, navigation)]]" on-tap="_firstLevelStarTapped"></iron-icon>
                        </paper-item>
                        <template is="dom-if" if="[[_isMenuPresent(firstLevelItem.menu)]]">
                            <paper-listbox slot="content" name$="[[_calcItemPath(firstLevelItem)]]" attr-for-selected="name">
                                <template is="dom-repeat" items="[[firstLevelItem.menu]]">
                                    <paper-item class="submenu-item" name$="[[_calcItemPath(firstLevelItem, item)]]" tooltip-text$="[[item.desc]]">
                                        <iron-icon class="menu-icon" icon="[[item.icon]]" has-no-icon$="[[_calcHasNoIcon(item.icon)]]"></iron-icon>
                                        <span class="flex menu-item-title">[[item.key]]</span>
                                        <iron-icon class="star" icon="[[_calcStarIcon(item, navigation)]]" favourite$="[[_isFavourite(item, navigation)]]" tooltip-text$="[[_calcStarTooltip(item, navigation)]]" on-tap="_starTapped"></iron-icon>
                                    </paper-item>
                                </template>
                            </paper-listbox>
                        </template>
                    </tg-sublistbox>
                </template>
            </paper-listbox>
        </tg-app-drawer>

        <div class="main-content">

            <div id="viewToolBar" class="tool-bar">
                <div id="viewToolBarContainer" style="display: contents">
                    <paper-icon-button id="menuButton" icon="menu" tooltip-text="Module menu (tap or hit F2 to invoke)." on-tap="_togglePanel"></paper-icon-button>
                    <paper-icon-button id="paletteButton" icon="icons:search" tooltip-text$="[[_calcPaletteTooltip(mobile)]]" on-click="_paletteTapped"></paper-icon-button>
                    <div id="title" class="flex" tooltip-text$="[[_calcSelectedPageDesc(_selectedPage, saveAsName, saveAsDesc)]]"><div id="titleText" class="truncate">[[selectedPageTitle]]</div></div>
                    <div id="watermark" class="flex truncate watermark" hidden$="[[!_watermark]]" style$="[[_watermarkCss]]">[[_watermark]]</div>
                    <!-- On phones, the title needs the space, and the palette, when it opens, shows favourites and recent items. -->
                    <tg-navigation-lists id="lists" hidden$="[[mobile]]" navigation="[[navigation]]" current-path="[[currentPath]]"></tg-navigation-lists>
                    <paper-icon-button id="mainMenu" icon="apps" tooltip-text="Main menu (tap or hit F10 to invoke)." on-tap="_showMenu"></paper-icon-button>
                </div>
            </div>

            <neon-animated-pages id="pages" selected=[[_selectedPage]] attr-for-selected="page-name" entry-animation="fade-in-animation" exit-animation="fade-out-animation" on-neon-animation-finish="_animationFinished">
                <div class="menu-item-view" page-name="_"></div>
                <template is="dom-repeat" items="[[menuItem.menu]]" as="firstLevelItem">
                    <template is="dom-if" if="[[!_isMenuPresent(firstLevelItem.menu)]]">
                        <tg-menu-item-view class="menu-item-view" page-name$="[[_calcItemPath(firstLevelItem)]]" menu-item="[[firstLevelItem]]" submodule-id="[[_calcSubmoduleId(firstLevelItem)]]" module-id="[[menuItem.key]]" selected-module="[[selectedModule]]"></tg-menu-item-view>
                    </template>
                    <template is="dom-if" if="[[_isMenuPresent(firstLevelItem.menu)]]">
                        <template is="dom-repeat" items="[[firstLevelItem.menu]]">
                            <tg-menu-item-view class="menu-item-view" page-name$="[[_calcItemPath(firstLevelItem, item)]]" tooltip-text$="[[item.desc]]" menu-item="[[item]]" submodule-id="[[_calcSubmoduleId(firstLevelItem, item)]]" module-id="[[menuItem.key]]" selected-module="[[selectedModule]]"></tg-menu-item-view>
                        </template>
                    </template>
                </template>
            </neon-animated-pages>
        </div>

    </app-drawer-layout>`;

function findMenuItem (itemName, menuItem) {
    return menuItem.menu && menuItem.menu.find(function (item) {
        return item.key === decodeURIComponent(itemName);
    });
};
function findNestedMenuItem (itemPath, menuItem) {
    let pathIndex;
    let path = itemPath.split('/');
    let currentItem = menuItem;
    let lastNonEmptyItem = menuItem;

    for (pathIndex = 0;
        (pathIndex < path.length) && !!currentItem; pathIndex++) {
        lastNonEmptyItem = currentItem;
        currentItem = findMenuItem(path[pathIndex], currentItem);
    }
    return {
        menuItem: itemPath === '_' ? undefined : (currentItem || lastNonEmptyItem),
        path: path.slice(0, currentItem ? pathIndex : pathIndex - 1).join('/'),
        unknownSubpath: path.slice(currentItem ? pathIndex : pathIndex - 1).join('/')
    };
};

Polymer({
    _template: template,

    is: "tg-view-with-menu",

    properties: {
        mobile: {
            type: Boolean,
            value: isMobileApp()
        },
        touchEnabled: {
            type: Boolean,
            value: isTouchEnabled()
        },
        menuItem: Object,
        selectedModule: String,
        selectedSubmodule: {
            type: String,
            notify: true
        },

        /**
         * Determines whether the new navigation is used rather than the classic one.
         * Then, this element shows pages alone: the panels of `tg-navigation` take the place of the drawer, and `tg-title-bar` that of the toolbar.
         */
        newNavigation: {
            type: Boolean,
            value: false,
            reflectToAttribute: true
        },

        /**
         * The navigation model, see `tg-navigation-model.js`.
         */
        navigation: Object,

        /**
         * The path of the menu item that is currently open, or `null` if there is none.
         */
        currentPath: String,

        //Private members those starts with underscore
        _selectedPage: {
            type: String,
            observer: '_selectedPageChanged'
        },
        selectedPageTitle: {
            type: String,
            computed: '_calcSelectedPageTitle(_selectedPage, saveAsName)'
        },
        _hasSomeIcon: Boolean,
        _hasSomeMenu: Boolean,
        saveAsName: {
            type: String,
            value: ''
        },
        saveAsDesc: {
            type: String,
            value: ''
        }
    },

    behaviors: [
        NeonAnimatableBehavior,
        TgFocusRestorationBehavior,
        TgBackButtonBehavior,
        TgWatermarkBehavior
    ],

    observers: [
        '_updatePage(menuItem, selectedSubmodule)',
        '_pageTitleChanged(_selectedPage, selectedPageTitle, saveAsName, saveAsDesc)'
    ],
    
    listeners: {
        'tg-save-as-name-changed': '_updateSaveAsName',
        'tg-save-as-desc-changed': '_updateSaveAsDesc',
        'tg-config-uuid-changed': '_updateConfigUuid',
        'tg-config-uuid-before-change': '_updateURI'
    },
    
    created: function () {
        this._reflector = new TgReflector();
    },
    
    ready: function () {
        this._focusNextMenuItem = this._focusNextMenuItem.bind(this.$.menu);
        this._focusPreviousMenuItem = this._focusPreviousMenuItem.bind(this.$.menu);
        this._menuEscKey = this._menuEscKey.bind(this);
        this.$.menu._focusNext = this._focusNextMenuItem;
        this.$.menu._focusPrevious = this._focusPreviousMenuItem;
        this._oldMenuEscKey = this.$.menu._onEscKey;
        this.$.menu._onEscKey = this._menuEscKey;

        this.animationConfig = {
            'entry': [
                {
                    name: 'slide-from-top-animation',
                    node: this.$.viewToolBar
                }, {
                    name: 'slide-from-bottom-animation',
                    node: this.$.pages
                }
            ],
            'exit': [
                {
                    name: 'slide-up-animation',
                    node: this.$.viewToolBar
                }, {
                    name: 'slide-down-animation',
                    node: this.$.pages
                }
            ]
        };
        if (this.mobile && isIPhoneOs()) {
            this.$.viewToolBarContainer.removeChild(this.$.mainMenu);
            this.$.viewToolBarContainer.insertBefore(this.$.mainMenu, this.$.menuButton);
            this.$.viewToolBarContainer.appendChild(this.createBackButton());
            this.$.viewToolBar.classList.add('reverse');
            this.$.drawerPanel.drawer.align = 'end';
        }

        this._hasSomeIcon = this._calcMenuIconsExistence(this.menuItem);
        this._hasSomeMenu = this._calcSomeMenuExistance(this.menuItem);
    },

    _watermarkBar: function () {
        return this.$.viewToolBar;
    },

    _watermarkNeighbours: function () {
        const { watermark, title, titleText, viewToolBarContainer } = this.$;
        return [titleText, ...[...viewToolBarContainer.children].filter(element => element !== watermark && element !== title)];
    },

    _focusNextMenuItem: function () {
        const length = this.items.length;
        const curFocusIndex = Number(this.indexOf(this.focusedItem));

        for (var i = 1; i < length + 1; i++) {
            const item = this.items[(curFocusIndex + i + length) % length];

            if (this.focusedItem && this.focusedItem.isTriggerFocused() && this.focusedItem.__content && this.focusedItem.opened) {
                this.focusedItem._focusNextMenuItem();
                return;
            }

            if (!item.hasAttribute('disabled')) {
                this._setFocusedItem(item);
                return;
            }
        }
    },

    _focusPreviousMenuItem: function () {
        const length = this.items.length;
        const curFocusIndex = Number(this.indexOf(this.focusedItem));

        for (var i = 1; i < length + 1; i++) {
            const item = this.items[(curFocusIndex - i + length) % length];
            console.log("view witj menu", item);
            if (!item.hasAttribute('disabled')) {
                this._setFocusedItem(item);
                item._focusPreviousMenuItem();
                return;
            }
        }
    },

    _menuEscKey: function (event) {
        this._oldMenuEscKey(event);
        this._closeDrawerOnEsc();
    },

    _closeDrawerOnEsc:  function () {
        this.$.drawerPanel.drawer.close();
        this.fire("tg-module-menu-closed");
    },

    attached: function () {
        this.async(function () {
            if (!this._selectedPage) {
                this.set("_selectedPage", "_");
            }
        });
    },
    
    getSelectedPage: function () {
        return this._selectedPage;
    },

    /**
     * Phones do not have the key.
     */
    _calcPaletteTooltip: function (mobile) {
        return mobile ? 'Search menu items and actions.' : 'Search menu items and actions (tap or hit F3 to invoke).';
    },

    _paletteTapped: function () {
        this.fire('tg-palette-requested');
    },

    _isFavourite: function (item, navigation) {
        return !!navigation && isFavourite(navigation, item.itemType);
    },

    _calcStarIcon: function (item, navigation) {
        return this._isFavourite(item, navigation) ? 'icons:star' : 'icons:star-border';
    },

    _calcStarTooltip: function (item, navigation) {
        return this._isFavourite(item, navigation) ? 'Remove from favourites' : 'Add to favourites';
    },

    _firstLevelStarTapped: function (event) {
        this._changeFavourite(event, event.model.firstLevelItem);
    },

    _starTapped: function (event) {
        this._changeFavourite(event, event.model.item);
    },

    /**
     * Requests the change from `TgNavigationBehavior`. The tap goes no further, as the menu would otherwise activate the item.
     */
    _changeFavourite: function (event, item) {
        tearDownEvent(event);
        this.fire('tg-navigation-favourite-changed', { menuItem: item.itemType, favourite: !this._isFavourite(item, this.navigation) });
    },

    _calcExpandCollapseIcon: function (isItemOpened) {
        return isItemOpened ? "icons:expand-less" : "icons:expand-more";
    },

    _calcHasNoIcon: function (icon) {
        return !icon;
    },

    _calcMenuIconsExistence: function (menuItem) {
        return !!menuItem.menu && menuItem.menu.some(item => !!item.icon || this._calcMenuIconsExistence(item));
    },

    _calcSomeMenuExistance: function (menuItem) {
        return menuItem.menu.some(item => this._isMenuPresent(item.menu));
    },

    openModuleMenu: function (event) {
        this.$.drawerPanel.drawer.open();
    },

    _isMenuPresent: function (menu) {
        return menu && menu.length > 0;
    },

    _calcItemPath: function (groupItem, item) {
        return encodeURIComponent(groupItem.key) + (item ? "/" + encodeURIComponent(item.key) : '');
    },

    _updatePage(menuItem, selectedSubmodule) {
        if (!allDefined(arguments)) {
            return;
        }
        if (menuItem.key === decodeURIComponent(this.selectedModule)) {
            const parts = selectedSubmodule.substring(1).split('?');
            const selectedSubmodulePart = parts[0];
            // `selectedSubmodule` can arrive from selecting an item in the palette, in a panel, on Home or in a list of favourites, that did not carry a `configUuid`.
            // In this case Entity Centre named configuration for this page must be restored.
            // In such cases `selectedSubmodule` === '/Work%20Orders', not '/Work%20Orders/8469d323-...'.
            //
            // The path of the selected item is recorded on `tg-app-template`, see `TgNavigationBehavior._openItem`.
            // It is a single instance reachable from any `tg-view-with-menu` via `getParentAnd`, which traverses both `parentElement` and shadow-host links.
            //
            // Recovery is gated on the recorded path matching the current full selected path.
            // This gate ensures the recovery does not misfire for other URI-without-UUID sources:
            //   * manual address-bar editing (user removed the UUID on purpose — expected to load default config),
            //   * Back / Forward navigation (user has explicitly chosen that history entry),
            //   * URI updates we initiate ourselves through `_updateURI` (e.g. New / Duplicate Entity Centre actions),
            //   * a selection whose transition did not get here, which leaves a stale recorded path
            //       — path-equality fails on the next unrelated URI change, so recovery is correctly skipped and the staleness self-heals here.
            //
            // The path is cleared unconditionally so a later `_updatePage`, e.g. one triggered by a `menuItem` change, cannot re-consume it.
            const appTemplate = getParentAnd(this, el => el.matches('tg-app-template'));
            const pendingMenuSearchPath = appTemplate && appTemplate._pendingMenuSearchPath;
            const pendingRunPath = appTemplate && appTemplate._pendingRunPath;
            if (appTemplate) {
                appTemplate._pendingMenuSearchPath = null;
                appTemplate._pendingRunPath = null;
            }
            // `_pendingMenuSearchPath` is the full menu path (e.g. `'Work%20Orders/Work%20Orders'`).
            // `selectedSubmodulePart` carries only the submodule portion (e.g. `'Work%20Orders'`).
            // Reconstruct the full path here so both sides are comparable.
            const fullSelectedPath = this.selectedModule + '/' + selectedSubmodulePart;
            const uuid = this._centreConfigInfo()?.[selectedSubmodulePart]?.configUuid;
            // Whether to run the centre of the page, which is also passed on from the URI change below.
            const run = this._runSelectedPage || pendingRunPath === fullSelectedPath;
            this._runSelectedPage = false;
            // To narrow down the possible impact, don't adjust in the case where `?...` part is present.
            if (!parts[1] && uuid && !selectedSubmodulePart.includes('/' + uuid) && pendingMenuSearchPath === fullSelectedPath) {
                // Rewriting history can already select the page, and so the request to run its centre is passed on beforehand.
                this._runSelectedPage = run;
                // Manually rewrite history not to contain link without UUID, but only resultant link with UUID.
                this._updateURI({ detail: { newConfigUuid: uuid, configUuid: '' } });
                // Do the actual adjustment.
                this._updateSelectedModuleWith(selectedSubmodulePart);
            } else {
                this._selectMenu(selectedSubmodulePart);
                this._selectPage(selectedSubmodulePart, parts[1], run);
            }
        }
    },

    /**
     * Selects a page, and runs its centre if `run`.
     */
    _selectPage: function (pagePath, paramsStr, run) {
        const menuPath = findNestedMenuItem(pagePath, this.menuItem);
        if (menuPath.menuItem && !this._isMenuPresent(menuPath.menuItem.menu)) {
            this.set("_selectedPage", menuPath.path);
            const currMenuItemView = this.shadowRoot.querySelector(`tg-menu-item-view[page-name="${this._selectedPage}"]`); // find active tg-menu-item-view
            if (currMenuItemView && currMenuItemView.menuItem.view && currMenuItemView._isCentre(currMenuItemView.menuItem)) { // if it is present and contains centre
                currMenuItemView._retrieveCentreWithParams(paramsStr, menuPath.unknownSubpath, run); // initiate retrieval
            }
        }
    },

    _selectMenu: function (pagePath) {
        var previousTopMenu, menuPath, path, pathParts, topMenu, submenu;
        if (pagePath === '_') {
            this._showModuleMenu();
        } else {
            menuPath = findNestedMenuItem(pagePath, this.menuItem);
            path = menuPath.path;
            pathParts = path.split('/');
            topMenu = this.shadowRoot.querySelector("tg-sublistbox[name='" + pathParts[0] + "']");
            previousTopMenu = this.$.menu.selected && this.shadowRoot.querySelector("tg-sublistbox[name='" + this.$.menu.selected + "']");
            submenu = this.shadowRoot.querySelector("paper-listbox[name='" + pathParts[0] + "']");
            if (this.$.menu.selected !== pathParts[0]) {
                if (previousTopMenu) {
                    previousTopMenu.close();
                }
                this.$.menu.select(pathParts[0]);
                if (topMenu) {
                    topMenu.open();
                }
                if (submenu) {
                    submenu.select(path);
                }
            } else if (submenu && submenu.selected !== path) {
                if (submenu) {
                    submenu.select(path);
                }
            }
            if (menuPath.menuItem && this._isMenuPresent(menuPath.menuItem.menu)) {
                this._showModuleMenu();
            } else {
                this.$.drawerPanel.drawer.opened = false;
            }
        }
    },

    /**
     * Shows the menu of this module, where the user can choose an item.
     * In the new navigation, it is the pinned panel, see `TgNavigationBehavior`.
     */
    _showModuleMenu: function () {
        if (!this.newNavigation) {
            this.$.drawerPanel.drawer.opened = true;
            return;
        }
        this.fire('tg-module-menu-requested', { module: this.menuItem.key });
        // The page that was selected before remains, and so the URI is made to conform to it.
        // The drawer does this when it is closed, see `_appDrawerTransitioned`.
        // Here, the current history entry is rewritten, as it would otherwise lead back to this page again.
        const submodule = this.selectedSubmodule;
        this.async(() => {
            if (this._selectedPage && this._selectedPage !== '_' && this.selectedSubmodule === submodule) {
                const info = this._centreConfigInfo()[this._selectedPage];
                const uuidPart = info && info.configUuid ? '/' + info.configUuid : '';
                rewriteHistoryEntryUri(new URL(`/#/${this.selectedModule}/${this._selectedPage}${uuidPart}`, window.location.origin).href);
            }
        });
    },

    _showMenu: function (e, detail, source) {
        this.fire("main-menu");
    },

    _togglePanel: function (e, detail, source) {
        this.$.drawerPanel.drawer.toggle();
    },
    
    _centreConfigInfo: function () {
        if (!this.centreConfigInfo) {
            this.centreConfigInfo = {};
        }
        return this.centreConfigInfo;
    },
    
    _calcSelectedPageTitle: function (page, saveAsName) {
        if (!allDefined(arguments)) {
            return;
        }
        const pageTitle = page === '_' ? '' : (decodeURIComponent(page.split('/').pop()) + (saveAsName !== '' ? ' (' + saveAsName + ')' : ''));
        if (pageTitle) {
            document.title = pageTitle;
        }
        return pageTitle;
    },
    
    _calcSelectedPageDesc: function (page, saveAsName, saveAsDesc) {
        if (!allDefined(arguments)) {
            return;
        }
        if (page === '_') {
            return '';
        }
        return (saveAsDesc === '' || saveAsName === '') ? '' : ('<b>' + saveAsName + '</b><br>' + saveAsDesc);
    },
    
    /**
     * Reports the title of the selected page to `TgNavigationBehavior`, which shows it in the title bar of the application in the new navigation.
     */
    _pageTitleChanged: function (page, title, saveAsName, saveAsDesc) {
        if (allDefined(arguments) && page !== '_') {
            this.fire('tg-page-title-changed', { module: this.menuItem.key, page, title, desc: this._calcSelectedPageDesc(page, saveAsName, saveAsDesc) });
        }
    },

    _calcSwipeDisabled: function (touchEnabled, newNavigation) {
        return !touchEnabled || newNavigation;
    },

    _calcSubmoduleId: function (firtsLevelItem, secondLevelItem) {
        return firtsLevelItem.key + (secondLevelItem ? '/' + secondLevelItem.key : '');
    },

    /**
     * The listener that listens the menu item activation on tap.
     */
    _itemActivated: function (e, detail) {
        this._updateSelectedModuleWith(detail.selected);
    },

    /**
     * Updates URI 'selectedSubmodule' part with 'selectedPage' including 'configUuid' sub-part if 'selectedPage' has been loaded before and had that sub-part.
     */
    _updateSelectedModuleWith: function (selectedPage) {
        const uuidPart = this._centreConfigInfo() && this._centreConfigInfo()[selectedPage] && this._centreConfigInfo()[selectedPage].configUuid; // configUuid of previously loaded centre configuration (selectedPage), if any
        this.selectedSubmodule = '/' + selectedPage + (uuidPart ? '/' + uuidPart : '');
    },

    _selectedPageChanged: function (newValue, oldValue) {
        if (this._centreConfigInfo()[newValue]) {
            this.saveAsName = this._centreConfigInfo()[newValue].saveAsName;
            this.saveAsDesc = this._centreConfigInfo()[newValue].saveAsDesc;
        } else {
            this.saveAsName = '';
            this.saveAsDesc = '';
        }
        var newFirstLevelItem = newValue && newValue.split('/')[0];
        var oldFirstLevelItem = oldValue && oldValue.split('/')[0];
        var shouldUnselect = oldValue && oldValue.split('/')[1];
        var submenu;
        if (shouldUnselect && oldFirstLevelItem && newFirstLevelItem !== oldFirstLevelItem) {
            submenu = this.shadowRoot.querySelector("paper-listbox[name='" + oldFirstLevelItem + "']");
            submenu.select();
        }
    },

    _animationFinished: function (e, detail, source) {
        if (this.$.pages.selected !== '_') {
            const viewToLoad = detail.toPage;
            if (viewToLoad) {
                if (!viewToLoad.wasLoaded()) {
                    viewToLoad.load(decodeURIComponent(this.selectedSubmodule.substring(1)).split("?")[1]);
                } else {
                    viewToLoad.focusLoadedView();
                }
            }
        }
    },

    _focusSubmenu: function (e) {
        const target = e.target;
        if (e.relatedTarget === this.$.menu) {
            if (target.opened && target.__content && target.__content.selected) {
                target.__content.focus();
            }
        }
    },

    /**
     * Updates saveAsName from its 'change' event. It controls the title change.
     */
    _updateSaveAsName: function (event) {
        this._initCentreConfigInfoEntry();
        const saveAsNameForDisplay = this._reflector.LINK_CONFIG_TITLE !== event.detail ? event.detail : '';
        this._centreConfigInfo()[this._selectedPage].saveAsName = saveAsNameForDisplay;
        this.saveAsName = saveAsNameForDisplay;
    },
    
    /**
     * Updates saveAsDesc from its 'change' event. It controls the tooltip change of configuration title.
     */
    _updateSaveAsDesc: function (event) {
        this._initCentreConfigInfoEntry();
        this._centreConfigInfo()[this._selectedPage].saveAsDesc = event.detail;
        this.saveAsDesc = event.detail;
    },
    
    /**
     * Updates browser URI (uuid part) from configUuid 'before-change' event.
     */
    _updateURI: function (event) {
        const configUuid = event.detail.configUuid;
        const newConfigUuid = event.detail.newConfigUuid;
        const hrefNoParams = window.location.href.split('?')[0];
        const hrefNoParamsNoSlash = hrefNoParams.endsWith('/') ? hrefNoParams.substring(0, hrefNoParams.length - 1) : hrefNoParams;
        const hrefNoParamsNoSlashNoUuid = configUuid === '' ? hrefNoParamsNoSlash : hrefNoParamsNoSlash.substring(0, hrefNoParamsNoSlash.lastIndexOf(configUuid) - 1 /* slash also needs removal */);
        const hrefReplacedUuid = hrefNoParamsNoSlashNoUuid + (newConfigUuid === '' ? '' : '/' + newConfigUuid);
        // When configuration is loaded through some action then potentially new URI will be formed matching new loaded configuration.
        // In that case the current history entry needs to be rewritten with that new URI.
        // If the URI hasn't been changed then it is already matching to new loaded configuration.
        // A history transition has then been recorded earlier, e.g. when manually changing URI in address bar.
        if (hrefReplacedUuid !== window.location.href) {
            rewriteHistoryEntryUri(hrefReplacedUuid);
        }
    },
    
    /**
     * Updates configUuid from its 'change' event.
     */
    _updateConfigUuid: function (event) {
        this._initCentreConfigInfoEntry();
        this._centreConfigInfo()[this._selectedPage].configUuid = event.detail;
    },
    
    /**
     * Initialises current entry of centre configuration object (name, desc and configUuid) if not present.
     */
    _initCentreConfigInfoEntry: function () {
        if (!this._centreConfigInfo()[this._selectedPage]) {
            this._centreConfigInfo()[this._selectedPage] = {};
        }
    },
    
    /**
     * Event listener on completion of drawer transition.
     * It handles drawer closing to adjust browser address bar's URI to conform to loaded centre (if it was loaded before).
     */
    _appDrawerTransitioned: function (event) {
        if (event.target && !event.target.opened) { // if drawer has just been fully closed ...
            if (this.selectedSubmodule && !this.selectedSubmodule.startsWith('/' + this._selectedPage)) { // ... look for situation where selectedSubmodule (URI part) does not conform to selected page; this is the case, for example, if some centre was loaded (in module X), then went to main menu, then tapped on module X tile, and then tapped outside the module menu
                this._updateSelectedModuleWith(this._selectedPage); // ... and then load new URI conforming to previously loaded page (in most cases, centre)
            }
        }
    }
});