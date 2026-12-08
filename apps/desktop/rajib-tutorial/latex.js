'use strict';
// LaTeX / TikZ quick compiler window (Ctrl+Shift+L or tray -> "LaTeX Compiler").
// Engine: Tectonic (single exe, no MiKTeX / TeX Live needed). It is downloaded once from GitHub Releases into
// userData/latex/engine. Paste a TikZ snippet (or a full document) -> it is wrapped in the `standalone` class, compiled
// on its own (never a whole thesis) and shown next to the editor. Same source = same PDF straight from the hash cache.
const { app, BrowserWindow, ipcMain, dialog, shell, net, clipboard } = require('electron');
const path = require('path');
const fs = require('fs');
const crypto = require('crypto');
const { spawn, execFile } = require('child_process');
const { pathToFileURL } = require('url');

const ENGINE_VERSION = '0.15.0';
const ENGINE_URL = 'https://github.com/tectonic-typesetting/tectonic/releases/download/tectonic%40' + ENGINE_VERSION
  + '/tectonic-' + ENGINE_VERSION + '-x86_64-pc-windows-msvc.zip';
const COMPILE_TIMEOUT = 240000;   // first compile of a new package set downloads TeX files from the bundle server
const KEEP_WORK = 40;             // cached compilations kept on disk

let lw = null;          // the compiler window
let current = null;     // running engine process { child, aborted }
let installing = null;  // install promise (so two clicks do not download twice)

const ROOT = () => path.join(app.getPath('userData'), 'latex');
const ENGINE_DIR = () => path.join(ROOT(), 'engine');
const ENGINE_EXE = () => path.join(ENGINE_DIR(), 'tectonic.exe');
const WORK = () => path.join(ROOT(), 'work');
const CACHE = () => path.join(ROOT(), 'cache');   // Tectonic's own package cache (TeX files fetched on demand)

const hasEngine = () => { try { return fs.statSync(ENGINE_EXE()).size > 1e6; } catch (_) { return false; } };
const sha1 = (s) => crypto.createHash('sha1').update(s).digest('hex');
const inWork = (p) => { try { const r = path.resolve(String(p)); return r.startsWith(WORK() + path.sep); } catch (_) { return false; } };
function send(ch, data) { try { if (lw && !lw.isDestroyed()) lw.webContents.send(ch, data); } catch (_) {} }

/* ---------- wrap a snippet into a standalone document ---------- */
// Returns { tex, offset }: offset = number of lines added before the user's first line (to map error line numbers back).
function wrap(src) {
  src = String(src || '').replace(/\r\n?/g, '\n');
  if (/\\documentclass/.test(src)) return { tex: src, offset: 0 };
  // \usepackage / \usetikzlibrary lines typed inside a snippet belong in the preamble: move them there, leave a % so line numbers stay.
  const hoisted = [];
  const body = src.split('\n').map((l) => {
    if (/^\s*\\(usepackage|RequirePackage|usetikzlibrary)\b.*$/.test(l) && !/\\begin/.test(l)) { hoisted.push(l.trim()); return '%'; }
    return l;
  }).join('\n');
  const has = (re) => re.test(src);
  const pre = [];
  const circ = has(/\\begin\{circuitikz\}|\\ctikzset|\\draw[^;]*to\[(R|C|L|V|I|battery|american)/);
  pre.push('\\documentclass[tikz,border=6pt]{standalone}');
  pre.push('\\usepackage{amsmath,amssymb}');
  pre.push('\\usepackage{xcolor}');
  if (has(/\\(SI|si|num|qty|ang)\s*[\{\[]/)) pre.push('\\usepackage{siunitx}');
  if (has(/\\begin\{axis\}|\\addplot/)) pre.push('\\usepackage{pgfplots}', '\\pgfplotsset{compat=newest}');
  if (circ) pre.push('\\usepackage[siunitx]{circuitikz}', '\\standaloneenv{circuitikz}');
  pre.push('\\usetikzlibrary{arrows.meta,positioning,calc,shapes.geometric,shapes.misc,fit,backgrounds,'
    + 'decorations.pathmorphing,decorations.markings,patterns,intersections}');
  hoisted.forEach((h) => pre.push(h));
  pre.push('\\begin{document}');
  const head = pre.join('\n') + '\n';
  return { tex: head + body + '\n\\end{document}\n', offset: head.split('\n').length - 1 };
}

/* ---------- run the engine ---------- */
function runEngine(args, cwd, timeoutMs) {
  return new Promise((resolve) => {
    let out = '', done = false;
    const env = Object.assign({}, process.env, { TECTONIC_CACHE_DIR: CACHE() });
    let child;
    try { child = spawn(ENGINE_EXE(), args, { cwd, env, windowsHide: true }); }
    catch (e) { return resolve({ code: -1, out: String(e && e.message || e), aborted: false }); }
    const job = { child, aborted: false };
    current = job;
    const add = (b) => { if (out.length < 300000) out += b.toString('utf8'); };
    child.stdout.on('data', add); child.stderr.on('data', add);
    const timer = setTimeout(() => { try { child.kill(); } catch (_) {} out += '\nerror: timed out (' + Math.round(timeoutMs / 1000) + ' s)\n'; }, timeoutMs);
    const fin = (code) => { if (done) return; done = true; clearTimeout(timer); if (current === job) current = null; resolve({ code, out, aborted: job.aborted }); };
    child.on('error', (e) => { out += '\nerror: ' + (e && e.message || e) + '\n'; fin(-1); });
    child.on('close', (code) => fin(code));
  });
}

function prettyLog(out, offset) {
  let s = String(out || '').replace(/\r/g, '');
  // doc.tex:NN -> "your code, line NN" (the wrapper header is not counted)
  s = s.replace(/doc\.tex:(\d+)/g, (_m, n) => 'line ' + Math.max(1, Number(n) - offset));
  s = s.replace(/^l\.(\d+)/gm, (_m, n) => 'l.' + Math.max(1, Number(n) - offset));
  return s.trim();
}

function trimWork() {
  try {
    const base = WORK();
    const dirs = fs.readdirSync(base).map((n) => { const p = path.join(base, n); try { return { p, t: fs.statSync(p).mtimeMs }; } catch (_) { return null; } }).filter(Boolean);
    dirs.sort((a, b) => b.t - a.t);
    dirs.slice(KEEP_WORK).forEach((d) => { try { fs.rmSync(d.p, { recursive: true, force: true }); } catch (_) {} });
  } catch (_) {}
}

async function compile(src) {
  if (!hasEngine()) return { ok: false, needEngine: true, log: 'Engine is not installed yet.' };
  const t0 = Date.now();
  const { tex, offset } = wrap(src);
  const key = sha1(ENGINE_VERSION + '\n' + tex).slice(0, 20);
  const dir = path.join(WORK(), key);
  const pdf = path.join(dir, 'doc.pdf');
  if (fs.existsSync(pdf)) {
    try { const now = new Date(); fs.utimesSync(dir, now, now); } catch (_) {}
    return { ok: true, cached: true, ms: Date.now() - t0, path: pdf, url: pathToFileURL(pdf).toString(), log: '' };
  }
  if (current) { current.aborted = true; try { current.child.kill(); } catch (_) {} }   // a newer paste replaces the running compile
  fs.mkdirSync(dir, { recursive: true });
  fs.writeFileSync(path.join(dir, 'doc.tex'), tex);
  const r = await runEngine(['-X', 'compile', 'doc.tex', '--outdir', dir], dir, COMPILE_TIMEOUT);
  if (r.aborted) return { ok: false, aborted: true };
  const ok = r.code === 0 && fs.existsSync(pdf);
  const log = prettyLog(r.out, offset);
  if (!ok) { try { fs.rmSync(dir, { recursive: true, force: true }); } catch (_) {} }
  else trimWork();
  return { ok, ms: Date.now() - t0, path: ok ? pdf : '', url: ok ? pathToFileURL(pdf).toString() : '', log };
}

/* ---------- engine download (GitHub Releases) ---------- */
async function download(zipPath) {
  const res = await net.fetch(ENGINE_URL);
  if (!res.ok || !res.body) throw new Error('download failed (HTTP ' + res.status + ')');
  const total = Number(res.headers.get('content-length')) || 0;
  const part = zipPath + '.part';
  const fd = fs.openSync(part, 'w');
  let got = 0, lastSent = 0;
  try {
    const reader = res.body.getReader();
    for (;;) {
      const { done, value } = await reader.read();
      if (done) break;
      fs.writeSync(fd, value);
      got += value.length;
      const now = Date.now();
      if (now - lastSent > 150) { lastSent = now; send('latex:progress', { stage: 'download', pct: total ? Math.round(got * 100 / total) : 0, msg: 'Engine ডাউনলোড হচ্ছে… ' + (got / 1048576).toFixed(1) + ' MB' }); }
    }
  } finally { try { fs.closeSync(fd); } catch (_) {} }
  if (got < 5e6) throw new Error('downloaded file is too small');
  fs.renameSync(part, zipPath);
}

function unzip(zipPath, dest) {
  return new Promise((resolve, reject) => {
    const env = Object.assign({}, process.env, { RT_ZIP: zipPath, RT_DEST: dest });
    execFile('powershell.exe', ['-NoProfile', '-NonInteractive', '-ExecutionPolicy', 'Bypass', '-Command',
      'Expand-Archive -LiteralPath $env:RT_ZIP -DestinationPath $env:RT_DEST -Force'], { env, windowsHide: true, timeout: 120000 },
    (err) => (err ? reject(err) : resolve()));
  });
}
function findExe(dir) {
  for (const n of fs.readdirSync(dir)) {
    const p = path.join(dir, n);
    let st; try { st = fs.statSync(p); } catch (_) { continue; }
    if (st.isDirectory()) { const f = findExe(p); if (f) return f; }
    else if (n.toLowerCase() === 'tectonic.exe') return p;
  }
  return null;
}

async function installEngine() {
  if (hasEngine()) return { ok: true };
  if (process.platform !== 'win32') return { ok: false, error: 'The LaTeX engine download is for Windows only.' };
  try {
    fs.mkdirSync(ENGINE_DIR(), { recursive: true });
    const zip = path.join(ROOT(), 'tectonic.zip'), tmp = path.join(ROOT(), 'unzip');
    try { fs.rmSync(tmp, { recursive: true, force: true }); } catch (_) {}
    await download(zip);
    send('latex:progress', { stage: 'unzip', pct: 100, msg: 'Engine সাজানো হচ্ছে…' });
    await unzip(zip, tmp);
    const exe = findExe(tmp);
    if (!exe) throw new Error('tectonic.exe not found in the download');
    fs.copyFileSync(exe, ENGINE_EXE());
    try { fs.rmSync(tmp, { recursive: true, force: true }); fs.rmSync(zip, { force: true }); } catch (_) {}
    // one tiny compile now: Tectonic fetches tikz / amsmath / xcolor files once and caches them, so the first real figure is fast
    send('latex:progress', { stage: 'warm', pct: 100, msg: 'TikZ package গুলো প্রথমবারের জন্য নামানো হচ্ছে (শুধু একবার, ইন্টারনেট লাগবে)…' });
    const wd = path.join(ROOT(), 'warm'); fs.mkdirSync(wd, { recursive: true });
    fs.writeFileSync(path.join(wd, 'w.tex'), '\\documentclass[tikz]{standalone}\\usepackage{amsmath,amssymb,xcolor}\\usetikzlibrary{arrows.meta,positioning,calc,shapes.geometric,fit}\\begin{document}\\begin{tikzpicture}\\node{$x^2$};\\end{tikzpicture}\\end{document}\n');
    const r = await runEngine(['-X', 'compile', 'w.tex', '--outdir', wd], wd, COMPILE_TIMEOUT);
    if (r.code !== 0) return { ok: true, warn: 'Engine installed, but the package warm-up failed (check your internet). The first compile will retry it.' };
    return { ok: true };
  } catch (e) {
    return { ok: false, error: String(e && e.message || e) };
  }
}

/* ---------- window + IPC ---------- */
function fromLw(e) { try { return !!lw && !lw.isDestroyed() && e.sender === lw.webContents; } catch (_) { return false; } }

function openWindow() {
  if (lw && !lw.isDestroyed()) { if (lw.isMinimized()) lw.restore(); lw.show(); lw.focus(); return; }
  lw = new BrowserWindow({
    width: 1280, height: 820, minWidth: 760, minHeight: 480,
    title: 'LaTeX Compiler', backgroundColor: '#ffffff', autoHideMenuBar: true,
    icon: path.join(__dirname, 'build', 'icon.png'),
    webPreferences: {
      preload: path.join(__dirname, 'latex-preload.js'),
      contextIsolation: true, nodeIntegration: false, sandbox: true, devTools: !app.isPackaged,
    },
  });
  lw.rtNoProtect = true;   // a figure tool: screenshots of the result must work (main.js protect() honours this)
  lw.webContents.rtLatex = true;   // main.js guard(): Ctrl+S / Ctrl+P / F5 stay local to this window
  try { lw.setContentProtection(false); } catch (_) {}
  lw.setMenu(null);
  lw.webContents.setWindowOpenHandler(() => ({ action: 'deny' }));
  lw.webContents.on('will-navigate', (e) => e.preventDefault());
  lw.loadFile(path.join(__dirname, 'latex.html'));
  lw.on('closed', () => { lw = null; });
}

function init() {
  ipcMain.handle('latex:status', (e) => (fromLw(e) ? { installed: hasEngine(), version: ENGINE_VERSION, win: process.platform === 'win32' } : null));
  ipcMain.handle('latex:install', (e) => {
    if (!fromLw(e)) return { ok: false };
    if (!installing) installing = installEngine().finally(() => { installing = null; });
    return installing;
  });
  ipcMain.handle('latex:compile', (e, src) => (fromLw(e) ? compile(String(src || '').slice(0, 2000000)) : { ok: false }));
  ipcMain.handle('latex:paste', (e) => (fromLw(e) ? clipboard.readText() : ''));
  ipcMain.handle('latex:save', async (e, p) => {
    if (!fromLw(e) || !inWork(p) || !fs.existsSync(p)) return { ok: false };
    const r = await dialog.showSaveDialog(lw, { title: 'Save PDF', defaultPath: 'figure.pdf', filters: [{ name: 'PDF', extensions: ['pdf'] }] });
    if (r.canceled || !r.filePath) return { ok: false, canceled: true };
    try { fs.copyFileSync(p, r.filePath); return { ok: true, path: r.filePath }; } catch (err) { return { ok: false, error: String(err.message || err) }; }
  });
  ipcMain.handle('latex:openPdf', async (e, p) => { if (!fromLw(e) || !inWork(p)) return false; return !(await shell.openPath(p)); });
  ipcMain.handle('latex:reveal', (e, p) => { if (!fromLw(e) || !inWork(p)) return false; shell.showItemInFolder(p); return true; });
}

module.exports = { init, openWindow, _wrap: wrap };
