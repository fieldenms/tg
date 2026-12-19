import { IronOverlayBehaviorImpl } from "/resources/polymer/@polymer/iron-overlay-behavior/iron-overlay-behavior.js";
import { tearDownEvent, deepestActiveElement, getFlattenedParentAnd } from '/resources/reflection/tg-polymer-utils.js';

import '/resources/polymer/@polymer/paper-toast/paper-toast.js';

/**
 * A paper toast element that support more than one visible toast at the same time.
 * Esc closes the toast while it is shown above the other overlays.
 * While the focus is in an open dropdown, the toast consumes the key.
 * The dropdowns of `tg-responsive-toolbar` and `tg-action-dropdown` consume the Esc that closes them too.
 * So, a second Esc is needed for the dropdown, which was opened before the toast.
 * Elsewhere, the same Esc also does what it does without the toast, such as discarding an edit in a grid.
 */
class TgPaperToast extends customElements.get('paper-toast') {

    static get properties() {
        return {
            /**
             * Indicates whether the toast has MORE button to show a dialog with expanded message.
             * This is already a committed value, actually used in UI ('hasMore' is only an intention, that may be discarded).
             */
            _hasMore: {
                type: Boolean
            }
        };
    }

    ready () {
        super.ready();
        this.addEventListener('iron-overlay-canceled', event => this._toastCanceled(event));
    }

    /**
     * Consumes the key, such as Esc, that closed the toast, if the focus is in an open dropdown.
     * It does so while the document captures the key, so that the key reaches neither the focused element nor those around it.
     * Otherwise, a master component would move the focus out of its content on Esc, such as from an action in such a dropdown.
     * The dropdown would then no longer return the focus to the button that opened it, once closed with the next Esc.
     * Elsewhere, the key is left alone.
     * So, Esc still discards an edit in a grid while the toast of the previous save is shown.
     */
    _toastCanceled (event) {
        if (event.detail instanceof KeyboardEvent && this._isFocusInOpenDropdown()) {
            tearDownEvent(event.detail);
        }
    }

    /**
     * Determines whether the focused element is in an open dropdown.
     * Examples are the dropdowns of `tg-responsive-toolbar` and `tg-action-dropdown`.
     * Such a dropdown was opened before the toast, and closes on the next Esc.
     */
    _isFocusInOpenDropdown () {
        const focused = deepestActiveElement();
        return !!focused && !!getFlattenedParentAnd(focused, current => current.localName === 'iron-dropdown' && current.opened);
    }

    _openedChanged () {
        if (this._autoClose !== null) {
            this.cancelAsync(this._autoClose);
            this._autoClose = null;
        }

        if (this.opened) {
            
            this.fire('iron-announce', {
                text: this.text
            });
            
            if (this._canAutoClose) {
                this._autoClose = this.async(this.close, this.duration);
            }
        }

        IronOverlayBehaviorImpl._openedChanged.apply(this, arguments);
    }

}

// This component is registered as "tg-paper-toast" due to a fact that we already have component "tg-toast".
customElements.define('tg-paper-toast', TgPaperToast);