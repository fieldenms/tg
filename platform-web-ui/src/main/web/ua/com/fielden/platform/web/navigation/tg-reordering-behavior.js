import { tearDownEvent, getRelativePos, scrollContainerIfPointNearTheEdge } from '/resources/reflection/tg-polymer-utils.js';
import { hideTooltip } from '/resources/components/tg-tooltip-behavior.js';
import { dropIndex } from '/resources/navigation/tg-navigation-model.js';

/**
 * The delay before the state of a drag is assigned, in milliseconds.
 * It is deferred, because it changes the appearance of the row, and changing the source of a drag synchronously within `dragstart` aborts the drag on WebKit (see #2819 and `tg-collectional-editor`).
 */
const DRAG_STATE_DELAY = 1;

/**
 * Returns the closest reorderable row that `event` originates from, optionally within `scope`.
 */
const rowOf = function (event, scope) {
    return event.composedPath().find(node => node.nodeType === Node.ELEMENT_NODE && node.hasAttribute('reorder-scope')
                                             && (scope === undefined || node.getAttribute('reorder-scope') === scope));
};

const indexOf = row => Number(row.getAttribute('reorder-index'));

/**
 * Reordering of rows by drag and drop with native HTML5 drag events, for elements that render their rows from data.
 * It follows `tg-collectional-editor`: the data is reordered rather than DOM nodes, as these belong to `dom-repeat`.
 *
 * Template contract:
 * - A row has attribute `reorder-scope`, which identifies the list that it belongs to, and attribute `reorder-index`, its index in that list.
 *   A row can be moved only within its list.
 *   Rows can contain the rows of another list, such as groups with their items.
 * - While the user touches the screen with a finger or a pen, a row has `draggable="true"`, as the browser starts a drag after a long press anywhere on it.
 *   While the user has a mouse, it is the drag handle within a row that has `draggable="true"`.
 *   `_calcRowDraggable` and `_calcHandleDraggable` provide these values.
 *   An element that has no handles makes its rows draggable with any pointer.
 * - A row does not let its text be selected, nor has a long-press menu, as both compete with a drag by touch.
 *
 * Attribute `touch` of the element tells that the pointer in use is not a mouse.
 * It is for what hovering would otherwise reveal, and should not change the size of rows, as it can change at the beginning of a tap.
 *
 * Methods to be implemented:
 * - `_moveRow(scope, from, to)` moves a row of a list for the time of the drag.
 * - `_commitOrder(scope)` accepts the order of the list, once the row has been dropped in another place.
 * - `_endReordering(event)` is called at the end of each drag, after `_commitOrder` if there was one, and otherwise restores the rows from the data.
 *
 * `_draggedRow`, an object with `scope` and `index` of the row being dragged, and `origin`, its index before the drag, can be used to render that row differently.
 */
export const TgReorderingBehavior = {

    properties: {

        /**
         * Determines whether the pointer in use is a finger or a pen rather than a mouse.
         * A device can have both, such as a laptop with a touch screen, and then this changes with every use of the other one.
         * Before either is used, the primary pointer of the device is assumed.
         */
        _touchInUse: {
            type: Boolean,
            value: () => window.matchMedia('(pointer: coarse)').matches,
            observer: '_touchInUseChanged'
        },

        /**
         * The row being dragged, or `null` if there is none.
         */
        _draggedRow: {
            type: Object,
            value: null
        }
    },

    listeners: {
        // A long press starts a drag well after `pointerdown`, so by then rows are as they should be for a drag by touch.
        'pointerdown': '_pointerUsed',
        'pointermove': '_pointerUsed',
        'dragstart': '_startReordering',
        'dragover': '_reorder',
        'drop': '_drop',
        'dragend': '_finishReordering'
    },

    created: function () {
        this._trackDrag = event => this._isDragWithin = event.composedPath().includes(this);
    },

    /**
     * The element that scrolls when a row is dragged near its top or bottom edge, if any.
     */
    _reorderingScrollContainer: function () {
        return null;
    },

    _pointerUsed: function (event) {
        this._touchInUse = event.pointerType !== 'mouse';
    },

    _touchInUseChanged: function (_touchInUse) {
        this.toggleAttribute('touch', _touchInUse);
    },

    _calcRowDraggable: function (_touchInUse) {
        return _touchInUse ? 'true' : 'false';
    },

    _calcHandleDraggable: function (_touchInUse) {
        return _touchInUse ? 'false' : 'true';
    },

    _isDraggedRow: function (scope, index, _draggedRow) {
        return !!_draggedRow && _draggedRow.scope === scope && _draggedRow.index === index;
    },

    _startReordering: function (event) {
        const target = event.composedPath()[0];
        const row = target.nodeType === Node.ELEMENT_NODE && target.getAttribute('draggable') === 'true' && rowOf(event);
        if (!row) {
            return;
        }
        hideTooltip();
        event.dataTransfer.effectAllowed = 'move';
        // Firefox does not start a drag without data.
        event.dataTransfer.setData('text/plain', '');
        const image = this._createDragImage(row, getRelativePos(event.clientX, event.clientY, row));
        event.dataTransfer.setDragImage(image.element, image.x, image.y);
        this._isDragByTouch = this._touchInUse;
        this._isDragWithin = true;
        window.addEventListener('dragover', this._trackDrag, true);
        // The timer is retained, so that the assignment can be cancelled if the drag ends before it.
        this._dragStateTimer = setTimeout(() => {
            this._dragStateTimer = null;
            this._draggedRow = { scope: row.getAttribute('reorder-scope'), index: indexOf(row), origin: indexOf(row) };
        }, DRAG_STATE_DELAY);
    },

    _reorder: function (event) {
        if (!this._draggedRow) {
            return;
        }
        // This accepts the drop, wherever it is in this element: the row has already been moved to the place where it goes.
        tearDownEvent(event);
        const { scope, index } = this._draggedRow;
        const row = rowOf(event, scope);
        if (row && indexOf(row) !== index) {
            const rect = row.getBoundingClientRect();
            const newIndex = dropIndex(index, indexOf(row), event.clientY < rect.top + rect.height / 2);
            if (newIndex !== index) {
                this._moveRow(scope, index, newIndex);
                this._draggedRow = { ...this._draggedRow, index: newIndex };
            }
        }
        const scrollContainer = this._reorderingScrollContainer();
        if (scrollContainer) {
            scrollContainerIfPointNearTheEdge(scrollContainer, event.clientY);
        }
    },

    _drop: function (event) {
        if (this._draggedRow) {
            tearDownEvent(event);
            this._acceptOrder();
        }
    },

    /**
     * Accepts the order if the row has been moved.
     * Saving an order that has not been changed would fix the default one, so that new menu items would no longer appear in their default places.
     */
    _acceptOrder: function () {
        if (this._draggedRow.index !== this._draggedRow.origin) {
            this._commitOrder(this._draggedRow.scope);
        }
    },

    /**
     * Clears the state of a drag.
     * This is done on every `dragend`, whether or not there was a drop, so that nothing outlives the drag.
     *
     * Safari on iPhones ends a drag without `drop` (see #2819).
     * A drag by touch can only be cancelled by lifting the finger elsewhere, so if it ends over this element, the order that is shown is what the user wants.
     * If there was a drop, `_draggedRow` is either empty, or has not been moved.
     */
    _finishReordering: function (event) {
        window.removeEventListener('dragover', this._trackDrag, true);
        if (this._dragStateTimer) {
            clearTimeout(this._dragStateTimer);
            this._dragStateTimer = null;
        }
        if (this._draggedRow && this._isDragByTouch && this._isDragWithin) {
            this._acceptOrder();
        }
        this._removeDragImage();
        this._draggedRow = null;
        this._endReordering(event);
    },

    /**
     * Creates the drag image of `row` as a copy of it without its transform, which WebKit disregards when it draws a drag image.
     * In a drag by touch, the image is centred on the touch point rather than placed by its hot spot, so for such a drag the copy is placed in a container that has the grab point at its centre.
     * See `tg-collectional-editor._createDragImage` for the details.
     *
     * The copy is added to this element, so that it has the same style as the row, and is placed off-screen.
     * Icons within a row need to be specified by attributes for the copy to have them.
     */
    _createDragImage: function (row, grabPos) {
        this._removeDragImage();
        const { width, height } = row.getBoundingClientRect();
        const copy = row.cloneNode(true);
        copy.removeAttribute('reorder-scope');
        Object.assign(copy.style, { transform: 'none', position: 'absolute', boxSizing: 'border-box', margin: 0, width: `${width}px`, height: `${height}px` });

        const left = this._touchInUse ? Math.max(grabPos.x, width - grabPos.x) - grabPos.x : 0;
        const top = this._touchInUse ? Math.max(grabPos.y, height - grabPos.y) - grabPos.y : 0;
        Object.assign(copy.style, { left: `${left}px`, top: `${top}px` });

        const image = document.createElement('div');
        image.classList.add('drag-image');
        Object.assign(image.style, {
            position: 'fixed', top: 0, left: '-100000px', background: 'transparent', pointerEvents: 'none',
            width: `${this._touchInUse ? 2 * (left + grabPos.x) : width}px`,
            height: `${this._touchInUse ? 2 * (top + grabPos.y) : height}px`
        });
        image.appendChild(copy);
        this.shadowRoot.appendChild(image);
        image.offsetHeight; // forces layout for engines that draw the image synchronously within `setDragImage`
        this._dragImage = image;
        return { element: image, x: left + grabPos.x, y: top + grabPos.y };
    },

    _removeDragImage: function () {
        if (this._dragImage) {
            this._dragImage.remove();
            this._dragImage = null;
        }
    }
};
