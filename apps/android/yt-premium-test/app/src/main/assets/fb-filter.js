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

  run();
})();
