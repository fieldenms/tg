import '/resources/polymer/@polymer/polymer/polymer-legacy.js';
import '/resources/polymer/@polymer/polymer/lib/elements/dom-repeat.js';
import '/resources/polymer/@polymer/paper-styles/color.js';

import '/resources/components/dsl-text/tg-dsl-text-input.js';

import { html } from '/resources/polymer/@polymer/polymer/polymer-element.js';
import { GestureEventListeners } from '/resources/polymer/@polymer/polymer/lib/mixins/gesture-event-listeners.js';
import { mixinBehaviors } from '/resources/polymer/@polymer/polymer/lib/legacy/class.js';

import { TgEditor, createEditorTemplate } from '/resources/editors/tg-editor.js';
import { TgResizableHeightBehavior, resizerStyles, resizerTemplate } from '/resources/components/tg-resizable-height-behavior.js';
import { DslTextRequests } from '/resources/components/dsl-text/tg-dsl-text-requests.js';
import { TgSerialiser } from '/resources/serialisation/tg-serialiser.js';
import { tearDownEvent, allDefined, escapeHtmlText } from '/resources/reflection/tg-polymer-utils.js';

const TEXT_KEY = '@@text';
const CARET_KEY = '@@caret';

/**
 * Replaces each space at the beginning and the end of `text` with `substitute`.
 */
const replaceOuterSpaces = (text, substitute) => text.replace(/^ +| +$/g, spaces => substitute.repeat(spaces.length));

const additionalTemplate = html`
    <style>
        :host {
            min-width: 0;
        }
        .input-container {
            position: relative;
        }
        #problems {
            max-height: 108px;
            overflow: auto;
            margin-top: 4px;
            font-size: 12px;
            line-height: 18px;
            color: var(--tg-dsl-text-problem-color, var(--google-red-500));
        }
        .problem {
            cursor: pointer;
            overflow-wrap: anywhere;
        }
        .problem[outdated] {
            /* The text below does not jump while the user is typing. */
            visibility: hidden;
        }
        .replacement {
            margin-left: 4px;
            padding: 0 6px;
            border-radius: 9px;
            background: var(--paper-grey-100);
            color: var(--paper-blue-700);
            font-family: 'Roboto Mono', Consolas, Menlo, monospace;
        }
        .replacement:hover {
            background: var(--paper-blue-50);
        }
        @media (pointer: coarse) {
            .problem {
                padding: 6px 0;
            }
            .replacement {
                padding: 6px;
            }
        }
    </style>
    ${resizerStyles}`;

// The list of problems is not focusable, even if it can be scrolled, as Tab moves to the next editor.
const customInputTemplate = html`
    <div class="input-container">
        <tg-dsl-text-input id="input"
            class="custom-input paper-input-input"
            value="{{_editingValue}}"
            disabled="[[_disabled]]"
            is-readonly="[[isReadonly]]"
            completer="[[_completer]]"
            trigger-characters="[[_triggerCharacters]]"
            label="[[propTitle]]"
            problems="{{_problems}}"
            height="[[_calcHeight(height, entityType, propertyName)]]"
            min-height="[[minHeight]]"
            on-typed="_onTyped"
            on-keydown="_onKeydown"
            on-focus="_onFocus"
            on-blur="_onBlur"
            selectable-elements-container>
        </tg-dsl-text-input>
        ${resizerTemplate}
    </div>
    <div id="problems" tabindex="-1" aria-live="polite" hidden$="[[!_problems.length]]" on-mousedown="_keepFocus">
        <template is="dom-repeat" items="[[_problems]]">
            <div class="problem" outdated$="[[item.outdated]]" on-mousedown="_goToProblem">
                <span>[[item.message]]</span>
                <span class="replacement" role="button" aria-label$="[[_replacementLabel(item)]]" hidden$="[[!_hasReplacement(item)]]" on-mousedown="_applyReplacement" tooltip-text="Apply the replacement, Alt+Enter">[[_replacementTitle(item)]]</span>
            </div>
        </template>
    </div>`;
const propertyActionTemplate = html`<slot id="actionSlot" name="property-action"></slot>`;

/**
 * An editor for text in a domain-specific language, with completion, marking of problems and colours.
 *
 * The language is supported on the server, by an implementation of `IDslSupport` that `asDslText` associates with the property.
 * If the support is not available, the editor remains usable as a plain text editor.
 * Problems do not prevent the user from committing the text, as validators of the property determine whether it is acceptable.
 * If they have refused the text, it is committed again as soon as the user has corrected it, without leaving the editor.
 */
export class TgDslTextEditor extends mixinBehaviors(TgResizableHeightBehavior, GestureEventListeners(TgEditor)) {

    static get template () {
        return createEditorTemplate(additionalTemplate, html``, customInputTemplate, html``, html``, propertyActionTemplate);
    }

    static get properties () {
        return {
            /**
             * The full class name of the entity type of the master, which identifies the language support together with `propertyName`.
             */
            entityType: {
                type: String
            },

            /**
             * The length of the longest text that is sent to the server.
             */
            maxSupportedLength: {
                type: Number
            },

            /**
             * The height of the text, such as `120px`, which can be changed by the user.
             * If it is missing, the height follows the text.
             */
            height: {
                type: String,
                value: ''
            },

            minHeight: {
                type: String,
                value: '25px'
            },

            autoResize: {
                type: Boolean,
                computed: '_isAutoResizable(height)'
            },

            /**
             * The function to be bound from the master to get the unsaved changes of the entity.
             */
            createModifiedPropertiesHolder: {
                type: Function
            },

            /**
             * The entity to be bound from the master if the entity being edited is new.
             */
            originallyProducedEntity: {
                type: Object
            },

            /**
             * Determines whether the property is not editable for the current entity.
             * Unlike `_disabled`, it does not depend on whether the master is busy.
             */
            isReadonly: {
                type: Boolean,
                computed: '_isReadonly(entity, propertyName)'
            },

            _problems: {
                type: Array
            },

            /**
             * The characters of the language after which completions are requested, which are received with every analysis.
             */
            _triggerCharacters: {
                type: String,
                value: ''
            },

            _completer: {
                type: Function,
                value: function () {
                    return (text, caret) => this._requests.complete(text, caret);
                }
            },

            /**
             * OVERRIDDEN FROM TgEditor: Enter starts a new line, as in other editors of text on several lines.
             */
            _onKeydown: {
                type: Function,
                value: function () {
                    return (event => {
                        if (event.keyCode === 13 && (event.ctrlKey || event.metaKey)) {
                            this.commitIfChanged();
                        }
                        this._handleCopy(event);
                    }).bind(this);
                }
            }
        };
    }

    constructor () {
        super();
        this._serialiser = new TgSerialiser();
        this._isCommittedWhileTyping = false;
        this._requests = new DslTextRequests({
            uri: operation => `/dsl/${encodeURIComponent(this.entityType)}/${encodeURIComponent(this.propertyName)}/${operation}`,
            body: (text, caret) => JSON.stringify(this._serialiser.serialise(this._createContextHolder(text, caret))),
            text: () => this._editingValue,
            isSupported: text => this.reflector().isEntity(this.entity) && text.length <= this.maxSupportedLength,
            onAnalysis: (text, analysis) => this._onAnalysis(text, analysis)
        });
    }

    connectedCallback () {
        super.connectedCallback();
        this._requests.analyse();
    }

    disconnectedCallback () {
        super.disconnectedCallback();
        this._requests.cancel();
    }

    convertToString (value) {
        return value === null ? '' : '' + value;
    }

    convertFromString (strValue) {
        return strValue === '' ? null : strValue;
    }

    get availableScanSeparators () {
        return ['\n', ' ', '\t'];
    }

    replaceText (text, start, end) {
        this.decoratedInput().replaceText(text, start || 0, end || this._editingValue.length);
    }

    insertText (text, where) {
        const offset = typeof where === 'undefined' ? this._editingValue.length : where;
        this.decoratedInput().replaceText(text, offset, offset);
    }

    _entityChanged (newValue, oldValue) {
        super._entityChanged(newValue, oldValue);
        if (this.reflector().isEntity(newValue)) {
            if (!this._isSameEntity(newValue, oldValue)) {
                this._isCommittedWhileTyping = false;
                this._requests.reset();
            }
            // The support may depend on other properties of the entity.
            this._requests.analyse();
        }
    }

    _isSameEntity (entity, otherEntity) {
        return this.reflector().isEntity(otherEntity) && entity.get('id') === otherEntity.get('id');
    }

    _editingValueChanged (newValue, oldValue) {
        super._editingValueChanged(newValue, oldValue);
        this._requests.analyse();
    }

    _onTyped () {
        this._requests.typed();
    }

    _onAnalysis (text, analysis) {
        if (analysis) {
            this._triggerCharacters = analysis.triggerCharacters;
        }
        this.decoratedInput().showAnalysis(text, analysis);
        if (this._hasError() && analysis && analysis.problems.length === 0) {
            this._validateCorrectedText();
        }
    }

    /**
     * Determines whether the message, if there is any, is an error rather than a warning or an informative message.
     */
    _hasError () {
        return !!this._error && !this.isInWarning() && !this.isWithInformative();
    }

    /**
     * Commits a text without problems while there is an error, which is about the text committed before.
     */
    _validateCorrectedText () {
        if (this.reflector().equalsEx(this._editingValue, this._commValue)) {
            // Messages are not updated if the result of validation arrives while the text is different.
            this._updateMessagesForEntity(this.entity);
        } else if (this._editingValue !== '' || !this._isRequired()) { // otherwise, the user is about to type another text
            this.commit();
            this._isCommittedWhileTyping = this.shadowRoot.activeElement === this.decoratedInput();
        }
    }

    /**
     * The binding entity does not have this information for a property with an error.
     */
    _isRequired () {
        return this.reflector().tg_getFullEntity(this.entity).prop(this.propertyName).isRequired();
    }

    commitIfChanged () {
        this._isCommittedWhileTyping = false;
        super.commitIfChanged();
    }

    get isTypingContinued () {
        return this._isCommittedWhileTyping;
    }

    /**
     * What was typed since a corrected text was committed should not be lost if the server changes that text, e.g., trims it.
     */
    _isEditingValueKept (newEntity, oldEntity) {
        return this._isCommittedWhileTyping && this._isSameEntity(newEntity, oldEntity) && !this.reflector().equalsEx(this._editingValue, this._commValue);
    }

    _onBlur (event) {
        this._outFocus(event);
        this._onChange(event);
    }

    /**
     * Returns the element inside the input that actually gets the focus.
     */
    _focusTarget (target) {
        return target.content;
    }

    _labelDownEventHandler (event) {
        if (this.shadowRoot.activeElement !== this.decoratedInput() && !this._disabled) {
            this.focusDecoratedInput();
        }
        tearDownEvent(event);
    }

    /**
     * Overridden to avoid displaying the value, which may contain unsafe HTML.
     */
    _formatTooltipText (value) {
        return '';
    }

    /**
     * Overridden to display the copied text rather than HTML, as text in a language often contains `<`.
     */
    _showCheckIconAndToast (text) {
        super._showCheckIconAndToast(escapeHtmlText(text));
    }

    _isReadonly (entity, propertyName) {
        return !allDefined(arguments)
            || !this.reflector().isEntity(entity)
            || this.reflector().isDotNotated(propertyName)
            || !entity['@' + propertyName + '_editable'];
    }

    _isAutoResizable (height) {
        return !height;
    }

    _calcHeight (height, entityType, propertyName) {
        return height && entityType && propertyName ? this._readHeight() || height : '';
    }

    /**
     * Creates the context for the server to restore the entity with its unsaved changes, as for autocompletion.
     * The text being edited is sent separately, as it has not been committed yet.
     */
    _createContextHolder (text, caret) {
        const modifHolder = this.createModifiedPropertiesHolder();
        const contextHolder = this.reflector().createContextHolder(
            'true', null, null,
            () => modifHolder, null, null,
            this.reflector()._validateOriginallyProducedEntity(this.originallyProducedEntity, modifHolder.id)
        );
        this.reflector().setCustomProperty(contextHolder, TEXT_KEY, text);
        if (caret !== undefined) {
            this.reflector().setCustomProperty(contextHolder, CARET_KEY, caret);
        }
        return contextHolder;
    }

    _hasReplacement ({ replacement }) {
        return replacement !== undefined;
    }

    /**
     * Spaces at the beginning and the end would not be visible, so they are displayed as `␣`.
     */
    _replacementTitle ({ replacement }) {
        return replacement ? replaceOuterSpaces(replacement, '␣') : 'remove';
    }

    /**
     * The title for screen readers, which may skip `␣`, so these spaces are named.
     */
    _replacementLabel ({ replacement }) {
        return replacement ? replaceOuterSpaces(replacement, ' space ').trim() : 'remove';
    }

    /**
     * Prevents the list of problems from taking the focus from the text, which would be committed then.
     */
    _keepFocus (event) {
        event.preventDefault();
    }

    _goToProblem ({ button, model }) {
        if (button === 0) {
            this.decoratedInput().goToProblem(model.item);
        }
    }

    _applyReplacement (event) {
        if (event.button === 0) {
            event.stopPropagation();
            event.preventDefault();
            this.decoratedInput().applyReplacement(event.model.item);
        }
    }

}

customElements.define('tg-dsl-text-editor', TgDslTextEditor);
