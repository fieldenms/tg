import moment from '/resources/polymer/lib/moment-lib.js';

import { ageOf } from '/resources/navigation/tg-home-summaries.js';
import { FAILED, LOADING, keyOfRecord } from '/resources/navigation/tg-navigation-model.js';

/**
 * The details of recent records: when they are requested, and which are kept.
 *
 * The details are provided by resource `/recent_records`, see *Recent records* in `platform-doc/claude/web-ui/reference.md`.
 */

/**
 * The time during which the details of a record are not requested again, in milliseconds.
 */
export const TIME_TO_LIVE = 60 * 1000;

/**
 * Returns two letters that stand for the entity type with `title`, e.g. `WO` for `Work Order`, and `PE` for `Person`.
 */
export const lettersOf = function (title) {
    const words = (title || '').match(/[\p{L}\p{N}]+/gu) || [];
    return (words.length > 1 ? words[0][0] + words[1][0] : (words[0] || '').substring(0, 2)).toUpperCase();
};

const HOUR = 60 * 60 * 1000;

/**
 * Tells when a record was opened, e.g. `5 min ago`, `yesterday` or `Tuesday`, where `time` and `now` are in milliseconds.
 *
 * Days are those of the calendar rather than 24 hours each.
 * For a record opened a week ago or earlier, it is the date, as a weekday would be ambiguous.
 */
export const whenOpened = function (time, now) {
    const days = moment(now).startOf('day').diff(moment(time).startOf('day'), 'days');
    return days === 0 || now - time < HOUR ? ageOf(time, now)
        : days === 1 ? 'yesterday'
        : moment(time).format(days < 7 ? 'dddd' : 'L');
};

/**
 * Obtains the details of recent records, with one request at a time.
 *
 * Details are requested again once they are `TIME_TO_LIVE` old, or once the record is reported as changed with `outdate`.
 * The former ones remain available while they are being requested again, and if that has failed.
 * Details are kept only for the records that are recent, as they are keys and descriptions that are not to stay in memory longer than they can be shown:
 * those of records that are no longer recent are removed by `retain`, which is to be called whenever recent records change, and are not stored from a response that arrives afterwards;
 * those of records that the server no longer provides are removed once it has said so.
 *
 * - `details`: a map from the keys of records (see `keyOfRecord`) to the details.
 * - `state`: `LOADING`, `FAILED`, or `null`.
 */
export class RecentRecords {

    /**
     * @param request - a function that requests the details of a list of records, and returns a promise of those records that are available, with their `type`, `id` and details
     * @param changed - a function that is called when `details` or `state` have changed
     * @param dropped - a function that is called with the requested records that are not available
     * @param now - the current time in milliseconds
     */
    constructor ({ request, changed, dropped, now = () => Date.now() }) {
        this._request = request;
        this._changed = changed;
        this._dropped = dropped;
        this._now = now;
        this.details = new Map();
        this.state = null;
        // The times of the requests that the details were obtained with, for those that are up to date.
        this._times = new Map();
        // The records to load once the current request has completed.
        this._next = null;
        // The keys of the records that are recent, as `retain` has been told, the only ones whose details are kept.
        this._recent = new Set();
    }

    /**
     * Requests the details of those `records` that have none, or whose details are out of date.
     * `records` are all recent records, and the details of other records are removed, see `retain`.
     */
    load (records) {
        this.retain(records);
        if (this.state === LOADING) {
            this._next = records;
            return;
        }
        const requested = records.filter(record => !this._isFresh(record));
        if (requested.length === 0) {
            return;
        }
        this._setState(LOADING);
        this._requested = new Set(requested.map(keyOfRecord));
        const time = this._now();
        this._request(requested).then(available => this._loaded(requested, available, time), () => this._completed(FAILED));
    }

    /**
     * Removes the details of records other than `records`, which are all recent records, and tells about the change if there is one.
     */
    retain (records) {
        this._recent = new Set(records.map(keyOfRecord));
        if (this._remove([...this.details.keys(), ...this._times.keys()].filter(key => !this._recent.has(key)))) {
            this._changed();
        }
    }

    /**
     * Makes the details of `record` out of date, including those that are being requested.
     */
    outdate (record) {
        const key = keyOfRecord(record);
        this._times.delete(key);
        if (this.state === LOADING) {
            this._requested.delete(key);
        }
    }

    _isFresh (record) {
        return this._now() - this._times.get(keyOfRecord(record)) < TIME_TO_LIVE;
    }

    _loaded (requested, available, time) {
        available.forEach(({ type, id, ...details }) => {
            const key = keyOfRecord({ type, id });
            // A record that has stopped being recent while it was being requested gets no details.
            if (this._recent.has(key)) {
                this.details.set(key, details);
                if (this._requested.has(key)) {
                    this._times.set(key, time);
                }
            }
        });
        const dropped = requested.filter(record => !available.some(other => keyOfRecord(other) === keyOfRecord(record)));
        if (dropped.length > 0) {
            // The change is told by `_completed`.
            this._remove(dropped.map(keyOfRecord));
            this._dropped(dropped);
        }
        this._completed(null);
    }

    /**
     * Removes the details of the records with `keys`, and returns whether any details have been removed.
     */
    _remove (keys) {
        return keys.reduce((removed, key) => {
            this._times.delete(key);
            return this.details.delete(key) || removed;
        }, false);
    }

    _completed (state) {
        this._setState(state);
        const next = this._next;
        this._next = null;
        if (next) {
            this.load(next);
        }
    }

    _setState (state) {
        this.state = state;
        this._changed();
    }
}
