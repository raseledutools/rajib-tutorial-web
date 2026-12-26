(function(id,replySel){
var q={chatgpt:'[data-testid^="conversation-turn-"],[data-message-author-role]',claude:'[data-test-render-count],[data-testid="user-message"],.font-claude-response',gemini:'user-query,model-response'}[id];
var BODY={chatgpt:'.markdown,[data-message-author-role="user"] .whitespace-pre-wrap',claude:'[data-testid="user-message"],.standard-markdown,.progressive-markdown',gemini:'user-query .query-text,message-content'}[id];
var SKIP='button,[role=button],[role=menu],nav,header,footer,svg,style,script,form,details,model-thoughts,.thoughts-container,[data-testid*="thinking"],[aria-hidden="true"],[contenteditable="true"],textarea,.sr-only,.cdk-visually-hidden,.katex-html,.copy-button,code-block-decoration';
var U={chatgpt:'[data-message-author-role="user"]',claude:'[data-testid="user-message"]',gemini:'user-query'}[id];
function outer(sel){var l;try{l=[].slice.call(document.querySelectorAll(sel));}catch(x){return [];}
  return l.filter(function(e){for(var p=e.parentElement;p;p=p.parentElement)if(p.matches(sel))return false;return true;});}
/* every single message (yours or the AI's) in order: your own kind first, then the selectors the sending code already trusts */
var all=outer(U+(replySel?','+replySel:''));
if(!all.length)all=outer(q);
var n=0,out=[];
var STEP='details,model-thoughts,.thoughts-container,[data-testid*="thinking"],button[aria-expanded]:not([aria-haspopup])';
function stepOf(el,add){
  var head=el.matches('button')?el:el.querySelector('summary,button,[role=button]');
  var label=((head||el).innerText||(head||el).textContent||'').trim().split('\n')[0].slice(0,120);
  if(label.length<3||/^(copy|retry|edit|share|show more|show less)$/i.test(label))return;
  var box=el;
  if(el.matches('button')){var cid=el.getAttribute('aria-controls');box=(cid&&document.getElementById(cid))||el.nextElementSibling;}
  var d=box?(box.textContent||'').trim():'';
  if(d.indexOf(label)===0)d=d.slice(label.length).trim();
  add({t:'step',x:label,d:d.slice(0,6000)});
}
document.querySelectorAll('[data-rf]').forEach(function(x){x.removeAttribute('data-rf')});

/* one answer (or message) as ordered blocks: words as light markdown, code, tables, pictures */
function blocks(root,add){
  var cur='';
  function flush(){var t=cur.replace(/[ \t]+\n/g,'\n').replace(/\n{3,}/g,'\n\n').trim();if(t)add({t:'md',x:t});cur='';}
  function nl(two){cur=cur.replace(/[ \t]+$/,'');if(cur&&!/\n$/.test(cur))cur+='\n';if(two&&cur&&!/\n\n$/.test(cur))cur+='\n';}
  function kids(x){for(var c=x.firstChild;c;c=c.nextSibling)walk(c);}
  function inner(x){var s=cur;cur='';kids(x);var r=cur;cur=s;return r.replace(/\s+$/,'').replace(/^\s+/,'');}
  function walk(x){
    if(x.nodeType===3){var v=x.nodeValue.replace(/\s+/g,' ');if(!cur||/\s$/.test(cur))v=v.replace(/^ /,'');cur+=v;return;}
    if(x.nodeType!==1)return;
    if(x!==root&&x.matches(SKIP))return;
    var g=x.tagName;
    if(x.classList&&x.classList.contains('katex')){var a=x.querySelector('annotation');if(a){cur+=' '+a.textContent+' ';return;}}
    if(g==='BR'){cur+='\n';return;}
    if(g==='HR'){nl(1);cur+='---';nl(1);return;}
    if(g==='PRE'){
      flush();
      var c=x.querySelector('code'),src=(c||x).textContent.replace(/\n+$/,'');
      if(src.trim()){var lang='',m=c&&/language-([\w+#-]+)/.exec(c.className||'');if(m)lang=m[1];
        if(!lang){var hd=x.parentElement&&x.parentElement.querySelector('.code-block-decoration span,[class*="lang"]');if(hd&&hd.textContent.length<20)lang=hd.textContent.trim();}
        add({t:'code',x:src.slice(0,60000),lang:lang});}
      return;}
    if(g==='IMG'){flush();img(x,add);return;}
    if(g==='CANVAS'){if(x.width>=200){try{flush();add({t:'img',u:x.toDataURL()});}catch(e){}}return;}
    if(g==='TABLE'){
      flush();var rows=[];
      [].slice.call(x.querySelectorAll('tr')).forEach(function(r){var cells=[].slice.call(r.children).filter(function(d){return d.tagName==='TD'||d.tagName==='TH'}).map(function(d){return inner(d).replace(/\s*\n\s*/g,' ')});if(cells.length)rows.push(cells);});
      if(rows.length)add({t:'table',rows:rows});return;}
    if(/^H[1-6]$/.test(g)){nl(1);cur+=new Array(+g[1]+1).join('#')+' ';kids(x);nl(1);return;}
    if(g==='STRONG'||g==='B'){var s=inner(x);if(s)cur+='**'+s+'**';return;}
    if(g==='EM'||g==='I'){var e2=inner(x);if(e2)cur+='*'+e2+'*';return;}
    if(g==='DEL'||g==='S'){var d2=inner(x);if(d2)cur+='~~'+d2+'~~';return;}
    if(g==='CODE'){var k=x.textContent;if(k)cur+='`'+k+'`';return;}
    if(g==='A'){if(x.hasAttribute('download')||/^(blob:|sandbox:)/i.test(x.href||''))return;var t=inner(x),h=x.href||'';if(t&&/^https?:/i.test(h))cur+='['+t+']('+h+')';else cur+=t;return;}
    if(g==='LI'){
      nl();var depth=0;for(var p=x.parentElement;p&&p!==root;p=p.parentElement)if(p.tagName==='UL'||p.tagName==='OL')depth++;
      var pre=new Array(Math.max(0,depth-1)*2+1).join(' '),par=x.parentElement;
      if(par&&par.tagName==='OL'){var i=1;for(var s2=x.previousElementSibling;s2;s2=s2.previousElementSibling)i++;cur+=pre+((+par.getAttribute('start')||1)+i-1)+'. ';}
      else cur+=pre+'• ';
      kids(x);nl();return;}
    if(g==='BLOCKQUOTE'){nl(1);var b=inner(x);if(b)cur+=b.split('\n').map(function(l){return '> '+l}).join('\n');nl(1);return;}
    if(g==='P'||g==='UL'||g==='OL'){nl(g==='P'?1:0);kids(x);nl(g==='P'?1:0);return;}
    if(/^(DIV|SECTION|ARTICLE|TR|DL|DT|DD|FIGURE|MESSAGE-CONTENT|MODEL-RESPONSE)$/.test(g)){nl();kids(x);nl();return;}
    kids(x);
  }
  walk(root);flush();
}
function img(i,add){
  var u=i.currentSrc||i.src;
  if(!u||/favicon|avatar|\/profile|gstatic\.com\/(images|lamda)|\.svg($|\?)/i.test(u))return;
  i.loading='eager';
  var w=i.naturalWidth||+i.getAttribute('width'),h=i.naturalHeight||+i.getAttribute('height');
  if((w&&w<100)||(h&&h<60))return;
  add({t:'img',u:u});
}
var FX='pdf|zip|rar|7z|docx?|xlsx?|pptx?|csv|tsv|txt|md|apk|json|html?|css|py|ipynb|js|jsx|ts|java|kt|cpp|xml|svg|mp3|wav|mp4|epub';
var EXT=new RegExp('\\.('+FX+')($|\\?|\\s)','i'),NAME=new RegExp('^[^\\\\/\\n]{1,80}\\.('+FX+')$','i'),TYPE=new RegExp('·\\s*('+FX+')$','i');
var OFF='pre,nav,aside,form,header,[contenteditable="true"],side-navigation-content,bard-sidenav';
function files(root,add){
  function mark(el,t,name){if(el.hasAttribute('data-rf'))return;el.setAttribute('data-rf',++n);add({t:t,u:''+n,n:name.slice(0,60)});}
  root.querySelectorAll('a[href]').forEach(function(a){var h=a.href;if(a.closest(OFF))return;if(a.hasAttribute('download')||/^(blob:|sandbox:)|\/files?\//i.test(h)||EXT.test(h)){a.setAttribute('data-rf',0);add({t:'file',u:h,n:a.download||a.textContent.trim().slice(0,60)});}});
  root.querySelectorAll('button,[role=button]').forEach(function(b){if(b.closest(OFF))return;var s=((b.getAttribute('aria-label')||b.getAttribute('title')||'')+' '+b.textContent).trim();
    if(/download|ডাউনলোড/i.test(s+' '+(b.getAttribute('data-testid')||'')))mark(b,'btn',s||'Download');
    else if(EXT.test(s)||/artifact|preview contents|open (document|file)/i.test(s+' '+b.className))mark(b,'card',s);});
  var w=document.createTreeWalker(root,4),x;
  while((x=w.nextNode())){var v=x.nodeValue.trim();if(v.length>100||!(NAME.test(v)||TYPE.test(v)))continue;
    var c=x.parentElement.closest('a,button,[role=button],[tabindex],[class*="cursor-pointer"]');
    if(c&&c!==root&&root.contains(c)&&!c.closest(OFF)&&!c.querySelector('[data-rf]'))mark(c,'card',NAME.test(v)?v:c.textContent.trim());}
}
all.slice(-30).forEach(function(e){
  var me=e.matches(U)||!!e.querySelector(U)||e.matches('user-query,[data-testid="user-message"]')||!!e.querySelector('[data-testid="user-message"],[data-message-author-role="user"]')||e.getAttribute('data-turn')==='user'||e.getAttribute('data-message-author-role')==='user';
  var bodies=e.matches(BODY)?[e]:[].slice.call(e.querySelectorAll(BODY)).filter(function(x){
    if(x.closest('details,model-thoughts,.thoughts-container,[data-testid*="thinking"]'))return false;
    for(var p=x.parentElement;p&&p!==e;p=p.parentElement)if(p.matches(BODY))return false;return true;});
  var parts=[],seen={};
  function add(o){var k=o.t+(o.u||(o.x||'').slice(0,300)||JSON.stringify(o.rows||'')+(o.n||''));if(o.t==='md'||!seen[k]){seen[k]=1;parts.push(o);}}
  var steps=[];
  if(!me)steps=[].slice.call(e.querySelectorAll(STEP)).filter(function(s){
    if(s.closest('pre'))return false;
    for(var p=s.parentElement;p&&p!==e;p=p.parentElement)if(p.matches(STEP))return false;return true;});
  var main=bodies.length?bodies:(steps.length?[]:[e]);
  main.concat(steps).sort(function(a,b){return a===b?0:(a.compareDocumentPosition(b)&4?-1:1);}).forEach(function(b){
    if(steps.indexOf(b)>=0)stepOf(b,add);else blocks(b,add);});
  e.querySelectorAll('pre').forEach(function(p){var c=p.querySelector('code'),x=(c||p).textContent.replace(/\n+$/,'');if(x.trim()&&!seen['code'+x.slice(0,300)])add({t:'code',x:x.slice(0,60000),lang:''});});
  var boxes=steps.map(function(s){
    if(!s.matches('button'))return s;
    var id=s.getAttribute('aria-controls'),x=(id&&document.getElementById(id))||s.nextElementSibling;
    return x&&!x.matches(BODY)&&!x.querySelector(BODY)?x:s;});
  function hidden(el){return !me&&(!!el.closest('details,model-thoughts,.thoughts-container,[data-testid*="thinking"]')||boxes.some(function(x){return x.contains(el);}));}
  e.querySelectorAll('img').forEach(function(i){if(!hidden(i))img(i,add);});
  e.querySelectorAll('canvas').forEach(function(c){if(c.width>=200&&!hidden(c)){try{add({t:'img',u:c.toDataURL()});}catch(x){}}});
  files(e.closest('[data-testid^="conversation-turn-"],[data-test-render-count]')||e,add);
  if(e.querySelector('iframe,.artifact-block-cell'))add({t:'card',u:'',n:'চার্ট / আর্টিফ্যাক্ট'});
  if(parts.length)out.push({me:me,b:parts});
});
/* no turns recognised: take whatever markdown the page shows */
if(!out.length){
  var root=document.querySelector('main')||document.body,fp=[],got={};
  function add2(o){var k=o.t+(o.u||o.x||'');if(!got[k]){got[k]=1;fp.push(o);}}
  var M='.markdown,[class*="markdown"],[class*="prose"]';
  var bl=[].slice.call(root.querySelectorAll(M)).filter(function(x){if(x.closest('form,[contenteditable="true"]'))return false;for(var p=x.parentElement;p&&p!==root;p=p.parentElement)if(p.matches(M))return false;return true;});
  bl.slice(-20).forEach(function(b){blocks(b,add2);});
  if(!fp.length&&/\/(c|chat|app)\/./.test(location.pathname))blocks(root,add2);
  root.querySelectorAll('img').forEach(function(i){img(i,add2);});
  if(fp.length)out.push({me:false,b:fp});
}
/* files and buttons of the page that no turn above claimed */
var rest=[];files(document.body,function(o){rest.push(o);});
rest=rest.filter(function(o){var el=o.t==='file'?[].slice.call(document.querySelectorAll('a[href]')).filter(function(a){return a.href===o.u})[0]:document.querySelector('[data-rf="'+o.u+'"]');
  return !out.some(function(m){return m.b.some(function(p){return p.t===o.t&&p.u===o.u})})&&!!el;});
if(rest.length)out.push({me:false,b:rest.slice(-12)});
return JSON.stringify(out);
})
