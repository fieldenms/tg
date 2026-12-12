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

export function searchRegExp (str) {
    const pattern = RegExp.escape(str).replace(/%/gi, ".*");
    return new RegExp(pattern.includes("*") ? `^${pattern}$` : pattern, 'gi');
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
        .map(alternative => hasWildcard(alternative)
            ? `^${alternative.split(/[*%]+/).map(part => RegExp.escape(part)).join('.*')}$`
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
