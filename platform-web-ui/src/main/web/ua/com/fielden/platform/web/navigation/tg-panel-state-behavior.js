import { FAVOURITES, RECENT, moduleOfView, moduleView } from '/resources/navigation/tg-navigation-panel.js';
import { localStorageKey } from '/resources/reflection/tg-polymer-utils.js';

const storageKey = () => localStorageKey('navigationPanel');

const isViewAvailable = (navigation, view) => view === FAVOURITES || view === RECENT || typeof view === 'string' && !!moduleOfView(navigation, view);

/**
 * Returns `view`, or favourites in place of a module that is not in the menu.
 */
const availableView = (navigation, view) => isViewAvailable(navigation, view) ? view : FAVOURITES;

/**
 * Restores the saved state. Without one, the panel is open and shows the current module, or favourites if there is none.
 */
const restorePanelState = function (navigation, currentModule) {
    let saved = null;
    try {
        saved = JSON.parse(localStorage.getItem(storageKey()));
    } catch (e) {
        console.warn('The state of the navigation panel is not valid and is disregarded.', e);
    }
    const opened = !saved || saved.opened !== false;
    const isModule = !saved || typeof saved.view !== 'string' || saved.view.startsWith(moduleView(''));
    const view = isModule && currentModule ? moduleView(currentModule) : saved && saved.view;
    return { opened, view: availableView(navigation, view) };
};

/**
 * The state of the panel that the user has opened, for `tg-navigation` and `tg-navigation-drawer`, which take the place of one another as the width of the window changes.
 *
 * The panel follows the current item: when an item of another module is opened, a panel that shows a module shows that one.
 * The state is kept per user in the local storage of the device.
 */
export const TgPanelStateBehavior = {

    properties: {
        /**
         * The navigation model, see `tg-navigation-model.js`.
         */
        navigation: {
            type: Object,
            observer: '_navigationChanged'
        },

        /**
         * The key of the module whose item is currently open, or `null` if there is none.
         */
        currentModule: {
            type: String,
            value: null,
            observer: '_currentModuleChanged'
        },

        /**
         * The path of the menu item that is currently open.
         */
        currentPath: String,

        /**
         * `view` of the panel, and `opened`, which tells whether the panel is pinned beside the strip; the view is retained while it is not.
         * The state is restored from the local storage, unless it is provided by the other element.
         */
        panelState: {
            type: Object,
            notify: true
        }
    },

    _navigationChanged: function (navigation) {
        if (!navigation) {
            return;
        }
        if (!this.panelState) {
            this.panelState = restorePanelState(navigation, this.currentModule);
        } else if (this.panelState.view !== availableView(navigation, this.panelState.view)) {
            this.panelState = { ...this.panelState, view: FAVOURITES };
        }
    },

    _currentModuleChanged: function (currentModule) {
        if (this.navigation && this.panelState && currentModule && moduleOfView(this.navigation, this.panelState.view)) {
            this._changePanelState({ view: moduleView(currentModule) });
        }
    },

    /**
     * Changes and saves the state, where `changes` are its new `opened` or `view`, or both.
     */
    _changePanelState: function (changes) {
        this.panelState = { ...this.panelState, ...changes };
        localStorage.setItem(storageKey(), JSON.stringify(this.panelState));
    }
};
