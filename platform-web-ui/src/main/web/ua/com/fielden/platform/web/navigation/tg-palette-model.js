import { isFavourite, itemsByTypes, moduleOf, recordsOf } from '/resources/navigation/tg-navigation-model.js';
import { searchRegExp, splitByMatches } from '/resources/editors/tg-highlighter.js';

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
 * How well a result matches a query, the best first: by the beginning of its title, by the beginning of another word of the title, by another part of the title, and by its location.
 * The description of a record, which is shown beside its title, is as good as its location, the title of its type.
 */
const TITLE_START = 0, WORD_START = 1, TITLE_PART = 2, LOCATION = 3;

/**
 * Parts of `text`, each with `part` and `matched`, for highlighting what matches `query`.
 */
export const highlightedParts = (text, query) => splitByMatches(text || '', query.trim() ? searchRegExp(query.trim()) : null);

const rankOf = function ({ title, location, record }, query) {
    const matches = [...title.matchAll(searchRegExp(query))];
    if (matches.length > 0) {
        const startsWord = match => /[^\p{L}\p{N}]/u.test(title[match.index - 1]);
        return matches[0].index === 0 ? TITLE_START : matches.some(startsWord) ? WORD_START : TITLE_PART;
    }
    return [location, record ? record.desc : ''].some(text => text.search(searchRegExp(query)) >= 0) ? LOCATION : null;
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
    const items = [...navigation.items.values()].map(item => itemResult('Menu items', navigation, item));
    const favouritesFirst = ({ item: item1 }, { item: item2 }) => isFavourite(navigation, item2.key) - isFavourite(navigation, item1.key);
    const byTitle = (result1, result2) => result1.title.localeCompare(result2.title);
    return [
        ...matching(items, text, (result1, result2) => favouritesFirst(result1, result2) || byTitle(result1, result2)),
        ...matching(actionsOf(navigation), text, byTitle),
        ...matching(records, text, () => 0)
    ];
};
