// Hash router: #/<view>/<params...>. Each view module exports render(container, params).
import { h, mount } from './dom.js';
import { t } from './i18n.js';
import { ApiError } from './api.js';
import * as dashboard from './views/dashboard.js';
import * as grades from './views/grades.js';
import * as attendance from './views/attendance.js';
import * as timetable from './views/timetable.js';
import * as calendar from './views/calendar.js';
import * as homework from './views/homework.js';
import * as messages from './views/messages.js';
import * as announcements from './views/announcements.js';
import * as behaviour from './views/behaviour.js';
import * as settings from './views/settings.js';
import { CALENDAR_MODULES, moduleOn } from './state.js';

// [name, view, Librus modules it shows]: a view whose modules are all switched off is neither listed nor opened.
// Dashboard and settings show no module of their own.
const ALL_ROUTES = [
  ['dashboard', dashboard, []], ['grades', grades, ['GRADES', 'DESCRIPTIVE_GRADES']],
  ['attendance', attendance, ['ATTENDANCE', 'JUSTIFICATIONS']], ['timetable', timetable, ['TIMETABLE']],
  ['calendar', calendar, CALENDAR_MODULES], ['homework', homework, ['HOMEWORK']], ['messages', messages, ['MESSAGES']],
  ['announcements', announcements, ['ANNOUNCEMENTS']], ['behaviour', behaviour, ['NOTES', 'BEHAVIOUR']],
  ['settings', settings, []]
];

const VIEWS = Object.fromEntries(ALL_ROUTES.map(([name, view]) => [name, view]));

/** [name, view] of every view the switched-on modules allow, in menu order. */
export function routes() {
  return ALL_ROUTES.filter(([, , modules]) => modules.length === 0 || moduleOn(...modules));
}

// A part that is not valid percent-encoding ("%") stays as typed: the view then treats it like any unknown parameter.
function decodePart(part) {
  try {
    return decodeURIComponent(part);
  } catch (e) {
    return part;
  }
}

export function currentRoute() {
  const parts = location.hash.replace(/^#\/?/, '').split('/').filter(Boolean).map(decodePart);
  const name = routes().some(([route]) => route === parts[0]) ? parts[0] : 'dashboard';
  return { name, params: parts.slice(1) };
}

// Librus does not offer the module to this account, or this installation switched it off.
const MODULE_ERRORS = ['librus_module_unavailable', 'module_switched_off'];

// Number of the newest render; an older one still waiting for the API must not show its result.
let latest = 0;

/** Makes every render in flight stale, e.g. before the login screen replaces the view. */
export function supersedeRender() {
  latest += 1;
}

function errorCard(error) {
  return h('div', { class: 'card error' },
    h('strong', {}, t('error') + ': '),
    MODULE_ERRORS.includes(error.code) ? t('moduleUnavailable') : (error.message || String(error)));
}

// Each render fills its own element, shown only if no newer render started meanwhile; later re-renders of a
// superseded view (after an action) then land in a detached element instead of over the current view.
export async function renderRoute(container) {
  supersedeRender();
  const render = latest;
  const { name, params } = currentRoute();
  const view = h('div', { class: 'view' });
  mount(container, h('p', { class: 'muted' }, t('loading')));
  try {
    await VIEWS[name].render(view, params);
  } catch (error) {
    if (render !== latest || (error instanceof ApiError && error.status === 401)) return;
    mount(view, errorCard(error));
  }
  if (render !== latest) return;
  mount(container, view);
  container.focus({ preventScroll: true });
}
