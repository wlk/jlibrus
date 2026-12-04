// App state: the selected child (remembered per browser), the Librus modules that are on, the dashboard layout and
// the current route (the URL hash). Imports no views, so views may import it without a cycle through the router.
const KEY = 'jlibrus.child';

export const state = {
  children: [],
  childId: null,
  // ids of the Librus modules that are on (GET /api/modules); null until known, when nothing is hidden
  modules: null,
  // how the dashboard shows the children (GET /api/preferences): 'combined' (every child together) or 'per_child'
  dashboard: 'combined'
};

// Whether the dashboard shows one child at a time, the one picked in the switcher.
export function dashboardPerChild() {
  return state.dashboard === 'per_child';
}

// Modules with dated entries, shown in the calendar: the server's LibrusModule.calendarModules().
export const CALENDAR_MODULES = ['TIMETABLE', 'EVENTS', 'HOMEWORK', 'PARENT_MEETINGS', 'FREE_DAYS', 'TEACHER_ABSENCES',
  'SCHOOL_TRIPS'];

// Whether at least one of the given Librus modules is on; a screen of modules that are all off is not shown.
export function moduleOn(...modules) {
  return state.modules === null || modules.some((m) => state.modules.includes(m));
}

export function selectChild(id) {
  state.childId = id;
  try {
    localStorage.setItem(KEY, id);
  } catch (e) {
    // storage unavailable: selection lasts for this page only
  }
}

export function restoreChild() {
  let saved = null;
  try {
    saved = localStorage.getItem(KEY);
  } catch (e) {
    saved = null;
  }
  const known = state.children.find((c) => c.id === saved);
  state.childId = known ? known.id : (state.children[0] ? state.children[0].id : null);
}

export function childPath(suffix) {
  return `/api/children/${encodeURIComponent(state.childId)}${suffix}`;
}

// Navigates to #/<path>; the router renders on the resulting hashchange.
export function go(path) {
  location.hash = '#/' + path;
}
