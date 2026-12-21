/* WhatsApp Web as a phone app: one pane at a time (chat list OR open chat). __ytpPhone(false) gives the PC layout back. */
(function () {
  if (window.__ytpPhone || location.hostname.indexOf('whatsapp') < 0) return;
  var on = true, showList = false;
  var css = document.createElement('style');
  css.textContent = '.ytp-hide{display:none!important}' +
    '.ytp-full{flex:1 1 100%!important;width:100%!important;max-width:100%!important;min-width:0!important}' +
    '#ytp-back{flex:none;width:34px;height:40px;font-size:30px;line-height:36px;text-align:center;color:inherit;cursor:pointer}';
  (document.head || document.documentElement).appendChild(css);

  function clear() {
    ['ytp-hide', 'ytp-full'].forEach(function (c) { Array.prototype.forEach.call(document.querySelectorAll('.' + c), function (e) { e.classList.remove(c); }); });
  }
  function apply() {
    var side = document.querySelector('#side') || document.querySelector('#pane-side'), main = document.querySelector('#main');
    var back = document.getElementById('ytp-back');
    clear();
    if (!on || !side) { if (back) back.remove(); return; }
    // the row that holds the columns: first ancestor of the list that is wider than one column
    var row = side.parentElement;
    if (main) { while (row && !row.contains(main)) row = row.parentElement; }
    else { while (row && row.parentElement && row.children.length < 2) row = row.parentElement; while (row && row.parentElement && row.getBoundingClientRect().width < window.innerWidth - 2) row = row.parentElement; }
    if (!row) return;
    var cols = Array.prototype.slice.call(row.children);
    var list = cols.filter(function (c) { return c.contains(side); })[0];
    var chat = main && cols.filter(function (c) { return c.contains(main); })[0];
    if (!list) return;
    if (chat && !showList) {
      cols.slice(0, cols.indexOf(chat)).forEach(function (c) { c.classList.add('ytp-hide'); });
      chat.classList.add('ytp-full');
      var head = main.querySelector('header');
      if (head && (!back || back.parentElement !== head)) {
        if (back) back.remove();
        back = document.createElement('div'); back.id = 'ytp-back'; back.textContent = '‹';
        back.addEventListener('click', function (e) { e.preventDefault(); e.stopPropagation(); showList = true; apply(); }, true);
        head.insertBefore(back, head.firstChild);
      }
    } else {
      cols.slice(cols.indexOf(list) + 1).forEach(function (c) { c.classList.add('ytp-hide'); });
      list.classList.add('ytp-full');
    }
  }
  // tapping a chat in the list opens it
  document.addEventListener('click', function (e) {
    if (showList && e.target.closest && e.target.closest('#pane-side [role="row"], #pane-side [role="listitem"]')) { showList = false; setTimeout(apply, 250); }
  }, true);
  window.__ytpPhone = function (v) { on = v; showList = false; apply(); };
  window.__ytpBack = function () { if (on && !showList && document.querySelector('#main')) { showList = true; apply(); return true; } return false; };
  var t = null;
  new MutationObserver(function () { if (t) return; t = setTimeout(function () { t = null; apply(); }, 300); }).observe(document.documentElement, { childList: true, subtree: true });
  apply();
})();
