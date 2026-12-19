import '/resources/polymer/@polymer/polymer/polymer-legacy.js';

import '/resources/navigation/tg-navigation-strip.js';
import '/resources/navigation/tg-navigation-panel.js';

import { Polymer } from '/resources/polymer/@polymer/polymer/lib/legacy/polymer-fn.js';
import { html } from '/resources/polymer/@polymer/polymer/lib/utils/html-tag.js';
import { IronOverlayBehavior } from '/resources/polymer/@polymer/iron-overlay-behavior/iron-overlay-behavior.js';

import { SHOW_DELAY } from '/resources/navigation/tg-navigation.js';
import { moduleView } from '/resources/navigation/tg-navigation-panel.js';
import { TgPanelStateBehavior } from '/resources/navigation/tg-panel-state-behavior.js';
import { SLOP } from '/resources/navigation/tg-swipe.js';
import { hideTooltip } from '/resources/components/tg-tooltip-behavior.js';
import { isMenuOnRight } from '/resources/reflection/tg-polymer-utils.js';

/**
 * How long the drawer slides, in milliseconds.
 */
const SLIDE_DURATION = 200;

/**
 * A finger closes the drawer by swiping it away over this part of its width, or with a flick: a swipe that is at least this long and at most this slow, in pixels and milliseconds.
 */
const SWIPED_PART = 1 / 3, FLICK_DISTANCE = 40, FLICK_DURATION = 300;

/**
 * Swipes that start this close to the edge of the screen, in pixels, are for the system, which goes back or forward.
 */
const EDGE = 30;

const template = html`
    <style>
        :host {
            position: fixed;
            top: 44px; /* below tg-title-bar, whose button closes the drawer */
            right: 0;
            bottom: 0;
            left: 0;
            /* The browser scrolls the lists, and leaves horizontal movements to swiping. */
            touch-action: pan-y pinch-zoom;
        }
        #scrim {
            position: absolute;
            top: 0;
            right: 0;
            bottom: 0;
            left: 0;
            background-color: rgba(0, 0, 0, .5);
            opacity: 0;
            transition: opacity .2s ease;
        }
        :host([shown]) #scrim {
            opacity: 1;
        }
        #drawer {
            position: absolute;
            top: 0;
            bottom: 0;
            left: 0;
            display: flex;
            width: min(360px, 90%);
            background-color: white;
            box-shadow: 4px 0 18px rgba(0, 0, 0, .3);
            transform: translateX(-105%);
            transition: transform .2s ease;
        }
        :host([on-right]) #drawer {
            left: auto;
            right: 0;
            flex-direction: row-reverse;
            box-shadow: -4px 0 18px rgba(0, 0, 0, .3);
            transform: translateX(105%);
        }
        :host([shown]) #drawer {
            transform: none;
        }
        tg-navigation-strip {
            flex: none;
        }
        tg-navigation-panel {
            flex: 1;
            min-width: 0;
            --tg-navigation-panel-width: auto;
        }
    </style>
    <div id="scrim" on-click="close"></div>
    <div id="drawer">
        <tg-navigation-strip id="strip" on-right$="[[onRight]]" navigation="[[navigation]]" current-module="[[currentModule]]" pinned-view="[[_view]]"></tg-navigation-strip>
        <tg-navigation-panel id="panel" mode="drawer" navigation="[[navigation]]" view="[[_view]]" shown="[[opened]]" current-path="[[currentPath]]"></tg-navigation-panel>
    </div>`;

template.setAttribute('strip-whitespace', '');

/**
 * The navigation on phones and in narrow windows: a drawer that slides in from the left, or from the right on iPhones, with the strip of modules at the edge of the screen and a panel beside it.
 * It takes the place of `tg-navigation`, and has the same properties and methods for `TgNavigationBehavior`.
 *
 * Tapping a widget of the strip shows its panel in the drawer, which remains open.
 * Hovering over a widget does the same after `SHOW_DELAY`, but only until a widget is tapped or the drawer is opened again: it does not change the panel that the user has chosen.
 * The drawer closes upon opening Home, a menu item or a record, starting a tile action, a tap outside of it, and with Esc.
 * On touch devices, it is also closed by swiping it away, where it follows the finger.
 * On iPhones, this is the same direction as that of going back, which closes the drawer too.
 * Except on iPhones and iPads, it is opened by swiping to the right from the left side of the page, see `TgNavigationBehavior` and `tg-swipe.js`.
 * It is an overlay, so Back of the browser closes it as well, and does not leave the page (see `tg-app-template._routeChanged`).
 *
 * The view of the panel is shared with `tg-navigation`, see `TgPanelStateBehavior`.
 * Whether the panel is pinned there does not matter here, and is left as it is.
 */
Polymer({
    _template: template,

    is: 'tg-navigation-drawer',

    behaviors: [IronOverlayBehavior, TgPanelStateBehavior],

    hostAttributes: {
        role: 'dialog',
        'aria-label': 'Menu',
        tabindex: '-1'
    },

    properties: {
        /**
         * Determines whether the drawer has been closed by the tap that is being handled.
         */
        closedByTap: {
            type: Boolean,
            value: false
        },

        onRight: {
            type: Boolean,
            value: isMenuOnRight,
            reflectToAttribute: true
        },

        /**
         * The view that is shown because of hovering over its widget, or `null` if there is none.
         */
        _hoveredView: {
            type: String,
            value: null
        },

        /**
         * The view of the panel.
         */
        _view: {
            type: String,
            computed: '_calcView(panelState, _hoveredView)',
            observer: '_viewChanged'
        }
    },

    listeners: {
        'tg-navigation-view-tapped': '_viewTapped',
        'tg-navigation-view-entered': '_viewEntered',
        'tg-navigation-view-left': '_stopHovering',
        'mousemove': '_mouseMoved',
        'tg-navigation-home-tapped': 'close',
        'tg-navigation-item-selected': 'close',
        'tg-navigation-record-selected': 'close',
        'tg-navigation-action-tapped': 'close',
        'iron-overlay-canceled': '_canceled',
        'dragstart': '_abandonSwipe'
    },

    ready: function () {
        this.restoreFocusOnClose = true;
        const options = { passive: true };
        this.addEventListener('touchstart', event => this._swipeStarted(event), options);
        this.addEventListener('touchmove', event => this._swipeMoved(event), options);
        this.addEventListener('touchend', event => this._swipeEnded(event), options);
        this.addEventListener('touchcancel', () => this._abandonSwipe(), options);
    },

    /**
     * Opens or closes the drawer. If it is done with the keyboard, focus moves to the panel.
     */
    togglePanel: function (withKeyboard) {
        const wasOpened = this.opened || this.closedByTap && !withKeyboard;
        this.closedByTap = false;
        if (wasOpened) {
            this.close();
        } else {
            this._isFocusedOnRow = withKeyboard;
            this.open();
        }
    },

    /**
     * Opens the drawer with the panel that it has shown last.
     */
    showPanel: function () {
        this._isFocusedOnRow = false;
        this.open();
    },

    /**
     * Opens the drawer with the panel of the module with `key`.
     */
    showModule: function (key) {
        this._changePanelState({ view: moduleView(key) });
        this._hoveredView = null;
        this.showPanel();
    },

    hideFloatingPanel: function () {
        this.close();
    },

    // State

    _calcView: function (panelState, _hoveredView) {
        return _hoveredView || panelState && panelState.view;
    },

    _viewChanged: function () {
        this.$.panel.scrollPosition = 0;
    },

    _viewTapped: function (event) {
        this._stopHovering();
        this._changePanelState({ view: event.detail.view });
        this._hoveredView = null;
    },

    _viewEntered: function (event) {
        this._enteredView = event.detail.view;
    },

    /**
     * Hovering begins once the mouse moves over a widget.
     * Browsers also report that a widget has been entered if it slides under a mouse that is at rest, e.g. when the drawer is opened with the keyboard.
     * Some of them report a movement then too, but by no distance.
     */
    _mouseMoved: function (event) {
        const view = this._enteredView;
        if (view && (event.movementX || event.movementY)) {
            this._enteredView = null;
            this._hoverTimer = setTimeout(() => this._hoveredView = view, SHOW_DELAY);
        }
    },

    _stopHovering: function () {
        this._enteredView = null;
        clearTimeout(this._hoverTimer);
    },

    // Overlay

    /**
     * An overlay closes upon touching anything outside of it, before the respective tap is handled.
     * If that is a tap on the button that toggles the drawer, it should not open the drawer again, and one on Back should not leave the page, and so it is recorded until the next touch.
     */
    _canceled: function () {
        this.closedByTap = true;
        window.addEventListener('pointerdown', () => this.closedByTap = false, { capture: true, once: true });
    },

    /**
     * The position is determined by styles.
     */
    refit: function () {},

    _renderOpened: function () {
        this._hoveredView = null;
        this.$.strip.revealPinnedModule();
        this.setAttribute('shown', '');
        this._finishSliding(() => this._finishRenderOpened());
        if (this._isFocusedOnRow) {
            this.$.panel.focusRow();
        }
    },

    _renderClosed: function () {
        hideTooltip();
        // The drawer slides on from where it has been swiped to.
        this._abandonSwipe();
        this._stopHovering();
        this.removeAttribute('shown');
        this._finishSliding(() => this._finishRenderClosed());
    },

    // Swiping

    _swipeStarted: function (event) {
        this._abandonSwipe();
        if (this.opened && event.touches.length === 1) {
            const { clientX, clientY } = event.touches[0];
            const fromEdge = this.onRight ? clientX : window.innerWidth - clientX;
            if (fromEdge > EDGE) {
                this._swipe = { clientX, clientY, time: event.timeStamp, distance: 0 };
            }
        }
    },

    _swipeMoved: function (event) {
        const swipe = this._swipe;
        if (!swipe) {
            return;
        }
        const right = event.touches[0].clientX - swipe.clientX, vertical = Math.abs(event.touches[0].clientY - swipe.clientY);
        const away = this.onRight ? right : -right;
        if (!swipe.isRecognised && Math.max(Math.abs(away), vertical) >= SLOP) {
            swipe.isRecognised = away > vertical;
            if (!swipe.isRecognised) {
                this._swipe = null;
                return;
            }
            hideTooltip();
        }
        if (swipe.isRecognised) {
            swipe.distance = Math.max(0, away);
            this._shiftDrawer(swipe.distance);
        }
    },

    _swipeEnded: function (event) {
        const swipe = this._swipe;
        if (!swipe || !swipe.isRecognised) {
            return;
        }
        const isFlick = swipe.distance >= FLICK_DISTANCE && event.timeStamp - swipe.time <= FLICK_DURATION;
        if (isFlick || swipe.distance > this.$.drawer.offsetWidth * SWIPED_PART) {
            this._swipe = null;
            this.close();
        } else {
            this._abandonSwipe();
        }
    },

    /**
     * Returns the drawer to its place, if it has been moved, e.g. because the browser has started a drag.
     */
    _abandonSwipe: function () {
        this._swipe = null;
        [this.$.drawer, this.$.scrim].forEach(({ style }) => style.transition = style.transform = style.opacity = '');
    },

    _shiftDrawer: function (distance) {
        const { drawer, scrim } = this.$;
        drawer.style.transition = scrim.style.transition = 'none';
        drawer.style.transform = `translateX(${this.onRight ? distance : -distance}px)`;
        scrim.style.opacity = 1 - distance / drawer.offsetWidth;
    },

    /**
     * A timer is used rather than the end of the transition, which is not reported if the transition is interrupted or turned off.
     */
    _finishSliding: function (finish) {
        clearTimeout(this._slideTimer);
        this._slideTimer = setTimeout(finish, SLIDE_DURATION);
    }
});
