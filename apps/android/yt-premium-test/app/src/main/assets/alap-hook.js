(function () {
  try {
    if (window.top !== window.self || window.__alapxHook) return;
    window.__alapxHook = true;
    const L = (window.__alapxLog = window.__alapxLog || []);
    const log = m => { try { L.push(new Date().toTimeString().slice(0, 8) + ' ' + m); if (L.length > 260) L.shift(); } catch (e) {} };
    log('hook: SharedWorker=' + typeof SharedWorker + ' Worker=' + typeof Worker + ' BroadcastChannel=' + typeof BroadcastChannel + ' secure=' + window.isSecureContext);
    const short = d => typeof d === 'string' ? d.slice(0, 70).replace(/\s+/g, ' ') : '[bin]';
    const WS = window.WebSocket;
    if (WS) {
      let n = 0;
      window.WebSocket = new Proxy(WS, {
        construct(t, a, nt) {
          const w = Reflect.construct(t, a, nt === undefined ? t : nt);
          const id = ++n; let rx = 0, tx = 0;
          log('WS#' + id + ' new ' + String(a[0]).slice(0, 80));
          w.addEventListener('open', () => log('WS#' + id + ' open'));
          w.addEventListener('close', e => log('WS#' + id + ' close code=' + e.code + ' reason=' + String(e.reason).slice(0, 40) + ' clean=' + e.wasClean));
          w.addEventListener('error', () => log('WS#' + id + ' error'));
          w.addEventListener('message', e => { if (rx++ < 25) log('WS#' + id + ' <- ' + short(e.data)); });
          const os = w.send;
          w.send = function (d) { if (tx++ < 25) log('WS#' + id + ' -> ' + short(d)); return os.apply(this, arguments); };
          return w;
        }
      });
    }
    ['Worker', 'SharedWorker'].forEach(k => {
      const C = window[k];
      if (!C) return;
      window[k] = new Proxy(C, {
        construct(t, a, nt) {
          log(k + ' new ' + String(a[0]).slice(-60));
          const w = Reflect.construct(t, a, nt === undefined ? t : nt);
          try { w.addEventListener('error', e => log(k + ' error ' + String(e.message).slice(0, 80))); } catch (e) {}
          return w;
        }
      });
    });
    const ce = console.error;
    console.error = function () {
      try { log('console.error ' + [...arguments].map(x => x && x.stack ? String(x.stack).split('\n').slice(0, 3).join(' | ') : String(x)).join(' ').slice(0, 240)); } catch (e) {}
      return ce.apply(console, arguments);
    };
  } catch (e) {}
})();
