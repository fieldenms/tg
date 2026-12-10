import '/resources/polymer/@polymer/polymer/lib/elements/custom-style.js';
import { L } from '/resources/gis/leaflet/leaflet-lib.js';
import { createStyleModule as createStyles } from '/resources/polymer/lib/tg-style-utils.js';

export {
    /**
     * @deprecated since version 2.0.0 -- use 'tg-style-utils.createStyleModule' instead
     *
     * Creates style module with concrete 'moduleId' that can later be included using <style include='module-id'></style> into shadow DOM of some target element.
     * 
     * @param moduleId -- a name of style module being created
     * @param styleStrings -- a couple of style strings to be concatenated into the style module
     */
    createStyleModule
} from '/resources/polymer/lib/tg-style-utils.js';

/**
 * There are feautures of two types: 
 * 1) features derived from real entities (Message etc.)
 * 2) virtual features (Summary_Message etc.)
 * 
 * This method returns the feature type as a string to be able to differentiate different types of features.
 */
export const _featureType = function (feature) {
    return (typeof feature.properties !== 'undefined' && typeof feature.properties._featureType !== 'undefined') ? feature.properties._featureType : (feature.constructor.prototype.type.call(feature))._notEnhancedSimpleClassName();
};

/**
 * Fits all markers / layers into view by zooming and panning them in the map.
 * 
 * @param map -- the map in which all features are about to be fitted
 * @param markerClusterGroup -- default overlay for which the children will be fitted to bounds
 */
export const fitToBounds = function (map, markerClusterGroup) {
    window.setTimeout(function () {
        if (markerClusterGroup.getBounds().isValid()) { // marker cluster group can have no real objects and its bounds would be invalid -- do nothing in that case
            map.fitBounds(markerClusterGroup.getBounds());
        }
    }, 1);
}

/**
 * Dynamically append style modules to element's Shadow DOM (do it in 'ready' callback or later).
 *
 * @param element -- web component with already initialised Shadow DOM, where styles will be inserted
 * @param styleModuleNames -- name[s] of style module[s] to be inserted to the 'element'; need[s] to be imported prior to the usage
 * @returns the appended 'custom-style' element, so that the styles can be removed
 */
export const appendStylesTo = function (element, ...styleModuleNames) {
    const styleWrapper = document.createElement('custom-style');
    const style = document.createElement('style');
    style.setAttribute('include', styleModuleNames.join(' '));
    styleWrapper.appendChild(style);
    element.shadowRoot.appendChild(styleWrapper);
    return styleWrapper;
};

/// The class and the icon of the check icon, which shows value `true` in popups.
///
const BOOL_TRUE_ICON_CLASS = 'bool-true-icon', BOOL_TRUE_ICON = 'icons:check';

/// Styles common to the maps of centres and masters, which follow the Leaflet styles.
/// The map has the font of the application, and its zoom buttons have the monospace font of the application.
/// The check icon of popups has the size of their text.
///
const tgGisCommonStyles = `
    .leaflet-container {
        /*
         * Was '"Helvetica Neue", Arial, Helvetica, sans-serif' in leaflet.css.js.
         * Changed it to be exactly as in index.html.
         */
        font-family: 'Roboto', 'Helvetica Neue', Helvetica, Arial, sans-serif;
    }
    .leaflet-control-zoom-in,
    .leaflet-control-zoom-out {
        /*
         * Was 'bold 18px 'Lucida Console', Monaco, monospace' in leaflet.css.js.
         * Changed it to use 'Roboto Mono' instead with previous fonts as a fallback.
         * This ensures slightly more consistent L&F for +/- buttons.
         */
        font: bold 18px 'Roboto Mono', 'Lucida Console', Monaco, monospace;
    }
    .${BOOL_TRUE_ICON_CLASS} {
        --iron-icon-height: 16px;
        --iron-icon-width: 16px;
    }
`;
export const tgGisCommonStylesName = 'tg-gis-common-styles';
createStyles(tgGisCommonStylesName, tgGisCommonStyles);

/// The class of the map container while the user picks a point on the map, as `pickCoordinatesOn` does.
///
const crosshairCursorClass = 'crosshair-cursor-enabled';

/// Styles of the map while the user picks a point on it: the cursor is a crosshair.
/// The GIS components of centres and masters include them.
/// Applications include them in their own styles for their own picking of points.
///
export const tgGisEditLocateActionStyles = `
    .leaflet-container.${crosshairCursorClass} {
        cursor: crosshair;
    }
`;

/// Returns the title of property `dotNotation` of `feature`, an entity or a feature derived from it.
/// For the empty property name, which stands for the entity itself, it is the title of the key.
/// It is `titleFor` of the GIS components of centres and masters.
///
export const _titleFor = function (feature, dotNotation) {
    const rootType = feature.constructor.prototype.type.call(feature);
    return rootType.prop(dotNotation === '' ? 'key' : dotNotation).title();
};

/// Returns the markup with which a popup of a centre map shows `value`, a property value converted to a string.
/// Value `'true'` is shown as a check icon, `'false'` as nothing, and any other value as it is.
/// Popups of master maps show values the same way with `createPopupValue`.
/// A popup has no row for an empty value.
///
export const popupValueHtml = function (value) {
    if (value === 'true') {
        return `<iron-icon class="${BOOL_TRUE_ICON_CLASS}" icon="${BOOL_TRUE_ICON}"></iron-icon>`;
    }
    return value === 'false' ? '' : value;
};

/// Creates the node with which a popup of a master map shows `value`, a property value converted to a string.
/// It shows `value` as `popupValueHtml` does, but as text rather than markup.
/// Returns `null` for `'false'`, which is shown as nothing.
///
export const createPopupValue = function (value) {
    if (value === 'true') {
        const icon = document.createElement('iron-icon');
        icon.className = BOOL_TRUE_ICON_CLASS;
        icon.setAttribute('icon', BOOL_TRUE_ICON);
        return icon;
    }
    return value === 'false' ? null : document.createTextNode(value);
};

/// Shows `layer` as selected or not, if it is a marker that can be selected, with `setSelected(selected)`.
/// Such are the markers of marker factories, which look selected the same way on the maps of centres and masters.
/// Other layers, such as polygons, and a missing layer are left as they are.
///
export const setLayerSelected = function (layer, selected) {
    if (layer && typeof layer.setSelected === 'function') {
        layer.setSelected(selected);
    }
};

/// The `zIndexOffset` of the marker of a picked point, which is above the selected marker with its offset of 1000.
///
const PICKED_POINT_Z_INDEX_OFFSET = 2000;

/// Lets the user pick a point on `map`, such as the new coordinates of the GIS information of an entity.
/// It is `pickCoordinates` of the GIS components of centres and masters.
///
/// Each click marks the clicked point with a preliminary marker and passes its `L.LatLng` to `onPick`.
/// The marker is created by `createMarker(latlng)`, and is moved to the next clicked point.
/// It is above other markers, including the selected one.
/// While a point is picked, the map container has `crosshairCursorClass`.
///
/// Returns a picker with `clear()`, which removes the preliminary marker, and `stop()`, which also stops picking.
///
export const pickCoordinatesOn = function (map, createMarker, onPick) {
    let preliminaryMarker = null;
    const pick = event => {
        if (preliminaryMarker) {
            preliminaryMarker.setLatLng(event.latlng);
        } else {
            preliminaryMarker = createMarker(event.latlng).setZIndexOffset(PICKED_POINT_Z_INDEX_OFFSET).addTo(map);
        }
        onPick(event.latlng);
    };
    const clear = () => {
        if (preliminaryMarker) {
            preliminaryMarker.remove();
            preliminaryMarker = null;
        }
    };
    map.on('click', pick);
    L.DomUtil.addClass(map.getContainer(), crosshairCursorClass);
    return {
        clear,
        stop: () => {
            map.off('click', pick);
            L.DomUtil.removeClass(map.getContainer(), crosshairCursorClass);
            clear();
        }
    };
};
