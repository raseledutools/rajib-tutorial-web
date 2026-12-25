(function(){
  var RX=/(you['’]?ve|you have|you['’]?re) (reached|hit|used|out of)[^.]{0,50}(limit|quota|messages|usage)|usage limit|message limit|daily limit|free (plan )?limit|limit (will )?(reset|renew)|resets? (at|in|on|tomorrow)|out of (free )?(messages|usage)|upgrade to (claude )?(pro|max|plus|go)[^.]{0,80}(continue|more|higher)|come back (later|tomorrow)|too many requests/i;
  var MSG='[data-message-author-role],.font-claude-response,[data-testid="user-message"],user-query,model-response,.markdown,[data-is-streaming]';
  var els=document.querySelectorAll('[role=dialog],[role=alert],[role=status],[aria-live],[data-testid*="limit" i],[class*="limit" i],[class*="banner" i],[class*="toast" i],form,fieldset');
  for(var i=0;i<els.length;i++){
    var e=els[i],t=(e.innerText||'');
    if(t.length<8||t.length>700)continue;
    if(e.querySelector(MSG)||e.closest(MSG))continue;
    if(RX.test(t))return 'y';
  }
  return 'n';
})()
