'use strict';
// Preload of the LaTeX Compiler window (latex.html). Only that window gets this API.
const { ipcRenderer, contextBridge } = require('electron');
contextBridge.exposeInMainWorld('LatexAPI', {
  status: () => ipcRenderer.invoke('latex:status'),
  install: () => ipcRenderer.invoke('latex:install'),
  compile: (src) => ipcRenderer.invoke('latex:compile', String(src)),
  pasteText: () => ipcRenderer.invoke('latex:paste'),
  savePdf: (p) => ipcRenderer.invoke('latex:save', String(p)),
  openPdf: (p) => ipcRenderer.invoke('latex:openPdf', String(p)),
  reveal: (p) => ipcRenderer.invoke('latex:reveal', String(p)),
  onProgress: (fn) => { ipcRenderer.on('latex:progress', (_e, d) => { try { fn(d); } catch (_) {} }); },
});
