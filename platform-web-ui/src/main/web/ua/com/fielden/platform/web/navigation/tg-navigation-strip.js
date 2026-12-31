import '/resources/polymer/@polymer/polymer/polymer-legacy.js';

import '/resources/polymer/@polymer/iron-icon/iron-icon.js';
import '/resources/polymer/@polymer/iron-icons/iron-icons.js';
import '/resources/polymer/@polymer/paper-styles/color.js';

import '/resources/navigation/tg-module-glyph.js';

import { Polymer } from '/resources/polymer/@polymer/polymer/lib/legacy/polymer-fn.js';
import { html } from '/resources/polymer/@polymer/polymer/lib/utils/html-tag.js';

import { TgReorderingBehavior } from '/resources/navigation/tg-reordering-behavior.js';
import { moved } from '/resources/navigation/tg-navigation-model.js';
import { FAVOURITES, RECENT, moduleView } from '/resources/navigation/tg-navigation-panel.js';
import { tearDownEvent } from '/resources/reflection/tg-polymer-utils.js';

const template = html`
    <style>
        :host {
            display: flex;
            flex-direction: column;
            align-items: center;
            box-sizing: border-box;
            width: 64px;
            padding: 8px 0 0;
            background-color: var(--paper-grey-50);
            border-right: 1px solid var(--paper-grey-300);
            color: var(--paper-grey-700);
        }
        .widget {
            position: relative;
            display: flex;
            align-items: center;
            justify-content: center;
            flex: none;
            width: 44px;
            height: 44px;
            margin-bottom: 4px;
            border-radius: 12px;
            cursor: pointer;
            outline: none;
            transition: background-color .15s;
            /* Selecting text and the long-press menu compete with a drag on touch devices, see #2819. */
            -webkit-user-select: none;
            user-select: none;
            -webkit-touch-callout: none;
        }
        .widget:hover, .widget[hovered] {
            background-color: rgba(0, 0, 0, .06);
        }
        .widget[pinned] {
            color: var(--paper-light-blue-700);
            background-color: var(--paper-light-blue-50);
        }
        .widget[current]::before {
            content: "";
            position: absolute;
            left: -10px;
            top: 10px;
            bottom: 10px;
            width: 4px;
            border-radius: 0 4px 4px 0;
            background-color: var(--paper-light-blue-700);
        }
        /* The strip is at the right edge of the screen. */
        :host([on-right]) {
            border-right: none;
            border-left: 1px solid var(--paper-grey-300);
        }
        :host([on-right]) .widget[current]::before {
            left: auto;
            right: -10px;
            border-radius: 4px 0 0 4px;
        }
        .widget:focus-visible {
            box-shadow: 0 0 0 2px var(--paper-light-blue-200);
        }
        .separator {
            flex: none;
            width: 32px;
            height: 1px;
            margin: 6px 0 10px;
            background-color: var(--paper-grey-300);
        }
        #modules {
            flex: 1;
            align-self: stretch;
            display: flex;
            flex-direction: column;
            align-items: center;
            min-height: 0;
            overflow-x: hidden;
            overflow-y: auto;
            scrollbar-width: none;
            overscroll-behavior: contain;
            touch-action: pan-y pinch-zoom; /* a swipe is for the drawer */
            /* Leaves space for the ring around the first module. */
            padding: 2px 0 8px;
            --fade-above: 0px;
            --fade-below: 0px;
        }
        /* There is no scrollbar, so an edge that has more modules beyond it fades out. */
        #modules[more-above], #modules[more-below] {
            -webkit-mask-image: linear-gradient(transparent, #000 var(--fade-above), #000 calc(100% - var(--fade-below)), transparent);
            mask-image: linear-gradient(transparent, #000 var(--fade-above), #000 calc(100% - var(--fade-below)), transparent);
        }
        #modules[more-above] {
            --fade-above: 48px;
        }
        #modules[more-below] {
            --fade-below: 48px;
        }
        #modules::-webkit-scrollbar {
            display: none;
        }
        .module {
            margin-bottom: 6px;
        }
        .module, .module:hover, .module[hovered], .module[pinned] {
            background-color: transparent;
        }
        tg-module-glyph {
            transition: border-radius .15s, box-shadow .15s;
        }
        .module:hover tg-module-glyph, .module[hovered] tg-module-glyph {
            --tg-module-glyph-radius: 14px;
        }
        .module[hovered] tg-module-glyph {
            box-shadow: 0 0 0 2px white, 0 0 0 4px var(--paper-light-blue-100);
        }
        .module[pinned] tg-module-glyph {
            box-shadow: 0 0 0 2px white, 0 0 0 4px var(--paper-light-blue-700);
        }
        .module[dragged] {
            opacity: .3;
        }
    </style>
    <div id="home" class="widget" role="button" tabindex="0" aria-label="Home" tooltip-text="Home (tap or hit F10)." current$="[[!currentModule]]" on-tap="_homeTapped">
        <iron-icon icon="icons:home"></iron-icon>
    </div>
    <template is="dom-repeat" items="[[_lists]]" as="list">
        <div class="widget" role="button" tabindex="0" aria-label$="[[list.title]]" view$="[[list.view]]" pinned$="[[_isEqual(pinnedView, list.view)]]" hovered$="[[_isEqual(hoveredView, list.view)]]" on-tap="_listTapped" on-pointerenter="_entered" on-pointerleave="_left">
            <iron-icon icon="[[_calcListIcon(list, pinnedView)]]"></iron-icon>
        </div>
    </template>
    <div class="separator"></div>
    <div id="modules" on-scroll="_updateFades">
        <template is="dom-repeat" items="[[_modules]]" as="module" on-dom-change="_updateFades">
            <div class="widget module" role="button" tabindex="0" aria-label$="[[module.key]]" view$="[[_calcView(module)]]" reorder-scope="modules" reorder-index$="[[index]]" draggable="true" dragged$="[[_isDraggedRow('modules', index, _draggedRow)]]"
                 current$="[[_isEqual(currentModule, module.key)]]" pinned$="[[_isPinned(module, pinnedView)]]" hovered$="[[_isPinned(module, hoveredView)]]" on-tap="_moduleTapped" on-pointerenter="_entered" on-pointerleave="_left">
                <tg-module-glyph glyph="[[module.glyph]]" icon="[[module.icon]]" bg-color="[[module.bgColor]]" caption-bg-color="[[module.captionBgColor]]"></tg-module-glyph>
            </div>
        </template>
    </div>`;

template.setAttribute('strip-whitespace', '');

/**
 * The strip on the left of the application, or at the right edge of the screen with attribute `on-right`: Home, Favourites, Recent, and the modules that have items for the user.
 *
 * Modules can be reordered by dragging. As they have no drag handles, a module can be dragged by any point of it with any pointer.
 * They scroll under the widgets above them if there is no space for all of them.
 *
 * Events, which are handled by `tg-navigation`:
 *
 * - `tg-navigation-view-tapped`, `tg-navigation-view-entered` and `tg-navigation-view-left`: `view` has been tapped, or a pointer other than touch has entered or left it.
 * - `tg-navigation-home-tapped`: Home has been tapped.
 *
 * Events, which are handled by `TgNavigationBehavior`:
 *
 * - `tg-navigation-order-changed`: `entryKeys` is a new order of modules.
 */
Polymer({
    _template: template,

    is: 'tg-navigation-strip',

    behaviors: [TgReorderingBehavior],

    hostAttributes: {
        role: 'navigation'
    },

    properties: {
        /**
         * The navigation model, see `tg-navigation-model.js`.
         */
        navigation: {
            type: Object,
            observer: '_navigationChanged'
        },

        /**
         * The key of the module whose item is currently open, or `null` if there is none, i.e., on Home.
         */
        currentModule: {
            type: String,
            value: null
        },

        /**
         * The view of the panel that the user has opened, i.e., the pinned panel or the one in the drawer, or `null` if there is none.
         */
        pinnedView: String,

        /**
         * The view of the panel shown on hover, or `null` if there is none.
         */
        hoveredView: String,

        _lists: {
            type: Array,
            value: () => [
                { view: FAVOURITES, title: 'Favourites', icon: 'icons:star-border', pinnedIcon: 'icons:star' },
                { view: RECENT, title: 'Recent', icon: 'icons:history', pinnedIcon: 'icons:history' }
            ]
        },

        /**
         * The modules, which differ from the model only for the time of a drag.
         */
        _modules: Array
    },

    ready: function () {
        this.addEventListener('keydown', this._keyDown.bind(this));
        this._sizeObserver = new ResizeObserver(() => this._updateFades());
    },

    attached: function () {
        this._sizeObserver.observe(this.$.modules);
    },

    detached: function () {
        this._sizeObserver.disconnect();
    },

    /**
     * Scrolls modules so that the one with `pinnedView` is in the middle, unless it is within sight already.
     */
    revealPinnedModule: function () {
        const module = this.$.modules.querySelector('[pinned]');
        if (module) {
            const { top, bottom } = this.$.modules.getBoundingClientRect(), rect = module.getBoundingClientRect();
            if (rect.top < top || rect.bottom > bottom) {
                module.scrollIntoView({ block: 'center' });
            }
        }
    },

    _updateFades: function () {
        const { scrollTop, clientHeight, scrollHeight } = this.$.modules;
        this.$.modules.toggleAttribute('more-above', scrollTop > 2);
        this.$.modules.toggleAttribute('more-below', scrollTop + clientHeight < scrollHeight - 2);
    },

    _navigationChanged: function (navigation) {
        if (navigation && !this._draggedRow) {
            this._modules = navigation.modules;
        }
    },

    _isEqual: function (value1, value2) {
        return value1 === value2;
    },

    _calcView: function (module) {
        return moduleView(module.key);
    },

    _isPinned: function (module, view) {
        return moduleView(module.key) === view;
    },

    _calcListIcon: function (list, pinnedView) {
        return list.view === pinnedView ? list.pinnedIcon : list.icon;
    },

    _homeTapped: function () {
        this.fire('tg-navigation-home-tapped');
    },

    _listTapped: function (event) {
        this.fire('tg-navigation-view-tapped', { view: event.model.list.view });
    },

    _moduleTapped: function (event) {
        this.fire('tg-navigation-view-tapped', { view: moduleView(event.model.module.key) });
    },

    /**
     * Touch does not hover, although browsers report that a touch point enters and leaves an element.
     */
    _entered: function (event) {
        if (event.pointerType !== 'touch') {
            this.fire('tg-navigation-view-entered', { view: event.currentTarget.getAttribute('view') });
        }
    },

    _left: function (event) {
        if (event.pointerType !== 'touch') {
            this.fire('tg-navigation-view-left', { view: event.currentTarget.getAttribute('view') });
        }
    },

    _keyDown: function (event) {
        const widget = event.composedPath()[0];
        if ((event.key === 'Enter' || event.key === ' ') && widget.classList && widget.classList.contains('widget')) {
            widget.click();
            tearDownEvent(event);
        }
    },

    // Reordering

    _reorderingScrollContainer: function () {
        return this.$.modules;
    },

    _moveRow: function (scope, from, to) {
        this._modules = moved(this._modules, from, to);
    },

    _commitOrder: function (scope) {
        // The changed model arrives synchronously, and it has the same order as the rows.
        this._draggedRow = null;
        this.fire('tg-navigation-order-changed', { module: null, group: null, entryKeys: this._modules.map(module => module.key) });
    },

    _endReordering: function (event) {
        this._navigationChanged(this.navigation);
    }
});
