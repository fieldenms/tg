import '/resources/polymer/@polymer/polymer/polymer-legacy.js';

import '/resources/polymer/@polymer/paper-styles/color.js';

import { Polymer } from '/resources/polymer/@polymer/polymer/lib/legacy/polymer-fn.js';
import { html } from '/resources/polymer/@polymer/polymer/lib/utils/html-tag.js';

import { lettersOf } from '/resources/navigation/tg-recent-records.js';

const template = html`
    <style>
        :host {
            display: inline-flex;
            flex: none;
            align-items: center;
            justify-content: center;
            box-sizing: border-box;
            width: var(--tg-record-mark-size, 28px);
            height: var(--tg-record-mark-size, 28px);
            border: 1px solid var(--paper-blue-grey-100);
            border-radius: var(--tg-record-mark-radius, 7px);
            background-color: var(--paper-blue-grey-50);
            color: var(--paper-blue-grey-600);
            font-size: calc(var(--tg-record-mark-size, 28px) * .4);
            font-weight: 500;
            line-height: 1;
            letter-spacing: .02em;
        }
    </style>
    <span aria-hidden="true">[[_calcLetters(entityTitle)]]</span>`;

template.setAttribute('strip-whitespace', '');

/**
 * The mark of a record in lists of the navigation, where menu items have the glyph of their module: two letters that stand for the type of the record.
 * The size and the radius are specified with `--tg-record-mark-size` and `--tg-record-mark-radius`.
 */
Polymer({
    _template: template,

    is: 'tg-record-mark',

    properties: {
        /**
         * The title of the entity type.
         */
        entityTitle: String
    },

    _calcLetters: function (entityTitle) {
        return lettersOf(entityTitle);
    }
});
