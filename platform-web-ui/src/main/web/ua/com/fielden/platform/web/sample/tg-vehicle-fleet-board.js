import { Polymer } from '/resources/polymer/@polymer/polymer/lib/legacy/polymer-fn.js';
import { html } from '/resources/polymer/@polymer/polymer/lib/utils/html-tag.js';

const template = html`
    <style>
        :host {
            display: flex;
            flex-direction: column;
            width: 100%;
            height: 100%;
            box-sizing: border-box;
            font-size: 12px;
        }
        .details {
            flex: none;
            padding: 8px 12px;
            border-bottom: 1px solid #e0e0e0;
            background-color: #fafafa;
        }
        .details[hidden] {
            display: none;
        }
        .details-title {
            font-weight: bold;
            font-size: 13px;
            margin-bottom: 4px;
        }
        .details-row {
            display: inline-block;
            margin: 2px 16px 2px 0;
        }
        .details-row .title {
            color: #757575;
            margin-right: 4px;
        }
        .details .link {
            color: #1565c0;
            text-decoration: underline;
            cursor: pointer;
        }
        .board {
            flex: 1;
            overflow: auto;
            display: flex;
            flex-wrap: wrap;
            align-content: flex-start;
            gap: 8px;
            padding: 8px;
        }
        .station {
            border: 1px solid #e0e0e0;
            border-radius: 4px;
            padding: 6px 8px;
            min-width: 180px;
            max-width: 420px;
        }
        .station-title {
            font-weight: bold;
            margin-bottom: 4px;
        }
        .vehicle {
            display: inline-block;
            margin: 2px;
            padding: 1px 6px;
            border-radius: 10px;
            background-color: #e3f2fd;
            cursor: pointer;
        }
        .vehicle[inactive] {
            background-color: #eeeeee;
            color: #757575;
        }
        .vehicle[selected] {
            background-color: #1976d2;
            color: white;
        }
    </style>
    <div class="details" hidden></div>
    <div class="board"></div>
`;

/**
 * The alternative view of the Vehicle Fleet Board centre in the TG test application.
 * It shows the retrieved vehicles as chips, grouped by station.
 * A selected vehicle shows its column values, and values with a property action are links.
 * The links run the property actions of the hidden EGI of the centre through `hasAction` and `_tapColumn`.
 * Map popups run them in the same way.
 * Selection is promoted to the centre as `tg-entity-selected` events.
 * These events include the deselection of the previous vehicle.
 */
Polymer({
    _template: template,

    is: 'tg-vehicle-fleet-board',

    properties: {
        /**
         * Binding functional entity of the insertion point master that contains this view.
         */
        entity: {
            type: Object
        },

        /**
         * The entities retrieved by the parent centre.
         */
        retrievedEntities: {
            type: Array,
            notify: true
        },

        /**
         * Last entity centre selection.
         */
        centreSelection: {
            type: Object
        },

        /**
         * The event target for custom events, which is the parent centre.
         */
        customEventTarget: {
            type: Object
        },

        /**
         * The function that maps an entity to its column values in the form `[{ dotNotation, value, column }, ...]`.
         * The `column` of each entry belongs to the EGI of the parent centre.
         */
        columnPropertiesMapper: {
            type: Function,
            notify: true
        }
    },

    observers: [
        '_render(retrievedEntities, columnPropertiesMapper)',
        '_centreSelectionChanged(centreSelection)'
    ],

    /**
     * The id of the selected vehicle, which survives a refresh of the retrieved entities.
     */
    _selectedId: null,

    _render: function (retrievedEntities, columnPropertiesMapper) {
        if (!retrievedEntities || !columnPropertiesMapper) {
            return;
        }
        const board = this.shadowRoot.querySelector('.board');
        board.innerHTML = '';
        const stations = new Map();
        retrievedEntities.forEach(vehicle => {
            const station = vehicle.get('station');
            const stationId = station ? station.get('id') : null;
            if (!stations.has(stationId)) {
                // A composite key is built from its members, so the name of a station is always fetched.
                stations.set(stationId, {
                    title: station ? station.get('name') : 'No station',
                    tooltip: station ? this._valueOf(vehicle, 'station') : '',
                    vehicles: []
                });
            }
            stations.get(stationId).vehicles.push(vehicle);
        });
        [...stations.values()].sort((a, b) => a.title.localeCompare(b.title)).forEach(station => {
            const card = document.createElement('div');
            card.className = 'station';
            card.title = station.tooltip;
            const title = document.createElement('div');
            title.className = 'station-title';
            title.textContent = station.title + ' (' + station.vehicles.length + ')';
            card.appendChild(title);
            station.vehicles.forEach(vehicle => card.appendChild(this._createChip(vehicle)));
            board.appendChild(card);
        });
        const selected = this._findById(this._selectedId);
        this._showDetails(selected);
    },

    _createChip: function (vehicle) {
        const chip = document.createElement('span');
        chip.className = 'vehicle';
        chip.textContent = vehicle.get('key');
        chip.dataset.id = vehicle.get('id');
        chip.toggleAttribute('inactive', !vehicle.get('active'));
        chip.toggleAttribute('selected', vehicle.get('id') === this._selectedId);
        chip.addEventListener('click', () => this._select(vehicle));
        return chip;
    },

    /**
     * Selects `vehicle`, deselecting the previously selected one, and promotes both changes to the centre.
     */
    _select: function (vehicle) {
        const previous = this._findById(this._selectedId);
        if (previous && previous.get('id') === vehicle.get('id')) {
            return;
        }
        const details = [{ entity: vehicle, select: true }];
        if (previous) {
            details.push({ entity: previous, select: false });
        }
        this._markSelected(vehicle.get('id'));
        this._showDetails(vehicle);
        (this.customEventTarget || this).dispatchEvent(new CustomEvent('tg-entity-selected', {
            detail: { shouldScrollToSelected: true, entities: details },
            bubbles: true,
            composed: true,
            cancelable: true
        }));
    },

    /**
     * Follows a centre selection of a single vehicle, without promoting it back.
     */
    _centreSelectionChanged: function (centreSelection) {
        if (!centreSelection || !centreSelection.entities || centreSelection.entities.length !== 1) {
            return;
        }
        const selection = centreSelection.entities[0];
        const vehicle = selection.select && selection.entity ? this._findById(selection.entity.get('id')) : null;
        if (vehicle) {
            this._markSelected(vehicle.get('id'));
            this._showDetails(vehicle);
        }
    },

    _markSelected: function (id) {
        this._selectedId = id;
        this.shadowRoot.querySelectorAll('.vehicle').forEach(chip => chip.toggleAttribute('selected', chip.dataset.id === String(id)));
    },

    /**
     * Shows the column values of `vehicle`, with links for values that have a property action in the hidden EGI.
     */
    _showDetails: function (vehicle) {
        const details = this.shadowRoot.querySelector('.details');
        details.innerHTML = '';
        details.hidden = !vehicle;
        if (!vehicle) {
            return;
        }
        const entries = this.columnPropertiesMapper(vehicle);
        // The column of the vehicle itself has an empty property, and its value is the header.
        const vehicleEntry = entries.find(entry => entry.dotNotation === '');
        const title = document.createElement('div');
        title.className = 'details-title';
        title.appendChild(vehicleEntry ? this._createValue(vehicle, vehicleEntry) : document.createTextNode(vehicle.get('key')));
        details.appendChild(title);
        entries.filter(entry => entry.value && entry !== vehicleEntry).forEach(entry => {
            const row = document.createElement('span');
            row.className = 'details-row';
            row.setAttribute('dotnotation', entry.dotNotation);
            const rowTitle = document.createElement('span');
            rowTitle.className = 'title';
            rowTitle.textContent = entry.column.columnTitle + ':';
            row.appendChild(rowTitle);
            row.appendChild(this._createValue(vehicle, entry));
            details.appendChild(row);
        });
    },

    /**
     * Creates the element for the value of `entry`, which is a link if the hidden EGI has an action for it.
     */
    _createValue: function (vehicle, entry) {
        const value = document.createElement('span');
        value.textContent = entry.value === 'true' ? 'Yes' : entry.value === 'false' ? 'No' : entry.value;
        const egi = entry.column.parentNode;
        if (egi && egi.hasAction(vehicle, entry.column)) {
            value.className = 'link';
            value.addEventListener('click', () => egi._tapColumn(vehicle, entry.column));
        }
        return value;
    },

    _valueOf: function (vehicle, dotNotation) {
        const entry = this.columnPropertiesMapper(vehicle).find(item => item.dotNotation === dotNotation);
        return entry ? entry.value : '';
    },

    _findById: function (id) {
        return id === null || !this.retrievedEntities ? null : this.retrievedEntities.find(vehicle => vehicle.get('id') === id) || null;
    }
});
