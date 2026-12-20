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
  function onHome() {
    var p = location.pathname;
    return p === '/' || p === '/home.php' || p === '';
  }

  function run() {
    var C = window.__ytpFbCfg || {};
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
          if (C.ads && has(head, SPON)) hide(a);
          else if (C.suggested && has(head, SUGG)) hide(a);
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
          v.autoplay = false; v.removeAttribute('autoplay'); v.preload = 'none';
        }
        var im = document.querySelectorAll('img:not([loading])');
        for (var m = 0; m < im.length; m++) im[m].loading = 'lazy';
      }
    } catch (e) { }
  }
  window.__ytpFbRun = run;

  var timer = null;
  function later() { if (timer) return; timer = setTimeout(function () { timer = null; run(); }, 350); }
  new MutationObserver(later).observe(document.documentElement, { childList: true, subtree: true });

  // autoplay off: a video may only start within 1.5s of a real touch
  document.addEventListener('touchstart', function () { window.__ytpTouch = Date.now(); }, true);
  document.addEventListener('play', function (e) {
    var C = window.__ytpFbCfg || {};
    if (C.saver && e.target && e.target.tagName === 'VIDEO' && Date.now() - (window.__ytpTouch || 0) > 1500) e.target.pause();
  }, true);

  // tells the native pull-to-refresh whether the scrolling area is at the top
  document.addEventListener('scroll', function (e) {
    try {
      var t = (e.target === document || e.target === document.documentElement) ? (document.scrollingElement || document.documentElement) : e.target;
      if (window.FbBridge) window.FbBridge.atTop((t.scrollTop || 0) <= 0);
    } catch (x) { }
  }, true);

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

  run();
})();
