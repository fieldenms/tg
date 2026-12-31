import { html } from '/resources/polymer/@polymer/polymer/lib/utils/html-tag.js';

/**
 * The background of the parts of texts that match what a user has typed, in the autocompleter of entity editors, collectional editors, the palette and the Security Matrix.
 * It is defined on the document, so that it reaches elements in any shadow root.
 */
const searchMatchStyle = html`
    <custom-style>
        <style>
            html {
                --tg-search-match-background: #ffff46;
            }
        </style>
    </custom-style>`;
document.head.appendChild(searchMatchStyle.content);

/**
 * The background of matched parts, for styles that are assigned in code, e.g. `element.style.backgroundColor = SEARCH_MATCH_BACKGROUND`.
 */
export const SEARCH_MATCH_BACKGROUND = 'var(--tg-search-match-background)';

/**
 * Escapes the special RegExp characters to convert the specified string
 * to a form, suitable for matching 'as is'.
 *
 * This enables usage of characters like +([. to be used for exact matching.
 * See more: http://stackoverflow.com/questions/3115150/how-to-escape-regular-expression-special-characters-using-javascript
 *           https://github.com/benjamingr/RegExp.escape
 */
RegExp.escape = function (text) {
    return text.replace(/[-[\]{}()*+?.,\\^$|#\s]/g, "\\$&");
}

/**
 * Returns a pattern that matches a whole text, which has `parts` in their order and any characters between them.
 *
 * Users can type any number of wildcards, so the time to match must not depend on the number of ways to place the parts in a text, as it would with `.*` between all of them.
 * If a text matches, it does so with the first occurrence of each part after the former one.
 * That occurrence is found by a lookahead, which is not tried again once it has matched, and the text up to the end of it is then consumed by a reference to the group.
 *
 * @param {Array} parts - strings, which match themselves
 * @param {String} groupPrefix - the beginning of the names of groups, which need to be unique in a regular expression
 */
function wildcardPattern (parts, groupPrefix = 'part') {
    const [first, ...others] = parts.map(part => RegExp.escape(part));
    const last = others.pop();
    const middle = others.map((part, index) => `(?=(?<${groupPrefix}${index}>.*?${part}))\\k<${groupPrefix}${index}>`).join('');
    return last === undefined ? `^${first}$` : `^${first}${middle}.*${last}$`;
}

/**
 * Converts `str` to a regular expression that matches it anywhere in a text, ignoring case.
 * If there are `%`, which stand for any characters, or `*`, which matches itself, the whole text is matched.
 */
export function searchRegExp (str) {
    const parts = str.split(/%+/);
    return new RegExp(parts.length > 1 || str.includes('*') ? wildcardPattern(parts) : RegExp.escape(str), 'gi');
}

/**
 * Converts the text of a filter to a regular expression that matches the titles accepted by the filter.
 *
 * - Commas separate alternatives, with spaces around them ignored, and a title matches when any alternative does.
 * - `*` and `%` stand for any characters.
 *   An alternative with either of them matches the whole title, and one without matches anywhere in the title.
 * - Every other character matches itself, ignoring case.
 *
 * The same expression finds the matched parts of a title, see `splitByMatches`.
 *
 * @param {String} text - the text of a filter
 * @returns {RegExp} the regular expression, or `null` if the text has no alternatives and so accepts every title
 */
export function filterRegExp (text) {
    const hasWildcard = alternative => /[*%]/.test(alternative);
    const patterns = text.split(',').map(alternative => alternative.trim()).filter(alternative => alternative !== '')
        // Where several alternatives match at the same position, the first one is found, so those that match more of a title go first.
        .sort((a, b) => hasWildcard(b) - hasWildcard(a) || b.length - a.length)
        .map((alternative, index) => hasWildcard(alternative)
            ? wildcardPattern(alternative.split(/[*%]+/), `part${index}_`)
            : RegExp.escape(alternative));
    return patterns.length > 0 ? new RegExp(patterns.join('|'), 'gi') : null;
}

/**
 * Splits `text` into the parts that match `regExp` and those between them, in sequential order.
 *
 * @param {String} text
 * @param {RegExp} regExp - a global regular expression, or `null` if there is nothing to match
 * @returns {Array} objects with the text of a part in `part`, and whether it is matched in `matched`
 */
export function splitByMatches (text, regExp) {
    const parts = [];
    const addPart = (part, matched) => part && parts.push({ part, matched });
    let startIndex = 0;
    for (const match of regExp ? text.matchAll(regExp) : []) {
        addPart(text.substring(startIndex, match.index), false);
        addPart(match[0], true);
        startIndex = match.index + match[0].length;
    }
    addPart(text.substring(startIndex), false);
    return parts;
}

/* 
    * Method that identifies matching parts in the str for the searchQuery.
    * Returns an array of objects representing matched and non-matched parts of the str in sequential order.
    * It is used to identify those parts that needs to be highlighted during rendering.
    */
export function matchedParts (str, searchQuery) {
    const text = (str ? str : "").replace(/\s/g, " ");
    const parts = [];
    // if all is matched then return a single value
    if ("%" == searchQuery) {
        parts.push({
            part: text,
            matched: false
        });
        return parts;
    } else if ('' == searchQuery) {
        return parts;
    }

    // otherwise split 
    return splitByMatches(text, searchRegExp(searchQuery));
}
