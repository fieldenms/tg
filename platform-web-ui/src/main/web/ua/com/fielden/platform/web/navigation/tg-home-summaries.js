/**
 * The values of the cards on Home: when they are requested, for how long they are kept, and how they and their age are labelled.
 *
 * The values of a card are the result of resource `/menu_item_summary/<itemType>`, see *Home cards* in `platform-doc/claude/web-ui/reference.md`.
 */

/**
 * The number of requests that can be in progress at a time.
 */
export const MAX_REQUESTS = 2;

/**
 * The time during which values are not requested again, in milliseconds.
 */
export const TIME_TO_LIVE = 60 * 1000;

/**
 * The minimum interval between automatic refreshes of the values for a centre that does not have its own, in milliseconds.
 */
export const AUTO_REFRESH_INTERVAL = 2 * 60 * 1000;

/**
 * The reason for the absence of values that does not make the former ones invalid.
 */
const TIME_BUDGET_EXCEEDED = 'TIME_BUDGET_EXCEEDED';

/**
 * Returns the label of `summary`, the parts of which are determined by the server.
 */
export const labelOf = ({ columnTitle, title }) => [columnTitle, title].filter(part => part).join(' ');

/**
 * Returns what the card shows for `values`, a successful result of the resource: a list of `{ label, value, desc }`, where the first one is the main one.
 *
 * `format` converts a value to a string by its type and scale, see `tg_valueToString` of the reflector.
 * A centre without summaries is represented by the number of matching records.
 */
export const presentValues = function (values, format) {
    if (values.summaries.length === 0) {
        return [{ label: values.count === 1 ? 'record' : 'records', value: format(values.count, 'Integer', null), desc: 'The number of records that match the selection criteria.' }];
    }
    return values.summaries.map(summary => ({
        label: labelOf(summary),
        // Such as the sum of a column if there are no matching records.
        value: format(summary.value, summary.type, summary.scale) || '—',
        desc: summary.desc
    }));
};

const MINUTE = 60 * 1000, HOUR = 60 * MINUTE, DAY = 24 * HOUR;

/**
 * Returns the age of what was computed at `time`, e.g. `5 min ago`, where `time` and `now` are in milliseconds.
 */
export const ageOf = function (time, now) {
    const age = now - time;
    if (age < MINUTE) {
        return 'just now';
    }
    if (age < HOUR) {
        return `${Math.floor(age / MINUTE)} min ago`;
    }
    if (age < DAY) {
        return `${Math.floor(age / HOUR)} h ago`;
    }
    const days = Math.floor(age / DAY);
    return days === 1 ? '1 day ago' : `${days} days ago`;
};

/**
 * Determines whether `state` has values that can be shown until there are newer ones.
 * The reasons for the absence of values are not such.
 */
export const hasValues = state => !!state && !!state.values && !state.values.noValuesReason;

/**
 * Returns the minimum interval between automatic refreshes of `values`, in milliseconds.
 */
const refreshIntervalOf = values => values.minAutoRefreshInterval * 1000 || AUTO_REFRESH_INTERVAL;

/**
 * Returns the part of `state` that remains while the values are being computed again, and if they are not.
 */
const keptOf = state => hasValues(state) ? { values: state.values, time: state.time } : null;

/**
 * Requests the values of cards, at most `MAX_REQUESTS` at a time, and does not repeat that for `TIME_TO_LIVE`.
 *
 * Each menu item, which is identified by its type, has a state that is returned by `stateOf`:
 *
 * - `null`: the values have not been requested;
 * - `{ isLoading: true }`: they are being requested, or wait for their turn;
 * - `{ values, time }`: the result, and when it was received;
 * - `{ isFailed: true }`: the request has failed.
 *
 * Values remain in the state while they are being computed again, with `isLoading`, and if that has failed, with `isFailed`.
 * If it has taken too long, the state also has `isTimedOut`.
 * In both cases, `attempted` is the time when that became known.
 *
 * Values become outdated when the data of the centre have changed, see `outdate`.
 * They are refreshed by `refreshOutdated`, which is to be called regularly while the cards are visible, and by `load` and `reload` as any other values.
 */
export class HomeSummaries {

    /**
     * @param request - a function that requests the values for a type, and returns `{ completes, abort }`: a promise of the values, and a function that aborts the request
     * @param changed - a function that is called with a type when its state has changed
     * @param now - the current time in milliseconds
     */
    constructor ({ request, changed, now = () => Date.now() }) {
        this._request = request;
        this._changed = changed;
        this._now = now;
        this._states = new Map();
        // The types that wait for their turn.
        this._queue = [];
        // Requests in progress by type.
        this._requests = new Map();
        // The earliest times to refresh outdated values by type.
        this._outdated = new Map();
    }

    stateOf (type) {
        return this._states.get(type) || null;
    }

    /**
     * Requests the values for `types` in this order, except for those that have been requested within `TIME_TO_LIVE`.
     * Other types are no longer shown, so they do not wait for their turn, and are not refreshed.
     */
    load (types) {
        const dropped = this._queue.filter(type => !types.includes(type));
        this._queue = types.filter(type => !this._requests.has(type) && !this._isFresh(this._states.get(type)));
        dropped.forEach(type => this._setState(type, keptOf(this._states.get(type))));
        this._outdated.forEach((_time, type) => types.includes(type) || this._outdated.delete(type));
        this._queue.forEach(type => this._setLoading(type));
        this._requestNext();
    }

    /**
     * Requests the values for `types` again.
     */
    reload (types) {
        types.filter(type => !this._requests.has(type) && !this._queue.includes(type)).forEach(type => {
            this._queue.push(type);
            this._setLoading(type);
        });
        this._requestNext();
    }

    /**
     * Marks the values for `type` as outdated, so that they are refreshed in `delay` milliseconds or later.
     */
    outdate (type, delay) {
        if (!this._outdated.has(type)) {
            this._outdated.set(type, this._now() + delay);
        }
    }

    /**
     * Requests outdated values again, unless it is too early, as centres limit the frequency of automatic refreshes.
     * Values that took too long to compute are not refreshed in this way, and neither is their absence.
     */
    refreshOutdated () {
        const due = [];
        this._outdated.forEach((time, type) => {
            const state = this._states.get(type);
            if (state && state.isLoading) {
                return;
            }
            if (!hasValues(state) || state.isTimedOut) {
                this._outdated.delete(type);
            } else if (this._now() >= Math.max(time, (state.attempted || state.time) + refreshIntervalOf(state.values))) {
                due.push(type);
            }
        });
        this.reload(due);
    }

    /**
     * Aborts the requests that are in progress, and abandons those that wait for their turn.
     */
    abandon () {
        const requests = [...this._requests];
        const types = [...this._queue, ...this._requests.keys()];
        this._queue = [];
        this._requests.clear();
        requests.forEach(([type, request]) => {
            request.abort();
            this._restoreOutdated(type, request);
        });
        types.forEach(type => this._setState(type, keptOf(this._states.get(type))));
    }

    /**
     * Forgets the values for `type`, which may be for other criteria than the current ones.
     */
    forget (type) {
        if (this._states.has(type) && !this._queue.includes(type) && !this._requests.has(type)) {
            this._setState(type, null);
        }
    }

    _isFresh (state) {
        if (!state || state.isLoading || (state.isFailed && !state.isTimedOut)) {
            return false;
        }
        return this._now() - (state.attempted || state.time) < TIME_TO_LIVE;
    }

    _setLoading (type) {
        this._setState(type, { ...keptOf(this._states.get(type)), isLoading: true });
    }

    _setState (type, state) {
        if (state) {
            this._states.set(type, state);
        } else {
            this._states.delete(type);
        }
        this._changed(type);
    }

    _requestNext () {
        while (this._queue.length > 0 && this._requests.size < MAX_REQUESTS) {
            const type = this._queue.shift();
            // As for centres, a request supersedes the events that precede it.
            const request = { ...this._request(type), isForOutdated: this._outdated.delete(type) };
            this._requests.set(type, request);
            request.completes.then(values => this._completed(type, request, values), () => this._completed(type, request, null));
        }
    }

    /**
     * @param values - the result, or `null` if the request has failed
     */
    _completed (type, request, values) {
        // An aborted request completes too.
        if (this._requests.get(type) !== request) {
            return;
        }
        this._requests.delete(type);
        const kept = keptOf(this._states.get(type));
        if (values && !(kept && values.noValuesReason === TIME_BUDGET_EXCEEDED)) {
            this._setState(type, { values, time: this._now() });
        } else {
            this._setState(type, { ...kept, isFailed: true, isTimedOut: !!values, attempted: this._now() });
            if (!values) {
                this._restoreOutdated(type, request);
            }
        }
        this._requestNext();
    }

    /**
     * Values are still outdated if `request`, which was to refresh them, has brought no result.
     */
    _restoreOutdated (type, request) {
        if (request.isForOutdated) {
            this.outdate(type, 0);
        }
    }
}
