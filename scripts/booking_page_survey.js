/*
 * The booking page survey (docs/sit-seed.md, "Booking from the UI"): what OREO's new trade page has for each request
 * field, so that a seed trade can be booked from the page with the values of its case file.
 *
 * Paste it into the DevTools console of the new trade page (or keep it as a DevTools snippet), then:
 *
 *   survey.page()   on each tab of the booking form (Basic, Advanced UDF, ...), before filling anything: its labels and
 *                   the test IDs of their controls
 *   (book a trade by hand: each request the page sends under /trades is recorded as it goes)
 *   survey.save()   downloads booking-page-survey.json, for legacy_trade_payload.py --survey <the file>
 *
 * It never records a value: labels, test IDs, control kinds, and of each request its path (a segment with 3 digits
 * or more as {id}) and its fields' names and types; an element of a list with a "key" (a UDF) is named by its key.
 * The file still names the page's fields: keep it on the company machine or in the scratchpad, never in a commit.
 */
(() => {
  const data = { survey: 1, at: new Date().toISOString().slice(0, 10), tabs: [], labels: [], controls: {}, requests: {} };
  const visible = e => !!(e.offsetParent || e.getClientRects().length);
  const text = e => (e && e.textContent || '').replace(/\s+/g, ' ').trim().slice(0, 80);
  // A label's text without the controls in it (a label may hold its control, and a control its value)
  const labelText = l => {
    if (!l) return '';
    const c = l.cloneNode(true);
    c.querySelectorAll('input, select, textarea, [role], [data-testid]').forEach(x => x.remove());
    return text(c);
  };
  // A label's or a control's form item: the nearest above it inside the form; a label's field is that, else its parent
  const item = (e, root) => {
    const b = e.parentElement && e.parentElement.closest('[class*="form-item" i], [class*="formitem" i], ' +
      '[class*="field" i]');
    return b && b !== root && root.contains(b) ? b : null;
  };
  const box = (e, root) => item(e, root) || e.parentElement;
  const labelIn = b => b && b.querySelector('label, [class*="label" i]:not(input):not(select):not(textarea)');
  const kind = e => !e ? '' : [e.tagName.toLowerCase(), e.getAttribute('role'), e.getAttribute('type')]
    .filter(Boolean).join(':');
  const control = b => b && b.querySelector('input, select, textarea, [role="combobox"], [role="switch"], ' +
    '[role="checkbox"], [role="radiogroup"], [role="radio"], [role="spinbutton"], [contenteditable="true"]');

  // The booking form only: the lowest element holding its counterparty and its Book button (never the blotter behind)
  function form() {
    const a = document.querySelector('[data-testid="create-trade-counterparty-combobox"]');
    const b = document.querySelector('[data-testid="create-trade-book-btn"]');
    if (!a || !b) return null;
    let root = a;
    while (root && !root.contains(b)) root = root.parentElement;
    return root;
  }

  function page() {
    const root = form();
    if (!root) {
      console.warn('survey: no booking form here (no create-trade-counterparty-combobox and create-trade-book-btn):' +
        ' open the new trade page first');
      return;
    }
    const tab = text(root.querySelector('[role="tab"][aria-selected="true"]')) ||
      text(document.querySelector('[role="tab"][aria-selected="true"]')) || '(no tab)';
    if (!data.tabs.includes(tab)) data.tabs.push(tab);
    let labels = 0, controls = 0;
    for (const l of root.querySelectorAll('label, [class*="label" i]')) {
      const label = labelText(l);
      if (!visible(l) || !label || l.querySelector('label, [class*="label" i]') ||
          data.labels.some(x => x.tab === tab && x.label === label)) continue;
      const b = box(l, root), c = control(b), around = b.closest('[data-testid]');
      const inside = [...b.querySelectorAll('[data-testid]')].map(x => x.dataset.testid);
      const ids = inside.length ? [...new Set(inside)] : around && around !== root && root.contains(around) &&
        around.querySelectorAll('label, [class*="label" i]').length <= 1 ? [around.dataset.testid] : [];
      data.labels.push({ tab, label, control: kind(c), hint: (c && c.getAttribute('placeholder')) || '', testIds: ids });
      labels++;
    }
    for (const e of root.querySelectorAll('[data-testid]')) {
      const id = e.dataset.testid;
      if (!visible(e) || data.controls[id]) continue;
      const inner = e.querySelectorAll('input, select, textarea, [role]');
      const own = e.matches('input, select, textarea, button, [role]') ? e : inner.length === 1 ? inner[0] : e;
      const b = item(e, root);
      data.controls[id] = { tab, control: kind(own), hint: own.getAttribute('placeholder') || '',
        label: (b && labelText(labelIn(b))) || own.getAttribute('aria-label') ||
          (own.tagName === 'BUTTON' ? text(own) : '') };
      controls++;
    }
    console.log(`survey: tab ${tab}: ${labels} label(s), ${controls} control(s) with a test ID; ` +
      `${data.labels.filter(x => x.tab === tab && !x.testIds.length).length} label(s) whose control has none`);
    console.table(data.labels.filter(x => x.tab === tab).map(x => ({ label: x.label, control: x.control,
      testIds: x.testIds.join(' ') })));
  }

  // ── Requests: their fields' names and types, never a value ─────────────────────────────────────────────────────

  function shape(v, path, out) {
    if (Array.isArray(v)) {
      if (!v.length) out[path + '[]'] = 'empty list';
      v.forEach(e => shape(e, e && typeof e === 'object' && typeof e.key === 'string'
        ? `${path}[key=${e.key}]` : `${path}[]`, out));
    } else if (v && typeof v === 'object') {
      const keys = Object.keys(v);
      if (!keys.length) out[path] = 'empty object';
      keys.forEach(k => shape(v[k], path ? `${path}.${k}` : k, out));
    } else {
      out[path] = v === null ? 'null' : v === '' ? 'empty string' : typeof v;
    }
  }

  async function partFields(name, part, out) {
    const raw = typeof part === 'string' ? part : /json|^$/.test(part.type || '') ? await part.text() : null;
    try {
      if (raw === null) throw 0;
      shape(JSON.parse(raw), name, out);
    } catch {
      out[name || '(body)'] = typeof part === 'string' ? 'string' : 'file';
    }
  }

  async function fieldsOf(body) {
    const out = {};
    if (body instanceof FormData) {
      for (const [name, part] of body.entries()) await partFields(name, part, out);
    } else if (typeof body === 'string' || body instanceof Blob) {
      await partFields('', body, out);
    } else if (body != null) {
      out['(body)'] = Object.prototype.toString.call(body);
    }
    return out;
  }

  function pathOf(url) {
    try {
      const u = new URL(url, location.href);
      if (!u.pathname.includes('/trades')) return null;
      const action = u.searchParams.get('tradeAction');
      return u.pathname.split('/').map(s => /\d{3,}/.test(s) ? '{id}' : s).join('/') +
        (action ? `?tradeAction=${action}` : '');
    } catch {
      return null;
    }
  }

  async function record(method, url, body) {
    const path = pathOf(url);
    if (!path || /^(GET|HEAD|OPTIONS)$/i.test(method)) return;
    const name = `${method.toUpperCase()} ${path}`;
    const seen = data.requests[name] || (data.requests[name] = { calls: 0, fields: {} });
    seen.calls++;
    Object.assign(seen.fields, await fieldsOf(body));
    console.log(`survey: recorded ${name} (${Object.keys(seen.fields).length} field(s))`);
  }

  if (!window.__bookingSurveyHooked) {
    window.__bookingSurveyHooked = true;
    const fetch0 = window.fetch;
    window.fetch = function (input, init) {
      const req = input instanceof Request ? input : null;
      const body = init && 'body' in init ? init.body : null;
      const method = (init && init.method) || (req && req.method) || 'GET';
      (body === null && req && !/^(GET|HEAD)$/i.test(method)
        ? (/multipart\/form-data/i.test(req.headers.get('content-type') || '') ? req.clone().formData()
          : req.clone().text()).then(b => record(method, req.url, b))
        : record(method, req ? req.url : String(input), body)).catch(e => console.warn('survey:', e));
      return fetch0.apply(this, arguments);
    };
    const open0 = XMLHttpRequest.prototype.open, send0 = XMLHttpRequest.prototype.send;
    XMLHttpRequest.prototype.open = function (method, url) {
      this.__survey = [method, url];
      return open0.apply(this, arguments);
    };
    XMLHttpRequest.prototype.send = function (body) {
      if (this.__survey) record(this.__survey[0], this.__survey[1], body).catch(e => console.warn('survey:', e));
      return send0.apply(this, arguments);
    };
  }

  function save() {
    const a = document.createElement('a');
    a.href = URL.createObjectURL(new Blob([JSON.stringify(data, null, 2)], { type: 'application/json' }));
    a.download = 'booking-page-survey.json';
    a.click();
    console.log(`survey: saved ${data.tabs.length} tab(s), ${data.labels.length} label(s), ` +
      `${Object.keys(data.requests).length} request(s)`);
  }

  window.survey = { page, save, data };
  console.log('survey: ready. survey.page() on each tab, book a trade by hand, then survey.save()');
})();
