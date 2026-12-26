import '/resources/polymer/@polymer/iron-icons/iron-icons.js';
import '/resources/polymer/@polymer/paper-icon-button/paper-icon-button.js';
import '/resources/egi/tg-responsive-toolbar.js';
import { html, PolymerElement } from '/resources/polymer/@polymer/polymer/polymer-element.js';
import { mixinBehaviors } from '/resources/polymer/@polymer/polymer/lib/legacy/class.js';
import { TgMasterComponentBehavior } from '/resources/master/tg-master-component-behavior.js';
import { UnexpectedCustomError } from '/resources/components/tg-global-error-handler.js';

const template = html`
    <style>
        :host {
            display: flex;
            flex-direction: column;
        }
        .caption {
            min-height: 24px;
            line-height: 24px;
            font-size: 12px;
            color: var(--paper-input-container-color, var(--secondary-text-color));
            overflow: hidden;
            white-space: nowrap;
            text-overflow: ellipsis;
            cursor: default;
        }
        .caption[hidden] {
            display: none;
        }
        /*
         * The element at which the component is focused as a whole.
         * It holds the toolbar and the map under the caption.
         * So, its focus ring surrounds them, but not the title.
         */
        .content {
            flex: 1;
            min-height: 0;
            display: flex;
            flex-direction: column;
        }
        /*
         * The toolbar under the caption, which moves the actions that do not fit into a dropdown.
         * The toolbar of a map in an alternative view of a centre does the same.
         */
        .toolbar {
            flex-shrink: 0;
            padding-bottom: 4px;
        }
        .toolbar[hidden] {
            display: none;
        }
        /*
         * The property actions have the size of the actions in centre toolbars.
         * They do not have the smaller size that the master gives to property actions.
         * The master sizes them by custom properties of class 'property-action-icon'.
         * These properties are reset to the defaults of 'tg-ui-action' here, with '!important'.
         * Only '!important' lets the styles of slotted elements in this component override the styles of the master.
         */
        ::slotted(.property-action-icon) {
            --tg-ui-action-icon-button-width: initial !important;
            --tg-ui-action-icon-button-height: initial !important;
            --tg-ui-action-icon-button-padding: initial !important;
            --tg-ui-action-spinner-width: initial !important;
            --tg-ui-action-spinner-height: initial !important;
            --tg-ui-action-spinner-min-width: initial !important;
            --tg-ui-action-spinner-min-height: initial !important;
            --tg-ui-action-spinner-max-width: initial !important;
            --tg-ui-action-spinner-max-height: initial !important;
            --tg-ui-action-spinner-padding: initial !important;
            --tg-ui-action-spinner-margin-left: initial !important;
        }
        .map-container {
            flex: 1;
            min-height: 0;
            position: relative;
        }
        .map {
            /*
             * The map is out of flow.
             * So, its content never changes the size of the component.
             * The content is unstyled until the Leaflet styles apply in a later frame.
             */
            position: absolute;
            inset: 0;
            /*
             * Keeps the z-indices of map panes and controls within the map.
             * So, they stay below the blocking pane of the component.
             */
            isolation: isolate;
        }
    </style>
    <div class="caption tg-component-title" hidden$="[[!propTitle]]" tooltip-text$="[[propDesc]]">[[propTitle]]</div>
    <div id="content" class="content" tabindex="0">
        <tg-responsive-toolbar id="toolbar" class="toolbar" hidden$="[[!_hasToolbar(_hasPropertyActions, labelsToggle)]]">
            <paper-icon-button slot="entity-specific-action" class="entity-specific-action" style$="[[_labelsToggleStyle(_labelsShown)]]" icon="icons:label" toggles active="{{_labelsShown}}" hidden$="[[!labelsToggle]]" tooltip-text="Show / hide map labels."></paper-icon-button>
            <slot slot="entity-specific-action" class="entity-specific-action" name="property-action"></slot>
        </tg-responsive-toolbar>
        <div class="map-container">
            <div id="map" class="map"></div>
        </div>
    </div>
`;

/// The base class of map components for entity masters.
/// A map component draws the master entity, an entity it refers to, or the entities of its collectional property.
///
/// The class is abstract: only its subclasses are defined as custom elements.
/// An application defines a map component as a subclass, which overrides getter `gisComponentClass`.
/// It returns the GIS component of the application, a subclass of `MasterGisComponent`, which draws the entities.
/// The subclass imports the GIS component statically, and is defined as a custom element in its own module:
///
/// ```js
/// import { TgMapComponent } from '/resources/gis/tg-map-component.js';
/// import { LocationGisMasterComponent } from '/resources/gis/location/tg-location-gis-master-component.js';
///
/// class TgLocationMapComponent extends TgMapComponent {
///
///     get gisComponentClass() {
///         return LocationGisMasterComponent;
///     }
/// }
///
/// customElements.define('tg-location-map-component', TgLocationMapComponent);
/// ```
///
/// The map component is declared in the Entity Master DSL by the path of that module.
/// It is declared in place of the editor of a property, which may be dot-notated, or bound to the entity:
///
/// ```java
/// .addProp(Equipment_.location().gisInfo()).asComponent("gis/location/tg-location-map-component")
/// ```
///
/// So, the master imports the module statically, and the module imports the GIS component statically.
/// This way, in deployment mode, the GIS component is vulcanised into the startup resources together with the master.
///
/// What is drawn is the value of `property-name` for a component in place of an editor.
/// For a component bound to the entity, it is the entity itself.
/// The value is a single entity or a collection of entities, which must be fetched with the master entity.
///
/// The map is created once, the first time it has a size.
/// It is kept while the component is detached, as the map of a centre is, so that a cached master shows it again.
/// Later changes of size, including the attaching of the component again, update it.
/// A GIS component may fail to be created, such as when one of its extension points fails.
/// Such a failure is reported to the user as an unexpected error, once while the component is attached.
/// The GIS component is created again only once the component is attached again, as when its master is opened again.
/// The component fills the height of its layout cell.
/// So, it grows with the master in a flexible row of the master layout, such as `FLEXIBLE_ROW` of `LayoutComposer`.
/// Its height is not less than `min-height`, which is also its height in a row laid out to the heights of its content.
/// With a height declared with `withHeight` in the Entity Master DSL, the component is resizable by the user.
/// It then keeps that height, or the height set by the user, at least, as described in `TgMasterComponentBehavior`.
///
/// The title of the map is followed by a responsive toolbar, which moves the actions that do not fit into a dropdown.
/// The toolbar has the property actions.
/// With attribute `labels-toggle`, it also has a toggle that shows and hides the labels of map features.
/// The toggle is the same as the labels toggle of centre maps.
/// A property action reaches the map as `action.mapComponent`, wherever the toolbar places the action.
/// It reaches the GIS component as `action.mapComponent.gisComponent` once the map is created.
///
/// The component is focused as a whole at the element that holds the toolbar and the map, below the title.
/// This is described in `TgMasterComponentBehavior`.
/// So, its focus ring surrounds them, as that of an embedded centre surrounds the centre.
/// Its content is the actions of the toolbar, including the property actions.
/// The map with its controls, such as those of zooming, is its content too.
/// Enter moves the focus into the content.
/// The map itself becomes focusable once it is created.
/// Once it is focused, the keys of the map can be used, such as the arrows that move it.
/// A click on the map focuses the map, as an element of the content.
/// A click elsewhere in the toolbar focuses the component as a whole.
///
export class TgMapComponent extends mixinBehaviors([TgMasterComponentBehavior], PolymerElement) {

    static get template() {
        return template;
    }

    static get properties() {
        return {

            /**
             * The property whose entity or entities are drawn, for a component in place of an editor.
             * It may be dot-notated.
             * It is empty for a component bound to the entity, which draws the entity itself.
             */
            propertyName: {
                type: String,
                value: ''
            },

            /**
             * The zoom for a single point, and the greatest zoom for fitting several features.
             */
            zoom: {
                type: Number,
                value: 14
            },

            /**
             * The least height of the component, as a CSS length, which is applied by 'TgMasterComponentBehavior'.
             */
            minHeight: {
                type: String,
                value: '200px'
            },

            /**
             * Indicates whether the toolbar has a toggle that shows and hides the labels of map features.
             */
            labelsToggle: {
                type: Boolean,
                value: false
            },

            /**
             * The GIS component that draws the map, or null while the map is not created.
             */
            gisComponent: {
                type: Object,
                value: null,
                readOnly: true
            },

            _labelsShown: {
                type: Boolean,
                value: true,
                observer: '_labelsShownChanged'
            },

            _hasPropertyActions: {
                type: Boolean,
                value: false
            }
        };
    }

    static get observers() {
        return [
            '_entitiesChanged(entity, propertyName)'
        ];
    }

    ready() {
        super.ready();
        this._hasPropertyActions = this._propertyActions.length > 0;
        // The toolbar moves the actions that do not fit into its dropdown.
        // So, the parent element of an action is not always this map.
        this._propertyActions.forEach(action => action.mapComponent = this);
    }

    /// The GIS component that draws the entities, a subclass of `MasterGisComponent`.
    /// Each subclass overrides this getter to return the GIS component of its application.
    ///
    get gisComponentClass() {
        throw new UnexpectedCustomError(`${this.localName}: getter 'gisComponentClass' is not overridden to return the GIS component.`);
    }

    connectedCallback() {
        super.connectedCallback();
        this._resizeObserver = new ResizeObserver(() => this._sizeChangedAsync());
        this._resizeObserver.observe(this.$.map);
    }

    disconnectedCallback() {
        super.disconnectedCallback();
        this._resizeObserver.disconnect();
        this._resizeObserver = null;
        cancelAnimationFrame(this._sizeChangedFrame);
        // A GIS component that failed is created again once the component is attached again.
        // 'MasterGisComponent' leaves no map or styles behind after it fails, unless the Leaflet map constructor fails.
        this._gisComponentFailed = false;
    }

    /**
     * Returns the element that holds the toolbar and the map, below the title.
     * The component is focused as a whole at this element, as described in 'TgMasterComponentBehavior'.
     * The element declares 'tabindex' '0', so that it can be focused also before the map is created.
     * The map is created once the component has a size.
     */
    component() {
        return this.$.content;
    }

    _labelsShownChanged(labelsShown) {
        if (this.gisComponent) {
            this.gisComponent.showLabels(labelsShown);
        }
    }

    _hasToolbar(_hasPropertyActions, labelsToggle) {
        return _hasPropertyActions || labelsToggle;
    }

    /// The style of the labels toggle, which is inline, as the toolbar can move the toggle into its dropdown.
    /// The dropdown is beyond the styles of this component.
    /// The toggle is round, with a border while the labels are shown.
    /// Its icon, tooltip and style are those of the labels toggle of centre maps, `CentreToolbar.mapLabelsToggleButton()`.
    ///
    _labelsToggleStyle(labelsShown) {
        return `border-radius:50%;${labelsShown ? 'border:2px solid;' : ''}`;
    }

    /**
     * Draws the entities to show on the map, once the GIS component exists.
     * Otherwise, keeps them for the GIS component to draw once it is created.
     * The master runs this observer as it assigns its entity, such as after a save, a cancel, or a move to the next entity.
     * So, an error in drawing is rethrown in the next animation frame, rather than here, which would stop the master half-way.
     * Then, `tg-global-error-handler` reports it, as it does an error in creating the GIS component.
     * Meanwhile, the master completes showing its entity.
     */
    _entitiesChanged(entity, propertyName) {
        this._entities = this._entitiesToShow(entity, propertyName);
        if (this.gisComponent) {
            try {
                this.gisComponent.show(this._entities);
            } catch (error) {
                requestAnimationFrame(() => {
                    throw error;
                });
            }
        }
    }

    /**
     * Returns the entities at 'path' of 'entity', or 'entity' itself for an empty path, as an array.
     */
    _entitiesToShow(entity, path) {
        if (!entity) {
            return [];
        }
        const value = path ? entity.get(path) : entity;
        if (value === null || typeof value === 'undefined') {
            return [];
        }
        return Array.isArray(value) ? value : [value];
    }

    /**
     * Handles a change of size of the map in the next animation frame, as creating or updating the map changes the DOM.
     * That must not happen in a 'ResizeObserver' callback.
     * It would cause error 'ResizeObserver loop completed with undelivered notifications'.
     */
    _sizeChangedAsync() {
        cancelAnimationFrame(this._sizeChangedFrame);
        this._sizeChangedFrame = requestAnimationFrame(() => this._sizeChanged());
    }

    /// Creates the GIS component once the map has a size, and updates the map after later changes of size.
    /// The map has no size while hidden.
    /// The toolbar is resized with the map, as they have the same width.
    /// An error in creating the GIS component, or in drawing the entities, is rethrown.
    /// So, `tg-global-error-handler` reports it to the user and to the server.
    /// A GIS component that cannot be created is not created again while the component stays attached.
    /// So, the error is reported once rather than at every change of size.
    ///
    _sizeChanged() {
        const mapDiv = this.$.map;
        if (mapDiv.offsetWidth === 0 || mapDiv.offsetHeight === 0) {
            return;
        }
        if (!this.$.toolbar.hidden) {
            this.$.toolbar.notifyResize();
        }
        if (this.gisComponent) {
            this.gisComponent.invalidateSize();
        } else if (!this._gisComponentFailed) {
            try {
                const GisComponentClass = this.gisComponentClass;
                // The GIS component is kept as soon as it creates the map.
                // So, an error in drawing never leads to a second map in the same element.
                this._setGisComponent(new GisComponentClass(mapDiv, this));
                this.gisComponent.showLabels(this._labelsShown);
                this.gisComponent.show(this._entities || []);
            } catch (error) {
                this._gisComponentFailed = !this.gisComponent;
                throw error;
            }
        }
    }
}
