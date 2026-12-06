(function () {
  try {
    const out = [];
    const vis = e => !!(e.offsetWidth || e.offsetHeight || e.getClientRects().length);
    out.push('URL: ' + location.href);
    out.push('UA: ' + navigator.userAgent);
    out.push('viewport: ' + innerWidth + 'x' + innerHeight);
    out.push('webrtc: ' + (!!window.RTCPeerConnection) + ', getUserMedia: ' + (!!(navigator.mediaDevices && navigator.mediaDevices.getUserMedia)));
    ['#telNumber', '.dialBtn', '.mob-dialBtn', '#dialerShowingModal', '.dialNow', '[class*="hangup" i]'].forEach(s => {
      let n = 0, v = 0;
      try { const l = document.querySelectorAll(s); n = l.length; v = [...l].filter(vis).length; } catch (e) {}
      out.push('sel ' + s + ': ' + n + ' found, ' + v + ' visible');
    });
    try {
      const cb = document.querySelector('.contactBtn');
      out.push('--- tab bar html ---');
      out.push(cb ? (cb.parentElement.parentElement || cb.parentElement).outerHTML.slice(0, 1500) : 'no .contactBtn');
      out.push('--- first rows html ---');
      out.push(JSON.stringify(window.__alapxRows ? window.__alapxRows() : []));
    } catch (e) {}
    try {
      out.push('--- dial log ---');
      out.push((window.__alapxLog || []).join('\n') || '(empty)');
      out.push('pcs: ' + (window.__alapxPcs || []).map(pc => pc.connectionState + '/' + pc.iceConnectionState).join(', '));
      out.push('meta viewport: ' + ((document.querySelector('meta[name=viewport]') || {}).content || 'none'));
    } catch (e) {}
    out.push('--- page text ---');
    out.push((document.body.innerText || '').replace(/\s+/g, ' ').slice(0, 400));
    out.push('--- visible clickable ---');
    [...document.querySelectorAll('button,a,input,[onclick],[role=button]')].filter(vis).slice(0, 40).forEach(e => {
      const c = e.className && e.className.baseVal !== undefined ? e.className.baseVal : e.className;
      out.push(e.tagName.toLowerCase() + ' id=' + (e.id || '') + ' class=' + String(c || '').slice(0, 50) +
        ' onclick=' + (e.getAttribute('onclick') || '').slice(0, 40) + ' text=' + ((e.innerText || e.value || '').trim().slice(0, 20)));
    });
    return out.join('\n');
  } catch (e) { return 'debug error: ' + e; }
})()
