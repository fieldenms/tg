import { FAILED, noteOnRecords, recordsOf } from '/resources/navigation/tg-navigation-model.js';
import { whenOpened } from '/resources/navigation/tg-recent-records.js';
import moment from '/resources/polymer/lib/moment-lib.js';
import { escapeHtmlText } from '/resources/reflection/tg-polymer-utils.js';

/**
 * How often the times since records were opened are updated, in milliseconds.
 */
const UPDATE_INTERVAL = 60 * 1000;

/**
 * Recent records of the navigation model for an element that shows them.
 *
 * The element should call `_recordsShown` whenever the model or the visibility of the records changes.
 * It then requests the details of the records with event `tg-navigation-records-needed`, which is handled by `TgNavigationBehavior`.
 *
 * The other methods are for bindings.
 */
export const TgRecentRecordsBehavior = {

    properties: {
        /**
         * Determines whether the application has recent records at all, and so whether to show anything about them.
         */
        _recordsIncluded: {
            type: Boolean,
            value: false
        },

        /**
         * The records to show, see `recordsOf`.
         */
        _records: {
            type: Array,
            value: () => []
        },

        /**
         * The text to show in addition to the records, or in place of them, or an empty string.
         */
        _recordsNote: {
            type: String,
            value: ''
        },

        /**
         * Determines whether the details of the records could not be obtained, so that the user may try again.
         */
        _recordsFailed: {
            type: Boolean,
            value: false
        },

        /**
         * The current time in milliseconds, which is updated while the records are visible.
         */
        _recordsNow: Number
    },

    /**
     * Records can become visible before this element is attached, when events do not reach anyone yet.
     */
    attached: function () {
        if (this._visibleRecords) {
            this._requestRecords();
        }
        this._followTime();
    },

    detached: function () {
        clearInterval(this._recordsTicker);
    },

    /**
     * Updates the records, and requests their details if the records are visible, and either were not before, or have changed since.
     */
    _recordsShown: function (navigation, visible) {
        if (!navigation) {
            return;
        }
        this._recordsIncluded = navigation.recordsIncluded;
        this._records = recordsOf(navigation);
        this._recordsNote = noteOnRecords(navigation);
        this._recordsFailed = navigation.recordsState === FAILED;
        const formerRecords = this._visibleRecords;
        this._visibleRecords = visible && navigation.recordsIncluded ? navigation.records : null;
        if (this._visibleRecords && this._visibleRecords !== formerRecords) {
            this._requestRecords();
        }
        this._followTime();
    },

    /**
     * The records can remain visible for long, e.g. in a pinned panel, and so the times since they were opened are updated.
     */
    _followTime: function () {
        clearInterval(this._recordsTicker);
        if (this._visibleRecords && this._visibleRecords.length > 0) {
            const update = () => this._recordsNow = Date.now();
            update();
            this._recordsTicker = setInterval(update, UPDATE_INTERVAL);
        }
    },

    _requestRecords: function () {
        this.fire('tg-navigation-records-needed');
    },

    _recordTapped: function (event) {
        this.fire('tg-navigation-record-selected', { record: event.model.record });
    },

    _calcRecordLocation: function (record) {
        return record.location + this._calcRefusal(record);
    },

    /**
     * The text that follows the type of a record that could not be opened.
     */
    _calcRefusal: function (record) {
        return record && record.isRefused ? ' · not accessible' : '';
    },

    /**
     * Tells when a record was opened, unless it could not be, as this is what matters then.
     */
    _calcRecordTime: function (record, _recordsNow) {
        return record && record.time && !record.isRefused ? whenOpened(record.time, _recordsNow) : '';
    },

    /**
     * The key and the description are in the tooltip too, as they may be cut off in the row.
     */
    _calcRecordTooltip: function (record) {
        const text = escapeHtmlText(record.desc ? `${record.title}: ${record.desc}` : record.title);
        return record.isRefused ? `${text}<br><br>This record was not accessible when it was last opened.`
            : record.time ? `${text}<br><br>Last opened ${escapeHtmlText(moment(record.time).format('L LT'))}`
            : text;
    }
};
