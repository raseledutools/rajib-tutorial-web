'use strict';
const { ipcRenderer, contextBridge } = require('electron');

// Custom title bar (white, drag area, app icon + title). Native min/max/close buttons come from titleBarOverlay in main.js.
function buildTitleBar() {
  if (!document.body || document.getElementById('__rt_titlebar')) return;
  const isFile = location.protocol === 'file:';
  const bar = document.createElement('div');
  bar.id = '__rt_titlebar';
  bar.style.cssText = 'position:fixed;top:0;left:0;right:0;height:28px;z-index:2147483646;display:flex;align-items:center;gap:8px;padding:0 150px 0 12px;background:#fff;border-bottom:1px solid #E3E6EA;font:600 13px "Segoe UI",system-ui,sans-serif;color:#1f2937;-webkit-app-region:drag;user-select:none;transform:translateZ(0);will-change:transform';
  bar.innerHTML = '<img src="data:image/png;base64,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" style="height:14px;width:auto"><span>Rajib E-Face</span>';
  document.body.appendChild(bar);
  // Local pages (focus / offline) have no layout that knows about the bar: push their content down.
  if (isFile && !location.pathname.endsWith('splash.html')) document.documentElement.style.paddingTop = '28px';
}
window.addEventListener('DOMContentLoaded', buildTitleBar);
window.addEventListener('load', buildTitleBar);

// No flicker: the white bar is painted by CSS from the very first frame of every page (before <body> exists), and the real
// bar is (re)added the moment <body> appears or if a page ever removes it. Before this, the bar only appeared at
// DOMContentLoaded, so every page change showed a blank strip + the bar popping in.
function injectBarStyle() {
  const root = document.documentElement;
  if (!root || document.getElementById('__rt_tbstyle')) return;
  const st = document.createElement('style');
  st.id = '__rt_tbstyle';
  st.textContent = 'html::before{content:"";position:fixed;top:0;left:0;right:0;height:28px;background:#fff;border-bottom:1px solid #E3E6EA;z-index:2147483645;pointer-events:none}'
    + 'html.bt-fs::before{display:none}';
  root.appendChild(st);
}
injectBarStyle();
try {
  const early = new MutationObserver(() => { injectBarStyle(); if (document.body) buildTitleBar(); });
  early.observe(document, { childList: true, subtree: true });
  window.addEventListener('DOMContentLoaded', () => {
    early.disconnect();
    buildTitleBar();
    const keep = new MutationObserver(() => { if (document.body && !document.getElementById('__rt_titlebar')) buildTitleBar(); if (!document.getElementById('__rt_tbstyle')) injectBarStyle(); });
    keep.observe(document.documentElement, { childList: true });
    if (document.body) keep.observe(document.body, { childList: true });
  });
} catch (_) {}

// Update UI: a banner at the top when an update exists + a fixed check button (bottom-right)
let lastUpdate = { status: 'idle' };
function renderUpdateBtn() {
  if (location.protocol === 'file:') return; // splash / offline page
  const st = lastUpdate.status, v = lastUpdate.version ? ' v' + lastUpdate.version : '';

  // top banner — only when an update exists / is being installed
  let b = document.getElementById('__rt_update');
  if (!['available', 'downloading', 'installing'].includes(st)) { if (b) b.remove(); }
  else {
    if (!b) {
      b = document.createElement('button');
      b.id = '__rt_update';
      b.style.cssText = 'position:fixed;top:3px;left:50%;transform:translateX(-50%);z-index:2147483647;border:0;border-radius:999px;padding:0 16px;height:22px;background:linear-gradient(135deg,#16a34a,#22c55e);color:#fff;font:600 12px/22px system-ui,sans-serif;cursor:pointer;white-space:nowrap;-webkit-app-region:no-drag';
      b.onclick = () => { if (lastUpdate.status === 'available') ipcRenderer.send('update:install'); };
      (document.body || document.documentElement).appendChild(b);
    }
    if (st === 'available') { b.textContent = '🔄 নতুন আপডেট' + v + ' — ক্লিক করে আপডেট করুন'; b.style.cursor = 'pointer'; }
    else if (st === 'downloading') { b.textContent = '⬇ ডাউনলোড হচ্ছে… ' + (lastUpdate.percent || 0) + '%'; b.style.cursor = 'default'; }
    else { b.textContent = '✅ ইনস্টল হচ্ছে, অ্যাপ রিস্টার্ট হবে…'; b.style.cursor = 'default'; }
  }

  // fixed check button — always visible
  let c = document.getElementById('__rt_updcheck');
  if (!c) {
    c = document.createElement('button');
    c.id = '__rt_updcheck';
    // lives in the title bar (top, left of the window buttons); no-drag so the bar's drag area doesn't swallow the click
    c.style.cssText = 'position:fixed;top:3px;right:150px;height:22px;z-index:2147483647;border:1px solid #d7dde5;border-radius:999px;padding:0 11px;background:#eef2f6;color:#1f2937;font:600 11.5px/20px "Segoe UI",system-ui,sans-serif;cursor:pointer;white-space:nowrap;-webkit-app-region:no-drag';
    c.onmouseenter = () => (c.style.background = '#dde6ee');
    c.onmouseleave = () => (c.style.background = '#eef2f6');
    c.onclick = () => {
      const s = lastUpdate.status;
      if (s === 'available') ipcRenderer.send('update:install');
      else if (s === 'idle' || s === 'uptodate' || s === 'error') ipcRenderer.send('update:check');
    };
    (document.body || document.documentElement).appendChild(c);
  }
  const cur = lastUpdate.current ? ' v' + lastUpdate.current : '';
  const label = {
    idle: '⟳ আপডেট চেক' + cur,
    checking: '⟳ চেক হচ্ছে…',
    uptodate: '✅ আপ-টু-ডেট' + cur,
    error: '❌ চেক করা যায়নি — আবার চাপুন',
    available: '🔄 আপডেট' + v,
    downloading: '⬇ ' + (lastUpdate.percent || 0) + '%',
    installing: '✅ ইনস্টল হচ্ছে…',
  }[st] || '⟳ আপডেট চেক';
  c.textContent = label;
  c.style.cursor = ['checking', 'downloading', 'installing'].includes(st) ? 'default' : 'pointer';
}
ipcRenderer.on('update:state', (_e, st) => { lastUpdate = st || { status: 'idle' }; renderUpdateBtn(); });
window.addEventListener('DOMContentLoaded', () => { ipcRenderer.send('update:get'); renderUpdateBtn(); });
window.addEventListener('load', renderUpdateBtn);


// Focus Mode: opened from the website's sidebar item (no floating button any more)
let focusOn = false;
const focusListeners = [];
const focusShowListeners = [];
ipcRenderer.on('focus:show', () => focusShowListeners.forEach((fn) => { try { fn(); } catch (_) {} }));
function setFocusOn(on) { focusOn = !!on; focusListeners.forEach((fn) => { try { fn(focusOn); } catch (_) {} }); }
ipcRenderer.on('focus:badge', (_e, on) => setFocusOn(on));
window.addEventListener('DOMContentLoaded', () => { ipcRenderer.invoke('focus:isActive').then(setFocusOn).catch(() => {}); });

// PDF Reader: main.js sends { url, name } when a .pdf is opened from Windows Explorer / "Open with"
const pdfOpenListeners = [];
ipcRenderer.on('pdf:open', (_e, o) => pdfOpenListeners.forEach((fn) => { try { fn(o); } catch (_) {} }));

// Keys forwarded by main.js from the page inside the Safe Browser <webview> (F11, Esc, Ctrl+T …) → handled by index.html like normal key presses
ipcRenderer.on('bt:key', (_e, k) => {
  try {
    document.dispatchEvent(new KeyboardEvent('keydown', { key: String((k && k.key) || ''), ctrlKey: !!(k && k.ctrlKey), shiftKey: !!(k && k.shiftKey), altKey: !!(k && k.altKey), bubbles: true, cancelable: true }));
  } catch (_) {}
});

ipcRenderer.on('bt:dl', (_e, json) => {
  try { document.dispatchEvent(new CustomEvent('bt-dl', { detail: String(json || '') })); } catch (_) {}
});

ipcRenderer.on('bt:ctx', (_e, json) => {
  try { document.dispatchEvent(new CustomEvent('bt-ctx', { detail: String(json || '') })); } catch (_) {}
});

// Expose a safe bridge so the website can open URLs inside the Electron app
// (used by openInAppBrowser for YouTube, Google, YouTube Studio etc.)
contextBridge.exposeInMainWorld('ElectronShell', {
  openUrl: (url) => ipcRenderer.send('shell:openUrl', url),
  notify: (title, body) => ipcRenderer.send('notify:show', String(title || ''), String(body || '')),
  isElectron: true,
  settings: {
    get: () => ipcRenderer.invoke('settings:get'),
    set: (k, v) => ipcRenderer.invoke('settings:set', String(k), !!v),
    clearCache: () => ipcRenderer.invoke('settings:clearCache'),
    testNotify: () => ipcRenderer.invoke('settings:testNotify'),
    checkUpdate: () => ipcRenderer.send('update:check'),
  },
  wifi: {   // sidebar "Wi-Fi Name" button
    name: () => ipcRenderer.invoke('wifi:name'),
  },
  hotspot: {   // sidebar "Wi-Fi Hotspot" button
    state: () => ipcRenderer.invoke('hotspot:state'),
    toggle: (on) => ipcRenderer.invoke('hotspot:toggle', !!on),
  },
  net: {   // "PC Internet" page
    state: () => ipcRenderer.invoke('net:state'),
    connect: () => ipcRenderer.invoke('net:connect'),
    disconnect: () => ipcRenderer.invoke('net:disconnect'),
    set: (k, v) => ipcRenderer.invoke('net:set', String(k), !!v),
    log: () => ipcRenderer.invoke('net:log'),
    fixTtl: () => ipcRenderer.invoke('net:fixTtl'),
    diag: () => ipcRenderer.invoke('net:diag'),
    login: (u, p) => ipcRenderer.invoke('net:login', String(u), String(p)),
  },
  focus: {
    open: () => ipcRenderer.send('focus:open'),
    isOn: () => focusOn,
    onChange: (fn) => { focusListeners.push(fn); },
    embed: true,                                   // Focus page opens inside the app layout (index.html openFocus)
    onShow: (fn) => { focusShowListeners.push(fn); }, // tray → Focus Mode asks the website to show its Focus view
  },
  pdf: {   // PDF Reader (pdfreader.js): pick a file, open the Windows "Default apps" page, get PDFs opened from Explorer
    pick: () => ipcRenderer.invoke('pdf:pick'),
    setDefault: () => ipcRenderer.invoke('pdf:setDefault'),
    onOpen: (fn) => { pdfOpenListeners.push(fn); },
  },
  ext: {   // Safe Browser extensions (extensions.js)
    list: () => ipcRenderer.invoke('ext:list'),
    addFolder: () => ipcRenderer.invoke('ext:addFolder'),
    addFile: () => ipcRenderer.invoke('ext:addFile'),
    addStore: (s) => ipcRenderer.invoke('ext:addStore', String(s || '')),
    remove: (k) => ipcRenderer.invoke('ext:remove', String(k)),
    toggle: (k, on) => ipcRenderer.invoke('ext:toggle', String(k), !!on),
    open: (k) => ipcRenderer.invoke('ext:open', String(k)),
  },
  bt: {   // Chrome-style menu helpers (webtools.js / main.js)
    newWindow: (u) => ipcRenderer.invoke('win:new', String(u || '')),
    incognito: (u) => ipcRenderer.invoke('incog:open', String(u || '')),
    clearData: (o) => ipcRenderer.invoke('browsing:clear', { cache: !!(o && o.cache), cookies: !!(o && o.cookies) }),
    savePage: (id) => ipcRenderer.invoke('page:save', Number(id)),
    dl: {
      list: () => ipcRenderer.invoke('dl:list'),
      open: (id) => ipcRenderer.invoke('dl:open', Number(id)),
      show: (id) => ipcRenderer.invoke('dl:show', Number(id)),
      cancel: (id) => ipcRenderer.invoke('dl:cancel', Number(id)),
      remove: (id) => ipcRenderer.invoke('dl:remove', Number(id)),
      clear: () => ipcRenderer.invoke('dl:clear'),
    },
  },
  embed: true, // this build can show YouTube / Studio / Google inside the app layout (<webview>)
  // offline lesson videos (saved to disk by the main process)
  vid: {
    list: () => ipcRenderer.invoke('vid:list'),
    active: () => ipcRenderer.invoke('vid:active'),
    has: (id, url) => ipcRenderer.invoke('vid:has', String(id), String(url || '')),
    start: (o) => ipcRenderer.invoke('vid:start', { id: String(o.id), url: String(o.url), title: String(o.title || ''), course: String(o.course || ''), expireDays: Number(o.expireDays) || 7 }),
    remove: (id) => ipcRenderer.invoke('vid:remove', String(id)),
    cancel: (id) => ipcRenderer.send('vid:cancel', String(id)),
    src: (id) => 'rtvid://v/' + encodeURIComponent(String(id)),
    onEvent: (fn) => { ipcRenderer.on('vid:event', (_e, ev) => { try { fn(ev); } catch (_) {} }); },
  },
});
