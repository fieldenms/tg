import '/resources/polymer/@polymer/polymer/polymer-legacy.js';
import '/resources/polymer/@polymer/iron-icon/iron-icon.js';

import '/resources/images/tg-glyphs.js';

import { Polymer } from '/resources/polymer/@polymer/polymer/lib/legacy/polymer-fn.js';
import { html } from '/resources/polymer/@polymer/polymer/lib/utils/html-tag.js';
import { IronMeta } from '/resources/polymer/@polymer/iron-meta/iron-meta.js';

const template = html`
    <style>
        :host {
            display: inline-flex;
            align-items: center;
            justify-content: center;
            flex: none;
            overflow: hidden;
            width: var(--tg-module-glyph-size, 36px);
            height: var(--tg-module-glyph-size, 36px);
            border-radius: var(--tg-module-glyph-radius, 10px);
            color: white;
        }
        iron-icon {
            width: 61%;
            height: 61%;
        }
        iron-icon.illustration {
            width: 110%;
            height: 110%;
            flex: none;
        }
    </style>
    <iron-icon class$="[[_calcClass(_shownGlyph)]]" icon="[[_calcIcon(_shownGlyph, icon)]]" style$="[[_calcIconStyle(_shownGlyph, bgColor)]]"></iron-icon>`;

template.setAttribute('strip-whitespace', '');

/**
 * The icon set of icons that are named without one, the same as for `iron-icon`.
 */
const DEFAULT_ICONSET = 'icons';

const iconsets = new IronMeta({ type: 'iconset' });

/**
 * Determines whether `icon`, such as `tg-glyphs:wrench`, is in one of the icon sets that are loaded.
 */
const isLoaded = function (icon) {
    const [name, iconsetName = DEFAULT_ICONSET] = icon.split(':').reverse();
    const iconset = iconsets.byKey(iconsetName);
    return !!iconset && iconset.getIconNames().includes(`${iconsetName}:${name}`);
};

/**
 * Unknown glyphs that have been reported, as the same glyph is shown by several elements.
 */
const reportedGlyphs = new Set();

/**
 * A rounded tile that represents a module where its illustration would be too detailed.
 *
 * It shows the glyph of the module in white on the caption colour of the module, or the illustration on the background colour, if the module has no glyph.
 * The illustration is also shown for a glyph that is not in any of the loaded icon sets, e.g. because its name is mistyped, which is reported with a warning in the console.
 * The size and the radius are specified with `--tg-module-glyph-size` and `--tg-module-glyph-radius`.
 *
 * All properties are reflected to attributes, so that a copy of this element, such as the one in a drag image, shows the same.
 */
Polymer({
    _template: template,

    is: 'tg-module-glyph',

    properties: {
        glyph: {
            type: String,
            reflectToAttribute: true,
            observer: '_updateShownGlyph'
        },
        icon: {
            type: String,
            reflectToAttribute: true
        },
        bgColor: {
            type: String,
            reflectToAttribute: true
        },
        captionBgColor: {
            type: String,
            reflectToAttribute: true
        },

        /**
         * The glyph if it can be shown, or `null` if the illustration is shown.
         */
        _shownGlyph: {
            type: String,
            value: null
        }
    },

    observers: ['_colourChanged(_shownGlyph, bgColor, captionBgColor)'],

    created: function () {
        this._updateShownGlyph = this._updateShownGlyph.bind(this);
    },

    attached: function () {
        // An icon set can be loaded after this element has been created.
        window.addEventListener('iron-iconset-added', this._updateShownGlyph);
        this._updateShownGlyph();
    },

    detached: function () {
        window.removeEventListener('iron-iconset-added', this._updateShownGlyph);
    },

    _updateShownGlyph: function () {
        this._shownGlyph = this.glyph && isLoaded(this.glyph) ? this.glyph : null;
        if (this.glyph && !this._shownGlyph && !reportedGlyphs.has(this.glyph)) {
            reportedGlyphs.add(this.glyph);
            console.warn(`Glyph [${this.glyph}] is not in any of the loaded icon sets. The illustration of the module is shown instead.`);
        }
    },

    _colourChanged: function (_shownGlyph, bgColor, captionBgColor) {
        this.style.backgroundColor = (_shownGlyph ? captionBgColor : bgColor) || '';
    },

    _calcClass: function (_shownGlyph) {
        return _shownGlyph ? '' : 'illustration';
    },

    _calcIcon: function (_shownGlyph, icon) {
        return _shownGlyph || icon;
    },

    /**
     * Illustrations are drawn for the background colour of the module as the current colour, the same as on tiles.
     */
    _calcIconStyle: function (_shownGlyph, bgColor) {
        return _shownGlyph ? '' : `color: ${bgColor};`;
    }
});
