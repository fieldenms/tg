/**
 * How far a finger moves to the right for it to be a swipe, in pixels.
 */
export const SWIPE_DISTANCE = 64;

/**
 * How far a finger moves before it is clear whether it is moving sideways, in pixels.
 */
export const SLOP = 10;

/**
 * Determines whether `element` handles horizontal movements of a finger itself, as maps, splitters and title bars of dialogs do, which `touch-action` tells.
 */
const isDraggable = style => !['auto', 'manipulation'].includes(style.touchAction) && !/pan-(x|left|right)/.test(style.touchAction);

const isScrollable = (element, style) => ['auto', 'scroll'].includes(style.overflowX) && element.scrollWidth > element.clientWidth + 1; // sizes can be rounded differently

/**
 * Determines whether a movement to the right that starts with `event` is for what is under the finger, rather than a swipe over the element that listens to the event.
 *
 * This is so for anything that is dragged, that can scroll to the left, and that is an overlay.
 * What scrolls horizontally, such as a grid, and is at its beginning, can be swiped over only on the left side of the window.
 * Otherwise, one more movement than is necessary to scroll a grid back to its beginning would be a swipe.
 */
export const isForContent = function (event) {
    const isOnLeftSide = event.touches[0].clientX < window.innerWidth / 3;
    const path = event.composedPath();
    return path.slice(0, path.indexOf(event.currentTarget)).filter(node => node.nodeType === Node.ELEMENT_NODE).some(element => {
        const style = getComputedStyle(element);
        return element.scrollLeft > 0 || isDraggable(style) || !isOnLeftSide && isScrollable(element, style) || '_manager' in element; // as `IronOverlayManager` recognises overlays
    });
};

/**
 * Calls `listener` when a finger swipes to the right over `element`, where `isEnabled` tells whether swipes are of interest.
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
        start = event.touches.length === 1 && isEnabled() && !isForContent(event) ? { clientX, clientY } : null;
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
