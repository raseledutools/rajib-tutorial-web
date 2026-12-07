(function () {
  'use strict';
  if (window.top !== window.self) return;
  const existing = document.getElementById('alapx-host');
  if (existing) { if (existing.__toggle) existing.__toggle(); return; }

  const NATIVE = !!(window.AlapBridge && window.AlapBridge.isNative && window.AlapBridge.isNative());
  const needWeb = () => { try { if (NATIVE) window.AlapBridge.needWeb(); } catch (e) {} };

  /* ---------- debug log + WebRTC tracking + forced desktop layout ---------- */
  const dbgLog = (window.__alapxLog = window.__alapxLog || []);
  let lastDbg = '';
  const dbg = m => { try { if (m === lastDbg) return; lastDbg = m; dbgLog.push(new Date().toTimeString().slice(0, 8) + ' ' + m); if (dbgLog.length > 160) dbgLog.shift(); } catch (e) {} };
  // flight recorder: what the page does when a call is (or is not) started — taps, errors, requests, signalling
  try {
    if (!window.__alapxWatch) {
      window.__alapxWatch = true;
      const brief = e => { try { const t = e.target, oc = t.closest && t.closest('[onclick]'); return (t.tagName || '') + '.' + String(t.className && t.className.baseVal !== undefined ? t.className.baseVal : (t.className || '')).slice(0, 30) + (oc ? ' onclick=' + String(oc.getAttribute('onclick')).slice(0, 60) : ''); } catch (x) { return '?'; } };
      ['pointerdown', 'click'].forEach(tp => document.addEventListener(tp, e => {
        if (e.target && e.target.closest && e.target.closest('#alapx-host')) return;
        dbg('EV ' + tp + (e.isTrusted ? ' TRUSTED ' : ' script ') + brief(e));
      }, true));
      window.addEventListener('error', e => dbg('JS error: ' + e.message + ' @' + String(e.filename || '').split('/').pop() + ':' + e.lineno));
      window.addEventListener('unhandledrejection', e => dbg('promise rejected: ' + String(e.reason && (e.reason.name || e.reason.message || e.reason)).slice(0, 100)));
      const of = window.fetch;
      if (of) window.fetch = function (u) { try { dbg('fetch ' + String((u && u.url) || u).replace(/\?.*/, '').slice(-70)); } catch (x) {} return of.apply(this, arguments); };
      const xo = XMLHttpRequest.prototype.open;
      XMLHttpRequest.prototype.open = function (m, u) { try { dbg('xhr ' + m + ' ' + String(u).replace(/\?.*/, '').slice(-70)); } catch (x) {} return xo.apply(this, arguments); };
      const ws = WebSocket.prototype.send;
      WebSocket.prototype.send = function (d) { try { if (typeof d === 'string') dbg('ws send ' + d.slice(0, 50).replace(/\s+/g, ' ')); } catch (x) {} return ws.apply(this, arguments); };
    }
  } catch (e) {}
  try {
    const RPC = window.RTCPeerConnection;
    if (RPC && !RPC.__alapx) {
      const pcs = (window.__alapxPcs = []);
      const W = function (...a) {
        const pc = new RPC(...a); pcs.push(pc);
        try {
          const c = a[0] || {};
          dbg('RTCPeerConnection created servers=' + JSON.stringify((c.iceServers || []).map(x => x.urls)).slice(0, 200) + ' policy=' + (c.iceTransportPolicy || 'all'));
          pc.addEventListener('icecandidate', e => { const k = e.candidate ? String(e.candidate.candidate).split(' ') : null; dbg('ice cand ' + (k ? k[2] + ' ' + k[7] : 'END')); });
          pc.addEventListener('icecandidateerror', e => dbg('ice error ' + e.errorCode + ' ' + String(e.errorText).slice(0, 50) + ' ' + String(e.url).slice(0, 50)));
          pc.addEventListener('iceconnectionstatechange', () => dbg('ice -> ' + pc.iceConnectionState));
          pc.addEventListener('signalingstatechange', () => dbg('sig -> ' + pc.signalingState));
        } catch (e) {}
        return pc;
      };
      ['setLocalDescription', 'setRemoteDescription'].forEach(m => {
        const o = RPC.prototype[m];
        RPC.prototype[m] = function (d) { try { const x = (d && d.sdp) || ''; dbg(m + ' ' + (d && d.type) + ' sdp=' + x.length + ' cand=' + (x.match(/a=candidate/g) || []).length); } catch (e) {} return o.apply(this, arguments); };
      });
      W.prototype = RPC.prototype; W.__alapx = true; W.generateCertificate = RPC.generateCertificate;
      window.RTCPeerConnection = W;
      if (window.webkitRTCPeerConnection) window.webkitRTCPeerConnection = W;
    }
  } catch (e) {}
  try {
    const md = navigator.mediaDevices;
    if (md && !md.__alapx) {
      const og = md.getUserMedia.bind(md);
      md.__alapx = true;
      window.__alapxOrigGum = og;
      md.getUserMedia = function (c) {
        return og(c).then(st => { st.__t = Date.now(); (window.__alapxStreams = window.__alapxStreams || []).push(st); dbg('page opened the microphone'); return st; }, err => { dbg('page microphone ERROR ' + (err && err.name)); throw err; });
      };
    }
  } catch (e) {}
  const micLive = () => {
    try { const since = window.__alapxEngineStart || Infinity; return (window.__alapxStreams || []).some(st => (st.__t || 0) >= since && st.getAudioTracks().some(t => t.readyState === 'live')); } catch (e) { return false; }
  };
  // the page's own "Connecting... / Ringing..." call screen
  const callPhase = () => {
    try {
      const w = document.createTreeWalker(document.body, NodeFilter.SHOW_TEXT);
      let n;
      while ((n = w.nextNode())) {
        const t = (n.nodeValue || '').trim();
        if (t.length < 18 && /^(connecting|ringing|calling|dialing)\s*(\.{2,3}|…)?$/i.test(t)) {
          const p = n.parentElement;
          if (p && !p.closest('#alapx-host') && visible(p)) return t.toLowerCase().replace(/[^a-z]/g, '');
        }
      }
    } catch (e) {}
    return '';
  };
  const callUiVisible = () => !!callPhase();
  const pcActive = () => {
    try {
      const pcs = window.__alapxPcs || [];
      for (let i = pcs.length - 1; i >= 0; i--) if (pcs[i].signalingState === 'closed') pcs.splice(i, 1);
      return pcs.some(pc => pc.connectionState === 'connected' || pc.iceConnectionState === 'connected' || pc.iceConnectionState === 'completed');
    } catch (e) { return false; }
  };
  try {
    const m = document.querySelector('meta[name=viewport]') || document.head.appendChild(Object.assign(document.createElement('meta'), { name: 'viewport' }));
    m.setAttribute('content', 'width=1280');
  } catch (e) {}

  /* ---------- storage ---------- */
  const store = {
    get(k, d) {
      try { if (typeof GM_getValue === 'function') return GM_getValue(k, d); } catch (e) {}
      try { const v = localStorage.getItem('alapx_' + k); return v == null ? d : JSON.parse(v); } catch (e) { return d; }
    },
    set(k, v) {
      try { if (typeof GM_setValue === 'function') return GM_setValue(k, v); } catch (e) {}
      try { localStorage.setItem('alapx_' + k, JSON.stringify(v)); } catch (e) {}
    }
  };

  /* ---------- helpers ---------- */
  const sleep = ms => new Promise(r => setTimeout(r, ms));
  const visible = el => !!(el && (el.offsetWidth || el.offsetHeight || el.getClientRects().length));
  const q = sel => { try { return sel ? document.querySelector(sel) : null; } catch (e) { return null; } };
  const clsOf = el => (el.className && el.className.baseVal !== undefined) ? el.className.baseVal : (el.className || '');
  const sig = el => ((el.id || '') + ' ' + clsOf(el) + ' ' + (el.title || '') + ' ' + (el.getAttribute('aria-label') || '') + ' ' + (el.getAttribute('name') || '')).toLowerCase();

  const PHONE_RE = /(?:\+?88)?0?1[3-9]\d{8}/;

  function normalize(num) {
    let d = String(num).replace(/[^\d]/g, '');
    if (/^8801[3-9]\d{8}$/.test(d)) return d;
    if (/^01[3-9]\d{8}$/.test(d)) return '88' + d;
    if (/^1[3-9]\d{8}$/.test(d)) return '880' + d;
    return d;
  }
  function format(num, mode) {
    const n = normalize(num);
    if (!/^8801[3-9]\d{8}$/.test(n)) return n;
    if (mode === 'local') return '0' + n.slice(3);
    if (mode === 'plus') return '+' + n;
    return n;
  }

  /* ---------- contacts ---------- */
  // Google Contacts / Android export (contacts.csv)
  function csvRows(text) {
    const rows = []; let row = [], f = '', q = false;
    for (let i = 0; i < text.length; i++) {
      const c = text[i];
      if (q) {
        if (c === '"') { if (text[i + 1] === '"') { f += '"'; i++; } else q = false; } else f += c;
      } else if (c === '"') q = true;
      else if (c === ',') { row.push(f); f = ''; }
      else if (c === '\n') { row.push(f); rows.push(row); row = []; f = ''; }
      else if (c !== '\r') f += c;
    }
    if (f || row.length) { row.push(f); rows.push(row); }
    return rows;
  }
  function parseGoogleCsv(text) {
    const rows = csvRows(text.replace(/^\ufeff/, ''));
    const h = rows.shift().map(x => x.trim().toLowerCase());
    const col = n => h.indexOf(n);
    const nameCols = ['name prefix', 'first name', 'middle name', 'last name', 'name suffix'].map(col).filter(i => i >= 0);
    const org = col('organization name'), nick = col('nickname'), fileAs = col('file as');
    const phoneCols = h.map((x, i) => /^phone \d+ - value$/.test(x) ? i : -1).filter(i => i >= 0);
    const out = [];
    rows.forEach(r => {
      let name = nameCols.map(i => (r[i] || '').trim()).filter(Boolean).join(' ');
      name = name || (r[fileAs] || '').trim() || (r[nick] || '').trim() || (r[org] || '').trim();
      phoneCols.forEach(i => (r[i] || '').split(':::').forEach(v => {
        const n = normalize(v);
        if (n.replace(/\D/g, '').length >= 7) out.push({ name: name || n, number: n });
      }));
    });
    return out;
  }

  function parseImport(text) {
    const out = [];
    if (/BEGIN:VCARD/i.test(text)) {
      text.split(/BEGIN:VCARD/i).slice(1).forEach(card => {
        const fn = (card.match(/^FN[^:]*:(.+)$/im) || [])[1];
        const tels = [...card.matchAll(/^TEL[^:]*:(.+)$/gim)].map(m => m[1].trim());
        tels.forEach(t => out.push({ name: (fn || t).trim(), number: normalize(t) }));
      });
      return out;
    }
    if (/^\ufeff?"?First Name/i.test(text) && /Phone \d+ - Value/i.test(text)) return parseGoogleCsv(text);
    text.split(/\r?\n/).forEach(line => {
      line = line.trim();
      if (!line) return;
      const m = line.match(/\+?\d[\d\s-]{6,}\d/);
      if (!m) return;
      const name = line.replace(m[0], '').replace(/[,;"\t]+/g, ' ').replace(/\s+/g, ' ').trim();
      out.push({ name: name || m[0].trim(), number: normalize(m[0]) });
    });
    return out;
  }

  function scanPage() {
    const found = [];
    document.querySelectorAll('[onclick*="contactClicked"]').forEach(el => {
      if (el.closest('#alapx-host')) return;
      const m = (el.getAttribute('onclick') || '').match(/contactClicked\(\s*['"]([^'"]+)['"]/);
      if (!m) return;
      const nm = el.querySelector('h6 span, h6');
      const name = ((nm && nm.textContent) || '').trim() || m[1];
      found.push({ name, number: normalize(m[1]) });
    });
    return found;
  }

  // Alap এর Contact ট্যাব একবার খুললে তবেই list তৈরি হয়
  function loadAlapContacts() {
    const b = [...document.querySelectorAll('.contactBtn')].find(visible) || document.querySelector('.contactBtn');
    if (b) b.click();
  }

  let nativeCache = null;
  function nativeContacts(force) {
    if (nativeCache && !force) return nativeCache;
    nativeCache = [];
    try {
      if (window.AlapBridge && window.AlapBridge.getContacts) {
        nativeCache = JSON.parse(window.AlapBridge.getContacts() || '[]')
          .map(c => ({ name: String(c.name || c.number || '').trim(), number: normalize(c.number) }))
          .filter(c => c.number);
      }
    } catch (e) {}
    return nativeCache;
  }
  window.__alapxRefresh = () => { nativeContacts(true); render(); };

  function allContacts() {
    const map = new Map();
    [...nativeContacts(), ...store.get('imported', []), ...scanPage()].forEach(c => {
      if (!c.number) return;
      const old = map.get(c.number);
      if (!old || (old.name === old.number && c.name !== c.number)) map.set(c.number, c);
    });
    return [...map.values()].sort((a, b) => a.name.localeCompare(b.name, 'bn'));
  }

  /* ---------- dialing ---------- */
  function openDialer() {
    const t = NATIVE ? null : q(store.get('selOpen', ''));
    if (t && visible(t)) { t.click(); return; }
    const all = [...document.querySelectorAll('button.dialBtn,.dialBtn,.mob-dialBtn')].filter(e => !e.closest('#alapx-host'));
    const b = all.find(visible) || (NATIVE ? all[0] : null);
    if (b) { b.click(); dbg('dialBtn click' + (visible(b) ? '' : ' (hidden)')); }
    if (NATIVE) {
      try {   // the desktop layout has no dialer button: open the dialpad modal directly
        const m = document.getElementById('dialerShowingModal');
        if (m && !visible(m)) {
          const $j = window.jQuery || window.$;
          if ($j && $j.fn && $j.fn.modal) { $j(m).modal('show'); dbg('modal show()'); }
          else { m.classList.add('show', 'in'); m.style.display = 'block'; dbg('modal forced'); }
        }
      } catch (e) { dbg('modal err ' + e); }
    }
    if (b) return;
    const c = [...document.querySelectorAll('button,a,li,div,span,i')]
      .find(e => visible(e) && !e.closest('#alapx-host') && /dial|keypad|numpad/.test(sig(e)));
    if (c) c.click();
  }

  function findDialInput() {
    const c = (NATIVE ? null : q(store.get('selInput', ''))) || document.getElementById('telNumber');
    if (c && (visible(c) || NATIVE) && (!NATIVE || /^(INPUT|TEXTAREA)$/.test(c.tagName))) return c;
    return [...document.querySelectorAll('input')].find(i => visible(i) && !i.closest('#alapx-host') &&
      (i.type === 'tel' || /tel|dial|phone|number/.test(sig(i))) && !/search/.test(sig(i))) || null;
  }

  function findCallBtn() {
    const c = (NATIVE ? null : q(store.get('selCall', ''))) || document.querySelector('#dialerShowingModal .dialNow') || (NATIVE ? document.querySelector('.dialNow') : null);
    return c && (visible(c) || NATIVE) ? c : null;
  }

  function setValue(inp, v) {
    try {
      const isIn = inp instanceof HTMLInputElement, isTa = inp instanceof HTMLTextAreaElement;
      const d = (isIn || isTa) && Object.getOwnPropertyDescriptor(isTa ? HTMLTextAreaElement.prototype : HTMLInputElement.prototype, 'value');
      if (inp.focus) inp.focus();
      if (d && d.set) {
        d.set.call(inp, '');
        inp.dispatchEvent(new Event('input', { bubbles: true }));
        d.set.call(inp, v);
      } else if ('value' in inp) inp.value = v;
      else inp.textContent = v;
    } catch (e) { dbg('setValue error: ' + e); try { inp.value = v; } catch (e2) {} }
    ['input', 'change', 'keyup'].forEach(t => { try { inp.dispatchEvent(new Event(t, { bubbles: true })); } catch (e) {} });
  }


  /* ---------- login (the native login screen drives these) ---------- */
  const reportLogin = (step, res) => { try { if (NATIVE && window.AlapBridge.loginResult) window.AlapBridge.loginResult(step, res); } catch (e) {} };
  const lvis = e => visible(e) && !e.closest('#alapx-host');
  const loginInputs = () => [...document.querySelectorAll('input')]
    .filter(i => lvis(i) && !/^(hidden|checkbox|radio|submit|button|file)$/.test(i.type));
  const ltext = e => ((e.innerText || e.value || e.textContent || '') + ' ' + sig(e)).toLowerCase();
  const loginBtnFind = re => [...document.querySelectorAll('button,input[type=submit],input[type=button],a,[role=button]')]
    .find(e => lvis(e) && re.test(ltext(e)));
  const isOtpInput = i => /otp|code|verify|pin/.test(sig(i)) || i.autocomplete === 'one-time-code' || i.maxLength === 1;

  window.__alapxLoginState = function () {
    if (document.querySelector('.dialBtn,.mob-dialBtn,#dialerShowingModal,#telNumber,.contactBtn')) return 'in';
    const ins = loginInputs();
    if (!ins.length) return 'unknown';
    if (ins.some(isOtpInput)) return 'otp';
    return 'phone';
  };

  window.__alapxLoginPhone = async function (num) {
    const ins = loginInputs();
    const inp = ins.find(i => i.type === 'tel' || /phone|mobile|number|tel/.test(sig(i))) || ins[0];
    if (!inp) { reportLogin('phone', 'noinput'); return; }
    const n = normalize(num);
    const intl = /880/.test((inp.placeholder || '') + sig(inp));
    setValue(inp, intl ? n : format(n, 'local'));
    await sleep(350);
    const btn = loginBtnFind(/otp|send|submit|next|continue|login|sign|get code|পাঠান|পরবর্তী|লগ|প্রবেশ|কোড/);
    if (!btn) { reportLogin('phone', 'nobtn'); return; }
    btn.click();
    reportLogin('phone', 'ok');
  };

  window.__alapxLoginOtp = async function (code) {
    const ins = loginInputs();
    const boxes = ins.filter(i => i.maxLength === 1);
    if (boxes.length >= code.length) {
      for (let k = 0; k < code.length; k++) { setValue(boxes[k], code[k]); await sleep(70); }
    } else {
      const inp = ins.find(isOtpInput) || ins[ins.length - 1];
      if (!inp) { reportLogin('otp', 'noinput'); return; }
      setValue(inp, code);
    }
    await sleep(350);
    const btn = loginBtnFind(/verify|submit|login|confirm|sign|next|continue|যাচাই|লগ|নিশ্চিত|জমা/);
    if (btn) btn.click();
    reportLogin('otp', btn ? 'ok' : 'nobtn');
  };


  /* ---------- desktop page <-> native bridge (scrape contacts + call history) ---------- */
  const NUMLINE = /^\+?[\d\s-]{7,16}$/;
  const last10 = n => String(n).replace(/\D/g, '').slice(-10);

  function tabIcons() {
    const cb = [...document.querySelectorAll('.contactBtn')].find(e => !e.closest('#alapx-host'));
    if (!cb) return null;
    let el = cb;
    while (el.parentElement && el.parentElement !== document.body && el.parentElement.children.length < 3) el = el.parentElement;
    const sibs = el.parentElement ? [...el.parentElement.children] : [];
    const i = sibs.indexOf(el);
    return { contact: cb, history: sibs[i + 1] || null };
  }
  function historyTab(t) {
    const sels = ['button.callHistoryBtn', '.callHistoryBtn', '.mob-callHistoryBtn', '[class*="callHistory" i]', '.callLogBtn'];
    for (const sel of sels) {
      let els = [];
      try { els = [...document.querySelectorAll(sel)].filter(e => visible(e) && !e.closest('#alapx-host') && e.querySelectorAll('*').length <= 4); } catch (e) {}
      if (els.length) return els[0];
    }
    return null;
  }

  // rows of the visible list (works for contacts and call history): leaves holding a phone number, grouped by their row
  function listRows() {
    const leaves = [...document.querySelectorAll('div,span,p,h6,h5,h4,small,td,b')]
      .filter(e => !e.closest('#alapx-host') && visible(e) && !e.children.length &&
        NUMLINE.test((e.textContent || '').trim()) && e.getBoundingClientRect().left < innerWidth * 0.62);
    if (leaves.length < 1) return [];
    let box = leaves[0].parentElement;
    while (box && !leaves.every(l => box.contains(l))) box = box.parentElement;
    if (!box) return [];
    if (leaves.length === 1) return [leaves[0].parentElement];
    const rows = [];
    leaves.forEach(l => {
      let r = l;
      while (r.parentElement && r.parentElement !== box) r = r.parentElement;
      if (r !== l && r.parentElement === box && rows.indexOf(r) < 0) rows.push(r);
    });
    return rows;
  }
  function rowInfo(r) {
    const lines = (r.innerText || '').split('\n').map(x => x.trim()).filter(Boolean);
    let num = '';
    const oc = (r.getAttribute('onclick') || '') + ' ' + [...r.querySelectorAll('[onclick]')].map(e => e.getAttribute('onclick')).join(' ');
    const m = oc.match(/contactClicked\(\s*['"]([^'"]+)['"]/);
    if (m) num = normalize(m[1]);
    for (let i = lines.length - 1; i >= 0 && !num; i--) if (NUMLINE.test(lines[i])) num = normalize(lines[i]);
    if (!num) return null;
    let name = lines.find(l => l !== num && last10(l) !== last10(num) ) || '';
    if (!name || name === '+') name = lines[0] && lines[0] !== '+' ? lines[0] : num;
    const extra = lines.filter(l => l !== name && !NUMLINE.test(l)).join(' · ');
    return { name, number: num, raw: extra };
  }

  let scraping = false;
  window.__alapxScrape = async function () {
    if (scraping || !NATIVE) return;
    scraping = true;
    try {
      const t = tabIcons();
      if (!t) return;
      const out = { contacts: [], history: [] };
      t.contact.click(); await sleep(1000);
      out.contacts = scanPage();
      if (!out.contacts.length) out.contacts = listRows().map(rowInfo).filter(Boolean).map(x => ({ name: x.name, number: x.number }));
      const h = historyTab(t);
      if (h) {
        h.click(); await sleep(1300);
        const seen = new Set(out.contacts.map(c => c.number + '|'));
        out.history = listRows().map(rowInfo).filter(Boolean).slice(0, 80);
        t.contact.click();
      }
      window.AlapBridge.pushWeb(JSON.stringify(out));
    } catch (e) {
    } finally { scraping = false; }
  };
  window.__alapxRows = () => { try { return listRows().slice(0, 2).map(r => r.outerHTML.slice(0, 900)); } catch (e) { return []; } };

  // dial straight from the contact list: the last call icon in a row is the paid (phone) call
  async function dialViaRow(num, press) {
    const t = tabIcons();
    if (!t) return false;
    t.contact.click(); await sleep(900);
    const key = last10(num);
    const row = listRows().find(r => (r.textContent || '').replace(/\D/g, '').includes(key));
    if (!row) { dbg('row route: contact row not in the list'); return false; }
    const icons = [...row.querySelectorAll('[onclick],button,a,i,svg')].filter(e => visible(e) && !e.closest('#alapx-host'));
    const leafs = icons.filter(e => !icons.some(o => o !== e && e.contains(o)));
    if (!leafs.length) return false;
    dbg('row icons: ' + leafs.length + ', clicking last: ' + sig(leafs[leafs.length - 1]).slice(0, 60));
    const ic = leafs[leafs.length - 1];
    if (press === 'tap') { if (!(await tapEl(ic))) ic.click(); } else if (press === 'real') realClick(ic); else ic.click();
    return true;
  }

  // press the on-screen keypad of the dialpad (same as a finger), so the page's own handlers see every digit
  async function typeOnKeypad(digits) {
    const root = document.getElementById('dialerShowingModal') || document;
    const keyEl = ch => {
      const c = [...root.querySelectorAll('button,a,li,div,span,td')].filter(e => (e.textContent || '').trim() === ch && !e.closest('#alapx-host'));
      return c.find(e => !c.some(o => o !== e && e.contains(o))) || c[0] || null;
    };
    const keys = [...digits].map(keyEl);
    if (keys.some(k => !k)) return false;
    for (const k of keys) { k.click(); await sleep(70); }
    return true;
  }
  function pageSays() {
    try {
      const t = [...document.querySelectorAll('.toast,.alert,.modal.show,.modal.in,.swal2-popup,[class*="toast" i],[class*="notif" i],[class*="snack" i]')]
        .filter(e => visible(e) && !e.closest('#alapx-host')).map(e => (e.innerText || '').trim().replace(/\s+/g, ' ')).filter(Boolean);
      return t.join(' | ').slice(0, 220);
    } catch (e) { return ''; }
  }

  // second route (what a person does from a contact): open the chat, then press "Paid Audio Call"
  async function callViaChat(num, press) {
    let n = String(num).replace(/\D/g, '');
    if (/^0\d{10}$/.test(n)) n = '880' + n.slice(1);
    const fn = window.contactClicked || window.chatListElementClicked;
    if (!fn) { dbg('chat route: no contactClicked function'); return false; }
    try { fn(n); } catch (e) { dbg('chat fn error: ' + e); return false; }
    await sleep(1500);
    const find = () => [...document.querySelectorAll('a,button,li,span,div')].find(e => /^paid audio call$/i.test((e.textContent || '').trim()) && e.children.length <= 2 && !e.closest('#alapx-host'));
    let el = find();
    if (!el) { dbg('"Paid Audio Call" item not found'); return false; }
    let tgt = el.closest('a,button,li') || el;
    if (!visible(tgt)) {   // the item lives in a closed dropdown: open it like a person would
      const dd = tgt.closest('.dropdown,.btn-group,[class*="dropdown" i]');
      const tg = dd && dd.querySelector('[data-toggle="dropdown"],.dropdown-toggle,button,a');
      if (tg) { if (press === 'tap') { if (!(await tapEl(tg))) tg.click(); } else tg.click(); await sleep(500); dbg('opened call dropdown'); }
    }
    if (press === 'tap' && visible(tgt)) { if (!(await tapEl(tgt))) tgt.click(); }
    else if (press === 'real') realClick(tgt);
    else tgt.click();
    dbg('Paid Audio Call pressed (' + press + ')');
    return true;
  }

  function findGreenCall() {
    const m = document.getElementById('dialerShowingModal');
    if (!m) return null;
    const els = [...m.querySelectorAll('button,a,div,span,i,li')].filter(e => !(e.textContent || '').trim() && e.getBoundingClientRect().width > 20);
    let best = null, score = 0;
    for (const e of els) {
      const c = (getComputedStyle(e).backgroundColor.match(/[\d.]+/g) || []).map(Number);
      if (c.length < 3 || (c.length > 3 && c[3] === 0)) continue;
      const sc = c[1] - Math.max(c[0], c[2]);
      if (sc > score) { score = sc; best = e; }
    }
    return score > 40 ? best : null;
  }
  function realClick(el) {
    try {
      ['pointerdown', 'mousedown', 'pointerup', 'mouseup', 'click'].forEach(t =>
        el.dispatchEvent(new (t.startsWith('pointer') && window.PointerEvent ? PointerEvent : MouseEvent)(t, { bubbles: true, cancelable: true, view: window })));
    } catch (e) { el.click(); }
  }

  // the contact's info page: "Mobile Number 880…" with a call icon on the right (this icon starts the call)
  async function infoCardAttempt(num, press) {
    let n = String(num).replace(/\D/g, '');
    if (/^0\d{10}$/.test(n)) n = '880' + n.slice(1);
    const fn = window.contactClicked || window.chatListElementClicked;
    if (fn) { try { fn(n); } catch (e) { dbg('contactClicked error ' + e); } }
    await sleep(1600);
    const key = last10(num);
    {   // the call button is .profileDial2 in the sibling column (.shortCutArea) of the number: press it directly
      const rows = [...document.querySelectorAll('.contactPhoneInfo')].filter(e => visible(e) && !e.closest('#alapx-host') && (e.innerText || '').replace(/\D/g, '').includes(key));
      const row = rows[rows.length - 1];
      const direct = (row ? [...row.querySelectorAll('button.profileDial2,button.profileDial')] : [...document.querySelectorAll('button.profileDial2')]).find(visible);
      if (direct) {
        dbg('info card call button: ' + sig(direct).slice(0, 50));
        if (press === 'tap') { if (!(await tapEl(direct))) direct.click(); } else if (press === 'real') realClick(direct); else direct.click();
        dbg('info card call button pressed (' + press + ')');
        return true;
      }
    }
    const cards = [...document.querySelectorAll('div,li,section,tr,td')].filter(e => visible(e) && !e.closest('#alapx-host') &&
      /mobile number/i.test(e.innerText || '') && (e.innerText || '').replace(/\D/g, '').includes(key));
    const card = cards.find(e => !cards.some(o => o !== e && e.contains(o)));
    if (!card) { dbg('info card (Mobile Number) not found'); return false; }
    const icons = [...card.querySelectorAll('[onclick],button,a,i,svg,img')].filter(e => visible(e));
    const leafs = icons.filter(e => !icons.some(o => o !== e && e.contains(o)));
    if (!leafs.length) { dbg('no icon in the info card'); return false; }
    const ic = leafs[leafs.length - 1];
    const oc = ic.getAttribute('onclick') || (ic.closest('[onclick]') ? ic.closest('[onclick]').getAttribute('onclick') : '') || '';
    dbg('info card icon: ' + sig(ic).slice(0, 70) + ' onclick=' + oc.slice(0, 70));
    const tgt = ic.closest('[onclick],a,button') || ic;
    if (press === 'tap') { if (!(await tapEl(tgt))) tgt.click(); } else if (press === 'real') realClick(tgt); else tgt.click();
    dbg('info card call icon pressed (' + press + ')');
    return true;
  }

  function resetUi() {
    try {
      const m = document.getElementById('dialerShowingModal');
      const $j = window.jQuery || window.$;
      if (m && $j && $j.fn && $j.fn.modal) $j(m).modal('hide');
      else if (m) { const x = m.querySelector('.close,[data-dismiss="modal"]'); if (x) x.click(); }
    } catch (e) {}
  }

  async function dialpadAttempt(num, mode, keypad, press) {
    const dial = format(num, mode);
    openDialer(); await sleep(800);
    const inp = findDialInput();
    if (!inp) { dbg('no number box'); return; }
    setValue(inp, '');
    const digits = dial.replace(/\D/g, '');
    if (keypad) { try { await typeOnKeypad(digits); } catch (e) { dbg('keypad error ' + e); } }
    if (!String(inp.value || '').replace(/\D/g, '')) setValue(inp, dial);
    dbg('box=' + inp.value);
    await sleep(300);
    const btn = findGreenCall() || findCallBtn();
    if (!btn) { dbg('no call button'); return; }
    if (press === 'tap') { if (!(await tapEl(btn))) btn.click(); } else if (press === 'real') realClick(btn); else btn.click();
    dbg('dialpad call pressed (' + press + ')');
    return true;
  }

  // keep trying different routes / click styles until a call really starts (or the user cancels)
  async function callEngine(num) {
    window.__alapxCancel = false;
    window.__alapxEngineStart = Date.now();
    window.__alapxPlacedAt = 0;
    await sleep(1800);   // let the page finish loading its call history, otherwise old rows look like a new call
    tellDialed();
    const PLANS = [
      ['info card call icon, real tap', n => infoCardAttempt(n, 'tap')],
      ['info card call icon, pointer events', n => infoCardAttempt(n, 'real')],
      ['info card call icon, plain click', n => infoCardAttempt(n, 'click')],
      ['dialpad, keypad, real tap', n => dialpadAttempt(n, 'intl', true, 'tap')],
      ['chat route, real tap', n => callViaChat(n, 'tap')],
      ['contact icon, real tap', n => dialViaRow(n, 'tap')],
      ['dialpad, keypad, pointer events', n => dialpadAttempt(n, 'intl', true, 'real')],
      ['dialpad, typed value, real tap', n => dialpadAttempt(n, 'intl', false, 'tap')],
      ['dialpad, local 01.. format, real tap', n => dialpadAttempt(n, 'local', true, 'tap')],
      ['chat route, pointer events', n => callViaChat(n, 'real')],
      ['contact icon, pointer events', n => dialViaRow(n, 'real')],
      ['dialpad, plain click', n => dialpadAttempt(n, 'intl', true, 'click')],
      ['dialpad, + format, real tap', n => dialpadAttempt(n, 'plus', true, 'tap')],
    ];
    let attempt = 0;
    while (Date.now() - window.__alapxEngineStart < 150000 && !window.__alapxCancel) {
      const [name, run] = PLANS[attempt % PLANS.length];
      attempt++;
      dbg('attempt ' + attempt + ': ' + name);
      let pressed = false;
      const base = outCount();
      try { pressed = !!(await run(num)); } catch (e) { dbg('attempt error ' + e); }
      if (await waitActive(pressed ? 7000 : 1200, pressed ? base : undefined)) {
        window.__alapxPlacedAt = Date.now();
        dbg('CALL PLACED (attempt ' + attempt + ', history shows ' + (outCount() - base) + ' new outgoing) — engine stops, nothing else is pressed');
        [2, 5, 10, 20, 30].forEach(sec => setTimeout(() => snap('+' + sec + 's'), sec * 1000));
        return;
      }
      dbg('no call yet; page says: ' + (pageSays() || '(nothing)'));
      resetUi();
      await sleep(700);
    }
    dbg(window.__alapxCancel ? 'cancelled' : 'gave up after ' + attempt + ' attempts');
  }

  async function callNumber(num) {
    if (NATIVE) { try { await callEngine(num); } catch (e) { dbg('ERROR ' + String(e && (e.stack || e.message || e)).replace(/\s+/g, ' ').slice(0, 300)); } return; }
    try { await callNumberInner(num); }
    catch (e) { dbg('ERROR ' + String(e && (e.stack || e.message || e)).replace(/\s+/g, ' ').slice(0, 300)); }
  }

  // a REAL touch (trusted gesture) delivered by Java at the element's position
  async function tapEl(el) {
    if (!el) return false;
    try { el.scrollIntoView({ block: 'center', inline: 'center' }); } catch (e) {}
    await sleep(150);
    const r = el.getBoundingClientRect();
    const vv = window.visualViewport || { offsetLeft: 0, offsetTop: 0, width: innerWidth, height: innerHeight };
    const fx = (r.left + r.width / 2 - vv.offsetLeft) / vv.width, fy = (r.top + r.height / 2 - vv.offsetTop) / vv.height;
    if (!(r.width > 0 && r.height > 0) || fx < 0 || fx > 1 || fy < 0 || fy > 1) { dbg('tap target hidden/off-screen'); return false; }
    try { window.AlapBridge.tap(fx, fy); } catch (e) { dbg('tap bridge missing'); return false; }
    dbg('trusted tap ' + fx.toFixed(2) + ',' + fy.toFixed(2));
    await sleep(300);
    return true;
  }

  // the call history shows "Outgoing" for every call the page placed: a new one = the call really went out
  const outCount = () => { try { return (document.body.textContent.match(/Outgoing/g) || []).length; } catch (e) { return 0; } };
  function overlayText() {
    try {
      return [...document.querySelectorAll('div')].filter(e => { const cs = getComputedStyle(e); return (cs.position === 'fixed' || cs.position === 'absolute') && visible(e) && (e.innerText || '').trim() && e.getBoundingClientRect().width > 200; })
        .map(e => (e.innerText || '').trim().replace(/\s+/g, ' ').slice(0, 80)).slice(-3).join(' || ');
    } catch (e) { return ''; }
  }
  const pcInfo = () => { try { return (window.__alapxPcs || []).map(pc => 'sig=' + pc.signalingState + ' ice=' + pc.iceConnectionState + ' conn=' + pc.connectionState + ' gather=' + pc.iceGatheringState + ' rcv=' + (pc.getReceivers ? pc.getReceivers().length : '?')).join(' ; '); } catch (e) { return 'pcInfo err'; } };
  const mediaInfo = () => { try { const m = [...document.querySelectorAll('audio,video')]; return 'media=' + m.length + ' src=' + m.filter(a => a.srcObject).length + ' playing=' + m.filter(a => !a.paused).length; } catch (e) { return ''; } };
  const snap = tag => dbg(tag + ': pcs=' + (window.__alapxPcs || []).length + ' [' + pcInfo() + '] ' + mediaInfo() + ' hangup=' + !!findHangup() + ' mic=' + micLive() + ' phase=' + (callPhase() || '-') + ' online=' + navigator.onLine + ' | ' + overlayText());

  async function waitActive(ms, base) {
    const t0 = Date.now();
    while (Date.now() - t0 < ms) { if (findHangup() || pcActive() || micLive() || callUiVisible() || (base !== undefined && outCount() > base)) return true; await sleep(400); }
    return false;
  }
  const tellDialed = () => { try { window.AlapBridge.dialClicked(); } catch (e) {} };

  async function callNumberInner(num) {
    const mode = store.get('fmt', 'intl');
    const dial = format(num, mode);
    dbg('dial ' + dial);
    if (NATIVE) {   // same as tapping the call icon on a contact in the website (this is known to work), then the chat route
      try {
        if (await dialViaRow(num)) {
          dbg('contact call icon clicked'); tellDialed();
          if (await waitActive(8000)) { dbg('call active (row route)'); return; }
          dbg('row route: no call after 8s; page says: ' + (pageSays() || '(nothing)'));
        }
      } catch (e) { dbg('row route error ' + e); }
      try {
        if (await callViaChat(num)) {
          tellDialed();
          if (await waitActive(8000)) { dbg('call active (chat route)'); return; }
          dbg('chat route: no call after 8s; page says: ' + (pageSays() || '(nothing)'));
        }
      } catch (e) { dbg('chat route error ' + e); }
      dbg('falling back to the dialpad');
    }
    try { (window.__alapxOrigGum ? window.__alapxOrigGum({ audio: true }) : navigator.mediaDevices.getUserMedia({ audio: true })).then(st => { dbg('mic ok'); st.getTracks().forEach(t => t.stop()); }).catch(e => dbg('MIC ERROR ' + (e && e.name))); } catch (e) { dbg('mic api missing'); }
    let inp = NATIVE ? null : findDialInput();
    if (!inp) {
      openDialer(); dbg('openDialer');
      if (NATIVE) await sleep(600);
      for (let i = 0; i < 12 && !inp; i++) { await sleep(300); inp = findDialInput(); }
    }
    if (inp) dbg('input el: ' + inp.tagName + ' id=' + inp.id + ' type=' + (inp.type || '') + ' visible=' + visible(inp));
    dbg('input ' + (inp ? 'found' : 'missing') + ', call btn ' + (findCallBtn() ? 'found' : 'missing'));
    if (!inp && NATIVE) { try { if (await dialViaRow(num)) { dbg('dialViaRow'); try { window.AlapBridge.dialClicked(); } catch (e) {} return; } } catch (e) {} }
    if (!inp) { dbg('no number box'); needWeb(); setTimeout(() => window.__alapxTeach && window.__alapxTeach(), 400); return; }
    setValue(inp, '');
    let typed = false;
    if (NATIVE) { try { typed = await typeOnKeypad(dial.replace(/\D/g, '')); } catch (e) {} }
    dbg(typed ? 'typed on keypad' : 'keypad not found, value set');
    if (!typed) setValue(inp, dial);
    {
      const real = document.getElementById('telNumber');
      dbg('telNumber value: ' + (real ? (real.value || '(empty)') : 'no #telNumber') + ' | call btn: ' + (findCallBtn() ? findCallBtn().tagName + '.' + String(findCallBtn().className).slice(0, 30) : 'none'));
      if (real && !String(real.value || '').replace(/\D/g, '')) { setValue(real, dial); dbg('telNumber filled directly'); }
    }
    if (!store.get('autoCall', true)) { toast('Number বসানো হয়েছে: ' + dial); hidePanel(); return; }
    await sleep(300);
    let btn = null;
    try {
      const mm = document.getElementById('dialerShowingModal');
      dbg('modal icons: ' + (mm ? [...mm.querySelectorAll('button,a,i')].filter(e => !(e.textContent || '').trim()).slice(0, 8).map(e => e.tagName + '.' + String(e.className).slice(0, 25)).join(', ') : 'no modal'));
    } catch (e) {}
    for (let i = 0; i < 6 && !btn; i++) { btn = findGreenCall() || findCallBtn(); if (!btn) await sleep(250); }
    dbg('call btn used: ' + (btn ? btn.tagName + '.' + String(btn.className).slice(0, 40) + (btn === findGreenCall() ? ' (green)' : '') : 'none'));
    if (!btn) { dbg('no call button'); needWeb(); setTimeout(() => window.__alapxTeach && window.__alapxTeach(), 400); return; }
    hidePanel();
    realClick(btn); dbg('call button clicked');
    setTimeout(() => dbg('page says: ' + (pageSays() || '(nothing)')), 1500);
    setTimeout(() => dbg('after 4s: pcs=' + (window.__alapxPcs || []).length + ' hangup=' + (!!findHangup()) + ' | ' + (pageSays() || '(nothing)')), 4000);
    try { if (NATIVE) window.AlapBridge.dialClicked(); } catch (e) {}
  }

  /* ---------- selector picker ---------- */
  function cssPath(el) {
    if (el.id && document.querySelectorAll('#' + CSS.escape(el.id)).length === 1) return '#' + CSS.escape(el.id);
    const parts = [];
    while (el && el.nodeType === 1 && el !== document.body) {
      let s = el.tagName.toLowerCase();
      if (el.id && document.querySelectorAll('#' + CSS.escape(el.id)).length === 1) { parts.unshift('#' + CSS.escape(el.id)); break; }
      const p = el.parentElement;
      if (p) {
        const sib = [...p.children].filter(c => c.tagName === el.tagName);
        if (sib.length > 1) s += ':nth-of-type(' + (sib.indexOf(el) + 1) + ')';
      }
      parts.unshift(s);
      el = p;
    }
    return parts.join('>');
  }

  function pick(key, label) {
    hidePanel();
    toast(label + ' এর উপর এখন click করুন (Dialer খোলা থাকতে হবে)', 8000);
    const handler = e => {
      e.preventDefault(); e.stopPropagation(); e.stopImmediatePropagation();
      document.removeEventListener('click', handler, true);
      store.set(key, cssPath(e.target));
      toast('সংরক্ষিত হয়েছে ✔');
      showPanel(true);
    };
    document.addEventListener('click', handler, true);
  }

  /* ---------- UI (shadow DOM) ---------- */
  const host = document.createElement('div');
  host.id = 'alapx-host';
  host.style.cssText = 'position:fixed;z-index:2147483647;right:0;bottom:0;';
  const root = host.attachShadow({ mode: 'open' });
  root.innerHTML = `
  <style>
    :host{all:initial}
    *{box-sizing:border-box;font-family:system-ui,-apple-system,"Noto Sans Bengali",Roboto,sans-serif;-webkit-tap-highlight-color:transparent}
    .wa{--g:#008069;--g2:#00a884;--bg:#fff;--tx:#111b21;--sub:#667781;--line:#e9edef;--bar:#f0f2f5;--bub:#d9fdd3;
      --hdr:#008069;--hdrtx:#fff}
    @media (prefers-color-scheme:dark){.wa{--bg:#111b21;--tx:#e9edef;--sub:#8696a0;--line:#222d34;--bar:#202c33;--hdr:#202c33;--hdrtx:#e9edef;--g2:#00a884}}
    .fab{position:fixed;right:18px;bottom:22px;width:56px;height:56px;border:0;border-radius:16px;font-size:24px;color:#fff;
      background:var(--g2,#00a884);box-shadow:0 4px 12px rgba(0,0,0,.35);cursor:pointer;display:flex;align-items:center;justify-content:center}
    .panel{position:fixed;inset:0;display:none;flex-direction:column;background:var(--bg);color:var(--tx)}
    .panel.open{display:flex}
    header{display:flex;align-items:center;gap:10px;padding:calc(10px + env(safe-area-inset-top,0px)) 14px 10px;background:var(--hdr);color:var(--hdrtx)}
    header .t{flex:1;font-size:21px;font-weight:600;letter-spacing:.2px}
    header small{font-size:13px;font-weight:400;opacity:.8;margin-left:6px}
    header button{background:none;border:0;color:inherit;font-size:22px;width:38px;height:38px;border-radius:50%;cursor:pointer}
    header button:active{background:rgba(255,255,255,.15)}
    .tabs{display:flex;background:var(--hdr);color:var(--hdrtx);font-size:13px;font-weight:600;letter-spacing:.4px}
    .tabs div{flex:1;text-align:center;padding:10px 0 9px;opacity:.65;border-bottom:3px solid transparent}
    .tabs div.on{opacity:1;border-bottom-color:#25d366}
    .bar{padding:8px 12px;background:var(--bg)}
    .bar input{width:100%;padding:9px 14px 9px 38px;border:0;border-radius:22px;font-size:15px;color:var(--tx);outline:none;
      background:var(--bar) url("data:image/svg+xml;utf8,<svg xmlns='http://www.w3.org/2000/svg' width='18' height='18' viewBox='0 0 24 24' fill='none' stroke='%238696a0' stroke-width='2.2' stroke-linecap='round'><circle cx='11' cy='11' r='7'/><path d='M20 20l-4-4'/></svg>") no-repeat 12px center}
    .btn,.sub select{padding:7px 12px;border:1px solid var(--line);background:var(--bar);color:var(--tx);border-radius:18px;cursor:pointer;font-size:13px}
    .list{overflow:auto;flex:1;-webkit-overflow-scrolling:touch}
    .row{display:flex;align-items:center;gap:13px;padding:0 14px;cursor:pointer}
    .row:active{background:var(--bar)}
    .av{width:49px;height:49px;border-radius:50%;flex:none;display:flex;align-items:center;justify-content:center;color:#fff;font-size:20px;font-weight:600;margin:8px 0}
    .info{flex:1;min-width:0;padding:11px 0;border-bottom:1px solid var(--line);align-self:stretch;display:flex;flex-direction:column;justify-content:center}
    .name{font-weight:500;font-size:16.5px;white-space:nowrap;overflow:hidden;text-overflow:ellipsis}
    .num{font-size:13.5px;color:var(--sub);margin-top:2px}
    .call{border:0;background:none;color:var(--g2,#00a884);font-size:21px;cursor:pointer;flex:none;width:40px;height:40px;border-radius:50%}
    .sec{padding:12px 16px 4px;color:var(--g2,#00a884);font-size:14px;font-weight:600}
    .sub{display:none;padding:12px 14px;background:var(--bar);font-size:13.5px;color:var(--tx)}
    .sub.open{display:block}
    .sub textarea{width:100%;height:110px;margin:6px 0;padding:8px;border:1px solid var(--line);border-radius:10px;font-size:13px;background:var(--bg);color:var(--tx)}
    .sub label{display:block;margin:8px 0}
    .sub .btn{margin:4px 4px 0 0}
    .empty{padding:36px 24px;text-align:center;color:var(--sub);font-size:14px;line-height:1.7}
    .toast{position:fixed;left:50%;bottom:92px;transform:translateX(-50%);background:#202c33;color:#e9edef;padding:10px 16px;border-radius:18px;font-size:14px;display:none;max-width:90vw;box-shadow:0 2px 10px rgba(0,0,0,.4)}
  </style>
  <div class="wa">
  <button class="fab" id="fab" title="Alap Contacts">💬</button>
  <div class="panel" id="panel">
    <header>
      <button id="x" title="Back">←</button>
      <div class="t">আলাপ <small id="cnt"></small></div>
      <button id="scan" title="Refresh">⟳</button>
      <button id="imp" title="Import">＋</button>
      <button id="set" title="Settings">⋮</button>
    </header>
    <div class="tabs"><div class="on">CONTACTS</div></div>
    <div class="bar"><input id="s" placeholder="নাম বা নম্বর খুঁজুন"></div>
  <div class="sub" id="impBox">
      সব নম্বর paste করুন (প্রতি লাইনে <b>নাম, নম্বর</b>) অথবা .vcf/.csv file বেছে নিন।
      <textarea id="ta" placeholder="Rahim, 01712345678&#10;Karim, 01812345678"></textarea>
      <input type="file" id="file" accept=".vcf,.csv,.txt">
      <div><button class="btn" id="impSave">Save</button><button class="btn" id="impClear">সব imported মুছুন</button></div>
    </div>
    <div class="sub" id="setBox">
      <label>Number format:
        <select id="fmt"><option value="intl">8801XXXXXXXXX</option><option value="local">01XXXXXXXXX</option><option value="plus">+8801XXXXXXXXX</option></select>
      </label>
      <label><input type="checkbox" id="auto"> নম্বর বসিয়ে নিজে Call button চাপো</label>
      <div>Auto-detect কাজ না করলে (Dialer খুলে):</div>
      <button class="btn" id="pIn">Number box দেখান</button>
      <button class="btn" id="pCall">Call button দেখান</button>
      <button class="btn" id="pReset">Reset</button>
    </div>
    <div class="list" id="list"></div>
  </div>
  <div class="toast" id="toast"></div>
  </div>`;
  document.documentElement.appendChild(host);
  if (NATIVE) host.style.display = 'none';   // the app draws its own native UI
  host.__toggle = () => root.getElementById('fab').click();

  const $ = id => root.getElementById(id);
  let toastTimer;
  function toast(msg, ms = 4000) {
    if (NATIVE) { try { window.AlapBridge.toast(String(msg)); } catch (e) {} return; }
    const t = $('toast'); t.textContent = msg; t.style.display = 'block';
    clearTimeout(toastTimer); toastTimer = setTimeout(() => (t.style.display = 'none'), ms);
  }
  function hidePanel() { $('panel').classList.remove('open'); }
  function showPanel(refresh) {
    $('panel').classList.add('open');
    if (refresh) render();
    if (!scanPage().length) { loadAlapContacts(); setTimeout(render, 1200); }
  }

  function render() {
    const term = $('s').value.trim().toLowerCase();
    const all = allContacts();
    const list = all.filter(c => !term || c.name.toLowerCase().includes(term) || c.number.includes(term.replace(/[^\d]/g, '') || '\u0000'));
    $('cnt').textContent = all.length;
    const box = $('list');
    box.textContent = '';
    if (!list.length) {
      const d = document.createElement('div');
      d.className = 'empty';
      d.textContent = all.length ? 'কিছু পাওয়া যায়নি।' : 'কোনো contact নেই। ＋ চেপে আপনার নম্বরগুলো import করুন, অথবা Alap এর Contact ট্যাব খুলে ⟳ চাপুন।';
      box.appendChild(d);
      return;
    }
    const COLORS = ['#25d366','#128c7e','#34b7f1','#ff7043','#ab47bc','#5c6bc0','#ec407a','#26a69a','#8d6e63','#7cb342'];
    let lastCh = '';
    list.forEach(c => {
      const ch = (c.name.trim()[0] || '#').toUpperCase();
      if (ch !== lastCh && !term) { lastCh = ch; const h = document.createElement('div'); h.className = 'sec'; h.textContent = ch; box.appendChild(h); }
      const r = document.createElement('div'); r.className = 'row';
      const av = document.createElement('div'); av.className = 'av'; av.textContent = ch;
      let hsh = 0; for (const k of c.number) hsh = (hsh * 31 + k.charCodeAt(0)) >>> 0;
      av.style.background = COLORS[hsh % COLORS.length];
      const i = document.createElement('div'); i.className = 'info';
      const n = document.createElement('div'); n.className = 'name'; n.textContent = c.name;
      const m = document.createElement('div'); m.className = 'num'; m.textContent = c.number;
      i.append(n, m);
      const b = document.createElement('button'); b.className = 'call'; b.textContent = '📞'; b.title = 'Call ' + c.name;
      b.addEventListener('click', e => { e.stopPropagation(); callNumber(c.number); });
      r.addEventListener('click', () => callNumber(c.number));
      r.append(av, i, b); box.appendChild(r);
    });
  }

  $('fab').addEventListener('click', () => ($('panel').classList.contains('open') ? hidePanel() : showPanel(true)));
  $('fab').style.display = 'flex';
  $('x').addEventListener('click', hidePanel);
  $('s').addEventListener('input', render);
  $('scan').addEventListener('click', () => { loadAlapContacts(); setTimeout(() => { render(); toast('Rescan হয়েছে'); }, 1200); });
  $('imp').addEventListener('click', () => { $('setBox').classList.remove('open'); $('impBox').classList.toggle('open'); });
  $('set').addEventListener('click', () => { $('impBox').classList.remove('open'); $('setBox').classList.toggle('open'); });
  $('file').addEventListener('change', e => {
    const f = e.target.files[0]; if (!f) return;
    const r = new FileReader(); r.onload = () => { $('ta').value = r.result; }; r.readAsText(f);
  });
  $('impSave').addEventListener('click', () => {
    const add = parseImport($('ta').value);
    const map = new Map(store.get('imported', []).map(c => [c.number, c]));
    add.forEach(c => map.set(c.number, c));
    store.set('imported', [...map.values()]);
    $('ta').value = ''; $('impBox').classList.remove('open');
    render(); toast(add.length + ' টি contact যোগ হয়েছে');
  });
  $('impClear').addEventListener('click', () => {
    if (confirm('Imported সব contact মুছে ফেলবেন?')) { store.set('imported', []); render(); }
  });
  $('fmt').value = store.get('fmt', 'intl');
  $('fmt').addEventListener('change', e => store.set('fmt', e.target.value));
  $('auto').checked = store.get('autoCall', true);
  $('auto').addEventListener('change', e => store.set('autoCall', e.target.checked));
  $('pIn').addEventListener('click', () => pick('selInput', 'Dialer এর number box'));
  $('pCall').addEventListener('click', () => pick('selCall', 'সবুজ Call button'));
  $('pReset').addEventListener('click', () => { store.set('selInput', ''); store.set('selCall', ''); toast('Reset হয়েছে'); });


  /* ---------- one-time guided setup (3 taps) ---------- */
  function teachStep(key, label, pass, next) {
    toast(label, 10000);
    const handler = e => {
      if (e.target.closest && e.target.closest('#alapx-host')) return;
      if (!pass) { e.preventDefault(); e.stopPropagation(); e.stopImmediatePropagation(); }
      document.removeEventListener('click', handler, true);
      store.set(key, cssPath(e.target));
      if (next) setTimeout(next, pass ? 800 : 0);
      else toast('সেটআপ শেষ ✔ — "ফিরে যান" চেপে আবার কল দিন', 8000);
    };
    document.addEventListener('click', handler, true);
  }
  window.__alapxTeach = () => teachStep('selOpen', 'ধাপ ১/৩: Dialer (keypad) খোলার বাটনে ট্যাপ করুন', true,
    () => teachStep('selInput', 'ধাপ ২/৩: নম্বর লেখার বক্সে ট্যাপ করুন', false,
    () => teachStep('selCall', 'ধাপ ৩/৩: সবুজ Call বাটনে ট্যাপ করুন', false, null)));

  /* ---------- API used by the native screen ---------- */
  window.__alapxDial = num => callNumber(num);
  const HANGUP_SELS = ['.hangup', '.hangupBtn', '.endCall', '.end-call', '.btn-hangup', '.hangUp',
    '[class*="hangup" i]', '[class*="endcall" i]', '[id*="hangup" i]', '[id*="endcall" i]',
    '[onclick*="hangup" i]', '[onclick*="endCall" i]', '[class*="end-call" i]', '[class*="callEnd" i]', '[class*="cutCall" i]',
    '[class*="reject" i]', '[class*="disconnect" i]', '[id*="cutcall" i]', '[onclick*="cutCall" i]', '[onclick*="disconnect" i]', '[title*="end call" i]'];
  function findHangup() {
    for (const sel of HANGUP_SELS) {
      let els = [];
      try { els = [...document.querySelectorAll(sel)].filter(e => visible(e) && !e.closest('#alapx-host')); } catch (e) {}
      if (els.length) return els[0];
    }
    return null;
  }
  // a visible hang-up control = a call really exists on the Alap page
  window.__alapxCallState = () => ((findHangup() || pcActive() || micLive() || callUiVisible() || (window.__alapxPlacedAt && Date.now() - window.__alapxPlacedAt < 60000)) ? 'active:' + callPhase() : 'idle');
  window.__alapxHangup = () => {
    const b = findHangup();
    if (b) { b.click(); return true; }
    window.__alapxPlacedAt = 0;
    try { (window.__alapxPcs || []).forEach(pc => { try { pc.close(); } catch (e) {} }); } catch (e) {}
    return false;
  };

  /* ---------- WhatsApp-style theme for the Alap page ---------- */
  try {
    if (!NATIVE && !document.getElementById('alapx-wa-theme')) {
      const st = document.createElement('style'); st.id = 'alapx-wa-theme';
      st.textContent = `
        body{background:#efeae2 !important;font-family:system-ui,-apple-system,"Noto Sans Bengali",Roboto,sans-serif !important}
        header,.navbar,.topbar,.top-bar,.app-header,.mob-header{background:#008069 !important;color:#fff !important}
        .navbar *,.topbar *,.top-bar *,.mob-header *{color:#fff !important}
        .dialBtn,.mob-dialBtn,.dialNow,.contactBtn.active{background:#25d366 !important;border-color:#25d366 !important;color:#fff !important}
        .btn-primary,button.btn-success{background:#00a884 !important;border-color:#00a884 !important;color:#fff !important}
        [onclick*="contactClicked"]{background:#fff !important;border-bottom:1px solid #e9edef !important;border-radius:0 !important}
        [onclick*="contactClicked"] h6,[onclick*="contactClicked"] h6 span{font-size:16.5px !important;font-weight:500 !important;color:#111b21 !important}
        .modal-content{border-radius:14px !important}
        input[type=text],input[type=search],input[type=tel]{border-radius:22px !important}
      `;
      document.documentElement.appendChild(st);
      let m = document.querySelector('meta[name=theme-color]');
      if (!m) { m = document.createElement('meta'); m.name = 'theme-color'; document.head.appendChild(m); }
      m.content = '#008069';
    }
  } catch (e) {}

  render();
})();
