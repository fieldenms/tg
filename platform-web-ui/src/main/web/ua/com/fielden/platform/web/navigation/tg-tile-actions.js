import '/resources/polymer/@polymer/polymer/polymer-legacy.js';

import '/resources/actions/tg-ui-action.js';

import { Polymer } from '/resources/polymer/@polymer/polymer/lib/legacy/polymer-fn.js';
import { html } from '/resources/polymer/@polymer/polymer/lib/utils/html-tag.js';

const template = html`
    <style>
        :host {
            display: flex;
            flex-wrap: wrap;
        }
        :host([hidden]) {
            display: none !important;
        }
    </style>
    <template is="dom-repeat" items="[[actions]]" as="action">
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
        }
    },

    _calcIconStyle: function (action, plain) {
        return plain ? '' : action.iconStyle;
    }
});
