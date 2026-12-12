/* TG Web UI — navigation prototype.
 * A real menu, centre criteria/columns, compound-master menus, icon sets and security tokens, extracted from the application.
 * Scope: per-menu-item CanAccess tokens replace base-user menu invisibility; modules on a side strip with hover panels;
 * drag-and-drop ordering; favourites (star on the menu item) and recent items; a Home page; a menu-only palette;
 * the classic menu retained (opt-out per user) with Favourites and Recent in its title bar.
 * Personas are real role combinations from the application’s ACCESSAUDIT_, aggregated per role. Data values are mocked. */
(() => {
'use strict';
const T = window.TG, EV = T.evidence;

// ═════════════════════════ utilities ═════════════════════════
const $ = (s, r = document) => r.querySelector(s);
const $$ = (s, r = document) => [...r.querySelectorAll(s)];
const esc = s => String(s ?? '').replace(/[&<>"']/g, c => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));
const uid = p => p + Math.random().toString(36).slice(2, 8);
const hashInt = s => { let h = 2166136261; for (const ch of String(s)) { h ^= ch.charCodeAt(0); h = Math.imul(h, 16777619); } return h >>> 0; };
const pick = (arr, h) => arr[h % arr.length];
const pct = v => Math.round(v * 100) + '%';
T.icons['x:pin'] = ['0 0 24 24', '<path d="M16 9V4h1c.55 0 1-.45 1-1s-.45-1-1-1H7c-.55 0-1 .45-1 1s.45 1 1 1h1v5c0 1.66-1.34 3-3 3v2h5.97v7l1 1 1-1v-7H19v-2c-1.66 0-3-1.34-3-3z"/>'];
const FALLBACK_ICON = 'icons:radio-button-unchecked';
function ic(name, cls = '', style = '') {
  const n = !name ? FALLBACK_ICON : name.includes(':') ? name : 'icons:' + name;
  const d = T.icons[n] || T.icons[FALLBACK_ICON];
  return d ? `<svg class="i ${cls}" viewBox="${d[0]}" ${style ? `style="${esc(style)}"` : ''}>${d[1]}</svg>` : '';
}
const tip = t => t ? `data-tip="${esc(t)}"` : '';
const TOUCH = 'ontouchstart' in window;

// ═════════════════════════ menu model ═════════════════════════
// Module tokens the menu modules declare; a group may declare its own (Assets, Equipment, Fleet and Facilities share one menu module).
const MOD_TOKEN = ['AssetModuleToken', 'RotablesAndToolsModuleToken', 'StoresAndPurchasingModuleToken', 'PreventiveMaintenanceModuleToken', 'WorkOrderModuleToken',
  'UsersAndPersonnelModuleToken', 'DocumentsAndAttachmentsModuleToken', 'AdministrationModuleToken', 'TimesheetsModuleToken', 'AnalysisAndReportingModuleToken'];
const GROUP_TOKEN = { 0: { Equipment: 'EquipmentModuleToken', Fleet: 'FleetModuleToken', Facilities: 'FacilitiesModuleToken' } };
const TOKEN_TITLE = { AssetModuleToken: 'Assets', FleetModuleToken: 'Fleet', FacilitiesModuleToken: 'Facilities', EquipmentModuleToken: 'Equipment', RotablesAndToolsModuleToken: 'Rotables & Tools',
  StoresAndPurchasingModuleToken: 'Supply & Purchasing', PreventiveMaintenanceModuleToken: 'Preventive Maintenance', WorkOrderModuleToken: 'Work Orders', UsersAndPersonnelModuleToken: 'Users & Personnel',
  TimesheetsModuleToken: 'Timesheets', DocumentsAndAttachmentsModuleToken: 'Documents & Attachments', AnalysisAndReportingModuleToken: 'Analysis & Reporting', AdministrationModuleToken: 'Administration', OtherModuleToken: 'Other' };
const TILE_AREAS = ['1/1/3/3', '1/3/2/4', '1/4/2/5', '1/5/2/7', '2/3/4/5', '2/5/3/6', '2/6/3/7', '3/1/4/2', '3/2/4/3', '3/5/4/7'];
const TILE_ACTION_TITLES = [
  ['Locate Asset', 'Create Pre-Start Checklist'], ['Rotable Stocktake Entry', 'Locate Rotable'],
  ['New Purchase Order', 'Locate Purchase Order', 'Authorise PO Lines', 'Stocktake Entry'], ['New PM Routine', 'Locate PM Routine'],
  ['New Work Order', 'Locate Work Order'], ['New Person', 'Locate Person'], ['New Document', 'Locate Document'], [], ['New Timesheet', 'Shift Sign-In / Sign-Out'], [],
];
const ACTION_DEFS = {
  'Locate Asset': { mi: 'MiReAsset', kind: 'locate', entity: 'Asset', master: 'OpenVehicleMasterAction' },
  'Create Pre-Start Checklist': { mi: 'MiReAsset', kind: 'other' },
  'Rotable Stocktake Entry': { mi: 'MiRotableStocktake', kind: 'other' },
  'Locate Rotable': { mi: 'MiRotable', kind: 'locate', entity: 'Rotable', master: 'OpenRotableMasterAction' },
  'New Purchase Order': { mi: 'MiRePurchaseOrder', kind: 'new', entity: 'Purchase Order', master: 'OpenPurchaseOrderMasterAction' },
  'Locate Purchase Order': { mi: 'MiRePurchaseOrder', kind: 'locate', entity: 'Purchase Order', master: 'OpenPurchaseOrderMasterAction' },
  'Authorise PO Lines': { mi: 'MiPurchaseOrderLineAuthorisation', kind: 'open', target: 'MiPurchaseOrderLineAuthorisation' },
  'Stocktake Entry': { mi: 'MiStocktake', kind: 'other' },
  'New PM Routine': { mi: 'MiPmRoutine', kind: 'new', entity: 'PM Routine', master: 'OpenPmRoutineMasterAction' },
  'Locate PM Routine': { mi: 'MiPmRoutine', kind: 'locate', entity: 'PM Routine', master: 'OpenPmRoutineMasterAction' },
  'New Work Order': { mi: 'MiReWorkOrder', kind: 'new', entity: 'Work Order', master: 'OpenWorkOrderMasterAction' },
  'Locate Work Order': { mi: 'MiReWorkOrder', kind: 'locate', entity: 'Work Order', master: 'OpenWorkOrderMasterAction' },
  'New Person': { mi: 'MiPerson', kind: 'new', entity: 'Person', master: 'OpenPersonMasterAction' },
  'Locate Person': { mi: 'MiPerson', kind: 'locate', entity: 'Person', master: 'OpenPersonMasterAction' },
  'New Document': { mi: 'MiReDocument', kind: 'new', entity: 'Document', master: 'OpenDocumentMasterAction' },
  'Locate Document': { mi: 'MiReDocument', kind: 'locate', entity: 'Document', master: 'OpenDocumentMasterAction' },
  'New Timesheet': { mi: 'MiTimesheet', kind: 'other' },
  'Shift Sign-In / Sign-Out': { mi: 'MiTimesheet', kind: 'other' },
};
// Summaries that centres declare with `.withSummary(...)`, in declaration order, as in the application (the column, the summary's title and description).
// `self`: a count of all matching records; `kind`: n (the count), q (a quantity) or $ (money), with `avg` the mock value per record; `home`: marked for Home.
// A Home card shows the summaries marked for Home, or else the first three; a centre without summaries shows the number of matching records.
const SUMMARIES = {
  MiRePurchaseOrder: [
    { self: true, title: 'Count', desc: 'The total number of matching Purchase Orders.', kind: 'n' },
    { col: 'Cost Ordered (inc Freight)', title: 'Sum', desc: 'Cost Ordered (inc Freight) Total.', kind: '$', avg: 5600 },
    { col: 'Cost Received', title: 'Sum', desc: 'Cost Received Total.', kind: '$', avg: 4300 },
    { col: 'Invoice Cost', title: 'Sum', desc: 'Invoice Cost Total.', kind: '$', avg: 3900 },
    { col: 'Cost Ordered (ex Freight)', title: 'Sum', desc: 'Cost Ordered (ex Freight) Total.', kind: '$', avg: 5350 },
    { col: 'Freight Cost', title: 'Sum', desc: 'Freight Cost Total.', kind: '$', avg: 250 }],
  MiPurchaseOrderLineAuthorisation: [
    { col: 'Quantity Ordered', title: 'Sum', desc: 'Quantity Ordered Total.', kind: 'q', avg: 14 },
    { col: 'Cost Ordered', title: 'Sum', desc: 'Cost Ordered Total.', kind: '$', avg: 1850 }],
  MiPurchaseOrderLine: [
    { col: 'Purchase Order', title: 'Count', desc: 'The total number of matching Purchase Orders.', kind: 'q', avg: 0.4 },
    { self: true, title: 'Count', desc: 'The total number of matching Purchase Order Lines.', kind: 'n' },
    { col: 'Quantity Ordered', title: 'Sum', desc: 'Quantity Ordered Total.', kind: 'q', avg: 14 },
    { col: 'Cost Ordered', title: 'Sum', desc: 'Cost Ordered Total.', kind: '$', avg: 1850 }],
  MiReAsset: [
    { self: true, title: 'Count', desc: 'The total number of matching Assets.', kind: 'n' },
    { col: '# of Open WOs', title: 'Count', desc: 'The total number of open Work Orders.', kind: 'q', avg: 1.6 }],
  MiReReceipt: [
    { self: true, title: 'Count', desc: 'The total number of matching Receipts.', kind: 'n' },
    { col: 'Cost Received', title: 'Total Cost Received', desc: '', kind: '$', avg: 1400 }],
  MiWholeLifeCost: [
    { self: true, title: 'Count', desc: 'The total number of matching Whole Life Costs.', kind: 'n', home: true },
    { col: 'Accrued Reading', title: 'Sum', desc: 'Accrued Reading Total.', kind: 'q', avg: 3200 },
    { col: 'Total Cost', title: 'Sum', desc: 'Totals.', kind: '$', avg: 48000, home: true },
    { col: 'Purchase Price', title: 'Sum', desc: 'Purchase Price Total.', kind: '$', avg: 210000, home: true }],
  MiReWorkOrder: [{ self: true, title: 'Count', desc: 'The total number of matching Work Orders.', kind: 'n' }],
  MiInventory: [{ self: true, title: 'Count', desc: 'The total number of matching Inventory items.', kind: 'n' }],
};
const homeSummaries = mi => { const l = SUMMARIES[mi] || []; return l.some(x => x.home) ? l.filter(x => x.home) : l.slice(0, 3); };
// A summary's label: its column's title and its own title; a count of all records, or a title that already names the column, stands alone.
const sumLabel = x => x.self || x.title.includes(x.col) ? esc(x.title) : `${esc(x.col)} <i>${esc(x.title)}</i>`;
const MONEY = new Intl.NumberFormat('en-AU', { style: 'currency', currency: 'AUD' });
const sumValue = (mi, x, n) => {
  if (x.kind === 'n') return n.toLocaleString('en-AU');
  const v = n * x.avg * (0.8 + hashInt(mi + x.col) % 40 / 100);
  return x.kind === '$' ? MONEY.format(Math.round(v * 100) / 100) : Math.round(v).toLocaleString('en-AU');
};
// Menu items without a single centre behind them: Home shows no summaries for these.
const NOT_COUNTABLE = new Set(['MiSecurityMatrix', 'MiDomainExplorer', 'MiWorkBoardMain', 'MiRePlanningWorkOrder', 'MiSchedulingProfile', 'MiRosterCalendar', 'MiRePmRoutineCalendar', 'MiKnowledgeTree']);
const MODULES = [], ITEMS = new Map(), DUPLICATES = [], ACTIONS = [];
const MOBILE = new Set(T.mobile);
T.menu.forEach((m, idx) => {
  const mod = { idx, title: m.t, desc: m.d, bg: m.bg, cap: m.cap, img: m.img, entries: [], actions: [] };
  const add = (n, g) => {
    if (ITEMS.has(n.mi)) { DUPLICATES.push({ mi: n.mi, title: n.t, removedFrom: m.t + (g ? ' › ' + g : '') }); return false; }
    const modTok = (GROUP_TOKEN[idx] || {})[g] || MOD_TOKEN[idx];
    ITEMS.set(n.mi, { mi: n.mi, title: n.t, desc: n.d || n.t + ' Centre', mod: idx, group: g, token: n.mi + '_CanAccess_Token', modTok, mobile: MOBILE.has(n.mi) });
    return true;
  };
  m.c.forEach(n => {
    if (n.c) { const g = { type: 'group', key: n.t, title: n.t, desc: n.d, items: [] }; n.c.forEach(c => { if (add(c, n.t)) g.items.push(c.mi); }); if (g.items.length) mod.entries.push(g); }
    else if (add(n, '')) mod.entries.push({ type: 'item', mi: n.mi });
  });
  (m.actions || []).forEach((a, k) => {
    const title = TILE_ACTION_TITLES[idx][k]; if (!title) return;
    const color = ((a.st || '').match(/color:\s*([^;]+)/) || [])[1];
    const act = { id: 'a' + ACTIONS.length, title, icon: a.i, color, mod: idx, ...ACTION_DEFS[title] };
    ACTIONS.push(act); mod.actions.push(act);
  });
  MODULES.push(mod);
});
const ACTION = Object.fromEntries(ACTIONS.map(a => [a.id, a]));
const actionByTitle = t => ACTIONS.find(a => a.title === t);
const modOf = mi => MODULES[ITEMS.get(mi).mod];
const ALL_MI = [...ITEMS.keys()];
const pathOf = mi => { const i = ITEMS.get(mi); return modOf(mi).title + (i.group ? ' › ' + i.group : ''); };
Object.values(T.centres).forEach(c => { c.cols = c.cols.filter(col => !(col[2] === 0 && col[3] === 0) && !col[0].includes('[[')); });
const centreOf = mi => T.centres[mi] || { crit: [['Key', 'singleline-text', ''], ['Description', 'singleline-text', '']], cols: [['Key', 'String', 120, 0], ['Description', 'String', 0, 2]], front: [], top: [] };
const countable = mi => !!T.centres[mi] && !NOT_COUNTABLE.has(mi);

// ═════════════════════════ roles, personas, evidence ═════════════════════════
const ROLES = ['TECHNICIAN', 'SUPERVISOR', 'SITE MANAGER', 'PURCHASING OFFICER', 'MAINTENANCE MANAGER', 'WAREHOUSE PERSONNEL', 'FINANCE', 'ADMIN'];
const roleReach = (r, m) => EV.roles[r]?.reach[m] || 0;
const roleAny = (r, m) => EV.roles[r]?.any[m] || 0;
const overallReach = m => EV.overall[m] || 0;
const reachFor = (roles, m) => Math.max(0, ...roles.map(r => roleReach(r, m)));
const USERS = [
  { id: 'sue', name: 'Sue', full: 'Sue Marsden', roles: ['PURCHASING OFFICER', 'SUPERVISOR'], color: '#ef6c00', n: 31 },
  { id: 'tom', name: 'Tom', full: 'Tom Norris', roles: ['TECHNICIAN'], color: '#2e7d32', n: 54 },
  { id: 'mia', name: 'Mia', full: 'Mia Chen', roles: ['PURCHASING OFFICER', 'SITE MANAGER'], color: '#00838f', n: 9 },
  { id: 'raj', name: 'Raj', full: 'Raj Patel', roles: ['MAINTENANCE MANAGER', 'PURCHASING OFFICER', 'SUPERVISOR'], color: '#283593', n: 6 },
  { id: 'wil', name: 'Will', full: 'Will Turner', roles: ['PURCHASING OFFICER', 'SUPERVISOR', 'WAREHOUSE PERSONNEL'], color: '#6d4c41', n: 5 },
  { id: 'fay', name: 'Fay', full: 'Fay Wilson', roles: ['FINANCE', 'PURCHASING OFFICER'], color: '#c62828', n: 6 },
  { id: 'ada', name: 'Ada', full: 'Ada Ross', roles: ['ADMIN'], color: '#6a1b9a', n: 13 },
];
function seedGrants() {
  // Stands in for the migration (visible for the role’s base user ∧ the role’s current CanRead): any recorded use by ≥10% of the role’s holders, plus the core; ADMIN everything.
  const g = {};
  ROLES.forEach(r => {
    if (r === 'ADMIN') { g[r] = ALL_MI.slice(); return; }
    const s = new Set(ALL_MI.filter(m => roleAny(r, m) >= 0.10));
    (EV.seed[r] || []).forEach(([, l]) => l.forEach(m => s.add(m)));
    EV.core.forEach(m => { if (roleAny(r, m) > 0.05) s.add(m); });
    g[r] = [...s].filter(m => ITEMS.has(m));
  });
  return g;
}
const SEED_CONFIGS = [
  { id: 'cfg1', mi: 'MiReWorkOrder', title: 'Open repairs — North', owner: 'sue', vals: { 'Type': 'REPAIR', 'Status': 'E,B,RF', 'Asset’s Workshop': 'NORTH' } },
  { id: 'cfg2', mi: 'MiReWorkOrder', title: 'Waiting for parts', owner: 'raj', vals: { 'Status': 'B' } },
  { id: 'cfg3', mi: 'MiReInventorySearch', title: 'Low stock — main store', owner: 'wil', vals: { 'Store': 'MAIN' } },
  { id: 'cfg4', mi: 'MiRePurchaseOrder', title: 'Open orders — my site', owner: 'mia', vals: { 'Status': 'E' } },
  { id: 'cfg5', mi: 'MiTimesheet', title: 'My timesheets this fortnight', owner: 'tom', vals: { 'Person': 'NORRISR' } },
  { id: 'cfg6', mi: 'MiReWorkOrder', title: 'Team — begun today', owner: 'ada', vals: { 'Status': 'B' }, base: true },
];
const SEED_LAST = { 'sue|desktop|MiReWorkOrder': 'cfg1', 'mia|desktop|MiRePurchaseOrder': 'cfg4', 'tom|mobile|MiTimesheet': 'cfg5', 'tom|desktop|MiTimesheet': 'cfg5', 'wil|desktop|MiReInventorySearch': 'cfg3', 'raj|desktop|MiReWorkOrder': 'cfg2' };

// ═════════════════════════ state ═════════════════════════
const KEY = 'tgNavDemo.iter1.v1';
let S;
const fresh = () => ({ user: 'sue', device: 'desktop', nav: {}, grants: seedGrants(), tok: {}, configs: SEED_CONFIGS.map(c => ({ ...c })), prefs: {}, recent: {}, panel: {}, lastCfg: { ...SEED_LAST }, centres: {}, classic: {}, mxOpen: { WorkOrderModuleToken: true }, mxTpl: [], stripIcons: 'tile', seen: false });
function load() { try { S = JSON.parse(localStorage.getItem(KEY)) || fresh(); } catch { S = fresh(); } S.stripIcons ||= 'tile'; }
const save = () => localStorage.setItem(KEY, JSON.stringify(S));
load();
const me = () => USERS.find(u => u.id === S.user) || USERS[0];
const userById = id => USERS.find(u => u.id === id) || USERS[0];
const isNew = () => (S.nav[S.user] || 'new') === 'new';
const roleHas = (r, m) => (S.grants[r] || []).includes(m);
const hasAccess = (m, u = me()) => u.roles.some(r => roleHas(r, m));
const onDevice = m => S.device === 'desktop' || ITEMS.get(m)?.mobile;
const itemVisible = m => ITEMS.has(m) && hasAccess(m) && onDevice(m);
const cfgById = id => S.configs.find(c => c.id === id);
const dk = () => S.user + '|' + S.device;
// Preferences kept per user on the server (shared across devices): strip order, panel order, collapsed groups, favourites.
function P(u = S.user) {
  if (!S.prefs[u]) {
    const usr = userById(u);
    const top5 = ALL_MI.filter(m => hasAccess(m, usr)).map(m => [m, reachFor(usr.roles, m)]).filter(x => x[1] > 0).sort((a, b) => b[1] - a[1]).slice(0, 5).map(x => x[0]);
    S.prefs[u] = { strip: [], entries: {}, gitems: {}, collapsed: {}, fav: top5, favSeeded: true };
  }
  return S.prefs[u];
}
const recents = () => (S.recent[dk()] ||= []);                      // per device (local storage in the real thing)
const panelState = () => (S.panel[dk()] ||= { open: S.device === 'desktop', view: null });
const lastCfgKey = m => dk() + '|' + m;
const isFav = m => P().fav.includes(m);

// ── ordering: saved order first, then anything new (e.g. newly granted) in default order; revoked items drop out
function ordered(list, ids, idf = x => x) {
  if (!ids || !ids.length) return list;
  const pos = new Map(ids.map((id, k) => [id, k]));
  return [...list.filter(x => pos.has(idf(x))).sort((a, b) => pos.get(idf(a)) - pos.get(idf(b))), ...list.filter(x => !pos.has(idf(x)))];
}
const entId = e => e.type === 'group' ? 'g:' + e.key : 'i:' + e.mi;
function visibleEntries(mod, withOrder = true) {
  const p = P();
  const ents = mod.entries.map(e => e.type === 'group' ? { ...e, items: withOrder ? ordered(e.items.filter(itemVisible), p.gitems[mod.idx + '|' + e.key]) : e.items.filter(itemVisible) } : e)
    .filter(e => e.type === 'group' ? e.items.length : itemVisible(e.mi));
  return withOrder ? ordered(ents, p.entries[mod.idx], entId) : ents;
}
const visibleModules = () => ordered(MODULES.filter(m => visibleEntries(m, false).length), P().strip, m => String(m.idx));
const countVisible = mod => visibleEntries(mod, false).reduce((n, e) => n + (e.type === 'group' ? e.items.length : 1), 0);

// ═════════════════════════ mock data ═════════════════════════
const V = {
  person: [['SMITHJ', 'John Smith'], ['NORRISR', 'Ryan Norris'], ['PATELA', 'Anil Patel'], ['WILSONK', 'Kate Wilson'], ['TATEH', 'Henry Tate'], ['CHENL', 'Lily Chen'], ['BROWNM', 'Mark Brown'], ['MASONP', 'Paul Mason']],
  workshop: [['NORTH', 'NORTH'], ['SOUTH', 'SOUTH'], ['EAST', 'EAST'], ['WEST', 'WEST'], ['CENTRAL', 'CENTRAL']],
  assetType: [['CMH', 'Crane & Material Handling'], ['TRANSPORT', 'Transport'], ['LV', 'Light Vehicle'], ['BLDG', 'Building'], ['TOOL', 'Tool']],
  asset: [['GR-101', 'Grab, 2024'], ['GR-102', 'Grab, 2019'], ['FL-201', 'Forklift, 16 t'], ['RS-301', 'Reach stacker'], ['SC-401', 'Straddle carrier'], ['MHC-501', 'Mobile harbour crane'], ['GT-601', 'Gantry tractor'], ['TT-701', 'Terminal tractor'], ['LV-801', 'Utility vehicle']],
  woStatus: [['E', 'Entered'], ['B', 'Begun'], ['RF', 'Ready to Finish'], ['S', 'Scheduled'], ['F', 'Finished']],
  priority: [['1', 'Urgent'], ['2', 'High'], ['3', 'Medium — Schedule within the normal planning window'], ['4', 'Low']],
  woType: [['REPAIR', 'Repair'], ['INSPECTION', 'Inspection'], ['SCHEDULED', 'Scheduled'], ['TYRE', 'Tyre'], ['MOD', 'Modification']],
  store: [['MAIN', 'Main Store'], ['NTH', 'North Store'], ['STH', 'South Store']],
  supplier: [['HYDRA', 'Hydraulic Solutions Ltd'], ['TYRES', 'Tyre Supply Co'], ['CRANE', 'Crane Parts Ltd'], ['PPC', 'Port Parts Co'], ['HEQ', 'Handling Equipment Ltd']],
  part: [['HOSE-25-1M', 'Hydraulic hose 25mm x 1m'], ['FLT-OIL-07', 'Oil filter'], ['PIN-GRP-40', 'Grapple pin 40mm'], ['TYR-1800', 'Tyre 18.00-25'], ['BRK-PAD-12', 'Brake pad set']],
  location: [['STEV', 'Stevedoring'], ['B8', 'Berth 8'], ['CT', 'Container Terminal'], ['WB2', 'Workshop Bay 2']],
  costCentre: [['108', 'Maintenance'], ['210', 'Stevedoring'], ['330', 'Marine Services']],
  maint: [['In Repair', 'Indicates that there is a work order in which the repair is in progress'], ['In Service', 'In service'], ['Unrestricted', 'Unrestricted use']],
  unit: [['cycles', 'Cycles'], ['hours', 'Hours'], ['km', 'Kilometres']],
  desc: ['Service GR-101 on berth 8', 'Replace hydraulic hose, clean grapple', 'Pre-ship inspection', 'Bulk grab service', 'Brakes not releasing', 'Grapple leak — replaced grapple hose', 'Soft start fault on transformer', '500HR SERVICE', 'Damaged tyres — replaced', 'Fire extinguisher holder broken', 'Hoses damaged and leaking', 'Missing grapple pin lock bolt', 'Active fault codes on dash', 'Remediation for an item from Work Order'],
};
const STATUS_BG = { E: '', B: '#b9f6ca', RF: '#e1bee7', S: '#fff59d', F: '#cfd8dc', 'In Repair': '#b9f6ca', 'Unrestricted': '#b3e5fc', 'In Service': '' };
function vocabFor(title) {
  const t = title.toLowerCase();
  if (/person|technician|originator|manager|approved by|buyer|issuer|planner|engineer|authoriser|referred|leader|user|craft|employee|scheduler|coordinator|requested by|raised by/.test(t)) return V.person;
  if (/workshop/.test(t)) return V.workshop;
  if (/maintenance status/.test(t)) return V.maint;
  if (/asset type|asset class/.test(t)) return V.assetType;
  if (/status/.test(t)) return V.woStatus;
  if (/priority|severity|urgency|criticality/.test(t)) return V.priority;
  if (/type|category/.test(t)) return V.woType;
  if (/warehouse|store|bin/.test(t)) return V.store;
  if (/supplier|manufacturer|insurer|provider/.test(t)) return V.supplier;
  if (/part|inventory|consumable/.test(t)) return V.part;
  if (/location|berth/.test(t)) return V.location;
  if (/cost centre|gl|account/.test(t)) return V.costCentre;
  if (/unit|uom/.test(t)) return V.unit;
  if (/asset|vehicle|equipment|rotable|building|tool|component/.test(t)) return V.asset;
  return null;
}
const colKind = type => type === 'String' ? 'str' : type === 'Boolean' ? 'bool' : type === 'Money' ? 'money' : type === 'BigDecimal' ? 'dec' : (type === 'Integer' || type === 'Long') ? 'int' : type === 'Date::DATE' ? 'date' : (type || '').startsWith('Date') ? 'dt' : 'ent';
const fmtDate = (h, withTime) => { const d = new Date(2026, 10, 30 - (h % 60), 7 + (h % 10), (h % 4) * 15); const p = n => String(n).padStart(2, '0'); return `${p(d.getDate())}/${p(d.getMonth() + 1)}/${d.getFullYear()}${withTime ? ` ${p(d.getHours())}:${p(d.getMinutes())}` : ''}`; };
const fmtMoney = h => '$' + ((h % 900000) / 100).toLocaleString('en-AU', { minimumFractionDigits: 2, maximumFractionDigits: 2 });
function mockValue(title, kind, h) {
  const t = title.toLowerCase();
  if (kind === 'bool') return { txt: h % 3 === 0 ? '✓' : '', cls: 'c' };
  if (kind === 'money') return { txt: fmtMoney(h), cls: 'num' };
  if (kind === 'dec') return { txt: /hours|reading/.test(t) ? ((h % 2000) / 100).toFixed(2) : ((h % 100000) / 100).toFixed(2), cls: 'num' };
  if (kind === 'int') return { txt: String(h % (/progress|%/.test(t) ? 101 : 40)), cls: 'num' };
  if (kind === 'dt') return { txt: fmtDate(h, true) };
  if (kind === 'date') return { txt: fmtDate(h, false) };
  if (/^work order$|parent wo|^wo$|work order no/.test(t)) return { txt: String(23300 + (h % 190)) };
  if (/purchase order|^po$|po no/.test(t)) return { txt: String(10400 + (h % 400)) };
  if (/description|details|note|comment|reason/.test(t)) return { txt: pick(V.desc, h) };
  const voc = vocabFor(title);
  if (voc) { const v = pick(voc, h); const bg = /status/.test(t) ? STATUS_BG[v[0]] : ''; return { txt: kind === 'ent' ? v[0] : v[1], bg, d: v[1] }; }
  if (/no\b|number|code|key|id\b/.test(t)) return { txt: title.replace(/[^A-Z]/g, '').slice(0, 3) + '-' + (100 + h % 900) };
  return { txt: kind === 'ent' ? title.replace(/[^A-Za-z]/g, '').slice(0, 4).toUpperCase() + (h % 90 + 10) : pick(V.desc, h) };
}
function keyFor(mi, title, i, h) {
  const t = (ITEMS.get(mi)?.title || '').toLowerCase() + ' ' + title.toLowerCase();
  if (/work order|my work|planning|wo /.test(t)) return String(23482 - i * 2 - (h % 2));
  if (/purchase order|po /.test(t)) return String(10822 - i * 3);
  if (/asset|vehicle|equipment|building/.test(t)) return pick(V.asset, h)[0];
  if (/person|technician|planner|user/.test(t)) return pick(V.person, h)[0];
  if (/rotable/.test(t)) return 'R-' + (4000 + h % 900);
  if (/inventory|part/.test(t)) return pick(V.part, h)[0];
  if (/supplier/.test(t)) return pick(V.supplier, h)[0];
  return mockValue(title, 'str', h).txt;
}
const totalFor = (mi, vals) => { const filtered = Object.values(vals || {}).some(v => v && v !== true); return filtered ? 6 + hashInt(mi + JSON.stringify(vals)) % 60 : 40 + hashInt(mi) % 880; };
function centreRows(mi, cfg, vals, page) {
  const c = centreOf(mi);
  const total = totalFor(mi, vals);
  const per = S.device === 'mobile' ? 15 : 30, pages = Math.max(1, Math.ceil(total / per));
  const p = Math.min(page || 1, pages), n = Math.min(per, total - (p - 1) * per);
  const rows = Array.from({ length: n }, (_, k) => {
    const i = (p - 1) * per + k, h = hashInt(mi + '|' + (cfg || '') + '|' + i + JSON.stringify(vals || {}));
    const desc = pick(V.desc, h >>> 3);
    return { i, key: keyFor(mi, c.cols[0]?.[0] || '', i, h), desc, cells: c.cols.map((col, ci) => ci === 0 ? null : (/description/i.test(col[0]) ? { txt: desc } : mockValue(col[0], colKind(col[1]), hashInt(h + ':' + ci)))) };
  });
  return { rows, total, page: p, pages };
}

// ═════════════════════════ toasts, tooltip, dialogs, pop-ups ═════════════════════════
function toast(msg, o = {}) {
  const el = document.createElement('div');
  el.className = 'toast' + (o.err ? ' err' : '');
  el.innerHTML = `<div class="msg ${o.more ? 'short' : ''}">${esc(msg)}</div>${o.more ? '<span class="more">MORE</span>' : ''}`;
  if (o.more) el.querySelector('.more').onclick = () => { const m = el.querySelector('.msg'); m.classList.remove('short'); m.textContent = msg + ' ' + o.more; el.querySelector('.more').remove(); clearTimeout(el._t); el._t = setTimeout(() => el.remove(), 10000); };
  $('#toasts').appendChild(el);
  el._t = setTimeout(() => el.remove(), o.err ? 7000 : 4200);
}
const denied = m => { const it = ITEMS.get(m); toast(`Permission denied: ${it.title}.`, { err: true, more: `None of your roles (${me().roles.join(', ')}) is granted ${it.token}. An administrator grants it in the Security Matrix under ${TOKEN_TITLE[it.modTok]}.` }); };
const tipEl = $('#tip');
document.addEventListener('mouseover', e => {
  const el = e.target.closest('[data-tip]');
  if (!el || dragging) { tipEl.classList.remove('show'); return; }
  tipEl.textContent = el.dataset.tip;
  const r = el.getBoundingClientRect();
  tipEl.classList.add('show');
  const tw = tipEl.offsetWidth, th = tipEl.offsetHeight;
  let x = r.left + r.width / 2 - tw / 2, y = r.bottom + 8;
  if (el.closest('#strip')) { x = r.right + 10; y = r.top + r.height / 2 - th / 2; }
  if (y + th > innerHeight - 4) y = r.top - th - 8;
  tipEl.style.left = Math.max(4, Math.min(x, innerWidth - tw - 4)) + 'px';
  tipEl.style.top = y + 'px';
});
document.addEventListener('mousedown', () => tipEl.classList.remove('show'));
const dialogs = [];
function openDialog(html, o = {}) {
  const back = document.createElement('div'); back.className = 'dlg-back';
  const d = document.createElement('div'); d.className = 'dlg ' + (o.cls || ''); d.style.width = o.w || ''; d.style.height = o.h || '';
  d.innerHTML = html;
  const id = uid('d'); d.dataset.dlg = id;
  $('#overlay').append(back, d);
  if (o.modalClose !== false) back.addEventListener('click', () => closeDialog(id));
  dialogs.push({ id, el: d, back, ...o });
  setTimeout(() => d.querySelector('[autofocus]')?.focus(), 30);
  return d;
}
function closeDialog(id, force) {
  const k = id ? dialogs.findIndex(x => x.id === id) : dialogs.length - 1; if (k < 0) return;
  const dl = dialogs[k];
  if (!force && dl.canClose && !dl.canClose()) return;
  dl.el.remove(); dl.back.remove(); dialogs.splice(k, 1);
}
const smallDialog = (title, body, buttons, o = {}) => openDialog(`
  <div class="dlg-h"><div class="ttl">${esc(title)}</div><button class="ib" data-a="dlgClose" ${tip('Close, Alt+X')}>${ic('icons:close', 's20')}</button></div>
  <div class="dlg-c">${body}</div>
  <div class="dlg-f">${buttons}</div>`, { cls: 'sdlg', ...o });
let popFor = null;
function openPop(anchor, html, kind) {
  const pop = $('#pop');
  if (popFor === kind && pop.classList.contains('show')) { closePop(); return; }
  popFor = kind; pop.innerHTML = html; pop.classList.add('show');
  const ar = anchor.getBoundingClientRect(), app = $('#app').getBoundingClientRect();
  const w = pop.firstElementChild.offsetWidth;
  pop.style.top = (ar.bottom - app.top + 4) + 'px';
  pop.style.left = Math.max(8, Math.min(ar.right - app.left - w, app.width - w - 8)) + 'px';
}
function closePop() { popFor = null; $('#pop').classList.remove('show'); }

// ═════════════════════════ routing & opening ═════════════════════════
function parseHash() {
  const h = location.hash.replace(/^#\/?/, ''); const [path, qs] = h.split('?');
  return { parts: path.split('/').filter(Boolean).map(decodeURIComponent), q: Object.fromEntries(new URLSearchParams(qs || '')) };
}
const go = h => { if (location.hash === h) render(); else location.hash = h; };
const curMi = () => { const { parts } = parseHash(); return parts[0] === 'c' && ITEMS.has(parts[1]) ? parts[1] : parts[0] === 'matrix' ? 'MiSecurityMatrix' : null; };
const curModIdx = () => { const m = curMi(); if (m) return ITEMS.get(m).mod; const { parts } = parseHash(); return parts[0] === 'm' ? +parts[1] : null; };
// The configuration a centre opens with: the one in the URL, else the last loaded one on this device (TG’s “preferred”), else the default.
const effCfg = (m, q) => ('cfg' in q) ? (q.cfg || null) : (S.lastCfg[lastCfgKey(m)] || null);
function openItem(m, ctx = {}) {
  if (!ITEMS.has(m)) return;
  if (!hasAccess(m)) { denied(m); return; }
  S.recent[dk()] = [m, ...recents().filter(x => x !== m)].slice(0, 10);
  const ps = panelState(); if (isNew() && ps.view && ps.view.startsWith('mod:')) ps.view = 'mod:' + ITEMS.get(m).mod;
  save(); closeDrawer(); hideHover(); closePop();
  if (m === 'MiSecurityMatrix') { go('#/matrix'); return; }
  go(`#/c/${encodeURIComponent(m)}${'cfg' in ctx ? '?cfg=' + (ctx.cfg || '') : ''}`);
}
function runAction(id) {
  const a = ACTION[id]; if (!a) return;
  hideHover(); closePop(); closeDrawer();
  if (!hasAccess(a.mi)) { denied(a.mi); return; }
  if (a.kind === 'new') openMaster({ masterKey: a.master, entity: a.entity, isNew: true, mi: a.mi });
  else if (a.kind === 'locate') locator(a);
  else if (a.kind === 'open') openItem(a.target);
  else toast(`${a.title}: opens the same dialog as today’s tile action.`);
}
function locator(a) {
  smallDialog(`Locate ${a.entity}`, `<div class="ed"><label>${esc(a.entity)}</label><input id="locIn" autofocus placeholder="Type a key…"><span class="suf">${ic('icons:search', 's18')}</span></div>`,
    `<button class="pb flat" data-a="dlgClose">Cancel</button><button class="pb" data-a="locOpen" data-id="${a.id}">Open</button>`);
}

// ═════════════════════════ title bar ═════════════════════════
function viewTitle() {
  const { parts } = parseHash();
  const m = curMi();
  if (m) return `<span class="ctx">${esc(modOf(m).title)} ›</span>${esc(ITEMS.get(m).title)}`;
  if (parts[0] === 'm' && MODULES[+parts[1]]) return esc(MODULES[+parts[1]].title);
  return { about: 'About this prototype', evidence: 'Usage evidence' }[parts[0]] || (isNew() ? 'Home' : 'TG');
}
function renderBar() {
  const { parts } = parseHash();
  const onTiles = !isNew() && (!parts[0] || parts[0] === 'home');
  const search = `<button id="gotoBtn" data-a="palette" ${tip(isNew() ? 'Search the menu, Ctrl+K or F3' : 'Application-wide menu search (tap or hit F3 to invoke)')}>${ic('icons:search', 's20')}<span>Search menu…</span><kbd>${isNew() ? 'Ctrl K' : 'F3'}</kbd></button>`;
  const user = `<button class="user-chip" data-a="userMenu" ${tip(me().full + ' — ' + me().roles.join(', '))}>${esc(me().name)}${ic('icons:arrow-drop-down', 's18')}</button>`;
  const help = `<button class="ib bar-extra" data-a="about" ${tip('Help — about this prototype')}>${ic('icons:help-outline', 's20')}</button>`;
  if (isNew()) {
    $('#bar').innerHTML = `${S.device === 'mobile' ? `<button class="ib" data-a="drawer" ${tip('Navigation')}>${ic('icons:menu')}</button>` : `<button class="ib" data-a="panelToggle" ${tip('Show or hide the menu panel (tap or hit F2)')}>${ic('icons:menu')}</button>`}
      <div class="view-title">${viewTitle()}</div><div class="env">LOCAL DEV</div><div class="spacer"></div>${search}${user}${help}`;
    return;
  }
  // classic: TG main menu / module view title bar, plus Favourites and Recent on the right
  const favRec = `<button class="ib new-feature" data-a="favPop" ${tip('Favourites')}>${ic('icons:star-border', 's20')}</button><button class="ib new-feature" data-a="recentPop" ${tip('Recent')}>${ic('icons:history', 's20')}</button>`;
  $('#bar').innerHTML = onTiles
    ? `<span style="width:12px"></span><div class="view-title">TG</div><div class="env">LOCAL DEV</div><div class="spacer"></div>${search}${favRec}${user}${help}`
    : `<button class="ib" data-a="cdToggle" ${tip('Module menu (tap or hit F2 to invoke)')}>${ic('icons:menu')}</button><div class="view-title">${viewTitle()}</div><div class="env">LOCAL DEV</div><div class="spacer"></div>
       ${search}${favRec}<button class="ib" data-a="home" ${tip('Main menu (tap or hit F10 to invoke)')}>${ic('icons:apps', 's20')}</button>${user}`;
}
function userMenuHtml() {
  const u = me();
  return `<div class="ddown" style="width:300px">
    <div class="um-h"><span class="av" style="background:${u.color}">${esc(u.name.slice(0, 2).toUpperCase())}</span><div class="grow"><div>${esc(u.full)}</div><div class="row wrap" style="gap:4px;margin-top:4px">${u.roles.map(r => `<span class="chip role">${esc(r)}</span>`).join('')}</div></div></div>
    <div class="dr" data-a="toggleNav"><span class="grow">New navigation</span><span class="sw ${isNew() ? 'on' : ''}"></span></div>
    <div class="um-note">${isNew() ? 'Switch back to the classic menu at any time.' : 'Modules on a side strip, hover panels, ordering, Home.'} Remembered for you on all devices.</div>
    ${isNew() ? `<div class="dr" data-a="resetStrip">${ic('icons:refresh', 's18')}<span class="grow">Reset strip order</span></div>` : ''}
    <div class="dr" data-a="logout">${ic('tg-icons:logout', 's18')}<span class="grow">Logout</span></div></div>`;
}
function listPopHtml(kind) {
  const fav = kind === 'fav';
  const list = (fav ? P().fav : recents()).filter(itemVisible);
  return `<div class="ddown"><div class="dh">${fav ? 'Favourites' : 'Recent · this device'}</div>
    ${list.map(m => `<div class="dr" data-a="open" data-mi="${m}"><span class="dot" style="background:${modOf(m).cap}"></span><div class="grow"><div>${esc(ITEMS.get(m).title)}</div><div class="d">${esc(pathOf(m))}</div></div>
      ${fav ? `<button class="star on" data-a="fav" data-mi="${m}" ${tip('Remove from favourites')}>${ic('icons:star', 's18')}</button>` : ''}</div>`).join('')
      || `<div class="dempty">${fav ? 'Star a menu item in the module menu to keep it here.' : 'Menu items you open on this device appear here.'}</div>`}</div>`;
}

// ═════════════════════════ new navigation: strip, panel, hover ═════════════════════════
// Strip icons: the module illustration, or a single-colour glyph from the solution diagram (plain, or white on a tile in the module colour).
// The assets module’s glyph: a cube by default; the prototype also offers an asset tag and the diagram’s building and truck.
const glyphUrl = m => `glyphs/m${m.idx}${m.idx === 0 ? '-' + (S.assetGlyph || 'cube') : ''}.svg`;
const stripTile = m => S.stripIcons === 'glyph' ? `<span class="s-gl" style="--g:url(${glyphUrl(m)})"></span>`
  : S.stripIcons === 'tile' ? `<span class="s-tile" style="background:${m.cap}"><span class="s-gl" style="--g:url(${glyphUrl(m)})"></span></span>` : modTile(m);
// The module’s small icon beside its tile actions on Home, in the same style as the strip.
const modBadge = m => S.stripIcons === 'illustration' ? `<span class="mt" style="background:${m.bg}" ${tip(m.title)}><img src="${m.img}" alt=""></span>`
  : `<span class="mt ${S.stripIcons === 'tile' ? 'tile' : 'gl'}" style="${S.stripIcons === 'tile' ? 'background:' + m.cap : ''}" ${tip(m.title)}><span class="s-gl" style="--g:url(${glyphUrl(m)})"></span></span>`;
// The module’s icon beside a menu item in the palette, in the same style as the strip.
const palModIcon = m => S.stripIcons === 'illustration' ? `<span class="ico" style="background:${m.bg}"><img src="${m.img}" alt=""></span>`
  : `<span class="ico ${S.stripIcons === 'tile' ? '' : 'gl'}" style="${S.stripIcons === 'tile' ? 'background:' + m.cap : ''}"><span class="s-gl" style="--g:url(${glyphUrl(m)})"></span></span>`;
const stripCls = () => S.stripIcons === 'glyph' ? 'g' : S.stripIcons === 'tile' ? 't' : '';
const modTile = (m, cls = '') => `<span class="s-ws ${cls}" style="background:${m.bg}"><img src="${m.img}" alt=""></span>`;
function stripHtml(mobile) {
  const ps = panelState(), cur = curModIdx(), { parts } = parseHash();
  const home = !parts[0] || parts[0] === 'home';
  const on = v => ps.open && ps.view === v ? 'on' : '';
  const mods = visibleModules().map(m => `<div class="s-btn mod ${stripCls()} ${on('mod:' + m.idx)} ${cur === m.idx ? 'cur' : ''}" role="button" data-a="sv" data-v="mod:${m.idx}" data-hv="mod:${m.idx}" data-dnd="strip" data-id="${m.idx}" ${mobile ? '' : 'draggable="true"'} ${mobile ? tip(m.title) : ''}>${stripTile(m)}</div>`).join('');
  return `<div class="s-btn ${home ? 'cur' : ''}" role="button" data-a="home" ${tip('Home')}>${ic('icons:home')}</div>
    <div class="s-btn ${on('fav')}" role="button" data-a="sv" data-v="fav" data-hv="fav">${ic(ps.view === 'fav' && ps.open ? 'icons:star' : 'icons:star-border')}</div>
    <div class="s-btn ${on('recent')}" role="button" data-a="sv" data-v="recent" data-hv="recent">${ic('icons:history')}</div>
    <div class="sep"></div>
    <div class="s-mods" data-dnd-box="strip">${mods}</div>
    <div class="grow"></div>`;
}
// Mobile: the drawer holds the same strip as the desktop, on its left: Home, Favourites and Recent stay put, modules scroll vertically.
function mobileStripHtml(view) {
  const cur = curModIdx();
  const btn = (v, inner, t) => `<div class="s-btn ${view === v ? 'on' : ''}" role="button" data-a="sv" data-v="${v}" ${tip(t)}>${inner}</div>`;
  const mods = visibleModules().map(m => `<div class="s-btn mod ${stripCls()} ${view === 'mod:' + m.idx ? 'on' : ''} ${cur === m.idx ? 'cur' : ''}" role="button" data-a="sv" data-v="mod:${m.idx}" data-dnd="strip" data-id="${m.idx}" draggable="true" ${tip(m.title)}>${stripTile(m)}</div>`).join('');
  return `<div class="m-strip">
    <div class="m-fixed"><div class="s-btn" role="button" data-a="home" ${tip('Home')}>${ic('icons:home')}</div>
      ${btn('fav', ic(view === 'fav' ? 'icons:star' : 'icons:star-border'), 'Favourites')}
      ${btn('recent', ic('icons:history'), 'Recent')}</div>
    <div class="sep"></div>
    <div class="m-scroll"><div class="m-mods" data-dnd-box="strip">${mods}</div></div></div>`;
}
function renderStrip() { $('#strip').innerHTML = isNew() && S.device === 'desktop' ? stripHtml(false) : ''; }
function itemRow(m, scope, opts = {}) {
  const i = ITEMS.get(m), fav = isFav(m), active = curMi() === m;
  const id = scope && scope.startsWith('ent:') ? 'i:' + m : m; // top-level entries share one order with groups (see entId)
  const drag = scope ? `data-dnd="${esc(scope)}" data-id="${esc(id)}" ${TOUCH ? 'draggable="true"' : ''}` : '';
  return `<div class="p-item ${active ? 'on' : ''} ${opts.path ? 'path' : ''}" data-a="open" data-mi="${m}" ${drag} ${tip(i.desc + (opts.path ? ' · ' + pathOf(m) : ''))}>
    ${scope ? `<span class="anchor" data-a="noop" ${TOUCH ? '' : 'draggable="true"'}>${ic('tg-icons:dragVertical', 's16')}</span>` : ''}
    ${opts.path ? `<span class="dot" style="background:${modOf(m).cap}"></span>` : ''}<span class="lbl">${opts.path ? `<span class="t">${esc(i.title)}</span><span class="sub">${esc(pathOf(m))}</span>` : esc(i.title)}</span>
    <button class="star ${fav ? 'on' : ''}" data-a="fav" data-mi="${m}" ${tip(fav ? 'Remove from favourites' : 'Add to favourites')}>${ic(fav ? 'icons:star' : 'icons:star-border', 's18')}</button></div>`;
}
const reorderHint = () => TOUCH || S.device === 'mobile' ? 'Long-press to reorder' : 'Drag to reorder';
function panelHtml(view, mode) {
  const hover = mode === 'hover';
  const ctl = hover ? `<button class="ib sm hd-btn" data-a="sv" data-v="${view}" ${tip('Keep open')}>${ic('x:pin', 's18')}</button>`
    : mode === 'drawer' ? '' : `<button class="ib sm hd-btn" data-a="panelClose" ${tip('Hide panel')}>${ic('icons:chevron-left', 's20')}</button>`;
  if (view === 'fav' || view === 'recent') {
    const fav = view === 'fav';
    const list = (fav ? P().fav : recents()).filter(itemVisible);
    return `<div class="p-head plain"><div class="t">${fav ? 'Favourites' : 'Recent'}</div>${ctl}</div>
      <div class="p-body"><div class="p-entries" ${fav ? 'data-dnd-box="fav"' : ''}>${list.map(m => itemRow(m, fav ? 'fav' : null, { path: true })).join('')}</div>
        ${list.length ? '' : `<div class="p-empty">${fav ? 'Star a menu item (☆ on its right) to keep it here.' : 'Menu items you open on this device appear here.'}</div>`}
        ${fav && P().favSeeded && list.length ? `<div class="p-empty" style="margin-top:8px">${ic('icons:lightbulb-outline', 's16', 'display:inline;vertical-align:-3px;color:#f9a825')} Seeded from your access history — remove or add freely.</div>` : ''}</div>
      <div class="p-foot">${fav ? `<span class="grow">${list.length} favourite${list.length === 1 ? '' : 's'} · all devices</span>${list.length > 1 ? `<span>${reorderHint()}</span>` : ''}` : 'Last 10 · this device only'}</div>`;
  }
  const idx = +view.slice(4), m = MODULES[idx];
  if (!m) return '';
  const ents = visibleEntries(m), col = P().collapsed;
  const acts = m.actions.filter(a => hasAccess(a.mi) && onDevice(a.mi));
  const body = ents.map(e => {
    if (e.type === 'item') return itemRow(e.mi, 'ent:' + idx);
    const k = idx + '|' + e.key, closed = col[k];
    return `<div class="p-grp" data-dnd="ent:${idx}" data-id="g:${esc(e.key)}" ${TOUCH ? 'draggable="true"' : ''}>
      <div class="p-sec ${closed ? 'collapsed' : ''}" data-a="gcollapse" data-k="${esc(k)}"><span class="anchor" data-a="noop" ${TOUCH ? '' : 'draggable="true"'}>${ic('tg-icons:dragVertical', 's16')}</span>${ic('icons:expand-more', 's16')}<span class="gt">${esc(e.title)}</span><span class="n">${e.items.length}</span></div>
      ${closed ? '' : `<div class="p-gitems" data-dnd-box="gi:${esc(k)}">${e.items.map(x => itemRow(x, 'gi:' + k)).join('')}</div>`}</div>`;
  }).join('');
  return `<div class="p-head" style="background:${m.bg}"><img src="${m.img}" alt=""><div class="shade"></div>
      <div class="t">${esc(m.title)}</div>
      ${acts.length ? `<div class="p-acts">${acts.map(a => `<button class="ib" data-a="action" data-id="${a.id}" ${tip(a.title)}>${ic(a.icon, 's20')}</button>`).join('')}</div>` : ''}${ctl}</div>
    <div class="p-body"><div class="p-entries" data-dnd-box="ent:${idx}">${body}</div></div>
    <div class="p-foot"><span class="grow">${countVisible(m)} items for your roles</span>${P().entries[idx] || Object.keys(P().gitems).some(k => k.startsWith(idx + '|')) ? `<a data-a="resetOrder" data-idx="${idx}">Reset order</a>` : `<span>${reorderHint()}</span>`}</div>`;
}
function renderPanel() {
  const p = $('#panel');
  p.className = ['drawer-open', 'instant'].filter(c => p.classList.contains(c)).join(' ');
  if (!isNew()) { renderClassicDrawer(); return; }
  const ps = panelState();
  if (S.device === 'mobile') {
    let v = ps.view || (curModIdx() != null ? 'mod:' + curModIdx() : 'fav');
    if (v.startsWith('mod:') && !visibleModules().some(m => 'mod:' + m.idx === v)) v = 'fav';
    const prev = p.querySelector('.m-scroll')?.scrollTop;
    p.innerHTML = `${mobileStripHtml(v)}<div class="m-pane">${panelHtml(v, 'drawer')}</div>`;
    const on = p.querySelector('.m-mods .s-btn.on') || p.querySelector('.m-mods .s-btn.cur'), sc = p.querySelector('.m-scroll');
    // Keep the strip where it was; scroll only to bring a selected module that is out of view to the middle.
    if (prev != null) sc.scrollTop = prev;
    if (on && (on.offsetTop < sc.scrollTop || on.offsetTop + on.offsetHeight > sc.scrollTop + sc.clientHeight)) sc.scrollTop = Math.max(0, on.offsetTop - (sc.clientHeight - on.offsetHeight) / 2);
    const fade = () => { sc.classList.toggle('more', sc.scrollTop + sc.clientHeight < sc.scrollHeight - 2); sc.classList.toggle('less', sc.scrollTop > 2); };
    fade(); sc.addEventListener('scroll', fade);
    return;
  }
  if (!ps.view) ps.view = curModIdx() != null ? 'mod:' + curModIdx() : 'fav';
  if (ps.view.startsWith('mod:') && !visibleModules().some(m => 'mod:' + m.idx === ps.view)) ps.view = 'fav';
  p.classList.toggle('closed', !ps.open);
  p.innerHTML = ps.open ? panelHtml(ps.view, 'pinned') : '';
}
let hoverView = null, hoverTimer = null, closeTimer = null, dragging = false;
function showHover(v) {
  const ps = panelState();
  if (ps.open && ps.view === v) { hideHover(); return; }
  hoverView = v; renderHover();
}
function hideHover() { clearTimeout(hoverTimer); clearTimeout(closeTimer); hoverView = null; renderHover(); }
function renderHover() {
  const h = $('#hover');
  $$('#strip .s-btn.hv').forEach(b => b.classList.remove('hv'));
  if (!hoverView || !isNew() || S.device !== 'desktop') { h.classList.remove('show'); h.innerHTML = ''; return; }
  h.innerHTML = panelHtml(hoverView, 'hover');
  h.classList.add('show');
  $(`#strip [data-hv="${hoverView}"]`)?.classList.add('hv');
}
const scheduleClose = () => { clearTimeout(closeTimer); closeTimer = setTimeout(() => { if (!dragging) hideHover(); }, 280); };
// Hover never follows a tap or click on the same widget: after one, that widget’s hover is off until the pointer leaves it.
// Touch input does not hover at all (browsers emulate mouseover on tap); a tap only opens or closes the pinned panel.
let hoverMuted = null, lastTouch = 0;
document.addEventListener('pointerdown', e => { if (e.pointerType !== 'mouse') lastTouch = Date.now(); }, true);
$('#strip').addEventListener('mouseover', e => {
  const b = e.target.closest('[data-hv]'); if (!b || dragging) return;
  if (Date.now() - lastTouch < 1000) return;
  clearTimeout(closeTimer);
  const v = b.dataset.hv; if (hoverView === v || hoverMuted === v) return;
  clearTimeout(hoverTimer); hoverTimer = setTimeout(() => showHover(v), hoverView ? 60 : 180);
});
$('#strip').addEventListener('mouseout', e => {
  const b = e.target.closest('[data-hv]'); if (!b || b.contains(e.relatedTarget)) return;
  if (e.relatedTarget?.closest?.(`#strip [data-hv="${b.dataset.hv}"]`)) return; // the same widget, re-rendered under the pointer
  if (hoverMuted === b.dataset.hv) hoverMuted = null;
  clearTimeout(hoverTimer); scheduleClose();
});
$('#hover').addEventListener('mouseenter', () => clearTimeout(closeTimer));
$('#hover').addEventListener('mouseleave', () => { if (!dragging) scheduleClose(); });
const closeDrawer = () => { $('#panel').classList.remove('drawer-open'); $('#scrim').classList.remove('show'); };

// ═════════════════════════ classic menu (TG today, filtered by CanAccess) ═════════════════════════
const cdOpen = {}; // the classic drawer keeps no group state across modules, as today
function renderClassicDrawer() {
  const p = $('#panel'); const idx = curModIdx();
  if (idx == null) { p.classList.add('closed'); p.innerHTML = ''; return; }
  const m = MODULES[idx], cs = (S.classic[dk()] ||= { open: S.device === 'desktop' });
  p.classList.add('classic');
  if (S.device === 'desktop') p.classList.toggle('closed', !cs.open);
  const cur = curMi();
  const row = (x, top) => `<div class="cd-item ${top ? 'top' : ''} ${cur === x ? 'on' : ''}" data-a="open" data-mi="${x}" ${tip(ITEMS.get(x).desc)}><span class="grow">${esc(ITEMS.get(x).title)}</span>
    <button class="star ${isFav(x) ? 'on' : ''}" data-a="fav" data-mi="${x}" ${tip(isFav(x) ? 'Remove from favourites' : 'Add to favourites')}>${ic(isFav(x) ? 'icons:star' : 'icons:star-border', 's18')}</button></div>`;
  p.innerHTML = `<div class="cd-head">${esc(m.title)}</div><div class="p-body">${visibleEntries(m, false).map(e => {
    if (e.type === 'item') return row(e.mi, true);
    const k = idx + '|' + e.key, open = cdOpen[k] || e.items.includes(cur);
    return `<div class="cd-grp" data-a="cdGroup" data-k="${esc(k)}">${ic('icons:view-list', 's20', 'color:var(--ink-2)')}<span class="grow">${esc(e.title)}</span>${ic(open ? 'icons:expand-less' : 'icons:expand-more', 's20', 'color:var(--ink-2)')}</div>${open ? e.items.map(x => row(x)).join('') : ''}`;
  }).join('')}</div>`;
}

// ═════════════════════════ pages ═════════════════════════
const greeting = () => { const hr = new Date().getHours(); return hr < 12 ? 'Good morning' : hr < 18 ? 'Good afternoon' : 'Good evening'; };
function liItem(m, extra = '') {
  return `<div class="li" data-a="open" data-mi="${m}"><span class="dot" style="background:${modOf(m).cap}"></span>
    <div class="grow"><div class="t">${esc(ITEMS.get(m).title)}</div><div class="d">${esc(pathOf(m))}</div></div>${extra}</div>`;
}
const starBtn = m => `<button class="star ${isFav(m) ? 'on' : ''}" data-a="fav" data-mi="${m}" ${tip(isFav(m) ? 'Remove from favourites' : 'Add to favourites')}>${ic(isFav(m) ? 'icons:star' : 'icons:star-border', 's18')}</button>`;
// ── summaries for favourites: the centre's count and the summaries shown, with its last loaded configuration on this device, a few at a time after the page renders
// (no data page is retrieved, and the centre's last run is left as it is)
const countCache = {}; let countRun = 0;
const countKey = m => dk() + '|' + m + '|' + (S.lastCfg[lastCfgKey(m)] || '');
function countHtml(m) {
  if (!countable(m)) return `<div class="cnt na" ${tip('Not backed by a single centre, so there are no summaries.')}>—</div><div class="cfg">no summaries for this view</div>`;
  const cfg = S.lastCfg[lastCfgKey(m)], c = cfg && cfgById(cfg), r = countCache[countKey(m)];
  const cfgT = c ? esc(c.title) : 'default configuration';
  if (!r) return `<div class="cnt"><span class="spin"></span></div><div class="cfg">running · ${cfgT}</div>`;
  const cfgLine = `<div class="cfg" ${tip('Run ' + r.at + ' with the configuration last loaded on this device')}>${cfgT}</div>`;
  const sums = homeSummaries(m);
  if (!sums.length) return `<div class="cnt">${r.n.toLocaleString('en-AU')}</div><div class="slab">${r.n === 1 ? 'record' : 'records'}</div>${cfgLine}`;
  const [first, ...rest] = sums, v1 = sumValue(m, first, r.n);
  return `<div class="cnt ${v1.length > 9 ? 'long' : ''}" ${first.desc ? tip(first.desc) : ''}>${v1}</div><div class="slab">${sumLabel(first)}</div>
    ${rest.map(x => `<div class="srow" ${x.desc ? tip(x.desc) : ''}><span class="sl">${sumLabel(x)}</span><span class="sv">${sumValue(m, x, r.n)}</span></div>`).join('')}${cfgLine}`;
}
function startCounts() {
  const run = ++countRun;
  const queue = P().fav.filter(itemVisible).filter(countable).filter(m => !countCache[countKey(m)]);
  let active = 0;
  const next = () => {
    if (run !== countRun || !isNew() || !['', 'home'].includes(parseHash().parts[0] || '')) return; // cancelled when leaving Home
    while (active < 2 && queue.length) {
      const m = queue.shift(); active++;
      const k = countKey(m);
      setTimeout(() => {
        if (run !== countRun) return;
        const cfg = S.lastCfg[lastCfgKey(m)] || null;
        const vals = S.centres[ckey(m, cfg)]?.vals || { ...defaultCrit(m), ...(cfg ? cfgById(cfg)?.vals : {}) };
        const d = new Date(); countCache[k] = { n: totalFor(m, vals), at: d.toTimeString().slice(0, 5) };
        const el = $(`.fcard[data-mi="${m}"] .cntw`); if (el) el.innerHTML = countHtml(m);
        active--; next();
      }, 450 + hashInt(k + run) % 1100);
    }
  };
  next();
}
function pageHome() {
  const u = me();
  const favs = P().fav.filter(itemVisible), recs = recents().filter(itemVisible).slice(0, 8);
  const mods = visibleModules().map(m => ({ m, acts: m.actions.filter(a => hasAccess(a.mi) && onDevice(a.mi)) })).filter(x => x.acts.length);
  // Home illustration (configured per application; here, the Equipment / Fleet & Facilities one): none, a banner behind the greeting, or the page background.
  const hb = S.homeBg || 'full', art = MODULES[0];
  const hello = `<h1>${greeting()}, ${esc(u.name)}</h1>
      <div class="row wrap" style="margin-top:8px;gap:6px">${u.roles.map(r => `<span class="chip role mine">${esc(r)}</span>`).join('')}<span class="muted small">· ${S.device} profile</span></div>`;
  // banner: a band behind the greeting; full: the same illustration and colour, with the colour extended to the whole page (see renderMain)
  return `<div class="page home-${hb}">
    ${hb !== 'none' ? `<div class="home-hero ${hb === 'full' ? 'flat' : ''}" style="${hb === 'banner' ? 'background:' + art.bg : ''}"><img src="${art.img}" alt="">${hb === 'banner' ? '<div class="shade"></div>' : ''}<div class="txt">${hello}</div></div>`
      : `<div class="row" style="margin-bottom:8px"><div class="grow">${hello}</div></div>`}
    <h2 class="row">Favourites<span class="grow"></span>${favs.some(countable) ? `<button class="ib sm" data-a="recount" ${tip('Run the summaries again')}>${ic('icons:refresh', 's18')}</button>` : ''}</h2>
    ${favs.length ? `<div class="fgrid">${favs.map(m => `<div class="paper fcard" data-a="open" data-mi="${m}"><div class="band" style="background:${modOf(m).cap}"></div>
        <div class="row" style="gap:4px"><span class="mod grow">${esc(pathOf(m))}</span>${starBtn(m)}</div>
        <div class="t">${esc(ITEMS.get(m).title)}</div><div class="cntw">${countHtml(m)}</div></div>`).join('')}</div>
      <p class="muted small" style="margin:8px 2px 0">Each favourite’s centre runs with the configuration last loaded on this device, for its summaries only, two at a time after the page appears; this stops when you leave Home.</p>`
      : `<div class="note blue">Star menu items in the panel (☆ on the right of each item) to keep them here.</div>`}
    <div class="two" style="margin-top:4px">
      <div><h2>Recent <span class="muted small" style="font-weight:400">· this device</span></h2><div class="list">${recs.length ? recs.map(m => liItem(m, starBtn(m))).join('') : '<div class="li static muted">Menu items you open on this device appear here.</div>'}</div></div>
      <div><h2>Actions</h2><div class="list">${mods.map(({ m, acts }) => `<div class="acts-mod">${modBadge(m)}
        <div class="qa grow">${acts.map(a => `<button data-a="action" data-id="${a.id}">${ic(a.icon, 's18')}${esc(a.title)}</button>`).join('')}</div></div>`).join('') || '<div class="li static muted">No actions for your roles.</div>'}</div></div>
    </div></div>`;
}
// Modules with no menu items for the person stay as read-only tiles, as today: greyed out, and neither the tile nor its actions respond.
function pageTiles() {
  return `<div class="page" style="max-width:1500px;padding-top:12px"><div class="tiles">${MODULES.map(m => { const on = countVisible(m) > 0;
    return `<div class="tile paper ${on ? '' : 'ro'}" ${on ? `data-a="nav" data-h="#/m/${m.idx}"` : ''} style="background:${m.bg};grid-area:${TILE_AREAS[m.idx]}" ${tip(on ? m.desc : 'No menu items for your roles.')}>
      <div class="acts">${m.actions.filter(a => hasAccess(a.mi)).map(a => `<button class="ib" ${on ? `data-a="action" data-id="${a.id}"` : ''} ${tip(a.title)} style="color:${a.color || '#fff'}">${ic(a.icon, 's20')}</button>`).join('')}</div>
      <div class="img"><img src="${m.img}" alt=""></div><div class="cap" style="background:${m.cap}"><span class="grow">${esc(m.title)}</span>${ic('av:play-arrow', 's20')}</div></div>`; }).join('')}</div></div>`;
}
const pageModuleClassic = idx => `<div class="page"><div class="muted" style="padding:40px 8px;text-align:center">${MODULES[idx] ? 'Select an item from the module menu.' : 'Unknown module.'}</div></div>`;

// ── Entity Centre replica
const ckey = (m, cfg) => `${S.user}|${m}|${cfg || ''}`;
function defaultCrit(m, preset) {
  const v = {};
  centreOf(m).crit.forEach(([t, , mode]) => { if (mode === 'bool') { v[t + '|Y'] = true; v[t + '|N'] = !/^active\?$/i.test(t); } });
  return { ...v, ...preset };
}
function centreState(m, cfg) {
  const k = ckey(m, cfg);
  if (!S.centres[k]) { const c = cfg && cfgById(cfg); const base = defaultCrit(m, c?.vals || {}); S.centres[k] = { vals: { ...base }, saved: { ...base }, view: 'crit', page: 1, wasRun: false, sel: [] }; }
  return S.centres[k];
}
const ccfg = () => { const { parts, q } = parseHash(); return effCfg(parts[1], q); };
const dirtyOf = st => JSON.stringify(st.vals) !== JSON.stringify(st.saved);
function critEditor(title, kind, mode, st) {
  const v = st.vals;
  const suffix = kind === 'entity' ? ic('icons:search', 's18') : (kind === 'datetime-picker' || kind === 'date-picker') ? ic('icons:today', 's18') : '';
  const inp = (k, t) => `<div class="ed ${(v[k] ?? '') !== (st.saved[k] ?? '') ? 'dirty' : ''}"><label>${esc(t)} ${ic('icons:content-copy', 'mini')}</label><input data-c="crit" data-k="${esc(k)}" value="${esc(v[k] ?? '')}" autocomplete="off"><span class="suf">${suffix}</span></div>`;
  let fld;
  if (mode === 'bool') fld = `<label class="cb"><input type="checkbox" data-c="critb" data-k="${esc(title + '|Y')}" ${v[title + '|Y'] ? 'checked' : ''}>${esc(title)} (Yes)</label><label class="cb"><input type="checkbox" data-c="critb" data-k="${esc(title + '|N')}" ${v[title + '|N'] ? 'checked' : ''}>${esc(title)} (No)</label>`;
  else if (mode === 'range') fld = inp(title + '|from', title + ' (From)') + inp(title + '|to', title + ' (To)');
  else fld = inp(title, title);
  return `<div class="cr"><div class="fld">${fld}</div><button class="ib xs mn" ${tip('Mnemonics: Missing, Not' + (mode === 'range' ? ', Previous / Current / Next' : ''))}>${ic('icons:more-horiz', 's18')}</button></div>`;
}
function pageCentre(m, q) {
  const i = ITEMS.get(m);
  if (!i) return `<div class="page"><div class="note">Unknown menu item.</div></div>`;
  if (!hasAccess(m)) return `<div class="page"><div class="note">You do not have access to ${esc(i.title)} (<code>${esc(i.token)}</code>).</div></div>`;
  const cfgId = effCfg(m, q);
  if ((S.lastCfg[lastCfgKey(m)] || null) !== cfgId) { S.lastCfg[lastCfgKey(m)] = cfgId; save(); } // loading makes it preferred, as in TG
  const c = centreOf(m), st = centreState(m, cfgId), cfg = cfgId && cfgById(cfgId);
  const dirty = dirtyOf(st);
  const front = c.front.map(([d, icn]) => `<button class="ib" data-a="centreAct" data-mi="${m}" data-t="${esc(d)}" ${tip(d)}>${ic(icn)}</button>`).join('');
  const cfgTools = `
    <button class="ib" data-a="share" ${tip('Share centre configuration')}>${ic('tg-icons:share')}</button>
    <button class="ib" data-a="cfgNew" data-mi="${m}" ${tip('New configuration')}>${ic('tg-document-related-icons:file-outline')}</button>
    <button class="ib" data-a="cfgLoad" data-mi="${m}" ${tip('Load configuration…')}>${ic('icons:folder-open')}</button>
    <button class="ib" data-a="saveAs" data-mi="${m}" ${tip('Duplicate configuration')}>${ic('icons:content-copy')}</button>
    <button class="ib" data-a="centreAct" data-t="Edit title and description" ${tip('Edit title and description…')}>${ic('tg-document-related-icons:square-edit-outline')}</button>
    <button class="ib" data-a="centreAct" data-t="Delete configuration" ${tip('Delete configuration')}>${ic('tg-document-related-icons:delete-outline')}</button>
    <button class="ib" data-a="centreAct" data-t="Customise columns and criteria" ${tip('Customise')}>${ic('icons:settings')}</button>
    <button class="ib" data-a="about" ${tip('Help')}>${ic('icons:help-outline')}</button>`;
  const R = st.wasRun ? centreRows(m, cfgId, st.vals, st.page) : null;
  const cols = c.cols.slice(0, S.device === 'mobile' ? 4 : 22);
  const width = col => col[2] > 0 ? col[2] : col[3] > 0 ? 90 + col[3] * 60 : 110;
  const egi = R ? `<table class="egi"><thead><tr><th class="fix"><input type="checkbox" data-c="selAll"></th><th class="fix2"></th>
      ${cols.map((col, ci) => { const k = colKind(col[1]); return `<th class="${['money', 'dec', 'int'].includes(k) ? 'num' : ''}" style="min-width:${width(col)}px;max-width:${Math.max(width(col), 140)}px" ${tip(col[0])}>${esc(col[0])}${ci === 0 ? ' <span class="muted">▾</span>' : ''}</th>`; }).join('')}</tr></thead>
      <tbody>${R.rows.map((r, ri) => `<tr><td class="fix"><input type="checkbox" data-c="sel" data-i="${r.i}" ${st.sel.includes(r.i) ? 'checked' : ''}></td>
        <td class="fix2"><button class="pencil" data-a="openRow" data-mi="${m}" data-ri="${ri}" ${tip('Edit ' + i.title)}>${ic('editor:mode-edit', 's16')}</button></td>
        ${cols.map((col, ci) => { if (ci === 0) return `<td class="key" data-a="openRow" data-mi="${m}" data-ri="${ri}">${esc(r.key)}</td>`; const v = r.cells[ci] || { txt: '' }; return `<td class="${v.cls || ''} ${v.bg ? 'cell-col' : ''}" ${v.d && v.d !== v.txt ? tip(v.d) : ''}>${v.bg ? `<span style="background:${v.bg}">${esc(v.txt)}</span>` : esc(v.txt)}</td>`; }).join('')}</tr>`).join('')}</tbody></table>` : '';
  return `<div class="centre ${st.view === 'res' && st.wasRun ? 'showRes' : ''}">
    <div class="centre-views">
      <section class="cview crit">
        <div class="ctool"><div class="grp">${front}</div><div class="grow"></div>${cfg ? `<span class="cfgname" ${tip('Loaded configuration — opens next time on this device')}>${esc(cfg.title)}</span>` : ''}<div class="grp">${cfgTools}</div></div>
        <div class="crit-scroll"><div class="crit-grid">${c.crit.map(([t, k, mode]) => critEditor(t, k, mode, st)).join('') || '<p class="muted">This view has no selection criteria.</p>'}</div>
          ${cfg?.base ? `<p class="muted small" style="margin-top:18px">Inherited from base user configuration.</p>` : ''}</div>
        <div class="cbottom">
          <button class="pb" data-a="critSave" data-mi="${m}" ${tip('Save, Ctrl+S')} ${dirty || !cfgId ? '' : 'disabled'}>Save</button>
          <button class="pb" data-a="critDiscard" data-mi="${m}" ${tip('Discard, Ctrl+R')} ${dirty ? '' : 'disabled'}>Discard</button>
          <div class="grow"></div>
          <button class="pb" data-a="critView" data-mi="${m}" ${tip('View, Ctrl+E')} ${st.wasRun ? '' : 'disabled'}>View</button>
          <button class="pb" data-a="critRun" data-mi="${m}" ${tip('Execute entity centre and show result, F5')}>Run</button>
        </div>
      </section>
      <section class="cview res">
        <div class="res-tool">${front}${c.top.filter(([d]) => !c.front.some(f => f[0] === d)).map(([d, icn]) => `<button class="ib" data-a="centreAct" data-mi="${m}" data-t="${esc(d)}" ${tip(d)}>${ic(icn)}</button>`).join('')}
          <div class="grow"></div>
          <div class="viewsel">${ic('icons:view-module', 's20')}Grid${ic('icons:arrow-drop-down', 's20')}</div>
          <button class="ib" data-a="critView" data-mi="${m}" ${tip('Show selection criteria, Ctrl+E')}>${ic('icons:filter-list')}</button>
          <div class="pager">
            <button class="ib" data-a="page" data-mi="${m}" data-p="1" ${R && R.page > 1 ? '' : 'disabled'} ${tip('First page')}>${ic('icons:first-page')}</button>
            <button class="ib" data-a="page" data-mi="${m}" data-p="${R ? R.page - 1 : 1}" ${R && R.page > 1 ? '' : 'disabled'} ${tip('Previous page')}>${ic('icons:arrow-back')}</button>
            <span style="padding:0 6px">${R ? `${R.page} / ${R.pages}` : ''}</span>
            <button class="ib" data-a="page" data-mi="${m}" data-p="${R ? R.page + 1 : 1}" ${R && R.page < R.pages ? '' : 'disabled'} ${tip('Next page')}>${ic('icons:arrow-forward')}</button>
            <button class="ib" data-a="page" data-mi="${m}" data-p="${R ? R.pages : 1}" ${R && R.page < R.pages ? '' : 'disabled'} ${tip('Last page')}>${ic('icons:last-page')}</button>
            <button class="ib" data-a="critRun" data-mi="${m}" ${tip('Refresh')}>${ic('icons:refresh')}</button>
          </div>
        </div>
        <div class="egi-wrap">${egi}</div>
        <div class="egi-foot">${R ? `${R.total}${st.sel.length ? ` · ${st.sel.length} selected` : ''}` : ''}</div>
      </section>
    </div></div>`;
}

// ── masters (unchanged; replicated for context)
function editorHtml(f, values, ro) {
  if (!f) return '<div></div>';
  const [title, kind] = f; const val = values[title] ?? '';
  if (kind === 'boolean') return `<label class="cb" style="border-bottom:0"><input type="checkbox" data-c="mfld" data-k="${esc(title)}" ${val ? 'checked' : ''}>${esc(title)}</label>`;
  if (kind === 'rich-text' || kind === 'multiline-text') return `<div class="ed" style="grid-column:1/-1"><label>${esc(title)}</label>${kind === 'rich-text' ? `<div class="rt-tb"><span>B</span><span><i>I</i></span><span><s>S</s></span><span>A</span>${ic('editor:format-list-bulleted', 's18')}</div>` : ''}<textarea data-c="mfld" data-k="${esc(title)}">${esc(val)}</textarea></div>`;
  const suffix = kind === 'entity' ? ic('icons:search', 's18') : /date|time/.test(kind) ? ic('icons:today', 's18') : '';
  const isEnt = kind === 'entity' && typeof val === 'object';
  return `<div class="ed ${ro ? 'ro' : ''}"><label>${esc(title)} ${ic('icons:content-copy', 'mini')}</label>
    <input data-c="mfld" data-k="${esc(title)}" value="${esc(isEnt ? '' : val)}" ${ro ? 'readonly' : ''} style="${isEnt ? 'color:transparent' : ''}${/decimal|money|integer/.test(kind) ? ';text-align:right;padding-right:4px' : ''}">
    ${isEnt ? `<div class="ent"><b style="font-weight:500">${esc(val.k)}</b>${val.d ? ` <i>– ${esc(val.d)}</i>` : ''}</div>` : ''}<span class="suf">${suffix}</span></div>`;
}
function masterValues(fields, ctx) {
  const v = {}; const h0 = hashInt(ctx.key || 'new');
  fields.forEach((f, k) => {
    if (!f) return; const [title, kind] = f; const h = hashInt(h0 + ':' + k);
    if (ctx.isNew) { v[title] = kind === 'entity' && /originator|raised/i.test(title) ? { k: me().name.toUpperCase(), d: me().full } : ''; return; }
    if (ctx.entity && title.toLowerCase() === ctx.entity.toLowerCase()) { v[title] = ctx.key; return; }
    if (/^description$/i.test(title)) { v[title] = ctx.desc || pick(V.desc, h); return; }
    const kk = kind === 'entity' ? 'ent' : kind === 'boolean' ? 'bool' : kind === 'money' ? 'money' : kind === 'decimal' ? 'dec' : kind === 'integer' ? 'int' : /datetime/.test(kind) ? 'dt' : /date/.test(kind) ? 'date' : 'str';
    const mv = mockValue(title, kk, h);
    v[title] = kk === 'ent' ? (h % 5 === 0 ? '' : { k: mv.txt, d: mv.d && mv.d !== mv.txt ? mv.d : '' }) : kk === 'bool' ? h % 3 === 0 : (h % 6 === 0 && kk !== 'str' ? '' : mv.txt);
  });
  return v;
}
function itemForMenu(title) {
  const t = title.toLowerCase().replace(/s$/, '');
  for (const i of ITEMS.values()) { const it = i.title.toLowerCase().replace(/s$/, ''); if (it === t || it.endsWith(' ' + t)) return i.mi; }
  return null;
}
function openMaster(ctx) {
  const mk = ctx.masterKey || T.centreMaster[ctx.mi];
  const md = mk && T.masters[mk];
  const entity = ctx.entity || (md ? mk.replace(/^Open|MasterAction$/g, '').replace(/([a-z])([A-Z])/g, '$1 $2') : ITEMS.get(ctx.mi)?.title || 'Entity');
  const state = { ctx: { ...ctx, entity }, menuIdx: 0, dirty: false, menuOpen: S.device !== 'mobile', max: false, collapsed: false, closedSecs: {} };
  const fieldsOf = () => md?.main ? md.main.flatMap(s => s.rows.flat())
    : centreOf(state.ctx.mi).cols.map(c => [c[0], { str: 'singleline-text', ent: 'entity', bool: 'boolean', money: 'money', dec: 'decimal', int: 'integer', dt: 'datetime-picker', date: 'date-picker' }[colKind(c[1])]]);
  state.values = masterValues(fieldsOf(), state.ctx);
  const titleFor = () => `${esc(entity)} <span class="bar"></span><span class="ent">${state.ctx.isNew ? 'new' : esc(state.ctx.key) + (state.ctx.desc ? ': ' + esc(state.ctx.desc) : '')}</span>`;
  const mainHtml = () => {
    if (!md?.main) return `<div class="m-flow">${fieldsOf().map((f, k) => editorHtml(f, state.values, k === 0 && !state.ctx.isNew)).join('')}</div>`;
    return md.main.map((s, si) => {
      const flow = s.rows.every(r => r.length === 1) && s.rows.length > 3;
      const body = flow ? `<div class="m-flow">${s.rows.map(r => editorHtml(r[0], state.values)).join('')}</div>`
        : s.rows.map(r => `<div class="m-row" style="grid-template-columns:repeat(${Math.max(r.length, 1)},minmax(0,1fr))">${r.map(f => editorHtml(f, state.values, f && f[0] === state.ctx.entity && !state.ctx.isNew)).join('')}</div>`).join('');
      if (!s.s) return body;
      const closed = state.closedSecs[si];
      return `<div class="m-sec ${closed ? 'closed' : ''}" data-m="mSec" data-si="${si}">${ic('icons:arrow-drop-down', 's20')}${esc(s.s)}</div>${closed ? '' : `<div class="m-rows">${body}</div>`}`;
    }).join('');
  };
  const embeddedHtml = item => {
    const target = itemForMenu(item[0]);
    const cols = (target ? centreOf(target).cols : [['Key', 'String', 120, 0], ['Description', 'String', 0, 2], ['Status', 'fielden.X', 90, 0], ['Date', 'Date::', 130, 0]]).slice(0, 7);
    const n = state.ctx.isNew ? 0 : hashInt(state.ctx.key + item[0]) % 9;
    return `<p class="emb-note">${esc(item[2] || item[0])} — embedded centre, narrowed to ${esc(entity)} ${esc(state.ctx.key || '')}. Access via its compound-master <code>…_MenuItem_CanAccess_Token</code> (unchanged).</p>
      <div class="row" style="color:var(--ink-2);margin-bottom:4px">${ic('icons:add-circle-outline')}${ic('editor:mode-edit')}<div class="grow"></div><span class="small">${n ? '1 / 1' : ''}</span></div>
      <div class="egi-wrap" style="overflow:auto"><table class="egi"><thead><tr><th class="fix"><input type="checkbox"></th>${cols.map(c => `<th style="min-width:${c[2] || 110}px">${esc(c[0])}</th>`).join('')}</tr></thead>
      <tbody>${Array.from({ length: n }, (_, r) => `<tr><td class="fix"><input type="checkbox"></td>${cols.map((c, ci) => { const v = mockValue(c[0], colKind(c[1]), hashInt(item[0] + r + ':' + ci)); return `<td class="${v.cls || ''} ${v.bg ? 'cell-col' : ''}">${v.bg ? `<span style="background:${v.bg}">${esc(v.txt)}</span>` : esc(v.txt)}</td>`; }).join('')}</tr>`).join('') || `<tr><td colspan="${cols.length + 1}" class="muted" style="height:40px">No data.</td></tr>`}</tbody></table></div>`;
  };
  const d = openDialog('', { w: md ? '1100px' : '820px', h: md ? '720px' : 'auto', cls: md ? '' : 'simple-dlg', modalClose: false, canClose: () => { if (state.dirty) { toast('Please save or cancel changes.', { more: 'The master has unsaved changes.' }); return false; } return true; } });
  const id = d.dataset.dlg;
  const paint = () => {
    const menu = md?.menu || [];
    const it = menu[state.menuIdx];
    const isMain = !it || /^main$/i.test(it[0]);
    const nav = state.ctx.rows ? `<div class="nav"><button class="ib" data-m="first" ${state.ctx.index > 0 ? '' : 'disabled'}>${ic('icons:first-page', 's20')}</button><button class="ib" data-m="prev" ${state.ctx.index > 0 ? '' : 'disabled'}>${ic('icons:arrow-back', 's20')}</button>
      <span>${state.ctx.index + 1} / ${state.ctx.rows.length}</span><button class="ib" data-m="next" ${state.ctx.index < state.ctx.rows.length - 1 ? '' : 'disabled'}>${ic('icons:arrow-forward', 's20')}</button><button class="ib" data-m="last" ${state.ctx.index < state.ctx.rows.length - 1 ? '' : 'disabled'}>${ic('icons:last-page', 's20')}</button></div>` : '';
    d.className = `dlg ${md ? '' : 'simple-dlg'} ${state.max ? 'max' : ''} ${state.collapsed ? 'collapsed' : ''}`;
    d.innerHTML = `<div class="dlg-h">${menu.length ? `<button class="ib" data-m="menu" ${tip('Show / hide menu')}>${ic('icons:menu', 's20')}</button>` : ''}<div class="ttl">${titleFor()}</div>${nav}
        <button class="ib" data-m="share" ${tip('Get a link')}>${ic('tg-icons:share', 's20')}</button>
        <button class="ib" data-m="collapse" ${tip('Collapse / restore, Alt+C')}>${ic('icons:expand-less', 's20')}</button>
        <button class="ib" data-m="max" ${tip('Maximise / restore, Alt+M')}>${ic('icons:fullscreen', 's20')}</button>
        <button class="ib" data-m="close" ${tip('Close, Alt+X')}>${ic('icons:close', 's20')}</button></div>
      <div class="dlg-b">${menu.length ? `<div class="dlg-menu ${state.menuOpen ? '' : 'closed'}">${menu.map((x, k) => `<div class="mi ${k === state.menuIdx ? 'on' : ''}" data-m="mi" data-k="${k}" ${tip(x[2] || x[0])}>${ic(x[1], 's20')}<span>${esc(x[0])}</span></div>`).join('')}</div>` : ''}
        <div class="dlg-c">${isMain ? mainHtml() : embeddedHtml(it)}</div></div>
      ${isMain ? `<div class="dlg-f"><button class="pb" data-m="cancel">Cancel ${ic('icons:arrow-drop-down', 's20')}</button><button class="pb" data-m="save" ${state.dirty || state.ctx.isNew ? '' : 'disabled'}>Save ${ic('icons:arrow-drop-down', 's20')}</button></div>` : ''}`;
  };
  paint();
  d.addEventListener('click', e => {
    const b = e.target.closest('[data-m]'); if (!b || b.disabled) return;
    const a = b.dataset.m;
    if (a === 'close') closeDialog(id);
    else if (a === 'menu') { state.menuOpen = !state.menuOpen; paint(); }
    else if (a === 'max') { state.max = !state.max; paint(); }
    else if (a === 'collapse') { state.collapsed = !state.collapsed; paint(); }
    else if (a === 'share') toast('Link copied to clipboard (#/tiny/…) — unchanged.');
    else if (a === 'mi') { if (state.dirty) { toast('Navigating away from Main is not allowed.', { more: 'Please save or cancel changes.' }); return; } if (state.ctx.isNew && +b.dataset.k > 0) { toast('Please save the new entity first.'); return; } state.menuIdx = +b.dataset.k; paint(); }
    else if (a === 'cancel') { if (state.ctx.isNew && !state.dirty) { closeDialog(id, true); return; } state.dirty = false; state.values = masterValues(fieldsOf(), state.ctx); paint(); }
    else if (a === 'save') { state.dirty = false; if (state.ctx.isNew) { state.ctx.isNew = false; state.ctx.key = String(23483 + (hashInt(Date.now()) % 50)); state.ctx.desc = state.values['Description'] || ''; } toast(`${entity} saved.`); paint(); }
    else if (['first', 'prev', 'next', 'last'].includes(a)) { if (state.dirty) { toast('Please save or cancel changes.'); return; } const n = state.ctx.rows.length; state.ctx.index = { first: 0, prev: state.ctx.index - 1, next: state.ctx.index + 1, last: n - 1 }[a]; const r = state.ctx.rows[state.ctx.index]; state.ctx.key = r.key; state.ctx.desc = r.desc; state.values = masterValues(fieldsOf(), state.ctx); paint(); }
    else if (a === 'mSec') { state.closedSecs[b.dataset.si] = !state.closedSecs[b.dataset.si]; paint(); }
  });
  d.addEventListener('input', e => { if (e.target.dataset.c === 'mfld') { const was = state.dirty; state.dirty = true; state.values[e.target.dataset.k] = e.target.type === 'checkbox' ? e.target.checked : e.target.value; if (!was) { const sb = d.querySelector('[data-m="save"]'); if (sb) sb.disabled = false; } } });
}

// ── Security Matrix: one level; generated menu-item CanAccess tokens sit among the existing tokens of their module token
const words = s => s.replace(/_/g, ' ').replace(/([a-z0-9])([A-Z])/g, '$1 $2').replace(/([A-Z]+)([A-Z][a-z])/g, '$1 $2').replace(/\s+/g, ' ').trim();
function tokTitle(c) {
  let m;
  if ((m = c.match(/^(\w+?)_Open(\w+?)_MenuItem_CanAccess_Token$/))) return `${words(m[1])} ${words(m[2])} Menu Item Can Access`;
  if ((m = c.match(/^(\w*?)_Can(Read|Modify)_(\w+)_Token$/))) return `${words(m[1])} Can ${m[2]} property [${m[3]}]`;
  if ((m = c.match(/^(\w*?)_Can(\w+)_Token$/))) return `${words(m[1]) || 'Any entity'} Can ${words(m[2])}`;
  return words(c);
}
const miTokTitle = i => `Main Menu: ${i.group && !GROUP_TOKEN[i.mod]?.[i.group] ? i.group + ' › ' : ''}${i.title} Can Access`;
// Token templates: a generated token carries the template it was generated with (menu-item tokens are all generated);
// any other token is classified by matching its class name against the templates’ class-name formats, or else is “Other”.
const TEMPLATES = [
  ['MAIN_MENU_ITEM_ACCESS', 'Can Access · main menu', null, 'Authorises access to a main-menu item.'],
  ['MASTER_MENU_ITEM_ACCESS', 'Can Access · master menu', /_CanAccess_Token$/, 'Authorises access to a menu item of a compound master.'],
  ['MASTER_OPEN', 'Can Open', /_CanOpen_Token$/, 'Authorises opening of a master.'],
  ['READ', 'Can Read', /_CanRead_Token$/, 'Authorises reading of data.'],
  ['READ_MODEL', 'Can Read Model', /_CanReadModel_Token$/, 'Authorises reading of data model.'],
  ['SAVE', 'Can Save', /_CanSave_Token$/, 'Authorises saving of new or modified data.'],
  ['SAVE_NEW', 'Can Save New', /_CanSaveNew_Token$/, 'Authorises saving of new data.'],
  ['SAVE_MODIFIED', 'Can Save Modified', /_CanSaveModified_Token$/, 'Authorises saving of modified data.'],
  ['DELETE', 'Can Delete', /_CanDelete_Token$/, 'Authorises deletion of data.'],
  ['EXECUTE', 'Can Execute', /_CanExecute_Token$/, 'Authorises action execution.'],
  ['MODIFY', 'Can Modify property', /_CanModify_.+_Token$/, 'Authorises modification of the specified property.'],
  ['READ_PROP', 'Can Read property', /_CanRead_.+_Token$/, 'Authorises reading of the specified property.'],
  ['OTHER', 'Other', null, 'Tokens not made from a template, such as module tokens and bespoke ones.']];
const tplOf = c => (TEMPLATES.find(([, , re]) => re && re.test(c)) || ['OTHER'])[0];
const TOKENS = Object.fromEntries(Object.entries(T.tokens).map(([mt, list]) => [mt, list.map(([c, kind]) => ({ c, kind, t: tokTitle(c), tpl: tplOf(c) }))]));
const tplOn = tpl => !(S.mxTpl || []).length || S.mxTpl.includes(tpl);
let TPL_N = null;
const tplCount = k => { if (!TPL_N) { TPL_N = { MAIN_MENU_ITEM_ACCESS: ALL_MI.length }; Object.values(TOKENS).flat().forEach(x => TPL_N[x.tpl] = (TPL_N[x.tpl] || 0) + 1); } return TPL_N[k] || 0; };
let mxFilter = '', mxPending = null;
const mxKey = (k, r, id) => k + '|' + r + '|' + id;
let RM = null; // does the role have any menu item under this module token? (mock basis for the other tokens’ ticks)
const roleInMt = (r, mt) => { RM ||= {}; const k = r + '|' + mt; if (!(k in RM)) RM[k] = ALL_MI.some(m => ITEMS.get(m).modTok === mt && roleHas(r, m)); return RM[k]; };
const entBase = (r, c, mt) => S.tok[r + '|' + c] ?? (r === 'ADMIN' || hashInt(r + c) % 100 < (roleInMt(r, mt) ? 62 : 5));
const mxHas = (kind, r, id, mt) => { const k = mxKey(kind, r, id); if (mxPending && k in mxPending) return mxPending[k]; return kind === 'm' ? roleHas(r, id) : entBase(r, id, mt); };
function mxSet(kind, r, id, mt, v) { mxPending ||= {}; const k = mxKey(kind, r, id); const base = kind === 'm' ? roleHas(r, id) : entBase(r, id, mt); if (base === v) delete mxPending[k]; else mxPending[k] = v; }
function mxRows(mt) {
  const f = mxFilter.toLowerCase();
  const menu = !tplOn('MAIN_MENU_ITEM_ACCESS') ? [] : ALL_MI.filter(m => ITEMS.get(m).modTok === mt).map(m => { const i = ITEMS.get(m); return { kind: 'm', id: m, t: miTokTitle(i), c: i.token, i }; });
  const ent = (TOKENS[mt] || []).filter(x => tplOn(x.tpl)).map(x => ({ kind: 'e', id: x.c, t: x.t, c: x.c, tk: x.kind }));
  return [...menu, ...ent].filter(x => !f || (x.t + ' ' + x.c).toLowerCase().includes(f)).sort((a, b) => a.t.localeCompare(b.t));
}
function pageMatrix() {
  if (!hasAccess('MiSecurityMatrix')) return `<div class="page"><div class="note">You do not have access to the Security Matrix.</div></div>`;
  const short = r => r.split(' ').map(w => w[0] + w.slice(1).toLowerCase()).join(' ');
  const decl = mt => { const mods = MODULES.filter(m => MOD_TOKEN[m.idx] === mt).map(m => m.title); const grps = Object.entries(GROUP_TOKEN).flatMap(([mi, g]) => Object.entries(g).filter(([, t]) => t === mt).map(([gn]) => MODULES[mi].title + ' › ' + gn)); return [...mods, ...grps]; };
  const nodes = Object.keys(TOKEN_TITLE).sort((a, b) => TOKEN_TITLE[a].localeCompare(TOKEN_TITLE[b])).map(mt => {
    const filtered = !!mxFilter || !!(S.mxTpl || []).length;
    const rows = mxRows(mt); if (!rows.length && filtered) return '';
    const open = S.mxOpen[mt] || (!!mxFilter && rows.length <= 60);
    const nMenu = rows.filter(r => r.kind === 'm').length, d = decl(mt);
    const st = r => { const n = rows.filter(x => mxHas(x.kind, r, x.id, mt)).length; return n === 0 ? '' : n === rows.length ? 'all' : 'some'; };
    return `<tr class="mx-node"><td data-a="mxToggle" data-t="${mt}"><div class="row">${ic(open ? 'icons:expand-more' : 'icons:chevron-right', 's18')}${esc(TOKEN_TITLE[mt])}
        <span class="mx-decl">${[rows.length - nMenu ? `${rows.length - nMenu} tokens` : '', nMenu ? `<b>${nMenu} menu item${nMenu === 1 ? '' : 's'}</b>` : ''].filter(Boolean).join(' · ')}${d.length ? ` · declared by ${esc(d.join(', '))}` : ''}</span></div></td>
      ${ROLES.map(r => { const s = st(r); return `<td class="c rolecol"><input type="checkbox" data-c="mxNode" data-t="${mt}" data-r="${r}" ${s === 'all' ? 'checked' : ''} ${s === 'some' ? 'data-mixed="1"' : ''}></td>`; }).join('')}</tr>
      ${open ? rows.map(x => { const chg = mxPending && ROLES.some(r => mxKey(x.kind, r, x.id) in mxPending);
        return `<tr class="mx-tok ${x.kind === 'm' ? 'menu' : ''} ${chg ? 'chg' : ''}"><td ${x.kind === 'm' ? tip(pathOf(x.id) + ' — ' + x.i.desc) : ''}>${x.kind === 'm' ? ic('icons:menu', 's14', 'display:inline;vertical-align:-2px;color:var(--tg-blue);margin-right:4px') : ''}${esc(x.t)}${x.kind === 'm' ? '<span class="mtag">menu item · generated</span>' : ''}<span class="code">${esc(x.c)}</span></td>
          ${ROLES.map(r => `<td class="c rolecol"><input type="checkbox" data-c="mx" data-k="${x.kind}" data-id="${esc(x.id)}" data-t="${mt}" data-r="${r}" ${mxHas(x.kind, r, x.id, mt) ? 'checked' : ''}></td>`).join('')}</tr>`; }).join('') : ''}`;
  }).join('');
  const nPending = mxPending ? Object.keys(mxPending).length : 0;
  return `<div class="page" style="max-width:1500px">
    <div class="row wrap" style="margin-bottom:8px;gap:12px"><h1 class="grow">Security Matrix</h1>
      <div class="ed" style="width:260px;padding-top:0"><input data-c="mxFilter" placeholder="Filter tokens…" value="${esc(mxFilter)}"><span class="suf">${ic('icons:search', 's18')}</span></div></div>
    <div class="row wrap mx-tpl"><span class="small muted">Templates</span><button class="chip btn ${(S.mxTpl || []).length ? 'off' : 'tpl-on'}" data-a="mxTplAll" ${tip('Show tokens of every template')}>All</button>${TEMPLATES.filter(([k]) => tplCount(k)).map(([k, l, , d]) => `<button class="chip btn ${(S.mxTpl || []).includes(k) ? 'tpl-on' : 'off'}" data-a="mxTpl" data-v="${k}" ${tip(d + ' Select several to combine them.')}>${esc(l)}<span class="n">${tplCount(k)}</span></button>`).join('')}</div>
    <p class="subtle small" style="margin:0 0 12px;max-width:1100px">One level of nesting, as today. Each menu item gets a generated <code>CanAccess</code> token, placed under the module token its menu module declares — or its group, as Assets, Equipment, Fleet and Facilities do within <i>Equipment / Fleet &amp; Facilities</i>. Ticking a menu-item token shows the item to the role, and running its centre needs nothing more. Templates narrow the tokens shown; ticking a module token for a role ticks only the tokens shown under it. Other tokens are the application’s real tokens; their titles are approximated from class names and their ticks are mocked.</p>
    <div class="paper mx-wrap"><table class="tbl"><thead><tr><th style="min-width:460px">Security token</th>${ROLES.map(r => `<th class="c rolecol" style="font-size:11px">${short(r)}</th>`).join('')}</tr></thead><tbody>${nodes}</tbody></table></div>
    <div class="row" style="margin-top:12px;justify-content:flex-end;gap:10px"><span class="muted small">${nPending ? `${nPending} unsaved change${nPending === 1 ? '' : 's'}` : ''}</span><button class="pb" data-a="mxCancel" ${nPending ? '' : 'disabled'}>Cancel</button><button class="pb" data-a="mxSave" ${nPending ? '' : 'disabled'}>Save</button></div></div>`;
}

// ── evidence & about
const usageBar = (v, color = 'var(--tg-blue)') => `<span style="display:inline-flex;align-items:center;gap:6px" ${tip('Used on ≥3 days by ' + pct(v) + ' of people')}><span style="width:54px;height:5px;border-radius:3px;background:#eceff1;overflow:hidden;display:inline-block"><span style="display:block;height:100%;width:${Math.min(100, v * 100)}%;background:${color}"></span></span><span class="small muted" style="width:30px">${pct(v)}</span></span>`;
function pageEvidence() {
  const stat = (n, t, d) => `<div class="paper dcard" style="cursor:default"><div class="band" style="background:var(--tg-blue)"></div><div class="n">${n}</div><div class="t">${t}</div><div class="d" style="white-space:normal">${d}</div></div>`;
  const rpu = EV.rolesPerUser.map(([k, n]) => `${n} with ${k}`).join(' · ');
  const multi = EV.rolesPerUser.filter(([k]) => k > 1).reduce((s, [, n]) => s + n, 0);
  const roleTable = r => {
    const top = Object.entries(EV.roles[r].reach).sort((a, b) => b[1] - a[1]).slice(0, 8);
    return `<div class="paper ws-card"><div class="h">${r} <span class="muted" style="text-transform:none;letter-spacing:0;font-weight:400">· ${EV.roles[r].n} people</span></div>
      ${top.map(([m, v]) => `<div class="li static" style="min-height:34px"><span class="dot" style="background:${modOf(m).cap}"></span><div class="grow"><div class="t">${esc(ITEMS.get(m)?.title || m)}</div></div>${usageBar(v, modOf(m).cap)}</div>`).join('')}</div>`;
  };
  const unused = ALL_MI.filter(m => !overallReach(m) && !Object.values(EV.roles).some(x => x.any[m]));
  return `<div class="page" style="max-width:1400px">
    <h1>Usage evidence</h1>
    <p class="subtle" style="margin:6px 0 16px">Source: ${esc(EV.source)}, ${esc(EV.period)}; centre loads and runs per person, menu item and day; base users excluded; aggregated per role. “Uses” means opened or run on at least 3 distinct days.</p>
    <div class="dash">
      ${stat(EV.users, 'people used the menu', 'Active, non-base users with recorded centre activity.')}
      ${stat(pct(multi / EV.users), 'hold several roles', rpu + '. CanAccess grants combine across a person’s roles.')}
      ${stat(EV.breadth.median, 'menu items per person (median)', `p75 ${EV.breadth.p75}, p90 ${EV.breadth.p90}. Most people work in a handful of centres.`)}
      ${stat(pct(EV.top5coverage), 'of activity in a person’s own top 5', 'Median share of centre-days. Favourites seeded from each person’s top 5 cover almost everything.')}
      ${stat(EV.mobileUsers, 'people use a phone', 'Mostly Timesheets, My Work Orders, Work Orders and Asset — matches the mobile menu.')}
      ${stat(EV.namedConfigUsers, 'people run saved configurations', 'Half of all Work Orders runs use one; configurations as menu items are left to #1722.')}
    </div>
    <h2>By role</h2>
    <div class="ws-grid">${ROLES.map(roleTable).join('')}</div>
    <h2>Most common role combinations</h2>
    <div class="list">${EV.combos.map(([c, n]) => `<div class="li static"><div class="grow row wrap" style="gap:4px">${c.split(' + ').map(r => `<span class="chip role">${esc(r)}</span>`).join('')}</div><span class="small">${n} people</span></div>`).join('')}</div>
    <h2>Never used in the period <span class="muted" style="font-weight:400">— ${unused.length} items, mostly table codes</span></h2>
    <div class="paper" style="padding:12px 16px;line-height:2">${unused.map(m => `<span class="chip off" style="margin-right:4px">${esc(ITEMS.get(m).title)}</span>`).join('')}</div>
  </div>`;
}
function pageAbout() {
  const li = (t, mark) => `<div class="li static"><span style="color:var(--tg-blue);width:18px">${mark}</span><div class="grow" style="white-space:normal">${t}</div></div>`;
  return `<div class="page" style="max-width:980px">
    <h1>About this prototype — iteration 1</h1>
    <p class="subtle" style="margin:8px 0 18px">Built from a typical complex TG-based application — all 243 menu items, every centre’s selection criteria, result columns and toolbar actions, 58 compound-master menus, module colours, illustrations, tile actions, TG icon sets and the ${Object.values(T.tokens).reduce((n, l) => n + l.length, 0).toLocaleString()} security tokens. Personas are real role combinations from the access audit (<a data-a="evidence" style="color:var(--tg-blue);cursor:pointer">Usage evidence</a>). Data values are mocked. Switch persona, device and navigation with the <b>Prototype</b> button (bottom right).</p>
    <h2>In this iteration</h2><div class="list">${[
      'Each menu item has a generated <code>CanAccess</code> token, granted per role in the Security Matrix. It decides what the menu shows, on desktop and mobile, and granting it is enough to run the item’s centre. Base-user menu invisibility is retired, seeded per role from <code>&lt;ROLE&gt;_BASE</code> and the role’s current <code>CanRead</code>.',
      'Modules with menu items for your roles sit on a side strip. Hovering shows a module’s panel over the page; clicking keeps it open. Tile actions are in the panel header.',
      'Drag to reorder modules on the strip, and groups (with their items) and items within their group in a panel; on touch devices a long press starts the drag, as in compound-master menus and Customise Columns. Order is kept per user on all devices; <b>Reset order</b> restores the default.',
      'Star a menu item (on its right) to add it to Favourites — kept per user on all devices, seeded from each person’s top 5. Recent items are kept on each device.',
      'Home: greeting, your roles, Favourites with the summaries of their centres (centre-backed items only, using the configuration last loaded on this device; the number of matching records where a centre declares no summaries), Recent and the tile actions of your modules.',
      'The palette (Ctrl+K or F3) searches menu items, like F3 today, and the tile actions of the modules with items for your roles.',
      'The classic menu stays: switch in the user menu. It is filtered by the same tokens, modules without items for your roles stay as read-only tiles, and it gains Favourites and Recent in its title bar.',
      'Entity Masters, centre configurations and data search are unchanged in this iteration.',
    ].map(t => li(t, '✓')).join('')}</div>
    <h2>Things to try</h2><div class="list">${[
      'As <b>Sue</b> (PURCHASING OFFICER + SUPERVISOR): hover the module tiles on the strip, then open an item straight from the hover panel. Star a couple of items, e.g. Purchase Order and Receipt, and watch Home show their summaries.',
      'Drag a module on the strip, a group (it moves with its items) and an item within a group. Switch to <b>Tom</b> and back — the order is per user.',
      'Open <b>Work Orders</b>, load the saved configuration “Open repairs — North”, then go Home: its summary follows that configuration.',
      'Switch to the <b>classic</b> menu from the user menu (top right): tiles, module drawer and the ☆ and history icons in the title bar.',
      'As <b>Ada</b> (ADMIN): open Users &amp; Personnel › Users › Security Matrix, select the <i>Can Access · main menu</i> template, expand Work Orders, untick a menu item for TECHNICIAN and save; then switch to <b>Tom</b>.',
      'Switch to <b>Mobile</b>: the strip and panel move into the drawer, filtered to the mobile menu.',
    ].map(t => li(t, '→')).join('')}</div>
    <h2>Open questions</h2><div class="list">${[
      'Identity of menu items without a centre, such as custom views: an explicit token class declared on the menu item, or an identity derived from the view.',
      'Summaries on a Home card when the centre marks none: the first three in declaration order (as here; <i>Whole Life Cost</i> shows marked ones), or the count only.',
      'Tile actions: whether the menu also drops tile actions whose own token is not granted (recommended: no, as no actions are hidden elsewhere).',
      'F3 in the classic menu: today’s menu search, or the palette (recommended: the palette).',
    ].map(t => li(t, '?')).join('')}</div></div>`;
}

// ═════════════════════════ render ═════════════════════════
function renderMain() {
  const { parts, q } = parseHash(); const [p0, p1] = parts;
  const main = $('#main');
  let html;
  switch (p0) {
    case 'c': html = pageCentre(p1, q); break;
    case 'm': html = isNew() ? (go('#/home'), '') : pageModuleClassic(+p1); break;
    case 'matrix': html = pageMatrix(); break;
    case 'evidence': html = pageEvidence(); break;
    case 'about': html = pageAbout(); break;
    default: html = isNew() ? pageHome() : pageTiles();
  }
  main.style.overflow = p0 === 'c' ? 'hidden' : 'auto';
  const homeFull = isNew() && !['c', 'm', 'matrix', 'evidence', 'about'].includes(p0) && (S.homeBg || 'full') === 'full';
  main.classList.toggle('home-full', homeFull); // Home in the illustration’s colour instead of the grey page
  main.style.setProperty('--art-bg', MODULES[0].bg);
  main.innerHTML = html;
  $$('input[data-mixed]').forEach(el => { el.indeterminate = true; });
  if (isNew() && (!p0 || p0 === 'home')) startCounts();
}
function renderProto() {
  const p = $('#proto'), open = p.classList.contains('open');
  p.innerHTML = `<div class="card">
      <div class="row"><b class="grow">Prototype controls</b><button class="ib xs" data-a="proto">${ic('icons:close', 's16')}</button></div>
      <div class="lbl">Signed in as · persona for a real role combination</div>
      ${USERS.map(u => `<div class="who ${u.id === S.user ? 'on' : ''}" data-a="user" data-id="${u.id}"><span class="av" style="background:${u.color}">${u.name.slice(0, 2).toUpperCase()}</span><div class="grow"><div>${esc(u.full)} <span class="muted" style="font-size:11px">· ${u.n} people</span></div><div class="muted" style="font-size:11px">${u.roles.join(' + ')}</div></div></div>`).join('')}
      <div class="lbl">Device profile</div>
      <div class="seg"><button class="${S.device === 'desktop' ? 'on' : ''}" data-a="device" data-v="desktop">${ic('hardware:desktop-windows', 's16')}Desktop</button><button class="${S.device === 'mobile' ? 'on' : ''}" data-a="device" data-v="mobile">${ic('hardware:phone-iphone', 's16')}Mobile</button></div>
      <div class="lbl">Strip icons</div>
      <div class="seg">${[['illustration', 'Illustrations'], ['glyph', 'Glyphs'], ['tile', 'Glyph tiles']].map(([v, t]) => `<button class="${S.stripIcons === v ? 'on' : ''}" data-a="stripIcons" data-v="${v}">${t}</button>`).join('')}</div>
      <div class="lbl">Assets glyph</div>
      <div class="seg">${[['cube', 'Cube'], ['tag', 'Asset tag'], ['fleet', 'Building + truck']].map(([v, t]) => `<button class="${(S.assetGlyph || 'cube') === v ? 'on' : ''}" data-a="assetGlyph" data-v="${v}">${t}</button>`).join('')}</div>
      <div class="lbl">Home illustration</div>
      <div class="seg">${[['none', 'None'], ['banner', 'Banner'], ['full', 'Whole page']].map(([v, t]) => `<button class="${(S.homeBg || 'full') === v ? 'on' : ''}" data-a="homeBg" data-v="${v}">${t}</button>`).join('')}</div>
      <div class="lbl">Navigation (user menu)</div>
      <div class="seg"><button class="${isNew() ? 'on' : ''}" data-a="setNav" data-v="new">New</button><button class="${isNew() ? '' : 'on'}" data-a="setNav" data-v="classic">Classic</button></div>
      <div class="proto-row"><button data-a="evidence">Evidence</button><button data-a="about">About</button><button data-a="reset">Reset</button></div>
    </div>
    <button class="fab" data-a="proto">${ic('icons:account-circle', 's20')}PROTOTYPE · ${esc(me().name)} · ${S.device} · ${isNew() ? 'new' : 'classic'}</button>`;
  p.classList.toggle('open', open);
}
function render() {
  document.body.classList.toggle('mobile', S.device === 'mobile');
  document.body.classList.toggle('classic', !isNew());
  document.body.classList.toggle('touch', TOUCH);
  renderBar(); renderPanel(); renderStrip(); renderMain(); renderHover(); renderProto(); // the panel first: it settles the view the strip marks
  if (palOpen) renderPalette();
}

// ═════════════════════════ palette: menu items only ═════════════════════════
let palOpen = false, palQ = '', palSel = 0, palRes = [];
const hl = (t, q) => { if (!q) return esc(t); const i = t.toLowerCase().indexOf(q.toLowerCase()); return i < 0 ? esc(t) : esc(t.slice(0, i)) + '<mark>' + esc(t.slice(i, i + q.length)) + '</mark>' + esc(t.slice(i + q.length)); };
function computePalette(raw) {
  const ql = raw.trim().toLowerCase(), res = [];
  const row = (sec, m, sc) => ({ sec, mi: m, t: ITEMS.get(m).title, d: pathOf(m), sc, mod: modOf(m) });
  if (!ql) {
    P().fav.filter(itemVisible).forEach(m => res.push(row('Favourites', m)));
    recents().filter(itemVisible).filter(m => !isFav(m)).slice(0, 6).forEach(m => res.push(row('Recent', m)));
    return res;
  }
  const scored = [];
  for (const i of ITEMS.values()) {
    if (!itemVisible(i.mi)) continue;
    const t = i.title.toLowerCase(), path = pathOf(i.mi).toLowerCase();
    let sc = t.startsWith(ql) ? 100 : t.split(/[\s/-]+/).some(w => w.startsWith(ql)) ? 80 : t.includes(ql) ? 60 : path.includes(ql) ? 30 : 0;
    if (!sc) continue;
    if (isFav(i.mi)) sc += 10;
    scored.push(row('Menu items', i.mi, sc));
  }
  const res2 = scored.sort((a, b) => b.sc - a.sc || a.t.localeCompare(b.t)).slice(0, 14);
  // Tile actions of the modules whose tiles are visible (those with menu items for the user’s roles), each listed once.
  const seen = new Set();
  visibleModules().forEach(m => m.actions.forEach(a => {
    const t = a.title.toLowerCase();
    const sc = t.startsWith(ql) ? 100 : t.split(/[\s/-]+/).some(w => w.startsWith(ql)) ? 80 : t.includes(ql) ? 60 : m.title.toLowerCase().includes(ql) ? 30 : 0;
    if (!sc || seen.has(a.title)) return;
    seen.add(a.title);
    res2.push({ sec: 'Actions', kind: 'action', id: a.id, t: a.title, d: m.title, icon: a.icon, mod: m, sc: sc - 1000 });
  }));
  return res2;
}
function renderPalette() {
  palRes = computePalette(palQ);
  if (palSel >= palRes.length) palSel = Math.max(0, palRes.length - 1);
  let last = '';
  const body = palRes.map((r, k) => {
    const sec = r.sec !== last ? `<div class="pal-sec">${esc(r.sec)}</div>` : ''; last = r.sec;
    const ico = r.kind === 'action' ? `<span class="ico plain" style="color:var(--tg-blue)">${ic(r.icon, 's18')}</span>` : palModIcon(r.mod);
    return `${sec}<div class="pal-r ${k === palSel ? 'on' : ''}" data-a="palPick" data-k="${k}">${ico}<div class="grow"><div class="t">${hl(r.t, palQ.trim())}</div><div class="d">${r.kind === 'action' ? 'Action · ' : ''}${hl(r.d, palQ.trim())}</div></div>${r.mi && isFav(r.mi) ? ic('icons:star', 's16', 'color:#f9a825') : ''}${k === palSel ? '<span class="kbd">↵</span>' : ''}</div>`;
  }).join('') || `<div class="pal-r" style="cursor:default"><div class="grow muted">${palQ.trim() ? 'No menu items match.' : 'Type to search the menu.'}</div></div>`;
  const el = $('#palette');
  if (!el.firstChild) el.innerHTML = `<div class="pal"><div class="pal-in">${ic('icons:search')}<input id="palIn" placeholder="Search menu items and actions…" autocomplete="off"><span class="scope">menu items · actions</span></div><div class="pal-res"></div>
    <div class="pal-foot"><span><b>↑↓</b> move</span><span><b>↵</b> open</span><span><b>Esc</b> close</span><span>Menu items your roles can open, then the tile actions of your modules.</span></div></div>`;
  $('#palIn').value = palQ;
  el.querySelector('.pal-res').innerHTML = body;
  el.querySelector('.pal-r.on')?.scrollIntoView({ block: 'nearest' });
}
function openPalette() { hideHover(); closePop(); palOpen = true; palQ = ''; palSel = 0; $('#palette').innerHTML = ''; $('#palette').classList.add('show'); renderPalette(); setTimeout(() => $('#palIn')?.focus(), 20); }
function closePalette() { palOpen = false; $('#palette').classList.remove('show'); }
function pickPalette(k) {
  const r = palRes[k]; if (!r) return; closePalette();
  if (r.kind === 'action') setTimeout(() => runAction(r.id), 0); // after the palette has closed, so the action’s dialog takes focus
  else openItem(r.mi);
}

// ═════════════════════════ events ═════════════════════════
const A = {
  noop() {},
  home() { closeDrawer(); hideHover(); closePop(); go('#/home'); },
  about() { closeDrawer(); closePop(); $('#proto').classList.remove('open'); go('#/about'); },
  evidence() { closeDrawer(); closePop(); $('#proto').classList.remove('open'); go('#/evidence'); },
  logout() { closePop(); toast('This is a prototype — logout is not wired.'); },
  nav: el => {
    closeDrawer(); go(el.dataset.h);
    if (!isNew() && S.device === 'mobile' && el.dataset.h.startsWith('#/m/')) setTimeout(() => { $('#panel').classList.add('drawer-open'); $('#scrim').classList.add('show'); }, 30);
  },
  palette: openPalette,
  proto() { $('#proto').classList.toggle('open'); },
  user: el => { S.user = el.dataset.id; save(); while (dialogs.length) closeDialog(null, true); hideHover(); closePop(); const p = parseHash().parts[0]; go(p === 'about' || p === 'evidence' ? '#/' + p : '#/home'); render(); toast(`Signed in as ${me().full} (${me().roles.join(', ')}).`); },
  homeBg: el => { S.homeBg = el.dataset.v; save(); render(); },
  assetGlyph: el => { S.assetGlyph = el.dataset.v; save(); render(); },
  stripIcons: el => { S.stripIcons = el.dataset.v; save(); render(); },
  device: el => { S.device = el.dataset.v; save(); hideHover(); closePop(); closeDrawer(); render(); },
  setNav: el => { S.nav[S.user] = el.dataset.v; save(); hideHover(); closePop(); go(parseHash().parts[0] === 'm' ? '#/home' : location.hash || '#/home'); render(); },
  toggleNav() { S.nav[S.user] = isNew() ? 'classic' : 'new'; save(); closePop(); hideHover(); if (parseHash().parts[0] === 'm') go('#/home'); render(); toast(isNew() ? 'New navigation on.' : 'Classic menu on — switch back from the user menu.'); },
  userMenu: el => openPop(el, userMenuHtml(), 'user'),
  favPop: el => openPop(el, listPopHtml('fav'), 'fav'),
  recentPop: el => openPop(el, listPopHtml('recent'), 'recent'),
  resetStrip() { P().strip = []; save(); closePop(); render(); toast('Strip order reset.'); },
  drawer() {
    if ($('#panel').classList.contains('drawer-open')) { closeDrawer(); return; } // the hamburger toggles the drawer
    const ps = panelState(); if (!ps.view) ps.view = curModIdx() != null ? 'mod:' + curModIdx() : 'fav'; renderPanel(); $('#panel').classList.add('drawer-open'); $('#scrim').classList.add('show');
  },
  sv: el => {
    const v = el.dataset.v, ps = panelState();
    if (S.device === 'mobile') { ps.view = v; save(); renderPanel(); return; }
    // A click toggles the pinned panel for this widget; one shown only by hover becomes pinned.
    const shownByHover = hoverView === v;
    ps.open = shownByHover || !(ps.open && ps.view === v); ps.view = v;
    if (el.closest('#strip')) hoverMuted = v;
    // Pinning what hover already shows: the pinned panel takes the overlay’s place in the same frame, without the slide-in.
    const p = $('#panel');
    if (shownByHover) p.classList.add('instant');
    save(); renderStrip(); renderPanel(); hideHover();
    if (shownByHover) requestAnimationFrame(() => requestAnimationFrame(() => p.classList.remove('instant')));
  },
  panelToggle() { const ps = panelState(); ps.open = !ps.open; save(); hideHover(); renderPanel(); renderStrip(); }, // the hamburger, as F2
  panelClose() { panelState().open = false; save(); renderStrip(); renderPanel(); },
  gcollapse: el => { const c = P().collapsed; c[el.dataset.k] = !c[el.dataset.k]; save(); renderPanel(); if (hoverView) renderHover(); },
  resetOrder: el => { const idx = el.dataset.idx; delete P().entries[idx]; Object.keys(P().gitems).filter(k => k.startsWith(idx + '|')).forEach(k => delete P().gitems[k]); save(); renderPanel(); if (hoverView) renderHover(); toast('Default order restored for ' + MODULES[idx].title + '.'); },
  cdToggle() { if (S.device === 'mobile') { renderClassicDrawer(); $('#panel').classList.toggle('drawer-open'); $('#scrim').classList.toggle('show'); return; } const cs = (S.classic[dk()] ||= { open: true }); cs.open = !cs.open; save(); renderPanel(); },
  cdGroup: el => { cdOpen[el.dataset.k] = !cdOpen[el.dataset.k]; renderClassicDrawer(); if (S.device === 'mobile') $('#panel').classList.add('drawer-open'); },
  open: el => openItem(el.dataset.mi),
  action: (el, e) => { e.stopPropagation(); runAction(el.dataset.id); },
  fav: (el, e) => {
    e.stopPropagation(); const p = P(), m = el.dataset.mi; const k = p.fav.indexOf(m);
    if (k >= 0) p.fav.splice(k, 1); else p.fav.push(m);
    save(); toast(k >= 0 ? `Removed “${ITEMS.get(m).title}” from favourites.` : `Added “${ITEMS.get(m).title}” to favourites.`);
    renderStrip(); renderPanel(); renderHover(); if (popFor === 'fav') $('#pop').innerHTML = listPopHtml('fav'); if (!parseHash().parts[0] || parseHash().parts[0] === 'home') renderMain();
  },
  recount() { Object.keys(countCache).forEach(k => { if (k.startsWith(dk() + '|')) delete countCache[k]; }); renderMain(); },
  dlgClose: () => closeDialog(),
  locOpen: el => { const a = ACTION[el.dataset.id]; const k = $('#locIn').value.trim().toUpperCase(); if (!k) { toast('Please type a key.', { err: true }); return; } closeDialog(); openMaster({ masterKey: a.master, mi: a.mi, entity: a.entity, key: k, desc: a.entity === 'Work Order' ? pick(V.desc, hashInt(k)) : '' }); },
  centreAct: el => { const t = el.dataset.t; const nm = /^(Work Order|Purchase Order|PM Routine|Person|Document)$/.test(t) ? actionByTitle('New ' + t) : null; if (nm) { runAction(nm.id); return; } toast(`${t} — as in TG today.`); },
  share: () => smallDialog('Share', `<div class="ed"><label>Hyperlink</label><input value="${esc(location.origin)}/#/tiny/0DC6D51A999EA692F743FBAE2ABE704" readonly></div><p class="muted small">Unchanged: centre configurations are shared by link, as today.</p>`, `<button class="pb" data-a="dlgClose">Close</button>`),
  cfgNew: el => openItem(el.dataset.mi, { cfg: '' }),
  cfgLoad: el => {
    const m = el.dataset.mi, cur = ccfg();
    const own = S.configs.filter(c => c.mi === m && c.owner === S.user), inh = S.configs.filter(c => c.mi === m && c.base && c.owner !== S.user);
    if (!own.length && !inh.length) { toast('There are no configurations to load.', { err: true, more: 'Save a configuration first (Save on the default configuration opens Save As).' }); return; }
    smallDialog('Load configuration', `<div class="ed" style="padding-top:0;margin-bottom:8px"><input placeholder="Search by title…"><span class="suf">${ic('icons:search', 's18')}</span></div>
      ${[...inh.map(c => ({ c, inh: true })), ...own.map(c => ({ c }))].map(({ c, inh }) => `<label class="load-li"><input type="radio" name="loadcfg" value="${c.id}" ${cur === c.id ? 'checked' : ''}><span class="grow"><span class="t ${inh ? 'inh' : ''}">${esc(c.title)}</span><div class="muted small">${inh ? 'Inherited from base user' : 'Yours'}</div></span></label>`).join('')}`,
      `<button class="pb flat" data-a="dlgClose">Cancel</button><button class="pb" data-a="cfgLoadOk" data-mi="${m}">Load</button>`);
  },
  cfgLoadOk: el => { const v = $('input[name=loadcfg]:checked')?.value; closeDialog(); if (v) openItem(el.dataset.mi, { cfg: v }); },
  saveAs: el => smallDialog('Save', `<div class="ed req"><label>Title</label><input id="cfgName" autofocus></div><div class="ed" style="margin-top:6px"><label>Description</label><input id="cfgDesc"></div>`,
    `<button class="pb flat" data-a="dlgClose">Cancel</button><button class="pb" data-a="saveAsOk" data-mi="${el.dataset.mi}">Save</button>`),
  saveAsOk: el => {
    const t = $('#cfgName').value.trim(); if (!t) { toast('Title is required.', { err: true }); return; }
    const m = el.dataset.mi, st = centreState(m, ccfg());
    const c = { id: uid('cfg'), mi: m, title: t, owner: S.user, vals: { ...st.vals } }; S.configs.push(c);
    S.centres[ckey(m, c.id)] = { vals: { ...st.vals }, saved: { ...st.vals }, view: st.view, page: 1, wasRun: st.wasRun, sel: [] };
    st.vals = { ...st.saved }; save(); closeDialog(); openItem(m, { cfg: c.id }); toast(`Saved “${t}”.`);
  },
  critSave: el => { const cfg = ccfg(); if (!cfg) { A.saveAs(el); return; } const st = centreState(el.dataset.mi, cfg); st.saved = { ...st.vals }; const c = cfgById(cfg); if (c) c.vals = { ...st.vals }; save(); renderMain(); toast('Configuration saved.'); },
  critDiscard: el => { const st = centreState(el.dataset.mi, ccfg()); st.vals = { ...st.saved }; save(); renderMain(); },
  critRun: el => { const st = centreState(el.dataset.mi, ccfg()); st.wasRun = true; st.view = 'res'; st.sel = []; save(); renderMain(); },
  critView: el => { const st = centreState(el.dataset.mi, ccfg()); if (!st.wasRun) return; st.view = st.view === 'res' ? 'crit' : 'res'; save(); renderMain(); },
  page: el => { const st = centreState(el.dataset.mi, ccfg()); st.page = +el.dataset.p; save(); renderMain(); },
  openRow: el => { const m = el.dataset.mi, cfg = ccfg(), st = centreState(m, cfg); const R = centreRows(m, cfg, st.vals, st.page); const ri = +el.dataset.ri; const r = R.rows[ri]; openMaster({ mi: m, key: r.key, desc: r.desc, rows: R.rows, index: ri }); },
  mxTpl: el => { const v = el.dataset.v, t = new Set(S.mxTpl || []); t.has(v) ? t.delete(v) : t.add(v); S.mxTpl = [...t]; save(); renderMain(); },
  mxTplAll: () => { S.mxTpl = []; save(); renderMain(); },
  mxToggle: el => { const k = el.dataset.t; S.mxOpen[k] = !S.mxOpen[k]; save(); renderMain(); },
  mxCancel() { mxPending = null; renderMain(); },
  mxSave() {
    const n = Object.keys(mxPending || {}).length;
    Object.entries(mxPending || {}).forEach(([k, v]) => {
      const [kind, r, id] = k.split('|');
      if (kind === 'm') { const s = new Set(S.grants[r] || []); v ? s.add(id) : s.delete(id); S.grants[r] = [...s]; } else S.tok[r + '|' + id] = v;
    });
    mxPending = null; RM = null; save(); render(); toast(`Security Matrix saved (${n} change${n === 1 ? '' : 's'}). Menus of people with these roles follow on their next refresh.`);
  },
  palPick: el => pickPalette(+el.dataset.k),
};
document.addEventListener('click', e => {
  if (popFor && !e.target.closest('#pop') && !e.target.closest('[data-a=userMenu],[data-a=favPop],[data-a=recentPop]')) closePop();
  const el = e.target.closest('[data-a]');
  if (!el || el.disabled) return;
  if (el.closest('#palette') && el.dataset.a !== 'palPick') return;
  const fn = A[el.dataset.a]; if (fn) { e.preventDefault(); fn(el, e); }
});
$('#palette').addEventListener('click', e => { if (e.target.id === 'palette') closePalette(); });
$('#scrim').addEventListener('click', closeDrawer);
document.addEventListener('change', e => {
  const el = e.target, c = el.dataset.c; if (!c) return;
  const { parts } = parseHash(), mi = parts[1];
  if (c === 'critb') { const st = centreState(mi, ccfg()); st.vals[el.dataset.k] = el.checked; save(); renderMain(); }
  else if (c === 'crit') renderMain();
  else if (c === 'sel' || c === 'selAll') { const cfg = ccfg(), st = centreState(mi, cfg); if (c === 'selAll') { const R = centreRows(mi, cfg, st.vals, st.page); st.sel = el.checked ? R.rows.map(r => r.i) : []; } else { const i = +el.dataset.i; st.sel = el.checked ? [...st.sel, i] : st.sel.filter(x => x !== i); } save(); renderMain(); }
  else if (c === 'mx') { mxSet(el.dataset.k, el.dataset.r, el.dataset.id, el.dataset.t, el.checked); renderMain(); }
  else if (c === 'mxNode') { mxRows(el.dataset.t).forEach(x => mxSet(x.kind, el.dataset.r, x.id, el.dataset.t, el.checked)); renderMain(); }
});
document.addEventListener('input', e => {
  const el = e.target, c = el.dataset.c;
  if (el.id === 'palIn') { palQ = el.value; palSel = 0; renderPalette(); return; }
  if (c === 'crit') {
    const cfg = ccfg(), st = centreState(parseHash().parts[1], cfg); const was = dirtyOf(st);
    st.vals[el.dataset.k] = el.value; if (el.value === '' && st.saved[el.dataset.k] === undefined) delete st.vals[el.dataset.k]; save();
    el.closest('.ed').classList.toggle('dirty', (st.vals[el.dataset.k] ?? '') !== (st.saved[el.dataset.k] ?? ''));
    if (was !== dirtyOf(st)) { $('[data-a=critSave]').disabled = !(dirtyOf(st) || !cfg); $('[data-a=critDiscard]').disabled = !dirtyOf(st); }
  }
  if (c === 'mxFilter') { mxFilter = el.value; const pos = el.selectionStart; renderMain(); const n = $('input[data-c="mxFilter"]'); if (n) { n.focus(); n.setSelectionRange(pos, pos); } }
});

// ── drag and drop: native HTML5 events, as in tg-master-menu and tg-collectional-editor.
// The row moves within its own container while dragging; the order is committed on drop and reverted on a drag that ends elsewhere.
let dnd = null;
document.addEventListener('dragstart', e => {
  const row = e.target.closest?.('[data-dnd]'); if (!row) return;
  if (!TOUCH && !e.target.closest('.anchor') && row.dataset.dnd !== 'strip') { e.preventDefault(); return; }
  dnd = { row, scope: row.dataset.dnd, box: row.parentElement, dropped: false };
  dragging = true; clearTimeout(hoverTimer); clearTimeout(closeTimer); tipEl.classList.remove('show');
  e.dataTransfer.effectAllowed = 'move'; e.dataTransfer.setData('text/plain', row.dataset.id);
  const r = row.getBoundingClientRect(); e.dataTransfer.setDragImage(row, Math.min(24, r.width / 2), r.height / 2);
  setTimeout(() => row.classList.add('dragging'), 0);
});
document.addEventListener('dragover', e => {
  if (!dnd) return;
  const t = e.target.closest?.(`[data-dnd="${CSS.escape(dnd.scope)}"]`);
  if (!t || t.parentElement !== dnd.box) { if (e.target.closest?.(`[data-dnd-box="${CSS.escape(dnd.scope)}"]`)) e.preventDefault(); return; }
  e.preventDefault();
  if (t === dnd.row) return;
  const r = t.getBoundingClientRect();
  const before = getComputedStyle(dnd.box).flexDirection === 'row' ? e.clientX < r.left + r.width / 2 : e.clientY < r.top + r.height / 2;
  dnd.box.insertBefore(dnd.row, before ? t : t.nextSibling);
});
document.addEventListener('drop', e => {
  if (!dnd) return; e.preventDefault();
  const ids = [...dnd.box.children].filter(c => c.dataset.dnd === dnd.scope).map(c => c.dataset.id);
  const p = P(), s = dnd.scope;
  if (s === 'strip') p.strip = ids;
  else if (s === 'fav') p.fav = ids;
  else if (s.startsWith('ent:')) p.entries[s.slice(4)] = ids;
  else if (s.startsWith('gi:')) p.gitems[s.slice(3)] = ids;
  dnd.dropped = true; save();
});
document.addEventListener('dragend', () => {
  if (!dnd) return;
  dnd.row.classList.remove('dragging'); dnd = null; dragging = false;
  renderStrip(); renderPanel(); renderHover(); // committed order on drop, or the original order back
  if (!parseHash().parts[0] || parseHash().parts[0] === 'home') renderMain();
});

document.addEventListener('keydown', e => {
  if ((e.key === 'k' && (e.ctrlKey || e.metaKey)) || e.key === 'F3') { e.preventDefault(); palOpen ? closePalette() : openPalette(); return; }
  if (palOpen) {
    if (e.key === 'Escape') closePalette();
    else if (e.key === 'ArrowDown') { e.preventDefault(); palSel = Math.min(palSel + 1, palRes.length - 1); renderPalette(); }
    else if (e.key === 'ArrowUp') { e.preventDefault(); palSel = Math.max(palSel - 1, 0); renderPalette(); }
    else if (e.key === 'Enter') { e.preventDefault(); pickPalette(palSel); }
    return;
  }
  if (e.key === 'Escape' && (hoverView || popFor)) { hideHover(); closePop(); return; }
  if (e.key === 'Escape' && dialogs.length) { closeDialog(); return; }
  if (e.altKey && e.code === 'KeyX' && dialogs.length) { e.preventDefault(); closeDialog(); return; }
  if (e.key === 'F10' && !dialogs.length) { e.preventDefault(); A.home(); return; }
  if (e.key === 'F2' && !dialogs.length) { e.preventDefault(); if (isNew()) A.panelToggle(); else A.cdToggle(); return; }
  if (e.key === 'Enter' && e.target.id === 'cfgName') A.saveAsOk($('[data-a=saveAsOk]'));
  if (e.key === 'Enter' && e.target.id === 'locIn') A.locOpen($('[data-a=locOpen]'));
  const onCentre = parseHash().parts[0] === 'c' && !dialogs.length;
  if (onCentre && e.key === 'F5') { e.preventDefault(); $('[data-a=critRun]')?.click(); }
  if (onCentre && (e.ctrlKey || e.metaKey) && e.key === 'e') { e.preventDefault(); $('[data-a=critView]')?.click(); }
  if (onCentre && (e.ctrlKey || e.metaKey) && e.key === 's') { e.preventDefault(); const b = $('[data-a=critSave]'); if (b && !b.disabled) b.click(); }
});
window.addEventListener('hashchange', () => { tipEl.classList.remove('show'); closePop(); render(); });
{ // ?as=<persona>&device=desktop|mobile&nav=new|classic&open=run&hover=<view> — handy for sharing a specific view
  const sp = new URLSearchParams(location.search);
  if (USERS.some(u => u.id === sp.get('as'))) S.user = sp.get('as');
  if (['desktop', 'mobile'].includes(sp.get('device'))) S.device = sp.get('device');
  if (['new', 'classic'].includes(sp.get('nav'))) S.nav[S.user] = sp.get('nav');
  if (sp.get('open') === 'run') { const { parts, q } = parseHash(); if (parts[0] === 'c') { const st = centreState(parts[1], effCfg(parts[1], q)); st.wasRun = true; st.view = 'res'; } }
  if (sp.has('static')) document.body.classList.add('static'); // no transitions or animations, for screenshots
  if (sp.has('pal')) setTimeout(() => { openPalette(); palQ = sp.get('pal'); renderPalette(); }, 80);
  if (['illustration', 'glyph', 'tile'].includes(sp.get('icons'))) S.stripIcons = sp.get('icons');
  if (['none', 'banner', 'full'].includes(sp.get('home'))) S.homeBg = sp.get('home');
  if (['tag', 'cube', 'fleet'].includes(sp.get('asset'))) S.assetGlyph = sp.get('asset');
  if (sp.has('mxq')) mxFilter = sp.get('mxq');
  if (sp.has('mxtpl')) S.mxTpl = sp.get('mxtpl').split(',').filter(Boolean);
  if (sp.get('panel') === 'closed') panelState().open = false;
  if (sp.get('expand')) setTimeout(() => { S.mxOpen = { [sp.get('expand')]: true }; renderMain(); }, 40);
  if (sp.get('hover')) setTimeout(() => showHover(sp.get('hover')), 50);
  if (sp.get('pop')) setTimeout(() => { const b = $(`[data-a=${sp.get('pop')}]`); if (b) A[sp.get('pop')](b); }, 60);
}
if (!location.hash) location.hash = S.seen ? '#/home' : '#/about';
S.seen = true; save();
document.body.classList.add('boot'); // no transitions on the first paint (e.g. the mobile drawer)
render();
setTimeout(() => document.body.classList.remove('boot'), 300);
})();
