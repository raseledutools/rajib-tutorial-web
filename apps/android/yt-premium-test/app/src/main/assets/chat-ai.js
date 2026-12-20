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

  // last N messages, oldest first, each as "Me: ..." or "Them: ..."
  function readChat(n) {
    var out = [];
    if (isWa) {
      var rows = document.querySelectorAll('div[data-pre-plain-text]');
      for (var i = 0; i < rows.length; i++) {
        var r = rows[i];
        var span = r.querySelector('span.selectable-text, span[dir]') || r;
        var t = msgText(span);
        if (!t) continue;
        var mine = !!r.closest('.message-out');
        out.push((mine ? 'Me: ' : 'Them: ') + t);
      }
    } else {
      var bs = document.querySelectorAll('.bubble:not(.service) .message');
      for (var j = 0; j < bs.length; j++) {
        var b = bs[j];
        var clone = b.cloneNode(true);
        var junk = clone.querySelectorAll('.time, .reactions, .inner, .MessageMeta');
        for (var k = 0; k < junk.length; k++) { if (!junk[k].querySelector('.translatable-message')) junk[k].remove(); }
        var tm = b.querySelector('.translatable-message');
        var tx = msgText(tm || clone);
        if (!tx) continue;
        var bub = b.closest('.bubble');
        var out2 = bub && bub.classList.contains('is-out');
        out.push((out2 ? 'Me: ' : 'Them: ') + tx);
      }
    }
    return out.slice(-n);
  }

  window.__ytpChat = function () {
    var box = composer();
    var links = [];
    var all = document.querySelectorAll(isWa ? 'div[data-pre-plain-text] a[href]' : '.bubble .message a[href]');
    for (var i = 0; i < all.length && links.length < 12; i++) links.push(all[i].href);
    return JSON.stringify({ chat: readChat(12), boxText: box ? (box.innerText || '').trim() : '', links: links });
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
