// The only script of the dashboard: it opens the event stream and copies values into the
// placeholders the server rendered. All formatting and all numbers come from the server
// (DashboardEvent, RowModel); all positions come from CSS (sse-live-page.css).
'use strict';

const root = document.documentElement;
const seqs = new Map();       // row key -> seq of the last event applied (the last event wins)
const statuses = new Map();   // row key -> last status, to show transitions on the state chart
// "reduce motion" (a setting of the system or the browser): values change without the split-flap turn and the flash
const calm = matchMedia('(prefers-reduced-motion: reduce)');

// text: [data-text=k] gets text[k], with a short split-flap turn when it changes; [data-title=k] gets it as its
// hover text
function texts(scope, text) {
  for (const [k, v] of Object.entries(text || {})) {
    for (const el of scope.querySelectorAll(`[data-title="${k}"]`)) el.title = v;
    for (const el of scope.querySelectorAll(`[data-text="${k}"]`)) {
      if (el.textContent !== v) {
        el.textContent = v;
        if (!calm.matches) {
          el.animate?.([{ transform: 'rotateX(90deg)' }, { transform: 'none' }], { duration: 200, easing: 'ease-out' });
        }
      }
    }
  }
}

// vars: --k on the element; null removes it and marks the element data-no-k
function vars(el, values) {
  for (const [k, v] of Object.entries(values || {})) {
    if (v === null || v === undefined) {
      el.style.removeProperty('--' + k);
      el.setAttribute('data-no-' + k, '');
    } else {
      el.style.setProperty('--' + k, v);
      el.removeAttribute('data-no-' + k);
    }
  }
}

function lane(box, id, text) {
  let el = box.querySelector(`[data-lane="${id}"]`);
  if (!el) {
    el = box.querySelector('template[data-lane]').content.firstElementChild.cloneNode(true);
    el.dataset.lane = id;
    texts(el, { laneName: text.planName, laneRoute: text.planRoute });
    box.append(el);
  }
  return el.querySelector('[data-lane-track]');
}

function upsert(ev) {
  const r = ev.row;
  if (ev.seq <= (seqs.get(r.key) ?? -1)) return;
  seqs.set(r.key, ev.seq);
  for (const box of document.querySelectorAll('[data-rows]')) {
    const host = box.dataset.rows === 'lanes' ? lane(box, r.lane, r.text) : box;
    let el = host.querySelector(`:scope > [data-key="${r.key}"]`);
    if (!el) {
      el = box.querySelector(':scope > template[data-row]').content.firstElementChild.cloneNode(true);
      el.dataset.key = r.key;
      host.prepend(el);
    }
    el.dataset.status = r.status;
    el.dataset.phase = r.phase;
    texts(el, r.text);
    vars(el, r.vars);
  }
  const before = statuses.get(r.key);
  statuses.set(r.key, r.status);
  if (before && before !== r.status && !calm.matches) {
    document.querySelector(`#chart [data-status="${r.status}"]`)
      ?.animate([{ opacity: 0.25 }, { opacity: 1 }], { duration: 500 });
  }
}

function evict(key) {
  seqs.delete(key);
  statuses.delete(key);
  for (const el of document.querySelectorAll(`[data-key="${key}"]`)) el.remove();
}

function summary(s) {
  for (const [status, n] of Object.entries(s.counts)) {
    const badge = document.querySelector(`#chart [data-count="${status}"]`);
    if (!badge) continue;
    const t = badge.querySelector('text');
    if (t.textContent !== String(n)) t.textContent = n;
    badge.toggleAttribute('data-zero', n === 0);
  }
  texts(document, s.text);
  vars(root, s.vars);
}

function clock(c) {
  texts(document, c.text);
  vars(root, c.vars);
  freshness(c.text.buildId);
}

// The footer says whether this page is the version that runs now: every clock event carries the running build's id,
// the footer was rendered with its own (data-build). After a redeploy the stream reconnects to the new version.
const footer = document.querySelector('footer.info');
const fresh = footer?.querySelector('[data-fresh]');
function freshness(buildId) {
  if (!fresh || !buildId) return;
  const state = buildId === footer.dataset.build ? 'ok' : 'stale';
  if (fresh.dataset.fresh === state) return;
  fresh.dataset.fresh = state;
  fresh.querySelector('[data-fresh-text]').textContent = state === 'ok' ? 'up to date' : 'new version deployed · reload';
}
fresh?.addEventListener('click', e => {
  if (fresh.dataset.fresh === 'stale') { e.preventDefault(); location.reload(); }
});

// The time-range links keep the open view (#main, #scale, …): a query change would drop the fragment.
for (const a of document.querySelectorAll('a[data-keep-hash]')) {
  a.addEventListener('click', () => { a.href = a.href.split('#')[0] + location.hash; });
}

// The SSE session of this page: its id comes with the snapshot; the footer shows its numbers (sent with every clock
// event) and how to ask the sse-app for its status: POST /sse-live-page with session=<id>.
function session(id) {
  if (!id || !footer) return;
  footer.dataset.session = id;
  for (const el of footer.querySelectorAll('[data-sse]')) el.hidden = false;
  const curl = footer.querySelector('[data-session-curl]');
  if (curl) curl.textContent = `curl -s -X POST '${location.origin}${document.body.dataset.page}?session=${id}' | jq`;
}

function snapshot(s) {
  session(s.session);
  const keep = new Set(s.rows.map(e => e.row.key));
  for (const el of document.querySelectorAll('[data-key]')) {
    if (!keep.has(el.dataset.key)) evict(el.dataset.key);
  }
  seqs.clear();               // the server may have restarted: its seq starts again
  clock(s.clock);
  summary(s.summary);
  // oldest due first: each new row goes on top, so the newest is on top
  const due = e => Date.parse(e.execution.scheduledAt);
  for (const e of s.rows.slice().sort((a, b) => due(a) - due(b))) upsert(e);
}

const conn = document.querySelector('[data-conn]');
function connection(state) {
  conn.dataset.conn = state;
  conn.textContent = state;
}

const source = new EventSource(document.body.dataset.events);
source.onopen = () => connection('live');
source.onerror = () => { connection('reconnecting'); if (fresh?.dataset.fresh === 'ok') fresh.dataset.fresh = 'unknown'; };
source.addEventListener('snapshot', e => snapshot(JSON.parse(e.data)));
source.addEventListener('execution', e => upsert(JSON.parse(e.data)));
source.addEventListener('evicted', e => evict(JSON.parse(e.data).key));
source.addEventListener('summary', e => summary(JSON.parse(e.data)));
source.addEventListener('clock', e => clock(JSON.parse(e.data)));
