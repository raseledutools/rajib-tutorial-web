(function(pick,label){
  function vis(e){var r=e.getBoundingClientRect();return r.width>0&&r.height>0&&getComputedStyle(e).visibility!=='hidden';}
  function words(e){return (e.innerText||e.getAttribute('aria-label')||'').replace(/\s+/g,' ').trim();}
  var SEL='button,[role=button],[role=radio],[role=checkbox],[role=option],label';
  var OUT='nav,aside,header,[data-testid="user-message"],.font-claude-response,.standard-markdown,.markdown,model-response .model-response-text';
  var YES=/^(allow|allow once|allow always|always allow|allow for this chat|allow for this conversation|approve|accept|deny|decline|don.?t allow|reject)\b/i;
  function clicks(box){return [].filter.call(box.querySelectorAll(SEL),function(b){return vis(b)&&!b.disabled&&words(b)&&!b.querySelector(SEL);});}
  var all=[].filter.call(document.querySelectorAll('button,[role=button]'),function(b){return vis(b)&&!b.closest(OUT);});
  var start=null;
  for(var i=all.length-1;i>=0;i--){var t=words(all[i]);if(t.length<40&&(YES.test(t)||/^skip\b/i.test(t))){start=all[i];break;}}
  if(!start){var g=[].filter.call(document.querySelectorAll('[role=radiogroup],[role=listbox][aria-multiselectable]'),function(x){return vis(x)&&!x.closest(OUT)&&!x.closest('[role=menu]');});if(g.length)start=g[g.length-1];}
  if(!start)return '';
  var box=start.parentElement,need=/^skip\b/i.test(words(start))?3:2;
  while(box&&box!==document.body&&(clicks(box).length<need||words(box).length<12))box=box.parentElement;
  if(!box||box===document.body||box.matches('main'))return '';
  var list=clicks(box);
  if(list.length>12)return '';
  if(pick>=0){
    var el=list[pick];
    if(!el||words(el).slice(0,90)!==label)return 'gone';
    ['pointerdown','mousedown','pointerup','mouseup'].forEach(function(n){el.dispatchEvent(new (n.indexOf('pointer')===0&&window.PointerEvent?PointerEvent:MouseEvent)(n,{bubbles:true,button:0}));});
    el.click();return 'ok';
  }
  var q=box.innerText||'';
  list.forEach(function(b){var t=b.innerText;if(t)q=q.replace(t,'');});
  return JSON.stringify({q:q.replace(/\n\s*\n+/g,'\n').trim().slice(0,600),o:list.map(function(b){
    var on=b.getAttribute('aria-checked')==='true'||b.getAttribute('aria-selected')==='true'||(b.control&&b.control.checked);
    return {t:words(b).slice(0,90),on:!!on};})});
})