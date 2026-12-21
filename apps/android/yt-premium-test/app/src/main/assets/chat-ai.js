/* WhatsApp Web + Telegram Web helper for the AI button. Reads the open chat only when the person taps the button.
   Selectors are best guesses (WhatsApp / Telegram change their markup): everything is in this one file. */
(function () {
  if (window.__ytpChatLoaded) { if (window.__ytpEmbed) window.__ytpEmbed(); return; }
  window.__ytpChatLoaded = true;
  var host = location.hostname;
  var isWa = host.indexOf('whatsapp') >= 0;

  function composer() {
    var sel = isWa
      ? ['footer div[contenteditable="true"][data-tab]', 'footer div[contenteditable="true"]', '#main div[contenteditable="true"]', 'div[contenteditable="true"][aria-placeholder="Type a message"]']
      : ['.input-message-input[contenteditable="true"]', 'div.input-message-input', 'div[contenteditable="true"]'];
    for (var i = 0; i < sel.length; i++) { var e = document.querySelector(sel[i]); if (e) return e; }
    return null;
  }

  function msgText(el) {
    var t = (el.innerText || '').replace(/\s+/g, ' ').trim();
    return t;
  }

  // photo of a message -> small jpeg (base64, no prefix). blob: images are same-origin, so the canvas stays readable.
  function b64(img) {
    try {
      var w = img.naturalWidth, h = img.naturalHeight;
      if (!w || !h || w < 120 || h < 120) return '';
      var k = Math.min(1, 900 / Math.max(w, h));
      var c = document.createElement('canvas');
      c.width = Math.round(w * k); c.height = Math.round(h * k);
      c.getContext('2d').drawImage(img, 0, 0, c.width, c.height);
      return (c.toDataURL('image/jpeg', 0.72).split(',')[1]) || '';
    } catch (e) { return ''; }
  }
  function photosOf(node) {
    var im = node.querySelectorAll(isWa ? 'img[src^="blob:"], img[src^="data:image"]' : '.attachment img, .media-container img, img.media-photo');
    var out = [];
    for (var i = 0; i < im.length; i++) {
      var x = im[i];
      if (x.closest('.avatar-photo, .Avatar, .emoji, .sticker, [data-testid*="sticker"]')) continue;
      out.push(x);
    }
    return out;
  }

  function waNodes() {
    var sels = ['.message-in, .message-out', '#main [data-id]', '#main [data-pre-plain-text]', '#main [role="row"]'];
    for (var i = 0; i < sels.length; i++) {
      var all = Array.prototype.slice.call(document.querySelectorAll(sels[i]));
      var top = all.filter(function (e) { return !all.some(function (o) { return o !== e && o.contains(e); }); });
      if (top.length) return top;
    }
    return [];
  }
  function waMine(nd) {
    if (nd.closest('.message-out') || nd.querySelector('.message-out, [data-icon="tail-out"], [data-icon="msg-check"], [data-icon="msg-dblcheck"]')) return true;
    if (nd.closest('.message-in') || nd.querySelector('.message-in, [data-icon="tail-in"]')) return false;
    var id = (nd.closest('[data-id]') || nd).getAttribute('data-id') || '';
    if (id.indexOf('true_') === 0) return true;
    if (id.indexOf('false_') === 0) return false;
    var b = (nd.querySelector('[data-pre-plain-text]') || nd).getBoundingClientRect(), m = (document.querySelector('#main') || document.body).getBoundingClientRect();
    return b.left - m.left > m.right - b.right + 8;
  }
  function waText(nd) {
    var all = Array.prototype.slice.call(nd.querySelectorAll('span.selectable-text, [data-testid="selectable-text"]'));
    if (all.length) return msgText(all[all.length - 1]);           // the last one is the message, earlier ones are the quoted text
    var c = nd.matches('.copyable-text') ? nd : nd.querySelector('.copyable-text');
    return msgText(c || nd).replace(/\s*\d{1,2}:\d{2}\s*([AaPp][Mm])?\s*$/, '');
  }

  // last N messages, oldest first, each as "Me: ..." or "Them: ..."; a message with a photo gets [photo]. images = up to 3 newest photos.
  function readChatRich(n, wantImages) {
    var nodes = [], lines = [], imgs = [];
    if (isWa) nodes = waNodes();
    else nodes = Array.prototype.slice.call(document.querySelectorAll('.bubble:not(.service)'));
    nodes = nodes.slice(-n);
    for (var i = 0; i < nodes.length; i++) {
      var nd = nodes[i], t = '', mine;
      if (isWa) {
        mine = waMine(nd);
        t = waText(nd);
      } else {
        mine = nd.classList.contains('is-out');
        var tm = nd.querySelector('.translatable-message');
        if (tm) t = msgText(tm);
        else { var m = nd.querySelector('.message'); if (m) { var cl = m.cloneNode(true); var jk = cl.querySelectorAll('.time, .reactions, .inner, .MessageMeta'); for (var k = 0; k < jk.length; k++) jk[k].remove(); t = msgText(cl); } }
      }
      var ph = photosOf(nd);
      if (!t && !ph.length) continue;
      lines.push((mine ? 'Me: ' : 'Them: ') + (t || '') + (ph.length ? (t ? ' ' : '') + '[photo]' : ''));
      if (wantImages) for (var q = 0; q < ph.length; q++) { var d = b64(ph[q]); if (d) imgs.push(d); }
    }
    // last resort: none of the selectors matched, so send the visible text of the open chat
    var main = isWa && !lines.length && document.querySelector('#main');
    if (main) {
      var skip = Array.prototype.map.call(main.querySelectorAll('header, footer'), function (e) { return e.innerText || ''; });
      var all = main.innerText || '';
      skip.forEach(function (x) { if (x) all = all.replace(x, ''); });
      lines = all.split('\n').map(function (x) { return x.trim(); }).filter(function (x) { return x && !/^\d{1,2}:\d{2}(\s*[AaPp][Mm])?$/.test(x); }).slice(-30);
    }
    return { chat: lines, images: imgs.slice(-3) };
  }

  window.__ytpChat = function (wantImages) {
    var box = composer();
    var links = [];
    var all = document.querySelectorAll(isWa ? 'div[data-pre-plain-text] a[href]' : '.bubble .message a[href]');
    for (var i = 0; i < all.length && links.length < 12; i++) links.push(all[i].href);
    var r = readChatRich(12, !!wantImages);
    return JSON.stringify({ chat: r.chat, images: r.images, boxText: box ? (box.innerText || '').trim() : '', links: links });
  };

  // puts text in the message box. It is NOT sent: the person taps Send.
  window.__ytpFill = function (text) {
    var box = composer();
    if (!box) return 'nobox';
    box.focus();
    try {
      document.execCommand('selectAll', false, null);
      if (document.execCommand('insertText', false, text)) return 'typed';
    } catch (e) { }
    try {
      var dt = new DataTransfer();
      dt.setData('text/plain', text);
      box.dispatchEvent(new ClipboardEvent('paste', { clipboardData: dt, bubbles: true, cancelable: true }));
      return 'typed';
    } catch (e2) { }
    return 'failed';
  };

  // ── AI button INSIDE the chat's message bar (next to send / mic), not floating over the page ──
  var BTN = 'ytp-ai-embed';
  function embedSpot() {
    if (isWa) {
      var box = composer();
      if (!box || !box.closest('footer, #main')) return null;
      var stop = box.closest('footer') || document.querySelector('#main');
      for (var node = box; node && node !== stop && node.parentElement; node = node.parentElement) {
        var par = node.parentElement, cs = getComputedStyle(par);
        node.style.minWidth = '0';                              // let the text field shrink so send / mic stay on screen
        var others = Array.prototype.filter.call(par.children, function (c) { return c !== node && c.id !== BTN; });
        if (/flex/.test(cs.display) && cs.flexDirection.indexOf('row') === 0 && others.length) return { parent: par, before: node.nextElementSibling };
      }
      return { parent: document.body, before: null, float: stop };
    }
    var c = document.querySelector('.chat-input .btn-send-container, .chat-input-main .btn-send-container');
    if (c && c.parentElement) return { parent: c.parentElement, before: c };
    var ci = document.querySelector('.chat-input');
    return ci ? { parent: ci, before: null } : null;
  }
  // fallback only: float just above the message bar
  function place(b, spot) {
    if (!spot.float) return;
    b.style.position = 'fixed';
    b.style.right = '10px';
    b.style.bottom = Math.max(8, window.innerHeight - spot.float.querySelector('[contenteditable="true"]').getBoundingClientRect().top + 14) + 'px';
  }
  function embedEnsure() {
    try {
      var spot = embedSpot(), cur = document.getElementById(BTN);
      if (!spot) { if (cur) cur.remove(); return; }
      if (cur && cur.parentElement === spot.parent) { place(cur, spot); return; }
      if (cur) cur.remove();
      if (!document.getElementById(BTN + '-css')) {
        var st = document.createElement('style'); st.id = BTN + '-css';
        st.textContent = '@keyframes ytpGlow{0%,100%{box-shadow:0 0 0 0 rgba(124,77,255,.55)}50%{box-shadow:0 0 0 6px rgba(124,77,255,0)}}' +
          '#' + BTN + '{display:inline-flex;flex:none;align-items:center;justify-content:center;width:32px;height:32px;margin:0 3px;align-self:center;border-radius:50%;' +
          'background:linear-gradient(135deg,#7c4dff,#18a0fb);color:#fff;font:600 18px/1 sans-serif;cursor:pointer;user-select:none;-webkit-user-select:none;' +
          'border:1.5px solid rgba(255,255,255,.35);animation:ytpGlow 2s infinite;z-index:5}';
        (document.head || document.documentElement).appendChild(st);
      }
      var b = document.createElement('div');
      b.id = BTN; b.textContent = '✨'; b.setAttribute('role', 'button'); b.setAttribute('aria-label', 'AI reply');
      var timer = null, long = false;
      b.addEventListener('touchstart', function () { long = false; timer = setTimeout(function () { long = true; try { window.YtpAi && window.YtpAi.menu(); } catch (e) { } }, 650); }, { passive: true });
      b.addEventListener('touchend', function () { clearTimeout(timer); }, { passive: true });
      b.addEventListener('touchmove', function () { clearTimeout(timer); }, { passive: true });
      b.addEventListener('mousedown', function (e) { e.preventDefault(); });        // do not steal focus from the message box
      b.addEventListener('click', function (e) {
        e.preventDefault(); e.stopPropagation();
        if (long) { long = false; return; }
        try { window.YtpAi && window.YtpAi.open(); } catch (x) { }
      }, true);
      if (spot.before && spot.before.parentElement === spot.parent) spot.parent.insertBefore(b, spot.before); else spot.parent.appendChild(b);
      place(b, spot);
    } catch (e) { }
  }
  var embedT = null;
  window.__ytpEmbed = function () {
    embedEnsure();
    if (window.__ytpEmbedOn) return;
    window.__ytpEmbedOn = true;
    try { new MutationObserver(function () { if (embedT) return; embedT = setTimeout(function () { embedT = null; embedEnsure(); }, 400); }).observe(document.body || document.documentElement, { childList: true, subtree: true }); } catch (e) { }
    setInterval(embedEnsure, 2000);
  };
  window.__ytpEmbedBusy = function (on) { var b = document.getElementById(BTN); if (b) { b.style.opacity = on ? '.45' : '1'; b.textContent = on ? '⏳' : '✨'; } };
  window.__ytpEmbed();
})();
