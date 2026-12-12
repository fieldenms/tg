import '/resources/polymer/@polymer/polymer/polymer-legacy.js';

import '/resources/navigation/tg-navigation-strip.js';
import '/resources/navigation/tg-navigation-panel.js';

import { Polymer } from '/resources/polymer/@polymer/polymer/lib/legacy/polymer-fn.js';
import { html } from '/resources/polymer/@polymer/polymer/lib/utils/html-tag.js';

import { flush } from '/resources/polymer/@polymer/polymer/lib/utils/flush.js';
import { FAVOURITES, RECENT, moduleView, moduleOfView } from '/resources/navigation/tg-navigation-panel.js';
import { hideTooltip } from '/resources/components/tg-tooltip-behavior.js';
import { deepestActiveElement, isInHierarchy, localStorageKey, tearDownEvent } from '/resources/reflection/tg-polymer-utils.js';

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
    <tg-navigation-strip id="strip" navigation="[[navigation]]" current-module="[[currentModule]]" pinned-view="[[_calcPinnedView(_pinned)]]" hovered-view="[[_hoveredView]]"></tg-navigation-strip>
    <div id="pinnedContainer" opened$="[[_pinned.opened]]" on-transitionend="_transitionEnded">
        <tg-navigation-panel id="pinned" mode="pinned" navigation="[[navigation]]" view="[[_pinned.view]]" current-path="[[currentPath]]"></tg-navigation-panel>
    </div>
    <tg-navigation-panel id="hover" mode="hover" hidden$="[[!_hoveredView]]" navigation="[[navigation]]" view="[[_shownHoverView]]" current-path="[[currentPath]]" on-pointerenter="_panelEntered" on-pointerleave="_panelLeft"></tg-navigation-panel>`;

template.setAttribute('strip-whitespace', '');

const isPointWithin = function (element, x, y) {
    const { left, top, right, bottom } = element.getBoundingClientRect();
    return x >= left && x <= right && y >= top && y <= bottom;
};

/**
 * The strip of modules with its panels: one that is shown over the page while the pointer is over a module, and one that is pinned beside the strip.
 *
 * - Hovering over a widget of the strip shows its panel after `SHOW_DELAY`, unless that panel is pinned.
 *   The panel closes when the pointer has been outside of the widget and the panel for `CLOSE_DELAY`, upon selecting an item or an action, or with Esc.
 * - Tapping a widget pins its panel. If the panel is already pinned, it is closed.
 *   Hovering has no effect on that widget until the pointer leaves it, so that a panel that has been closed does not reappear.
 *   The same applies to a module that has been dragged.
 *
 * The pinned panel follows the current item: when an item of another module is opened, a panel that shows a module shows that one.
 * Whether the panel is open, and its view, are kept per user in the local storage of the device.
 *
 * Event `tg-navigation-resized` is fired when the place left for the page has changed.
 */
Polymer({
    _template: template,

    is: 'tg-navigation',

    properties: {
        /**
         * The navigation model, see `tg-navigation-model.js`.
         */
        navigation: {
            type: Object,
            observer: '_navigationChanged'
        },

        /**
         * The key of the module whose item is currently open, or `null` if there is none.
         */
        currentModule: {
            type: String,
            value: null,
            observer: '_currentModuleChanged'
        },

        /**
         * The path of the menu item that is currently open.
         */
        currentPath: String,

        /**
         * The state of the pinned panel: `opened`, and `view`, which is retained while the panel is closed.
         */
        _pinned: {
            type: Object,
            value: () => ({ opened: false, view: FAVOURITES })
        },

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
        'tg-navigation-home-tapped': 'hideHoverPanel',
        'tg-navigation-item-selected': 'hideHoverPanel',
        'tg-navigation-action-tapped': 'hideHoverPanel',
        'tg-navigation-panel-mode-tapped': '_modeTapped',
        'tg-navigation-panel-drag-ended': '_dragEnded',
        'dragstart': '_dragStarted',
        'dragend': '_dragFinished'
    },

    created: function () {
        this._closeHoverPanelOnEsc = event => {
            if (event.key === 'Escape') {
                this.hideHoverPanel();
                // A dialog that may be open as well remains open.
                tearDownEvent(event);
            }
        };
    },

    detached: function () {
        this.hideHoverPanel();
    },

    /**
     * Shows or hides the pinned panel.
     *
     * If it is done with the keyboard, focus moves to the panel that is shown, and returns to where it was when the panel is hidden.
     */
    togglePinnedPanel: function (withKeyboard) {
        const opened = !this._pinned.opened;
        const activeElement = deepestActiveElement();
        this.hideHoverPanel();
        this._setPinned({ ...this._pinned, opened });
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
    pinModule: function (key) {
        this.hideHoverPanel();
        this._setPinned({ opened: true, view: moduleView(key) });
    },

    hideHoverPanel: function () {
        this._clearTimers();
        if (this._hoveredView) {
            // A tooltip of the panel would otherwise remain until the pointer moves.
            hideTooltip();
            this._hoveredView = null;
            window.removeEventListener('keydown', this._closeHoverPanelOnEsc, true);
        }
    },

    // State

    _calcPinnedView: function (_pinned) {
        return _pinned.opened ? _pinned.view : null;
    },

    _navigationChanged: function (navigation, oldNavigation) {
        if (navigation && !oldNavigation) {
            this._pinned = this._restorePinned();
        } else if (navigation && !this._isViewAvailable(this._pinned.view)) {
            this._pinned = { ...this._pinned, view: FAVOURITES };
        }
    },

    _currentModuleChanged: function (currentModule) {
        if (this.navigation && currentModule && moduleOfView(this.navigation, this._pinned.view) && this._pinned.view !== moduleView(currentModule)) {
            this._setPinned({ ...this._pinned, view: moduleView(currentModule) });
        }
    },

    _isViewAvailable: function (view) {
        return view === FAVOURITES || view === RECENT || typeof view === 'string' && !!moduleOfView(this.navigation, view);
    },

    _storageKey: function () {
        return localStorageKey('navigationPanel');
    },

    /**
     * Restores the state of the pinned panel. Without a saved state, the panel is open and shows the current module, or favourites if there is none.
     */
    _restorePinned: function () {
        let saved = null;
        try {
            saved = JSON.parse(localStorage.getItem(this._storageKey()));
        } catch (e) {
            console.warn('The state of the navigation panel is not valid and is disregarded.', e);
        }
        const opened = !saved || saved.opened !== false;
        const isModule = !saved || typeof saved.view !== 'string' || saved.view.startsWith(moduleView(''));
        const view = isModule && this.currentModule ? moduleView(this.currentModule) : saved && saved.view;
        return { opened, view: this._isViewAvailable(view) ? view : FAVOURITES };
    },

    _setPinned: function (pinned, instantly) {
        const isResized = pinned.opened !== this._pinned.opened;
        this.$.pinnedContainer.toggleAttribute('instant', !!instantly);
        this._pinned = pinned;
        localStorage.setItem(this._storageKey(), JSON.stringify(pinned));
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
            this._closeTimer = setTimeout(() => this.hideHoverPanel(), CLOSE_DELAY);
        }
    },

    _showHoverPanel: function (view) {
        if (this._calcPinnedView(this._pinned) === view) {
            this.hideHoverPanel();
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
        const opened = isShownOnHover || this._calcPinnedView(this._pinned) !== view;
        this._setPinned({ opened, view }, isShownOnHover);
        this.hideHoverPanel();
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
            this.hideHoverPanel();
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
