import '/resources/polymer/@polymer/polymer/polymer-legacy.js';

import '/resources/navigation/tg-navigation-strip.js';
import '/resources/navigation/tg-navigation-panel.js';

import { Polymer } from '/resources/polymer/@polymer/polymer/lib/legacy/polymer-fn.js';
import { html } from '/resources/polymer/@polymer/polymer/lib/utils/html-tag.js';

import { flush } from '/resources/polymer/@polymer/polymer/lib/utils/flush.js';
import { moduleView } from '/resources/navigation/tg-navigation-panel.js';
import { TgPanelStateBehavior } from '/resources/navigation/tg-panel-state-behavior.js';
import { hideTooltip } from '/resources/components/tg-tooltip-behavior.js';
import { deepestActiveElement, isInHierarchy, tearDownEvent } from '/resources/reflection/tg-polymer-utils.js';

/**
 * The delays of the panel that is shown on hover, in milliseconds: before it is shown, before it shows another view, and before it is closed.
 * A pointer that only crosses the strip does not make the panel appear, and one that briefly leaves the panel does not make it disappear.
 */
export const SHOW_DELAY = 180, SWITCH_DELAY = 60, CLOSE_DELAY = 280;

const template = html`
    <style>
        :host {
            position: relative;
            display: flex;
            flex: none;
        }
        :host([hidden]) {
            display: none !important;
        }
        /* The application stops displaying this element as soon as it is replaced, which 'allow-discrete' delays until it has slid away.
           Browsers that do not support this hide it at once. */
        :host([replaced]) {
            margin-left: var(--tg-navigation-margin);
            transition: margin-left .2s ease, display .2s allow-discrete;
        }
        :host([returning]) {
            animation: return .2s ease;
        }
        @keyframes return {
            from { margin-left: var(--tg-navigation-margin); }
        }
        #pinnedContainer {
            width: 0;
            overflow: hidden;
            visibility: hidden;
            background-color: white;
            /* The panel can receive focus as soon as it is opened, and cannot once it is closed. */
            transition: width .2s ease, visibility 0s .2s;
        }
        #pinnedContainer[opened] {
            width: var(--tg-navigation-panel-width, 264px);
            visibility: visible;
            transition: width .2s ease;
        }
        /* A panel that has been shown on hover is pinned at once, as the pinned panel takes the place of the other one. */
        #pinnedContainer[instant] {
            transition: none;
        }
        #pinned {
            height: 100%;
            border-right: 1px solid var(--paper-grey-300);
        }
        #hover {
            position: absolute;
            left: 64px;
            top: 0;
            bottom: 0;
            /* Above everything on the page, including its detached insertion points, and below dialogs, which start from 101. */
            z-index: 100;
            border-right: 1px solid var(--paper-grey-300);
            box-shadow: 6px 0 24px rgba(0, 0, 0, .24);
            animation: appear .14s ease;
        }
        #hover[hidden] {
            display: none;
        }
        @keyframes appear {
            from { opacity: 0; transform: translateX(-10px); }
            to { opacity: 1; transform: none; }
        }
    </style>
    <tg-navigation-strip id="strip" navigation="[[navigation]]" current-module="[[currentModule]]" pinned-view="[[_calcPinnedView(panelState)]]" hovered-view="[[_hoveredView]]"></tg-navigation-strip>
    <div id="pinnedContainer" opened$="[[panelState.opened]]" on-transitionend="_transitionEnded">
        <tg-navigation-panel id="pinned" mode="pinned" navigation="[[navigation]]" view="[[panelState.view]]" shown="[[panelState.opened]]" current-path="[[currentPath]]"></tg-navigation-panel>
    </div>
    <tg-navigation-panel id="hover" mode="hover" hidden$="[[!_hoveredView]]" navigation="[[navigation]]" view="[[_shownHoverView]]" shown="[[_isHoverPanelShown(_hoveredView)]]" current-path="[[currentPath]]" on-pointerenter="_panelEntered" on-pointerleave="_panelLeft"></tg-navigation-panel>`;

template.setAttribute('strip-whitespace', '');

const isPointWithin = function (element, x, y) {
    const { left, top, right, bottom } = element.getBoundingClientRect();
    return x >= left && x <= right && y >= top && y <= bottom;
};

/**
 * The strip of modules with its panels: one that is shown over the page while the pointer is over a module, and one that is pinned beside the strip.
 *
 * - Hovering over a widget of the strip shows its panel after `SHOW_DELAY`, unless that panel is pinned.
 *   The panel closes when the pointer has been outside of the widget and the panel for `CLOSE_DELAY`, upon selecting an item, a record or an action, or with Esc.
 * - Tapping a widget pins its panel. If the panel is already pinned, it is closed.
 *   Hovering has no effect on that widget until the pointer leaves it, so that a panel that has been closed does not reappear.
 *   The same applies to a module that has been dragged.
 *
 * The state of the pinned panel, and how it follows the current item, are described in `TgPanelStateBehavior`.
 *
 * Where there is little space, the drawer takes the place of this element, see `setReplaced`.
 *
 * Event `tg-navigation-resized` is fired when the place left for the page has changed.
 */
Polymer({
    _template: template,

    is: 'tg-navigation',

    behaviors: [TgPanelStateBehavior],

    properties: {
        /**
         * The view of the panel that is shown on hover, or `null` if there is none.
         */
        _hoveredView: {
            type: String,
            value: null
        },

        /**
         * The last view of the panel that is shown on hover, which it retains while it is hidden.
         */
        _shownHoverView: String
    },

    listeners: {
        'tg-navigation-view-entered': '_viewEntered',
        'tg-navigation-view-left': '_viewLeft',
        'tg-navigation-view-tapped': '_viewTapped',
        'tg-navigation-home-tapped': 'hideFloatingPanel',
        'tg-navigation-item-selected': 'hideFloatingPanel',
        'tg-navigation-record-selected': 'hideFloatingPanel',
        'tg-navigation-action-tapped': 'hideFloatingPanel',
        'tg-navigation-panel-mode-tapped': '_modeTapped',
        'tg-navigation-panel-drag-ended': '_dragEnded',
        'dragstart': '_dragStarted',
        'dragend': '_dragFinished',
        'transitionend': '_slidAway',
        'transitioncancel': '_slidAway',
        'animationend': '_returned'
    },

    created: function () {
        this._closeHoverPanelOnEsc = event => {
            if (event.key === 'Escape') {
                this.hideFloatingPanel();
                // A dialog that may be open as well remains open.
                tearDownEvent(event);
            }
        };
    },

    detached: function () {
        this.hideFloatingPanel();
    },

    /**
     * Shows or hides the pinned panel.
     *
     * If it is done with the keyboard, focus moves to the panel that is shown, and returns to where it was when the panel is hidden.
     */
    togglePanel: function (withKeyboard) {
        const opened = !this.panelState.opened;
        const activeElement = deepestActiveElement();
        this.hideFloatingPanel();
        this._setPinned({ opened });
        if (opened && withKeyboard) {
            this._elementToFocus = activeElement;
            this.$.pinned.focusRow();
        } else if (!opened && this._elementToFocus) {
            // The user could have moved focus to the page since the panel was shown, and then it stays there.
            if (isInHierarchy(this.$.pinned, activeElement)) {
                this._elementToFocus.focus();
            }
            this._elementToFocus = null;
        }
    },

    /**
     * Pins the panel of the module with `key`.
     */
    showModule: function (key) {
        this.hideFloatingPanel();
        this._setPinned({ opened: true, view: moduleView(key) });
    },

    /**
     * Slides this element away to the left when the drawer takes its place, and back when the drawer is no longer used.
     * The page moves along with it.
     *
     * The element should be displayed when this method is called, as its width is measured.
     */
    setReplaced: function (replaced) {
        // An element that has not slid away completely returns from where it is.
        const margin = !replaced && this.hasAttribute('replaced') ? getComputedStyle(this).marginLeft : `${-this.offsetWidth}px`;
        this.style.setProperty('--tg-navigation-margin', margin);
        this.toggleAttribute('replaced', replaced);
        this.toggleAttribute('returning', !replaced);
    },

    /**
     * Once this element has slid away, browsers end the transition, or cancel it if a script has read a style before they could report the end.
     * An element that has returned half-way remains displayed, even if the transition ends or is cancelled later.
     */
    _slidAway: function (event) {
        if (event.target === this && event.propertyName === 'margin-left' && getComputedStyle(this).display === 'none') {
            this.fire('tg-navigation-resized');
        }
    },

    _returned: function (event) {
        if (event.target === this) {
            this.removeAttribute('returning');
            this.fire('tg-navigation-resized');
        }
    },

    hideFloatingPanel: function () {
        this._clearTimers();
        if (this._hoveredView) {
            // A tooltip of the panel would otherwise remain until the pointer moves.
            hideTooltip();
            this._hoveredView = null;
            window.removeEventListener('keydown', this._closeHoverPanelOnEsc, true);
        }
    },

    // State

    _isHoverPanelShown: function (_hoveredView) {
        return !!_hoveredView;
    },

    _calcPinnedView: function (panelState) {
        return panelState.opened ? panelState.view : null;
    },

    _setPinned: function (changes, instantly) {
        const isResized = changes.opened !== this.panelState.opened;
        this.$.pinnedContainer.toggleAttribute('instant', !!instantly);
        this._changePanelState(changes);
        if (isResized && instantly) {
            this.fire('tg-navigation-resized');
        }
    },

    _transitionEnded: function (event) {
        if (event.target === this.$.pinnedContainer && event.propertyName === 'width') {
            this.fire('tg-navigation-resized');
        }
    },

    // Hover

    _clearTimers: function () {
        clearTimeout(this._showTimer);
        clearTimeout(this._closeTimer);
    },

    _viewEntered: function (event) {
        const view = event.detail.view;
        if (this._isDragging) {
            return;
        }
        this._clearTimers();
        if (view !== this._hoveredView && view !== this._mutedView) {
            this._showTimer = setTimeout(() => this._showHoverPanel(view), this._hoveredView ? SWITCH_DELAY : SHOW_DELAY);
        }
    },

    _viewLeft: function (event) {
        // Browsers report that the pointer has left the element once a drag has started.
        if (this._isDragging) {
            return;
        }
        if (this._mutedView === event.detail.view) {
            this._mutedView = null;
        }
        this._scheduleClosing();
    },

    _panelEntered: function () {
        this._clearTimers();
    },

    _panelLeft: function (event) {
        if (event.pointerType !== 'touch') {
            this._scheduleClosing();
        }
    },

    _scheduleClosing: function () {
        this._clearTimers();
        if (!this._isDragging) {
            this._closeTimer = setTimeout(() => this.hideFloatingPanel(), CLOSE_DELAY);
        }
    },

    _showHoverPanel: function (view) {
        if (this._calcPinnedView(this.panelState) === view) {
            this.hideFloatingPanel();
            return;
        }
        if (!this._hoveredView) {
            // Capturing precedes the handlers of dialogs.
            window.addEventListener('keydown', this._closeHoverPanelOnEsc, true);
        }
        if (this._shownHoverView !== view) {
            this.$.hover.scrollPosition = 0;
        }
        this._shownHoverView = view;
        this._hoveredView = view;
    },

    // Pinning

    _viewTapped: function (event) {
        const view = event.detail.view;
        this._mutedView = view;
        this._pinOrClose(view);
    },

    _modeTapped: function (event) {
        this._pinOrClose(event.detail.view);
    },

    _pinOrClose: function (view) {
        const isShownOnHover = this._hoveredView === view;
        const scrollPosition = this.$.hover.scrollPosition;
        const opened = isShownOnHover || this._calcPinnedView(this.panelState) !== view;
        this._setPinned({ opened, view }, isShownOnHover);
        this.hideFloatingPanel();
        if (isShownOnHover) {
            flush(); // renders the rows, which are necessary for scrolling
            this.$.pinned.scrollPosition = scrollPosition;
        }
    },

    // Drag and drop

    _dragStarted: function (event) {
        this._isDragging = true;
        this._clearTimers();
        if (event.composedPath().includes(this.$.strip)) {
            this.hideFloatingPanel();
            // The pointer is over this module once it is dropped, and that should not show its panel.
            const widget = event.composedPath().find(node => node.nodeType === Node.ELEMENT_NODE && node.hasAttribute('view'));
            this._mutedView = widget && widget.getAttribute('view');
        }
    },

    _dragFinished: function (event) {
        this._isDragging = false;
        if (!isPointWithin(this.$.strip, event.clientX, event.clientY)) {
            this._mutedView = null;
        }
    },

    /**
     * The pointer does not enter or leave elements while dragging, so the panel shown on hover is closed if the pointer is not over it at the end of a drag.
     */
    _dragEnded: function (event) {
        this._isDragging = false;
        if (this._hoveredView && !isPointWithin(this.$.hover, event.detail.x, event.detail.y)) {
            this._scheduleClosing();
        }
    }
});
