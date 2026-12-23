/**
 * The navigation model: the main menu of the current user as the navigation presents it, together with the settings of the user.
 *
 * The model is a plain object that is never changed, so that it can be bound to any number of elements.
 * Each change of a setting produces a new model with one of the `with...` functions of this module, which share whatever has not been changed.
 *
 * `tg-app-template` holds the only instance of the model, see `TgNavigationBehavior`.
 * It is created from entity `Menu`, where modules, groups and items are in the default order, and `position` provides the order chosen by the user.
 *
 * - `modules`: the modules that have items, in the order of the user.
 *   Each has `key` (the title that identifies it), `desc`, `icon`, `glyph`, `bgColor`, `captionBgColor`, `defaultIndex`, `entries`, and `source`, which is the respective `ModuleMenu` entity.
 * - `entries` of a module: groups and items, in the order of the user.
 *   A group has `key` (the title that identifies it), `title`, `desc`, `icon`, `isGroup`, `collapsed`, `defaultIndex` and `items`.
 *   An item has `key` (the type that identifies it, such as `MiWorkOrder`), `title`, `desc`, `icon`, `path`, `location`, `isCentre`, `eventSourceClass`, `defaultIndex`, and `module` and `captionBgColor` of its module.
 *   `path` is the URI-encoded path of the item, as in `#/Module/Group/Item`, `location` is the place of the item in the menu, as in `Module › Group`, and `isCentre` tells whether the item opens an Entity Centre.
 *   `eventSourceClass` identifies the SSE events that tell about changes of the data of the centre, and is `null` if there are none.
 * - `items`: a map from types to items.
 * - `favourites`: the types of favourite items, in the order of the user.
 * - `recent`: the types of recently opened items, the latest first.
 * - `records`: recently opened records, i.e., persisted entities that have been shown in dialogs, the latest first.
 *   Each has `type`, the full name of its entity type, `id`, and `time`, when it was opened or saved last, in milliseconds, which is missing if it was recorded without it.
 *   A record also has `isRefused` if it could not be opened the last time, as the server has refused that.
 * - `recordsIncluded`: whether the application includes any entity types into recent records. If not, there are no records, and nothing that is shown should refer to them.
 * - `recordDetails`: what is shown for recent records, see `recordsOf`.
 * - `recordsState`: `LOADING` or `FAILED` if the details of recent records are being requested, or could not be, and `null` otherwise.
 * - `classicNavigation`: whether the user has chosen the classic navigation rather than the new one.
 */

/**
 * The number of recently opened items that are kept.
 */
export const MAX_RECENT_ITEMS = 10;

/**
 * The number of recently opened records that are kept, in addition to items.
 */
export const MAX_RECENT_RECORDS = 10;

/**
 * The values of `recordsState`.
 */
export const LOADING = 'loading', FAILED = 'failed';

const byPosition = (entity1, entity2) => entity1.position - entity2.position;

const hasItems = entity => !!entity.menu && entity.menu.length > 0;

const pathOf = (...titles) => titles.map(encodeURIComponent).join('/');

/**
 * Decodes a part of a URI, which is returned as is if it is malformed, e.g. because it has been typed in the address bar.
 */
const decoded = function (part) {
    try {
        return decodeURIComponent(part);
    } catch (e) {
        return part;
    }
};

/**
 * Transforms each entity of `entities`, and returns the results in the order of the user.
 */
const inUserOrder = function (entities, transform) {
    const defaultIndices = new Map(entities.map((entity, index) => [entity, index]));
    return [...entities].sort(byPosition).map(entity => ({ ...transform(entity), defaultIndex: defaultIndices.get(entity) }));
};

const createItem = (entity, module, group) => ({
    key: entity.itemType,
    title: entity.key,
    desc: entity.desc,
    icon: entity.icon,
    path: group ? pathOf(module.key, group.key, entity.key) : pathOf(module.key, entity.key),
    location: group ? `${module.key} › ${group.key}` : module.key,
    isCentre: !!entity.view && entity.view.viewType === 'centre',
    eventSourceClass: (entity.view && entity.view.attrs && entity.view.attrs.eventSourceClass) || null,
    module: module.key,
    captionBgColor: module.captionBgColor
});

const createEntry = (entity, module) => !hasItems(entity) ? createItem(entity, module) : {
    key: entity.key,
    title: entity.key,
    desc: entity.desc,
    icon: entity.icon,
    isGroup: true,
    collapsed: !!entity.collapsed,
    items: inUserOrder(entity.menu, item => createItem(item, module, entity))
};

const createModule = entity => ({
    key: entity.key,
    desc: entity.desc,
    icon: entity.icon,
    glyph: entity.glyph,
    bgColor: entity.bgColor,
    captionBgColor: entity.captionBgColor,
    source: entity,
    entries: inUserOrder(entity.menu, entry => createEntry(entry, entity))
});

/**
 * Returns the items of `module`, including those in groups.
 */
export const itemsOf = module => module.entries.flatMap(entry => entry.isGroup ? entry.items : [entry]);

/**
 * Creates a model from `menu`, an entity of type `Menu`, `recent`, the types of recently opened items, and recently opened `records`, which are disregarded unless `recordsIncluded`.
 */
export const createNavigation = function (menu, recent, records = [], recordsIncluded = true) {
    const modules = inUserOrder(menu.menu, entity => hasItems(entity) ? createModule(entity) : null).filter(module => module.source);
    const items = new Map();
    // An item can be in several places of the menu, and the first one in the default order represents it.
    menu.menu.forEach(entity => {
        const module = modules.find(module => module.source === entity);
        if (module) {
            const byDefaultOrder = (entry1, entry2) => entry1.defaultIndex - entry2.defaultIndex;
            [...module.entries].sort(byDefaultOrder)
                .flatMap(entry => entry.isGroup ? [...entry.items].sort(byDefaultOrder) : [entry])
                .forEach(item => {
                    if (!items.has(item.key)) {
                        items.set(item.key, item);
                    }
                });
        }
    });
    return {
        modules,
        items,
        favourites: [...menu.favourites || []],
        recent: [...recent],
        records: recordsIncluded ? [...records] : [],
        recordsIncluded,
        recordDetails: new Map(),
        recordsState: null,
        classicNavigation: !!menu.classicNavigation
    };
};

/**
 * Returns the types of the items of `entity`, a module or a group, including those in groups.
 */
const typesOf = entity => entity.menu.flatMap(entry => hasItems(entry) ? typesOf(entry) : [entry.itemType]);

/**
 * Returns `entity`, a module or a group, with only those of its items whose types are among `types`, and without groups that are left without items.
 */
const restrictedTo = (entity, types) => ({
    ...entity,
    menu: entity.menu
        .map(entry => hasItems(entry) ? restrictedTo(entry, types) : entry)
        .filter(entry => hasItems(entry) || types.has(entry.itemType))
});

/**
 * Returns the model of `menu`, which has been loaded again, e.g. after a setting has been saved in another tab: its favourites, order and collapsed groups, and its items, of which some may no longer be accessible.
 *
 * Items that the application was not loaded with, e.g. those that have become accessible since, are left out, together with their favourites:
 * the pages of modules are created from the menu that the application was loaded with, so this tab has no page for them, and they appear once the application is loaded again.
 *
 * What the device keeps stays as it is in `navigation`: recent items and records, and the details of records.
 * So does the choice of the classic or the new navigation, which a tab keeps until the application is loaded again, so that the two can be compared side by side.
 *
 * @param modules - the `ModuleMenu` entities of the menu that the application was loaded with.
 *   They are the sources of modules, as their tile actions have been prepared to run in this tab, and elements tell modules apart by them.
 *   Tile actions do not depend on access, so they are the same.
 */
export const withMenu = function (navigation, menu, modules) {
    const sources = new Map(modules.map(entity => [entity.key, entity]));
    const restricted = {
        ...menu,
        menu: menu.menu.map(entity => sources.has(entity.key) ? restrictedTo(entity, new Set(typesOf(sources.get(entity.key)))) : { ...entity, menu: [] })
    };
    const loaded = createNavigation(restricted, navigation.recent, navigation.records, navigation.recordsIncluded);
    return {
        ...loaded,
        modules: loaded.modules.map(module => ({ ...module, source: sources.get(module.key) })),
        favourites: loaded.favourites.filter(type => loaded.items.has(type)),
        recordDetails: navigation.recordDetails,
        recordsState: navigation.recordsState,
        classicNavigation: navigation.classicNavigation
    };
};

/**
 * Returns the items for `types`, without those that are not in the menu, such as items that the user can no longer access.
 */
export const itemsByTypes = (navigation, types) => types.map(type => navigation.items.get(type)).filter(item => item);

/**
 * Returns the module that `item` belongs to.
 */
export const moduleOf = (navigation, item) => navigation.modules.find(module => module.key === item.module);

export const isFavourite = (navigation, type) => navigation.favourites.includes(type);

/**
 * Returns the titles that make up `path` of a URI, the first of which is the title of a module, unless the path leads outside of modules, as `/menu` does.
 */
export const titlesOf = path => (path || '').split('?')[0].split('/').filter(part => part !== '').map(decoded);

/**
 * Returns the place in the menu that `path` of a URI leads to: `module`, and `item` if the path goes as far as a menu item.
 * Returns an empty object if there is no such module in the menu, which is the case for the main menu itself, and for links to Entity Masters.
 *
 * An item can be followed by the identifier of a centre configuration and by parameters, as in `/Module/Group/Item/8469d323?criterion=value`.
 */
export const locate = function (navigation, path) {
    const titles = titlesOf(path);
    const module = navigation.modules.find(module => module.key === titles[0]);
    if (!module) {
        return {};
    }
    const entry = module.entries.find(entry => entry.title === titles[1]);
    const item = entry && entry.isGroup ? entry.items.find(item => item.title === titles[2]) : entry;
    return item ? { module, item } : { module };
};

/**
 * Determines whether `path` of a URI leads to a module or a menu item that is not in the menu.
 * The menu consists of what the user has access to, so this is the case both for items without access and for those that do not exist.
 *
 * The main menu, the menu of a module, which is `/Module` or `/Module/_`, a group, and links to Entity Masters are not missing.
 */
export const isMissing = function (navigation, path) {
    const [moduleTitle, entryTitle, itemTitle] = titlesOf(path);
    if (!moduleTitle || ['menu', 'master', 'tiny'].includes(moduleTitle)) {
        return false;
    }
    const { module, item } = locate(navigation, path);
    if (!module || item) {
        return !module;
    }
    const isGroup = module.entries.some(entry => entry.isGroup && entry.title === entryTitle);
    return isGroup ? !!itemTitle : !!entryTitle && entryTitle !== '_';
};

// Order

/**
 * Returns a copy of `list`, where the element at index `from` has been moved to index `to`.
 */
export const moved = function (list, from, to) {
    const result = [...list];
    result.splice(to, 0, ...result.splice(from, 1));
    return result;
};

/**
 * Returns the index to which an element at index `from` moves, when it is dragged over the element at index `over`.
 *
 * The element takes the place before or after the one that it is over, depending on the half of that element where the pointer is.
 * This way, dragging over an element of a different height, such as a small item over a large group, does not make the two change places repeatedly.
 */
export const dropIndex = function (from, over, isInFirstHalf) {
    const gap = isInFirstHalf ? over : over + 1;
    return from < gap ? gap - 1 : gap;
};

/**
 * Returns `list` in the order of `keys`.
 * Elements that are missing from `keys` go last, and retain their relative order.
 */
const inOrderOf = function (list, keys) {
    const indices = new Map(keys.map((key, index) => [key, index]));
    const indexOf = element => indices.has(element.key) ? indices.get(element.key) : keys.length;
    return [...list].sort((element1, element2) => indexOf(element1) - indexOf(element2));
};

const inDefaultOrder = list => [...list].sort((element1, element2) => element1.defaultIndex - element2.defaultIndex);

const isInDefaultOrder = list => list.every((element, index) => index === 0 || list[index - 1].defaultIndex < element.defaultIndex);

const withModule = (navigation, key, change) => ({
    ...navigation,
    modules: navigation.modules.map(module => module.key === key ? change(module) : module)
});

const withGroup = (navigation, moduleKey, key, change) => withModule(navigation, moduleKey, module => ({
    ...module,
    entries: module.entries.map(entry => entry.isGroup && entry.key === key ? change(entry) : entry)
}));

/**
 * Returns a model with `keys` as the order of modules, if `moduleKey` is not specified, of the entries of that module, or of the items of group `groupKey` in it.
 */
export const withOrder = function (navigation, moduleKey, groupKey, keys) {
    return !moduleKey ? { ...navigation, modules: inOrderOf(navigation.modules, keys) }
        : !groupKey ? withModule(navigation, moduleKey, module => ({ ...module, entries: inOrderOf(module.entries, keys) }))
        : withGroup(navigation, moduleKey, groupKey, group => ({ ...group, items: inOrderOf(group.items, keys) }));
};

/**
 * Returns a model with the default order of modules, if `moduleKey` is not specified, or of the entries of that module, including the items of its groups.
 */
export const withDefaultOrder = function (navigation, moduleKey) {
    return !moduleKey ? { ...navigation, modules: inDefaultOrder(navigation.modules) }
        : withModule(navigation, moduleKey, module => ({
            ...module,
            entries: inDefaultOrder(module.entries).map(entry => entry.isGroup ? { ...entry, items: inDefaultOrder(entry.items) } : entry)
        }));
};

/**
 * Determines whether the user has changed the order of modules.
 */
export const areModulesReordered = navigation => !isInDefaultOrder(navigation.modules);

/**
 * Determines whether the user has changed the order of the entries of `module`, or of the items of its groups.
 */
export const areEntriesReordered = module => !isInDefaultOrder(module.entries) || module.entries.some(entry => entry.isGroup && !isInDefaultOrder(entry.items));

// Other settings

export const withGroupCollapsed = (navigation, moduleKey, groupKey, collapsed) => withGroup(navigation, moduleKey, groupKey, group => ({ ...group, collapsed }));

/**
 * Returns a model where the item of `type` is the last of favourites, or not one of them, depending on `favourite`.
 */
export const withFavourite = function (navigation, type, favourite) {
    const others = navigation.favourites.filter(other => other !== type);
    return { ...navigation, favourites: favourite ? [...others, type] : others };
};

export const withFavourites = (navigation, types) => ({ ...navigation, favourites: [...types] });

export const withClassicNavigation = (navigation, classicNavigation) => ({ ...navigation, classicNavigation });

/**
 * Returns a model where the item of `type` is the latest of `recent` items, of which only those that are in the menu are kept.
 */
export const withRecentItem = (navigation, recent, type) => ({
    ...navigation,
    recent: [type, ...recent.filter(other => other !== type && navigation.items.has(other))].slice(0, MAX_RECENT_ITEMS)
});

/**
 * Returns a model with `recent` items, as another tab has kept them on the device.
 */
export const withRecent = (navigation, recent) => ({ ...navigation, recent: [...recent] });

/**
 * Returns a model with recent `records`, as another tab has kept them on the device, which are disregarded unless the application includes any types.
 */
export const withRecords = (navigation, records) => ({ ...navigation, records: navigation.recordsIncluded ? [...records] : [] });

const isSameRecord = (record1, record2) => record1.type === record2.type && record1.id === record2.id;

/**
 * Returns a string that identifies `record` among records of all types.
 */
export const keyOfRecord = ({ type, id }) => `${type}/${id}`;

/**
 * Returns a model where `record` is the latest of recent `records`.
 */
export const withRecentRecord = (navigation, records, record) => ({
    ...navigation,
    records: [record, ...records.filter(other => !isSameRecord(other, record))].slice(0, MAX_RECENT_RECORDS)
});

/**
 * Returns a model with recent `records`, except for those that are among `dropped`.
 */
export const withoutRecentRecords = (navigation, records, dropped) => ({
    ...navigation,
    records: records.filter(record => !dropped.some(other => isSameRecord(record, other)))
});

/**
 * Returns a model where `record` is marked as refused, if it is one of recent `records`.
 * It retains its place, and loses the mark once it is opened, see `withRecentRecord`.
 */
export const withRefusedRecord = (navigation, records, record) => ({
    ...navigation,
    records: records.map(other => isSameRecord(other, record) ? { ...other, isRefused: true } : other)
});

/**
 * Returns a model with `details` of recent records, and the state of obtaining them.
 *
 * @param details - a map from the keys of records, as returned by `keyOfRecord`, to objects with `title`, `desc` and `location`
 */
export const withRecordDetails = (navigation, details, state) => ({ ...navigation, recordDetails: new Map(details), recordsState: state });

/**
 * Returns recent records as they are to be shown, without those that have no details yet.
 * As for menu items, each has `title`, `desc` and `location`: the key of the entity, its description, and the title of its type.
 */
export const recordsOf = navigation => navigation.records
    .filter(record => navigation.recordDetails.has(keyOfRecord(record)))
    .map(record => ({ ...record, ...navigation.recordDetails.get(keyOfRecord(record)) }));

/**
 * Returns the text to show in addition to recent records, or in place of them, which is empty if there is nothing to tell.
 */
export const noteOnRecords = navigation => navigation.records.length === 0 ? 'Records that you open on this device appear here.'
    : navigation.recordsState === FAILED ? 'Recent records could not be loaded.'
    : navigation.recordsState === LOADING && recordsOf(navigation).length === 0 ? 'Loading…'
    : '';

/**
 * Parses a list in the local storage, of which only the elements that satisfy `isValid` are returned.
 * A value that is missing or is not a list, e.g. because it has been edited, stands for an empty one.
 */
const parseList = function (value, isValid) {
    try {
        return JSON.parse(value).filter(isValid);
    } catch (e) {
        return [];
    }
};

/**
 * Parses the value that holds the types of recently opened items in the local storage.
 */
export const parseRecent = value => parseList(value, type => typeof type === 'string');

/**
 * Parses the value that holds recently opened records in the local storage.
 */
export const parseRecentRecords = value => parseList(value, record => !!record && typeof record.type === 'string' && Number.isSafeInteger(record.id))
    .map(({ type, id, time, isRefused }) => ({ type, id, ...Number.isSafeInteger(time) && { time }, ...isRefused === true && { isRefused } }));
