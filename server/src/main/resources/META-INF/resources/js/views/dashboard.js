import { api } from '../api.js';
import { empty, fmtDate, fmtDateTime, fmtTime, h, mount } from '../dom.js';
import { lang, t } from '../i18n.js';
import { CALENDAR_MODULES, childPath, dashboardPerChild, moduleOn, selectChild } from '../state.js';
import { agendaItem, entryTypes, statusChip, typeLabel } from './common.js';

// Every child on one screen (GET /api/dashboard), unless split per child in settings: then the child picked in
// the switcher. Cards of switched-off modules are left out, not shown empty.
export function render(container) {
  return dashboardPerChild() ? renderChild(container) : renderFamily(container);
}

async function renderChild(container) {
  const [data] = await Promise.all([api.get(childPath('/dashboard')), entryTypes()]);
  const tiles = [
    moduleOn('LUCKY_NUMBER') ? h('div', { class: 'card' },
      h('h3', {}, t('luckyNumber')),
      h('div', { class: 'big' }, data.luckyNumber ? String(data.luckyNumber.number) : '–'),
      data.luckyNumber ? h('div', { class: 'muted small' }, fmtDate(data.luckyNumber.day)) : null) : null,
    moduleOn('MESSAGES') ? h('div', { class: 'card' },
      h('h3', {}, t('unread')),
      h('div', { class: 'big' }, unreadText(data.unreadMessages)),
      h('a', { href: '#/messages' }, t('messages'))) : null
  ].filter(Boolean);

  mount(container,
    h('h1', {}, data.child.name, h('span', { class: 'muted small' }, ` ${data.child.className} · ${data.child.school}`)),
    tiles.length ? h('div', { class: 'grid' }, tiles) : null,
    moduleOn('TIMETABLE') ? h('div', { class: 'card' },
      h('h2', {}, lessonsTitle(data.lessonsDay, data.today)), lessonsTable(data.lessons)) : null,
    upcomingCard(data.upcoming.map((item) => agendaItem(item, lang()))),
    recentCard(data.recent.map((entry) => recentItem(entry, null))));
}

async function renderFamily(container) {
  const [data] = await Promise.all([api.get('/api/dashboard'), entryTypes()]);
  // items name their child only when there is more than one to tell apart
  const names = new Map(data.children.map((part) => [part.child.id, part.child.name]));
  const childName = (id) => (names.size > 1 ? names.get(id) : null);

  mount(container,
    h('h1', {}, t('dashboard')),
    data.children.length ? h('div', { class: 'grid children' }, data.children.map((part) => childCard(part, data.today))) : null,
    upcomingCard(data.upcoming.map((u) => agendaItem(u.item, lang(), childName(u.childId)))),
    recentCard(data.recent.map((entry) => recentItem(entry, childName(entry.childId)))));
}

// One child's part of the combined dashboard: its lucky number, unread messages and day of lessons, or why it
// could not be read.
function childCard(part, today) {
  const { child } = part;
  return h('div', { class: 'card' },
    h('h2', {}, child.name, child.className ? h('span', { class: 'muted small' }, ` ${child.className} · ${child.school}`) : null),
    part.error ? h('p', { class: 'error small' }, `${t('error')}: ${part.error}`) : [
      childFacts(part),
      moduleOn('TIMETABLE') ? [h('h3', {}, lessonsTitle(part.lessonsDay, today)), lessonsTable(part.lessons)] : null
    ]);
}

function childFacts(part) {
  const facts = [
    moduleOn('LUCKY_NUMBER') ? h('span', {}, `${t('luckyNumber')}: `,
      h('strong', {}, part.luckyNumber ? String(part.luckyNumber.number) : '–'),
      part.luckyNumber ? h('span', { class: 'muted' }, ` (${fmtDate(part.luckyNumber.day)})`) : null) : null,
    // messages are read per child: the link opens them for this one
    moduleOn('MESSAGES') ? h('a', { href: '#/messages', on: { click: () => selectChild(part.child.id) } },
      `${t('unread')}: `, h('strong', {}, unreadText(part.unreadMessages))) : null
  ].filter(Boolean);
  return facts.length ? h('div', { class: 'row small facts' }, facts) : null;
}

function unreadText(count) {
  return count === null ? '–' : String(count);
}

function lessonsTitle(lessonsDay, today) {
  const day = lessonsDay === today ? t('today') : fmtDate(lessonsDay, { weekday: 'long', day: 'numeric', month: 'long' });
  return `${t('lessonsOn')}: ${day}`;
}

function lessonsTable(lessons) {
  return lessons.length === 0 ? empty(t('nothing')) : h('table', {}, h('tbody', {}, lessons.map(lessonRow)));
}

function upcomingCard(items) {
  return moduleOn(...CALENDAR_MODULES) ? listCard(t('upcoming'), items) : null;
}

function recentCard(items) {
  return listCard(t('recent'), items);
}

function listCard(title, items) {
  return h('div', { class: 'card' },
    h('h2', {}, title),
    items.length === 0 ? empty(t('nothing')) : h('ul', { class: 'list' }, items));
}

function lessonRow(lesson) {
  return h('tr', { class: 'status-' + lesson.status },
    h('td', {}, String(lesson.lessonNo)),
    h('td', { class: 'muted' }, `${fmtTime(lesson.from)}–${fmtTime(lesson.to)}`),
    h('td', {}, lesson.subject, ' ', statusChip(lesson.status)),
    h('td', { class: 'muted small' }, lesson.room || ''));
}

function recentItem(entry, childName) {
  return h('li', {},
    h('div', { class: 'row' },
      childName ? h('span', { class: 'chip child' }, childName) : null,
      h('span', { class: 'chip' }, typeLabel(entry.type, lang())),
      h('strong', {}, entry.title),
      h('span', { class: 'spacer' }),
      h('span', { class: 'muted small' }, fmtDateTime(entry.noticedAt))),
    entry.detail ? h('div', { class: 'muted small' }, entry.detail) : null,
    entry.author ? h('div', { class: 'muted small' }, entry.author) : null);
}
