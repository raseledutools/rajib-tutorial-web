/* Facebook mode: AI helper. __ytpGrab() reads the page (post / comments / reply target / chat / composer text) and says which mode the open box is in.
   __ytpPost(text, noSend) types into the open box (and presses send unless noSend). Nothing is ever sent automatically by the app: the person taps Send. */
window.__ytpGrab = function () {
  function txt(e) { return ((e && e.innerText) || '').replace(/[ \t]+\n/g, '\n').replace(/\n{3,}/g, '\n\n').trim(); }
  function vis(e) { return e && e.getClientRects && e.getClientRects().length > 0; }
  var sel = '[data-sigil="comment-body"],[data-commentid],[aria-label^="Comment by"],[aria-label^="Reply by"],[aria-label^="কমেন্ট"]';
  var boxSels = ['textarea[name="comment_text"]', 'textarea[name="xc_message"]', 'textarea[data-sigil*="comment"]', 'div[role="textbox"][contenteditable="true"]',
                 '[contenteditable="true"][aria-label*="omment" i]', '[contenteditable="true"][aria-label*="কমেন্ট"]', 'textarea'];
  var box = null;
  for (var bi = 0; bi < boxSels.length && !box; bi++) {
    var bl = document.querySelectorAll(boxSels[bi]);
    for (var bj = bl.length - 1; bj >= 0; bj--) {
      var rr = bl[bj].getBoundingClientRect();
      if (vis(bl[bj]) && rr.width > 80 && rr.top >= 0 && rr.top < window.innerHeight - 20) { box = bl[bj]; break; }
    }
  }
  var lab = '', boxText = '';
  if (box) {
    lab = (box.getAttribute('aria-label') || '') + ' ' + (box.getAttribute('placeholder') || '') + ' ' + (box.getAttribute('name') || '') + ' ' + (box.getAttribute('data-sigil') || '');
    boxText = ((box.value !== undefined && box.tagName === 'TEXTAREA') ? box.value : (box.innerText || '')).trim();
  }
  var mode = 'comment';
  if (/messenger\.com/.test(location.hostname) || /\/messages(\/|$)|^\/t\/\d/.test(location.pathname)) mode = 'chat';
  else if (box && (/xc_message|on your mind|মনে কী|write something|say something|কিছু লিখুন/i.test(lab) || /composer/.test(location.pathname + location.search))) mode = 'compose';
  else if (box && /repl|উত্তর/i.test(lab)) mode = 'reply';

  var target = '';
  if (mode === 'reply' && box) {
    var p = box;
    for (var d = 0; p && d < 10; d++) {
      p = p.parentElement; if (!p) break;
      var c = p.querySelectorAll(sel);
      if (c.length) { target = txt(c[0]).slice(0, 400); break; }
    }
  }

  var art = document.querySelector('[role="article"]') || document.querySelector('main') || document.body;
  var post = txt(art).slice(0, 1800);
  var list = [], seen = {};
  var nodes = document.querySelectorAll(sel);
  for (var i = 0; i < nodes.length; i++) {
    var t = txt(nodes[i]);
    if (t.length < 2 || t.length > 1200 || seen[t]) continue;
    seen[t] = 1; list.push(t.slice(0, 300));
  }
  var comments = list.slice(-10);
  var body = txt(document.body);
  var tail = comments.length ? '' : body.slice(-2800);          // markup not recognised: let the AI read the end of the page
  if (!post || post.length < 15) post = body.slice(0, 3000);

  var chat = [];
  if (mode === 'chat') {
    var ms = document.querySelectorAll('[data-sigil*="message-text"],[data-scope="messages_table"] [dir="auto"],[role="row"] [dir="auto"],[role="gridcell"] [dir="auto"]');
    var last = '';
    for (var m = 0; m < ms.length; m++) {
      var mt = txt(ms[m]);
      if (mt.length < 1 || mt.length > 600 || mt === last || mt === boxText) continue;
      last = mt; chat.push(mt);
    }
    chat = chat.slice(-12);
  }

  var links = [], ls = (art || document).querySelectorAll('a[href]');
  for (var k = 0; k < ls.length && links.length < 5; k++) {
    var h = ls[k].href || '';
    var um = h.match(/[?&]u=([^&]+)/);
    if (/l\.facebook\.com\/l\.php|lm\.facebook\.com\/l\.php/.test(h) && um) { try { h = decodeURIComponent(um[1]); } catch (x) { } }
    if (!/^https?:/.test(h)) continue;
    var hh = ''; try { hh = new URL(h).hostname; } catch (x) { continue; }
    if (/(^|\.)(facebook\.com|fb\.com|fb\.me|fbcdn\.net|messenger\.com|m\.me)$/.test(hh)) continue;
    if (links.indexOf(h) === -1) links.push(h.slice(0, 200));
  }
  return JSON.stringify({ mode: mode, url: location.href, post: post, comments: comments, tail: tail, target: target, boxText: boxText.slice(0, 1500), chat: chat, links: links });
};

window.__ytpPost = function (t, noSend) {
  function vis(e) { return e && e.getClientRects && e.getClientRects().length > 0 && !e.disabled && e.getAttribute('aria-disabled') !== 'true'; }
  var sels = ['textarea[name="comment_text"]', 'textarea[name="xc_message"]', 'textarea[data-sigil*="comment"]', 'div[role="textbox"][contenteditable="true"]',
              '[contenteditable="true"][aria-label*="omment" i]', '[contenteditable="true"][aria-label*="কমেন্ট"]', 'textarea'];
  var e = null;
  for (var i = 0; i < sels.length && !e; i++) {
    var l = document.querySelectorAll(sels[i]);
    for (var j = l.length - 1; j >= 0; j--) { if (vis(l[j])) { e = l[j]; break; } }
  }
  if (!e) return 'nobox';
  try { var rr = e.getBoundingClientRect(); if (rr.top < 0 || rr.bottom > window.innerHeight) e.scrollIntoView({ block: 'center' }); } catch (x) { }
  e.focus();
  if (e.tagName === 'TEXTAREA') {
    var set = Object.getOwnPropertyDescriptor(HTMLTextAreaElement.prototype, 'value').set;
    set.call(e, t);
    e.dispatchEvent(new Event('input', { bubbles: true }));
  } else {
    var r = document.createRange(); r.selectNodeContents(e);
    var s = window.getSelection(); s.removeAllRanges(); s.addRange(r);
    document.execCommand('delete', false, null);
    document.execCommand('insertText', false, t);
    if (!(e.innerText || '').trim()) {
      e.textContent = t;
      e.dispatchEvent(new InputEvent('input', { bubbles: true, inputType: 'insertText', data: t }));
    }
  }
  if (noSend) return 'typed';                                   // paste only, the person taps Send
  function tap(b) {
    var rc = b.getBoundingClientRect();
    var o = { bubbles: true, cancelable: true, view: window, clientX: rc.left + rc.width / 2, clientY: rc.top + rc.height / 2, button: 0 };
    ['pointerdown', 'mousedown', 'pointerup', 'mouseup', 'click'].forEach(function (n) {
      try { var C = (n.indexOf('pointer') === 0 && window.PointerEvent) ? PointerEvent : MouseEvent; b.dispatchEvent(new C(n, o)); } catch (x) { }
    });
  }
  function findBtn() {
    var p = e;
    for (var d = 0; p && d < 7; d++) {
      p = p.parentElement; if (!p) break;
      var bs = p.querySelectorAll('button,[role="button"],[type="submit"],[data-sigil*="submit"]');
      for (var k = 0; k < bs.length; k++) {
        var z = bs[k];
        var lab = ((z.getAttribute('aria-label') || '') + ' ' + (z.innerText || '') + ' ' + (z.getAttribute('data-sigil') || '')).toLowerCase();
        if (/photo|sticker|gif|emoji|attach|camera|ছবি|স্টিকার/.test(lab)) continue;
        if (/post|send|submit|comment|পোস্ট|পাঠান|কমেন্ট/.test(lab) && vis(z)) return z;
      }
    }
    return null;
  }
  var tries = 0;
  (function go() {
    var b = findBtn();
    if (b) { tap(b); return; }
    if (++tries < 10) { setTimeout(go, 300); return; }
    ['keydown', 'keypress', 'keyup'].forEach(function (k) {
      e.dispatchEvent(new KeyboardEvent(k, { key: 'Enter', code: 'Enter', keyCode: 13, which: 13, bubbles: true }));
    });
  })();
  return 'typed';
};

/* Video summary input: the biggest visible video's subtitle cues (if the player exposes any) + the post text around it. */
window.__ytpGrabVideo = function () {
  function txt(e) { return ((e && e.innerText) || '').replace(/[ \t]+\n/g, '\n').replace(/\n{3,}/g, '\n\n').trim(); }
  var W = window.innerWidth, H = window.innerHeight, best = null, area = 0;
  var vs = document.querySelectorAll('video');
  for (var i = 0; i < vs.length; i++) {
    var r = vs[i].getBoundingClientRect();
    var w = Math.min(r.right, W) - Math.max(r.left, 0), h = Math.min(r.bottom, H) - Math.max(r.top, 0);
    if (w > 100 && h > 80 && w * h > area) { area = w * h; best = vs[i]; }
  }
  var cues = [];
  if (best) {
    var tt = best.textTracks || [];
    for (var a = 0; a < tt.length; a++) {
      try {
        if (tt[a].mode === 'disabled') tt[a].mode = 'hidden';
        var cs = tt[a].cues;
        if (cs) for (var b = 0; b < cs.length; b++) cues.push(String(cs[b].text || '').replace(/<[^>]+>/g, ''));
      } catch (x) { }
    }
  }
  var box = (best && best.closest('[role="article"],[data-tracking-duration-id]')) || document.querySelector('[role="article"]') || document.body;
  return JSON.stringify({ has: !!best, cues: cues.join(' ').slice(0, 6000), post: txt(box).slice(0, 1500), url: location.href });
};
