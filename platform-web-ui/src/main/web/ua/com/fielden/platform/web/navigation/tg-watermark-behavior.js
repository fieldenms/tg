import '/resources/polymer/@polymer/polymer/polymer-legacy.js';

/**
 * The least distance between the watermark and other elements of the bar, in pixels.
 */
const MARGIN = 8;

/**
 * A behaviour for bars that have a watermark, which is usually the name of the application.
 * Its text and style are provided by the application (`TG_APP.watermark` and `TG_APP.watermarkStyle`).
 *
 * The style can fix the watermark anywhere, e.g. in the middle of the window.
 * Therefore the watermark has attribute `covered`, for which it should be hidden, where anything else in the bar needs its place.
 *
 * An element with this behaviour has:
 * - Element `#watermark`, which shows `_watermark` with style `_watermarkCss`.
 * - Method `_watermarkBar`, which returns the bar.
 * - Method `_watermarkNeighbours`, which returns the elements of the bar that may need the place of the watermark.
 *   A title that takes all free space is represented by its text.
 */
export const TgWatermarkBehavior = {

    properties: {
        _watermark: String,
        _watermarkCss: String
    },

    ready: function () {
        this._watermark = window.TG_APP && window.TG_APP.watermark;
        this._watermarkCss = window.TG_APP && window.TG_APP.watermarkStyle;
    },

    attached: function () {
        this._watermarkObserver = this._watermarkObserver || new ResizeObserver(() => this._updateWatermark());
        [this._watermarkBar(), this.$.watermark, ...this._watermarkNeighbours()].forEach(element => this._watermarkObserver.observe(element));
    },

    detached: function () {
        this._watermarkObserver.disconnect();
    },

    _updateWatermark: function () {
        const { watermark } = this.$;
        const place = watermark.getBoundingClientRect();
        const isCoveredBy = element => {
            const { left, right, top, bottom } = element.getBoundingClientRect();
            return left < place.right + MARGIN && right > place.left - MARGIN && top < place.bottom && bottom > place.top;
        };
        // Without a position, the watermark has a place of its own in the bar.
        watermark.toggleAttribute('covered', getComputedStyle(watermark).position !== 'static' && this._watermarkNeighbours().some(isCoveredBy));
    }
};
