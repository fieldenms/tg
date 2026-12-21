import '/resources/polymer/@polymer/polymer/polymer-legacy.js';

import '/resources/polymer/@polymer/iron-flex-layout/iron-flex-layout.js';
import '/resources/polymer/@polymer/paper-styles/color.js';

import '/resources/components/tg-tree-table.js';
import '/resources/egi/tg-property-column.js';
import '/resources/components/security-tree-table/tg-security-checkbox.js';

import { SEARCH_MATCH_BACKGROUND, filterRegExp, splitByMatches } from '/resources/editors/tg-highlighter.js';

import {Polymer} from '/resources/polymer/@polymer/polymer/lib/legacy/polymer-fn.js';
import {html} from '/resources/polymer/@polymer/polymer/lib/utils/html-tag.js';

const template = html`
    <style>
        /* Container styles*/
        :host {
            margin: 10px;
            min-height: 0;
            background-color: white;
            border-radius: 2px;
            @apply --layout-vertical;
            @apply --layout-relative;
        }
        tg-tree-table {
            min-height: 0;
            @apply --layout-flex;
        }
    </style>
    <tg-tree-table id="tokenTree" model="[[entities]]" display-bottom-shadow on-tg-tree-table-column-change="_updateColumnsDimensions">
        <template is="dom-repeat" items="[[__columns]]">
            <tg-property-column slot$="[[item.slot]]" property="[[item.property]]" type="[[item.type]]" visible="[[item.visible]]" vertical="[[item.vertical]]" width="[[item.width]]" min-width="[[item.minWidth]]" grow-factor="[[item.growFactor]]" column-title="[[item.columnTitle]]" column-desc="[[item.columnDesc]]" element-provider="[[_buildTreeElement]]" check="[[item.check]]"></tg-property-column>
        </template>
    </tg-tree-table>`;

/**
 * Returns the number of tokens shown under `token` at all levels, without those that only group other tokens.
 * These are the tokens that the check boxes of `token` affect.
 */
const countShownTokens = function (token) {
    return token.children.filter(child => child.__model().visible)
        .reduce((count, child) => count + (child.hasChildren ? countShownTokens(child) : 1), 0);
};

Polymer({
    _template: template,

    is: 'tg-security-tree-table',

    properties: {
        entities: {
            type: Array
        },
        columns: {
            type: Array,
            observer: "_columnsChanged"
        },
        //Filtered columns those are visible.
        __columns: Array,
        /**
         * The regular expression that matches the titles of tokens to show, or `null` to match all of them.
         */
        _tokenRegExp: {
            type: Object,
            value: null
        },
        /**
         * The names of templates whose tokens to show. Tokens of all templates are shown if it is empty.
         */
        _templates: {
            type: Array,
            value: () => []
        }
    },

    ready: function () {
        this._buildTreeElement = this._buildTreeElement.bind(this);
    },

    /**
     * invokes resize event listener on asynch.
     */
    _updateTableSizeAsync: function () {
        this.async(function () {
            this._resizeEventListener();
        }.bind(this), 1);
    },

    //////////////////////////Security token filtering related functions//////////////////////////////
    /**
     * Shows the tokens with the titles that match `text` (refer `filterRegExp` for its syntax), and the tokens under them.
     */
    filterTokens: function (text) {
        this._tokenRegExp = filterRegExp(text);
        this._filterTree();
    },

    /**
     * Shows the tokens of `templates`, or of all templates if none is specified.
     * The filter by title applies in addition.
     *
     * @param {Array} templates - names of templates.
     */
    filterTemplates: function (templates) {
        this._templates = templates;
        this._filterTree();
    },

    _filterTree: function () {
        this.$.tokenTree.filterBy(this._tokenRegExp, token => this._templates.length === 0 || this._templates.includes(token.$template));
        this._refreshRows(this.entities);
    },

    /**
     * Updates the check boxes and the titles that were rendered before the filters changed, as both depend on what is shown.
     */
    _refreshRows: function (entities) {
        entities.forEach(entity => {
            const treeItem = entity.__model();
            Object.values(treeItem.checkBoxes$ || {}).flat().forEach(checkBox => checkBox.refresh());
            (treeItem.titles$ || []).forEach(title => this._renderTitle(title, entity));
            this._refreshRows(entity.children);
        });
    },

    //////////////////////////User role filtering related functions//////////////////////////////
    /**
     * Shows the roles with the titles that match `text` (refer `filterRegExp` for its syntax).
     */
    filterRoles: function (text) {
        if (this.columns) {
            const regExp = filterRegExp(text);
            this.columns.filter(column => column.slot === "regular-column").forEach(column => {
                column.visible = !regExp || column.columnTitle.search(regExp) >= 0;
            });
            this._columnsChanged(this.columns);
            this._refreshRows(this.entities || []);
            this.$.tokenTree._updateTableSizeAsync();
        }
    },

    ////////////////////////////Observers/////////////////////////////////////
    _columnsChanged: function (newValue, oldValue) {
        if (oldValue) {
            newValue.forEach(newColumn => {
                const oldColumn = oldValue.find(column => column.property === newColumn.property);
                if (oldColumn) {
                    newColumn.width = oldColumn.width;
                    newColumn.growFactor = oldColumn.growFactor;
                }
            });
        }
        this.__columns = newValue.filter(column => column.visible);
    },

    ///////////////////////////Event listeners////////////////////////////////
    _updateColumnsDimensions: function (e) {
        const columnSizes = e.detail;
        Object.keys(columnSizes).forEach(key => {
            const value = columnSizes[key];
            const column = this.columns.find(column => column.property === key);
            if (column) {
                if (typeof value.growFactor !== 'undefined'){
                    column.growFactor = value.growFactor;
                }
                if (typeof value.width !== 'undefined'){
                    column.growFactor = value.width;
                }
            }
        });
    },

    ////////////////////////////Content builders//////////////////////////////
    _buildTreeElement: function (parent, entity, column) {
        if (column.isHierarchyColumn) {
            this._buildHierarchyColumnElements(parent, entity, column);
        } else {
            this._buildSecurityColumnElements(parent, entity, column);
        }
    },

    _buildHierarchyColumnElements: function (parent, entity, column) {
        const checkbox = this._getCheckobx(entity, column, "_token");
        checkbox.style.marginLeft = "4px";
        parent.appendChild(checkbox);
        parent.appendChild(this._getTitle(entity));
    },

    /**
     * Returns an element with the title of a token that is not a part of any row, creating it if needed.
     *
     * All such elements are kept in `titles$`, as several rows can have the same token at once.
     * The list hides the rows that it does not need, but they keep their content.
     * If a hidden row is needed again for the same token, it is shown without being rendered anew, so its title must be up to date.
     */
    _getTitle: function (entity) {
        if (!entity.titles$) {
            entity.titles$ = [];
        }
        let title = entity.titles$.find(title => title.parentElement === null);
        if (!title) {
            title = document.createElement("span");
            title.classList.add("truncate");
            // The tree makes the whole title of a matched token bold, but only its matched parts need to be.
            title.style.fontWeight = "normal";
            this._renderTitle(title, entity.entity);
            entity.titles$.push(title);
        }
        return title;
    },

    /**
     * Displays the title of `token` in `element`, with the parts matched by the token filter highlighted as in other searches.
     * While tokens are filtered by title or template, the title is followed by the number of tokens shown under `token`, if there are any.
     */
    _renderTitle: function (element, token) {
        const title = document.createElement("span");
        title.className = "token-title";
        title.append(...splitByMatches(token.key, this._tokenRegExp).map(({ part, matched }) => {
            const partElement = document.createElement("span");
            partElement.textContent = part;
            if (matched) {
                // The element is in the shadow root of the tree table, hence the style of its own.
                partElement.className = "matched";
                partElement.style.backgroundColor = SEARCH_MATCH_BACKGROUND;
            }
            return partElement;
        }));
        element.replaceChildren(title);
        const tokenCount = this._isFiltered() ? countShownTokens(token) : 0;
        if (tokenCount > 0) {
            const count = document.createElement("span");
            count.className = "token-count";
            count.style.cssText = "margin-left: 6px; font-size: 12px; color: var(--paper-grey-600);";
            count.textContent = tokenCount;
            element.append(count);
        }
    },

    /**
     * Determines whether tokens are filtered by title or template.
     */
    _isFiltered: function () {
        return this._tokenRegExp !== null || this._templates.length > 0;
    },

    _getCheckobx: function (entity, column, propName) {
        if (!entity.checkBoxes$) {
            entity.checkBoxes$ = {};
        }
        if (!entity.checkBoxes$[propName]) {
            entity.checkBoxes$[propName] = [];
        }
        let freeCheckbox = entity.checkBoxes$[propName].find(checkbox => checkbox.parentElement === null);
        if (!freeCheckbox) {
            freeCheckbox = this._createCheckbox(entity, column);
            entity.checkBoxes$[propName].push(freeCheckbox);
        }
        return freeCheckbox;
    },

    _createCheckbox: function (entity, column) {
        const checkbox = document.createElement('tg-security-checkbox');
        checkbox.entity = entity;
        checkbox.column = column;
        return checkbox;
    },

    _buildSecurityColumnElements: function (parent, entity, column) {
        parent.appendChild(this._getCheckobx(entity, column, column.property));
    }
});
