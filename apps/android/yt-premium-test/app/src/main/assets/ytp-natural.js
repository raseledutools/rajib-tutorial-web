(function(){
  if (window.__ytpNatInit) return;
  window.__ytpNatInit = 1;
  var B = window.YTP;
  var SEL = 'ytm-rich-item-renderer,ytm-video-with-context-renderer,ytm-compact-video-renderer,ytm-media-item';
  function N(){ return window.__ytpN || {}; }

  // ── Natural feed: no autoplay preview inside the feed cards (the watch page and Shorts are never touched) ──
  try {
    var P = HTMLMediaElement.prototype.play;
    HTMLMediaElement.prototype.play = function(){
      try {
        var p = location.pathname;
        if (N().np && p.indexOf('/watch') !== 0 && p.indexOf('/shorts') !== 0 && this.closest && this.closest(SEL + ',ytm-inline-preview-player-renderer')) {
          this.pause();
          return Promise.resolve();
        }
      } catch (e) {}
      return P.apply(this, arguments);
    };
  } catch (e) {}

  function lines(e){
    return (e.innerText || '').split('\n').map(function(x){ return x.trim(); }).filter(function(x){ return x; });
  }
  function titleIdx(L){
    for (var i = 0; i < L.length; i++) if (!/^\d+(:\d\d)+$/.test(L[i]) && L[i].length > 8) return i;
    return -1;
  }
  // channel = the first line after the title that is not a views / age line (the app lets the person correct it before saving)
  function chan(L, ti){
    for (var i = ti + 1; i < L.length; i++) {
      var m = L[i].split(/[\u2022\u00b7]/)[0].trim();
      if (!m || /view|ago|watching|live|\u09A6\u09C7\u0996\u09BE|\u0986\u0997\u09C7/i.test(m)) continue;
      return m;
    }
    return '';
  }
  function vid(e){
    var a = e.querySelector('a[href*="/watch"],a[href*="/shorts/"]');
    if (!a) return '';
    try {
      var u = new URL(a.href, location.href);
      return u.pathname.indexOf('/shorts/') === 0 ? (u.pathname.split('/')[2] || '') : (u.searchParams.get('v') || '');
    } catch (x) { return ''; }
  }
  function btn(t, fn){
    var b = document.createElement('button');
    b.type = 'button';
    b.textContent = t;
    b.style.cssText = 'width:30px;height:30px;border-radius:15px;border:0;margin-right:6px;font-size:14px;line-height:30px;padding:0;color:#fff;background:rgba(0,0,0,.65);touch-action:manipulation';
    var done = 0;
    function go(ev){
      ev.preventDefault(); ev.stopPropagation();
      var n = Date.now(); if (n - done < 400) return; done = n;
      try { fn(); } catch (x) {}
    }
    b.addEventListener('click', go, true);
    b.addEventListener('touchend', go, true);
    return b;
  }
  function addBtns(e, id, title, ch){
    if (!id && !ch) return;
    var box = document.createElement('div');
    box.className = 'ytp-cardbtns';
    box.style.cssText = 'position:absolute;top:6px;left:6px;z-index:50;display:flex';
    if (id) box.appendChild(btn('\u2B07', function(){ B.cardAct('save', id, title, ch); }));
    if (ch) box.appendChild(btn('\uD83D\uDEAB', function(){ B.cardAct('mute', id, title, ch); }));
    try { if (getComputedStyle(e).position === 'static') e.style.position = 'relative'; } catch (x) {}
    e.appendChild(box);
  }

  // ── your own topic chips on the real Home ──
  function chips(n){
    var sig = (n.t || []).join('|');
    var old = document.getElementById('ytp-chips');
    if (old && old.getAttribute('data-sig') !== sig) { old.parentNode.removeChild(old); old = null; }
    if (!sig || old || location.pathname !== '/') return;
    var host = document.querySelector('ytm-browse[page-subtype="home"]');
    if (!host) return;
    var bar = document.createElement('div');
    bar.id = 'ytp-chips';
    bar.setAttribute('data-sig', sig);
    bar.style.cssText = 'display:flex;gap:8px;overflow-x:auto;white-space:nowrap;padding:8px 12px;position:sticky;top:0;z-index:20;background:var(--yt-spec-base-background,#0f0f0f)';
    n.t.forEach(function(t){
      var c = document.createElement('button');
      c.type = 'button';
      c.textContent = t;
      c.style.cssText = 'flex:none;border:0;border-radius:8px;padding:0 12px;height:32px;font:600 13px sans-serif;color:var(--yt-spec-text-primary,#fff);background:rgba(128,128,128,.25)';
      c.addEventListener('click', function(){ location.assign('/results?search_query=' + encodeURIComponent(t)); });
      bar.appendChild(c);
    });
    host.insertBefore(bar, host.firstChild);
  }

  function tick(){
    var n = N();
    try { chips(n); } catch (x) {}
    if (!n.f && !n.b) return;
    var a = document.querySelectorAll(SEL);
    for (var i = 0; i < a.length; i++) {
      var e = a[i];
      if (e.getAttribute('data-ytpn')) continue;
      var L = lines(e), t = L.join(' | ');
      if (t.length < 3) continue;
      e.setAttribute('data-ytpn', '1');
      if (n.f && B && B.nblock) { try { if (B.nblock(t.slice(0, 300))) { e.style.display = 'none'; continue; } } catch (x) {} }
      if (n.b && B && B.cardAct && !e.querySelector('.ytp-cardbtns')) {
        var ti = titleIdx(L);
        addBtns(e, vid(e), ti >= 0 ? L[ti] : '', ti >= 0 ? chan(L, ti) : '');
      }
    }
  }
  setInterval(tick, 900);
})();
