import '/resources/polymer/@polymer/polymer/polymer-legacy.js';
import '/resources/polymer/@polymer/iron-icon/iron-icon.js';
import '/resources/images/tg-icons.js';

import { addListener } from '/resources/polymer/@polymer/polymer/lib/utils/gestures.js';
import { TgDoubleTapHandlerBehavior } from '/resources/components/tg-double-tap-handler-behavior.js';
import { TgElementSelectorBehavior, queryElements } from '/resources/components/tg-element-selector-behavior.js';
import {
    deepestActiveElement,
    isInHierarchy,
    isInFlattenedHierarchy,
    tearDownEvent,
    localStorageKey,
    getRelativePos,
    getFlattenedParentAnd,
    isInert,
    FOCUSABLE_ELEMENTS_SELECTOR,
    setHtmlOrText
} from '/resources/reflection/tg-polymer-utils.js';
import { TgReflector } from '/app/tg-reflector.js';

/**
 * The key events, such as Esc, that have cancelled an overlay.
 * Such overlays are dropdowns, the result lists of autocompleters and toasts, for example.
 * Polymer cancels the topmost overlay on Esc while the document captures the key, before the key reaches a master component.
 * The cancellation is captured in turn, before any handler of the overlay can stop it.
 */
const overlayCancellingKeyEvents = new WeakSet();
document.addEventListener('iron-overlay-canceled', event => {
    if (event.detail instanceof KeyboardEvent) {
        overlayCancellingKeyEvents.add(event.detail);
    }
}, true);

/**
 * The message of the blocking pane while the master entity is new, as for sections of a compound master.
 */
export const MSG_BLOCKED_FOR_NEW_ENTITY = 'A new entity is being created. Please save or cancel your changes.';

/**
 * The message of the blocking pane while the master entity has changes that are not yet saved.
 * It is as for leaving a master with such changes.
 */
export const MSG_BLOCKED_FOR_UNSAVED_CHANGES = 'Please save or cancel changes.';

/**
 * The message of the pane while the content of the component has failed to load, if the content reports no details of the error.
 */
export const MSG_CONTENT_NOT_LOADED = 'The content could not be loaded.';

/**
 * Determines whether 'element' is in the content of a master component.
 * A centre embedded by 'tg-centre-component' and the masters of its views are in such content.
 * The element is in such content if any of its ancestors is a master component.
 * The ancestors are those in the flattened tree, from its parent element or the host of its shadow root on.
 * They include the hosts of shadow roots and the slots of slotted elements.
 * A master component is marked with attribute 'tg-master-component'.
 * Such centres and masters do not take the focus by themselves, as when they load or the component refreshes them.
 * So, they do not take it from the master of the component.
 * The master focuses its editors and components when it shows the entity, as described in 'TgEntityMasterBehavior'.
 */
export const isInMasterComponent = function (element) {
    return !!getFlattenedParentAnd(element.parentElement || element.getRootNode().host, current => current.hasAttribute('tg-master-component'));
};

/**
 * The styles of the spacing of the component, of the resizer, of the blocking pane, and of the title and the outline.
 * The title and the outline have these styles while the component is focused.
 * They are the first styles of the component, so that its own styles take precedence.
 * The host becomes a containing block for them only if the component does not position it.
 * The spacing is that of editors, which have it from `padding: 8px 0` of `paper-input-container`.
 * It is a margin, so that the resizer and the blocking pane cover the component exactly.
 * The resizer precedes the blocking pane, which covers it while the component is blocked.
 * While the focus is within the component, the title has the colour and the weight of the title of a focused editor.
 * The colour is `--paper-input-container-focus-color`, which `tg-editor` sets to `--paper-indigo-500`.
 * The weight is `font-weight: 700` of `tg-editor`.
 * The selector is more specific than that of a class.
 * So, the colour of the title in the styles of the component does not take precedence.
 * The element at which the component is focused as a whole has attribute `tg-component-focus`.
 * It has a focus ring of that colour, as the underline of a focused editor is.
 * The ring has the style and the width of the ring of the browser.
 * The ring is shown whenever the element is focused, as the underline of an editor is.
 * The browser would show its own ring only in some of these cases.
 * For example, the browser would show it when the element is focused from the keyboard but not by a click.
 */
const componentStyles = `
    :host {
        position: relative;
        margin: 8px 0;
    }
    .tg-component-resizer {
        position: absolute;
        right: 0;
        bottom: 0;
        z-index: 1;
        cursor: ns-resize;
        --iron-icon-fill-color: var(--paper-grey-600);
    }
    .tg-component-resizer[hidden] {
        display: none;
    }
    .tg-component-blocking-pane {
        position: absolute;
        top: 0;
        right: 0;
        bottom: 0;
        left: 0;
        z-index: 1;
        display: flex;
        align-items: center;
        justify-content: center;
        box-sizing: border-box;
        padding: 20px;
        text-align: center;
        font-size: 18px;
        color: var(--tg-component-blocking-pane-color, var(--paper-grey-400));
        background-color: var(--tg-component-blocking-pane-background-color, rgba(255, 255, 255, 0.85));
    }
    .tg-component-blocking-pane[hidden] {
        display: none;
    }
    :host(:focus-within) .tg-component-title {
        color: var(--paper-indigo-500);
        font-weight: 700;
    }
    [tg-component-focus]:focus,
    :host([tg-component-focus]:focus) {
        outline: auto 1px var(--paper-indigo-500);
        /* The focus ring is drawn outside the element, as Chrome otherwise draws part of it inside the element. */
        /* There, positioned content at its edges, such as a map or the views of an embedded centre, would cover it. */
        outline-offset: 1px;
    }
`;

/**
 * The contract of an application-provided web component in an entity master.
 * It is common to a component in place of an editor and to a component bound to the entity.
 * They are declared with `asComponent` and `addComponent` in the Entity Master DSL, respectively.
 *
 * The component is read-only and is bound to the fully-fledged entity of the master through `entity`.
 * It receives the title and description of its property, or those declared for it, if any.
 *
 * The property actions of the component are the children of its element in slot `property-action`, rendered by the master.
 * The component places them with `<slot name="property-action"></slot>` in its template.
 * This behaviour shows only the action at `propertyActionIndex`.
 * The master calculates the index for the entity, as it does for the property actions of editors.
 *
 * With `blockWhenUnsaved` set, the component is `blocked` if the entity is new or has changes that are not yet saved.
 * This applies only to an entity that is an instance of a persistent type.
 * Then, a pane covers the component with a message to save or cancel the changes.
 * The component is also made `inert`, so that neither the component nor its actions can be interacted with.
 * Changes that are not yet saved are those committed to the master and edits in progress.
 * They are indicated by `entityModified` and `entityEdited`, respectively.
 * `blockWhenUnsaved` may change at run time.
 *
 * The pane also covers the component while its content has failed to load, and the component is then inert too.
 * The pane then shows the error, unless the component is blocked, for which it shows the message to save or cancel the changes.
 * The content reports such an error with `tg-error-happened`, as a binder does when it shows an error in a toast.
 * An example is an embedded centre whose run is refused, such as for a user without the right to read its entities.
 * Only errors after a refresh are shown, until the content reports with `data-loaded-and-focused` that it has loaded.
 * An embedded centre reports it after each run, including a run whose error it has reported.
 * So, the error stays if the content reported it since its previous report of loading.
 * A report of loading without an error since the previous one removes the error, such as after a successful run.
 * The component stops both events of its content, other than those of its property actions.
 * So, neither the master nor a dialog or a section of a compound master that holds the master takes them as its own.
 *
 * The component has the vertical spacing of editors, a margin of `8px` above and below.
 * A component may change it in its own styles.
 * The component has no height of its own, so that it fills the height of its layout cell.
 * Its least height is `minHeight`.
 * A component may give `minHeight` a default value by declaring the property with that value.
 * With `height` declared, as a CSS length, the component is resizable, as a rich text editor with a declared height.
 * The user drags the resizer at its bottom right corner to change the height that the component keeps at least.
 * Until then, that height is the declared height.
 * The user double taps the resizer to restore the declared height.
 * So, in a flexible row of the master layout, the component grows with the master.
 * It also shrinks with the master down to the height set by the user.
 * In a row laid out to the heights of its content, the component has the height set by the user.
 * The height set by the user is never less than the visible height of the component.
 * So, every change is seen as it is made.
 * The resizer shrinks a component in a flexible row only until the component fits the row.
 * A smaller height can be set once the master is made smaller.
 * The height set by the user is remembered in the browser under the user, `entityType` and the element id.
 * It takes the place of the declared height.
 * The element id of a component bound to the entity is its position among such components.
 * So, a remembered height follows that position when such components are added, removed or reordered in the master.
 * It is never less than `minHeight`.
 * The component cannot be resized while it is blocked.
 *
 * The component receives the context of the master through `createContextHolder`.
 * `masterEntityContext()` provides the master entity, including its unsaved changes.
 * It is the context of what the component runs, such as `getMasterEntity` of an embedded centre.
 *
 * `entity` follows every change of the master entity, including each validation of a change made by the user.
 * This suits a component that only displays values of the entity.
 * A component that runs something for the master entity, such as an embedded centre, does so in `refresh()`.
 * The master asks for it by calling `requestRefresh()` whenever it retrieves the entity.
 * It retrieves the entity when it is opened or its changes are cancelled, for example.
 * The master asks for it whenever it saves the entity, too.
 * It also asks for it after each validation for which the refresh condition declared for the component holds.
 * That condition is declared with `refreshWhen` in the Entity Master DSL.
 * The master finds its components by attribute `tg-master-component`, which this behaviour sets, as an editor sets `tg-editor`.
 * A component in place of an editor without a declared condition is also refreshed whenever its property changes.
 * The property is `propertyName`, and `refreshOnPropertyChange` indicates such refreshes.
 * They take place whether the user or a definer changed the value, but not when other properties change.
 * The values are compared as values of properties are, such as entities by their keys.
 * A refresh asked for while the component is blocked takes place once it is unblocked.
 * Refreshes asked for at once, such as when a save also unblocks the component, take place once.
 * A component that is blocked while the entity is unsaved is blocked whenever the user has changed a persisted entity.
 * It is unblocked when the changes are saved or cancelled, which refreshes all components anyway.
 * So, the refreshes after validations and on changes of the property take effect for components that skip blocking.
 * They also take effect in masters of entity types that are not persistent.
 *
 * The component is focused as a whole, as a rich text editor is, at the element returned by `component()`.
 * That element is the component itself by default.
 * It may instead be an element of its shadow tree in which the component presents its content.
 * An example is the element of a map component that holds its toolbar and the map, below its title.
 * The component declares `tabindex` on that element, such as `tabindex="0"` in its template, or on itself.
 * So, the element can be focused, and a click on it focuses it.
 * The content of the component is within that element in the flattened tree.
 * In that tree, a slotted element is within the slot that it is assigned to.
 * For the component itself, the content is its shadow tree and its property actions.
 * For an element of its shadow tree, the content is the elements within it, including the elements slotted into it.
 * Examples are the toolbar and the controls of a map, with the property actions slotted into the toolbar.
 * The elements of an embedded centre are another example.
 * Tab and Shift+Tab move the focus among the editors of the master to that element and on from it.
 * They also move it to the focusable elements of the component outside its content, but not into its content.
 * Examples of such elements are the property actions in the caption of an embedded centre.
 * Enter moves the focus from that element to the first focusable element of its content.
 * There, Tab and Shift+Tab move the focus among the focusable elements of the content only.
 * They go round from the last to the first and from the first to the last.
 * Esc moves the focus back to that element.
 * An Esc that cancels an overlay does not move the focus back, whether the overlay consumes the Esc or not.
 * Examples are the result list of an autocompleter and the dropdown of a responsive toolbar.
 * The view switch of an embedded centre is another one.
 * A toast is such an overlay too, although it is not opened from the content.
 * So, the Esc closes only the overlay, and the next Esc moves the focus back.
 * When an element of the content has nothing more to focus, the focus goes round within the content in the same way as with Tab.
 * An example is a grid of an embedded centre, after its inline editing ends at its last row.
 * A click on an element of the content focuses it, as it does an element of a rich text editor.
 * The master moves the focus over the component, as described in `TgEntityMasterBehavior`.
 * So, it knows its first and last focusable elements also when a component comes first or last.
 * Tab moves on from the last of them as from the last editor, such as to the title bar of a dialog.
 * It does not move the focus out of the master.
 * When the master shows an entity, it focuses the component as a whole as it does an editor.
 * It focuses the component as the preferred input if the component represents the preferred property.
 * It focuses the component as the first input of a new entity if the component comes first.
 * It focuses the component as the input that the user focused last.
 * The component reports that input to the master as an editor does.
 * This focusing is described in `focusEnabledInputIfAny`.
 * A component is not focused as a whole if its element returned by `component()` cannot be focused.
 * An example is a component without `tabindex`.
 * Its focusable elements, including those of its content, take part in the focus traversal of the master.
 * They do so in their place among the editors.
 * The master skips the component and its elements while it is blocked, as they are inert.
 * The title of the component is the element with class `tg-component-title` in its template.
 * It looks as the title of a focused editor while the focus is within the component.
 * The focus is within the component at the element returned by `component()`, in its content or at a property action.
 * The element returned by `component()` has a focus ring of the colour of the underline of a focused editor.
 * It has the ring whenever it is focused: from the keyboard, by a click, or by the master as it shows the entity.
 * The centres and masters in the content of the component include an embedded centre and the masters of its views.
 * They do not take the focus by themselves, as when they load or the component refreshes them.
 * They take it only when the user acts on them.
 * So, they do not take the focus from the master, as `isInMasterComponent` describes.
 *
 * The component is a container of selectable elements, as an editor is.
 * So, the master finds its focusable elements, including those of its content.
 * So, the master also searches it for the actions of its shortcuts and for elements with the `canLeave` contract.
 * An embedded centre is such an element.
 *
 * The behaviour is used with `mixinBehaviors([...], PolymerElement)` for a class-based element.
 * It is used with `behaviors: [...]` for an element declared with `Polymer({...})`.
 */
const TgMasterComponentBehaviorImpl = {

    properties: {

        /**
         * The fully-fledged entity of the master, or `null` while the master is being reset.
         */
        entity: {
            type: Object,
            value: null
        },

        /**
         * The property that a component in place of an editor represents, which may be dot-notated.
         * It is empty for a component bound to the entity.
         */
        propertyName: {
            type: String,
            value: ''
        },

        /**
         * The declared title of the component, or otherwise the title of the property that it represents.
         * A component bound to the entity has a title only if it is declared.
         */
        propTitle: {
            type: String
        },

        /**
         * The declared description of the component, or otherwise the description of the property that it represents.
         * A component bound to the entity has a description only if it is declared.
         */
        propDesc: {
            type: String
        },

        /**
         * The index of the property action to show; no action is shown for an index out of range.
         */
        propertyActionIndex: {
            type: Number,
            value: -1,
            observer: '_propertyActionIndexChanged'
        },

        /**
         * The entity type of the master, which is rendered together with `height`.
         */
        entityType: {
            type: String
        },

        /**
         * The declared height of the component, as a CSS length, which makes the component resizable.
         * The component keeps at least this height until the user resizes it.
         */
        height: {
            type: String
        },

        /**
         * The least height of the component, as a CSS length, below which the user cannot resize it.
         * It has no observer of its own, so that a component can declare the property with its default value.
         * That declaration replaces this one.
         */
        minHeight: {
            type: String
        },

        /**
         * Indicates whether the component is resizable, which it is if `height` is declared.
         * The resizer is shown only for a resizable component.
         * This is the counterpart of `autoResize` of a rich text editor.
         * A rich text editor is not resizable while its height is the default `100%`.
         * The property is reflected to attribute `resizable` for the component to style itself.
         * For example, the component may style itself to keep its content clear of the resizer.
         */
        resizable: {
            type: Boolean,
            computed: '_isResizable(height)',
            observer: '_renderResizer',
            reflectToAttribute: true
        },

        /**
         * Indicates whether the component is refreshed whenever the value of its property changes.
         * A component in place of an editor is refreshed so without a declared refresh condition.
         */
        refreshOnPropertyChange: {
            type: Boolean,
            value: false
        },

        /**
         * Indicates whether the component is blocked while the entity is unsaved.
         */
        blockWhenUnsaved: {
            type: Boolean,
            value: false
        },

        /**
         * Indicates whether the master has changes that are committed but not yet saved.
         */
        entityModified: {
            type: Boolean,
            value: false
        },

        /**
         * Indicates whether the master has edits in progress.
         */
        entityEdited: {
            type: Boolean,
            value: false
        },

        /**
         * The function of the master that creates the contexts of its property and entity actions.
         * It takes `(requireSelectionCriteria, requireSelectedEntities, requireMasterEntity, actionKind, actionNumber)`.
         */
        createContextHolder: {
            type: Function
        },

        /**
         * Indicates whether the component is blocked.
         * It is reflected to attribute `blocked` for the component to style itself.
         */
        blocked: {
            type: Boolean,
            value: false,
            readOnly: true,
            notify: true,
            reflectToAttribute: true
        }
    },

    observers: [
        '_updateBlocking(blockWhenUnsaved, entity, entityModified, entityEdited)',
        '_refreshIfRequested(blocked)',
        '_propertyValueChanged(entity, propertyName, refreshOnPropertyChange, blocked)',
        '_updateHeight(height, minHeight, entityType)'
    ],

    created: function () {
        this._reflector = new TgReflector();
        // The content is loading from a refresh until it reports that it has loaded.
        this._contentLoading = false;
        // The content has reported an error since its previous report of loading, or since the refresh.
        this._contentFailedSinceLoaded = false;
        // The error of loading the content, in HTML, which the pane shows, or `null` without such an error.
        this._contentError = null;
    },

    ready: function () {
        this._ensureAttribute('tg-master-component', true);
        this.addEventListener('keydown', event => this._onMoveFocus(event));
        this.addEventListener('focusin', event => this._reportFocus(event.composedPath()[0]));
        this.addEventListener('focusout', event => this._reportFocus(event.relatedTarget));
        this.addEventListener('tg-error-happened', event => this._contentFailed(event));
        this.addEventListener('data-loaded-and-focused', event => this._contentLoaded(event));
        this.addEventListener('tg-last-item-focused', event => this._keepFocusInContent(event));
        this._propertyActions = [...this.querySelectorAll(':scope > [slot="property-action"]')];
        this._propertyActions.forEach((action, index) => this._setActionVisible(action, index === this.propertyActionIndex));

        if (this.shadowRoot) {
            const styles = document.createElement('style');
            styles.textContent = componentStyles;
            this.shadowRoot.prepend(styles);
            this._resizer = this._createResizer();
            this.shadowRoot.append(this._resizer);
            this._blockingPane = document.createElement('div');
            this._blockingPane.className = 'tg-component-blocking-pane';
            this.shadowRoot.append(this._blockingPane);
        }
        // Marks the element at which the component is focused as a whole for the styles of its outline.
        const component = this.component();
        if (component) {
            component.setAttribute('tg-component-focus', '');
        }
        this._renderBlocking();
        this._renderResizer();
    },

    /**
     * Returns the master entity, including its unsaved changes.
     * It is in the form in which the contexts of the master carry it, as for property and entity actions.
     */
    masterEntityContext: function () {
        return this.createContextHolder(null, null, 'true', null, null)['masterEntity'];
    },

    /**
     * Returns the element at which the component is focused as a whole, which is the component itself by default.
     * A component may present its content in an element of its shadow tree, such as a map.
     * Such a component overrides it to return that element, on which it declares `tabindex`.
     */
    component: function () {
        return this;
    },

    /**
     * Returns the element returned by `component()` if it can be focused, as one with `tabindex` `0` can.
     * So, the component is focused as a whole at that element.
     * Returns `null` otherwise.
     */
    _componentToFocus: function () {
        const component = this.component();
        return component && component.matches(FOCUSABLE_ELEMENTS_SELECTOR) ? component : null;
    },

    /**
     * Reports to the master the input that the user focused, as an editor does with `_updateManuallyFocusedInputWith`.
     * The master provides that function.
     * The input is the element at which the component is focused as a whole.
     * It is reported while the focus is at that element or in its content.
     * None is reported while the focus is elsewhere.
     * The focus is elsewhere at a property action outside that element or out of the component, for example.
     * So, the master focuses the component as a whole again, such as after a save.
     * This is as described in `TgEntityMasterBehavior`.
     * The component receives `focusin` and `focusout` as the focus enters or leaves it.
     * It also receives them as the focus moves between its shadow tree and its property actions.
     * It does not receive them as the focus moves within its shadow tree.
     */
    _reportFocus: function (focusedElement) {
        if (this._updateManuallyFocusedInputWith) {
            const component = this._componentToFocus();
            this._updateManuallyFocusedInputWith(component && focusedElement && isInFlattenedHierarchy(component, focusedElement) ? component : null);
        }
    },

    /**
     * Refreshes the component for the master entity, as the master asks; does nothing by default.
     * A component that runs something for the master entity, such as an embedded centre, implements it.
     */
    refresh: function () {
    },

    /**
     * Asks the component to refresh, as the master does whenever it retrieves or saves the entity.
     * The master also does so after each validation for which the refresh condition of the component holds.
     */
    requestRefresh: function () {
        this._refreshRequested = true;
        this._refreshIfRequested(this.blocked);
    },

    /**
     * Refreshes the component when the master has asked for a refresh that has not taken place yet.
     * It does not do so if the component is blocked, which defers the refresh until it is unblocked.
     * The refresh takes place at microtask timing, so that refreshes asked for at once take place once.
     */
    _refreshIfRequested: function (blocked) {
        if (this._refreshRequested && !blocked) {
            this._debounceRefresh();
        }
    },

    /**
     * Refreshes the component when the value of its property differs from the value for which it was last refreshed.
     * It does so only if the component is refreshed whenever the value changes.
     * It does not do so if the component is blocked, which defers the refresh until it is unblocked.
     * This is as for a refresh asked for by the master.
     */
    _propertyValueChanged: function (entity, propertyName, refreshOnPropertyChange, blocked) {
        if (refreshOnPropertyChange && propertyName && entity && !blocked && !this._reflector.equalsEx(entity.get(propertyName), this._refreshedValue)) {
            this._debounceRefresh();
        }
    },

    /**
     * Refreshes the component at microtask timing, so that refreshes asked for at once take place once.
     * It marks the request of the master as fulfilled and records the value of the property for which it is refreshed.
     * The component is not refreshed if by then it is blocked, or has no entity, as while the master is being reset.
     * The request of the master then stays pending.
     */
    _debounceRefresh: function () {
        this.debounce('tg-master-component-refresh', () => {
            if (this.entity && !this.blocked) {
                this._refreshRequested = false;
                this._refreshedValue = this.propertyName ? this.entity.get(this.propertyName) : undefined;
                this._contentLoading = true;
                this._contentFailedSinceLoaded = false;
                this.refresh();
            }
        });
    },

    /**
     * Blocks the component while `blockWhenUnsaved` is set and `entity` is new or has changes that are not yet saved.
     * This applies only to an `entity` that is an instance of a persistent type.
     */
    _updateBlocking: function (blockWhenUnsaved, entity, entityModified, entityEdited) {
        const persistent = !!entity && entity.type().isPersistent();
        const newEntity = persistent && !entity.isPersisted();
        this._setBlocked(!!blockWhenUnsaved && persistent && (newEntity || !!entityModified || !!entityEdited));
        this._blockingMessage = newEntity ? MSG_BLOCKED_FOR_NEW_ENTITY : MSG_BLOCKED_FOR_UNSAVED_CHANGES;
        this._renderBlocking();
    },

    /**
     * Shows the pane over the component while it is blocked, with the message to save or cancel the changes.
     * Otherwise, shows the pane while the content of the component has failed to load, with the error.
     * Makes the component inert while the pane is shown.
     * The pane exists once the component is ready.
     */
    _renderBlocking: function () {
        const showsError = !this.blocked && !!this._contentError;
        this.inert = this.blocked || showsError;
        if (this._blockingPane) {
            this._blockingPane.hidden = !this.blocked && !showsError;
            if (showsError) {
                // The error is in HTML, as a binder forms the details of its toast: the message in bold, followed by its causes.
                // Its messages come from the server and may contain values entered by users, such as the keys of entities.
                // So, it is assigned as the toast assigns it, as text if it contains restricted tags, rather than rendered.
                setHtmlOrText(this._blockingPane, this._contentError);
            } else {
                this._blockingPane.textContent = this._blockingMessage || '';
            }
        }
    },

    /**
     * Indicates whether `event` comes from the content of the component, which is in its shadow tree.
     * The property actions, which are slotted into the shadow tree, are not the content in this sense.
     */
    _isFromContent: function (event) {
        const path = event.composedPath();
        return !!this.shadowRoot && path.includes(this.shadowRoot) && !(this._propertyActions || []).some(action => path.includes(action));
    },

    /**
     * Shows the error of loading the content of the component on the pane, if the content reports it after a refresh.
     * The content reports it with `tg-error-happened`, as a binder does, such as an embedded centre whose run fails.
     * Any error of the content keeps the error on the pane at its next report of loading, as described in `_contentLoaded`.
     * The event stops at the component, as it is about the component rather than about the master that holds it.
     */
    _contentFailed: function (event) {
        if (this._isFromContent(event)) {
            tearDownEvent(event);
            this._contentFailedSinceLoaded = true;
            if (this._contentLoading) {
                this._contentError = event.detail || MSG_CONTENT_NOT_LOADED;
                this._renderBlocking();
            }
        }
    },

    /**
     * Ends the loading of the content of the component.
     * Removes the error of loading the content from the pane, if any.
     * The error stays if the content has reported an error since its previous report of loading.
     * The content reports that it has loaded with `data-loaded-and-focused`.
     * An embedded centre reports it after each run, including a run whose error it has just reported, such as a refused run.
     * Only the elements at the top of the shadow tree of the component report the content as a whole, such as an embedded centre.
     * The masters within them, such as the masters of the views of the centre, report only their own loading.
     * The event stops at the component, as `tg-error-happened` does.
     */
    _contentLoaded: function (event) {
        if (this._isFromContent(event)) {
            tearDownEvent(event);
            if (event.composedPath()[0].getRootNode() === this.shadowRoot) {
                this._contentLoading = false;
                if (!this._contentFailedSinceLoaded && this._contentError) {
                    this._contentError = null;
                    this._renderBlocking();
                }
                this._contentFailedSinceLoaded = false;
            }
        }
    },

    /**
     * Applies the least height of the component.
     * It is `minHeight` and, for a resizable component, the height set by the user, if any.
     * Without a height set by the user, the declared height takes its place.
     */
    _updateHeight: function (height, minHeight, entityType) {
        this._applyLeastHeight(this._isResizable(height) ? (localStorage.getItem(this._heightKey()) || height) : null);
    },

    /**
     * Makes `leastHeight`, a CSS length, the least height of the component, which is never less than `minHeight`.
     * Without `leastHeight`, it is just `minHeight`.
     * The component has no height of its own, so that it fills its layout cell above its least height.
     * An example of such a cell is a flexible row of the master layout.
     */
    _applyLeastHeight: function (leastHeight) {
        this.style.minHeight = leastHeight && this.minHeight ? `max(${this.minHeight}, ${leastHeight})` : (leastHeight || this.minHeight || '');
    },

    _isResizable: function (height) {
        return !!height;
    },

    /**
     * Shows the resizer while the component is resizable; the resizer exists once the component is ready.
     */
    _renderResizer: function () {
        if (this._resizer) {
            this._resizer.hidden = !this.resizable;
        }
    },

    /**
     * Creates the resizer, which changes the height of the component as it is dragged.
     * The resizer restores the declared height on a double tap.
     */
    _createResizer: function () {
        const resizer = document.createElement('iron-icon');
        resizer.className = 'tg-component-resizer';
        resizer.icon = 'tg-icons:resize-bottom-right';
        resizer.hidden = true;
        resizer.setAttribute('tooltip-text', 'Drag to resize<br>Double tap to reset height');
        addListener(resizer, 'down', event => this._resizeStarted(event));
        addListener(resizer, 'up', event => this._resizeEnded(event));
        addListener(resizer, 'track', event => this._resize(event));
        addListener(resizer, 'tap', TgDoubleTapHandlerBehavior._createDoubleTapHandler.call(this, '_lastResizerTap', () => this._resetHeight()));
        return resizer;
    },

    /**
     * Changes the height that the component keeps at least by the vertical movement of the resizer.
     * It remembers that height once the resizer is released.
     * The component grows or shrinks from its visible height.
     * Its least height is never less than its visible height.
     * So, every change of the least height is seen as it is made.
     * The resizer stops shrinking a component that fills a flexible row once it fits the row exactly.
     * Such a row is higher than the least height.
     * The component grows or shrinks further while the resizer is beyond the bottom or top of the scrolling container.
     * The container is scrolled to follow the resizer.
     */
    _resize: function (event) {
        tearDownEvent(event);
        if (event.detail.state === 'track') {
            const prevHeight = parseFloat(getComputedStyle(this).height);
            let newHeight = prevHeight + event.detail.ddy;
            const scrollContainer = this._scrollingParent();
            const mousePos = scrollContainer && getRelativePos(event.detail.x, event.detail.y, scrollContainer);
            const beyondScrollContainer = !!mousePos && (mousePos.y > scrollContainer.offsetHeight || mousePos.y < 0);
            if (beyondScrollContainer) {
                newHeight += mousePos.y > 0 ? mousePos.y - scrollContainer.offsetHeight : mousePos.y;
            }
            // The resizer stays within the component, so that the component can be resized again.
            // The least height is never less than `minHeight`.
            this._applyLeastHeight(`${Math.max(newHeight, this._resizer.offsetHeight)}px`);
            // A component may be kept higher than the new least height by its layout cell.
            // Such a component keeps its visible height as the least height.
            const style = getComputedStyle(this);
            const height = parseFloat(style.height);
            if (height > parseFloat(style.minHeight)) {
                this._applyLeastHeight(`${height}px`);
            }
            if (beyondScrollContainer) {
                scrollContainer.scrollTop += height - prevHeight;
            }
        } else if (event.detail.state === 'end') {
            // The least height as applied, which is not less than `minHeight`.
            localStorage.setItem(this._heightKey(), getComputedStyle(this).minHeight);
        }
    },

    /**
     * Restores the declared height as the least height of the component, forgetting the height set by the user.
     */
    _resetHeight: function () {
        localStorage.removeItem(this._heightKey());
        this._applyLeastHeight(this.height);
    },

    /**
     * Shows the resizing cursor everywhere while the resizer is dragged, overriding the cursors of the application.
     * This is as for a rich text editor.
     */
    _resizeStarted: function (event) {
        tearDownEvent(event);
        document.styleSheets[0].insertRule('* { cursor: ns-resize !important; }', 0);
    },

    _resizeEnded: function (event) {
        tearDownEvent(event);
        if (document.styleSheets.length > 0 && document.styleSheets[0].cssRules.length > 0) {
            document.styleSheets[0].deleteRule(0);
        }
    },

    /**
     * Returns the nearest ancestor of the component that scrolls, through the slots and shadow roots on the way.
     */
    _scrollingParent: function () {
        return getFlattenedParentAnd(this, current => current.offsetHeight !== current.scrollHeight);
    },

    _heightKey: function () {
        return localStorageKey(`${this.entityType}_${this.id}_height`);
    },

    /**
     * Shows the property action at `newIndex` in place of the one at `oldIndex`.
     * It moves focus to that action if the previous action was focused.
     * The property actions exist once the component is ready.
     */
    _propertyActionIndexChanged: function (newIndex, oldIndex) {
        if (!this._propertyActions) {
            return;
        }
        const oldAction = this._propertyActions[oldIndex];
        const shouldBeFocused = !!oldAction && isInHierarchy(oldAction, deepestActiveElement());
        if (oldAction) {
            this._setActionVisible(oldAction, false);
        }
        const newAction = this._propertyActions[newIndex];
        if (newAction) {
            this._setActionVisible(newAction, true);
            if (shouldBeFocused && newAction.$ && newAction.$.iActionButton) {
                newAction.$.iActionButton.focus();
            }
        }
    },

    _setActionVisible: function (action, visible) {
        if (visible) {
            action.removeAttribute('hidden');
        } else {
            action.setAttribute('hidden', '');
        }
    },

    /**
     * Moves the focus from the keyboard as within a rich text editor, while the component is focused as a whole.
     * Enter moves it from the element returned by `component()` to the first focusable element of its content.
     * Tab and Shift+Tab move it among the focusable elements of the content.
     * They go round from the last to the first and from the first to the last.
     * Esc moves it from the content back to the element returned by `component()`.
     * An Esc that has cancelled an overlay does not move it, as described for `TgMasterComponentBehavior`.
     * The focus is moved among the elements of the content here rather than by the browser.
     * The browser would move it out of the content from its first and last elements.
     * From the element returned by `component()`, the master moves the focus, as described in `TgEntityMasterBehavior`.
     */
    _onMoveFocus: function (event) {
        const component = this._componentToFocus();
        if (!component || event.ctrlKey || event.altKey || event.metaKey) {
            return;
        }
        const focusedElement = deepestActiveElement();
        if (focusedElement === component) {
            if (event.key === 'Enter' && !event.shiftKey) {
                const [firstElement] = this._getContentFocusableElements();
                if (firstElement) {
                    firstElement.focus();
                    tearDownEvent(event);
                }
            }
        } else if (isInFlattenedHierarchy(component, focusedElement)) {
            if (event.key === 'Escape') {
                if (!overlayCancellingKeyEvents.has(event)) {
                    component.focus();
                    tearDownEvent(event);
                }
            } else if (event.key === 'Tab') {
                const elements = this._getContentFocusableElements();
                const index = elements.indexOf(focusedElement);
                if (index >= 0) {
                    elements[(index + (event.shiftKey ? elements.length - 1 : 1)) % elements.length].focus();
                    tearDownEvent(event);
                }
            }
        }
    },

    /**
     * Keeps the focus in the content of the component when an element of the content has nothing more to focus.
     * Such an element asks with `tg-last-item-focused` for the focus to move on out of it.
     * A grid does so after its inline editing ends at its last row, for example.
     * The component moves the focus round within its content instead, as Tab and Shift+Tab do at its last and first elements.
     * Forward, it focuses the first focusable element of the content, and backward, the last one.
     * If the content has no focusable elements, it focuses the element returned by `component()`.
     * The event and its key event stop at the component, as they do at a dialog, which moves the focus within itself so.
     * This applies to the elements within the element returned by `component()`, while the component is focused as a whole.
     * Its content then has the focus cycle described above, and there is no such element otherwise.
     */
    _keepFocusInContent: function (event) {
        const component = this._componentToFocus();
        if (isInFlattenedHierarchy(component, event.composedPath()[0])) {
            tearDownEvent(event);
            tearDownEvent(event.detail && event.detail.event);
            const elements = this._getContentFocusableElements();
            if (elements.length === 0) {
                component.focus();
            } else {
                (event.detail && event.detail.forward ? elements[0] : elements[elements.length - 1]).focus();
            }
        }
    },

    /**
     * Returns the focusable elements of the content of the component, in the order of focus traversal.
     * They are within the element returned by `component()`, including those slotted into it.
     */
    _getContentFocusableElements: function () {
        return queryElements(this.component(), FOCUSABLE_ELEMENTS_SELECTOR).filter(element => !element.disabled && element.offsetParent !== null && !isInert(element, this));
    }
};

export const TgMasterComponentBehavior = [
    TgElementSelectorBehavior,
    TgMasterComponentBehaviorImpl
];
