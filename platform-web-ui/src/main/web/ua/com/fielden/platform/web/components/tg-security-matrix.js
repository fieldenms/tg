import '/resources/polymer/@polymer/polymer/polymer-legacy.js';

import '/resources/polymer/@polymer/iron-flex-layout/iron-flex-layout.js';

import '/resources/polymer/@polymer/paper-button/paper-button.js'
import '/resources/polymer/@polymer/paper-styles/color.js';

import '/resources/master/tg-entity-master.js';
import '/resources/components/security-tree-table/tg-security-tree-table.js';
import '/resources/master/actions/tg-action.js';

import {Polymer} from '/resources/polymer/@polymer/polymer/lib/legacy/polymer-fn.js';
import {html} from '/resources/polymer/@polymer/polymer/lib/utils/html-tag.js';
import { IronResizableBehavior } from '/resources/polymer/@polymer/iron-resizable-behavior/iron-resizable-behavior.js';

import { TgEntityMasterBehavior } from '/resources/master/tg-entity-master-behavior.js';
import { EntityStub } from '/resources/reflection/tg-polymer-utils.js';

const template = html`
    <style>
        :host {
            min-height: 0;
            @apply --layout-vertical;
            width: 100%;
            height: 100%;
        }
        tg-entity-master {
            min-height: 0;
            @apply --layout-vertical;
        }
        #treeTableContainer {
            width: 100%;
            height: 100%;
            min-height: 0;
            @apply --layout-vertical;
            @apply --layout-relative;
        }
        #actionPanel {
            padding: 20px; 
            flex-shrink: 0;
            @apply --layout-horizontal;
            @apply --layout-center-justified;
        }
        #actionPanel ::slotted(tg-action),
        tg-action {
            margin: 10px;
        }
        tg-security-tree-table {
            min-height:0;
            @apply --layout-flex;
        }
        .filter-panel ::slotted(.filter-element) {
            margin: 0 10px;
            @apply --layout-flex;

        }
        .filter-panel {
            flex-shrink: 0;
            @apply --layout-horizontal;
        }
        .template-panel {
            flex-shrink: 0;
            max-height: 96px;
            padding: 8px 10px 0 10px;
            overflow: auto;
            gap: 6px;
            @apply --layout-horizontal;
            @apply --layout-wrap;
        }
        .template-panel[hidden] {
            display: none;
        }
        .template-toggle {
            height: 24px;
            padding: 0 10px;
            border: 1px solid var(--paper-grey-300);
            border-radius: 12px;
            background-color: white;
            color: var(--paper-grey-700);
            font-family: inherit;
            font-size: 12px;
            white-space: nowrap;
            cursor: pointer;
        }
        .template-toggle:hover {
            background-color: var(--paper-grey-100);
        }
        .template-toggle:focus-visible {
            outline: 2px solid var(--paper-light-blue-300);
            outline-offset: 1px;
        }
        .template-toggle[aria-pressed="true"] {
            border-color: var(--paper-light-blue-700);
            background-color: var(--paper-light-blue-700);
            color: white;
        }
        .token-count {
            margin-left: 4px;
            opacity: 0.7;
        }
        .lock-layer {
            opacity: 0.5;
            display: none;
            background-color: white;
            @apply --layout-fit;
        }
        .lock-layer[lock] {
            display: initial;
        }
    </style>
    <tg-entity-master id="masterDom" entity-type="[[entityType]]" entity-id="new" _post-validated-default="[[_postValidatedDefault]]" _post-validated-default-error="[[_postValidatedDefaultError]]" _process-response="[[_processResponse]]" _process-error="[[_processError]]" _process-retriever-response="[[_processRetrieverResponse]]" _process-retriever-error="[[_processRetrieverError]]" _process-saver-response="[[_processSaverResponse]]" _process-saver-error="[[_processSaverError]]" _saver-loading="{{_saverLoading}}">
        <div id="treeTableContainer">
            <div class="filter-panel">
                <slot name="filter-element"></slot>
            </div>
            <div class="template-panel" role="group" aria-label="Token templates" hidden$="[[!_templates.length]]">
                <button type="button" class="template-toggle" aria-pressed$="[[_isPressed(null, _selectedTemplates)]]" on-tap="_showAllTemplates" tooltip-text="Shows tokens of all templates.">All</button>
                <template is="dom-repeat" items="[[_templates]]">
                    <button type="button" class="template-toggle" aria-pressed$="[[_isPressed(item, _selectedTemplates)]]" on-tap="_toggleTemplate" tooltip-text$="[[item.desc]]">[[item.label]]<span class="token-count">[[item.count]]</span></button>
                </template>
            </div>
            <tg-security-tree-table id="securityMatrix" entities="[[entities]]" columns="[[columns]]"></tg-security-tree-table>
            <div id="actionPanel">
                <slot name="reload-action"></slot>
                <tg-action id="cancelButton" enabled-states='[[_actions.REFRESH.enabledStates]]' exclude-new exclude-close short-desc='CANCEL' long-desc='Cancels all changes after save' current-state='EDIT' shortcut='ctrl+r meta+r' role='refresh' action='[[_resetSecurityMatrix]]' post-action='{{_postResetSecurityMatrix}}' post-action-error='{{_postResetSecurityMatrixError}}' style="margin:10px;"></tg-action>
                <tg-action id="saveButton" enabled-states='[[_actions.SAVE.enabledStates]]' exclude-new exclude-close short-desc='SAVE' long-desc='Save changes' current-state='EDIT' shortcut='ctrl+s meta+s' action='[[_saveSecurityMatrix]]' post-action='{{_postSavedDefault}}' post-action-error='{{_postSavedDefaultError}}' style="margin:10px;"></tg-action>
                <!-- save and cancel buttons goes here -->
            </div>
            <div class="lock-layer" lock$="[[lock]]"></div>
        </div>
    </tg-entity-master>`;

/**
 * Stands for the template of tokens that have none and can be granted, i.e., those written for a specific purpose.
 * Module tokens have no template either, but they only group other tokens.
 */
const SPECIAL_TEMPLATE = {
    name: "SPECIAL",
    label: "Special",
    desc: "Tokens for a specific purpose, which are none of the standard kinds."
};

class SecurityMatrixEntity extends EntityStub {

    constructor(securityTokenEntity, userRoles, tokenRoleMap, columnList, afterCheckCallback, parent) {
        super(securityTokenEntity.get("key"));
        this.$columnListMap = {};
        columnList.forEach(column => {
            this.$columnListMap[column.property] = column;
        });
        this.$afterCheckCallback = afterCheckCallback;
        this.key = securityTokenEntity.get("title");
        this.desc = securityTokenEntity.get("desc");
        if (parent) {
            this.parent = parent;
        }
        this.children = [];
        if (securityTokenEntity.children && securityTokenEntity.children.length > 0) {
            this.children = securityTokenEntity.children.map(securityToken => new SecurityMatrixEntity(securityToken, userRoles, tokenRoleMap, columnList, afterCheckCallback, this));
        }
        this.$template = securityTokenEntity.get("template") || (this.hasChildren ? null : SPECIAL_TEMPLATE.name);
        this.roleIdMap = {};
        this.idRoleMap = {};

        Object.values(userRoles).forEach(role => {
            const roleKey = replaceWhitespacesWithUnderscore(role.get("key"));
            this.roleIdMap[roleKey] = role.get("id");
            this.idRoleMap[role.get("id")] = roleKey;
            this[roleKey] = false;
        });
        if (!this.hasChildren) {
            const availTokenList = tokenRoleMap[securityTokenEntity.get("key")];
            if (availTokenList) {
                availTokenList.forEach(roleId => {
                    this[this.idRoleMap[roleId]] = true;
                });
            }
        }
        //Initiate
        this._newAssociations = [];
        this._removedAssociations = [];
    }
    
    set(property, value) {
        if (!this.hasChildren) {
            const oldValue = this[property];
            super.set(property, value);
            if (oldValue !== value) {
                if (value) {
                    updateAssociations(this.roleIdMap[property], this._newAssociations, this._removedAssociations);
                } else {
                    updateAssociations(this.roleIdMap[property], this._removedAssociations, this._newAssociations);
                }
            }
            updateViewFor(this, property, value, this.getState(property));
        }
    }
    
    /**
     * Returns the state of the check box for `property`, which is either a role or `_token` for all roles.
     * The state reflects only what the check box affects: the tokens under a parent token that are shown, and the roles that are shown.
     *
     * - `CHECKED`, `UNCHECKED`: all or none of them are granted.
     * - `SEMICHECKED`: some of them are granted.
     * - `UNAVAILABLE`: there are none to grant, such as under a parent token that is shown while all tokens under it are filtered out.
     */
    getState(property) {
        if (this.hasChildren) {
            return calculateState(this.children.filter(child => child.__model().visible).map(child => child.getState(property)));
        }
        if (property === "_token") {
            return calculateState(Object.keys(this.roleIdMap).filter(roleKey => this._isPropertyVisible(roleKey)).map(roleKey => this.getState(roleKey)));
        }
        return this[property] ? "CHECKED" : "UNCHECKED";
    }

    getAssociationsToSave(objToSave) {
        if (this.hasChildren) {
            this.children.forEach(child => child.getAssociationsToSave(objToSave));
        } else {
            objToSave[this.get("id")] = this._newAssociations.slice();
        }
    }

    getAssociationsToRemove(objToSave) {
        if (this.hasChildren) {
            this.children.forEach(child => child.getAssociationsToRemove(objToSave));
        } else {
            objToSave[this.get("id")] = this._removedAssociations.slice();
        }
    }

    isChanged() {
        return (this.hasChildren && this.children.some(child => child.isChanged())) || this._isChanged();
    }

    reset() {
        const roleTouched = {};
        if (this.hasChildren) {
            this.children.forEach(child => {
                Object.assign(roleTouched, child.reset());
            });
            Object.keys(roleTouched).forEach(roleKey => {
                this._updatePropertyState(roleKey, true);
            });
        } else {
            this._newAssociations.slice().forEach(associationId => {
                this.set(this.idRoleMap[associationId], false);
                roleTouched[this.idRoleMap[associationId]] = true;
            });
            this._removedAssociations.slice().forEach(associationId => {
                this.set(this.idRoleMap[associationId], true);
                roleTouched[this.idRoleMap[associationId]] = true;
            });
        }
        if (Object.keys(roleTouched).length > 0) {
            this._updatePropertyState("_token", true);
        }
        return roleTouched;
    }

    clearCurrentState() {
        if (this.hasChildren) {
            this.children.forEach(child => child.clearCurrentState());
        } else {
            this._newAssociations = [];
            this._removedAssociations = [];
        }
    }
    
    get hasChildren() {
        return this.children && this.children.length > 0;
    }

    _isPropertyVisible(property) {
        const column = this.$columnListMap[property];
        return column ? column.visible : true;
    }

    _isChanged() {
        return this._newAssociations.length > 0 || this._removedAssociations.length > 0;
    }

    _check(property, value) {
        if (this.__model().visible && this._isPropertyVisible(property)) {
            this._checkWithoutParent(property, value);
            this._checkColumnParent(property, value);
            this.$afterCheckCallback();
        }
    }
    
     _checkColumnParent(property, value) {
        if (this.parent) {
            if (Object.keys(this.roleIdMap).includes(property)) {
                this.parent._updatePropertyState(property, value);
            } else {
                Object.keys(this.roleIdMap).forEach(roleKey => this.parent._updatePropertyState(roleKey, value));
            }
            this.parent._updatePropertyState("_token", value);
            this.parent._checkColumnParent(property, value);
        }
    }

    _checkWithoutParent(property, value) {
        if (this.hasChildren) {
            this.children.forEach(child => {
                if (child.__model().visible && this._isPropertyVisible(property)) {
                    child._checkWithoutParent(property, value);
                }
            });
            if (property === "_token") {
                Object.keys(this.roleIdMap).forEach(roleKey => {
                    if (this._isPropertyVisible(roleKey)) {
                        this._updatePropertyState(roleKey, value);
                    }
                });
                this._updatePropertyState("_token", value);
            } else {
                if (this._isPropertyVisible(property)) {
                    this._updatePropertyState(property, value);
                    this._updatePropertyState("_token", value);
                }
            }
        } else {
            if (property === "_token") {
                Object.keys(this.roleIdMap).forEach(roleKey => {
                    if (this._isPropertyVisible(roleKey)) {
                        this.set(roleKey, value);
                    }
                });
                this._updatePropertyState("_token", value);
            } else {
                if (this._isPropertyVisible(property)) {
                    this.set(property, value);
                    this._updatePropertyState("_token", value);
                }
            }
        }
    }
    
    /**
     * Updates the check boxes for `property` after the associations that they reflect have changed.
     *
     * @param {Boolean} value - whether the associations were granted or revoked.
     */
    _updatePropertyState(property, value) {
        const state = this.getState(property);
        // A semi-checked box continues the last action: the next click on it grants, or revokes, the rest.
        updateViewFor(this, property, state === "SEMICHECKED" ? !value : state === "CHECKED", state);
    }
};

const updateViewFor = function (entity, property, checked, state) {
    if (entity.__model().checkBoxes$ && entity.__model().checkBoxes$[property]) {
        entity.__model().checkBoxes$[property].forEach(checkbox => {
            checkbox._setState(checked, state);
        });
    }
}

const updateAssociations = function (value, newAssociations, removedAssociations) {
    const roleIndex = removedAssociations.indexOf(value);
    if (roleIndex >= 0) {
        removedAssociations.splice(roleIndex, 1);
    } else {
        newAssociations.push(value);
    }
}
const calculateState = function (states) {
    const availableStates = states.filter(state => state !== "UNAVAILABLE");
    if (availableStates.length === 0) {
        return "UNAVAILABLE";
    } else if (availableStates.every(state => state === "CHECKED")) {
        return "CHECKED";
    } else if (availableStates.every(state => state === "UNCHECKED")) {
        return "UNCHECKED";
    }
    return "SEMICHECKED";
};

/**
 * Returns the templates that `tokens` have, each with its label, description and the number of tokens, in the order of `templates`.
 * `SPECIAL_TEMPLATE` comes last.
 *
 * @param {Array} tokens - top level tokens.
 * @param {Object} templates - labels and descriptions by the names of templates.
 */
const summariseTemplates = function (tokens, templates) {
    const counts = {};
    const count = token => {
        counts[token.$template] = (counts[token.$template] || 0) + 1;
        token.children.forEach(count);
    };
    tokens.forEach(count);
    return Object.entries(templates).map(([name, { label, desc }]) => ({ name, label, desc }))
        .concat(SPECIAL_TEMPLATE)
        .filter(template => counts[template.name])
        .map(template => ({ ...template, count: counts[template.name] }));
};
const replaceWhitespacesWithUnderscore = function (str) {
    return str.replace(/\s+/gi, "_");
};

Polymer({
    _template: template,

    is: 'tg-security-matrix',

    behaviors: [IronResizableBehavior, TgEntityMasterBehavior],

    properties: {
        entityType: String,

        /**
         * The entity that comes from insertion point and holds the information for schduling.
         */
        entity: {
            type: Object,
            observer: "_entityChanged"
        },
        columns: Array,
        entities: Array,
        /**
         * Templates that the tokens have, see `summariseTemplates`.
         */
        _templates: {
            type: Array,
            value: () => []
        },
        /**
         * Names of templates to filter tokens by. Tokens of all templates are shown if it is empty.
         */
        _selectedTemplates: {
            type: Array,
            value: () => []
        },
        /**
         * Need for locking schduling component during insertion point activation or refreshing.
         */
        lock: {
            type: Boolean,
            value: false
        },
        check: Function,
        _resetSecurityMatrix: Function,
        _postResetSecurityMatrix: Function,
        _postResetSecurityMatrixError: Function,
        _saveSecurityMatrix: Function,
        _postSecurityMatrixSaved: Function
    },

    ready: function () {
        //Configuring the security matrix master
        this.entityType = "ua.com.fielden.platform.entity.SecurityMatrixSaveAction"
        this.check = function (entity, property, value) {
            entity._check(property, value);
        };
        this._resetSecurityMatrix = function () {
            this.entities && this.entities.forEach(entity => entity.reset());
            this.$.cancelButton.postAction();
            this._toggleButtonStates();
        }.bind(this);
        this._postResetSecurityMatrix = function () {};
        this._postResetSecurityMatrixError = function () {};
        this._saveSecurityMatrix = function () {
            if (this.entities) {
                const associationsToSave = {};
                const associationsToRemove = {};
                this.entities.forEach(entity => entity.getAssociationsToSave(associationsToSave));
                this.entities.forEach(entity => entity.getAssociationsToRemove(associationsToRemove));
                this._currBindingEntity['associationsToSave'] = associationsToSave;
                this._currBindingEntity['associationsToRemove'] = associationsToRemove;
            }
            this.save();
        }.bind(this);
        this.postSaved = function (savedOrNew, newBindingEntity) {
            // Reset the security matrix state if the save was successful.
            if (!savedOrNew.exceptionOccurred()) {
                this.entities && this.entities.forEach(entity => entity.clearCurrentState());
                this._toggleButtonStates();
            }
        }.bind(this);
        this._toggleButtonStates = function () {
            const changed = !!(this. entities && this.entities.some(entity => entity.isChanged()));
            this.$.saveButton.outerEnabled = changed;
            this.$.cancelButton.outerEnabled = changed;
        }.bind(this);
    },

    attached: function () {
        this.async(function () {
            if (!this._currBindingEntity) {
                this.retrieve();
            }
        });
    },
    
    canLeave: function () {
        if (this.entities && this.entities.some(entity => entity.isChanged())) {
            return Promise.reject({
                msg: "Please save or cancel changes."
            });
        }
        return Promise.resolve(true);
    },

    filterTokens: function (text) {
        if (this.entities) {
            this.$.securityMatrix.filterTokens(text);
        }
    },

    filterRoles: function (text) {
        if (this.columns) {
            this.$.securityMatrix.filterRoles(text);
        }
    },

    /**
     * Shows the tokens of the specified templates, or of all templates if none is specified.
     *
     * @param {Array} templates - names of templates.
     */
    filterTemplates: function (templates) {
        this._selectedTemplates = templates;
        if (this.entities) {
            this.$.securityMatrix.filterTemplates(templates);
        }
    },

    _showAllTemplates: function () {
        this.filterTemplates([]);
    },

    _toggleTemplate: function (event) {
        const name = event.model.item.name;
        this.filterTemplates(this._selectedTemplates.includes(name)
            ? this._selectedTemplates.filter(selected => selected !== name)
            : [...this._selectedTemplates, name]);
    },

    /**
     * Returns the value of `aria-pressed` for the toggle of `template`, or for toggle *All*, which has no template.
     */
    _isPressed: function (template, selectedTemplates) {
        return String(template ? selectedTemplates.includes(template.name) : selectedTemplates.length === 0);
    },

    _isNecessaryForConversion: function (propertyName) {
        return ['associationsToSave', 'associationsToRemove'].includes(propertyName);
    },

    _entityChanged: function (newBindingEntity) {
        const newEntity = newBindingEntity ? newBindingEntity['@@origin'] : null;
        if (newEntity && newEntity.calculated) {
            const columnList = [];
            columnList.push({
                slot: "hierarchy-column",
                property: "key",
                visible: true,
                type: "String",
                width: 200,
                minWidth: 200,
                growFactor: 1,
                columnTitle: "Security Tokens",
                columnDesc: "Security Tokens Hierarchy",
                vertical: false,
                check: this.check,
            });
            newEntity.get("userRoles").forEach(role => {
                columnList.push({
                    slot: "regular-column",
                    property: replaceWhitespacesWithUnderscore(role.get("key")),
                    visible: true,
                    type: "Boolean",
                    width: 30,
                    minWidth: 30,
                    growFactor: 0,
                    columnTitle: role.get("key"),
                    columnDesc: role.get("desc"),
                    vertical: true,
                    check: this.check,
                });
            });
            // Reset the filter state if reload button was pressed.
            this.filterRoles("");
            this.filterTokens("");
            this.filterTemplates([]);
            // Set new columns and entities.
            this.columns = columnList;
            this.entities = newEntity.get("tokens").map(token => new SecurityMatrixEntity(token, newEntity.get("userRoles"), newEntity.get("tokenRoleMap"), columnList.slice().splice(1), this._toggleButtonStates));
            this._templates = summariseTemplates(this.entities, newEntity.get("tokenTemplates"));
        }
        this._toggleButtonStates();
    },

    _masterDom: function () {
        return this.$.masterDom;
    },

    /**
     * The core-ajax component for entity retrieval.
     */
    _ajaxRetriever: function () {
        return this._masterDom()._ajaxRetriever();
    },

    /**
     * The core-ajax component for entity saving.
     */
    _ajaxSaver: function () {
        return this._masterDom()._ajaxSaver();
    },

    /**
     * The validator component.
     */
    _validator: function () {
        return this._masterDom()._validator();
    },

    /**
     * The component for entity serialisation.
     */
    _serialiser: function () {
        return this._masterDom()._serialiser();
    },

    /**
     * The reflector component.
     */
    _reflector: function () {
        return this._masterDom()._reflector();
    },

    /**
     * The toast component.
     */
    _toastGreeting: function () {
        return this._masterDom()._toastGreeting();
    }

});