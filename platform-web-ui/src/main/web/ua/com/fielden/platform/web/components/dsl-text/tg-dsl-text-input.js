import '/resources/polymer/@polymer/paper-styles/color.js';

import { PolymerElement, html } from '/resources/polymer/@polymer/polymer/polymer-element.js';

import {
    Compartment, Decoration, EditorState, EditorView, Prec, StateEffect, StateField, WidgetType,
    acceptCompletion, autocompletion, closeCompletion, history, historyKeymap, keymap, moveCompletionSelection, standardKeymap, tooltips
} from '/resources/polymer/lib/codemirror-lib.js';

import { lineBreaksOf, textOf, toOffset, toPosition } from '/resources/components/dsl-text/tg-dsl-text-line-breaks.js';

/**
 * The delay, in milliseconds, from typing a character of a name, or one of `triggerCharacters`, to requesting completions.
 * If they are already displayed, the list is narrowed down immediately, and updated after this delay.
 */
const COMPLETION_DELAY = 150;

/**
 * Matches the beginning of a name before the caret, which may be dot-notated.
 */
const BEGINNING_OF_NAME = /[\p{L}_$][\p{L}\p{N}_$.]*$/u;

/**
 * Determines whether `text` ends with one of `triggerCharacters`, possibly followed by whitespace.
 * This does not apply to a quote that closes another one on the same line.
 */
const endsWithTrigger = (text, triggerCharacters) => [...triggerCharacters].includes(text.trimEnd().replace(/(["'`]).*?\1/g, ' ').slice(-1));

/**
 * Bindings of the standard keys for moving the caret, selecting and deleting.
 * Those of Ctrl with a letter on macOS are left to the browser.
 * It supports them too, but does not hide them from the shortcuts of a master.
 */
const STANDARD_KEYS = standardKeymap.filter(({ mac }) => !mac || !/^Ctrl-[a-z]$/.test(mac));

/**
 * The keys for choosing a completion in the list, with their commands of the code editor.
 */
const CHOOSING_KEYS = {
    ArrowDown: moveCompletionSelection(true),
    ArrowUp: moveCompletionSelection(false),
    PageDown: moveCompletionSelection(true, 'page'),
    PageUp: moveCompletionSelection(false, 'page')
};

/**
 * Without a selection, the code editor copies and cuts the whole line.
 * Handling these events instead makes them do nothing, as in other editors.
 */
const isNothingSelected = (event, view) => view.state.selection.main.empty;

const startsWithIgnoringCase = (text, part) => text.toLowerCase().startsWith(part.toLowerCase());
const includesIgnoringCase = (text, part) => text.toLowerCase().includes(part.toLowerCase());

/**
 * Returns `text` without the symbols after a name in it, e.g., `min` for `min(`.
 */
const nameIn = text => text.replace(/([\p{L}\p{N}_$])[^\p{L}\p{N}_$]+$/u, '$1');

/**
 * Determines how well a completion matches what is `typed` before the caret, from 0 for the best match, or returns -1 if it does not match.
 *
 * The name that is typed in full is the best match, preferably in the same case, as Enter applies the first completion.
 * It is compared with `replaced`, which includes what follows the caret.
 * Then come the completions whose text begins with what is typed, those whose text contains it, and those whose alias contains it.
 * The last part of a dot-notated name is matched separately, as what precedes it is already there.
 */
const rankOf = (typed, replaced, { text, alias = '' }) => {
    const path = typed.slice(0, typed.lastIndexOf('.') + 1);
    const name = typed.slice(path.length);
    const hasPath = startsWithIgnoringCase(text, path);
    return [
        nameIn(text) === replaced,
        nameIn(text).toLowerCase() === replaced.toLowerCase(),
        startsWithIgnoringCase(text, typed),
        includesIgnoringCase(text, typed) || hasPath && includesIgnoringCase(text.slice(path.length), name),
        includesIgnoringCase(alias, typed) || hasPath && includesIgnoringCase(alias, name)
    ].indexOf(true);
};

/**
 * Determines whether options of the list of completions are the same except for their functions.
 */
const isSameOption = (option, other) => JSON.stringify(option) === JSON.stringify(other);

const createElement = (tag, className, text) => {
    const element = document.createElement(tag);
    element.className = className;
    // The text may come from a user, so it should never be interpreted as HTML.
    element.textContent = text;
    return element;
};

/**
 * The name of the class for a kind of tokens, which determines its colour.
 */
const tokenClass = kind => `token-${kind.toLowerCase()}`;

/**
 * Marks a place where something is missing.
 */
class ProblemPlace extends WidgetType {

    eq () {
        return true;
    }

    toDOM () {
        return createElement('span', 'problem-place', '');
    }

}

const setAnalysis = StateEffect.define();

/**
 * The latest analysis, with ranges as positions in the document.
 *
 * A problem becomes outdated as soon as the offending text is edited.
 * An outdated problem is not marked, but it is kept until the next analysis.
 */
const analysisField = StateField.define({
    create: () => ({ tokens: Decoration.none, problems: [] }),
    update: (analysis, { changes, docChanged, effects }) => {
        const effect = effects.find(effect => effect.is(setAnalysis));
        if (effect) {
            return effect.value;
        }
        if (!docChanged) {
            return analysis;
        }
        return {
            tokens: analysis.tokens.map(changes),
            problems: analysis.problems.map(problem => ({
                ...problem,
                from: changes.mapPos(problem.from, 1),
                to: Math.max(changes.mapPos(problem.from, 1), changes.mapPos(problem.to, -1)),
                outdated: problem.outdated || !!changes.touchesRange(problem.from, problem.to)
            }))
        };
    },
    provide: field => [
        EditorView.decorations.from(field, ({ tokens }) => tokens),
        EditorView.decorations.from(field, ({ problems }) => Decoration.set(
            problems.filter(({ outdated }) => !outdated).map(({ from, to }) => from < to
                ? Decoration.mark({ class: 'problem' }).range(from, to)
                : Decoration.widget({ widget: new ProblemPlace(), side: 1 }).range(from)),
            true))
    ]
});

/**
 * An input for text in a domain-specific language, which is based on CodeMirror.
 *
 * It displays what it is given, and makes no requests.
 *
 * - Completions come from function `completer`, which is called while a name is typed, and with Ctrl+Space.
 *   Their descriptions are displayed on one line each, except for the selected completion, which is displayed with the whole description and the example.
 *   On touch screens, all descriptions are displayed as a whole.
 * - Colours and problems come from method `showAnalysis`.
 *   The problems are marked in the text, and are available as property `problems` to be listed elsewhere.
 *
 * Event `typed` is fired when the user changes the text, right before `value` changes.
 */
export class TgDslTextInput extends PolymerElement {

    static get template () {
        return html`
            <style>
                :host {
                    display: block;
                    cursor: text;
                    --token-number: var(--tg-dsl-text-number-color, var(--paper-blue-800));
                    --token-string: var(--tg-dsl-text-string-color, var(--paper-green-800));
                    --token-keyword: var(--tg-dsl-text-keyword-color, var(--paper-purple-800));
                    --token-name: var(--tg-dsl-text-name-color, var(--paper-teal-800));
                    --token-function: var(--tg-dsl-text-function-color, var(--paper-pink-800));
                    --token-operator: var(--tg-dsl-text-operator-color, var(--paper-grey-700));
                    --token-comment: var(--tg-dsl-text-comment-color, var(--paper-grey-600));
                    --problem: var(--tg-dsl-text-problem-color, var(--google-red-500));
                }

                #editor .cm-editor {
                    height: 100%;
                }
                #editor .cm-editor.cm-focused {
                    outline: none;
                }
                #editor .cm-scroller {
                    font-family: 'Roboto Mono', Consolas, Menlo, monospace;
                    font-size: 14px;
                    line-height: 20px;
                }
                #editor .cm-content {
                    /* The minimum height includes the padding. */
                    box-sizing: border-box;
                    min-height: var(--min-height);
                    /* The underline of a problem is drawn below its line, so the last line needs room for it. */
                    padding: 0 0 4px;
                    caret-color: var(--paper-input-container-input-color, black);
                }
                #editor.with-height .cm-content {
                    min-height: 100%;
                }
                #editor .cm-line {
                    padding: 0 2px 0 1px;
                }
                :host(.upper-case) #editor .cm-content {
                    text-transform: uppercase;
                }

                #editor .token-number { color: var(--token-number); }
                #editor .token-string { color: var(--token-string); }
                #editor .token-keyword { color: var(--token-keyword); }
                #editor .token-name { color: var(--token-name); }
                #editor .token-function { color: var(--token-function); }
                #editor .token-operator { color: var(--token-operator); }
                #editor .token-comment { color: var(--token-comment); font-style: italic; }

                #editor .problem {
                    -webkit-text-decoration: underline wavy var(--problem) 1px;
                    text-decoration: underline wavy var(--problem) 1px;
                    text-decoration-skip-ink: none;
                    text-underline-offset: 3px;
                }
                #editor .problem-place {
                    position: relative;
                }
                #editor .problem-place::after {
                    content: '';
                    position: absolute;
                    bottom: -2px;
                    left: -3px;
                    border: 4px solid transparent;
                    border-top: none;
                    border-bottom-color: var(--problem);
                }

                #editor .cm-tooltip {
                    border: none;
                    background: white;
                    color: var(--paper-grey-900);
                    box-shadow: rgba(0, 0, 0, 0.24) -2px 5px 12px 0px, rgba(0, 0, 0, 0.12) 0px 0px 12px 0px;
                }
                #editor .cm-tooltip-autocomplete > ul {
                    max-height: 280px;
                    min-width: min(400px, 95vw);
                    font-family: inherit;
                }
                #editor .cm-tooltip-autocomplete > ul > li {
                    display: flex;
                    flex-wrap: wrap;
                    align-items: center;
                    padding: 4px 8px;
                    line-height: 20px;
                    border-top: 1px solid #e3e3e3;
                }
                #editor .cm-tooltip-autocomplete > ul > li[aria-selected] {
                    background: var(--paper-blue-50);
                }
                #editor .cm-completionLabel {
                    flex: 1 1 0; /* a long label is truncated rather than moves the type and the kind to the next line */
                    overflow: hidden;
                    text-overflow: ellipsis;
                    font-weight: 500;
                }
                #editor .cm-completionDetail {
                    margin-left: 16px;
                    font-size: 12px;
                    font-style: normal;
                    color: var(--paper-grey-700);
                }
                #editor .completion-kind {
                    margin-left: 8px;
                    padding: 0 8px;
                    border-radius: 9px;
                    font-size: 10px;
                    line-height: 18px;
                    background: var(--paper-grey-100);
                    color: var(--paper-grey-700);
                }
                #editor .completion-description, #editor .completion-example {
                    /* These take a line of their own, but do not make the list wider. */
                    width: 0;
                    min-width: 100%;
                    font-size: 12px;
                    font-weight: 400;
                    line-height: 18px;
                    color: var(--paper-grey-700);
                    overflow-wrap: anywhere;
                }
                #editor .completion-description {
                    overflow: hidden;
                    text-overflow: ellipsis;
                }
                #editor li[aria-selected] .completion-description {
                    white-space: pre-line;
                }
                #editor .completion-example {
                    display: none;
                    margin-top: 4px;
                    white-space: pre-wrap;
                    font-family: 'Roboto Mono', Consolas, Menlo, monospace;
                }
                #editor li[aria-selected] .completion-example {
                    display: block;
                }

                @media (pointer: coarse) {
                    /* iOS zooms the page in when a smaller text gets the focus. */
                    #editor .cm-scroller {
                        font-size: 16px;
                        line-height: 24px;
                    }
                    #editor .cm-tooltip-autocomplete > ul > li {
                        padding: 10px 8px;
                    }
                    /* A touch inserts a completion, so it cannot be used to select one to read its description. */
                    #editor .completion-description {
                        white-space: pre-line;
                    }
                }
            </style>
            <div id="editor"></div>`;
    }

    static get properties () {
        return {
            value: {
                type: String,
                value: '',
                notify: true,
                observer: '_valueChanged'
            },

            /**
             * Determines whether the text cannot be edited at the moment, such as while the entity is being saved.
             */
            disabled: {
                type: Boolean,
                value: false,
                reflectToAttribute: true
            },

            /**
             * Determines whether the text is not editable for the current entity.
             * Problems are not displayed for such a text.
             */
            isReadonly: {
                type: Boolean,
                value: false,
                observer: '_isReadonlyChanged'
            },

            /**
             * A function that returns a promise of an array of completions for a text and the offset of the caret.
             * The completions are as in responses of `DslResource`.
             */
            completer: {
                type: Function
            },

            /**
             * The name of the input for assistive technologies.
             */
            label: {
                type: String,
                value: '',
                observer: '_labelChanged'
            },

            /**
             * The characters after which completions are requested, such as opening brackets and quotes, and separators.
             */
            triggerCharacters: {
                type: String,
                value: ''
            },

            /**
             * The height, such as `120px`.
             * If it is missing, the height follows the text.
             */
            height: {
                type: String,
                observer: '_heightChanged'
            },

            minHeight: {
                type: String,
                observer: '_minHeightChanged'
            },

            /**
             * The problems found by the latest analysis.
             * Each of them has a `message`, and may have a `replacement`.
             * It is `outdated` once the offending text has been edited.
             */
            problems: {
                type: Array,
                value: () => [],
                notify: true,
                readOnly: true
            }
        };
    }

    static get observers () {
        return ['_editabilityChanged(disabled, isReadonly)'];
    }

    constructor () {
        super();
        this._view = null;
        this._editability = new Compartment();
        this._labelling = new Compartment();
        // The state for which completions were requested last.
        this._requestedState = null;
        // The list that replaces the displayed one, while it is being replaced.
        this._updatedList = null;
        this._listTimer = null;
        this._chosenOption = null;
        // The option selected last with one of `CHOOSING_KEYS`, which can also be the first one, unlike `_chosenOption`.
        this._optionChosenWithKey = null;
    }

    connectedCallback () {
        super.connectedCallback();
        this._view = new EditorView({ parent: this.$.editor, root: this.shadowRoot, state: this._createState(this.value || '') });
        const content = this._view.contentDOM;
        content.addEventListener('keydown', this._keepKeyFromMaster.bind(this));
        // Masters treat the element that gets the focus as a native input, i.e., they skip it if it is `disabled`, and may `select` its text.
        content.disabled = !this._isEditable();
        content.select = this.select.bind(this);
    }

    disconnectedCallback () {
        super.disconnectedCallback();
        clearTimeout(this._listTimer);
        // The code editor listens to events of the window until it is destroyed.
        this._view.destroy();
        this._view = null;
        this._setProblems([]);
    }

    /**
     * The element that gets the focus.
     */
    get content () {
        return this._view.contentDOM;
    }

    focus () {
        this._view.focus();
    }

    select () {
        this._view.dispatch({ selection: { anchor: 0, head: this._view.state.doc.length } });
    }

    getHeight () {
        return `${this.$.editor.offsetHeight}px`;
    }

    get selectionStart () {
        return toOffset(this._view.state, this._view.state.selection.main.from);
    }

    get selectionEnd () {
        return toOffset(this._view.state, this._view.state.selection.main.to);
    }

    /**
     * Replaces the text from offset `start` to `end`, and moves the caret to the end of the replacement.
     */
    replaceText (text, start, end) {
        this._replace(toPosition(this._view.state, start), toPosition(this._view.state, end), text);
    }

    /**
     * Displays the colours and the problems of `text`, unless the text has changed in the meantime.
     *
     * @param {String} text
     * @param {Object} analysis - as in responses of `DslResource`, or `null` to display the text without colours and problems.
     */
    showAnalysis (text, analysis) {
        if (this._view === null || text !== textOf(this._view.state)) {
            return;
        }
        const state = this._view.state;
        const { tokens, problems } = analysis || { tokens: [], problems: [] };
        const position = ({ start, end }) => ({ from: toPosition(state, start), to: toPosition(state, end) });
        this._view.dispatch({
            effects: setAnalysis.of({
                tokens: Decoration.set(
                    tokens.map(token => ({ ...position(token), kind: token.kind }))
                        .filter(({ from, to }) => from < to)
                        .map(({ from, to, kind }) => Decoration.mark({ class: tokenClass(kind) }).range(from, to)),
                    true),
                problems: this.isReadonly ? [] : problems.map(problem => ({ ...problem, ...position(problem), outdated: false }))
            })
        });
    }

    /**
     * Applies the replacement for `problem`, which is one of `problems`.
     * If it is not specified, the problem at the caret is preferred, and otherwise the first one with a replacement is taken.
     * It returns `false` if there is nothing to apply.
     */
    applyReplacement (problem) {
        if (!this._isEditable()) {
            return false;
        }
        const canBeReplaced = ({ outdated, replacement }) => !outdated && replacement !== undefined;
        const candidates = (problem ? [problem] : this.problems).filter(canBeReplaced);
        const caret = this._view.state.selection.main.head;
        const { from, to, replacement } = candidates.find(({ from, to }) => from <= caret && caret <= to) || candidates[0] || {};
        if (replacement === undefined) {
            return false;
        }
        this._replace(from, to, replacement);
        // The text is committed when it loses the focus.
        this._view.focus();
        return true;
    }

    /**
     * Moves the caret to `problem`, which is one of `problems`.
     */
    goToProblem ({ from }) {
        this._view.dispatch({ selection: { anchor: from }, scrollIntoView: true });
        this._view.focus();
    }

    _replace (from, to, text) {
        const insert = this._view.state.toText(text);
        this._view.dispatch({
            changes: { from, to, insert },
            selection: { anchor: from + insert.length },
            scrollIntoView: true,
            userEvent: 'input.complete'
        });
    }

    _createState (text) {
        return EditorState.create({
            doc: text,
            extensions: [
                lineBreaksOf(text),
                analysisField,
                history(),
                // These bindings precede those of the list of completions, so that Enter is handled here first.
                Prec.highest(keymap.of([
                    // This Escape closes only the list of completions, and does not reach the dialog.
                    { key: 'Escape', run: closeCompletion, stopPropagation: true },
                    { key: 'Alt-Enter', run: () => this.applyReplacement() },
                    { key: 'Enter', run: () => this._acceptCompletion() },
                    ...Object.entries(CHOOSING_KEYS).map(([key, command]) => ({ key, run: () => this._chooseCompletion(command) }))
                ])),
                autocompletion({
                    override: [this._complete.bind(this)],
                    activateOnTypingDelay: COMPLETION_DELAY,
                    icons: false,
                    optionClass: ({ colouredAs }) => tokenClass(colouredAs),
                    addToOptions: [
                        { position: 90, render: option => Object.assign(createElement('span', 'completion-kind', option.kind), { option }) },
                        { position: 100, render: ({ description }) => description ? createElement('div', 'completion-description', description) : null },
                        { position: 110, render: ({ example }) => example ? createElement('div', 'completion-example', example) : null }
                    ]
                }),
                tooltips({ position: 'fixed' }),
                keymap.of([...STANDARD_KEYS, ...historyKeymap]),
                EditorView.domEventHandlers({ copy: isNothingSelected, cut: isNothingSelected }),
                EditorView.lineWrapping,
                this._editability.of(this._editabilityExtension()),
                this._labelling.of(this._labelExtension()),
                EditorView.updateListener.of(this._updated.bind(this))
            ]
        });
    }

    _updated ({ docChanged, state, startState }) {
        const { problems } = state.field(analysisField);
        if (problems !== startState.field(analysisField).problems) {
            this._setProblems(problems);
        }
        if (docChanged) {
            this.dispatchEvent(new CustomEvent('typed'));
            this.value = textOf(state);
        }
        this._updateListLater();
    }

    _valueChanged (value) {
        if (this._view !== null && value !== textOf(this._view.state)) {
            this._reset(value);
        }
    }

    /**
     * Starts editing `value` afresh.
     * The caret stays where it is if the user is editing the text.
     */
    _reset (value) {
        const caret = this._view.hasFocus ? this._view.state.selection.main.head : 0;
        const state = this._createState(value || '');
        this._view.setState(state.update({ selection: { anchor: Math.min(caret, state.doc.length) } }).state);
        this._setProblems([]);
    }

    _isEditable () {
        return !this.disabled && !this.isReadonly;
    }

    _editabilityExtension () {
        const editable = this._isEditable();
        return [EditorState.readOnly.of(!editable), EditorView.editable.of(editable)];
    }

    _editabilityChanged () {
        if (this._view !== null) {
            this._view.dispatch({ effects: this._editability.reconfigure(this._editabilityExtension()) });
            this._view.contentDOM.disabled = !this._isEditable();
        }
    }

    _isReadonlyChanged (isReadonly) {
        if (this._view !== null && isReadonly) {
            this._view.dispatch({ effects: setAnalysis.of({ ...this._view.state.field(analysisField), problems: [] }) });
        }
    }

    _labelExtension () {
        return EditorView.contentAttributes.of({ 'aria-label': this.label || '' });
    }

    _labelChanged () {
        if (this._view !== null) {
            this._view.dispatch({ effects: this._labelling.reconfigure(this._labelExtension()) });
        }
    }

    _heightChanged (height) {
        this.$.editor.style.height = height || '';
        this.$.editor.classList.toggle('with-height', !!height);
    }

    _minHeightChanged (minHeight) {
        this.$.editor.style.setProperty('--min-height', minHeight || '0');
    }

    /**
     * Keeps the keys that have a meaning in the text from the shortcuts of a master and its dialog.
     */
    _keepKeyFromMaster (event) {
        const withCtrlOrMeta = event.ctrlKey || event.metaKey;
        if (withCtrlOrMeta && event.key.toLowerCase() === 'x' && !this._view.state.selection.main.empty) {
            event.stopPropagation(); // cuts the selected text rather than cancels the changes in the master
        } else if (event.ctrlKey && event.key.startsWith('Arrow')) {
            event.skipNavigation = true; // moves the caret rather than opens another entity in the dialog
        }
    }

    async _complete (context) {
        // The code editor may ask for completions after it was destroyed, as it does so with a delay.
        if (this._view === null || context.state.readOnly || !this.completer) {
            return null;
        }
        if (!context.explicit && !context.matchBefore(BEGINNING_OF_NAME) && !this._isAfterTrigger(context.state)) {
            return null;
        }
        // The code editor asks again if the text has changed in the meantime, but only if there is a list, even if it is empty.
        return this._createList(context.state, await this._requestCompletions(context.state) || []);
    }

    _requestCompletions (state) {
        this._requestedState = state;
        return this.completer(textOf(state), toOffset(state, state.selection.main.head));
    }

    /**
     * Converts `completions` for `state` to a list for the code editor.
     */
    _createList (state, completions) {
        const caret = state.selection.main.head;
        const from = Math.min(caret, ...completions.map(({ start }) => toPosition(state, start)));
        return {
            from,
            options: completions.map(({ start, end, text, label, kind, colouredAs, type, description, example, alias }) => {
                // While the user is typing, the replaced range keeps its distances from the beginning of the list and from the caret.
                const before = toPosition(state, start) - from;
                const after = toPosition(state, end) - caret;
                const apply = (view, option, listFrom) => this._insertCompletion(listFrom + before, view.state.selection.main.head + after, text);
                return { text, alias, before, after, label, kind, colouredAs, detail: type, description, example, apply };
            }),
            filter: false,
            update: this._narrowList.bind(this)
        };
    }

    /**
     * Selects another option of the list with `command`, and remembers it as the one that the user has chosen.
     */
    _chooseCompletion (command) {
        const isHandled = command(this._view);
        this._optionChosenWithKey = this._selectedOption();
        return isHandled;
    }

    /**
     * Applies the selected completion, which closes the list.
     * If this has changed neither the text nor the caret, it returns `false`, so that Enter starts a new line, unless the user has chosen the completion.
     */
    _acceptCompletion () {
        const isChosen = this._selectedOption() === this._optionChosenWithKey;
        const { doc, selection } = this._view.state;
        const isAccepted = acceptCompletion(this._view);
        return isAccepted && (isChosen || !doc.eq(this._view.state.doc) || !selection.eq(this._view.state.selection));
    }

    /**
     * Replaces the text between the positions with that of a completion.
     * If it is already there, only the caret is moved, so that there is nothing to undo.
     * If it ends with one of `triggerCharacters`, completions are requested again, to offer what can follow.
     */
    _insertCompletion (from, to, text) {
        const { state } = this._view;
        if (state.doc.slice(from, to).eq(state.toText(text))) {
            this._view.dispatch({ selection: { anchor: to }, scrollIntoView: true });
        } else {
            this._replace(from, to, text);
        }
        if (this._isAfterTrigger(this._view.state)) {
            // This makes the code editor call `_complete` as if a character was typed.
            this._view.dispatch({ userEvent: 'input.type' });
        }
    }

    _isAfterTrigger (state) {
        return endsWithTrigger(state.sliceDoc(0, state.selection.main.head), this.triggerCharacters);
    }

    /**
     * Narrows `list` down to the options that match the typed text, so that the keys for the list have an effect before the next response.
     * How completions are matched and ordered depends on the language, so the list is updated afterwards.
     */
    _narrowList (list, from, to, context) {
        if (this._updatedList !== null) {
            // An option can stay selected only if it is the same object.
            const options = this._updatedList.options.map(option => list.options.find(current => isSameOption(current, option)) || option);
            return { ...this._updatedList, options: this._keepChosen(options, list.options) };
        }
        if (!context.matchBefore(BEGINNING_OF_NAME)) {
            return null;
        }
        const { state, pos } = context;
        const options = list.options
            .map(option => {
                const start = from + option.before;
                return { option, rank: rankOf(state.sliceDoc(start, pos), state.sliceDoc(start, pos + option.after), option) };
            })
            .filter(({ rank }) => rank >= 0)
            .sort((one, other) => one.rank - other.rank)
            .map(({ option }) => option);
        return options.length > 0 ? { ...list, from, options: this._keepChosen(options, list.options) } : null;
    }

    /**
     * Returns `options`, which replace `currentOptions`, in the order that keeps the option chosen by the user selected.
     *
     * The first option is selected by default, so another one is selected only if the user has chosen it.
     * The code editor keeps it selected, but only until it becomes the first one, so it stays the first one from then on.
     */
    _keepChosen (options, currentOptions) {
        const selected = this._selectedOption();
        if (selected !== this._chosenOption) {
            this._chosenOption = selected !== currentOptions[0] ? selected : null;
        }
        return this._chosenOption === currentOptions[0] && options.includes(this._chosenOption)
            ? [this._chosenOption, ...options.filter(option => option !== this._chosenOption)]
            : options;
    }

    _selectedOption () {
        const kind = this.$.editor.querySelector('.cm-tooltip-autocomplete li[aria-selected] .completion-kind');
        return kind && kind.option;
    }

    _updateListLater () {
        clearTimeout(this._listTimer);
        if (this._isListOutdated()) {
            this._listTimer = setTimeout(() => this._updateList(), COMPLETION_DELAY);
        }
    }

    async _updateList () {
        const state = this._view.state;
        const completions = await this._requestCompletions(state);
        // If there is no response, the list remains as it is.
        if (completions && this._view !== null && this._isListOpen() && this._isCurrent(state)) {
            this._updatedList = this._createList(state, completions);
            // This makes the code editor call `_narrowList` as if a character was typed.
            this._view.dispatch({ userEvent: 'input.type' });
            this._updatedList = null;
        }
    }

    _isListOutdated () {
        return this._view !== null && this._isListOpen() && !this._isCurrent(this._requestedState);
    }

    /**
     * Determines whether there is a list, unless the code editor has disabled it while it asks for another one.
     */
    _isListOpen () {
        return this.$.editor.querySelector('.cm-tooltip-autocomplete:not(.cm-tooltip-autocomplete-disabled)') !== null;
    }

    /**
     * Determines whether `state` has the current text.
     * The code editor closes the list if the caret is moved.
     */
    _isCurrent ({ doc }) {
        return doc.eq(this._view.state.doc);
    }

}

customElements.define('tg-dsl-text-input', TgDslTextInput);
