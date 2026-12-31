import { TgReflector } from '/app/tg-reflector.js';

export const SCROLL_THRESHOLD = 20;

/**
 * Generates the unique identifier.
 */
export function generateUUID () {
    return crypto.randomUUID(); // this API is only present in secure (https://) contexts (or at localhost)
};

/**
 * Returns the first entity type and it's property path that lies on path of property name and entity
 */
export function getFirstEntityTypeAndProperty (entity, propertyName) {
    const reflector = new TgReflector();
    if (entity && propertyName) {
        //The type might have been overriden that's why it should be called using prototype
        const entityType = entity.constructor.prototype.type.call(entity);
        let currentProperty = propertyName;
        let currentType = entityType.prop(propertyName).type();
        while (!(currentType instanceof reflector._getEntityTypePrototype())) {
            const lastDotIndex = currentProperty.lastIndexOf(".");
            currentProperty = lastDotIndex >= 0 ? currentProperty.substring(0, lastDotIndex) : "";
            currentType = currentProperty ? entityType.prop(currentProperty).type() : entityType;
        }
        return [
            calculateEntityType(entity.get(currentProperty), reflector)
                // For empty unions, take the type from first union sub-property.
                // This is to be able to start opening the master with 'There is nothing to open' toast message.
                || currentType.isUnionEntity() && currentType.prop(currentType.unionProps()[0]).type()
                // Otherwise, fallback to 'currentType' as usual.
                || currentType,
            // Even for unions, leave the `currentProperty` as is.
            // See `tg-ui-action._createContextHolderForAction` for more details.
            currentProperty
        ];
    } else if (entity) {
        return [calculateEntityType(entity, reflector), propertyName];
    }
};

/**
 * Local function that calculates the actual type of given entity.
 * It returns the type that was carried by property in synthetic entity.
 * Or the type of union active entity.
 * Or exact type of given entity.
 * 
 * @param {Object} entity - the entity which type should calculated
 * @param {Object} reflector - type reflection object that contains the information about the entity types in tg application
 * @returns The object that represents the type of given entity
 */
function calculateEntityType(entity, reflector) {
    const entityType = entity && entity.constructor.prototype.type.call(entity);
    return (entityType &&
        (
            // For synthesised "unions", take the type from '@EntityTypeCarrier' property.
            entityType.entityTypeCarrierName() && reflector.getType(entity.get(entityType.entityTypeCarrierName()))
            // For standard unions, take the type from non-empty active entity.
            || entityType.isUnionEntity() && entity._activeEntity() && entity._activeEntity().constructor.prototype.type.call(entity._activeEntity())
        )
    ) || entityType;
}

/**
 * Returns the first entity type that lies on path of property name and entity.
 */
export function getFirstEntityType (entity, propertyName) {
    return getFirstEntityTypeAndProperty(entity, propertyName)[0];
};

/**
 * Removes all Light DOM children from Polymer 'element'.
 */
export function _removeAllLightDOMChildrenFrom (element) {
    while (element.firstChild) {
        element.removeChild(element.lastChild);
    }
};

/**
 * Returns the x and y coordinates relative to the specified container.
 * If no container is provided, the point with the given x and y coordinates is returned as is.
 */
export function getRelativePos (x, y, container) {
    if (container) {
        const containerRect = container.getBoundingClientRect();
        return {x: x - containerRect.left, y: y - containerRect.top};
    }
    return {x: x, y: y};
};

/**
 * Returns the horizontal offset for a dropdown of `width`, which is aligned with the right edge of `target`.
 * If there is not enough space to the left of that edge, as on phones, the dropdown is moved to the right, so that it fits into the window.
 */
export const offsetWithinWindow = function (target, width) {
    const margin = 8;
    return Math.min(0, target.getBoundingClientRect().right - Math.min(margin + width, window.innerWidth - margin));
};

/**
 * Scrolls the given container up or down if the y-coordinate is near the top or bottom edge of the scrollable area.
 */
export function scrollContainerIfPointNearTheEdge(scrollContainer, y) {
    const relPos = getRelativePos(0, y, scrollContainer);
    if (scrollContainer && scrollContainer.offsetHeight !== scrollContainer.scrollHeight) { // scroll container has scrollbar and is scrollable
        if (relPos.y < SCROLL_THRESHOLD) { // mouse is close to the top edge
            const scrollDistance = Math.min(SCROLL_THRESHOLD - relPos.y, scrollContainer.scrollTop);
            if (scrollDistance > 0) { // if scrollbar is not on the top then scroll to the top
                scrollContainer.scrollTop -= scrollDistance;
            }
        } else if (relPos.y > scrollContainer.offsetHeight - SCROLL_THRESHOLD) { // mouse is close to the bottom edge
            const scrollDistance = Math.min(relPos.y - scrollContainer.offsetHeight + SCROLL_THRESHOLD, scrollContainer.scrollHeight - scrollContainer.scrollTop - scrollContainer.offsetHeight);
            if (scrollDistance > 0) { // if scrollbar is not on the bottom then scroll to the bottom
                scrollContainer.scrollTop += scrollDistance;
            }
        }
    }
}

/**
 * This method prevents event from further bubbling.
 */
export function tearDownEvent (e) {
    if (e) {
        if (e.stopPropagation) e.stopPropagation();
        if (e.preventDefault) e.preventDefault();
        e.cancelBubble = true;
        e.returnValue = false;
    }
};

/**
 * Makes color lighter or darker depending on whether lum parameter is greater or less then 0.
 */
export function shadeColor (hex, lum) {
    if (hex != null) {
        hex = String(hex).replace(/[^0-9a-f]/gi, '');
        if (hex.length < 6) {
            hex = hex[0] + hex[0] + hex[1] + hex[1] + hex[2] + hex[2];
        }
        lum = lum || 0;
        var c, i, rgb = "#";
        for (i = 0; i < 3; i++) {
            c = parseInt(hex.substr(i * 2, 2), 16);
            c = Math.round(Math.min(Math.max(0, c + (c * lum)), 255)).toString(16);
            rgb += ("00" + c).substr(c.length);
        }
        return rgb;
    } else {
        return hex;
    }
};

/**
 * Returns true if the descendant has the parent as an ancestor, otherwise returns false.
 */
export function isInHierarchy (parent, descendant) {
    let current = descendant;
    while (current && current !== parent) {
        current = current.parentElement || current.getRootNode().host;
    }
    return !!current;
};

/**
 * Returns true if the descendant has the parent as an ancestor in the flattened tree, otherwise returns false.
 * In the flattened tree, a slotted element is within the slot that it is assigned to.
 * Unlike 'isInHierarchy', it holds for an element that is slotted into the parent.
 * An example is a property action of a master component in the toolbar of the component.
 */
export function isInFlattenedHierarchy (parent, descendant) {
    return !!getFlattenedParentAnd(descendant, current => current === parent);
};

export function getParentAnd(element, predicate) {
    let current = element;
    while (current && !predicate(current)) {
        current = current.parentElement || current.getRootNode().host;
    }
    return current;
}

/**
 * Returns 'element' or its nearest ancestor in the flattened tree for which 'predicate' holds.
 * It returns a falsy value if there is none.
 * In the flattened tree, a slotted element is within the slot that it is assigned to.
 * In 'getParentAnd', it is within its parent element instead.
 */
export function getFlattenedParentAnd(element, predicate) {
    let current = element;
    while (current && !predicate(current)) {
        current = current.assignedSlot || current.parentElement || current.getRootNode().host;
    }
    return current;
}

/**
 * Returns 'element' or its nearest ancestor in the flattened tree whose content can be scrolled vertically.
 * It returns a falsy value if there is none.
 * An element can have different heights without being able to scroll, such as an inline element in Safari, where its 'scrollHeight' is 0.
 */
export function getScrollingParent(element) {
    return getFlattenedParentAnd(element, current => current.scrollHeight > current.clientHeight && ['auto', 'scroll'].includes(getComputedStyle(current).overflowY));
}

/**
 * Determines whether 'element' of 'container' is inert, as are the elements of a blocked master component.
 * These elements cannot be focused.
 * It checks whether 'element' or any of its ancestors up to 'container' in the flattened tree is inert.
 * These ancestors include the hosts of shadow roots and the slots of slotted elements.
 * This is because the browser makes inert the elements within an inert element in the flattened tree.
 */
export function isInert(element, container) {
    const inertOrContainer = getFlattenedParentAnd(element, current => current === container || current.inert);
    return !!inertOrContainer && inertOrContainer.inert === true;
}

export function getActiveParentAnd(predicate) {
    return getParentAnd(deepestActiveElement(), predicate);
}

export function allDefined (args) {
    const convertedArgs = [...args];
    for (let i = 0; i < convertedArgs.length; i++) {
        if (convertedArgs[i] === undefined) {
            return false;
        }
    }
    return true;
}

/**
 * Finds deepest active element including those inside Shadow root children of custom web components starting lookup from non-empty 'element'.
 * 
 * @param element -- non-empty active element (sometimes <body> or 'null' if there is no focused element), that could be activeElement
 *  on its own or its shadowRoot can contain more granular activeElement inside.
 */
const _deepestActiveElementOf = function (element) {
    if (element && element.shadowRoot && element.shadowRoot.activeElement) {
        return _deepestActiveElementOf(element.shadowRoot.activeElement);
    } else {
        return element;
    }
};

/**
 * Finds deepest active element including those inside Shadow root children of custom web components starting lookup from document.activeElement.
 */
export const deepestActiveElement = function () {
    return _deepestActiveElementOf(document.activeElement);
};

/**
 * Returns a pair of { short: ..., extended: ... } messages, associated with the 'result'.
 * The 'result' may be of type Result, Warning or Informative (java).
 * 
 * 'result' message should never be 'null' (see Result.getMessage()), except the case where java's NPE was causing failure Result -- in this case we return 'Null pointer exception' for both short and extended messages.
 * If Result was constructed with single message, it will be used for both short and extended messages.
 * Otherwise we do splitting by <extended/> part (and try to be smart if there are missing parts before or after <extended/>).
 */
export const resultMessages = function (result) {
    if (result.message === null) {
        const npeMsg = 'Null pointer exception';
        return {
            short: npeMsg,
            extended: npeMsg
        };
    }
    if (result.message) { // non-empty string
        const messages = result.message.split('<extended/>');
        const shortMessage = messages[0] || messages[1]; // return exact message before <extended/>, only if non-empty; otherwise return ext message; or whole message if there is no <extended/> part
        return {
            short: shortMessage,
            extended: messages[1] || shortMessage // return exact message after <extended/>, only if non-empty; otherwise return short message; or whole message if there is no <extended/> part
        };
    }
    // only '' value are possible here (inside Result / Exception deserialised instances);
    // however, the method may be used for some artificial values from Web UI;
    // just return the same empty '' or undefined in both short / extended parts -- delegate further
    return { 
        short: result.message,
        extended: result.message
    };
};

/**
 * The selector for focusable elements.
 */
export const FOCUSABLE_ELEMENTS_SELECTOR = 'a[href], area[href], input, select, textarea, button, iframe, object, embed, [tabindex="0"], [contenteditable]';

/**
 * The class that can be used like an entity for entity grid inspector or any other place.
 */
export class EntityStub {

    constructor(id) {
        this['id'] = id;
    }

    get(prop) {
        if (prop === '') { // empty property name means 'entity itself'
            return this;
        }
        const dotIndex = prop.indexOf(".");
        if (dotIndex > -1) {
            var first = prop.slice(0, dotIndex);
            var rest = prop.slice(dotIndex + 1);
            var firstVal = this[first];
            if (firstVal === null) {
                return null;
            }
            return firstVal.get(rest);
        }
        return this[prop];
    }

    set(property, value) {
        this[property] = value;
    }

    propType (name) {
        return null;
    }

    type() {
        const self = this;
        return {
            prop: (name) => {
                return {
                    type: () => self.propType(name),
                    scale: () => 0,
                    trailingZeros: () => true,
                    displayAs: () => ""
                }
            }
        }
    }

    prop(propName) {
        return {
            validationResult: () => null
        }
    }
};

/**
 * Finds the closest parent to startFrom element which can be focused.
 * 
 * @param {HTMLElement} startFrom - the element to start search from.
 * @param {HTMLElement} orElse - the element to which is returned if key event target wasn't found.
 * @param {Function} doDuringSearch - custom function that allows to perform some tasks during search it receives currently inspected HTMLElement. 
 * @returns The closest parent to startFrom element with tabindex equal to 0. 
 */
export const getKeyEventTarget = function (startFrom, orElse, doDuringSearch) {
    let parent = startFrom;
    while (parent && parent.getAttribute('tabindex') !== '0') {
        if (typeof doDuringSearch === 'function') {
            doDuringSearch(parent);
        }
        parent = parent.parentElement || parent.getRootNode().host;
    }
    return parent || orElse;
}

/**
 * Returns true if specified text contains html tags which are not allowed to be inserted as html text. 
 *  
 */
export const containsRestrictedTags = function (htmlText) {
    const offensiveTag = new RegExp('<html|<body|<script|<img', 'mi');
    return offensiveTag.exec(htmlText) !== null;
}

/// Device profiles supported by the application.
///
/// The values must stay equal to the names of `ua.com.fielden.platform.web.interfaces.DeviceProfile` constants.
/// The server resolves a request's profile by comparing the `Device-Profile` header against them.
/// Renaming a value here therefore makes every request resolve to `DESKTOP`, with a warning logged by the server.
///
const DeviceProfile = Object.freeze({
    MOBILE: 'MOBILE',
    DESKTOP: 'DESKTOP'
});

/// Name of the request header that carries the resolved device profile to the server.
/// Server-side counterpart is `AbstractWebResource.DEVICE_PROFILE_HEADER`.
///
export const DEVICE_PROFILE_HEADER = 'Device-Profile';

/// Short screen edge, in CSS pixels, below which a touch-operated device is classified as a phone.
///
/// Matches Android's `sw600dp` boundary, which Chrome also uses to tell a phone from a tablet.
/// Phones sit below it (up to about 430) and iPads above it (from 744), but many 7–8″ Android tablets sit on it, at about 600.
/// On Android, the OS Display size setting moves the short edge, so such a tablet can resolve to `MOBILE` from the next page load.
/// Applications commonly set `minTabletWidth` to the same value, so that in portrait the mobile layout applies exactly to `MOBILE` devices.
///
const MOBILE_MAX_SHORT_EDGE = 600;

/// Device profile of this client application, resolved on first access.
///
let _deviceProfile;

/// Returns the device profile of this client application -- one of the `DeviceProfile` values.
/// It is resolved from hardware capabilities on first access and cached for the lifetime of the page.
///
/// Caching is what makes the value usable as an identity: it is sent to the server with every request issued through
/// `_requestHeaders` and, on the server, selects the main menu and namespaces Entity Centre configurations.
/// Were it recomputed, moving the window to a display of a different size could change it mid-session.
///
/// The two conditions below do one job each.
/// A coarse pointer means the device has a touch screen, which excludes desktops and laptops without one.
/// The short screen edge then separates a phone from a tablet, which is touch-operated as well but large enough for the full application.
/// Touchscreen laptops and 2-in-1s also have a coarse pointer, so only the short edge classifies them;
/// at high display scaling it falls below 600 (e.g. 540 for a 1080p panel at 200%), and they resolve to `MOBILE`.
///
/// `screen` is used rather than `window.innerWidth`, because the viewport changes with resizing, split-screen and browser chrome.
/// Taking the smaller of the two screen dimensions makes the result orientation-invariant.
///
export const deviceProfile = function () {
    if (_deviceProfile === undefined) {
        const coarsePointer = window.matchMedia('(any-pointer: coarse)').matches;
        const shortEdge = Math.min(window.screen.width, window.screen.height);
        _deviceProfile = coarsePointer && shortEdge < MOBILE_MAX_SHORT_EDGE ? DeviceProfile.MOBILE : DeviceProfile.DESKTOP;
    }
    return _deviceProfile;
};

/**
 * Assigns `htmlText` to `element`, as markup, or as plain text if it contains restricted tags.
 * Such markup then becomes visible instead of being rendered, which makes an attempted injection evident.
 * This is the way to assign caller-supplied or server-supplied markup, rather than assigning `innerHTML` directly.
 */
export const setHtmlOrText = function (element, htmlText) {
    if (containsRestrictedTags(htmlText)) {
        element.textContent = htmlText;
    } else {
        element.innerHTML = htmlText;
    }
};

/// Returns `true` if client application was loaded on a phone, `false` otherwise (see `AbstractWebResource` and `DeviceProfile` for more details).
///
/// The same profile is sent to the server in the `Device-Profile` header with every request issued through
/// `_requestHeaders`, so the server resolves the profile the client assumes.
/// There are two device profiles, which makes this a phone-or-not question rather than a device-type one:
/// tablets are large enough for the full application and are not mobile apps.
///
/// It is very important not to confuse this function with MOBILE / TABLET / DESKTOP layouts (`tg-tile-layout`, `tg-flex-layout`).
/// These three layout modes can be used in the desktop application when resizing application window.
/// Two of these modes can be used for the mobile application: MOBILE / TABLET.
/// TABLET is activated commonly when landscape orientation is used for mobile device.
///
export const isMobileApp = function () {
    return deviceProfile() === DeviceProfile.MOBILE;
};

/**
 * Determines whether iPhone specific browser is used for rendering this client application. This could be Safari, Chrome for iOS, Opera Mini (iOS WebKit), Firefox for iOS.
 * See https://deviceatlas.com/blog/mobile-browser-user-agent-strings for more details.
 */
export const isIPhoneOs = function () {
    return window.navigator.userAgent.includes('iPhone OS');
};

/**
 * Determines whether the client is running on an iPad device.
 * Works for both pre-iPadOS 13 (UA contains "iPad") and iPadOS 13+ (desktop-class UA).
 */
export const isIPadOs = function () {
    // iPad before iPadOS 13:
    return window.navigator.userAgent.includes('iPad')
        // iPadOS 13+ identifies as Mac but has touch support
        || window.navigator.platform === 'MacIntel' && window.navigator.maxTouchPoints > 1;
};

/**
 * Determines whether the client is running on an iPhone or an iPad, where a swipe from the left edge of the screen goes back, and one from the right edge goes forward.
 */
export const isIos = () => isIPhoneOs() || isIPadOs();

/**
 * Determines whether the menu is on the right, which leaves the left side for going back, as is customary on iPhones.
 * Module pages of the classic navigation and dialogs with a menu are laid out in the same way there.
 */
export const isMenuOnRight = () => isMobileApp() && isIPhoneOs();

/**
 * Determines whether the browser runs on macOS, or on iPadOS, which identifies itself as macOS and has the same keys.
 */
export const isMacOs = function () {
    return window.navigator.platform === 'MacIntel';
};

/**
 * Determines whether the browser is Safari running on macOS.
 */
export const isMacSafari = function () {
    const ua = window.navigator.userAgent;
    const isMac = isMacOs();
    const isSafari = /Safari/.test(ua) && !/(Chrome|CriOS|Chromium|Edg)/.test(ua);
    return isMac && isSafari;
};

/**
 * Determines whether device's browser supports touch events.
 * This is different from whether the device has a touchscreen. However, if true, it means that device has touchscreen in most cases.
 *
 * There are some devices without 'ontouchstart', but may have window.TouchEvent (e.g. Leaflet checks this).
 * Other devices without 'ontouchstart' may have navigator.[m/msM]axTouchPoints > 0 and that will indicate the presence of touch support.
 * But still, `'ontouchstart' in window` check provides a good balance and works in Android smartphones and iOs/iPadIs devices.
 * Also, Polymer 3 iron-overlay-manager and our insertion points / custom action dialogs use this check for assigning onCaptureClick events to bring overlay to front.
 *
 * Note: it may be desirable to move fully to Pointer Events instead of Mouse / Touch events.
 * They are now fully supported almost everywhere (https://caniuse.com/pointer).
 *
 * @see #2313 Touch devices: Drag and Drop (https://github.com/fieldenms/tg/issues/2323)
 */
export const isTouchEnabled = function () {
    return 'ontouchstart' in window;
};

export const doWhenDimentionsAttainedAnd = function (self, conditionFun, doFun, time) {
    conditionFun.bind(self);
    doFun.bind(self);
    self.async(function () {
        if (self.offsetWidth && self.offsetHeight && conditionFun()) {
            doFun();
        } else {
            doWhenDimentionsAttainedAnd(self, conditionFun, doFun, 100);
        }
    }, time);
};

/**
 * Replaces all triangular brackets with appropriate html sign.
 * 
 * @param {String} text - the text with html tags 
 * @returns 
 */
export const escapeHtmlText = function(text) {
    const searchFor = [/</g, />/g];
    const replaceWith = ['&lt;', '&gt;'];
    let escapedStr = text;
    searchFor.forEach((search, i) => {
        escapedStr = escapedStr.replace(search, replaceWith[i]);
    });
    return escapedStr;
};

/**
 * Returns name of currently authenticated user.
 */
const _userName = function () {
    const appTemplate = document.body.querySelector('tg-app-template');
    return appTemplate && appTemplate.menuConfig && appTemplate.menuConfig.userName;
};

/**
 * Returns generated key for local storage to save and retrieve data.
 * 
 * @param {String} subject - subject that identifies concrete type of custom data to be persisted (e.g. *_...Person_1920x1200_height, *_...MiWorkBoardMain_leftSplitterPosition etc.)
 */
export const localStorageKey = function (subject) {
    return `${_userName()}_${subject}`;
};

/**
 * Returns entity centre generated key for local storage to save and retrieve data.
 *
 * @param {String} miType - menu item type of the centre
 * @param {String} subject - subject that identifies concrete type of custom data to be persisted (e.g. *_...MiWorkBoardMain_topInsertionPointOrder, *_...MiWorkBoardMain_leftSplitterPosition etc.)
 */
export const localStorageKeyForCentre = function (miType, subject) {
    return localStorageKey(`${miType}_${subject}`);
};

/**
 * Creates simple dummy entity to bind it to entity master
 */
export const createStubBindingEntity = function (typeName, customPropObject, propDefinition) {
    const reflector = new TgReflector();
    const fullEntityType = reflector.getEntityPrototype();
    fullEntityType.compoundOpenerType = () => null;

    const fullEntity = reflector.newEntityEmpty();

    fullEntity.get = prop => {
        if (prop === '') { // empty property name means 'entity itself'
            return fullEntity;
        }
        return fullEntity[prop];
    };
    fullEntity._type = fullEntityType;
    fullEntity.id = -1;
    fullEntity.version = 0;
    Object.keys(customPropObject).forEach(key => {
        fullEntity[key] = customPropObject[key].value;
    });
    
    const bindingView = reflector.newEntityEmpty();
    bindingView['id'] = -1;
    bindingView['version'] = 0;
    bindingView['@@touchedProps'] = {
        names: [],
        values: [],
        counts: []
    };
    bindingView['@@origin'] = fullEntity;
    Object.keys(customPropObject).forEach(key => {
        bindingView[key] = customPropObject[key].value;
        bindingView[`@${key}_editable`] = customPropObject[key].editable;
    });
    bindingView.get = prop => {
        if (prop === '') { // empty property name means 'entity itself'
            return bindingView;
        }
        return bindingView[prop];
    };

    const EntityType = reflector._getEntityTypePrototype();
    const bindingViewType = new EntityType({key: typeName});
    bindingViewType.prop = propDefinition;
    bindingView._type = bindingViewType;
    return bindingView;
};

/// Tells whether `state` belongs to a history entry that an application has numbered, and has therefore already recorded its history infrastructure for.
///
/// A fresh navigation lands on an entry that carries no state of an application, so that infrastructure has to be recorded.
/// A reload lands on an entry that carries `currIndex`, with all of that infrastructure still below it.
///
/// `currIndex` of the `/` entry is `0`, which is why a number is tested for rather than truthiness.
/// `<iron-location>` records an entry with `pushState({})` before `tg-app-template` numbers it, which is why a `state` without `currIndex` counts as not numbered.
///
/// @param {Object} state - the `state` object of a history entry, `null` for an entry that carries none
///
export const isHistoryEntryNumbered = function (state) {
    return !!state && typeof state.currIndex === 'number';
};

/// Rewrites the URI of the current history entry, keeping its state, and makes `<app-location>` re-read it.
///
/// No new history entry is recorded, so `tg-app-template` must not renumber the current one.
/// `avoidStateAdjusting` conveys that to its `location-changed` listener.
/// The event itself is still required, as it is the only way to inform `<app-location>` of a manual rewrite.
/// It also keeps the rewritten URI editable in an address bar, so that editing it back triggers a page change.
///
/// @param {String} uri - the URI to become the one of the current history entry
///
export const rewriteHistoryEntryUri = function (uri) {
    window.history.replaceState(window.history.state, '', uri);
    window.dispatchEvent(new CustomEvent('location-changed', { detail: { avoidStateAdjusting: true } }));
};
/**
 * The longest time that `rippleFaded` waits for a ripple, in milliseconds.
 * A ripple that is held down, as on keyboard focus of elements with `PaperInkyFocusBehavior`, does not fade until it is released.
 */
const RIPPLE_FADE_LIMIT = 1000;

/**
 * Returns a promise that resolves once the ripple of `element`, e.g. a `paper-button` that has just been tapped, has faded, or after `RIPPLE_FADE_LIMIT`, whichever comes first.
 * It resolves at once if `element` has no ripple that is animating.
 *
 * An action that stops the page, such as a reload with the confirmation of the browser, should wait for it, as the ripple would otherwise freeze midway while the page is stopped.
 * The ripple of `PaperRippleBehavior` fires `transitionend` once it has faded.
 *
 * @param {Element} element - an element that may have a ripple, as `PaperRippleBehavior` provides
 */
export const rippleFaded = function (element) {
    const ripple = element && typeof element.hasRipple === 'function' && element.hasRipple() ? element.getRipple() : null;
    if (!ripple || !ripple.animating) {
        return Promise.resolve();
    }
    return new Promise(resolve => {
        const finish = () => {
            clearTimeout(limit);
            ripple.removeEventListener('transitionend', faded);
            resolve();
        };
        const faded = () => {
            if (!ripple.animating) {
                finish();
            }
        };
        const limit = setTimeout(finish, RIPPLE_FADE_LIMIT);
        ripple.addEventListener('transitionend', faded);
    });
};
