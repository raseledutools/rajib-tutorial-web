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
