import '/resources/polymer/@polymer/polymer/polymer-legacy.js';

import '/resources/polymer/@polymer/paper-styles/color.js';

import '/resources/actions/tg-ui-action.js';

import { Polymer } from '/resources/polymer/@polymer/polymer/lib/legacy/polymer-fn.js';
import { html } from '/resources/polymer/@polymer/polymer/lib/utils/html-tag.js';
import { flush } from '/resources/polymer/@polymer/polymer/lib/utils/flush.js';

const template = html`
    <style>
        :host {
            display: flex;
            flex-wrap: wrap;
        }
        :host([hidden]) {
            display: none !important;
        }
        .action {
            display: contents;
        }
        .title {
            display: none;
        }
        :host([labelled]) {
            gap: 6px;
        }
        :host([labelled]) .action {
            display: flex;
            align-items: center;
            max-width: 100%;
            box-sizing: border-box;
            height: 32px;
            padding: 0 12px 0 4px;
            border-radius: 16px;
            background-color: var(--paper-grey-100);
            cursor: pointer;
            --tg-ui-action-icon-button-width: 28px;
            --tg-ui-action-icon-button-height: 28px;
            --tg-ui-action-icon-button-padding: 5px;
            --tg-ui-action-spinner-width: 18px;
            --tg-ui-action-spinner-height: 18px;
            --tg-ui-action-spinner-padding: 5px;
        }
        :host([labelled]) .action:hover {
            background-color: var(--paper-grey-200);
        }
        :host([labelled]) tg-ui-action {
            flex: none;
            color: var(--paper-light-blue-700);
        }
        :host([labelled]) .title {
            display: block;
            margin-left: 2px;
            white-space: nowrap;
            overflow: hidden;
            text-overflow: ellipsis;
        }
    </style>
    <template id="actions" is="dom-repeat" items="[[actions]]" as="action">
        <div class="action" on-tap="_actionTapped">
            <tg-ui-action
                show-dialog="[[action._showDialog]]"
                toaster="[[action.toaster]]"
                short-desc="[[action.desc]]"
                long-desc="[[action.longDesc]]"
                icon="[[action.icon]]"
                component-uri="[[action.componentUri]]"
                element-name="[[action.key]]"
                action-kind="[[action.actionKind]]"
                number-of-action="[[action.numberOfAction]]"
                dynamic-action="[[action.dynamicAction]]"
                attrs="[[action.attrs]]"
                create-context-holder="[[action._createContextHolder]]"
                require-selection-criteria="[[action.requireSelectionCriteria]]"
                require-selected-entities="[[action.requireSelectedEntities]]"
                require-master-entity="[[action.requireMasterEntity]]"
                pre-action="[[action.preAction]]"
                post-action-success="[[action.postActionSuccess]]"
                post-action-error="[[action.postActionError]]"
                should-refresh-parent-centre-after-save="[[action.refreshParentCentreAfterSave]]"
                ui-role="[[action.uiRole]]"
                icon-style="[[_calcIconStyle(action, plain)]]">
            </tg-ui-action>
            <span class="title" tooltip-text$="[[action.longDesc]]">[[action.desc]]</span>
        </div>
    </template>`;

template.setAttribute('strip-whitespace', '');

/**
 * The tile actions of a module, ready to be run wherever this element is placed.
 *
 * `actions` are those of entity `ModuleMenu`, which `tg-app-template.postRetrieved` prepares for running.
 * They should not be reassigned, as an action is bound to its dialog for as long as that is open.
 */
Polymer({
    _template: template,

    is: 'tg-tile-actions',

    properties: {
        actions: Array,

        /**
         * Determines whether icons are shown in the current colour rather than in their own style, which is chosen for the tile of the module.
         */
        plain: {
            type: Boolean,
            value: false
        },

        /**
         * Determines whether actions are shown with their titles, where tapping a title does the same as tapping the icon.
         */
        labelled: {
            type: Boolean,
            value: false,
            reflectToAttribute: true
        }
    },

    /**
     * Runs `action`, which is one of `actions`, the same as tapping its icon.
     * An action that is already in progress, e.g. because its dialog is open, is not run again.
     */
    run: function (action) {
        flush(); // renders the actions that have just been assigned
        const element = [...this.shadowRoot.querySelectorAll('tg-ui-action')].find(element => this.$.actions.itemForElement(element) === action);
        if (!element.isActionInProgress) {
            element._run();
        }
    },

    /**
     * Handles taps on titles, as those on icons do not leave `tg-ui-action`.
     */
    _actionTapped: function (event) {
        this.run(event.model.action);
    },

    _calcIconStyle: function (action, plain) {
        return plain ? '' : action.iconStyle;
    }
});
