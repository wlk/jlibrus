// Bootstrap: language, login state, child switcher, navigation and routing.
import { api, logout, setUnauthorizedHandler } from './api.js';
import { h, mount, toast } from './dom.js';
import { applyStaticLabels, lang, setLang, t } from './i18n.js';
import { state, restoreChild, selectChild } from './state.js';
import { ROUTES, currentRoute, renderRoute, supersedeRender } from './router.js';
import { renderLogin } from './views/login.js';
import { forgetEntryTypes } from './views/common.js';

const main = document.getElementById('main');
const nav = document.getElementById('nav');
const topbar = document.getElementById('topbar');
const childSelect = document.getElementById('child-select');
const langSelect = document.getElementById('lang-select');
const menuToggle = document.getElementById('menu-toggle');

// Asks the service worker to drop its offline API copies: on the way out of a session (showLogin: logout, any 401)
// and on the way into one, so nobody is ever served the previous user's copies. The active worker is asked, not the
// controller: after a hard reload the page has no controller, but the worker and its cache are still there.
function forgetCachedData() {
  if (!navigator.serviceWorker) {
    return;
  }
  navigator.serviceWorker.ready
    .then((registration) => registration.active && registration.active.postMessage('logout'))
    .catch(() => {});
}

function onLoggedIn() {
  forgetCachedData();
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
    ROUTES.map(([name]) => h('a', { href: '#/' + name, class: name === active ? 'active' : '' }, t(name))),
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

function buildChildSelect() {
  mount(childSelect, state.children.map((c) =>
    h('option', { value: c.id, selected: c.id === state.childId }, c.className ? `${c.name} (${c.className})` : c.name)));
  childSelect.hidden = state.children.length < 2;
}

async function start() {
  try {
    await api.get('/api/auth/me');
  } catch (e) {
    return;
  }
  topbar.hidden = false;
  nav.hidden = false;
  try {
    state.children = await api.get('/api/children');
  } catch (e) {
    if (e.status === 401) {
      // the session ended between the two requests: the login screen is already up
      return;
    }
    state.children = [];
    toast(t('error') + ': ' + (e.message || e));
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

function closeMenuOnMobile() {
  if (window.matchMedia('(max-width: 760px)').matches) {
    nav.classList.add('closed');
    menuToggle.setAttribute('aria-expanded', 'false');
  }
}

setLang(lang());
langSelect.value = lang();
applyStaticLabels();
setUnauthorizedHandler(showLogin);
closeMenuOnMobile();

langSelect.addEventListener('change', () => {
  setLang(langSelect.value);
  applyStaticLabels();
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
