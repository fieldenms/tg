import '/resources/polymer/@polymer/polymer/polymer-legacy.js';

import '/resources/polymer/@polymer/iron-dropdown/iron-dropdown.js';
import '/resources/polymer/@polymer/iron-flex-layout/iron-flex-layout.js';

import '/resources/polymer/@polymer/paper-icon-button/paper-icon-button.js';

import {Polymer} from '/resources/polymer/@polymer/polymer/lib/legacy/polymer-fn.js';
import {html} from '/resources/polymer/@polymer/polymer/lib/utils/html-tag.js';
import { FlattenedNodesObserver } from '/resources/polymer/@polymer/polymer/lib/utils/flattened-nodes-observer.js';

import { _removeAllLightDOMChildrenFrom, tearDownEvent } from '/resources/reflection/tg-polymer-utils.js';

const template = html`
    <style>
        .dropdown-content {
            background-color: white;
            box-shadow: 0px 2px 6px #ccc;
            padding: 5px;
            overflow: hidden;
        }
        .button-container {
            @apply --layout-vertical;
        }
    </style>
    <!-- on-up rather than on-tap for the inside-click close: child tg-ui-action elements call stopPropagation on the tap event when they run, so an on-tap listener here never fires and the dropdown stays open after the action. The lower-level up event still bubbles. -->
    <iron-dropdown class="action-dropdown" id="dropdown" always-on-top restore-focus-on-close style="color:black" on-up="_closeDropdown" on-iron-overlay-opened="_dropdownOpened" on-iron-overlay-canceled="_dropdownCanceled">
        <div slot="dropdown-content" class="dropdown-content">
            <div class="button-container">
                <slot id="actions_selector"></slot>
            </div>
        </div>
    </iron-dropdown>`;

/**
 * Generic dropdown that opens at a target element and shows a list of multi-action group elements supplied imperatively on each open.
 * Used both for EGI row-level secondary actions and for EGI cell-level property-action overflow.
 *
 * `open(actions, currentEntity, currentIndices, positionTarget)` swaps the dropdown's light-DOM children to the supplied `actions`, propagates `currentEntity` to each child, sets each child's `currentIndex` from the matching position in `currentIndices`, then positions itself next to `positionTarget` and opens.
 * Children become and remain direct light-DOM children of this dropdown until the next `open()` replaces them; they are not returned to their original parent on close.
 * This is intentional — owners such as `tg-property-column` keep their own JS references to the action elements (e.g. `customActions`) and continue to use them (e.g. for cell tap) regardless of where the elements live in the DOM tree.
 *
 * Once closed, the dropdown returns the focus to the element that was focused when it opened.
 * An example of such an element is the button that opened it.
 * This does not happen if the focus has moved elsewhere, such as to a dialog opened by an action.
 * Esc that closes the dropdown is consumed by it.
 * So, it does not reach the elements around the dropdown, such as a master component.
 * A master component moves the focus out of its content on Esc.
 */
Polymer({

    _template: template,

    is: "tg-action-dropdown",

    properties: {
        /**
         * The 'currentEntity' should contain the entity that was clicked (result-set actions)
         * or the entity on which primary / secondary action was chosen. In case when no of the above cases
         * is invoking (for e.g. as in topLevel actions) -- 'currentEntity' should be empty or can be specified in some other way
         * (via preAction for example).
         */
        currentEntity: {
            type: Function,
            value: function () {
                return () => null;
            },
            /**
             * This current entity observer is still needed even thou currentEntity is a function. It simplifies choosen entity management logic.
             * Current entity function changes every time after another secondary action is pressed.
             */
            observer: "_currentEntityChanged"
        },

        /**
         * Returns the entity behind chosenProperty for the column that triggered the action.
         * For secondary actions (row-level) this typically resolves to the row entity itself.
         * Function changes every time after another secondary action is pressed; the observer forwards it onto slotted action items.
         */
        chosenEntity: {
            type: Function,
            value: function () {
                return () => null;
            },
            observer: "_chosenEntityChanged"
        },

        currentIndices: {
            type: Array,
            observer: "_currentIndicesChanged"
        }
    },

    ready: function () {
        // Observe the actions slot so the latest `currentEntity` and `currentIndices` are re-applied to any newly-slotted children.
        // Necessary because `appendChild` in `open()` reassigns the slot asynchronously — the synchronous setter calls inside `open()` see the previous (about-to-be-removed) set, and this observer firing later catches the new set.
        new FlattenedNodesObserver(this.$.actions_selector, () => this._refreshActions());
    },

    /**
     * Re-applies `currentEntity` and `currentIndices` to whatever is currently slotted, after an asynchronous slot reassignment.
     */
    _refreshActions: function () {
        this._currentEntityChanged(this.currentEntity);
        this._currentIndicesChanged(this.currentIndices);
        this._chosenEntityChanged(this.chosenEntity);
    },

    /**
     * Opens the dropdown for the supplied multi-action group elements.
     * Existing light-DOM children are removed; each element of `actions` is appended in order.
     * `currentEntity` and `currentIndices` are then propagated to the new children (synchronously to the still-old set in case the browser keeps it, and again asynchronously to the new set via the slot observer).
     */
    open: function(actions, currentEntity, chosenEntity, currentIndices, currentAction) {
        this.currentEntity = currentEntity;
        this.chosenEntity = chosenEntity;
        this.currentIndices = currentIndices;
        // Remove old actions and add new actions into light dom.
        _removeAllLightDOMChildrenFrom(this);
        actions.forEach(action => {
            // Server-rendered elements typically carry a `slot` attribute matching their original owner's named slot (e.g. `property-action` or `secondary-action`).
            // The dropdown exposes only an unnamed default slot, so strip the named-slot attribute so the element is actually assigned and rendered.
            action.removeAttribute('slot');
            this.appendChild(action);
        });
        this.$.dropdown.positionTarget = currentAction;
        this.$.dropdown.open();
    },

    _currentEntityChanged: function (newValue) {
        this.$.actions_selector.assignedNodes({flatten: true}).forEach( item => item.currentEntity = newValue);
    },

     _chosenEntityChanged: function (newValue) {
        this.$.actions_selector.assignedNodes({flatten: true}).forEach( item => item.chosenEntity = newValue);
    },

    _currentIndicesChanged: function (newValue) {
        this.$.actions_selector.assignedNodes({flatten: true}).forEach((item, index) => item.currentIndex = newValue[index]);
    },

    _closeDropdown: function () {
        this.$.dropdown.close();
    },

    _dropdownOpened: function () {
        this.$.actions_selector.assignedNodes({flatten: true}).forEach( item => item.actions.forEach(action => action._updateSpinnerIfNeeded()));
    },

    /**
     * Consumes the key, such as Esc, that closed the dropdown, while the document captures it.
     * So, the key does not reach the focused element and the elements around it.
     */
    _dropdownCanceled: function (event) {
        if (event.detail instanceof KeyboardEvent) {
            tearDownEvent(event.detail);
        }
    }
});