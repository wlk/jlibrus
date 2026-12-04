// Bootstrap: language, login state, child switcher, navigation and routing.
import { api, logout, setUnauthorizedHandler } from './api.js';
import { h, mount, toast } from './dom.js';
import { applyStaticLabels, lang, onLangChosen, setLang, t } from './i18n.js';
import { dashboardPerChild, state, restoreChild, selectChild } from './state.js';
import { currentRoute, renderRoute, routes, supersedeRender } from './router.js';
import { renderLogin } from './views/login.js';
import { forgetEntryTypes } from './views/common.js';

const main = document.getElementById('main');
const nav = document.getElementById('nav');
const topbar = document.getElementById('topbar');
const childSelect = document.getElementById('child-select');
const menuToggle = document.getElementById('menu-toggle');

// Drops the offline API copies the service worker keeps: on the way out of a session (showLogin: logout, any 401)
// and on the way into one, so nobody is ever served the previous user's copies. The page deletes the caches itself,
// so this works without a controlling worker (after a hard reload) and can be awaited.
const API_CACHE_SUFFIX = '-api';

async function forgetCachedData() {
  if (!('caches' in window)) {
    return;
  }
  try {
    const names = await caches.keys();
    await Promise.all(names.filter((name) => name.endsWith(API_CACHE_SUFFIX)).map((name) => caches.delete(name)));
  } catch (e) {
    // cache storage unavailable (private mode): nothing was kept either
  }
}

// The copies are gone before the first request of the new session can be cached, so the clear cannot remove them.
async function onLoggedIn() {
  await forgetCachedData();
  start();
}

function showLogin() {
  supersedeRender();
  forgetCachedData();
  forgetEntryTypes();
  topbar.hidden = true;
  nav.hidden = true;
  renderLogin(main, onLoggedIn);
}

function buildNav() {
  const active = currentRoute().name;
  mount(nav,
    routes().map(([name]) => h('a', { href: '#/' + name, class: name === active ? 'active' : '' }, t(name))),
    h('a', { href: '#', on: { click: onLogout } }, t('logout')));
}

async function onLogout(event) {
  event.preventDefault();
  try {
    await logout();
  } catch (error) {
    // the session could not be ended (offline): say so and stay, instead of pretending to be logged out
    toast(`${t('error')}: ${error.message || error}`);
    return;
  }
  showLogin();
}

// Also rebuilt on every route change: the combined dashboard shows every child, so the switcher is hidden there, and
// a link of that dashboard may have picked another child.
function buildChildSelect() {
  mount(childSelect, state.children.map((c) =>
    h('option', { value: c.id, selected: c.id === state.childId }, c.className ? `${c.name} (${c.className})` : c.name)));
  childSelect.hidden = state.children.length < 2 || (currentRoute().name === 'dashboard' && !dashboardPerChild());
}

async function start() {
  try {
    await api.get('/api/auth/me');
  } catch (e) {
    if (e.status !== 401) {
      // no answer (offline, server down): say so instead of leaving an empty page; on 401 the login screen is up
      mount(main, h('div', { class: 'card' },
        h('p', {}, `${t('error')}: ${e.message || e}`),
        h('button', { on: { click: start } }, t('retry'))));
    }
    return;
  }
  const [children, preferences, modules] = await Promise.allSettled(
    [api.get('/api/children'), api.get('/api/preferences'), api.get('/api/modules')]);
  if ([children, preferences, modules].some((r) => r.status === 'rejected' && r.reason.status === 401)) {
    // the session ended between the requests: the login screen is already up
    return;
  }
  showPreferences(preferences);
  topbar.hidden = false;
  nav.hidden = false;
  // modules unknown (no answer): nothing is hidden, a switched-off screen then says so when opened
  state.modules = modules.status === 'fulfilled' ? modules.value : null;
  state.children = children.status === 'fulfilled' ? children.value : [];
  if (children.status === 'rejected') {
    toast(t('error') + ': ' + (children.reason.message || children.reason));
  }
  restoreChild();
  buildChildSelect();
  buildNav();
  if (!state.childId && currentRoute().name !== 'settings') {
    supersedeRender();
    mount(main, h('div', { class: 'card' }, t('noChildren')));
    return;
  }
  renderRoute(main);
}

// The language and dashboard layout chosen in settings, shown before anything of the session is drawn. Without an
// answer this browser's copy of the language stays and the dashboard shows every child (the worker keeps no older
// copy of the preferences, see sw.js).
function showPreferences(preferences) {
  if (preferences.status === 'fulfilled') {
    setLang(preferences.value.language);
    applyStaticLabels();
    state.dashboard = preferences.value.dashboard;
  }
}

function closeMenuOnMobile() {
  if (window.matchMedia('(max-width: 760px)').matches) {
    nav.classList.add('closed');
    menuToggle.setAttribute('aria-expanded', 'false');
  }
}

setLang(lang());
applyStaticLabels();
setUnauthorizedHandler(showLogin);
closeMenuOnMobile();

// A save that answers after the session ended (Sign out while saving) leaves the login screen alone; the next start
// reads the stored language anyway.
onLangChosen(() => {
  applyStaticLabels();
  if (topbar.hidden) {
    return;
  }
  buildNav();
  renderRoute(main);
});

childSelect.addEventListener('change', () => {
  selectChild(childSelect.value);
  renderRoute(main);
});

menuToggle.addEventListener('click', () => {
  const closed = nav.classList.toggle('closed');
  menuToggle.setAttribute('aria-expanded', String(!closed));
});

window.addEventListener('hashchange', () => {
  buildChildSelect();
  buildNav();
  closeMenuOnMobile();
  renderRoute(main);
});

window.addEventListener('offline', () => toast(t('offline')));

if ('serviceWorker' in navigator) {
  navigator.serviceWorker.register('/sw.js').catch(() => {
    // the app works without offline support
  });
}

start();
