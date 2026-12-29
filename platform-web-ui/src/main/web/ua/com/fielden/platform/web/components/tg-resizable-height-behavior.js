import '/resources/polymer/@polymer/iron-icon/iron-icon.js';
import '/resources/polymer/@polymer/paper-styles/color.js';
import '/resources/images/tg-icons.js';

import { html } from '/resources/polymer/@polymer/polymer/lib/utils/html-tag.js';

import { TgDoubleTapHandlerBehavior } from '/resources/components/tg-double-tap-handler-behavior.js';
import { tearDownEvent, localStorageKey, getRelativePos, getFlattenedParentAnd } from '/resources/reflection/tg-polymer-utils.js';

/**
 * The styles of the icon that resizes the input of an editor.
 */
export const resizerStyles = html`
    <style>
        #resizer {
            position: absolute;
            bottom: 0;
            right: 0;
            z-index: 21;
            --iron-icon-fill-color: var(--paper-grey-600);
        }
        #resizer:hover {
            cursor: ns-resize;
        }
    </style>`;

/**
 * The icon that resizes the input of an editor, to be placed next to the input within the same positioned element.
 */
export const resizerTemplate = html`
    <iron-icon id="resizer" icon="tg-icons:resize-bottom-right" on-tap="_resetHeight" on-down="_makeInputUnselectable" on-up="_makeInputSelectable" on-track="_resizeInput" tooltip-text="Drag to resize<br>Double tap to reset height" hidden$="[[autoResize]]"></iron-icon>`;

const TgResizableHeightBehaviorImpl = {

    ready: function () {
        this._resetHeight = this._createDoubleTapHandler("_lastResizerTap", (e) => {
            localStorage.removeItem(this._generateKey());
            this.$.input.height = this.height;
        });
    },

    _resizeInput: function (event) {
        const target = event.target || event.srcElement;
        if (target === this.$.resizer && !this.autoResize) {
            switch (event.detail.state) {
                case 'start':
                    break;
                case 'track':
                    const prevHeight = parseInt(this.$.input.getHeight());
                    let newHeight = prevHeight + event.detail.ddy;
                    //Adjust height if mouse is out of the scroll container
                    const scrollContainer = this._getScrollingParent();
                    const mousePos = scrollContainer && getRelativePos(event.detail.x, event.detail.y, scrollContainer);
                    if (scrollContainer && mousePos) {
                        if (mousePos.y > scrollContainer.offsetHeight) {
                            newHeight += mousePos.y - scrollContainer.offsetHeight;
                        } else if (mousePos.y < 0) {
                            newHeight += mousePos.y;
                        }
                    }
                    //Adjust new height if it less then resizer icon or min height of this editor
                    if (newHeight < this.$.resizer.offsetHeight) {
                        newHeight = this.$.resizer.offsetHeight;
                    }
                    if (newHeight < parseInt(this.minHeight)) {
                        newHeight = parseInt(this.minHeight);
                    }
                    this.$.input.height = newHeight + "px";
                    //scroll if needed
                    if (scrollContainer && mousePos) {
                        if (mousePos.y > scrollContainer.offsetHeight || mousePos.y < 0) {
                            scrollContainer.scrollTop += newHeight - prevHeight;
                        }
                    }
                    break;
                case 'end':
                    this._saveHeight(this.$.input.getHeight());
                    break;
            }
        }
        tearDownEvent(event);
    },

    _getScrollingParent: function () {
        // Go through parent elements in the flattened tree, including going out from shadow DOM.
        return getFlattenedParentAnd(this, current => current.offsetHeight !== current.scrollHeight);
    },

    _makeInputUnselectable: function (e) {
        tearDownEvent(e);
        document.styleSheets[0].insertRule('* { cursor: ns-resize !important; }', 0); // override custom cursors in all application with resizing cursor
    },

    _makeInputSelectable: function (e) {
        tearDownEvent(e);
        if (document.styleSheets.length > 0 && document.styleSheets[0].cssRules.length > 0) {
            document.styleSheets[0].deleteRule(0);
        }
    },

    _saveHeight: function (height) {
        localStorage.setItem(this._generateKey(), height);
    },

    _readHeight: function () {
        return localStorage.getItem(this._generateKey());
    },

    _generateKey: function () {
        return localStorageKey(`${this.entityType}_${this.propertyName}_height`);
    }

};

/**
 * Lets users resize the input of an editor by dragging an icon, and remembers the height for the property.
 *
 * An editor with this behaviour:
 * - includes `resizerStyles` and `resizerTemplate` in its template;
 * - has properties `entityType`, `propertyName`, `height`, `minHeight` and `autoResize`, where the latter determines that the height cannot be changed;
 * - has an input, `$.input`, with property `height` and method `getHeight()`;
 * - uses `_readHeight()` for the initial height of the input.
 */
export const TgResizableHeightBehavior = [TgDoubleTapHandlerBehavior, TgResizableHeightBehaviorImpl];
