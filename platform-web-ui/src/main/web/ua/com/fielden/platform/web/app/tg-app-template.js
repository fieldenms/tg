import '/resources/polymer/@polymer/polymer/polymer-legacy.js';

import '/resources/polymer/@polymer/iron-flex-layout/iron-flex-layout.js';
import '/resources/polymer/@polymer/iron-flex-layout/iron-flex-layout-classes.js';

import '/resources/polymer/@polymer/app-route/app-location.js';
import '/resources/polymer/@polymer/app-route/app-route.js';

import '/resources/polymer/@polymer/paper-icon-button/paper-icon-button.js';
// Required for the buttons of the application update message (see `_handleAppVersionAnnouncement`).
import '/resources/polymer/@polymer/paper-button/paper-button.js';

import '/resources/polymer/@polymer/neon-animation/neon-animated-pages.js';

import '/resources/polymer/@polymer/iron-media-query/iron-media-query.js';

import '/resources/polymer/@polymer/paper-progress/paper-progress.js';

import '/resources/views/tg-app-menu.js';
import '/resources/views/tg-app-view.js';
import '/resources/master/tg-entity-master.js';
import '/resources/actions/tg-ui-action.js';
import '/resources/components/tg-message-panel.js';
import '/resources/components/tg-global-error-handler.js';
import '/resources/navigation/tg-navigation.js';
import '/resources/navigation/tg-navigation-drawer.js';
import '/resources/navigation/tg-palette.js';
import '/resources/navigation/tg-tile-actions.js';
import '/resources/navigation/tg-title-bar.js';
import { showStickyMessage, dismissStickyMessage } from '/resources/components/tg-sticky-toast.js';
import { processResponseError } from '/resources/reflection/tg-ajax-utils.js';

import { Polymer } from '/resources/polymer/@polymer/polymer/lib/legacy/polymer-fn.js';
import { html } from '/resources/polymer/@polymer/polymer/lib/utils/html-tag.js';
import { IronOverlayManager } from '/resources/polymer/@polymer/iron-overlay-behavior/iron-overlay-manager.js';
import { IronA11yKeysBehavior } from '/resources/polymer/@polymer/iron-a11y-keys-behavior/iron-a11y-keys-behavior.js';
import { IronResizableBehavior } from '/resources/polymer/@polymer/iron-resizable-behavior/iron-resizable-behavior.js';

import { TgEntityMasterBehavior } from '/resources/master/tg-entity-master-behavior.js';
import { TgViewWithHelpBehavior } from '/resources/components/tg-view-with-help-behavior.js';
import { TgLongTapHandlerBehaviour } from '/resources/components/tg-long-tap-handler-behaviour.js';
import { TgFocusRestorationBehavior } from '/resources/actions/tg-focus-restoration-behavior.js'
import { TgTooltipBehavior } from '/resources/components/tg-tooltip-behavior.js';
import { TgNavigationBehavior } from '/resources/navigation/tg-navigation-behavior.js';
import { titlesOf } from '/resources/navigation/tg-navigation-model.js';
import { PALETTE_KEYS } from '/resources/navigation/tg-palette.js';
import { InsertionPointManager } from '/resources/centre/tg-insertion-point-manager.js';
import { tearDownEvent, deepestActiveElement, generateUUID, isHistoryEntryNumbered, isMacOs, rewriteHistoryEntryUri, rippleFaded } from '/resources/reflection/tg-polymer-utils.js';
import { isExternalURL, processURL, checkLinkAndOpen } from '/resources/components/tg-link-opener.js';

import { _requestHeaders } from '/resources/reflection/tg-request-headers.js';

import * as appActions from '/app/tg-app-actions.js';

let screenWidth = window.screen.availWidth;
let screenHeight = window.screen.availHeight;

const template = html`
    <style>
        :host {
            overflow: hidden;
        }
        .navigation-and-page {
            min-height: 0;
        }
        /* On the bottom edge of the title bar or the toolbar. */
        #progress {
            position: fixed;
            z-index: 100;
            top: 41px;
            left: 0;
            width: 100%;
            --paper-progress-height: 3px;
            --paper-progress-active-color: var(--paper-light-blue-200);
            --paper-progress-container-color: transparent;
        }
        #progress[hidden] {
            display: none;
        }
    </style>
    <style include="iron-flex iron-flex-reverse iron-flex-alignment iron-flex-factors iron-positioning"></style>
    <tg-global-error-handler id="errorHandler" toaster="[[toaster]]"></tg-global-error-handler>
    <app-location id="location" no-decode dwell-time="-1" route="{{_route}}" url-space-regex="^/#/" use-hash-as-path></app-location>
    <app-route route="{{_route}}" pattern="/:moduleName" data="{{_routeData}}" tail="{{_subroute}}"></app-route>
    <tg-message-panel></tg-message-panel>
    <iron-ajax id="entityReconstructor" headers="[[_headers]]" method="GET" handle-as="json" reject-with-request></iron-ajax>
    <iron-ajax id="menuSettingSaver" headers="[[_headers]]" method="POST" handle-as="json" reject-with-request></iron-ajax>
    <iron-ajax id="recordRetriever" url="/recent_records" headers="[[_headers]]" method="POST" content-type="application/json" handle-as="json" reject-with-request></iron-ajax>
    <iron-ajax id="menuRetriever" headers="[[_headers]]" method="PUT" handle-as="json" reject-with-request></iron-ajax>
    <!-- A strip with a pinned panel would take over a third of a window of this width. -->
    <iron-media-query query="(max-width: 900px)" query-matches="{{_narrow}}"></iron-media-query>
    <template is="dom-if" if="[[_newNavigation]]">
        <tg-title-bar menu-config="[[menuConfig]]" idea-uri="[[ideaUri]]"
            module-title="[[_calcModuleTitle(_currentPlace)]]"
            page-title="[[_calcPageTitle(_currentPlace, _pages)]]"
            page-desc="[[_calcPageDesc(_currentPlace, _pages)]]"
            classic-navigation="[[navigation.classicNavigation]]"
            can-reset-strip="[[_areModulesReordered(navigation)]]"
            home-active="[[_calcHomeActive(_newNavigation, menuConfig, _route.path)]]">
            <paper-icon-button slot="helpAction" icon="icons:help-outline" tabindex="1"
                on-tg-long-tap="_longHelpTapHandler"
                on-tg-short-tap="_shortHelpTapHandler"
                tooltip-text="Tap to open help in a window or tap with Ctrl/Cmd to open help in a tab.<br>Alt&nbsp+&nbspTap or long touch to edit the help link.">
            </paper-icon-button>
        </tg-title-bar>
    </template>
    <div class="navigation-and-page flex layout horizontal">
        <template is="dom-if" if="[[_isStripShown(_newNavigation, _usesDrawer)]]">
            <tg-navigation navigation="[[navigation]]" panel-state="{{_panelState}}" current-module="[[_calcCurrentModule(_currentPlace)]]" current-path="[[_calcCurrentPath(_currentPlace)]]"></tg-navigation>
        </template>
        <div class="relative flex">
            <neon-animated-pages id="pages" class="fit" attr-for-selected="name" on-neon-animation-finish="_animationFinished" animate-initial-selection>
                <tg-app-menu class="fit" name="menu" menu-config="[[menuConfig]]" app-title="[[appTitle]]" idea-uri="[[ideaUri]]" new-navigation="[[_newNavigation]]"
                    navigation="[[navigation]]" home-active="[[_calcHomeActive(_newNavigation, menuConfig, _route.path)]]" opened-item="[[_calcOpenedItem(_currentPlace)]]">
                    <paper-icon-button id="helpAction" slot="helpAction" icon="icons:help-outline" tabindex="1"
                        on-tg-long-tap="_longHelpTapHandler"
                        on-tg-short-tap="_shortHelpTapHandler"
                        tooltip-text="Tap to open help in a window or tap with Ctrl/Cmd to open help in a tab.<br>Alt&nbsp+&nbspTap or long touch to edit the help link.">
                    </paper-icon-button>
                </tg-app-menu>
                <template is="dom-repeat" items="[[menuConfig.menu]]" on-dom-change="_modulesRendered">
                    <tg-app-view class="fit hero-animatable" name$="[[item.key]]" menu-item="[[item]]" selected-module="[[_selectedModule]]" selected-submodule="{{_selectedSubmodule}}" new-navigation="[[_newNavigation]]" navigation="[[navigation]]" current-path="[[_calcCurrentPath(_currentPlace)]]"></tg-app-view>
                </template>
            </neon-animated-pages>
        </div>
    </div>
    <!-- The template hides its content by changing the style that an overlay changes too, so it is given an element of its own to hide. -->
    <template is="dom-if" if="[[_isDrawerShown(_newNavigation, _usesDrawer)]]">
        <div>
            <tg-navigation-drawer navigation="[[navigation]]" panel-state="{{_panelState}}" current-module="[[_calcCurrentModule(_currentPlace)]]" current-path="[[_calcCurrentPath(_currentPlace)]]"></tg-navigation-drawer>
        </div>
    </template>
    <tg-palette id="palette" navigation="[[navigation]]"></tg-palette>
    <paper-progress id="progress" hidden$="[[_isEmpty(_hiddenActions)]]" indeterminate></paper-progress>
    <tg-tile-actions id="selectedActions" hidden actions="[[_selectedActions]]"></tg-tile-actions>
    <tg-entity-master
        id="masterDom"
        entity-type="[[entityType]]"
        entity-id="new"
        hidden
        _post-validated-default="[[_postValidatedDefault]]"
        _post-validated-default-error="[[_postValidatedDefaultError]]"
        _process-response="[[_processResponse]]"
        _process-error="[[_processError]]"
        _process-retriever-response="[[_processRetrieverResponse]]"
        _process-retriever-error="[[_processRetrieverError]]"
        _process-saver-response="[[_processSaverResponse]]"
        _process-saver-error="[[_processSaverError]]"
        _saver-loading="{{_saverLoading}}">
        <tg-ui-action
            id="tgOpenHelpMasterAction"
            slot="helpAction"
            ui-role='ICON'
            component-uri = '/master_ui/ua.com.fielden.platform.entity.UserDefinableHelp'
            element-name = 'tg-UserDefinableHelp-master'
            short-desc="Help"
            show-dialog='[[_showHelpDialog]]'
            toaster='[[toaster]]'
            create-context-holder='[[_createContextHolder]]'
            attrs='[[_tgOpenHelpMasterActionAttrs]]'
            require-selection-criteria='false'
            require-selected-entities='ONE'
            require-master-entity='false'
            current-entity = '[[_currentEntityForHelp]]'
            modify-functional-entity = '[[_modifyHelpEntity]]'
            post-action-success = '[[_postOpenHelpMasterAction]]'
            hidden>
        </tg-ui-action>
    </tg-entity-master>`;

template.setAttribute('strip-whitespace', '');

function findModule (moduleName, menuConfig) {
    var itemIndex;
    for (itemIndex = 0; itemIndex < menuConfig.menu.length; itemIndex++) {
        if (menuConfig.menu[itemIndex].key === moduleName) {
            return moduleName;
        }
    }
    return "menu";
}

/**
 * Determines whether a key has a meaning for the text field that has focus.
 * On macOS, Ctrl+K deletes the text from the caret to the end of the line, while Cmd+K, which opens the palette there, has no such meaning.
 *
 * @param {KeyboardEvent} event
 */
function isEditingText (event) {
    const element = deepestActiveElement();
    return isMacOs() && event.ctrlKey && !!element && (element.matches('input, textarea') || element.isContentEditable);
}

/**
 * Should return indicator whether passed overlay (it can be custom action dialog or insertion point) should not react on back button.
 *
 * @param {Object} overlay - a custom action dialog or an insertion point
 */
function skipHistoryAction (overlay) {
    return typeof overlay.skipHistoryAction === 'function' && overlay.skipHistoryAction();
}

Polymer({

    _template: template,

    is: "tg-app-template",

    properties: {
        /**
         * The property which indicates whether entity master is 'UI-less'.
         */
        noUI: {
            type: Boolean,
            value: true
        },
        /**
         * This property governs master behavior upon its activation for the first time (i.e. when master element was instantiated and bound to an entity instance).
         * If saveOnActivation is true then entity saving occurs automatically just before the master UI gets displayed.
         * It most conveniently used for masters that represent functional entities (i.e. actions).
         **/
        saveOnActivation: {
            type: Boolean,
            value: true
        },
        
        keyEventTarget: {
            type: Object,
            value: function() {
                return document.body;
            }
        },
        appTitle: String,
        ideaUri: String,
        entityType: String,

        _manager: {
            type: Object,
            value: IronOverlayManager
        },
        _route: {
            type: Object
        },
        _routeData: Object,
        _subroute: Object,
        _selectedModule: String,
        _selectedSubmodule: {
            type: String,
            notify: true,
            observer: "_selectedSubmoduleChanged"
        },

        /// The `state` object of the history entry that an application currently occupies.
        ///
        /// Its only member, `currIndex`, numbers the history entries that an application records.
        /// It is `undefined` until those entries get recorded on the very first transition.
        /// From then on it is `0` for the `/` entry and `1` for the main menu entry.
        /// An entry for a URI that an application was loaded from gets `2`, unless that URI is the main menu one.
        /// Every entry recorded afterwards continues the numbering, with `2` or `3`, then `4`, and so on.
        /// Entries that a browser recorded before an application was loaded are not numbered.
        ///
        /// `_routeChanged` subtracts `currIndex` of `window.history.state` from this one to learn how a user moved.
        /// A positive result means that many entries back, a negative one that many forward.
        /// A `0` result means a transition that recorded a new entry instead of moving between existing ones.
        ///
        currentHistoryState: {
            type: Object
        },

        /**
         * Additional headers sent with every 'iron-ajax' client-side request of this element.
         * Produced by '_requestHeaders', which documents each header and what the server does with it.
         */
        _headers: {
            type: String,
            value: _requestHeaders
        }
    },

    observers: ['_routeChanged(_route.path)'],

    behaviors: [TgEntityMasterBehavior, TgLongTapHandlerBehaviour, TgViewWithHelpBehavior, IronA11yKeysBehavior, TgTooltipBehavior, TgFocusRestorationBehavior, IronResizableBehavior, TgNavigationBehavior],
    
    keyBindings: {
        [PALETTE_KEYS]: '_searchMenu',
        'f2': '_openModuleMenu',
        'f10': '_showMainMenu'
    },

    listeners: {
        "main-menu": "_showMainMenu",
        "menu-item-selected": "_showView",
        "tg-module-menu-closed": "_restoreLastFocusedElement"
    },

    /**
     * Opens the palette.
     */
    _searchMenu: function (event) {
        if (this.navigation && !isEditingText(event.detail.keyboardEvent)) {
            this._openPalette();
            tearDownEvent(event);
        }
    },

    /**
     * Opens the drawer of the current module, or shows and hides the pinned panel or the drawer in the new navigation.
     */
    _openModuleMenu: function (event) {
        if (this._newNavigation) {
            this._navigationElement().togglePanel(true);
            tearDownEvent(event);
            return;
        }
        // Wrap the selected page title in quotes in the query selector,
        // as it may contain whitespace or special characters.
        const selectedElement = this.shadowRoot.querySelector(`[name='${this.$.pages.selected}']`);
        if (selectedElement && selectedElement.openModuleMenu) {
            this.persistActiveElement();
            selectedElement.openModuleMenu();
            tearDownEvent(event);
        }
    },

    _tgOpenMasterAction: function () {
        if (this.tgOpenMasterAction.isActionInProgress || this.disableNextHistoryChange) {
            return;
        }
        const prefix = this._subroute.prefix;
        const suffix = this._subroute.path.substring(1).split('/');
        if (prefix === '/tiny') {
            const hash = suffix[0];
            if (hash) {
                this.$.entityReconstructor.url = `/tiny/${hash}`;
                this.$.entityReconstructor.generateRequest().completes.then(ironRequest => {
                    const deserialisedResult = this._serialiser().deserialise(ironRequest.response);
                    const customObject = deserialisedResult.instance[1];
                    const sharedUri = customObject['@@sharedUri'];

                    // Any tiny link should be rewritten to some form that wouldn't allow user to go by to that `/tiny/...` link.
                    // If that link represents some other link (e.g. `/master/...`), let's rewrite to that other link.
                    // It would be consistent for opening such other links directly.
                    // Otherwise, rewrite to the main menu link because Entity Master for NEW instances are opened there.
                    const rewrittenUri = sharedUri || this._urlForMainMenu();

                    // The rewrite performs the transition too, through the `<app-location>` `location-changed` event.
                    // `window.location.replace()` is not suitable because it messes up the `window.history.state` in our case
                    // (see `_routeChanged` observer with `if (!window.history.state) {...` branch).
                    rewriteHistoryEntryUri(rewrittenUri);

                    if (!sharedUri) {
                        const actionIdentifier = customObject['@@actionIdentifier'];
                        const actionObject = appActions.actions(this)[actionIdentifier];
                        if (!actionObject) {
                            throw new Error(`Action object [${actionIdentifier}] was not found.`);
                        }

                        const action = document.createElement('tg-ui-action');
                        for (const name of [
                            'shortDesc', 'longDesc', 'componentUri', 'elementName',
                            'preAction', 'postActionSuccess', 'postActionError',
                            'requireSelectionCriteria', 'requireSelectedEntities', 'requireMasterEntity'
                        ]) {
                            action[name] = actionObject[name];
                        }
                        action.attrs = {};
                        for (const name of ['entityType', 'currentState', 'prefDim', 'actionIdentifier']) {
                            // prefDim may be undefined.
                            if (typeof actionObject.attrs[name] !== 'undefined') {
                                action.attrs[name] = actionObject.attrs[name];
                            }
                        }

                        // refs #2128 Use predictable parent `tg-app-template` master uuid for dialog closing (and other postal events).
                        // Even though some arbitrary `centreUuid` value would also work, it is better to maintain hierarchy exactly as for other actions.
                        // Changing of the parent `tg-app-template` master would work as expected then.
                        action.attrs.centreUuid = this.uuid;
                        action.showDialog = this._showDialog;

                        // Also use toaster from parent `tg-app-template` master.
                        action.toaster = this.toaster;

                        // Provide correct context for the action to be opened.
                        const savingInfoHolder = this._serialiser().deserialise(JSON.parse(customObject.savingInfoHolder));
                        action.createContextHolder = () => {
                            const typeName = action.componentUri.substring(action.componentUri.lastIndexOf('/') + 1);
                            const type = this._reflector().getType(typeName);
                            if (type && type._simpleClassName() === 'EntityNewAction') {
                                return savingInfoHolder.centreContextHolder
                                    .masterEntity.centreContextHolder;
                            }
                            else if (type && type.compoundOpenerType()) {
                                return savingInfoHolder.centreContextHolder
                                    .masterEntity.centreContextHolder
                                    .masterEntity.centreContextHolder;
                            }
                            return savingInfoHolder.centreContextHolder;
                        };

                        // Bind fully restored entity after initial loading of empty produced instance.
                        action.modifyFunctionalEntity = (_currBindingEntity, master, action) => {
                            master.addEventListener('data-loaded-and-focused', event => {
                                event.detail?._postRetrievedDefault?.(deserialisedResult.instance);
                            }, { once: true });
                        };

                        // Add to the DOM to fully initialise Polymer element.
                        // This is needed for correct functioning of observers, particularly `isActionInProgressObserver`.
                        // See `ConfirmationPreAction.build` for more details on `withProgress: true` option observer logic.
                        document.body.appendChild(action);
                        // `action` is now fully initialised and can be removed immediately.
                        // Flickering can neither be observed nor expected here, as this should happen in the same microtask.
                        document.body.removeChild(action);

                        action._run();
                    }
                }, e => processResponseError(e.request, e.error, this._reflector(), this._serialiser(), _ => { // _ result or message to be dismissed
                    if (e.request && e.request.xhr && e.request.xhr.status === 404 && e.request.xhr.response) {
                        const deserialisedResult = this._serialiser().deserialise(e.request.xhr.response);
                        if (this._reflector().isError(deserialisedResult)) {
                            // Override standard >=400 toast message `Service Error (404).` by custom one from server.
                            this.toaster && this.toaster.openToastForErrorResult(deserialisedResult, true);
                        }
                    }
                }, this.toaster));
            }
            else {
                this._openToastForError('URI error.', `The URI [${this._route.path}] is invalid.`, true);
            }
        }
        else if (prefix === '/master') {
            if (suffix.length === 2 || suffix.length === 3) {
                const typeOf = (name) => this._reflector().findTypeByName(name);
                const mainTypeName = suffix[0];
                const idStr = suffix[1];
                const menuItemTypeName = suffix[2];
                if (!typeOf(mainTypeName) || menuItemTypeName && !typeOf(menuItemTypeName)) {
                    this._openToastForError('Entity type error.', `[${mainTypeName}]${menuItemTypeName ? ` or [${menuItemTypeName}]` : ''} entity type is not registered. Please make sure that entity type is correct.`, true);
                } else if (isNaN(Number(idStr))) {
                    this._openToastForError('Master entity ID error.', `The entity ID [${idStr}] for master is not integer number.`, true);
                } else {
                    const entity = this._reflector().newEntity(mainTypeName);
                    entity['id'] = parseInt(idStr);
                    if (menuItemTypeName) {
                        this.tgOpenMasterAction.modifyFunctionalEntity = (bindingEntity) => {
                            bindingEntity.setAndRegisterPropertyTouch('menuToOpen', menuItemTypeName);
                            delete this.tgOpenMasterAction.modifyFunctionalEntity;
                        };
                    }
                    this.tgOpenMasterAction._runDynamicAction(() => entity, null);
                }}
            else {
                this._openToastForError('URI error.', `The URI [${this._subroute.path}] for master is incorrect. It should contain entity type and id [and optional type of compound menu item] separated with '/'.`, true);
            }
        }
        else {
            this._openToastForError('URI error.', `The URI [${this._route.path}] is invalid.`, true);
        }
    },
    
    _restoreLastFocusedElement: function (event) {
        this.restoreActiveElement();
    },
    
    _routeChanged: function () {
        // in case where there is an open overlay we 1) close it on back 2) remain it open on forward. Still the history state will not be changed.
        if (typeof this.currentHistoryState === "undefined") {
            this._loadApplicationInfrastructureIntoHistory();
        } else {
            if (!window.history.state) {
                // This logic might be invoked in case where someone changes hash by typing it in address bar.
                this._renumberCurrentHistoryEntry();
            }

            // Determine history steps (i.e whether user pressed back or forward or multiple back or forward or changed history in some other way.
            // One should take into account that if history steps are greater than 0 then user went backward. If the history steps are less than 0 then user went forward.
            // If history steps are equal to 0 then user changed history by clicking menu item it search menu or module menu etc.)
            const historySteps = this.currentHistoryState.currIndex - window.history.state.currIndex;
            // Computes to false/null or the first closable dialog
            // This is relevant if user went backward or forward (mobile device only) and there is overlay open and 'root' page (for e.g. https://tgdev.com:8091) is not opening
            const currentOverlay = (historySteps !== 0 && this._findFirstClosableDialog());
            if (currentOverlay) {
                // disableNextHistoryChange flag is needed to avoid history movements cycling
                if (!this.disableNextHistoryChange) {
                    if (historySteps > 0) { // moving back
                        if (historySteps > 1) { // 'multiple back' action
                            this._closeAllDialogs().then(obj => {// Attempts to close all dialogs.
                                this._changePage(); // If it resolves, just change the page because the history change has already occurred.
                            }).catch (e => {
                                window.history.go(historySteps); // If it rejects, then go forward to keep the history unchanged.
                            });
                        } else { // 'single back' action
                            this._closeDialog(currentOverlay).finally(() => {// Attempts to close all dialogs.
                                window.history.forward(); // to remain history not changed
                            });
                        }
                    } else { // moving forward ('multiple forward' action or 'forward' action)
                        window.history.go(historySteps); // to remain history not changed
                    }
                }
                this.disableNextHistoryChange = !this.disableNextHistoryChange;
            } else { //The history steps is 0 or there are no opened dialog
                this._changePage();
                this.disableNextHistoryChange = false;
            }
            this.currentHistoryState = window.history.state;
        }
    },

    /// Handles Back / Forward moves between two history entries that share the same URI.
    ///
    /// Transitions are performed by the `_routeChanged` observer, which `<app-location>` triggers via `_route.path`.
    /// Two adjacent entries with the same URI leave `_route.path` untouched, so that observer never runs.
    /// A move like that would be lost then, and one more Back press would be needed to close an Entity Master dialog.
    /// Such a pair of entries is recorded whenever an entry gets rewritten to the URI of the entry below it.
    /// The instance for that is a `/tiny/...` entry rewritten to the main menu URI, see #2422.
    ///
    _historyPopped: function () {
        // The check is deferred to let `<app-location>` report a URI change and `_routeChanged` handle it first.
        // `_routeChanged` assigns `currentHistoryState` from an entry it has just moved to.
        // A mismatch that survives the deferral therefore means that no transition was performed for this move.
        //
        // A microtask checkpoint runs after each listener of an event, not only after the last one.
        // This deferral outlasts the `<app-location>` listener only because that one is registered first.
        // Polymer ensures that: `<app-location>` is attached with the stamped template during `super.ready()`,
        //   while this listener is registered by the legacy `ready` that runs afterwards.
        // Were the order reversed, `_routeChanged` would run against a `_route.path` that `<app-location>` has not updated yet.
        this.async(
            function () {
                const state = window.history.state;
                if (state && this.currentHistoryState && this.currentHistoryState.currIndex !== state.currIndex) {
                    this._routeChanged();
                }
            }
        );
    },

    /// Records the history entries that Back navigation relies on, and then performs the very first transition.
    ///
    /// These are the `/` entry and the main menu entry.
    /// An entry for a loaded URI is recorded too, unless that URI is the main menu one.
    /// The `/` entry is the one that `_changePage` moves forward from, which keeps a user inside an application.
    ///
    /// A reload lands on an entry that an application has already numbered, with all of that infrastructure still below it.
    /// Nothing gets recorded then, as `pushState` would truncate the forward history and leave one more `/` entry behind.
    ///
    _loadApplicationInfrastructureIntoHistory: function () {
        if (this._route.path) {
            if (isHistoryEntryNumbered(window.history.state)) {
                this.currentHistoryState = window.history.state;
                this._routeChanged();
                return;
            }
            const urlForRoot = new URL("", window.location.protocol + '//' + window.location.host).href;
            const urlForMenu = this._urlForMainMenu();
            const urlToOpen = new URL(this._getUrl(), window.location.protocol + '//' + window.location.host).href;
            this._replaceHistoryEntry(0, urlForRoot);
            this._pushHistoryEntry(1, urlForMenu);
            // The entry for a loaded URI is recorded only if it differs from the main menu entry.
            // Two adjacent entries with the same URI are indistinguishable to a user.
            // They also cost an extra Back press.
            if (urlToOpen !== urlForMenu) {
                this._pushHistoryEntry(2, urlToOpen);
            }
            this._routeChanged();
        }
    },

    /// Returns a `String` URL for main menu view of the application.
    /// Main menu view is suitable for opening Entity Master links, both `/tiny/...` and `/master/...` ones for persisted entities.
    ///
    _urlForMainMenu: function () {
        return new URL('/#/menu', window.location.protocol + '//' + window.location.host).href;
    },

    /**
     * Actually changes the page; if the page is about to change to 'root' page (for e.g. https://tgdev.com:8091), then it moves forward to corresponding menu,
     * which should definitely exist (https://tgdev.com:8091/#/menu).
     */
    _changePage: function () {
        if (this._route.path) {
            this._routeData && this._setSelected(decodeURIComponent(this._routeData.moduleName));
        } else {
            window.history.forward();
        }
    },
    
    /**
     * In case where 'multiple back' occurs then all dialogs will be closed (if able) and multiple history back action will be performed.
     *
     * This method skips all overlays and insertion points elements that should 'skipHistoryAction'.
     * Returns a promise that resolves if all dialogs and insertion points are closed successfully; otherwise, it is rejected.
     */
    _closeAllDialogs: function () {
        return this._closeDialogsInTheList(this._manager._overlays).then(obj => {
            return this._closeDialogsInTheList(InsertionPointManager._insertionPoints);
        });
    },

    /**
     * Tries to close all dialogs in the given list. Returns a promise that resolves when all dialogs are closed successfully or rejects when the first promise is rejected.
     * 
     * @param {Array} overlays - list of all the dialogs to close.
     * @returns 
     */
    _closeDialogsInTheList : async function (overlays) {
        for (let i = overlays.length - 1; i >= 0; i--) {
            if (!skipHistoryAction(overlays[i])) {
                await this._closeDialog(overlays[i]);
            }
        }
        return true;
    },
    
    /**
     * Performs dialog/insertion-point closing through custom method 'closeDialog' (or in the simplest case just uses iron-overlay-behavior's 'close' method).
     * Returns a promise that resolves if the dialog is closed successfully; otherwise, it is rejected.
     */
    _closeDialog: function (dialog) {
        if (dialog.closeDialog) {
            return dialog.closeDialog();
        } else {
            dialog.close();
            return Promise.resolve(true);
        }
    },
    
    _findFirstClosableDialog: function () {
        return this._findFirstClosableDialogFromList(this._manager._overlays) || this._findFirstClosableDialogFromList(InsertionPointManager._insertionPoints);
    },

    _findFirstClosableDialogFromList: function (overlays) {
        for (let i = overlays.length - 1; i >= 0; i--) {
            if (overlays[i].opened && !skipHistoryAction(overlays[i])) {
                return overlays[i];
            }
        }
    },
    
    _selectedSubmoduleChanged: function (newValue, oldValue) {
        if (this._subroute.path !== newValue) {
            this.set("_subroute.path", newValue);
        }
    },

    _showMainMenu: function (e) {
        document.title = this.appTitle;
        this.set("_route.path", "/menu");
    },

    _showView: function (e) {
        var menuPathItems = e.detail.split("/");
        var route = "/" + menuPathItems[0];
        menuPathItems.splice(0,1);
        route += "/" + (menuPathItems.length > 0 ? menuPathItems.join("/") : "_");
        this.set("_route.path", route);
    },

    _modulesRendered: function (e) {
        if (this.selectAfterRender) {
            this.async(function () {
                this._setSelected(this.selectAfterRender);
                delete this.selectAfterRender;
            });
        }
    },

    /**
     * Determines whether Home is the current page, which it also is for links to Entity Masters.
     */
    _calcHomeActive: function (_newNavigation, menuConfig, path) {
        return !!_newNavigation && !!menuConfig && findModule(titlesOf(path)[0], menuConfig) === 'menu';
    },

    /// Perform transition to a path (new or the same).
    ///
    /// The transition logic should be no different whether it occurs with animation (module menu <=> module menu item <=>
    ///   <=> main menu) or without animation (main menu <=> tiny link master <=> persisted link master).
    ///
    /// Please note, that some links (/tiny/...) are getting rewritten and will not be left in a history.
    /// And it does not mean that transitions to that links are prohibited, it just means that further user transitions
    ///   to previously transitioned such links through Back / Forward buttons will not occur.
    ///
    /// `moduleChanged` tells that the module page has just been selected, rather than being the current one already.
    ///
    _performTransition: function (selected, getCurrentlySelectedElement, moduleChanged) {
        // Is transition targeted to some Entity Master link?
        if (['master', 'tiny'].includes(selected)) {
            // Perform transition.
            this._selectedSubmodule = this._subroute.path;
            // Open an Entity Master conforming to that transition.
            this._tgOpenMasterAction();
        }
        // If transitioned to the same item? (e.g. on mobile during Entity Master closing through Back button we use 'formward()' call)
        else if (this._selectedSubmodule === this._subroute.path) {
            const currentlySelectedElement = getCurrentlySelectedElement();
            // Another module has an item with the same title. `_selectedSubmodule` remains the same, and so does not make the module page open that item.
            if (moduleChanged && currentlySelectedElement && currentlySelectedElement.openSelectedSubmodule) {
                currentlySelectedElement.openSelectedSubmodule();
            }
            // Activate it.
            else if (currentlySelectedElement && currentlySelectedElement.selectSubroute) {
                currentlySelectedElement.selectSubroute(this._subroute.path.substring(1).split("?")[0]);
            }
        } else {
            // Perform regular transition.
            this._selectedSubmodule = this._subroute.path;
        }
        // Report a path that leads to nothing in the menu.
        this._pathOpened(this._route.path);
    },

    /// Selects the specified view.
    /// If the view is opened in different module then play transition animation between modules.
    ///
    _setSelected: function (selected) {
        if (this.menuConfig) {
            const moduleToSelect = findModule(selected, this.menuConfig);
            const currentlySelected = this.$.pages.selected;
            const currentlySelectedElement = currentlySelected && this.shadowRoot.querySelector("[name='" + currentlySelected + "']");
            // If module to select is the same as currently selected then just open selected menu item (i.e. open entity centre or master).
            if (currentlySelected === moduleToSelect) {
                this._performTransition(selected, () => currentlySelectedElement);
                return;
            }
            // Otherwise, configure exit animation on currently selected module and entry animation on module to select.
            const elementToSelect = moduleToSelect && this.shadowRoot.querySelector("[name='" + moduleToSelect + "']");
            if (currentlySelectedElement) {
                currentlySelectedElement.configureExitAnimation(moduleToSelect);
            }
            if (elementToSelect) {
                elementToSelect.configureEntryAnimation(currentlySelected);
                this.$.pages.selected = moduleToSelect;
                if (elementToSelect.getSelectedPageTitle()) {
                    document.title = elementToSelect.getSelectedPageTitle();
                }
                return;
            }
        }
        // Play the transition animation. The view will be selected on animation finish event handler.
        this.selectAfterRender = selected;
    },
    
    /**
     * Asks a user to confirm leaving the application.
     * Browsers display their own wording in this dialog, so none is supplied.
     */
    _checkWhetherCanLeave: function (e) {
        // Cancelling the event is how the standard asks for the dialog, and `returnValue` is what older browsers require.
        e.preventDefault();
        e.returnValue = true;
    },

     /// Animation finish event handler.
     /// This handler opens master or centre if module transition occurred because of user action.
     ///
    _animationFinished: function (e, detail, source) {
        if (e.target === this.$.pages) {
            this._selectedModule = this._routeData.moduleName;
            this._performTransition(this._routeData.moduleName, () => detail.toPage, true);
        }
    },

    //Entity master related functions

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
    },

    getOpenHelpMasterAction: function () {
        return this.$.tgOpenHelpMasterAction;
    },

    ready: function () {
        //setting the uuid for this master.
        this.uuid = this.is + '/' + generateUUID();
        this.tgOpenMasterAction.requireMasterEntity = 'false';

        //Configure help action
        this._currentEntityForHelp = () => {
            return this._reflector().newEntity(this._currEntity.type().notEnhancedFullClassName());
        }

        //Init master realted properties
        this.entityType = "ua.com.fielden.platform.menu.Menu";
        //Init master related functions.
        this.postRetrieved = function (entity, bindingEntity, customObject) {
            entity.menu.forEach(menuItem => {
                menuItem.actions.forEach(action => {
                    action._showDialog = this._showDialog;
                    action.toaster = this.toaster;
                    action._createContextHolder = this._createContextHolder;
                    action.preAction = new Function("const self = this;  return " + action.preAction).bind(this)();
                    action.postActionSuccess = new Function("const self = this;  return " + action.postActionSuccess).bind(this)();
                    action.postActionError = new Function("const self = this;  return " + action.postActionError).bind(this)();
                    action.attrs = JSON.parse(action.attrs, (key, value) => {
                        if (key === 'width' || key === "height") {
                            return new Function("return " + value)();
                        } else if (key === "centreUuid") {
                            return this.uuid;
                        }
                        return value;
                    });
                });
            });
            this.menuConfig = entity;
            // make splash related elements invisible
            // selection happens by id, but for all for safety reasons; for example, for web tests these elements do not exist
            document.querySelectorAll("#splash-background").forEach(bg => bg.style.display = 'none'); // background
            document.querySelectorAll("#splash-text").forEach(txt => txt.style.display = 'none'); // text
            // Show toaster if application configuration is stale or default, which means that configuration failed to load.
            if (window.TG_APP.isStale) {
                this.toaster && this.toaster.openToastForError('Configuration load error', `${window.TG_APP.errorMsg}`, true)
            } 

        }.bind(this);
        this.postValidated = function (validatedEntity, bindingEntity, customObject) {};
        this.postSaved = function (potentiallySavedOrNewEntity, newBindingEntity) {};
        //Add iron-resize event listener
        this.addEventListener("iron-resize", this._resizeEventListener.bind(this));
        
        // Add URI (location) change event handler to set history state.
        window.addEventListener('location-changed', this._renumberCurrentHistoryEntry.bind(this));

        // Add history transition handler for Back / Forward moves between entries that share the same URI.
        window.addEventListener('popstate', this._historyPopped.bind(this));

        //Add resize listener that checks whether screen resolution changed
        window.addEventListener('resize', this._checkResolution.bind(this));

        //Add click event listener to handle click on links
        window.addEventListener('click', this._checkURL.bind(this));

        // Listen for the server-pushed application-version announcement, dispatched on `window` by `tg-event-source.js`.
        // When the server reports a version different from the one this client was loaded with, the user is prompted to reload.
        window.addEventListener('tg-application-version', event => this._handleAppVersionAnnouncement(event.detail));

        // Ask the user to confirm leaving the application.
        window.addEventListener('beforeunload', this._checkWhetherCanLeave);
    },

    attached: function () {
        const self = this;
        //@use-empty-console.log
        this.async(function () {
            if (!this._route.path) {
                // An application loaded from the root URI ends up with a single history entry.
                // Back has nothing to move to then, so an application gets unloaded instead of closing its dialogs.
                // Rewriting that entry to the main menu URI transitions `_route` there.
                // `_routeChanged` then records the history infrastructure, as for a deep link load.
                rewriteHistoryEntryUri(this._urlForMainMenu());
            }
            
            self.entityId = 'new';
            // The server builds the menu for the profile sent in the 'Device-Profile' header (see MenuProducer).
            const context = self._reflector().createContextHolder(null, null, null, null, null, null, null);
            this.retrieve(context);
            this._toastGreeting().text = "Loading menu...";
            this._toastGreeting().hasMore = false;
            this._toastGreeting().showProgress = true;
            this._toastGreeting().msgHeading = "Info";
            this._toastGreeting().isCritical = false;
            this._toastGreeting().show();
        });
    },

    /**
     * Prompts the user to reload when the server reports a deployment different from the one this client was loaded with.
     * Deployments are compared rather than versions, because a version can stay unchanged across a release.
     * The version is merely what a user is shown.
     * Guarded so that both deployments must be known and must differ, and the user is prompted once per deployment.
     */
    _handleAppVersionAnnouncement: function (announcement) {
        const { version, deploymentId } = announcement || {};
        const bootDeploymentId = window.TG_APP?.deploymentId;
        if (deploymentId && bootDeploymentId && deploymentId !== bootDeploymentId && deploymentId !== this._notifiedDeploymentId) {
            this._notifiedDeploymentId = deploymentId;
            showStickyMessage({
                // A fixed identity, so that a prompt upon a yet newer deployment replaces the one still displayed.
                id: 'application-update',
                text: 'A new application version is available.',
                detail: `${version} — reload to update.`,
                actions: '<paper-button class="action secondary" data-tap="later">Later</paper-button>'
                    + '<paper-button raised class="action primary" data-tap="reload">Reload</paper-button>',
                handlers: {
                    // The confirmation of the browser (see `_checkWhetherCanLeave`) stops the page, so the ripple of the button fades first.
                    reload: (_, button) => rippleFaded(button).then(() => window.location.reload()),
                    later: () => dismissStickyMessage()
                }
            });
        }
    },

    /// Renumbers the current history entry, keeping its URI.
    ///
    /// This is the `location-changed` listener, which `<app-location>` fires after it has recorded a URI change.
    /// Events with `avoidStateAdjusting` are skipped, as they report a rewrite that recorded no entry.
    ///
    _renumberCurrentHistoryEntry: function (event) {
        if (!(event && event.detail && event.detail.avoidStateAdjusting)) {
            const nextIndex = typeof this.currentHistoryState !== "undefined" ? this.currentHistoryState.currIndex + 1 : 0;
            const uri = new URL(this._getUrl(), window.location.protocol + '//' + window.location.host).href;
            this._replaceHistoryEntry(nextIndex, uri);
        }
    },

    /// Records `uri` as a new history entry, numbered with `currIndex`, and makes it `currentHistoryState`.
    ///
    _pushHistoryEntry: function (currIndex, uri) {
        this.currentHistoryState = { currIndex: currIndex };
        window.history.pushState(this.currentHistoryState, '', uri);
    },

    /// Rewrites the current history entry with `uri`, renumbers it with `currIndex` and makes it `currentHistoryState`.
    ///
    _replaceHistoryEntry: function (currIndex, uri) {
        this.currentHistoryState = { currIndex: currIndex };
        window.history.replaceState(this.currentHistoryState, '', uri);
    },

    _getUrl: function() {
        let url = window.location.pathname;
        url += window.location.search;
        url += window.location.hash;
        return url;
    },
    
    //FIXME should be tested well
    _resizeEventListener: function (event, details) {
        const activeElement = deepestActiveElement();
        if (activeElement && (activeElement.nodeName.toLowerCase() === 'input'|| activeElement.nodeName.toLowerCase() === 'textarea')) {
            let node = activeElement;
            while (node && node.nodeName.toLowerCase() !== 'paper-input-container') {
                node = node.parentNode || node.getRootNode().host;
            }
            if (node && !this._isElementInViewport(node)) {
                node.scrollIntoView({block: "end", inline: "end", behavior: "smooth"}); // Safari (WebKit) does not support options object (smooth scrolling). We are aiming Chrome for iOS devices at this stage.
            }
        } 
    },

    /**
     * Window resize handler that checks whether screen resolution changes and dispatches 'tg-screen-resolution-changed' if it does.
     */
    _checkResolution: function () {
        if (window.screen.availWidth !== screenWidth || window.screen.availHeight !== screenHeight) {
            screenWidth = window.screen.availWidth;
            screenHeight = window.screen.availHeight;
            window.dispatchEvent(new CustomEvent('tg-screen-resolution-changed', {bubbles: true, composed: true, detail: {width: screenWidth, height: screenHeight}}));
        }
    },

    /**
     * Check whether the clicked URL leads to a resource outside the application. If it does, prompt the user to confirm or reject the action.
     * 
     * @param {Event} e - click event
     */
    _checkURL: function (e) {
        const linkNode = e.composedPath().find(n => n.tagName && n.tagName === 'A' && isExternalURL(processURL(n.getAttribute('href'))));

        if (linkNode) {
            tearDownEvent(e);
            checkLinkAndOpen(linkNode.getAttribute('href'));
        }
    },
    
    /**
     * Check whether an element is visible in viewport. See https://stackoverflow.com/questions/123999/how-to-tell-if-a-dom-element-is-visible-in-the-current-viewport.
     */
    _isElementInViewport: function (el) {
        const rect     = el.getBoundingClientRect();
        const vWidth   = window.innerWidth || document.documentElement.clientWidth;
        const vHeight  = window.innerHeight || document.documentElement.clientHeight;
        const efp      = function (x, y) { return document.elementFromPoint(x, y) };
        
        // Return false if it's not in the viewport
        if (rect.right < 0 || rect.bottom < 0 || rect.left > vWidth || rect.top > vHeight) {
            return false;
        }
        // Return true if all its four corners are visible, aka the element from corner point is the child the 'el' or el itsels
        return (
              el.contains(efp(rect.left + 1,  rect.top + 1)) // used slightly narrower rectangle due to [most likely] rounding issues of floating point pixels
          &&  el.contains(efp(rect.right - 1, rect.top + 1))
          &&  el.contains(efp(rect.right - 1, rect.bottom - 1))
          &&  el.contains(efp(rect.left + 1,  rect.bottom - 1))
        );
    }
});
