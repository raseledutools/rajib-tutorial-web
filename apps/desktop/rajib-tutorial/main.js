'use strict';
const { app, BrowserWindow, Menu, Tray, nativeImage, session, shell, clipboard, globalShortcut, ipcMain, Notification, protocol, net, safeStorage, dialog, screen, webFrameMain, desktopCapturer, powerSaveBlocker } = require('electron');
const path = require('path');
const fs = require('fs');
const crypto = require('crypto');
const { execFile } = require('child_process');
const { Readable } = require('stream');
const vidstore = require('./vidstore');
const focus = require('./focus');
const pdfreader = require('./pdfreader');
const latex = require('./latex');   // LaTeX / TikZ quick compiler window (Ctrl+Shift+L), see latex.js
const osk = require('./osk');   // on-screen keyboard for Wine / Winlator (Android phones), see osk.js

const SITE = 'https://raseledutools.github.io/rajib-tutorial-web/';
const SITE_ORIGIN = new URL(SITE).origin;
const PACKAGED = app.isPackaged;
let win = null;
let tray = null;
let bgIcon = false; // the tray icon image loaded → the app is allowed to keep running in the background (with or without a visible tray icon)
let forceQuit = false; // true only for a real quit (tray → Quit, installing an update, Windows shutdown)
let startHidden = process.argv.includes('--hidden'); // started by Windows at login: stay in the tray

// rtvid://  — plays saved lesson videos from disk (with Range support so seeking works)
protocol.registerSchemesAsPrivileged([
  { scheme: 'rtvid', privileges: { standard: true, secure: true, stream: true, supportFetchAPI: true, bypassCSP: true } },
  { scheme: 'rtpdf', privileges: { standard: true, secure: true, stream: true, supportFetchAPI: true, corsEnabled: true } },   // PDF Reader (pdf.js viewer + the opened PDF), see pdfreader.js
  { scheme: 'rtfocus', privileges: { standard: true, secure: true } },   // Focus Mode page, shown inside the app layout (<webview> in index.html)
]);
const FOCUS_SRC = 'rtfocus://app/focus.html';
const FOCUS_PARTITION = 'rtfocus';

// Black-screen safety: 'ignore-gpu-blocklist' and 'enable-zero-copy' forced the GPU path on machines whose driver Chromium
// had deliberately blocked -> pages turned black / flickered. They are gone. If the GPU process still crashes twice
// (see below), or the user turns on "compatibility mode", the app starts with hardware acceleration off.
let GPU_OFF = false;
try { GPU_OFF = !!(JSON.parse(fs.readFileSync(path.join(app.getPath('userData'), 'prefs.json'), 'utf8')) || {}).gpuOff; } catch (_) {}
if (GPU_OFF) app.disableHardwareAcceleration();
else app.commandLine.appendSwitch('enable-gpu-rasterization');
// keep the renderer from being throttled
app.commandLine.appendSwitch('disable-renderer-backgrounding');
app.commandLine.appendSwitch('disable-features', 'CalculateNativeWinOcclusion,DirectCompositionVideoOverlays');
app.commandLine.appendSwitch('autoplay-policy', 'no-user-gesture-required');

let gpuCrashes = 0;
app.on('child-process-gone', (_e, d) => {
  try {
    if (!d || d.type !== 'GPU' || d.reason === 'clean-exit' || GPU_OFF) return;
    if (++gpuCrashes < 2) return;
    const p = readPrefs(); p.gpuOff = true; writePrefs(p);   // next start: no hardware acceleration
    forceQuit = true; app.relaunch(); app.exit(0);
  } catch (_) {}
});

if (!app.requestSingleInstanceLock()) app.quit();
// PDF Reader context (pdfreader.js): Windows starts us with a .pdf path when the user opens a PDF from Explorer
const pdfCtx = {
  ipcMain, dialog, shell, session, protocol,
  getWin: () => win, trusted: (e) => trusted(e), showMain: () => showMain(),
  ready: () => { try { return !!win && !win.isDestroyed() && win.webContents.getURL().startsWith(SITE_ORIGIN); } catch (_) { return false; } },
};
app.on('second-instance', (_e, argv) => {
  const f = pdfreader.filesFromArgv(argv);
  if (f.length) pdfreader.openFile(pdfCtx, f); else showMain();
});


/* ---------- Offline cache for the website shell ----------
   ONLINE: no https interception at all (video / YouTube behave exactly like in a normal browser).
   The shell (page + Firebase SDK) is only copied to userData/site-cache in the background (warmCache).
   OFFLINE: the https handler is switched on and serves that copy; it is switched off again as soon as
   the site is reachable. Lesson data stays offline through Firestore's own persistent cache (index.html). */
const CACHE_DIR = () => path.join(app.getPath('userData'), 'site-cache');
const FB = 'https://www.gstatic.com/firebasejs/10.12.2/';
const WARM_URLS = [SITE, FB + 'firebase-app.js', FB + 'firebase-firestore.js', FB + 'firebase-messaging.js'];
function cacheable(u) {
  return u.origin === SITE_ORIGIN || (u.hostname === 'www.gstatic.com' && u.pathname.startsWith('/firebasejs/'));
}
function cacheFile(url) {
  return path.join(CACHE_DIR(), crypto.createHash('sha1').update(url).digest('hex'));
}
function hasCache(url) { return fs.existsSync(cacheFile(url) + '.bin'); }
function readCache(url) {
  const file = cacheFile(url);
  try {
    const meta = JSON.parse(fs.readFileSync(file + '.json', 'utf8'));
    return new Response(fs.readFileSync(file + '.bin'), { status: 200, headers: meta.headers || {} });
  } catch (_) { return null; }
}
let warming = false, warmedOnce = false;
async function warmCache() {
  if (warming) return;
  warming = true; warmedOnce = true;
  try {
    for (const url of WARM_URLS) {
      try {
        const res = await net.fetch(url, { bypassCustomProtocolHandlers: true });
        if (!res.ok) continue;
        const buf = Buffer.from(await res.arrayBuffer());
        const headers = {};
        res.headers.forEach((v, k) => { if (!['content-encoding', 'content-length', 'transfer-encoding'].includes(k)) headers[k] = v; });
        fs.mkdirSync(CACHE_DIR(), { recursive: true });
        fs.writeFileSync(cacheFile(url) + '.bin', buf);
        fs.writeFileSync(cacheFile(url) + '.json', JSON.stringify({ headers }));
      } catch (_) {}
    }
  } finally { warming = false; }
}

let offlineHandling = false, probeTimer = null;
async function offlineFetch(request) {
  const u = new URL(request.url);
  if (request.method === 'GET' && cacheable(u)) {
    const c = readCache(request.url) ||
      (u.origin === SITE_ORIGIN && /\/index\.html$/.test(u.pathname) ? readCache(SITE) : null);
    if (c) return c;
  }
  return net.fetch(request, { bypassCustomProtocolHandlers: true });
}
function setOfflineHandling(on) {
  if (on === offlineHandling) return;
  try {
    if (on) session.defaultSession.protocol.handle('https', offlineFetch);
    else session.defaultSession.protocol.unhandle('https');
    offlineHandling = on;
  } catch (_) { return; }
  clearInterval(probeTimer);
  if (on) {
    // while offline, probe the site; once reachable, drop the handler (back to plain browser behaviour)
    probeTimer = setInterval(async () => {
      try {
        const r = await net.fetch(SITE, { method: 'HEAD', bypassCustomProtocolHandlers: true, signal: AbortSignal.timeout(4000) });
        if (r.ok) { setOfflineHandling(false); warmCache(); }
      } catch (_) {}
    }, 5000);
    probeTimer.unref();
  }
}

/* ---------- Offline lesson videos ----------
   Direct video files are saved to disk by the main process (userData/offline-videos): resumable,
   not held in RAM, served back through rtvid:// . YouTube lessons can't be saved. */
let vids = null;
function trusted(e) { return !!win && !win.isDestroyed() && e.sender === win.webContents; }
// Random 32-byte key, stored sealed with Windows DPAPI (safeStorage): only this Windows user on this PC can unseal it.
function vidKey(keyFile) {
  const legacy = path.join(app.getPath('userData'), 'Cache', 'rt-k.bin');   // old location (inside Chromium's Cache dir)
  try {
    if (safeStorage && safeStorage.isEncryptionAvailable()) {
      // move the key out of Chromium's Cache folder (cleaners / Storage Sense can wipe it)
      if (!fs.existsSync(keyFile) && fs.existsSync(legacy)) { try { fs.mkdirSync(path.dirname(keyFile), { recursive: true }); fs.copyFileSync(legacy, keyFile); } catch (_) {} }
      if (fs.existsSync(keyFile)) return Buffer.from(safeStorage.decryptString(fs.readFileSync(keyFile)), 'hex');
      const k = require('crypto').randomBytes(32);
      fs.mkdirSync(path.dirname(keyFile), { recursive: true });
      fs.writeFileSync(keyFile, safeStorage.encryptString(k.toString('hex')));
      return k;
    }
  } catch (_) {}
  return null;   // no DPAPI: saved as plain (hidden) files
}
function initVideos() {
  const ud = app.getPath('userData');
  // Permanent home: userData/offline-store (NOT inside Chromium's "Cache" folder, which can be cleared).
  const store = path.join(ud, 'offline-store');
  const newDir = path.join(store, 'vd'), keyFile = path.join(store, 'k.bin');
  const oldDirs = [path.join(ud, 'Cache', 'rt-vd'), path.join(ud, 'offline-videos')];
  try {
    fs.mkdirSync(store, { recursive: true });
    if (!fs.existsSync(newDir)) {
      for (const od of oldDirs) { if (fs.existsSync(od)) { try { fs.renameSync(od, newDir); break; } catch (_) {} } }
    }
  } catch (_) {}
  vids = vidstore.create(newDir, (ev) => {
    if (win && !win.isDestroyed()) win.webContents.send('vid:event', ev);
  }, vidKey(keyFile));
  protocol.handle('rtvid', (request) => {
    try {
      const id = decodeURIComponent(new URL(request.url).pathname.slice(1));
      const r = vids.open(id, request.headers.get('range'));
      if (!r) return new Response('not found', { status: 404 });
      if (!r.stream) return new Response(null, { status: r.status, headers: r.headers });
      return new Response(Readable.toWeb(r.stream), { status: r.status, headers: r.headers });
    } catch (_) { return new Response('error', { status: 500 }); }
  });
}
ipcMain.handle('vid:list', (e) => (trusted(e) && vids ? vids.list() : []));
ipcMain.handle('vid:active', (e) => (trusted(e) && vids ? vids.activeList() : []));
ipcMain.handle('vid:has', (e, id, url) => (trusted(e) && vids ? vids.info(String(id), String(url || '')) : null));
ipcMain.handle('vid:start', (e, o) => (trusted(e) && vids ? vids.start(o) : { error: 'unavailable' }));
ipcMain.handle('vid:remove', (e, id) => (trusted(e) && vids ? vids.remove(String(id)) : false));
ipcMain.on('vid:cancel', (e, id) => { if (trusted(e) && vids) vids.cancel(String(id)); });

/* Screenshot / screen-record protection. */
// Applied to EVERY window (main, child, sign-in pop-ups). A single call before the window is shown is not enough on
// Windows: the display affinity can be lost when the window is shown / maximised / restored / full-screened, so it is
// re-applied on those events (debounced) and by a slow heartbeat. A fast 2 s timer caused video stutter, so none of this
// runs often: only on state changes and once a minute while the window is visible.
const protectedWins = new WeakSet();
function protect(w) {
  if (!w || protectedWins.has(w)) return;
  protectedWins.add(w);
  const apply = () => { try { if (!w.isDestroyed()) w.setContentProtection(w.rtNoProtect ? false : !!pref('screenProtect', true)); } catch (_) {} };   // rtNoProtect: the LaTeX compiler window (screenshots of the figure must work)
  let t = null;
  const soon = () => { clearTimeout(t); t = setTimeout(apply, 300); };
  apply();
  // only on real window-state changes. No timer / heartbeat: re-calling SetWindowDisplayAffinity while the window is
  // idle made the custom title bar flicker every now and then (esp. when a page / webview was opened).
  ['show', 'restore', 'maximize', 'unmaximize', 'enter-full-screen', 'leave-full-screen'].forEach((ev) => { try { w.on(ev, soon); } catch (_) {} });
  w.on('closed', () => { clearTimeout(t); });
}
app.on('browser-window-created', (_e, w) => protect(w));

function guard(wc) {
  wc.on('before-input-event', (e, input) => {
    const k = (input.key || '').toLowerCase();
    const ctrl = input.control || input.meta;
    if (k === 'printscreen') { if (!pref('screenProtect', true)) return; e.preventDefault(); try { clipboard.clear(); } catch (_) {} return; }
    if (input.type !== 'keyDown') return;
    if (ctrl && input.shift && k === 'l') { e.preventDefault(); latex.openWindow(); return; }   // Ctrl+Shift+L: LaTeX Compiler
    if (input.alt && (k === 'arrowleft' || k === 'arrowright')) {
      e.preventDefault();
      const h = wc.navigationHistory;
      if (k === 'arrowleft' && h.canGoBack()) h.goBack();
      if (k === 'arrowright' && h.canGoForward()) h.goForward();
      return;
    }
    if (wc.rtLatex) return;   // LaTeX Compiler window: Ctrl+S / Ctrl+P / F5 etc. are handled by the page itself
    if (k === 'f5' || (ctrl && k === 'r')) {
      e.preventDefault();
      if (wc.getURL().startsWith('file:') && win) win.loadURL(SITE);
      else wc.reloadIgnoringCache();
      return;
    }
    if (ctrl && ['p', 's', 'u'].includes(k) && !(isPdfGuest(wc) && k !== 'u')) e.preventDefault();   // PDF reader: print / save allowed
    if (PACKAGED && (k === 'f12' || (ctrl && input.shift && ['i', 'j', 'c'].includes(k)))) e.preventDefault();
  });
  wc.on('context-menu', (e) => e.preventDefault());
}

const isCallPage = (u) => String(u || '').startsWith(SITE + 'call.html');

/* What pages may do. Screen capture ("display-capture") is allowed to our own call page only. */
function mayUse(wc, perm, details) {
  if (['media', 'fullscreen', 'clipboard-sanitized-write', 'notifications'].includes(perm)) return true;
  return perm === 'display-capture' && isCallPage((details && details.requestingUrl) || (wc && wc.getURL()));
}

/* Screen sharing inside a call: Windows has no built-in picker in Electron, so the call page shows a small list of
   screens / windows. Only our own call page may capture. (Screen protection keeps this app's windows black.) */
function allowScreenShare(ses) {
  ses.setDisplayMediaRequestHandler(async (request, callback) => {
    const deny = () => { try { callback({}); } catch (_) {} };
    try {
      const frame = request.frame;
      if (!frame || !isCallPage(frame.url)) return deny();
      const sources = await desktopCapturer.getSources({ types: ['screen', 'window'], thumbnailSize: { width: 320, height: 180 } });
      const list = sources.filter((s) => !s.thumbnail.isEmpty()).slice(0, 24)
        .map((s) => ({ id: s.id, name: s.name, img: s.thumbnail.toDataURL() }));
      if (!list.length) return deny();
      const id = await frame.executeJavaScript(`new Promise((done) => {
        const list = ${JSON.stringify(list)};
        const o = document.createElement('div');
        o.style.cssText = 'position:fixed;inset:0;z-index:2147483647;background:#000d;display:flex;flex-direction:column;align-items:center;overflow:auto;padding:24px;color:#fff;font-family:Segoe UI,sans-serif';
        const h = document.createElement('h3'); h.textContent = 'Choose what to share'; o.appendChild(h);
        const g = document.createElement('div'); g.style.cssText = 'display:flex;flex-wrap:wrap;gap:12px;justify-content:center'; o.appendChild(g);
        const end = (v) => { o.remove(); done(v); };
        list.forEach((s) => {
          const b = document.createElement('button'); b.style.cssText = 'width:240px;border:2px solid #333;border-radius:12px;background:#1b1e25;color:#fff;padding:8px;cursor:pointer';
          const i = document.createElement('img'); i.src = s.img; i.style.cssText = 'width:100%;border-radius:6px';
          const n = document.createElement('div'); n.textContent = s.name; n.style.cssText = 'margin-top:6px;font-size:12.5px;white-space:nowrap;overflow:hidden;text-overflow:ellipsis';
          b.append(i, n); b.onclick = () => end(s.id); g.appendChild(b);
        });
        const c = document.createElement('button'); c.textContent = 'Cancel'; c.style.cssText = 'margin-top:18px;border:0;border-radius:18px;background:#ff7719;color:#fff;padding:9px 26px;cursor:pointer';
        c.onclick = () => end(''); o.appendChild(c); document.body.appendChild(o);
      })`);
      const chosen = sources.find((s) => s.id === id);
      if (!chosen) return deny();
      callback({ video: chosen });
    } catch (e) { console.error('screen share', e); deny(); }
  });
}

/* Open a URL in a child window (inside the app, not the system browser).
   Used for YouTube, Google, YouTube Studio and any external https link. */
function openChild(url, title, opts) {
  opts = opts || {};
  // If a child with this URL already exists, just focus it (not for "New window" / incognito)
  if (!opts.forceNew) for (const w of BrowserWindow.getAllWindows()) {
    if (w !== win && !w.isDestroyed()) {
      try { if (w.webContents.getURL() === url) { w.focus(); return; } } catch (_) {}
    }
  }

  const child = new BrowserWindow({
    width: 1200, height: 820,
    minWidth: 800, minHeight: 500,
    autoHideMenuBar: true,
    title: title || 'Rajib E-Face',
    parent: win || undefined,
    webPreferences: {
      partition: opts.partition || EXT_PARTITION,   // same session as the Safe Browser tabs: logins are kept + Chrome user-agent (incognito: its own temporary session)
      preload: path.join(__dirname, 'ext-preload.js'),
      sandbox: true,
      contextIsolation: true,
      nodeIntegration: false,
      devTools: !PACKAGED,
    },
  });
  protect(child);
  child.setMenuBarVisibility(false);

  // Top bar with Back / Forward / Close — injected after every navigation
  child.webContents.on('did-finish-load', () => {
    if (isCallPage(child.webContents.getURL())) return;   // the call page has its own buttons; the bar would cover them
    child.webContents.executeJavaScript(`
      (function() {
        if (document.getElementById('__rt_child_bar')) return;
        var bar = document.createElement('div');
        bar.id = '__rt_child_bar';
        bar.style.cssText = 'position:fixed;top:0;left:0;right:0;z-index:2147483647;display:flex;align-items:center;gap:4px;padding:4px 8px;background:rgba(20,20,30,.92);box-shadow:0 2px 8px rgba(0,0,0,.4);backdrop-filter:blur(6px);font-family:system-ui,sans-serif;height:42px;';
        function btn(txt, title, fn) {
          var b = document.createElement('button');
          b.textContent = txt; b.title = title;
          b.style.cssText = 'width:32px;height:32px;border:0;border-radius:50%;background:rgba(255,255,255,.12);color:#fff;font-size:16px;cursor:pointer;flex-shrink:0;';
          b.onmouseenter = function(){ b.style.background='rgba(255,255,255,.28)'; };
          b.onmouseleave = function(){ b.style.background='rgba(255,255,255,.12)'; };
          b.onclick = fn; return b;
        }
        bar.appendChild(btn('←','Back', function(){ history.back(); }));
        bar.appendChild(btn('→','Forward', function(){ history.forward(); }));
        bar.appendChild(btn('⟳','Refresh', function(){ location.reload(); }));
        var INC = ${opts.incognito ? 'true' : 'false'};
        if (INC) bar.style.background = 'rgba(38,28,66,.96)';
        var title = document.createElement('span');
        title.style.cssText = 'flex:1;color:#ddd;font-size:13px;overflow:hidden;white-space:nowrap;text-overflow:ellipsis;text-align:center;';
        title.textContent = (INC ? '🕶 Incognito — ' : '') + (document.title || location.hostname);
        bar.appendChild(title);
        bar.appendChild(btn('✕','Close window', function(){ window.close(); }));
        (document.body||document.documentElement).prepend(bar);
        // Push content down so bar doesn't overlap
        document.documentElement.style.marginTop = '42px';
      })();
    `).catch(() => {});
  });

  child.loadURL(url);
  if (isCallPage(url)) child.maximize();

  // Links inside the child that open new windows → load in same child
  child.webContents.setWindowOpenHandler(({ url: u }) => {
    try {
      const parsed = new URL(u);
      if (parsed.protocol === 'https:') { child.loadURL(u); }
      else if (parsed.protocol === 'mailto:' || parsed.protocol === 'tel:') { shell.openExternal(u); }
    } catch (_) {}
    return { action: 'deny' };
  });
}

// A new exe build drops the old HTTP cache once, so the newest website (GitHub Pages caches pages for ~10 min) loads at the first start.
async function freshCacheOnce() {
  try {
    const f = path.join(app.getPath('userData'), 'cache-ver.txt');
    let prev = ''; try { prev = fs.readFileSync(f, 'utf8'); } catch (_) {}
    if (prev !== app.getVersion()) {
      await session.defaultSession.clearCache();
      fs.writeFileSync(f, app.getVersion());
    }
  } catch (_) {}
}

function create() {
  win = new BrowserWindow({
    width: 1280, height: 820, minWidth: 900, minHeight: 600, show: false,
    backgroundColor: '#ffffff', title: 'Rajib E-Face', autoHideMenuBar: true,
    // custom title bar (drawn by preload.js); Windows draws only the min / max / close buttons
    titleBarStyle: 'hidden',
    titleBarOverlay: { color: '#ffffff', symbolColor: '#1f2937', height: 28 },
    icon: path.join(__dirname, 'build', 'icon.png'),
    webPreferences: {
      contextIsolation: true,
      sandbox: true,
      nodeIntegration: false,
      devTools: !PACKAGED,
      backgroundThrottling: false,
      webviewTag: true, // embedded YouTube / Studio / Google view (index.html → openExtView)
      preload: path.join(__dirname, 'preload.js'),
    },
  });
  protect(win);
  if (pref('alwaysOnTop', false)) { try { win.setAlwaysOnTop(true); } catch (_) {} }
  // Local splash paints almost instantly, so the window appears right after the click.
  win.once('ready-to-show', () => { win.maximize(); if (!startHidden) win.show(); startHidden = false; });
  // Closing the window only hides it to the tray, so update / admin-panel notifications and Focus Mode keep working.
  win.on('close', (e) => {
    if (forceQuit || !bgIcon) return;
    if (!pref('closeToTray', true) && !focus.isActive()) { forceQuit = true; return; } // setting: close = quit
    e.preventDefault();
    win.hide();
    safety.clean().catch(() => {});   // gone to the tray: drop caches (logins stay)
    stopAllMedia(); // window is hidden → course / YouTube videos must not keep playing in the background
  });
  win.on('show', unmuteAll);
  win.on('closed', () => { win = null; });
  win.setMenuBarVisibility(false);

  const wc = win.webContents;
  // Start loading the real site as soon as the splash is up.
  let siteStarted = false;
  wc.on('did-finish-load', () => {
    if (!siteStarted) { siteStarted = true; freshCacheOnce().finally(() => { if (win) win.loadURL(SITE); }); return; }
    if (!offlineHandling && !warmedOnce && wc.getURL().startsWith(SITE_ORIGIN)) setTimeout(warmCache, 3000);
  });
  wc.on('did-finish-load', () => {
    if (pendingFocusView && wc.getURL().startsWith(SITE_ORIGIN)) { pendingFocusView = false; setTimeout(sendFocusShow, 600); }
    if (wc.getURL().startsWith(SITE_ORIGIN)) setTimeout(() => pdfreader.flush(pdfCtx), 900);   // a PDF opened from Explorer while the site was loading
  });
  wc.on('did-fail-load', (_e, code, _d, url, isMain) => {
    if (!isMain || code === -3 || !url.startsWith('http')) return;
    // network failed: if a saved copy of the site exists, serve it; otherwise show the offline page
    if (!offlineHandling && hasCache(SITE)) { setOfflineHandling(true); win.loadURL(SITE); return; }
    win.loadFile(path.join(__dirname, 'offline.html'));
  });
  wc.on('will-navigate', (e, url) => {
    if (url === 'app://retry') { e.preventDefault(); setOfflineHandling(false); win.loadURL(SITE); }
  });
  // Links that open new windows from the main site → child window inside app
  wc.setWindowOpenHandler(({ url }) => {
    try {
      const u = new URL(url);
      if (u.protocol === 'https:') openChild(url);
      else if (u.protocol === 'mailto:' || u.protocol === 'tel:') shell.openExternal(url);
    } catch (_) {}
    return { action: 'deny' };
  });
  win.loadFile(path.join(__dirname, 'splash.html'));
}



/* ---------- Tray, background mode, start with Windows ----------
   The window hides instead of closing, so the site's admin-panel notifications and the update check keep
   running while the window is closed. Focus Mode can't be quit while a session is active. */
let hintedTray = false;
const PREFS = () => path.join(app.getPath('userData'), 'prefs.json');
function readPrefs() { try { return JSON.parse(fs.readFileSync(PREFS(), 'utf8')) || {}; } catch (_) { return {}; } }
function writePrefs(p) { try { fs.writeFileSync(PREFS(), JSON.stringify(p)); } catch (_) {} }
function pref(k, d) { const p = readPrefs(); return p[k] === undefined ? d : p[k]; } // settings panel (sidebar): notifications, screenProtect, autostart, closeToTray
function autostartOn() { const p = readPrefs(); return p.autostart !== false; } // default: on
function applyAutostart(on) {
  if (!PACKAGED) return; // never register the dev electron.exe
  try { app.setLoginItemSettings({ openAtLogin: !!on, args: ['--hidden'] }); } catch (_) {}
}
/* Pause every <video>/<audio> in the main page, its iframes (YouTube embeds) and the Safe Browser webviews, and mute them.
   The page itself keeps running (backgroundThrottling:false) so notifications / update checks still work. */
const PAUSE_JS = "(function(){try{document.querySelectorAll('video,audio').forEach(function(m){try{m.pause()}catch(e){}});" +
  "var yt=document.querySelector('.html5-video-player');if(yt&&yt.pauseVideo)yt.pauseVideo();}catch(e){}})();";
function stopAllMedia() {
  try {
    if (!win || win.isDestroyed()) return;
    const host = win.webContents;
    const all = [host].concat(require('electron').webContents.getAllWebContents().filter((w) => {
      try { return w.hostWebContents === host; } catch (_) { return false; }
    }));
    all.forEach((w) => {
      try {
        if (w.isDestroyed()) return;
        w.setAudioMuted(true);
        const frames = (w.mainFrame && w.mainFrame.framesInSubtree) || [];
        frames.forEach((f) => { try { f.executeJavaScript(PAUSE_JS).catch(() => {}); } catch (_) {} });
        if (!frames.length) w.executeJavaScript(PAUSE_JS).catch(() => {});
      } catch (_) {}
    });
  } catch (_) {}
}
function unmuteAll() {
  try {
    if (!win || win.isDestroyed()) return;
    const host = win.webContents;
    [host].concat(require('electron').webContents.getAllWebContents().filter((w) => { try { return w.hostWebContents === host; } catch (_) { return false; } }))
      .forEach((w) => { try { if (!w.isDestroyed()) w.setAudioMuted(false); } catch (_) {} });
  } catch (_) {}
}
function showMain() {
  if (!win || win.isDestroyed()) { startHidden = false; create(); return; }
  if (win.isMinimized()) win.restore();
  unmuteAll();
  win.show(); win.focus();
}
function trayMenu() {
  const active = focus.isActive();
  return Menu.buildFromTemplate([
    { label: 'Open Rajib E-Face', click: showMain },
    { label: active ? 'Focus Mode (চলছে)' : 'Focus Mode', click: () => focus.openWindow() },
    { label: 'LaTeX Compiler', click: () => latex.openWindow() },
    { type: 'separator' },
    {
      label: 'Start with Windows', type: 'checkbox', checked: autostartOn() || active, enabled: !active,
      click: (item) => { const p = readPrefs(); p.autostart = item.checked; writePrefs(p); applyAutostart(item.checked); },
    },
    { type: 'separator' },
    { label: active ? 'Quit (Focus চলার সময় বন্ধ করা যাবে না)' : 'Quit', enabled: !active, click: () => { forceQuit = true; app.quit(); } },
  ]);
}
function initTray() {
  try {
    const img = nativeImage.createFromPath(path.join(__dirname, 'build', 'icon.png'));
    if (img.isEmpty()) return; // no icon → no background mode → the close button keeps its normal behaviour
    bgIcon = true;
    if (!pref('trayIcon', true)) return; // hidden background mode (like Telegram): no tray icon, process keeps running, notifications keep coming
    tray = new Tray(img.resize({ width: 16, height: 16 }));
    tray.setToolTip('Rajib E-Face');
    tray.setContextMenu(trayMenu());
    tray.on('click', showMain);
  } catch (_) { tray = null; }
}
// Settings toggle: show / hide the tray icon live. Hidden = the app still runs in the background; open it again by starting the shortcut.
function applyTrayIcon(on) {
  if (!bgIcon) return;
  if (on && !tray) initTray();
  else if (!on && tray) { try { tray.destroy(); } catch (_) {} tray = null; }
}
// Focus Mode now opens INSIDE the app (a view of the website: sidebar + title bar stay) instead of replacing the window.
let pendingFocusView = false;
function sendFocusShow() { if (win && !win.isDestroyed()) win.webContents.send('focus:show'); }
function openFocusView() {
  showMain();
  if (win && !win.isDestroyed() && win.webContents.getURL().startsWith(SITE_ORIGIN)) sendFocusShow();
  else pendingFocusView = true; // site not loaded yet (splash / offline page): open the view as soon as it is
}
function refreshTrayMenu() { if (tray) tray.setContextMenu(trayMenu()); }

let cacheCleanedOnQuit = false;
app.on('before-quit', (e) => {
  if (!forceQuit && focus.isActive()) { e.preventDefault(); return; } // a Focus session is running
  if (cacheCleanedOnQuit) return;
  // real quit: wipe caches first (max 2.5 s), then quit for real. Cookies / logins are kept.
  e.preventDefault(); cacheCleanedOnQuit = true;
  Promise.race([safety.clean(), new Promise((r) => setTimeout(r, 2500))]).catch(() => {}).finally(() => app.quit());
});
app.on('session-end', () => { forceQuit = true; });
app.on('will-quit', () => { focus.stop(); });

/* ---------- Auto update (GitHub Releases) ----------
   CI publishes a new version on every push to web-exe/**.
   The app silently checks every 5 seconds; when a newer version exists it shows a
   Windows notification and a banner at the top. A fixed button (bottom-right) lets the
   user check manually. Clicking the update button downloads and restarts into the new version. */
const CHECK_EVERY_MS = 5000;
let autoUpdater = null;
let checking = false;
let flashTimer = null;
let updateState = { status: 'idle', version: null, percent: 0, current: app.getVersion() };

function sendUpdateState() {
  if (win && !win.isDestroyed()) win.webContents.send('update:state', updateState);
}
function setUpdate(patch) { updateState = Object.assign({}, updateState, patch); sendUpdateState(); }
// short-lived message on the manual button (up to date / error), then back to idle
function flash(status) {
  setUpdate({ status });
  clearTimeout(flashTimer);
  flashTimer = setTimeout(() => { if (updateState.status === status) setUpdate({ status: 'idle' }); }, 3500);
}

function startDownload() {
  if (!autoUpdater || updateState.status !== 'available') return;
  setUpdate({ status: 'downloading', percent: 0 });
  autoUpdater.downloadUpdate().catch(() => setUpdate({ status: 'available' }));
}

// manual = true when the user pressed the check button (shows progress/result)
function checkNow(manual) {
  if (!autoUpdater) { if (manual) flash('uptodate'); return; }
  const st = updateState.status;
  if (checking || st === 'downloading' || st === 'installing') return;
  if (manual) { clearTimeout(flashTimer); setUpdate({ status: 'checking' }); }
  checking = true;
  autoUpdater.checkForUpdates()
    .then((r) => {
      // update-available / update-not-available events do the state change; this covers the manual "no update" case
      if (manual && updateState.status === 'checking') flash('uptodate');
      return r;
    })
    .catch(() => { if (manual) flash('error'); else if (updateState.status === 'checking') setUpdate({ status: 'idle' }); })
    .finally(() => { checking = false; });
}

function initUpdater() {
  if (!PACKAGED) return; // no updates in dev (npm start)
  try { autoUpdater = require('electron-updater').autoUpdater; } catch (_) { return; }
  autoUpdater.autoDownload = false;
  autoUpdater.autoInstallOnAppQuit = true;

  autoUpdater.on('update-available', (info) => {
    const first = updateState.version !== info.version;
    setUpdate({ status: 'available', version: info.version, percent: 0 });
    if (first && Notification.isSupported() && pref('notifications', true)) {
      const n = new Notification({
        title: 'Rajib E-Face — নতুন আপডেট',
        body: 'Version ' + info.version + ' এসেছে। আপডেট করতে ক্লিক করুন।',
        icon: path.join(__dirname, 'build', 'icon.png'),
      });
      n.on('click', () => { if (win) { if (win.isMinimized()) win.restore(); win.show(); win.focus(); } startDownload(); });
      n.show();
    }
  });
  autoUpdater.on('update-not-available', () => {
    if (updateState.status === 'available') setUpdate({ status: 'idle', version: null });
  });
  autoUpdater.on('download-progress', (p) => setUpdate({ status: 'downloading', percent: Math.round(p.percent || 0) }));
  autoUpdater.on('update-downloaded', () => {
    setUpdate({ status: 'installing', percent: 100 });
    // NOT silent: the one-click installer shows its own "Installing…" progress window while it closes the old version and
    // installs the new one (a silent install showed nothing for ~40 s). It relaunches the new version when it is done.
    setTimeout(() => { forceQuit = true; autoUpdater.quitAndInstall(false, true); }, 150);
  });
  autoUpdater.on('error', () => {
    if (updateState.status === 'downloading') setUpdate({ status: 'available' });
  });

  checkNow(false);
  setInterval(() => checkNow(false), CHECK_EVERY_MS).unref();
}

ipcMain.on('update:install', () => startDownload());
ipcMain.on('update:check', () => checkNow(true));
ipcMain.on('update:get', () => sendUpdateState());

// IPC: website → native Windows notification (admin panel push)
ipcMain.on('notify:show', (_e, title, body) => {
  if (!Notification.isSupported() || !pref('notifications', true)) return;
  const n = new Notification({
    title: String(title || 'Rajib E-Face'),
    body: String(body || ''),
    icon: path.join(__dirname, 'build', 'icon.png'),
    silent: !pref('notifySound', true),
  });
  n.on('click', () => {
    if (win) { if (win.isMinimized()) win.restore(); win.show(); win.focus(); }
  });
  n.show();
});

// IPC: sidebar Settings panel (index.html). Only the main window may call these.
function settingsState() {
  return { notifications: !!pref('notifications', true), screenProtect: !!pref('screenProtect', true), autostart: autostartOn(),
           closeToTray: !!pref('closeToTray', true), trayIcon: !!pref('trayIcon', true), notifySound: !!pref('notifySound', true), alwaysOnTop: !!pref('alwaysOnTop', false),
           gpuOff: !!pref('gpuOff', false), adultBlock: !!pref('adultBlock', true), adultExternal: !!pref('adultExternal', true), version: app.getVersion(), packaged: PACKAGED };
}
ipcMain.handle('settings:get', (e) => (trusted(e) ? settingsState() : null));
ipcMain.handle('settings:set', (e, key, val) => {
  if (!trusted(e) || !['notifications', 'screenProtect', 'autostart', 'closeToTray', 'trayIcon', 'notifySound', 'alwaysOnTop', 'gpuOff', 'adultBlock', 'adultExternal'].includes(key)) return null;
  val = !!val;
  if (key === 'autostart' && !val && focus.isActive()) return settingsState(); // Focus session running: keep Start-with-Windows on
  const p = readPrefs(); p[key] = val; writePrefs(p);
  if (key === 'screenProtect') BrowserWindow.getAllWindows().forEach((w) => { try { if (!w.isDestroyed()) w.setContentProtection(val); } catch (_) {} });
  if (key === 'autostart') applyAutostart(val);
  if (key === 'trayIcon') applyTrayIcon(val);
  if (key === 'alwaysOnTop' && win && !win.isDestroyed()) { try { win.setAlwaysOnTop(val); } catch (_) {} }
  if (key === 'adultBlock') adultBlockOn = val;
  if (key === 'adultExternal') focus.setExtAdult(val);
  if (key === 'gpuOff') { setTimeout(() => { forceQuit = true; app.relaunch(); app.exit(0); }, 400); return settingsState(); }
  refreshTrayMenu();
  return settingsState();
});
ipcMain.handle('settings:testNotify', (e) => {
  if (!trusted(e) || !Notification.isSupported()) return false;
  const on = !!pref('notifications', true);
  if (!on) return 'off';
  new Notification({ title: 'Rajib E-Face', body: 'Test notification — সব ঠিক আছে ✓', icon: path.join(__dirname, 'build', 'icon.png'), silent: !pref('notifySound', true) }).show();
  return true;
});
ipcMain.handle('settings:clearCache', async (e) => {
  if (!trusted(e)) return false;
  try { await session.defaultSession.clearCache(); await session.fromPartition(EXT_PARTITION).clearCache(); } catch (_) { return false; }
  return true;
});

// IPC: sidebar "Wi-Fi Name" button → name (SSID) of the Wi-Fi this PC is connected to. Main window only, read-only
// (netsh wlan show interfaces). chcp 65001 so non-Latin SSIDs (e.g. Bangla) come back as proper UTF-8.
ipcMain.handle('wifi:name', (e) => new Promise((resolve) => {
  if (!trusted(e)) return resolve(null);
  if (process.platform !== 'win32') return resolve({ ssid: null, reason: 'unsupported' });
  execFile('cmd.exe', ['/d', '/s', '/c', 'chcp 65001>nul & netsh wlan show interfaces'],
    { windowsHide: true, timeout: 4000, encoding: 'utf8' }, (err, out) => {
      if (err) return resolve({ ssid: null, reason: 'unavailable' });
      const m = /^\s*SSID\s*:\s*(.+?)\s*$/m.exec(String(out || ''));
      resolve({ ssid: m ? m[1] : null, reason: m ? '' : 'disconnected' });
    });
}));

// IPC: sidebar "Wi-Fi Hotspot" button → Windows Mobile Hotspot (state / on / off). Main window only.
// Uses the WinRT NetworkOperatorTetheringManager through Windows PowerShell (no extra install needed).
function hotspotRun(action, preferName) {
  return new Promise((resolve) => {
    if (process.platform !== 'win32') return resolve({ ok: false, reason: 'unsupported' });
    const ps = [
      '$ErrorActionPreference="Stop"',
      '[Console]::OutputEncoding=[System.Text.Encoding]::UTF8',
      'try{',
      'Add-Type -AssemblyName System.Runtime.WindowsRuntime',
      '$asTask=([System.WindowsRuntimeSystemExtensions].GetMethods()|Where-Object{$_.Name -eq "AsTask" -and $_.GetParameters().Count -eq 1 -and $_.GetParameters()[0].ParameterType.Name -eq \'IAsyncOperation`1\'})[0]',
      'function Await($op,$t){$m=$asTask.MakeGenericMethod($t);$k=$m.Invoke($null,@($op));$k.Wait(-1)|Out-Null;$k.Result}',
      '$asTaskAction=([System.WindowsRuntimeSystemExtensions].GetMethods()|Where-Object{$_.Name -eq "AsTask" -and $_.GetParameters().Count -eq 1 -and $_.GetParameters()[0].ParameterType.Name -eq "IAsyncAction"})[0]',
      'function AwaitAction($op){$k=$asTaskAction.Invoke($null,@($op));$k.Wait(-1)|Out-Null}',
      '[Windows.Networking.Connectivity.NetworkInformation,Windows.Networking.Connectivity,ContentType=WindowsRuntime]|Out-Null',
      '[Windows.Networking.NetworkOperators.NetworkOperatorTetheringManager,Windows.Networking.NetworkOperators,ContentType=WindowsRuntime]|Out-Null',
      /* Windows' own "default internet connection" pick (GetInternetConnectionProfile) is what the hotspot binds
         to, and it can pick a different adapter than the one actually carrying internet (which is how a PC with
         working internet ends up with a hotspot that routes nowhere). If we know which connection it should be
         (the broadband entry), explicitly look for that profile among ALL profiles first and use it instead. */
      '$all=[Windows.Networking.Connectivity.NetworkInformation]::GetConnectionProfiles()',
      '$diag=($all|ForEach-Object{try{$_.ProfileName+":"+[string]$_.GetNetworkConnectivityLevel()}catch{$_.ProfileName+":?"}}) -join ", "',
      '$cp=$null',
      /* Name match only (no connectivity-level filter — that enum check was silently excluding the real
         connection), case-insensitive and trimmed; PowerShell -eq already ignores case. */
      (preferName ? '$cp=$all|Where-Object{$_.ProfileName.Trim() -eq ' + psLit(preferName.trim()) + '}|Select-Object -First 1' : ''),
      'if($cp -eq $null){$cp=[Windows.Networking.Connectivity.NetworkInformation]::GetInternetConnectionProfile()}',
      'if($cp -eq $null){Write-Output (@{ok=$false;reason="noconnection";diag=$diag}|ConvertTo-Json -Compress);exit}',
      '$mgr=[Windows.Networking.NetworkOperators.NetworkOperatorTetheringManager]::CreateFromConnectionProfile($cp)',
      '$act="' + action + '"',
      '$err=""',
      /* Default band is often 2.4GHz-only (for old-device compatibility), which is much slower than the PC's
         own connection speed — this adapter is dual-band, so allow 5GHz too (Auto still falls back to 2.4GHz
         for any phone that doesn't support 5GHz, so nothing stops connecting). Only touched while off, since
         reconfiguring a live access point can itself bounce it. */
      'if($act -eq "on" -and $mgr.TetheringOperationalState -ne 1){',
      '  try{',
      '    $bandCfg=$mgr.GetCurrentAccessPointConfiguration()',
      '    if($bandCfg.Band -ne [Windows.Networking.NetworkOperators.TetheringWiFiBand]::Auto){',
      '      $bandCfg.Band=[Windows.Networking.NetworkOperators.TetheringWiFiBand]::Auto',
      '      AwaitAction ($mgr.ConfigureAccessPointAsync($bandCfg))',
      '    }',
      '  }catch{}',
      '  $r=Await ($mgr.StartTetheringAsync()) ([Windows.Networking.NetworkOperators.NetworkOperatorTetheringOperationResult]);if($r.Status -ne 0){$err=[string]$r.Status}',
      '}',
      'if($act -eq "off" -and $mgr.TetheringOperationalState -eq 1){$r=Await ($mgr.StopTetheringAsync()) ([Windows.Networking.NetworkOperators.NetworkOperatorTetheringOperationResult]);if($r.Status -ne 0){$err=[string]$r.Status}}',
      '$cfg=$mgr.GetCurrentAccessPointConfiguration()',
      'Write-Output (@{ok=($err -eq "");reason=$err;on=($mgr.TetheringOperationalState -eq 1);ssid=$cfg.Ssid;band=[string]$cfg.Band;clients=$mgr.ClientCount;profile=[string]$cp.ProfileName;diag=$diag}|ConvertTo-Json -Compress)',
      '}catch{Write-Output (@{ok=$false;reason=[string]$_.Exception.Message}|ConvertTo-Json -Compress)}',
    ].join('\n');
    const enc = Buffer.from(ps, 'utf16le').toString('base64');
    execFile('powershell.exe', ['-NoProfile', '-NonInteractive', '-ExecutionPolicy', 'Bypass', '-EncodedCommand', enc],
      { windowsHide: true, timeout: 25000, encoding: 'utf8' }, (err, out) => {
        if (err && !out) return resolve({ ok: false, reason: 'unavailable' });
        try { resolve(JSON.parse(String(out || '').trim().split(/\r?\n/).pop())); }
        catch (_) { resolve({ ok: false, reason: 'unavailable' }); }
      });
  });
}
function preferredBroadbandName() { const es = broadbandEntries(); return es.length ? es[0].name : undefined; }
ipcMain.handle('hotspot:state', (e) => trusted(e) ? hotspotRun('state', preferredBroadbandName()) : null);
ipcMain.handle('hotspot:toggle', (e, on) => {
  if (!trusted(e)) return null;
  if (!on) writePrefs({ ...readPrefs(), netHotspot: false });
  return hotspotRun(on ? 'on' : 'off', preferredBroadbandName());
});

/* PC Internet page: dial the Windows broadband (PPPoE) entry with rasdial, using the sign-in Windows has saved.
   Auto connect runs at app start and every 30 s; the hotspot is switched on once after each new connection. */
function broadbandEntries() {
  const list = [];
  [process.env.APPDATA, process.env.ProgramData].filter(Boolean).forEach((base) => {
    const book = path.join(base, 'Microsoft', 'Network', 'Connections', 'Pbk', 'rasphone.pbk');
    let text = '';
    try { const b = fs.readFileSync(book); text = b.toString(b[0] === 0xFF && b[1] === 0xFE ? 'utf16le' : 'utf8'); } catch (_) { return; }
    text.split(/^(?=\[)/m).forEach((part) => {
      const m = /^\uFEFF?\[(.+)\]/.exec(part);
      if (m && /^DEVICE=PPPoE/im.test(part)) list.push({ name: m[1], book });
    });
  });
  return list;
}
function rasdial(args) {
  return new Promise((resolve) => execFile('rasdial.exe', args, { windowsHide: true, timeout: 40000, encoding: 'utf8' },
    (err, out) => resolve({ ok: !err, code: err ? err.code : 0, out: String(out || '') })));
}
async function netState() {
  const entry = broadbandEntries().find((x) => x.name === pref('netName', '')) || broadbandEntries()[0];
  const r = entry ? await rasdial([]) : { out: '' };
  return { entry, name: entry ? entry.name : '', connected: !!entry && r.out.split(/\r?\n/).some((l) => l.trim() === entry.name),
    auto: !!pref('netAuto', true), last: netLast, user: pref('netUser', ''), autoHotspot: !!pref('netHotspot', false) };
}
let netBusy = false, netLast = '', netWaitUntil = 0, netWasUp = null;
/* net.log: the last 200 events, shown by the Log button. Never write the password here. */
const NETLOG = () => path.join(app.getPath('userData'), 'net.log');
function netLogRead() { try { return fs.readFileSync(NETLOG(), 'utf8'); } catch (_) { return ''; } }
function netLog(msg) {
  const lines = netLogRead().split('\n').filter(Boolean).slice(-199);
  lines.push(new Date().toLocaleString() + '  ' + msg);
  try { fs.writeFileSync(NETLOG(), lines.join('\n') + '\n'); } catch (_) {}
}
const NET_WHY = {
  619: 'port বন্ধ হয়ে গেছে, একটু পরে আবার চেষ্টা করুন',
  629: 'server connection কেটে দিয়েছে',
  651: 'modem/ONU বা cable থেকে সাড়া নেই',
  678: 'ISP server থেকে সাড়া নেই, cable/ONU দেখুন',
  691: 'ISP login reject করেছে: username/password ভুল, account বন্ধ, অথবা আগের session এখনো খোলা / MAC বাঁধা',
  756: 'আরেকটা dial আগে থেকেই চলছে',
};
/* Optional saved sign-in (password encrypted by Windows via safeStorage), for when Windows has none of its own. */
function netLogin() {
  try {
    const user = pref('netUser', '');
    return user ? [user, safeStorage.decryptString(Buffer.from(pref('netPass', ''), 'base64'))] : [];
  } catch (_) { return []; }
}
/* Windows' own "Connect" button asks no password because it already has one saved for this entry (RAS credential
   store, via "Save this user name and password" — different from, and not reachable through, a bare rasdial call).
   Pull that saved username/password out with the real RAS API (RasGetEntryDialParams) and dial with it directly,
   so the app logs in exactly the way the manual Connect button does, with nothing retyped. */
function psLit(s) { return "'" + String(s).replace(/'/g, "''") + "'"; }
/* Try RasGetEntryDialParams twice: once against the exact phonebook file (book), once with $null (RAS' own
   default/merged search across the per-user and all-users phonebooks). Some all-users entries only resolve
   through the second form. Reports rc/win32 error back too (never the password) so a failure can be diagnosed
   from the Log even without hands-on access to the PC. */
function netDialPS(name, book) {
  return new Promise((resolve) => {
    const ps = [
      '$ErrorActionPreference="Stop"',
      '[Console]::OutputEncoding=[System.Text.Encoding]::UTF8',
      'try{',
      'Add-Type -TypeDefinition @\'',
      'using System;using System.Runtime.InteropServices;',
      'public static class RasCred{',
      '[StructLayout(LayoutKind.Sequential,CharSet=CharSet.Unicode)]public struct P{',
      'public int dwSize;',
      '[MarshalAs(UnmanagedType.ByValTStr,SizeConst=257)]public string szEntryName;',
      '[MarshalAs(UnmanagedType.ByValTStr,SizeConst=129)]public string szPhoneNumber;',
      '[MarshalAs(UnmanagedType.ByValTStr,SizeConst=129)]public string szCallbackNumber;',
      '[MarshalAs(UnmanagedType.ByValTStr,SizeConst=257)]public string szUserName;',
      '[MarshalAs(UnmanagedType.ByValTStr,SizeConst=257)]public string szPassword;',
      '[MarshalAs(UnmanagedType.ByValTStr,SizeConst=16)]public string szDomain;',
      'public int dwSubEntry;public int dwCallbackId;}',
      '[DllImport("rasapi32.dll",CharSet=CharSet.Unicode,SetLastError=true)]',
      'public static extern int RasGetEntryDialParams(string book, ref P p, ref bool pw);}',
      '\'@',
      'function TryBook($bookArg,$label){',
      '$p=New-Object "RasCred+P"',
      '$p.dwSize=[System.Runtime.InteropServices.Marshal]::SizeOf([type]"RasCred+P")',
      '$p.szEntryName=' + psLit(name),
      '$got=$false',
      '$rc=[RasCred]::RasGetEntryDialParams($bookArg,[ref]$p,[ref]$got)',
      '$le=if($rc -ne 0){[System.Runtime.InteropServices.Marshal]::GetLastWin32Error()}else{0}',
      'return @{p=$p;got=$got;rc=$rc;le=$le;label=$label}',
      '}',
      '$attempts=@()',
      '$r1=TryBook ' + psLit(book) + ' "exact-book"',
      '$attempts+=("exact-book rc=" + $r1.rc + " le=" + $r1.le + " got=" + $r1.got)',
      '$hit=$null',
      'if($r1.got -and -not [string]::IsNullOrEmpty($r1.p.szUserName)){$hit=$r1}',
      'if(-not $hit){',
      '$r2=TryBook $null "default"',
      '$attempts+=("default rc=" + $r2.rc + " le=" + $r2.le + " got=" + $r2.got)',
      'if($r2.got -and -not [string]::IsNullOrEmpty($r2.p.szUserName)){$hit=$r2}',
      '}',
      'if(-not $hit){',
      'Write-Output (@{ok=$false;reason="nocred";diag=($attempts -join "; ")}|ConvertTo-Json -Compress)',
      '}else{',
      '$proc=Start-Process -FilePath "rasdial.exe" -ArgumentList @(' + psLit(name) + ',$hit.p.szUserName,$hit.p.szPassword,"/PHONEBOOK:"+' + psLit(book) + ') -NoNewWindow -Wait -PassThru',
      'Write-Output (@{ok=($proc.ExitCode -eq 0);code=$proc.ExitCode;diag=("via " + $hit.label + "; " + ($attempts -join "; "))}|ConvertTo-Json -Compress)',
      '}',
      '}catch{Write-Output (@{ok=$false;reason=[string]$_.Exception.Message}|ConvertTo-Json -Compress)}',
    ].join('\n');
    const enc = Buffer.from(ps, 'utf16le').toString('base64');
    execFile('powershell.exe', ['-NoProfile', '-NonInteractive', '-ExecutionPolicy', 'Bypass', '-EncodedCommand', enc],
      { windowsHide: true, timeout: 40000, encoding: 'utf8' }, (err, out) => {
        if (err && !out) return resolve({ ok: false, reason: 'unavailable' });
        try { resolve(JSON.parse(String(out || '').trim().split(/\r?\n/).pop())); }
        catch (_) { resolve({ ok: false, reason: 'unavailable' }); }
      });
  });
}
/* Launch the classic Dial-up phone dialer (rasphone.exe) on this entry — this is the actual program the
   Settings "Connect" button runs, so it resolves the same saved credentials and needs nothing from us.
   It is fire-and-forget (a GUI process, may briefly flash a window, like a real click does); we just poll
   "rasdial" afterwards to see whether the entry came up. */
function rasphoneClose(name) {
  return new Promise((resolve) => {
    const ps = ['$ws = New-Object -ComObject WScript.Shell', 'if ($ws.AppActivate(' + psLit('Connect ' + name) + ')) { Start-Sleep -Milliseconds 150; $ws.SendKeys("{ESC}") }'].join('\n');
    const enc = Buffer.from(ps, 'utf16le').toString('base64');
    execFile('powershell.exe', ['-NoProfile', '-NonInteractive', '-ExecutionPolicy', 'Bypass', '-EncodedCommand', enc],
      { windowsHide: true, timeout: 8000 }, () => resolve());
  });
}
async function rasphoneDial(name) {
  await rasphoneClose(name);   // close any dialog left over from a failed earlier attempt, so they don't stack up
  return new Promise((resolve) => {
    try { execFile('rasphone.exe', ['-d', name], { windowsHide: false }, () => {}); }
    catch (_) { return resolve({ ok: false, reason: 'unavailable' }); }
    /* rasphone opens its classic "Connect <entry>" dialog with the saved username/password already filled in
       and "Connect" as the highlighted (default) button — exactly like a manual click, Enter on that dialog
       triggers it. Wait for the window, focus it, then send Enter; never touches the password field itself. */
    const ps = [
      '$ws = New-Object -ComObject WScript.Shell',
      'Start-Sleep -Milliseconds 800',
      '$ok = $false',
      'for ($i = 0; $i -lt 16; $i++) {',
      '  if ($ws.AppActivate(' + psLit('Connect ' + name) + ')) { $ok = $true; break }',
      '  Start-Sleep -Milliseconds 300',
      '}',
      'if ($ok) { Start-Sleep -Milliseconds 200; $ws.SendKeys("~") }',
      'if ($ok) { Write-Output "activated" } else { Write-Output "notfound" }',
    ].join('\n');
    const enc = Buffer.from(ps, 'utf16le').toString('base64');
    execFile('powershell.exe', ['-NoProfile', '-NonInteractive', '-ExecutionPolicy', 'Bypass', '-EncodedCommand', enc],
      { windowsHide: true, timeout: 15000, encoding: 'utf8' }, (_e, out) => { netLog('rasphone dialog: ' + String(out || '').trim()); });
    let tries = 0;
    const poll = () => {
      tries++;
      rasdial([]).then((out) => {
        if (out.out.split(/\r?\n/).some((l) => l.trim() === name)) return resolve({ ok: true });
        if (tries >= 12) return resolve({ ok: false, reason: 'timeout' });
        setTimeout(poll, 2000);
      });
    };
    setTimeout(poll, 2800);
  });
}
/* "Dialled" is not the same as "internet works", so ask Microsoft's connectivity test page. */
async function netOnline() {
  try {
    const r = await net.fetch('http://www.msftconnecttest.com/connecttest.txt', { cache: 'no-store', signal: AbortSignal.timeout(6000) });
    return (await r.text()).startsWith('Microsoft Connect Test');
  } catch (_) { return false; }
}
async function netConnect() {
  if (netBusy) return { ok: false, code: 'busy' };
  netBusy = true;
  try {
    const s = await netState();
    if (!s.entry) return { ok: false, code: 'noentry' };
    if (!s.connected && Date.now() < netWaitUntil) return { ok: false, code: 'cooldown', waitSec: Math.ceil((netWaitUntil - Date.now()) / 1000) };
    let r = { ok: true, code: 0 };
    if (!s.connected) {
      /* Windows keeps a per-user phonebook (%APPDATA%) and an all-users one (%ProgramData%). If an entry with the
         same name exists in both, only one of them may actually have the saved password — try every copy in turn
         and stop at the first that works, so a stale duplicate elsewhere never silently blocks the real one. */
      const entries = broadbandEntries();
      const appBook = process.env.APPDATA ? path.join(process.env.APPDATA, 'Microsoft', 'Network', 'Connections', 'Pbk', 'rasphone.pbk') : '';
      const label = (b) => b === appBook ? 'per-user' : 'all-users';
      if (entries.length > 1) netLog(entries.length + 'টি broadband entry পাওয়া গেছে: ' + entries.map((e) => label(e.book)).join(', '));
      const login = netLogin();
      for (const ent of entries) {
        const lab = label(ent.book);
        if (login.length) {
          netLog('dial শুরু: ' + ent.name + ' [' + lab + '] (app এ save করা login)');
          r = await rasdial([ent.name, ...login, '/PHONEBOOK:' + ent.book]);
        } else {
          netLog('dial শুরু: ' + ent.name + ' [' + lab + '] (Windows Connect বাটনের মতো — rasphone)');
          const pp = await rasphoneDial(ent.name);
          if (pp.ok) {
            r = { ok: true, code: 0 };
          } else {
            netLog('rasphone দিয়ে connect হয়নি (' + pp.reason + '), RAS credential দিয়ে চেষ্টা');
            const pr = await netDialPS(ent.name, ent.book);
            if (pr.diag) netLog('RAS credential diag [' + lab + ']: ' + pr.diag);
            if (pr.reason === 'nocred') {
              netLog('[' + lab + '] এ কোনো password retrieve করা গেলো না, password ছাড়াই চেষ্টা');
              r = await rasdial([ent.name, '/PHONEBOOK:' + ent.book]);
            } else {
              r = { ok: !!pr.ok, code: pr.ok ? 0 : (pr.code !== undefined ? pr.code : pr.reason), out: pr.reason || '' };
            }
          }
        }
        netLog(r.ok ? 'dial সফল [' + lab + ']' : 'error ' + r.code + ' [' + lab + ']: ' + (NET_WHY[r.code] || String(r.out || '').trim().replace(/\s+/g, ' ').slice(0, 300) || 'unavailable'));
        if (r.ok) break;
      }
      netWaitUntil = r.code === 691 ? Date.now() + 5 * 60000 : 0;   // repeated bad logins can get an account locked
    }
    if (!s.connected) netLast = new Date().toLocaleTimeString() + (r.ok ? ' — dial হয়েছে' : ' — error ' + r.code);
    if (r.ok && !s.connected) { netWasUp = true; hotspotRebind().catch(() => {}); }
    else if (s.connected !== netWasUp) { const was = netWasUp; netWasUp = s.connected; if (s.connected && was === false) hotspotRebind().catch(() => {}); }
    return { ok: r.ok, code: r.code };
  } finally { netBusy = false; }
}
/* The hotspot binds to whichever internet connection exists at the moment it's switched on. If it was already
   on from before broadband was dialled (or bound to a now-gone connection), phones can show "connected, no
   internet" even though the PC itself is online. A fresh dial means that binding may be stale, so switch the
   hotspot off and straight back on to re-bind it to the connection that is actually up right now. */
let hotBound = '', hotRebinding = false;
async function hotspotRebind() {
  if (hotRebinding) return;
  hotRebinding = true;
  try {
    const st = await hotspotRun('state', preferredBroadbandName());
    if (st.ok && st.on) {
      netLog('hotspot rebind করা হচ্ছে (internet connection বদলেছে)');
      await netFixRun();   // no-op/silent until the one-time setup has been done
      const want = preferredBroadbandName();
      await hotspotRun('off', want);
      await new Promise((res) => setTimeout(res, 2500));
      let on2 = await hotspotRun('on', want);
      /* Right after a fresh PPPoE dial, Windows can take a minute or two before "Broadband Connection" shows up
         as a connection profile at all — the very first retry here always finds only Ethernet (no real internet)
         and binds to that instead. Keep retrying (not just once) until it actually binds to the broadband name,
         rather than settling for whatever bound on the first attempt. */
      for (let i = 0; i < 5 && want && on2.profile !== want; i++) {
        await new Promise((res) => setTimeout(res, 20000));
        await hotspotRun('off', want);
        await new Promise((res) => setTimeout(res, 1500));
        on2 = await hotspotRun('on', want);
      }
      if (on2.ok) hotBound = on2.profile || '';
      if (on2.diag) netLog('available profiles: ' + on2.diag);
      netLog(on2.ok ? ('hotspot rebind সফল, bound to: ' + (on2.profile || '?')) : 'hotspot rebind error: ' + on2.reason);
      netDiagSnapshot('post-rebind').catch(() => {});
    } else {
      hotspotKeep().catch(() => {});
    }
  } finally { hotRebinding = false; }
}
/* While "hotspot auto on" is ticked, check every minute and switch the hotspot back on if it went off. */
let hotBusy = false, hotLastError = '';
async function hotspotKeep() {
  if (hotBusy || !pref('netHotspot', false)) return;
  hotBusy = true;
  try {
    let h = await hotspotRun('state', preferredBroadbandName());
    if (h.ok && h.on) {
      hotLastError = '';
      /* Hotspot is on, but if the internet connection it was bound to is gone/replaced (PPPoE redial, Wi-Fi switch,
         auto-redial by Windows) phones connect yet get no internet. Re-bind whenever the active profile changes. */
      if (h.profile && hotBound && h.profile !== hotBound) { hotBound = h.profile; hotBusy = false; await hotspotRebind(); }
      else if (h.profile && !hotBound) hotBound = h.profile;
      return;
    }
    if (!pref('netHotspot', false)) return;   // switched off while we were checking
    h = await hotspotRun('on', preferredBroadbandName());
    if (h.ok) { hotLastError = ''; hotBound = h.profile || ''; netLog('hotspot বন্ধ ছিল, auto on করা হলো, bound to: ' + (h.profile || '?')); }
    else if (h.reason !== hotLastError) { hotLastError = h.reason; netLog('hotspot error: ' + h.reason); }   // log a repeating error once
  } finally { hotBusy = false; }
}
/* Even with no profile change, Windows' hotspot NAT/ICS can quietly go stale after some hours — phones stay
   "Connected" but get no internet, with the PC's own internet unaffected. There's no way to test this from the
   PC side (the phone is the one failing), so refresh proactively every ~15 min rather than reactively. Brief
   (a couple of seconds) and only while the PC itself is online, so it's not done for no reason. */
let lastPeriodicRebind = 0;
async function hotspotPeriodicRebind() {
  if (!pref('netHotspot', false) || Date.now() - lastPeriodicRebind < 14 * 60000) return;
  const st = await hotspotRun('state', preferredBroadbandName());
  if (!st.ok || !st.on) return;
  if (!(await netOnline())) return;
  lastPeriodicRebind = Date.now();
  netLog('নিয়মিত hotspot rebind (প্রতি ~15 মিনিটে, ফোনে internet আটকে যাওয়া ঠেকাতে)');
  await netFixRun();
  await hotspotRebind();
}
/* Read-only: what classic ICS currently thinks every connection's sharing role is (public/private/none), never
   changes anything. Used only to show the full picture in the Log — netFixRun is what actually sets it up. */
function icsQuery() {
  return new Promise((resolve) => {
    const ps = [
      '$ErrorActionPreference="Stop"', '[Console]::OutputEncoding=[System.Text.Encoding]::UTF8', 'try{',
      '$share=New-Object -ComObject HNetCfg.HNetShare', '$rows=@()',
      'foreach($c in $share.EnumEveryConnection){',
      '$p=$share.NetConnectionProps($c)', '$cfg=$share.INetSharingConfigurationForINetConnection($c)',
      '$kind="none"', 'if($cfg.SharingEnabled){$kind=if($cfg.SharingConnectionType -eq 0){"public"}else{"private"}}',
      '$rows+=($p.Name+"("+$p.DeviceName+")="+$kind)',
      '}', 'Write-Output (@{ok=$true;ics=($rows -join ", ")}|ConvertTo-Json -Compress)',
      '}catch{Write-Output (@{ok=$false;reason=[string]$_.Exception.Message}|ConvertTo-Json -Compress)}',
    ].join('\n');
    const enc = Buffer.from(ps, 'utf16le').toString('base64');
    execFile('powershell.exe', ['-NoProfile', '-NonInteractive', '-ExecutionPolicy', 'Bypass', '-EncodedCommand', enc],
      { windowsHide: true, timeout: 15000, encoding: 'utf8' }, (err, out) => {
        if (err && !out) return resolve({ ok: false, reason: 'unavailable' });
        try { resolve(JSON.parse(String(out || '').trim().split(/\r?\n/).pop())); }
        catch (_) { resolve({ ok: false, reason: 'unavailable' }); }
      });
  });
}
/* One line with the whole picture at once — broadband, real connectivity, hotspot binding/clients, ICS sharing
   — so a single Log entry (tagged by when it was taken) shows everything needed to diagnose "phone has no
   internet" without guessing which separate check to run. Read-only, safe to call anytime. */
async function netDiagSnapshot(tag) {
  try {
    const s = await netState();
    const online = await netOnline();
    const hot = await hotspotRun('state', preferredBroadbandName());
    const ics = await icsQuery();
    netLog('[diag:' + tag + '] broadband=' + (s.connected ? 'connected' : 'disconnected') +
      ', internet=' + (online ? 'আছে' : 'নেই') +
      ', hotspot=' + (hot.on ? 'on' : 'off') + ' bound_to=' + (hot.profile || '?') + ' band=' + (hot.band || '?') + ' clients=' + (hot.clients ?? '?') +
      (ics.ok ? ' | ICS: ' + ics.ics : ' | ICS query ব্যর্থ: ' + ics.reason));
  } catch (e) { netLog('[diag:' + tag + '] error: ' + e.message); }
}
ipcMain.handle('net:diag', (e) => trusted(e) ? netDiagSnapshot('manual').then(() => true) : null);
let healthBusy = false;
/* A PPPoE session can go dead while Windows still shows "Connected" (no LCP/link-down signal) — the interface
   check alone misses this, which is why problems can start hours into a session rather than at startup. Every
   5 minutes, actually test connectivity; if the link is a zombie, disconnect and redial (which, on success,
   re-binds the hotspot too, via hotspotRebind in netConnect). Not every minute, so a working connection and any
   phones already on the hotspot are not disrupted more than necessary. */
async function netHealthCheck() {
  if (healthBusy || !pref('netAuto', true) || Date.now() < netWaitUntil) return;
  healthBusy = true;
  try {
    await netDiagSnapshot('5min');
    const s = await netState();
    if (!s.entry || !s.connected) return;
    if (await netOnline()) return;
    netLog('internet silently বন্ধ হয়ে গেছে (Connected দেখাচ্ছে, কিন্তু কাজ করছে না), reconnect করা হচ্ছে');
    await rasdial([s.name, '/DISCONNECT']).catch(() => {});
    await new Promise((res) => setTimeout(res, 1500));
    await netConnect();
  } catch (e) { netLog('health check error: ' + e.message); }
  finally { healthBusy = false; }
}
function netAutoStart() {
  if (process.platform !== 'win32') return;
  netLog('app চালু, auto connect ' + (pref('netAuto', true) ? 'on' : 'off'));
  /* Mouse/keyboard woke it back up, which is a classic sign the SYSTEM (not just the display) went to sleep —
     that drops the whole network stack, hotspot included, until something wakes it. Keep the system itself
     awake for as long as this app runs (the display can still turn off on its own; that doesn't affect networking). */
  try { powerSaveBlocker.start('prevent-app-suspension'); netLog('system sleep blocked (powerSaveBlocker)'); }
  catch (e) { netLog('powerSaveBlocker error: ' + e.message); }
  setTimeout(() => netDiagSnapshot('startup').catch(() => {}), 8000);
  const tick = () => { if (pref('netAuto', true) && Date.now() >= netWaitUntil) netConnect().catch((e) => netLog('app error: ' + e.message)); };
  tick();
  setInterval(tick, 30000);
  const keep = () => hotspotKeep().catch((e) => netLog('app error: ' + e.message));
  keep();
  setInterval(keep, 60000);
  setInterval(() => netHealthCheck(), 5 * 60000);
  setInterval(() => hotspotPeriodicRebind().catch((e) => netLog('app error: ' + e.message)), 5 * 60000);
}
const netPublic = async () => { const { entry, ...s } = await netState(); return { ...s, online: await netOnline() }; };
ipcMain.handle('net:state', (e) => trusted(e) ? netPublic() : null);
ipcMain.handle('net:connect', (e) => trusted(e) ? netConnect() : null);
ipcMain.handle('net:disconnect', async (e) => {
  if (!trusted(e)) return null;
  writePrefs({ ...readPrefs(), netAuto: false });   // otherwise auto connect would dial again
  const s = await netState();
  return s.entry ? rasdial([s.name, '/DISCONNECT']) : null;
});
ipcMain.handle('net:login', (e, user, pass) => {
  if (!trusted(e) || !safeStorage.isEncryptionAvailable()) return false;
  writePrefs({ ...readPrefs(), netUser: String(user), netPass: safeStorage.encryptString(String(pass)).toString('base64') });
  return true;
});
ipcMain.handle('net:log', (e) => trusted(e) ? netLogRead() : '');
/* One-time setup (needs one admin UAC prompt): write a small fix script and register it as a Scheduled Task
   that runs AS SYSTEM. Because the task's own principal is already SYSTEM/highest, triggering it afterwards
   (schtasks /Run) needs no further elevation and no PC restart — that's what netFixRun() does on every rebind.
   The script: sets DefaultTTL (some ISPs block tethered traffic by its one-hop drop) and restarts the ICS
   ("SharedAccess") service and the Wi-Fi adapter, which is the actual networking refresh a full reboot gives. */
const NETFIX_TASK = 'RajibTutorialNetFix';
function netFixScriptPath() { return path.join(app.getPath('userData'), 'netfix.ps1'); }
function netFixResultPath() { return path.join(app.getPath('userData'), 'netfix-result.txt'); }
function netFixSetup(e) {
  if (!trusted(e)) return Promise.resolve(false);
  return new Promise((resolve) => {
    try {
      fs.writeFileSync(netFixScriptPath(), [
        '$log = {}',
        'Set-ItemProperty "HKLM:\\SYSTEM\\CurrentControlSet\\Services\\Tcpip\\Parameters" -Name DefaultTTL -Value 65 -Type DWord -Force',
        /* Windows turns the hotspot off by itself after ~5 min with no device connected (a power-saving default) —
           this is why it kept showing as "off" needing our auto-on to catch it. Disabling it here means it never
           turns off on its own at all. */
        'try {',
        '  $icsPath = "HKLM:\\SYSTEM\\CurrentControlSet\\Services\\icssvc\\Settings"',
        '  if (-not (Test-Path $icsPath)) { New-Item -Path $icsPath -Force | Out-Null }',
        '  Set-ItemProperty -Path $icsPath -Name PeerlessTimeoutEnabled -Value 0 -Type DWord -Force',
        '  Restart-Service icssvc -Force -ErrorAction SilentlyContinue',
        '} catch {}',
        'try { Restart-Service SharedAccess -Force -ErrorAction SilentlyContinue } catch {}',
        'try { Get-NetAdapter | Where-Object { $_.InterfaceDescription -match "Wireless|Wi-Fi|AC 3165" } | Restart-NetAdapter -Confirm:$false -ErrorAction SilentlyContinue } catch {}',
        /* "Allow the computer to turn off this device to save power" (Device Manager > adapter > Power
           Management) — Windows powers the NIC itself down when idle, independent of system sleep, which is
           exactly "internet gone until the mouse moves" (the device, not the PC, was asleep). Turn it off for
           every network adapter (Ethernet and Wi-Fi) via the same WMI class that checkbox itself uses. */
        'try {',
        '  $adapters = Get-CimInstance -ClassName Win32_NetworkAdapter -ErrorAction SilentlyContinue | Where-Object { $_.PNPDeviceID -and $_.NetConnectionID }',
        '  foreach ($a in $adapters) {',
        '    $pnp = $a.PNPDeviceID.ToLower()',
        '    Get-CimInstance -Namespace root\\wmi -ClassName MSPower_DeviceEnable -ErrorAction SilentlyContinue |',
        '      Where-Object { $_.InstanceName.ToLower().StartsWith($pnp) } |',
        '      Set-CimInstance -Property @{ Enable = $false } -ErrorAction SilentlyContinue',
        '  }',
        '} catch {}',
        /* The real fix: the broadband (PPPoE) connection never shows up as a modern "connection profile", so the
           built-in Mobile Hotspot can only bind to Ethernet (no real internet there) — explicitly share the
           broadband connection with classic ICS instead, same as the old "Sharing" tab checkbox, onto the Wi-Fi
           Direct virtual adapter Mobile Hotspot itself creates (never the physical Wi-Fi station adapter, so this
           never touches the PC's own Wi-Fi connection). */
        'try {',
        '  $hn = (netsh wlan show drivers) -join " "',
        '  $hnSup = if ($hn -match "Hosted network supported\\s*:\\s*Yes") { "yes" } elseif ($hn -match "Hosted network supported") { "no" } else { "?" }',
        '  $share = New-Object -ComObject HNetCfg.HNetShare',
        '  $found = @(); $cfgs = @{}',
        '  $pub = $null; $priv = $null',
        '  foreach ($c in $share.EnumEveryConnection) {',
        '    $p = $share.NetConnectionProps($c)',
        '    $cfg = $share.INetSharingConfigurationForINetConnection($c)',
        '    $kind = "none"; if ($cfg.SharingEnabled) { $kind = if ($cfg.SharingConnectionType -eq 0) {"public"} else {"private"} }',
        '    $found += ($p.Name + " / " + $p.DeviceName + " [" + $kind + "]")',
        '    if ($p.Name -eq "Broadband Connection") { $pub = $c }',
        '    if ($p.DeviceName -match "Wi-Fi Direct Virtual|Hosted Network|Virtual.*Wi-Fi") { $priv = $c }',
        '    if ($kind -eq "public" -and $p.Name -ne "Broadband Connection") { $cfgs[$p.Name] = $cfg }',
        '  }',
        '  $msg = "hostednetwork_supported=" + $hnSup + " | ICS candidates: " + ($found -join "; ")',
        '  if ($pub -and $priv) {',
        /* ICS allows only one PUBLIC connection sharing to a given private adapter — if Windows' own Mobile
           Hotspot already auto-bound a different connection (e.g. Ethernet) as public, our Broadband Connection
           setting can silently lose to it. Switch every other public connection off first. */
        '    foreach ($name in $cfgs.Keys) { try { $cfgs[$name].DisableSharing(); $msg += " | disabled old public sharing on: " + $name } catch { $msg += " | couldnt disable " + $name + ": " + $_.Exception.Message } }',
        '    $cp = $share.INetSharingConfigurationForINetConnection($pub)',
        '    if (-not $cp.SharingEnabled) { $cp.EnableSharing(0) }',
        '    $cr = $share.INetSharingConfigurationForINetConnection($priv)',
        '    if (-not $cr.SharingEnabled) { $cr.EnableSharing(1) }',
        '    $msg += " | ICS শেয়ার করা হলো: Broadband Connection -> " + $priv.Name',
        '  } else { $msg += " | public বা private পাওয়া যায়নি (pub=" + [bool]$pub + ", priv=" + [bool]$priv + ")" }',
        '  Set-Content -Path ' + psLit(netFixResultPath()) + ' -Value $msg -Encoding UTF8',
        '} catch { Set-Content -Path ' + psLit(netFixResultPath()) + ' -Value ("ICS error: " + $_.Exception.Message) -Encoding UTF8 }',
      ].join('\n'), 'utf8');
    } catch (_) { return resolve(false); }
    const ps = 'schtasks /Create /TN "' + NETFIX_TASK + '" /TR "powershell.exe -NoProfile -WindowStyle Hidden -ExecutionPolicy Bypass -File \\"' + netFixScriptPath() + '\\"" /SC ONCE /ST 00:00 /RL HIGHEST /RU SYSTEM /F; schtasks /Run /TN "' + NETFIX_TASK + '"';
    const enc = Buffer.from(ps, 'utf16le').toString('base64');
    execFile('powershell.exe', ['-NoProfile', '-NonInteractive', '-Command',
      'Start-Process powershell -Verb RunAs -WindowStyle Hidden -ArgumentList \'-NoProfile\',\'-EncodedCommand\',\'' + enc + '\' -Wait'],
      { windowsHide: true, timeout: 30000 }, (err) => {
        netLog('Net fix setup ' + (err ? 'cancel/error হয়েছে' : 'হয়ে গেছে, এখন থেকে restart লাগবে না'));
        if (err) return resolve(false);
        setTimeout(() => {
          try { netLog(fs.readFileSync(netFixResultPath(), 'utf8').trim()); } catch (_) {}
          resolve(true);
        }, 4000);
      });
  });
}
/* Silent, no UAC, no reboot: just re-trigger the already-registered SYSTEM task. Does nothing (fails quietly)
   until netFixSetup has been run once. */
function netFixRun() {
  return new Promise((resolve) => {
    execFile('schtasks.exe', ['/Run', '/TN', NETFIX_TASK], { windowsHide: true, timeout: 15000 },
      (err) => {
        netLog('network refresh (SYSTEM task) ' + (err ? 'এখনো setup করা হয়নি বা error' : 'চালানো হলো'));
        if (err) return resolve(false);
        setTimeout(() => {
          try { netLog(fs.readFileSync(netFixResultPath(), 'utf8').trim()); } catch (_) {}
          resolve(true);
        }, 4000);   // give the SYSTEM task a moment to finish and write its result
      });
  });
}
ipcMain.handle('net:fixTtl', (e) => netFixSetup(e));
ipcMain.handle('net:set', (e, key, on) => {
  if (!trusted(e) || !['netAuto', 'netHotspot'].includes(key)) return false;
  writePrefs({ ...readPrefs(), [key]: !!on });
  if (key === 'netHotspot' && on) hotspotKeep().catch(() => {});
  if (on) { if (key === 'netAuto') applyAutostart(true); netConnect().catch(() => {}); }
  return true;
});

// IPC: website calls window.ElectronShell.openUrl(url) → openChild()
ipcMain.on('shell:openUrl', (_e, url) => {
  try {
    const u = new URL(url);
    if (u.protocol === 'https:') openChild(url);
    else if (u.protocol === 'mailto:' || u.protocol === 'tel:') shell.openExternal(url);
  } catch (_) {}
});

ipcMain.on('nav', (e, act) => {
  const wc = e.sender, h = wc.navigationHistory;
  if (act === 'back' && h.canGoBack()) h.goBack();
  else if (act === 'forward' && h.canGoForward()) h.goForward();
  else if (act === 'reload') {
    if (wc.getURL().startsWith('file:') && win) win.loadURL(SITE);
    else wc.reloadIgnoringCache();
  }
});

const EXT_PARTITION = 'persist:rtext';
// Optional modules must never stop the app from starting (a failure here once disabled the window AND the updater):
// every one of them falls back to a harmless stub.
const stubErr = async () => ({ ok: false, error: 'This feature could not start.' });
let extMgr;
try { extMgr = require('./extensions')({ partition: EXT_PARTITION, getMainWin: () => win }); }
catch (e) { console.error('extensions failed', e); extMgr = { init: async () => {}, list: () => [], addFolder: stubErr, addFile: stubErr, addStore: stubErr, remove: stubErr, toggle: stubErr, open: stubErr }; }
let adultBlockOn = true;   // Settings → Adult Block (kept in memory: checked on every request)
let safety;
try {
  safety = require('./safety')({
    getSessions: () => ({ def: session.defaultSession, ext: session.fromPartition(EXT_PARTITION) }),
    isAdultBlockOn: () => adultBlockOn,
  });
} catch (e) { console.error('safety failed', e); safety = { adultCheck: () => null, persistCookies() {}, clean: async () => {}, isAdultHost: () => false }; }
ipcMain.handle('ext:list', (e) => (trusted(e) ? extMgr.list() : []));
ipcMain.handle('ext:addFolder', (e) => (trusted(e) ? extMgr.addFolder() : null));
ipcMain.handle('ext:addFile', (e) => (trusted(e) ? extMgr.addFile() : null));
ipcMain.handle('ext:addStore', (e, s) => (trusted(e) ? extMgr.addStore(String(s || '')) : null));
ipcMain.handle('ext:remove', (e, k) => (trusted(e) ? extMgr.remove(String(k)) : null));
ipcMain.handle('ext:toggle', (e, k, on) => (trusted(e) ? extMgr.toggle(String(k), !!on) : null));
ipcMain.handle('ext:open', (e, k) => (trusted(e) ? extMgr.open(String(k)) : null));
// Chrome-style menu: New window / New Incognito window (temporary session: nothing is saved, closed = gone)
const safeHttps = (u, d) => { try { const x = new URL(String(u || d)); return x.protocol === 'https:' ? x.toString() : d; } catch (_) { return d; } };
ipcMain.handle('win:new', (e, u) => { if (!trusted(e)) return null; openChild(safeHttps(u, 'https://www.google.com/'), 'Safe Browser', { forceNew: true }); return { ok: true }; });
ipcMain.handle('incog:open', (e, u) => {
  if (!trusted(e)) return null;
  const part = 'rtincog-' + Date.now().toString(36);   // no "persist:" prefix => memory only
  const ses = session.fromPartition(part);
  setupBrowserSession(ses, false);
  webTools.hook(ses);
  openChild(safeHttps(u, 'https://www.google.com/'), 'Incognito', { forceNew: true, partition: part, incognito: true });
  return { ok: true };
});
let webTools = { hook() {} };
try { webTools = require('./webtools').register({ ipcMain, app, session, shell, dialog, webContents: require('electron').webContents, getWin: () => win, partition: EXT_PARTITION, trusted }); }
catch (e) { console.error('webtools failed', e); }
// the course-video page shown by index.html (wvPlayer): youtube.com/embed/<id> or /watch?v=<id>, opened with "#rtlesson"
function isLessonPage(wc) {
  try { const u = new URL(wc.getURL()); return u.hostname === 'www.youtube.com' && /(^|[#&])rtlesson/.test(u.hash); } catch (_) { return false; }
}
// the local Focus Mode page shown in a <webview> inside the app layout (see index.html openFocus)
function isFocusGuest(wc) { try { return wc.getURL().startsWith('rtfocus://'); } catch (_) { return false; } }
// the PDF Reader page (pdf.js viewer) shown in a <webview> inside the app layout
function isPdfGuest(wc) { try { return wc.getURL().startsWith('rtpdf://'); } catch (_) { return false; } }
// Ad / ad-tracking networks: blocked for every site opened in the embedded view (these domains serve ads only).
const AD_DOMAINS = [
  'doubleclick.net', 'googlesyndication.com', 'googleadservices.com', 'googletagservices.com', 'adservice.google.com', '2mdn.net',
  'moatads.com', 'adnxs.com', 'adsrvr.org', 'advertising.com', 'adform.net', 'rubiconproject.com', 'pubmatic.com', 'openx.net',
  'criteo.com', 'criteo.net', 'taboola.com', 'outbrain.com', 'amazon-adsystem.com', 'casalemedia.com', '33across.com',
  'smartadserver.com', 'mgid.com', 'revcontent.com', 'popads.net', 'popcash.net', 'propellerads.com', 'exoclick.com', 'exosrv.com',
  'juicyads.com', 'trafficjunky.net', 'adsterra.com', 'highperformanceformat.com', 'effectivegatecpm.com', 'onclickads.net',
  'adcash.com', 'a-ads.com', 'ad-maven.com', 'admaven.com', 'yieldmo.com', 'sharethrough.com', 'teads.tv', 'zedo.com', 'adtng.com',
  'bidswitch.net', 'contextweb.com', 'lijit.com', 'sovrn.com', 'indexww.com', 'triplelift.com', 'smaato.net', 'inmobi.com',
  'adroll.com', 'adthrive.com', 'adskeeper.com', 'adcolony.com', 'applovin.com', 'unity3d.com/ads',
].filter((d) => !d.includes('/'));
const AUTH_HOST_RE = /(^|\.)(accounts\.google\.com|appleid\.apple\.com|login\.microsoftonline\.com|login\.live\.com|www\.facebook\.com)$/i;
const AD_HOST_RE = new RegExp('(^|\\.)(' + AD_DOMAINS.map((d) => d.replace(/\./g, '\\.')).join('|') + ')$', 'i');
app.on('web-contents-created', (_e, wc) => {
  guard(wc);
  osk.attach(wc);
  // The main window may embed external sites in a <webview>; lock those guests down.
  wc.on('will-attach-webview', (e, webPreferences, params) => {
    let ok = false;
    const isFocus = params.src === FOCUS_SRC && params.partition === FOCUS_PARTITION;
    const isPdf = [pdfreader.PDF_SRC, pdfreader.OFFICE_SRC].includes(String(params.src).split('?')[0]) && params.partition === pdfreader.PDF_PARTITION;
    try { ok = new URL(params.src).protocol === 'https:' && params.partition === EXT_PARTITION; } catch (_) {}
    if (!ok && !isFocus && !isPdf) { e.preventDefault(); return; }
    delete webPreferences.preloadURL;
    // external sites: ext-preload.js makes the page look like normal Chrome (Google sign-in); Focus page: its own small API bridge
    if (isPdf) delete webPreferences.preload;   // the PDF viewer needs no bridge at all
    else webPreferences.preload = path.join(__dirname, isFocus ? 'focus-preload.js' : 'ext-preload.js');
    webPreferences.nodeIntegration = false;
    webPreferences.contextIsolation = true;
    webPreferences.sandbox = true;
    webPreferences.webSecurity = true;
    webPreferences.devTools = !PACKAGED;
    // course video page ("#rtlesson", see ext-preload.js): start playing without a click on the page itself
    if (/#rtlesson/.test(String(params.src))) webPreferences.autoplayPolicy = 'no-user-gesture-required';
  });
  if (wc.getType() === 'window') {
    try {
      if (wc.session === session.fromPartition(EXT_PARTITION)) {
        wc.setWindowOpenHandler(({ url: u }) => {
          try { const p = new URL(u); if (p.protocol === 'https:' && !AD_HOST_RE.test(p.hostname)) wc.loadURL(u); } catch (_) {}
          return { action: 'deny' };
        });
      }
    } catch (_) {}
  }
  if (wc.getType() === 'webview') {
    // black-screen guards: white base colour, force a repaint after loads, and reload a page whose renderer crashed
    try { wc.setBackgroundColor('#ffffff'); } catch (_) {}
    const repaint = () => { try { if (!wc.isDestroyed()) wc.invalidate(); } catch (_) {} };
    wc.on('did-finish-load', repaint); wc.on('did-navigate', repaint); wc.on('did-stop-loading', repaint);
    wc.on('render-process-gone', (_ev, d) => {
      if (!d || d.reason === 'clean-exit' || d.reason === 'killed') return;
      setTimeout(() => { try { if (!wc.isDestroyed()) wc.reload(); } catch (_) {} }, 400);
    });
    // links that want a new window just navigate the embedded page
    wc.setWindowOpenHandler(({ url: u, disposition, features }) => {
      try {
        if (isLessonPage(wc) || isFocusGuest(wc) || isPdfGuest(wc)) return { action: 'deny' };                    // course video: nothing may open from it
        const parsed = new URL(u || 'about:blank');
        if (AD_HOST_RE.test(parsed.hostname)) return { action: 'deny' };   // ad pop-up / pop-under
        // Sign-in flows ("Continue with Google" etc.) open a pop-up and talk to it through window.opener / postMessage.
        // Loading it inside the same tab breaks the login, so real pop-ups are kept as pop-up windows.
        const feat = String(features || '');
        const wantsPopup = disposition === 'new-window' || /(^|,)\s*(width|height|popup)\b/i.test(feat) || AUTH_HOST_RE.test(parsed.hostname);
        const isBlank = parsed.protocol === 'about:';   // window.open('') first, navigated afterwards (very common in OAuth libraries)
        if ((parsed.protocol === 'https:' && wantsPopup) || (isBlank && wantsPopup)) {
          const parent = wc.hostWebContents && !wc.hostWebContents.isDestroyed() ? BrowserWindow.fromWebContents(wc.hostWebContents) : null;
          return {
            action: 'allow',
            overrideBrowserWindowOptions: {
              width: 520, height: 720, autoHideMenuBar: true, title: 'Sign in', parent: parent || undefined,
              backgroundColor: '#ffffff',
              webPreferences: {
                partition: EXT_PARTITION,   // SAME session as the tab: shared cookies + Chrome user-agent (Google refuses an Electron browser)
                preload: path.join(__dirname, 'ext-preload.js'), sandbox: true, contextIsolation: true, nodeIntegration: false, devTools: !PACKAGED,
              },
            },
          };
        }
        if (parsed.protocol === 'https:') wc.loadURL(u);
        else if (parsed.protocol === 'mailto:' || parsed.protocol === 'tel:') shell.openExternal(u);
      } catch (_) {}
      return { action: 'deny' };
    });
    wc.on('will-navigate', (ev, u) => { if (!/^https:/i.test(u) || isLessonPage(wc)) ev.preventDefault(); });
    // Safe Browser shortcuts (F11 / Esc / Ctrl+T, W, L, R, D, Tab) typed while the page inside the <webview> has focus
    // never reach the app window — pass them on, so full screen and tabs work exactly like in Chrome.
    // right-click inside the page → Chrome-style menu drawn by index.html (Safe Browser tabs only, never the course video)
    wc.on('context-menu', (_ev, params) => {
      try {
        if (isLessonPage(wc) || isFocusGuest(wc) || isPdfGuest(wc) || !wc.hostWebContents || wc.hostWebContents.isDestroyed()) return;
        wc.hostWebContents.send('bt:ctx', JSON.stringify({ x: params.x, y: params.y, linkURL: params.linkURL || '', srcURL: params.srcURL || '', mediaType: params.mediaType || '', selectionText: (params.selectionText || '').slice(0, 300), isEditable: !!params.isEditable }));
      } catch (_) {}
    });
    wc.on('before-input-event', (_ev, input) => {
      try {
        if (input.type !== 'keyDown' || isLessonPage(wc) || isFocusGuest(wc) || isPdfGuest(wc)) return;
        const k = input.key, ctrl = !!(input.control || input.meta);
        const fwd = k === 'F11' || k === 'F5' || k === 'Escape' || (ctrl && (/^[twlrdfhpnjs0-9=+\-_]$/i.test(k) || k === 'Tab' || (input.shift && k === 'Delete'))) || (input.alt && (k === 'ArrowLeft' || k === 'ArrowRight'));
        if (fwd && wc.hostWebContents && !wc.hostWebContents.isDestroyed()) {
          wc.hostWebContents.send('bt:key', { key: k, ctrlKey: ctrl, shiftKey: !!input.shift, altKey: !!input.alt });
        }
      } catch (_) {}
    });
  }
});

app.setAppUserModelId('com.rajibtutorial.webexe'); // needed for Windows notifications
function setupBrowserSession(ext, persistent) {
    // Reported Chrome version never below MIN_CHROME_MAJOR (Electron's own Chrome gets old -> "out of date browser")
    const MIN_CHROME_MAJOR = 146;
    const realMajor = parseInt(String(process.versions.chrome).split('.')[0], 10);
    const spoofMajor = Math.max(realMajor, MIN_CHROME_MAJOR);
    const spoofFull = spoofMajor + '.0.0.0';
    ext.setUserAgent('Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/' + spoofFull + ' Safari/537.36');
    // Client-hint headers: send the same "Google Chrome" brands as the user-agent (no "Electron" anywhere).
    const major = String(spoofMajor);
    const brands = '"Chromium";v="' + major + '", "Google Chrome";v="' + major + '", "Not_A Brand";v="24"';
    const fullList = '"Chromium";v="' + spoofFull + '", "Google Chrome";v="' + spoofFull + '", "Not_A Brand";v="24.0.0.0"';
    // YouTube ads: cancel the ad / tracking requests (only in this embedded session; ext-preload.js handles the rest)
    // ONE listener (Electron keeps only one per event): adult block / SafeSearch first, then the ad network block
    const YT_AD_PATH = /^\/(pagead\/|api\/stats\/ads|ptracking|get_midroll_info|youtubei\/v1\/player\/ad_break)/;
    ext.webRequest.onBeforeRequest((d, cb) => {
      const a = safety.adultCheck(d);
      if (a) return cb(a);
      try {
        const u = new URL(d.url);
        if (AD_HOST_RE.test(u.hostname) || (/(^|\.)youtube\.com$/.test(u.hostname) && YT_AD_PATH.test(u.pathname))) return cb({ cancel: true });
      } catch (_) {}
      cb({});
    });
    if (persistent) safety.persistCookies(ext);   // stay signed in after the app is closed
    ext.webRequest.onBeforeSendHeaders((details, cb) => {
      const h = details.requestHeaders;
      if (details.resourceType === 'mainFrame' && /^https:\/\/www\.youtube\.com\/embed\//.test(details.url)) h['Referer'] = SITE;
      for (const k of Object.keys(h)) {
        const l = k.toLowerCase();
        if (l === 'sec-ch-ua') h[k] = brands;
        else if (l === 'sec-ch-ua-full-version-list') h[k] = fullList;
        else if (l === 'sec-ch-ua-mobile') h[k] = '?0';
        else if (l === 'sec-ch-ua-platform') h[k] = '"Windows"';
      }
      cb({ requestHeaders: h });
    });
    ext.setPermissionRequestHandler((wc, perm, cb, details) =>
      cb(mayUse(wc, perm, details)));
}

app.whenReady().then(() => {
  Menu.setApplicationMenu(null);
  osk.init({ BrowserWindow, ipcMain, screen, globalShortcut, webFrameMain, getWin: () => win, readPrefs });
  setupBrowserSession(session.fromPartition(EXT_PARTITION), true);
  allowScreenShare(session.fromPartition(EXT_PARTITION));
  allowScreenShare(session.defaultSession);
  session.defaultSession.setPermissionRequestHandler((wc, perm, cb, details) =>
    cb(mayUse(wc, perm, details)));
  session.defaultSession.webRequest.onBeforeSendHeaders(
    { urls: ['https://www.youtube.com/embed/*', 'https://www.youtube-nocookie.com/embed/*'] },
    (d, cb) => { d.requestHeaders['Referer'] = SITE; cb({ requestHeaders: d.requestHeaders }); });
  try { session.defaultSession.preconnect({ url: SITE_ORIGIN, numSockets: 2 }); } catch (_) {}
  // pre-open connections to YouTube so a lesson starts playing sooner
  ['https://www.youtube.com', 'https://www.youtube-nocookie.com', 'https://i.ytimg.com', 'https://s.ytimg.com']
    .forEach(u => { try { session.defaultSession.preconnect({ url: u, numSockets: 2 }); } catch (_) {} });
  try { initVideos(); } catch (_) {}
  // rtfocus://app/focus.html  -> the local Focus Mode page (only this one file is ever served).
  // The Focus <webview> uses its own partition ("rtfocus"), and custom protocols are per session: the handler has to be
  // registered on THAT session (before, only the default session had it, so the Focus page stayed blank).
  const focusHandler = (request) => {
    try {
      if (new URL(request.url).pathname !== '/focus.html') return new Response('not found', { status: 404 });
      let noise = ''; try { noise = fs.readFileSync(path.join(__dirname, 'focus-noise.js'), 'utf8'); } catch (_) {}   // CSP: inline scripts only
      const html = fs.readFileSync(path.join(__dirname, 'focus.html'), 'utf8').replace('/*__NOISE_JS__*/', () => noise);
      return new Response(html, { status: 200, headers: { 'content-type': 'text/html; charset=utf-8' } });
    } catch (_) { return new Response('error', { status: 500 }); }
  };
  try { session.fromPartition(FOCUS_PARTITION).protocol.handle('rtfocus', focusHandler); } catch (_) {}
  try { protocol.handle('rtfocus', focusHandler); } catch (_) {}
  adultBlockOn = !!pref('adultBlock', true);
  safety.persistCookies(session.defaultSession);
  extMgr.init().catch(() => {});
  try { pdfreader.init(pdfCtx); } catch (e) { console.error('pdfreader failed', e); }
  try { latex.init(); } catch (e) { console.error('latex failed', e); }
  create();
  initTray();
  netAutoStart();
  { const f = pdfreader.filesFromArgv(process.argv); if (f.length) { startHidden = false; pdfreader.openFile(pdfCtx, f); } }   // started by double-clicking a .pdf
  focus.init({ getMainWin: () => win, onStart: () => applyAutostart(true), onActiveChange: refreshTrayMenu, openView: openFocusView });
  focus.setExtAdult(!!pref('adultExternal', true));
  applyAutostart(autostartOn() || focus.isActive());
  setTimeout(initUpdater, 1500);
  try { globalShortcut.register('PrintScreen', () => { try { clipboard.clear(); } catch (_) {} }); } catch (_) {}
});
app.on('will-quit', () => { try { globalShortcut.unregisterAll(); } catch (_) {} });
app.on('window-all-closed', () => { if (!bgIcon || forceQuit) app.quit(); });
