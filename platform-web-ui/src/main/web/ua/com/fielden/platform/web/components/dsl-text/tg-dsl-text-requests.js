import { _requestHeaders } from '/resources/reflection/tg-request-headers.js';

/**
 * The pause in typing, in milliseconds, after which the text is analysed.
 */
const PAUSE_IN_TYPING = 500;

/**
 * The time, in milliseconds, after which a request is given up.
 */
const TIMEOUT = 10000;

/**
 * Sends requests of one kind one after another.
 * If several requests are made while another one is in progress, only the last of them is sent.
 * So, a slow server receives no more requests than it can answer.
 */
class RequestQueue {

    /**
     * @param {Function} send - sends a request for the arguments of `request`, preceded by an instance of `AbortSignal`, and returns a promise of its result.
     */
    constructor (send) {
        this._send = send;
        this._next = null;
        this._current = null;
    }

    /**
     * Returns a promise of the result of the request, or of `undefined` if the request was superseded or cancelled.
     */
    request (...args) {
        return new Promise(resolve => {
            this._dropNext();
            this._next = { args, resolve };
            if (this._current === null) {
                this._sendNext();
            }
        });
    }

    cancel () {
        this._dropNext();
        if (this._current !== null) {
            this._current.cancelled = true;
            this._current.controller.abort();
        }
    }

    _dropNext () {
        if (this._next !== null) {
            this._next.resolve(undefined);
            this._next = null;
        }
    }

    async _sendNext () {
        while (this._next !== null) {
            const { args, resolve } = this._next;
            this._next = null;
            const current = this._current = { controller: new AbortController(), cancelled: false };
            const timer = setTimeout(() => current.controller.abort(new Error(`There is no response after ${TIMEOUT} ms.`)), TIMEOUT);
            const result = await this._send(current.controller.signal, ...args);
            clearTimeout(timer);
            this._current = null;
            resolve(current.cancelled ? undefined : result);
        }
    }

}

/**
 * Requests support for a text in a domain-specific language from `DslResource`, for one editor.
 *
 * Failures are only logged, so that the editor remains usable as a plain text editor.
 * A request refused with a status of 4xx would be refused again, so there are no further requests until `reset` is called.
 */
export class DslTextRequests {

    /**
     * @param {Object} options
     * @param {Function} options.uri - returns the URI for an operation, `analysis` or `completion`.
     * @param {Function} options.body - returns the body for a text and the offset of the caret, which is `undefined` for analysis.
     * @param {Function} options.text - returns the current text.
     * @param {Function} options.isSupported - determines whether requests can be made for a text.
     * @param {Function} options.onAnalysis - is called with a text and its analysis, or `null` if there is none.
     */
    constructor ({ uri, body, text, isSupported, onAnalysis }) {
        this._uri = uri;
        this._body = body;
        this._text = text;
        this._isSupported = isSupported;
        this._onAnalysis = onAnalysis;
        this._refused = false;
        this._typedAt = -Infinity;
        this._timer = null;
        this._latestAnalysis = 0;
        this._analyses = new RequestQueue((signal, text) => this._send(signal, 'analysis', text));
        this._completions = new RequestQueue((signal, text, caret) => this._send(signal, 'completion', text, caret));
    }

    /**
     * Has to be called when the user changes the text.
     */
    typed () {
        this._typedAt = performance.now();
        this.analyse();
    }

    /**
     * Analyses the text as soon as possible, but not before a pause in typing.
     * It has to be called when the text or something that its analysis depends on has changed.
     * The results of the analyses requested before are then ignored.
     */
    analyse () {
        clearTimeout(this._timer);
        const analysis = ++this._latestAnalysis;
        this._timer = setTimeout(() => this._analyse(analysis), Math.max(0, this._typedAt + PAUSE_IN_TYPING - performance.now()));
    }

    /**
     * Returns a promise of the completions for `text` at offset `caret`, or of `null` if there are none.
     */
    async complete (text, caret) {
        const response = await this._completions.request(text, caret);
        return response ? response.completions : null;
    }

    /**
     * Cancels the requests in progress and those that are planned.
     */
    cancel () {
        clearTimeout(this._timer);
        this._analyses.cancel();
        this._completions.cancel();
    }

    /**
     * Cancels the requests for the previous entity, and allows them again if one of them was refused.
     * It has to be called when another entity is edited.
     */
    reset () {
        this.cancel();
        this._refused = false;
    }

    /**
     * @param {Number} number - the number of the analysis among those requested, the last of which is of interest.
     */
    async _analyse (number) {
        const text = this._text();
        const analysis = await this._analyses.request(text);
        if (analysis !== undefined && number === this._latestAnalysis) {
            this._onAnalysis(text, analysis);
        }
    }

    /**
     * Returns the response as an object, or `null` if there is none.
     */
    async _send (signal, operation, text, caret) {
        if (this._refused || !this._isSupported(text)) {
            return null;
        }
        const uri = this._uri(operation);
        try {
            const response = await fetch(uri, {
                method: 'POST',
                headers: { ..._requestHeaders(), 'Content-Type': 'application/json' },
                body: this._body(text, caret),
                signal
            });
            if (!response.ok) {
                this._refused = response.status >= 400 && response.status < 500;
                throw new Error(`The response has status ${response.status}.`);
            }
            return await response.json();
        } catch (error) {
            // There is no need to report a request that was cancelled, unlike one that was given up.
            if (error.name !== 'AbortError') {
                console.warn(`Language support [${uri}] is not available.`, error);
            }
            return null;
        }
    }

}
