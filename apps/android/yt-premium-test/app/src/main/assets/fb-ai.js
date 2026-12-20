/* Facebook mode: AI comment helper. __ytpGrab() reads the open post + its last comments; __ytpPost(text, noSend) types a comment (and presses send unless noSend). */
window.__ytpGrab = function () {
  function txt(e) { return ((e && e.innerText) || '').replace(/[ \t]+\n/g, '\n').replace(/\n{3,}/g, '\n\n').trim(); }
  function vis(e) { return e && e.getClientRects && e.getClientRects().length > 0; }
  var art = document.querySelector('[role="article"]') || document.querySelector('main') || document.body;
  var post = txt(art).slice(0, 1800);
  var sel = '[data-sigil="comment-body"],[data-commentid],[aria-label^="Comment by"],[aria-label^="Reply by"],[aria-label^="কমেন্ট"]';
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
  return JSON.stringify({ url: location.href, post: post, comments: comments, tail: tail });
};

window.__ytpPost = function (t, noSend) {
  function vis(e) { return e && e.getClientRects && e.getClientRects().length > 0 && !e.disabled && e.getAttribute('aria-disabled') !== 'true'; }
  var sels = ['textarea[name="comment_text"]', 'textarea[data-sigil*="comment"]', 'div[role="textbox"][contenteditable="true"]',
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
