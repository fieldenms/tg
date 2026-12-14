import { isFavourite, itemsByTypes, moduleOf, recordsOf } from '/resources/navigation/tg-navigation-model.js';
import '/resources/editors/tg-highlighter.js'; // for RegExp.escape

/**
 * The content of the palette: menu items, tile actions and recent records that match a query, as pure functions over the navigation model, see `tg-navigation-model.js`.
 *
 * A result is an object with:
 *
 * - `section`: the title of the section that it belongs to;
 * - `item` of the model, `action`, an entity of type `Action`, or `record` of the model;
 * - `module` of the model, where the item or the action is listed;
 * - `title`, `location` and `desc`.
 */

/**
 * The title of the section with recent records.
 */
export const RECORDS = 'Recent records';

/**
 * How well a result matches a query, the best first:
 *
 * - the title starts with the query;
 * - another word of the title does;
 * - the title has the query elsewhere;
 * - the title has all words of the query, but apart or in another order;
 * - the location has the query;
 * - the title and the location have all words of the query together.
 *
 * The description of a record, which is shown beside its title, is as good as its location, the title of its type.
 */
const TITLE_START = 0, WORD_START = 1, TITLE_PART = 2, TITLE_WORDS = 3, LOCATION = 4, ALL_WORDS = 5;

/**
 * Converts `text` to regular expressions for its parts between wildcards `*` and `%`.
 * Each part matches itself, ignoring case, and there are none if `text` has only wildcards and spaces.
 */
const partsOf = text => text.split(/[*%]+/).filter(part => part.trim() !== '').map(part => new RegExp(RegExp.escape(part), 'gi'));

/**
 * Parses a query, which is searched for as it is (`whole`), and as separate `words`, each of them being an array of parts between wildcards.
 * There are no words if the query has only wildcards, which every result matches.
 */
const parse = function (query) {
    const words = query.split(/\s+/).filter(word => word !== '');
    return { whole: partsOf(words.join(' ')), words: words.map(partsOf).filter(parts => parts.length > 0) };
};

/**
 * Returns the matches of `parts` in `text`, where the parts follow each other with any characters between them.
 * A match is an array with the start and the end of each part.
 *
 * The text is searched only forwards: if a part does not occur after the former one, there are no further matches, wherever they would start.
 */
const matchesOf = function (text, parts) {
    const matches = [];
    let position = 0;
    while (parts.length > 0) {
        const match = [];
        for (const part of parts) {
            part.lastIndex = position;
            const found = part.exec(text);
            if (!found) {
                return matches;
            }
            position = part.lastIndex;
            match.push([found.index, position]);
        }
        matches.push(match);
    }
    return matches;
};

const has = (text, parts) => matchesOf(text, parts).length > 0;

/**
 * Parts of `text`, each with `part` and `matched`, for highlighting what matches `query`: the whole of it, or else its words.
 * What wildcards stand for is not highlighted.
 */
export const highlightedParts = function (text, query) {
    const { whole, words } = parse(query);
    const shown = text || '';
    const matches = matchesOf(shown, whole);
    const ranges = [];
    (matches.length > 0 ? matches : words.flatMap(word => matchesOf(shown, word))).flat().sort(([start1], [start2]) => start1 - start2).forEach(([start, end]) => {
        const last = ranges.at(-1);
        // The matches of different words can overlap.
        if (last && start <= last[1]) {
            last[1] = Math.max(last[1], end);
        } else {
            ranges.push([start, end]);
        }
    });
    const borders = [0, ...ranges.flat(), shown.length];
    // Matched and other parts alternate.
    return borders.slice(1).map((end, index) => ({ part: shown.substring(borders[index], end), matched: index % 2 === 1 })).filter(({ part }) => part !== '');
};

const rankOf = function ({ title, location, record }, { whole, words }) {
    const matches = matchesOf(title, whole);
    if (matches.length > 0) {
        const starts = matches.map(([[start]]) => start);
        const startsWord = start => /[^\p{L}\p{N}]/u.test(title[start - 1]);
        return starts[0] === 0 ? TITLE_START : starts.some(startsWord) ? WORD_START : TITLE_PART;
    }
    const places = [location, record ? record.desc : ''];
    return words.every(word => has(title, word)) ? TITLE_WORDS
        : places.some(text => has(text, whole)) ? LOCATION
        : words.every(word => [title, ...places].some(text => has(text, word))) ? ALL_WORDS
        : null;
};

/**
 * Returns those of `results` that match `query`, the best matches first, and those that match equally well in the order of `compare`.
 */
const matching = (results, query, compare) => results
    .map(result => ({ result, rank: rankOf(result, query) }))
    .filter(({ rank }) => rank !== null)
    .sort((match1, match2) => match1.rank - match2.rank || compare(match1.result, match2.result))
    .map(({ result }) => result);

const itemResult = (section, navigation, item) => ({ section, item, module: moduleOf(navigation, item), title: item.title, location: item.location, desc: item.desc });

const recordResult = record => ({ section: RECORDS, record, title: record.title, location: record.location, desc: record.desc });

/**
 * Identifies an action by what it opens and how it is presented, as actions have no identifiers of their own.
 */
const identityOf = action => JSON.stringify([action.key, action.componentUri, action.desc, action.longDesc]);

/**
 * Returns the tile actions of the modules of `navigation`, i.e., of those that have items for the user, in the order of the modules.
 * An action of several modules is listed once, under the first of them.
 */
export const actionsOf = function (navigation) {
    const results = new Map();
    navigation.modules.forEach(module => module.source.actions.forEach(action => {
        const identity = identityOf(action);
        if (!results.has(identity)) {
            results.set(identity, { section: 'Actions', action, module, title: action.desc, location: module.key, desc: action.longDesc });
        }
    }));
    return [...results.values()];
};

/**
 * Returns the results for `query`: menu items, each listed once, followed by tile actions and recent records.
 * Among menu items that match equally well, favourites go first, and records that match equally well remain in their order.
 *
 * A result needs to have all words of the query, each in its title, its location or, for a record, its description.
 * Wildcards `*` and `%` stand for any characters within a word or between words.
 *
 * Without a query, the results are favourites, and recently opened items and records.
 */
export const resultsFor = function (navigation, query) {
    const text = query.trim();
    const records = recordsOf(navigation).map(recordResult);
    if (!text) {
        const recent = navigation.recent.filter(type => !isFavourite(navigation, type));
        return [
            ...itemsByTypes(navigation, navigation.favourites).map(item => itemResult('Favourites', navigation, item)),
            ...itemsByTypes(navigation, recent).map(item => itemResult(navigation.recordsIncluded ? 'Recent menu items' : 'Recent', navigation, item)),
            ...records
        ];
    }
    const parsed = parse(text);
    const items = [...navigation.items.values()].map(item => itemResult('Menu items', navigation, item));
    const favouritesFirst = ({ item: item1 }, { item: item2 }) => isFavourite(navigation, item2.key) - isFavourite(navigation, item1.key);
    const byTitle = (result1, result2) => result1.title.localeCompare(result2.title);
    return [
        ...matching(items, parsed, (result1, result2) => favouritesFirst(result1, result2) || byTitle(result1, result2)),
        ...matching(actionsOf(navigation), parsed, byTitle),
        ...matching(records, parsed, () => 0)
    ];
};
