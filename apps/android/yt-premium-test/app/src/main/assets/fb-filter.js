(function () {
  if (window.__ytpFbInit) { if (window.__ytpFbRun) window.__ytpFbRun(); return; }
  window.__ytpFbInit = true;

  var SPON = ['sponsored', 'স্পনসর্ড', 'স্পন্সর্ড', 'বিজ্ঞাপন'];
  var SUGG = ['suggested for you', 'people you may know', 'আপনার জন্য প্রস্তাবিত', 'যাদের আপনি চিনতে পারেন', 'আপনি যাদের চিনতে পারেন'];
  var REELS = ['reels', 'reels and short videos', 'রিলস'];
  var STORY = ['stories', 'create story', 'স্টোরিজ', 'স্টোরি তৈরি করুন'];

  function has(text, list) {
    text = (text || '').toLowerCase();
    for (var i = 0; i < list.length; i++) if (text.indexOf(list[i]) !== -1) return true;
    return false;
  }
  function exact(text, list) {
    text = (text || '').trim().toLowerCase();
    return list.indexOf(text) !== -1;
  }
  function hide(el) {
    if (!el || el.getAttribute('data-ytp-hidden')) return;
    el.style.setProperty('display', 'none', 'important');
    el.setAttribute('data-ytp-hidden', '1');
  }
  function climb(el) {            // hide the whole small block around a heading, never the whole feed
    for (var i = 0; i < 6; i++) {
      var p = el.parentElement;
      if (!p || p === document.body) break;
      var len = (p.innerText || '').length;
      if (len > 600 || p.querySelectorAll('[role="article"]').length > 1) break;
      el = p;
    }
    return el;
  }

  // ── "Open app" banner: the whole bar goes away ──
  var OPENAPP = ['open app', 'open in app', 'use the app', 'get the app', 'অ্যাপ খুলুন', 'অ্যাপে খুলুন', 'অ্যাপ ব্যবহার করুন'];
  function posOf(el) { try { return getComputedStyle(el).position; } catch (e) { return ''; } }
  function bannerOf(leaf) {
    var el = leaf, clickable = null;
    for (var i = 0; i < 10 && el && el !== document.body; i++) {
      var ps = posOf(el);
      if ((ps === 'fixed' || ps === 'sticky') && (el.innerText || '').length < 200) return el;
      if (!clickable && (el.tagName === 'A' || el.tagName === 'BUTTON' || el.getAttribute('role') === 'button')) clickable = el;
      el = el.parentElement;
    }
    return clickable;
  }
  function killOpenApp() {
    var ls = document.querySelectorAll('a,button,[role="button"],div,span');
    for (var i = 0; i < ls.length; i++) {
      var l = ls[i];
      if (l.childElementCount > 0 || l.getAttribute('data-ytp-hidden')) continue;
      var t = (l.textContent || '').trim();
      if (t.length < 5 || t.length > 30 || !has(t, OPENAPP)) continue;
      var b = bannerOf(l);
      if (b) hide(b);
    }
  }

  // ── Marketplace button (top tab bar) becomes a YouTube button ──
  var YT_SVG = '<svg class="ytp-ico" viewBox="0 0 28 20" width="28" height="20" style="display:block;margin:auto"><rect width="28" height="20" rx="5" fill="#f00"/><path d="M11 5.5v9l8-4.5z" fill="#fff"/></svg>';
  function swapMarketplace() {
    var cs = document.querySelectorAll('a[href*="/marketplace"],[aria-label*="arketplace"],[aria-label*="মার্কেটপ্লেস"],[data-tab-key*="arketplace"]');
    for (var i = 0; i < cs.length; i++) {
      var el = cs[i];
      var r = el.getBoundingClientRect();
      if (r.width < 8 || r.height < 8 || r.top > 160 || r.top < -200) continue;       // only the top bar
      if (el.closest('[role="article"]')) continue;
      el.setAttribute('data-ytp-yt', '1');
      el.removeAttribute('href');
      el.setAttribute('aria-label', 'YouTube');
      if (!el.querySelector('.ytp-ico')) el.innerHTML = YT_SVG;
    }
  }
  document.addEventListener('click', function (e) {
    var t = e.target && e.target.closest ? e.target.closest('[data-ytp-yt]') : null;
    if (!t) return;
    e.preventDefault(); e.stopPropagation(); e.stopImmediatePropagation();
    if (window.FbBridge && window.FbBridge.youtube) window.FbBridge.youtube();
  }, true);

  // ── top header: hides while scrolling down, comes back when scrolling up (like the native app) ──
  var hdrs = [], hdrScan = 0, lastY = 0, hdrHide = false;
  function findHeaders() {
    var now = Date.now();
    hdrs = hdrs.filter(function (h) { return h.isConnected; });
    if (hdrs.length || now - hdrScan < 1200) return;
    hdrScan = now;
    var W = window.innerWidth, all = document.querySelectorAll('div,header,nav'), out = [];
    for (var i = 0; i < all.length; i++) {
      var el = all[i];
      if (el.id === 'ytp-dl') continue;
      var r = el.getBoundingClientRect();
      if (Math.abs(r.top) > 2 || r.height < 40 || r.height > 220 || r.width < W * 0.9) continue;
      var ps = posOf(el);
      if (ps !== 'fixed' && ps !== 'sticky') continue;
      var inside = false;
      for (var j = 0; j < out.length; j++) if (out[j].contains(el)) { inside = true; break; }
      if (!inside) out.push(el);
    }
    hdrs = out;
  }
  function setHeader(hideIt) {
    if (hideIt === hdrHide) return;
    hdrHide = hideIt;
    for (var i = 0; i < hdrs.length; i++) {
      hdrs[i].style.setProperty('transition', 'transform .2s ease', 'important');
      hdrs[i].style.setProperty('transform', hideIt ? 'translateY(-110%)' : 'none', 'important');
    }
  }
  function onHdrScroll(e) {
    try {
      var t = (e.target === document || e.target === document.documentElement) ? (document.scrollingElement || document.documentElement) : e.target;
      if (t !== (document.scrollingElement || document.documentElement) && (t.clientHeight || 0) < window.innerHeight * 0.5) return;
      var y = t.scrollTop || 0;
      findHeaders();
      if (y <= 60) { setHeader(false); lastY = y; return; }
      if (y - lastY > 8) { setHeader(true); lastY = y; }
      else if (lastY - y > 8) { setHeader(false); lastY = y; }
    } catch (x) { }
  }
  document.addEventListener('scroll', onHdrScroll, true);


  // ── ✨ AI comment button: floats inside the comment box (top row, right side), only while a comment box is open ──
  var aiBusyNow = false;
  var AI_SVG = '<svg viewBox="0 0 24 24" width="36" height="36" style="display:block"><defs><linearGradient id="ytpg" x1="0" y1="0" x2="1" y2="1"><stop offset="0" stop-color="#1877f2"/><stop offset="1" stop-color="#b04bff"/></linearGradient></defs>' +
    '<circle cx="12" cy="12" r="12" fill="url(#ytpg)"/><path fill="#fff" d="M11.5 5l1.5 4.2 4.2 1.5-4.2 1.5-1.5 4.2-1.5-4.2-4.2-1.5 4.2-1.5z"/>' +
    '<path fill="#fff" d="M17.6 14.2l.7 1.8 1.8.7-1.8.7-.7 1.8-.7-1.8-1.8-.7 1.8-.7z"/></svg>';
  (function () {
    var cs = document.createElement('style');
    cs.textContent = '@keyframes ytpspin{to{transform:rotate(360deg)}}' +
      '#ytp-ai{position:fixed;z-index:2147483647;display:none;align-items:center;justify-content:center;width:36px;height:36px;border-radius:18px;' +
      'box-shadow:0 1px 5px rgba(0,0,0,.4);user-select:none;-webkit-user-select:none;-webkit-tap-highlight-color:transparent;touch-action:manipulation}' +
      '#ytp-ai .ring{width:20px;height:20px;border:3px solid #d0d3d8;border-top-color:#1877f2;border-radius:50%;animation:ytpspin .7s linear infinite}';
    (document.head || document.documentElement).appendChild(cs);
  })();
  function renderAi(b) {
    b.innerHTML = aiBusyNow ? '<span class="ring"></span>' : AI_SVG;
    b.style.background = aiBusyNow ? '#fff' : 'transparent';
  }
  window.__ytpAiBusy = function (v) { aiBusyNow = !!v; var b = document.getElementById('ytp-ai'); if (b) renderAi(b); };
  function commentBox() {
    var sels = ['textarea[name="comment_text"]', 'textarea[data-sigil*="comment"]', 'div[role="textbox"][contenteditable="true"]',
                '[contenteditable="true"][aria-label*="omment" i]', '[contenteditable="true"][aria-label*="কমেন্ট"]', 'textarea'];
    for (var i = 0; i < sels.length; i++) {
      var l = document.querySelectorAll(sels[i]);
      for (var j = l.length - 1; j >= 0; j--) {
        var r = l[j].getBoundingClientRect();
        if (r.width > 80 && r.height > 8 && r.top >= 0 && r.top < window.innerHeight - 20) return l[j];
      }
    }
    return null;
  }
  function makeAiBtn() {
    var b = document.createElement('div');
    b.id = 'ytp-ai';
    b.setAttribute('role', 'button');
    b.setAttribute('aria-label', 'AI comment');
    var timer = null, longFired = false;
    b.addEventListener('touchstart', function (e) {
      e.preventDefault(); e.stopPropagation();               // keeps the keyboard and the comment box open
      longFired = false;
      timer = setTimeout(function () { longFired = true; if (window.FbBridge && window.FbBridge.aiMenu) window.FbBridge.aiMenu(); }, 700);
    }, { passive: false, capture: true });
    b.addEventListener('touchend', function (e) {
      e.preventDefault(); e.stopPropagation();
      clearTimeout(timer);
      if (!longFired && !aiBusyNow && window.FbBridge && window.FbBridge.aiComment) window.FbBridge.aiComment();
    }, { passive: false, capture: true });
    b.addEventListener('touchcancel', function () { clearTimeout(timer); }, true);
    b.addEventListener('click', function (e) { e.preventDefault(); e.stopPropagation(); }, true);
    renderAi(b);
    document.documentElement.appendChild(b);
    return b;
  }
  function ensureAiBtn() {
    var C = window.__ytpFbCfg || {};
    var b = document.getElementById('ytp-ai');
    var box = C.ai === false ? null : commentBox();
    if (!box) { if (b) b.style.display = 'none'; return; }
    if (!b) b = makeAiBtn();
    if (!window.__ytpWarm && window.FbBridge && window.FbBridge.aiWarm) { window.__ytpWarm = 1; window.FbBridge.aiWarm(); }
    var r = box.getBoundingClientRect(), W = window.innerWidth;
    if (!box.getAttribute('data-ytp-pad')) {                 // room for the button, so long comments never run under it
      box.setAttribute('data-ytp-pad', '1');
      box.style.setProperty('padding-right', '44px', 'important');
    }
    b.style.left = (Math.min(r.right, W) - 44) + 'px';
    b.style.top = (r.top + Math.min(r.height, 56) / 2 - 18) + 'px';
    b.style.filter = C.dark ? 'invert(1) hue-rotate(180deg)' : '';
    b.style.display = 'flex';
  }
  setInterval(function () { try { ensureAiBtn(); } catch (x) { } }, 300);
  window.addEventListener('resize', function () { try { ensureAiBtn(); } catch (x) { } });


  // ── Ads: Facebook now labels them "Ads" / "Ad" instead of "Sponsored", so the label is matched as its own word ──
  var ADLBL = ['ad', 'ads', 'sponsored', 'বিজ্ঞাপন', 'স্পনসর্ড', 'স্পন্সর্ড', 'বিজ্ঞাপনসমূহ'];
  function isAdPost(a) {
    try {
      if (a.querySelector('a[href*="/ads/about"],a[href*="/ads/preferences"],a[href*="ads/about"],[data-ad-preview],[data-ad-comet-preview],[data-ad-rendering-role]')) return true;
      var top = a.getBoundingClientRect().top;
      var ls = a.querySelectorAll('span,a,b,h4,div');
      var n = Math.min(ls.length, 90);
      for (var i = 0; i < n; i++) {
        var l = ls[i];
        if (l.childElementCount > 0) continue;
        var tx = (l.textContent || '').trim().toLowerCase().replace(/[\s·•|.\-]+$/g, '');
        if (!tx || tx.length > 14) continue;
        if (ADLBL.indexOf(tx) === -1) continue;
        var r = l.getBoundingClientRect();
        if (r.top - top < 240) return true;               // the label sits in the post header
      }
    } catch (e) { }
    return false;
  }

  // ── ads in the middle of videos: mute, skip, speed through ──
  var AD_TXT = [/(^|\s)(ad|ads)\s*[·•|]\s*\d/i, /skip\s*ad/i, /ad\s*break/i, /your video will (play|resume)/i, /ad\s*\d+\s*(of|\/)\s*\d+/i,
                /বিজ্ঞাপন\s*[·•|]/, /বিজ্ঞাপন\s*এড়ি/, /আপনার ভিডিও .{0,12}(চলবে|শুরু হবে)/];
  var AD_SKIP = /^(skip( ad| ads)?|এড়িয়ে যান|বিজ্ঞাপন এড়িয়ে যান|স্কিপ)$/i;
  function adMarker(v) {
    var el = v;
    for (var i = 0; i < 7 && el && el !== document.body; i++) {
      el = el.parentElement;
      if (!el || el.clientHeight > window.innerHeight * 1.4) break;
      var tx = (el.innerText || '').slice(0, 400);
      if (!tx) continue;
      for (var k = 0; k < AD_TXT.length; k++) if (AD_TXT[k].test(tx)) return el;
    }
    return null;
  }
  function tapEl(b) {
    var rc = b.getBoundingClientRect();
    var o = { bubbles: true, cancelable: true, view: window, clientX: rc.left + rc.width / 2, clientY: rc.top + rc.height / 2, button: 0 };
    ['pointerdown', 'mousedown', 'pointerup', 'mouseup', 'click'].forEach(function (n) {
      try { var C2 = (n.indexOf('pointer') === 0 && window.PointerEvent) ? PointerEvent : MouseEvent; b.dispatchEvent(new C2(n, o)); } catch (x) { }
    });
  }
  function killVideoAds() {
    var C = window.__ytpFbCfg || {};
    var vs = document.querySelectorAll('video');
    for (var i = 0; i < vs.length; i++) {
      var v = vs[i];
      if (v.__ytpAdMuted && !adMarker(v)) {                  // ad over: bring the sound back
        v.muted = v.__ytpWasMuted; v.playbackRate = 1; v.__ytpAdMuted = false;
        continue;
      }
      if (!C.vads || v.paused) continue;
      var box = adMarker(v);
      if (!box) continue;
      if (!v.__ytpAdMuted) { v.__ytpWasMuted = v.muted; v.__ytpAdMuted = true; }
      v.muted = true;
      try { v.playbackRate = 16; } catch (e) { }
      if (isFinite(v.duration) && v.duration > 0 && v.duration < 65 && v.currentTime < v.duration - 0.3) {
        try { v.currentTime = v.duration - 0.1; } catch (e) { }
      }
      var bs = box.querySelectorAll('button,[role="button"],a,div,span');
      for (var j = 0; j < bs.length; j++) {
        var b = bs[j];
        if (b.childElementCount > 0) continue;
        if (AD_SKIP.test((b.textContent || '').trim())) { tapEl(b); break; }
      }
    }
  }
  setInterval(function () { try { killVideoAds(); } catch (x) { } }, 500);

  // ── AI clickbait / rage-bait hide: a few new feed posts at a time go to ChatGPT (hidden), the ones it flags are hidden ──
  var clsBusy = false, clsLast = 0, clsSeq = 0, clsMap = {};
  function classifyNow() {
    var C = window.__ytpFbCfg || {};
    if (!C.aiHide || !window.FbBridge || !window.FbBridge.classify || !onHome()) return;
    var now = Date.now();
    if (clsBusy && now - clsLast > 120000) clsBusy = false;
    if (clsBusy || now - clsLast < 20000) return;
    var posts = document.querySelectorAll('[role="article"]'), batch = [];
    for (var i = 0; i < posts.length && batch.length < 6; i++) {
      var a = posts[i];
      if (a.getAttribute('data-ytp-hidden') || a.getAttribute('data-ytp-ai')) continue;
      if (a.parentElement && a.parentElement.closest('[role="article"]')) continue;      // a comment, not a post
      var r = a.getBoundingClientRect();
      if (r.bottom < -600 || r.top > window.innerHeight * 3) continue;
      var t = (a.innerText || '').replace(/\s+/g, ' ').trim().slice(0, 260);
      if (t.length < 25) continue;
      var id = ++clsSeq; clsMap[id] = a; a.setAttribute('data-ytp-ai', '1');
      batch.push({ id: id, t: t });
    }
    if (!batch.length) return;
    clsBusy = true; clsLast = now;
    window.FbBridge.classify(JSON.stringify(batch));
  }
  window.__ytpAiDone = function (hideIds, sentIds, ok) {
    clsBusy = false; clsLast = Date.now();
    (hideIds || []).forEach(function (id) { if (clsMap[id]) hide(clsMap[id]); });
    (sentIds || []).forEach(function (id) { if (!ok && clsMap[id]) clsMap[id].removeAttribute('data-ytp-ai'); delete clsMap[id]; });
  };
  setInterval(function () { try { classifyNow(); } catch (x) { } }, 4000);

  function onHome() {
    var p = location.pathname;
    return p === '/' || p === '/home.php' || p === '';
  }

  // ── page-loading progress bar at the very top (Facebook's thin blue bar / nprogress style bars) ──
  function killTopBar() {
    try {
      if (!document.getElementById('ytp-nobar')) {
        var nb = document.createElement('style'); nb.id = 'ytp-nobar';
        nb.textContent = '#nprogress,.nprogress-bar,[role="progressbar"][aria-busy],#loading_bar,.loading-bar,.page-loading-bar,#mbasic_progress{display:none!important}';
        (document.head || document.documentElement).appendChild(nb);
      }
      var el = document.body ? document.body.children : [];
      for (var i = 0; i < el.length; i++) {
        var e = el[i];
        if (e.getAttribute('data-ytp-hidden') || e.tagName === 'VIDEO' || e.tagName === 'SCRIPT') continue;
        var cs = getComputedStyle(e);
        if (cs.position !== 'fixed' && cs.position !== 'absolute') continue;
        var r = e.getBoundingClientRect();
        if (r.top <= 2 && r.height > 0 && r.height <= 6 && (e.innerText || '').length === 0 && !e.querySelector('video,img')) hide(e);
      }
    } catch (x) { }
  }

  // ── video "splash": the huge blurred play icon / poster Facebook shows until a video starts, and the thin bar at the top of a reel ──
  function killVideoSplash() {
    var C = window.__ytpFbCfg || {};
    var W = window.innerWidth, H = window.innerHeight;
    var spl = document.querySelectorAll('[data-ytp-splash]');
    for (var q = 0; q < spl.length; q++) {                         // the video started: give the overlay back (it is also the pause icon)
      var pv = spl[q].__ytpV;
      if (!pv || (pv.currentTime > 0.3 && !pv.paused)) { spl[q].style.removeProperty('visibility'); spl[q].removeAttribute('data-ytp-splash'); }
    }
    var vs = document.querySelectorAll('video');
    for (var i = 0; i < vs.length; i++) {
      var v = vs[i], vr = v.getBoundingClientRect();
      if (vr.width < W * 0.6 || vr.bottom < 0 || vr.top > H) continue;
      var box = v, lv = 0;
      while (box.parentElement && lv < 8) {                         // the container of this one video (about screen width)
        var pr = box.parentElement.getBoundingClientRect();
        if (pr.height > H * 1.3 || box.parentElement.querySelectorAll('video').length > 1) break;
        box = box.parentElement; lv++;
      }
      var br = box.getBoundingClientRect();
      // thin bar near the top of the video container (feed videos keep their seek bar at the bottom)
      var bars = box.querySelectorAll('div,span');
      for (var j = 0; j < bars.length && j < 400; j++) {
        var b = bars[j];
        if (b.getAttribute('data-ytp-hidden')) continue;
        var r = b.getBoundingClientRect();
        if (r.height >= 1 && r.height <= 6 && r.width > W * 0.7 && r.top - br.top < br.height * 0.12 && (b.innerText || '').length === 0) hide(b);
      }
      if (C.saver) continue;                                        // autoplay off: the poster is wanted
      var notStarted = v.readyState < 3 || v.currentTime < 0.2;
      if (!notStarted) continue;
      var cand = box.querySelectorAll('svg,img,i,div');
      for (var k = 0; k < cand.length && k < 300; k++) {
        var c = cand[k];
        if (c === v || c.contains(v) || c.getAttribute('data-ytp-splash')) continue;
        var cr = c.getBoundingClientRect();
        if (cr.width < W * 0.5 || cr.height < H * 0.3) continue;
        var tag = c.tagName.toLowerCase();
        var bg = tag === 'div' ? getComputedStyle(c).backgroundImage : '';
        if (tag === 'div' && (c.childElementCount > 0 || !bg || bg === 'none')) continue;
        c.style.setProperty('visibility', 'hidden', 'important');
        c.setAttribute('data-ytp-splash', '1');
        c.__ytpV = v;
      }
    }
  }

  function run() {
    var C = window.__ytpFbCfg || {};
    try { killOpenApp(); swapMarketplace(); ensureAiBtn(); killTopBar(); killVideoSplash(); } catch (e0) { }
    try {
      var st = document.getElementById('ytp-dark');
      if (C.dark) {
        if (!st) {
          st = document.createElement('style'); st.id = 'ytp-dark';
          st.textContent = 'html{filter:invert(1) hue-rotate(180deg)!important;background:#fff!important}' +
            'img,video,canvas,picture{filter:invert(1) hue-rotate(180deg)!important}';
          (document.head || document.documentElement).appendChild(st);
        }
      } else if (st) st.remove();
      if (C.ads || C.suggested) {
        var posts = document.querySelectorAll('[role="article"],[data-tracking-duration-id]');
        for (var i = 0; i < posts.length; i++) {
          var a = posts[i];
          if (a.getAttribute('data-ytp-hidden')) continue;
          var head = (a.innerText || '').slice(0, 220);
          if (C.ads && (has(head, SPON) || isAdPost(a))) hide(a);
          else if (C.suggested && has(head, SUGG)) hide(a);
        }
      }
      if (C.wordsOn && C.words && C.words.length) {          // own word filter (no AI): posts / comments that contain a listed word are hidden
        var wp = document.querySelectorAll('[role="article"],[data-tracking-duration-id]');
        for (var wi = 0; wi < wp.length; wi++) {
          var wa = wp[wi];
          if (wa.getAttribute('data-ytp-hidden')) continue;
          var wt = (wa.innerText || '').slice(0, 700).toLowerCase();
          for (var wk = 0; wk < C.words.length; wk++) {
            if (C.words[wk] && wt.indexOf(C.words[wk]) !== -1) { hide(wa); break; }
          }
        }
      }
      if ((C.reels || C.stories || C.suggested) && onHome()) {
        var hs = document.querySelectorAll('h1,h2,h3,[role="heading"],span,div');
        for (var j = 0; j < hs.length; j++) {
          var h = hs[j];
          if (h.childElementCount > 0 || h.getAttribute('data-ytp-hidden')) continue;
          var t = h.textContent || '';
          if (t.length > 40 || t.length < 4) continue;
          if (C.reels && exact(t, REELS)) hide(climb(h));
          else if (C.stories && exact(t, STORY)) hide(climb(h));
          else if (C.suggested && exact(t, SUGG)) hide(climb(h));
        }
      }
      if (C.saver) {
        var vs = document.querySelectorAll('video');
        for (var k = 0; k < vs.length; k++) {
          var v = vs[k];
          if (!v.__ytpOk) { v.autoplay = false; v.removeAttribute('autoplay'); v.preload = 'none'; }
        }
        var im = document.querySelectorAll('img:not([loading])');
        for (var m = 0; m < im.length; m++) im[m].loading = 'lazy';
      }
    } catch (e) { }
  }
  window.__ytpFbRun = run;

  var timer = null;
  function later() { if (timer) return; timer = setTimeout(function () { timer = null; run(); }, 350); }
  // Facebook draws its banner / tab bar a moment AFTER the page loads (and the first load injects very early), so: watch the DOM,
  // and also re-run on a short schedule for the first ~30 seconds. If anything here fails, the rest of the script still runs.
  try { new MutationObserver(later).observe(document.documentElement || document, { childList: true, subtree: true }); } catch (e) { }
  document.addEventListener('DOMContentLoaded', later);
  window.addEventListener('scroll', later, true);                       // the banner / splash can appear while scrolling
  setInterval(function () { try { killOpenApp(); killVideoSplash(); } catch (e) { } }, 2000);
  window.addEventListener('load', later);
  var burst = 0, burstTimer = setInterval(function () { try { run(); } catch (e) { } if (++burst > 40) clearInterval(burstTimer); }, 750);

  // autoplay off: only a video the person TAPPED may play. A tap = short touch that did not move (scrolling does not count).
  // Once a video is tapped it stays allowed, so a slow load, buffering or resume never pauses it again (that felt like "click twice").
  window.__ytpTouch = 0;
  var tp = null;
  document.addEventListener('touchstart', function (e) {
    var t = e.touches && e.touches[0];
    tp = t ? { x: t.clientX, y: t.clientY, at: Date.now(), el: e.target } : null;
    window.__ytpTouch = Date.now();
  }, { capture: true, passive: true });
  document.addEventListener('touchend', function () {
    if (tp && Date.now() - tp.at < 500) window.__ytpTap = { at: Date.now(), el: tp.el };
    tp = null;
  }, { capture: true, passive: true });
  function tappedNear(v) {
    var k = window.__ytpTap;
    if (!k || Date.now() - k.at > 8000) return false;
    var box = v.closest('[role="article"],[data-tracking-duration-id]') || v.parentElement;
    return !!(k.el && (v.contains(k.el) || k.el.contains(v) || (box && box.contains(k.el))));
  }
  document.addEventListener('play', function (e) {
    var C = window.__ytpFbCfg || {}, v = e.target;
    if (!C.saver || !v || v.tagName !== 'VIDEO') return;
    if (v.__ytpOk) return;
    if (tappedNear(v) || Date.now() - (window.__ytpTouch || 0) < 600) { v.__ytpOk = true; v.preload = 'auto'; return; }
    v.pause();
  }, true);

  // tells the native pull-to-refresh whether the page is at the top.
  // Only the page itself or a big (screen-height) scroller counts: small carousels / inner scrollers sit at scrollTop 0
  // all the time and used to make pull-to-refresh fire while the feed was scrolled down.
  function mainTop() {
    var se = document.scrollingElement || document.documentElement;
    return (se.scrollTop || 0) <= 0 && (window.pageYOffset || 0) <= 0;
  }
  function pathTop(el) {                       // false when the finger is on something that is scrolled down
    for (var n = el; n && n.nodeType === 1 && n !== document.documentElement; n = n.parentElement) {
      if ((n.scrollTop || 0) > 0 && n.scrollHeight > n.clientHeight) return false;
    }
    return true;
  }
  function reportTop(v) { try { if (window.FbBridge) window.FbBridge.atTop(!!v); } catch (x) { } }
  document.addEventListener('scroll', function (e) {
    try {
      var se = document.scrollingElement || document.documentElement;
      var t = (e.target === document || e.target === document.documentElement) ? se : e.target;
      if (t !== se && (t.clientHeight || 0) < window.innerHeight * 0.5) return;   // small scroller: ignore
      reportTop(mainTop() && (t === se || (t.scrollTop || 0) <= 0));
    } catch (x) { }
  }, true);
  document.addEventListener('touchstart', function (e) {                           // re-check at the moment the finger lands
    try { reportTop(mainTop() && pathTop(e.target)); } catch (x) { }
  }, { capture: true, passive: true });

  // ── ⬇ download button over the video that is on screen (saves through the app's offline Library) ──
  var btn = null, curVid = null, busy = false;
  function ensureBtn() {
    if (btn && btn.isConnected) return btn;
    btn = document.createElement('div');
    btn.id = 'ytp-dl';
    btn.textContent = '⬇';
    btn.style.cssText = 'position:fixed;z-index:2147483647;width:44px;height:44px;border-radius:22px;background:rgba(0,0,0,.72);' +
      'color:#fff;font:700 22px/44px sans-serif;text-align:center;display:none;box-shadow:0 2px 8px rgba(0,0,0,.45)';
    btn.addEventListener('click', onDl, true);
    document.documentElement.appendChild(btn);
    return btn;
  }
  function pickVideo() {
    var W = window.innerWidth, H = window.innerHeight, best = null, area = 0;
    var vs = document.querySelectorAll('video,[data-video-id]');
    for (var i = 0; i < vs.length; i++) {
      var r = vs[i].getBoundingClientRect();
      var w = Math.min(r.right, W) - Math.max(r.left, 0), h = Math.min(r.bottom, H) - Math.max(r.top, 0);
      if (w > 100 && h > 80 && w * h > area) { area = w * h; best = vs[i]; }
    }
    return best;
  }
  function placeBtn() {
    var C = window.__ytpFbCfg || {};
    var b = ensureBtn();
    curVid = C.dl ? pickVideo() : null;
    if (!curVid) { b.style.display = 'none'; return; }
    var r = curVid.getBoundingClientRect(), W = window.innerWidth;
    b.style.left = (Math.min(r.right, W) - 54) + 'px';
    b.style.top = (Math.max(r.top, 0) + 10) + 'px';
    b.style.filter = C.dark ? 'invert(1) hue-rotate(180deg)' : '';
    b.style.display = 'block';
  }
  function videoUrl(v) {
    var path = location.pathname + location.search;
    var single = /\/(reel|reels|videos)\/|\/watch\/?\?.*v=|[?&]v=\d/.test(path);
    var box = v.closest('[role="article"],[data-tracking-duration-id]');
    var id = v.getAttribute && v.getAttribute('data-video-id');
    if (!id) { var up = v.closest('[data-video-id]'); if (up) id = up.getAttribute('data-video-id'); }
    if (id && /^\d{6,}$/.test(id)) return 'https://m.facebook.com/watch/?v=' + id;
    if (box) {
      var sels = ['a[href*="/videos/"]', 'a[href*="/reel/"]', 'a[href*="watch/?v="]', 'a[href*="video_id="]',
                  'a[href*="story.php"]', 'a[href*="/posts/"]', 'a[href*="permalink"]'];
      for (var i = 0; i < sels.length; i++) {
        var a = box.querySelector(sels[i]);
        if (a && a.href) return a.href;
      }
      var m = (box.innerHTML || '').match(/(?:video_id|videoID|videoId)["'=:\s]+(\d{6,})/);
      if (m) return 'https://m.facebook.com/watch/?v=' + m[1];
    }
    return single ? location.href : '';
  }
  function onDl(e) {
    e.preventDefault(); e.stopPropagation();
    if (busy) return;
    var v = curVid || pickVideo();
    var url = v ? videoUrl(v) : '';
    busy = true; btn.textContent = '…';
    setTimeout(function () { busy = false; if (btn) btn.textContent = '⬇'; }, 1500);
    if (window.FbBridge && window.FbBridge.download) window.FbBridge.download(url || '');
  }
  setInterval(placeBtn, 400);
  window.addEventListener('scroll', placeBtn, true);

  // ── 🕘 watch history: a video the person chose to watch and that really played for 10+ seconds ──
  // "chose to watch" = unmuted, or tapped (in its post / on it), or opened on its own page (reel / watch / video link). Muted autoplay while scrolling never counts.
  function onVideoPage() { return /\/(reel|reels|videos)\/|\/watch\/?\?.*v=|[?&]v=\d/.test(location.pathname + location.search); }
  document.addEventListener('touchstart', function (e) { var t = e.touches && e.touches[0]; window.__ytpTapAt = t ? { x: t.clientX, y: t.clientY, el: e.target } : null; }, { capture: true, passive: true });
  document.addEventListener('touchend', function () {
    try {
      var k = window.__ytpTapAt; window.__ytpTapAt = null;
      if (!k) return;
      var vs = document.querySelectorAll('video'), now = Date.now();
      var box = k.el && k.el.closest ? k.el.closest('[role="article"],[data-tracking-duration-id]') : null;
      for (var i = 0; i < vs.length; i++) {
        var r = vs[i].getBoundingClientRect();
        if ((box && box.contains(vs[i])) || (k.x >= r.left && k.x <= r.right && k.y >= r.top && k.y <= r.bottom)) vs[i].__ytpTapped = now;
      }
    } catch (x) { }
  }, { capture: true, passive: true });
  function wantsWatch(v) {
    return !v.muted || !!v.__ytpOk || (v.__ytpTapped && Date.now() - v.__ytpTapped < 180000) || onVideoPage();
  }
  var JUNK = /^(follow|like|comment|share|send|reply|see more|see translation|sponsored|public|friends|reels|suggested for you|join|\d+[a-z]?|just now|\d+\s?(h|m|d|w|hr|min|hrs|mins|d)\b.*)$/i;
  function lines(box) {
    var raw = (box.innerText || '').split('\n'), out = [];
    for (var i = 0; i < raw.length && out.length < 14; i++) {
      var t = raw[i].replace(/\s+/g, ' ').trim();
      if (t.length >= 2 && !JUNK.test(t)) out.push(t);
    }
    return out;
  }
  function bigImg(box) {
    var best = '', area = 0, im = box.querySelectorAll('img');
    for (var i = 0; i < im.length; i++) {
      var r = im[i].getBoundingClientRect(), src = im[i].currentSrc || im[i].src || '';
      if (!/^https?:/.test(src) || r.width * r.height <= area || r.width < 120) continue;
      area = r.width * r.height; best = src;
    }
    return best;
  }
  function metaImg() { var m = document.querySelector('meta[property="og:image"]'); return m ? (m.content || '') : ''; }
  document.addEventListener('timeupdate', function (e) {
    try {
      var v = e.target;
      if (!v || v.tagName !== 'VIDEO' || v.__ytpLogged || v.paused || v.ended) return;
      var now = v.currentTime || 0, d = now - (v.__ytpLast == null ? now : v.__ytpLast);
      v.__ytpLast = now;
      if (d > 0 && d < 2 && wantsWatch(v)) v.__ytpPlayed = (v.__ytpPlayed || 0) + d;      // real playing time only; seeking does not add up
      if ((v.__ytpPlayed || 0) < 10) return;
      v.__ytpLogged = true;
      var url = videoUrl(v) || location.href;
      var box = v.closest('[role="article"],[data-tracking-duration-id]') || document.body;
      var ls = lines(box), author = ls[0] || '', title = '';
      for (var i = 1; i < ls.length; i++) if (ls[i].length > title.length && ls[i].length <= 140) title = ls[i];
      if (!title) title = (document.title || '').replace(/\s*\|\s*Facebook.*$/i, '') || 'Facebook video';
      if (title === author) author = '';
      var thumb = v.poster || bigImg(box) || (onVideoPage() ? metaImg() : '');
      if (window.FbBridge && window.FbBridge.watched) window.FbBridge.watched(url, title.slice(0, 120), author.slice(0, 40), thumb);
    } catch (x) { }
  }, true);

  // ── 🎧 background audio: the page must not think it is hidden (it would pause the video), and the app is told when a video plays / pauses ──
  (function () {
    function cfg() { return window.__ytpFbCfg || {}; }
    try {
      var dh = Object.getOwnPropertyDescriptor(Document.prototype, 'hidden'), dv = Object.getOwnPropertyDescriptor(Document.prototype, 'visibilityState');
      Object.defineProperty(document, 'hidden', { configurable: true, get: function () { return cfg().bgAudio ? false : (dh && dh.get ? dh.get.call(document) : false); } });
      Object.defineProperty(document, 'visibilityState', { configurable: true, get: function () { return cfg().bgAudio ? 'visible' : (dv && dv.get ? dv.get.call(document) : 'visible'); } });
    } catch (e) { }
    ['visibilitychange', 'webkitvisibilitychange'].forEach(function (n) {
      document.addEventListener(n, function (e) { if (cfg().bgAudio) e.stopImmediatePropagation(); }, true);
    });
    function titleOf(v) {
      try {
        var box = v.closest('[role="article"],[data-tracking-duration-id]') || document.body, raw = (box.innerText || '').split('\n'), best = '';
        for (var i = 0; i < raw.length && i < 14; i++) { var t = raw[i].replace(/\s+/g, ' ').trim(); if (t.length > best.length && t.length <= 90) best = t; }
        return best || (document.title || '').replace(/\s*\|\s*Facebook.*$/i, '') || 'Facebook video';
      } catch (e) { return 'Facebook video'; }
    }
    function tell(v, playing) {
      try { if (cfg().bgAudio && window.FbBridge && window.FbBridge.bgState) window.FbBridge.bgState(playing, playing ? titleOf(v) : ''); } catch (e) { }
    }
    document.addEventListener('playing', function (e) {
      var v = e.target;
      if (!v || v.tagName !== 'VIDEO' || v.muted) return;               // muted feed autoplay is not "listening"
      v.__ytpUser = false; window.__ytpBgVid = v; tell(v, true);
    }, true);
    // Facebook often starts a video muted and the person unmutes it later: no new "playing" event then, so listen to the volume too
    document.addEventListener('volumechange', function (e) {
      var v = e.target;
      if (!v || v.tagName !== 'VIDEO') return;
      if (!v.muted && v.volume > 0 && !v.paused) { v.__ytpUser = false; window.__ytpBgVid = v; tell(v, true); }
      else if (v === window.__ytpBgVid && v.muted) tell(v, false);
    }, true);
    function stopped(e) {
      var v = e.target;
      if (!v || v !== window.__ytpBgVid) return;
      if (e.type === 'pause' && !window.__ytpBg) v.__ytpUser = true;     // paused while the app is on screen = the person did it
      tell(v, false);
    }
    document.addEventListener('pause', stopped, true);
    document.addEventListener('ended', stopped, true);
    window.__ytpBgToggle = function () { var v = window.__ytpBgVid; if (!v) return; if (v.paused) { v.__ytpUser = false; var p = v.play(); if (p && p.catch) p.catch(function () { }); } else { v.__ytpUser = true; v.pause(); } };
    window.__ytpBgPause = function () { var v = window.__ytpBgVid; if (v) { v.__ytpUser = true; if (!v.paused) v.pause(); } };
    // app is in the background: if Facebook / the browser paused the video by itself, play again (a pause by the person is kept)
    window.__ytpBgKeep = function () {
      var v = window.__ytpBgVid;
      if (cfg().bgAudio && v && v.paused && !v.ended && !v.__ytpUser && v.currentTime > 0) { var p = v.play(); if (p && p.catch) p.catch(function () { }); }
    };
  })();

  run();
})();
