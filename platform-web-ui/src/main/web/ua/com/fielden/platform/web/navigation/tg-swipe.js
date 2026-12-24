/**
 * How far a finger moves to the right for it to be a swipe, in pixels.
 */
export const SWIPE_DISTANCE = 64;

/**
 * A swipe starts at most this far from the left side of the window, in pixels.
 */
export const SWIPE_AREA = 100;

/**
 * How far a finger moves before it is clear whether it is moving sideways, in pixels.
 */
export const SLOP = 10;

/**
 * Determines whether `element` handles horizontal movements of a finger itself, as maps, splitters and title bars of dialogs do, which `touch-action` tells.
 */
const isDraggable = style => !['auto', 'manipulation'].includes(style.touchAction) && !/pan-(x|left|right)/.test(style.touchAction);

/**
 * Determines whether a movement to the right that starts with `event` is for what is under the finger, rather than a swipe over the element that listens to the event.
 *
 * This is so for anything that is dragged, that can scroll to the left, such as a grid, and that is an overlay.
 */
export const isForContent = function (event) {
    const path = event.composedPath();
    return path.slice(0, path.indexOf(event.currentTarget)).filter(node => node.nodeType === Node.ELEMENT_NODE).some(element =>
        element.scrollLeft > 0 || isDraggable(getComputedStyle(element)) || '_manager' in element); // as `IronOverlayManager` recognises overlays
};

/**
 * Calls `listener` when a finger swipes to the right from the left side of `element`, which takes the whole window, where `isEnabled` tells whether swipes are of interest.
 *
 * The listeners of touch events are passive, so that they do not delay scrolling.
 * Therefore a swipe is recognised while the browser could be scrolling, and has to be nearly horizontal.
 * Components that handle a touch themselves and do not let it propagate, such as charts, are not affected.
 */
export const addRightSwipeListener = function (element, isEnabled, listener) {
    let start = null;
    const abandon = () => start = null;
    const options = { passive: true };
    element.addEventListener('touchstart', event => {
        const { clientX, clientY } = event.touches[0];
        start = event.touches.length === 1 && clientX <= SWIPE_AREA && isEnabled() && !isForContent(event) ? { clientX, clientY } : null;
    }, options);
    element.addEventListener('touchmove', event => {
        if (start) {
            const right = event.touches[0].clientX - start.clientX, vertical = Math.abs(event.touches[0].clientY - start.clientY);
            if (right < -SLOP || vertical > Math.max(SLOP, right / 2)) {
                abandon();
            } else if (right >= SWIPE_DISTANCE) {
                abandon();
                listener();
            }
        }
    }, options);
    element.addEventListener('touchcancel', abandon, options);
};
