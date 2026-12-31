import '/resources/polymer/@polymer/iron-icon/iron-icon.js';
import '/resources/polymer/@polymer/iron-icons/iron-icons.js';
import { L, leafletStylesName } from '/resources/gis/leaflet/leaflet-lib.js';
import { leafletEasybuttonStylesName } from '/resources/gis/leaflet/easybutton/leaflet-easybutton-lib.js';
import {
    _featureType,
    _titleFor,
    appendStylesTo,
    createPopupValue,
    pickCoordinatesOn,
    setLayerSelected,
    tgGisCommonStylesName,
    tgGisEditLocateActionStyles
} from '/resources/gis/tg-gis-utils.js';
import { addStandardControls } from '/resources/gis/tg-controls.js';
import { BaseLayers, OPEN_STREET_MAP } from '/resources/gis/tg-base-layers.js';
import { MarkerFactory, tgIconFactoryStylesName } from '/resources/gis/tg-marker-factory.js';
import { TgReflector } from '/app/tg-reflector.js';
import { createStyleModule } from '/resources/polymer/lib/tg-style-utils.js';

/// Styles of master maps, which follow the styles common with centre maps, `tgGisCommonStylesName`.
/// These are the styles of picking coordinates with `pickCoordinates`.
///
const tgMasterGisComponentStyles = tgGisEditLocateActionStyles;
export const tgMasterGisComponentStylesName = 'tg-master-gis-component-styles';
createStyleModule(tgMasterGisComponentStylesName, tgMasterGisComponentStyles);

/**
 * The mouse wheel zoom of Leaflet for the mouse wheel with Option (Alt), as charts in masters zoom.
 * Other mouse wheel events are left to the master, which they scroll.
 */
const AltScrollWheelZoom = L.Map.ScrollWheelZoom.extend({
    _onWheelScroll: function (event) {
        if (event.altKey) {
            L.Map.ScrollWheelZoom.prototype._onWheelScroll.call(this, event);
        }
    }
});

/// A map of entities in an entity master.
/// Such entities are the master entity, an entity it refers to, or the entities of its collectional property.
/// It is created by a map component, a subclass of `TgMapComponent` that returns it from `gisComponentClass`.
/// The map component passes the entities to draw to `show`.
///
/// Each entity is drawn as a feature derived from it with `Object.create`, in the GeoJSON form used by `GisComponent`.
/// The feature has `type`, `properties` and `geometry` of its own.
/// It has the properties of the entity through its prototype.
/// The entity itself is left intact, as it belongs to the master.
///
/// The extension points, which an application overrides in a subclass, have the same names as in `GisComponent`.
/// So, the methods of a `GisComponent` subclass for the same entity types can be reused.
/// These are `featureType`, `createGeometry`, `createMarkerFactory` and `createBaseLayers`.
/// They also include `defaultBaseLayer`, `defaultCoordinates`, `defaultZoomLevel` and `additionalPopupProps`.
/// Clustering is declared with `createMarkerClusterGroup`.
/// It returns a Leaflet layer group, such as `L.markerClusterGroup(...)`.
/// In contrast, `createMarkerCluster` of `GisComponent` returns a `MarkerCluster`, which is specific to centre maps.
/// Methods `showLabels`, `pickCoordinates` and `titleFor` have the same meaning as in `GisComponent`.
/// The controls, the styles common with centre maps and the popup values are those of `tg-controls.js` and `tg-gis-utils.js`.
///
/// The map zooms with its controls, and with the mouse wheel with Option (Alt) around the cursor.
/// This is how charts in masters zoom.
/// The mouse wheel without Option scrolls the master.
/// As for centre maps, the controls start with a Fit to bounds button.
/// It fits the drawn features into view as `show` does.
///
/// A tap on a marker selects it, and a tap elsewhere on the map deselects it.
/// The selected marker looks selected as on centre maps, as both select markers with `setLayerSelected`.
/// Unlike on centre maps, there is no grid of entities to select them in, so the selection is only shown on the map.
/// The selected entity stays selected when `show` draws the entities again.
///
/// Creating the GIS component may fail, as when an extension point fails.
/// Then the Leaflet map, if it is created, and the styles appended to `host` are removed before the error is rethrown.
/// So, the map component can create the GIS component again in the same element.
/// There is then neither a second map nor a second copy of the styles.
/// A failure inside the constructor of the Leaflet map, such as from a faulty base layer, is not covered.
/// Leaflet then keeps `mapDiv` marked as a map, and refuses another one in it: “Map container is already initialized.”
/// Such a failure comes from a defect of the application rather than a temporary condition.
///
/// @param mapDiv -- the element of the map
/// @param host -- the element with Shadow DOM that contains `mapDiv`, where the styles are inserted
/// @param otherStyles -- the names of style modules of the subclass, such as those of its marker factory
///
export const MasterGisComponent = function (mapDiv, host, ...otherStyles) {
    this._host = host;
    this._reflector = new TgReflector();
    const styles = appendStylesTo(
        host,
        leafletStylesName,
        tgGisCommonStylesName,
        leafletEasybuttonStylesName,
        tgIconFactoryStylesName,
        tgMasterGisComponentStylesName,
        ...otherStyles
    );
    this._features = [];
    this._selectedLayer = null;
    try {
        this._baseLayers = this.createBaseLayers();
        this._map = L.map(mapDiv, {
            layers: [this._baseLayers.getBaseLayer(this.defaultBaseLayer())],
            // The zoom control is added below, in the same position as for centre maps.
            zoomControl: false,
            // The scroll wheel zoom is replaced by 'altScrollWheelZoom'.
            scrollWheelZoom: false,
            doubleClickZoom: false
        });
        this._map.setView(this.defaultCoordinates(), this.defaultZoomLevel());
        this._map.addHandler('altScrollWheelZoom', AltScrollWheelZoom);
        this._map.altScrollWheelZoom.enable();
        // Fit to bounds and zoom controls at the top left, and the scale at the bottom left, as for centre maps.
        addStandardControls(this._map, () => this.fitToFeatures(this._features));
        const baseLayers = this._baseLayers.getBaseLayers();
        if (Object.keys(baseLayers).length > 1) {
            this._map.addControl(L.control.layers(baseLayers));
        }

        this._markerFactory = this.createMarkerFactory();
        this._layer = L.geoJSON(null, {
            pointToLayer: (feature, latlng) => this._markerFactory.createFeatureMarker(feature, latlng),
            onEachFeature: (feature, layer) => {
                // The content is created when the popup opens.
                layer.bindPopup(() => this.createPopupContent(feature));
                layer.on('click', () => this._selectLayer(layer));
            }
        });
        this._clusterGroup = this.createMarkerClusterGroup();
        this._map.addLayer(this._clusterGroup || this._layer);
        // A tap on a marker is not a tap on the map, so it does not deselect the marker.
        this._deselectOnMapTap = () => this._selectLayer(null);
        this._map.on('click', this._deselectOnMapTap);
    } catch (error) {
        if (this._map) {
            this._map.remove();
        }
        styles.remove();
        throw error;
    }
};

/// Draws `entities` in place of those drawn before, skipping entities without geometry.
/// The entity that was selected stays selected, if it is drawn again.
///
/// The view is fitted to the features only if their geometries differ from those drawn before.
/// So, an update with the same locations keeps the view of the user.
/// A single point is centred with zoom `maxZoomLevel()`.
/// Several features are fitted into view with zoom not greater than `maxZoomLevel()`.
/// The default view is shown if there are no features.
///
MasterGisComponent.prototype.show = function (entities) {
    const selectedEntity = this._selectedLayer ? Object.getPrototypeOf(this._selectedLayer.feature) : null;
    // The selected layer is removed with the layers drawn before.
    this._selectedLayer = null;
    const features = entities.map(entity => this.createFeature(entity)).filter(feature => !!feature.geometry);
    // For the Fit to bounds button.
    this._features = features;
    this._layer.clearLayers();
    features.forEach(feature => this._layer.addData(feature));
    if (this._clusterGroup) {
        this._clusterGroup.clearLayers();
        this._clusterGroup.addLayer(this._layer);
    }
    if (selectedEntity) {
        const isSelectedEntity = layer => this._reflector.equalsExInHierarchy(Object.getPrototypeOf(layer.feature), selectedEntity);
        this._selectLayer(this._layer.getLayers().find(isSelectedEntity) || null);
    }
    const geometries = JSON.stringify(features.map(feature => feature.geometry));
    if (geometries !== this._shownGeometries) {
        this._shownGeometries = geometries;
        this.fitToFeatures(features);
    }
};

/**
 * Creates a feature derived from 'entity', with geometry from 'createGeometry'.
 */
MasterGisComponent.prototype.createFeature = function (entity) {
    const feature = Object.create(entity);
    feature.type = 'Feature';
    feature.properties = {};
    feature.geometry = this.createGeometry(feature);
    return feature;
};

MasterGisComponent.prototype.fitToFeatures = function (features) {
    if (features.length === 0) {
        this._map.setView(this.defaultCoordinates(), this.defaultZoomLevel());
    } else if (features.length === 1 && features[0].geometry.type === 'Point') {
        // The coordinates are in GeoJSON order.
        const [longitude, latitude] = features[0].geometry.coordinates;
        this._map.setView([latitude, longitude], this.maxZoomLevel());
    } else {
        const bounds = this._layer.getBounds();
        if (bounds.isValid()) {
            this._map.fitBounds(bounds, { padding: [20, 20], maxZoom: this.maxZoomLevel() });
        }
    }
};

/// Shows or hides the labels of features, which are their permanent tooltips.
/// The labels are shown or hidden all at once, with the pane of tooltips, as with `showLabels` of centre maps.
/// Shown labels are repositioned, as tooltips are positioned with their sizes, which hidden labels do not have.
/// Centre maps reposition their labels with a zoom event instead, which also repositions the labels of marker clusters.
///
MasterGisComponent.prototype.showLabels = function (show) {
    this._map.getPane('tooltipPane').hidden = !show;
    if (show) {
        this._map.eachLayer(layer => {
            // The tooltip is not checked with 'isTooltipOpen()'.
            // That method fails for layers without a tooltip, such as tile layers.
            const tooltip = layer.getTooltip();
            if (tooltip && tooltip.isOpen()) {
                tooltip.update();
            }
        });
    }
};

/// Selects marker `layer`, deselecting the marker selected before, or only deselects it for `null`.
///
MasterGisComponent.prototype._selectLayer = function (layer) {
    if (layer !== this._selectedLayer) {
        setLayerSelected(this._selectedLayer, false);
        setLayerSelected(layer, true);
        this._selectedLayer = layer;
    }
};

/// Lets the user pick coordinates on the map, such as the new coordinates of the GIS information of an entity.
/// Each click marks the clicked point with a preliminary marker and passes its `L.LatLng` to `onPick`.
/// The marker is created by `createPreliminaryMarker` of the marker factory.
/// While coordinates are picked, the cursor is a crosshair, and a click on the map does not deselect the selected marker.
/// Centre maps have `pickCoordinates` with the same meaning.
///
/// The marker of a single drawn entity is selected while coordinates are picked, unless a marker is selected already.
/// It is the entity whose coordinates are picked, as the selected entity is on centre maps.
/// So, its original position is told apart from the preliminary marker.
///
/// Returns a picker with `clear()`, which removes the preliminary marker, and `stop()`, which also stops picking.
///
MasterGisComponent.prototype.pickCoordinates = function (onPick) {
    this._map.off('click', this._deselectOnMapTap);
    const layers = this._layer.getLayers();
    const selectsForPicking = !this._selectedLayer && layers.length === 1;
    if (selectsForPicking) {
        this._selectLayer(layers[0]);
    }
    const picker = pickCoordinatesOn(this._map, latlng => this._markerFactory.createPreliminaryMarker(latlng), onPick);
    return {
        clear: picker.clear,
        stop: () => {
            picker.stop();
            this._map.on('click', this._deselectOnMapTap);
            if (selectsForPicking) {
                this._selectLayer(null);
            }
        }
    };
};

/**
 * Updates the map after a change of size of its element.
 */
MasterGisComponent.prototype.invalidateSize = function () {
    this._map.invalidateSize();
};

/**
 * Releases the map, including its listeners of window events.
 */
MasterGisComponent.prototype.remove = function () {
    this._map.remove();
};

/**
 * The type of feature, which is the simple name of the entity type of the feature.
 */
MasterGisComponent.prototype.featureType = function (feature) {
    return _featureType(feature);
};

/**
 * Creates the GeoJSON geometry of 'feature', or returns null for a feature without geometry, which is not drawn.
 * Subclasses create geometries from the properties of their entity types.
 * For example, a point is '{ type: 'Point', coordinates: [longitude, latitude] }'.
 */
MasterGisComponent.prototype.createGeometry = function (feature) {
    return null;
};

MasterGisComponent.prototype.createMarkerFactory = function () {
    return new MarkerFactory();
};

/**
 * Creates the Leaflet layer group that clusters markers, or returns null for markers without clustering.
 */
MasterGisComponent.prototype.createMarkerClusterGroup = function () {
    return null;
};

/// Creates base layers with `getBaseLayer(name)` and `getBaseLayers()`.
/// By default, these are the `BaseLayers` of centre maps, i.e. only OpenStreetMap.
/// So, master maps request tiles exactly as centre maps do, including the referrer policy that OpenStreetMap requires.
/// Base layers of other tile providers are added by passing them to the `BaseLayers` constructor.
/// This is described in `tg-base-layers.js`.
///
MasterGisComponent.prototype.createBaseLayers = function () {
    return new BaseLayers();
};

MasterGisComponent.prototype.defaultBaseLayer = function () {
    return OPEN_STREET_MAP;
};

MasterGisComponent.prototype.defaultCoordinates = function () {
    return [0, 0];
};

MasterGisComponent.prototype.defaultZoomLevel = function () {
    return 2;
};

/**
 * The zoom for a single point, and the greatest zoom for fitting several features, which is 'zoom' of the host if specified.
 */
MasterGisComponent.prototype.maxZoomLevel = function () {
    return typeof this._host.zoom === 'number' ? this._host.zoom : 14;
};

/**
 * Properties (dot-notations) displayed in the popup of 'feature' after its key.
 * They must be fetched with the master entity.
 */
MasterGisComponent.prototype.additionalPopupProps = function (feature) {
    return [];
};

/// Creates the popup content of `feature`: a row with its key, and a row for each of `additionalPopupProps` with a value.
/// Values are shown as in popups of centre maps, with `createPopupValue`.
///
MasterGisComponent.prototype.createPopupContent = function (feature) {
    const entityType = feature.constructor.prototype.type.call(feature);
    const table = document.createElement('table');
    const addRow = (title, value) => {
        // An empty string is considered no value.
        if (value) {
            const row = table.insertRow();
            row.className = 'popup-row';
            row.insertCell().textContent = title + ':';
            const valueCell = row.insertCell();
            const valueNode = createPopupValue(value);
            if (valueNode) {
                valueCell.appendChild(valueNode);
            }
        }
    };
    addRow(this.titleFor(feature, ''), this._reflector.tg_toString(feature.get('key'), entityType, 'key', { display: true }));
    this.additionalPopupProps(feature).forEach(property => {
        addRow(this.titleFor(feature, property), this._reflector.tg_toString(feature.get(property), entityType, property, { display: true }));
    });
    return table;
};

/// Returns the title of property `dotNotation` of `feature`, or the title of its key for the empty property name.
/// Centre maps have the same `titleFor`.
///
MasterGisComponent.prototype.titleFor = _titleFor;
