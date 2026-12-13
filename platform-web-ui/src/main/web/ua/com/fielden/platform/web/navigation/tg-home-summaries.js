/**
 * The values of the cards on Home: when they are requested, for how long they are kept, and how they are labelled.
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

/**
 * Requests the values of cards, at most `MAX_REQUESTS` at a time, and keeps them for `TIME_TO_LIVE`.
 *
 * Each menu item, which is identified by its type, has a state that is returned by `stateOf`:
 *
 * - `null`: the values have not been requested;
 * - `{ isLoading: true }`: they are being requested, or wait for their turn;
 * - `{ values }`: the result;
 * - `{ isFailed: true }`: the request has failed.
 */
export class HomeSummaries {

    /**
     * @param request - a function that requests the values for a type, and returns `{ completes, abort }`: a promise of the values, and a function that aborts the request
     * @param changed - a function that is called with a type when its state has changed
     * @param now - the current time in milliseconds
     */
    constructor ({ request, changed, now = Date.now }) {
        this._request = request;
        this._changed = changed;
        this._now = now;
        this._states = new Map();
        // The types that wait for their turn.
        this._queue = [];
        // Requests in progress by type.
        this._requests = new Map();
    }

    stateOf (type) {
        return this._states.get(type) || null;
    }

    /**
     * Requests the values for `types` in this order, except for those that are known.
     * Other types that wait for their turn are no longer needed.
     */
    load (types) {
        const dropped = this._queue.filter(type => !types.includes(type));
        this._queue = types.filter(type => !this._requests.has(type) && !this._isFresh(this._states.get(type)));
        dropped.forEach(type => this._setState(type, null));
        this._queue.forEach(type => this._setState(type, { isLoading: true }));
        this._requestNext();
    }

    /**
     * Requests the values for `types` again.
     */
    reload (types) {
        types.filter(type => !this._requests.has(type) && !this._queue.includes(type)).forEach(type => {
            this._queue.push(type);
            this._setState(type, { isLoading: true });
        });
        this._requestNext();
    }

    /**
     * Aborts the requests that are in progress, and abandons those that wait for their turn.
     */
    abandon () {
        const requests = [...this._requests];
        const types = [...this._queue, ...this._requests.keys()];
        this._queue = [];
        this._requests.clear();
        requests.forEach(([, request]) => request.abort());
        types.forEach(type => this._setState(type, null));
    }

    /**
     * Forgets the values for `type`, which may no longer be up to date.
     */
    forget (type) {
        if (this._states.has(type) && !this._queue.includes(type) && !this._requests.has(type)) {
            this._setState(type, null);
        }
    }

    _isFresh (state) {
        return !!state && !!state.values && this._now() - state.time < TIME_TO_LIVE;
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
            const request = this._request(type);
            this._requests.set(type, request);
            request.completes.then(
                values => this._completed(type, request, { values, time: this._now() }),
                () => this._completed(type, request, { isFailed: true })
            );
        }
    }

    _completed (type, request, state) {
        // An aborted request completes too.
        if (this._requests.get(type) === request) {
            this._requests.delete(type);
            this._setState(type, state);
            this._requestNext();
        }
    }
}
