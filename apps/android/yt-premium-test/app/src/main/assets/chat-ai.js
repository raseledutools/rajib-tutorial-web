/* WhatsApp Web + Telegram Web helper for the AI button. Reads the open chat only when the person taps the button.
   Selectors are best guesses (WhatsApp / Telegram change their markup): everything is in this one file. */
(function () {
  if (window.__ytpChatLoaded) return;
  window.__ytpChatLoaded = true;
  var host = location.hostname;
  var isWa = host.indexOf('whatsapp') >= 0;

  function composer() {
    var sel = isWa
      ? ['footer div[contenteditable="true"][data-tab]', 'footer div[contenteditable="true"]', 'div[contenteditable="true"][role="textbox"]']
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

  // last N messages, oldest first, each as "Me: ..." or "Them: ..."; a message with a photo gets [photo]. images = up to 3 newest photos.
  function readChatRich(n, wantImages) {
    var nodes = [], lines = [], imgs = [];
    if (isWa) {
      nodes = Array.prototype.slice.call(document.querySelectorAll('.message-in, .message-out'));
    } else {
      nodes = Array.prototype.slice.call(document.querySelectorAll('.bubble:not(.service)'));
    }
    nodes = nodes.slice(-n);
    for (var i = 0; i < nodes.length; i++) {
      var nd = nodes[i], t = '', mine;
      if (isWa) {
        mine = nd.classList.contains('message-out');
        var sp = nd.querySelector('[data-pre-plain-text] span.selectable-text') || nd.querySelector('span.selectable-text');
        t = sp ? msgText(sp) : '';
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
})();
