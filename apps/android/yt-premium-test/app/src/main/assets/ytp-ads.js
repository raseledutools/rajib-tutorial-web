(function(){
  // Runs before YouTube's own scripts (document-start). Network-level companion of the ad blocker: the ad data that YouTube
  // puts inside its player / page JSON is emptied before the player ever reads it, so no ad is scheduled at all.
  if (window.__ytpAds) return;
  window.__ytpAds = 1;
  function on() { try { return !window.YTP || !window.YTP.adBlock || window.YTP.adBlock(); } catch (e) { return true; } }
  function clean(o) {
    try {
      if (!o || typeof o !== 'object' || !on()) return o;
      if (o.adPlacements) o.adPlacements = [];
      if (o.playerAds) o.playerAds = [];
      if (o.adSlots) o.adSlots = [];
      if (o.playerResponse && typeof o.playerResponse === 'object') clean(o.playerResponse);
      if (o.responseContext && o.responseContext.adSignalsInfo) { /* keep: the player wants it */ }
    } catch (e) {}
    return o;
  }
  function hasAds(r) { return r && typeof r === 'object' && (r.adPlacements || r.playerAds || r.adSlots || r.playerResponse); }

  try {   // JSON.parse (XHR + inline data)
    var P = JSON.parse;
    JSON.parse = function() { var r = P.apply(this, arguments); return hasAds(r) ? clean(r) : r; };
  } catch (e) {}
  try {   // fetch(...).json()
    var J = Response.prototype.json;
    Response.prototype.json = function() { return J.apply(this, arguments).then(function(r){ return hasAds(r) ? clean(r) : r; }); };
  } catch (e) {}
  try {   // the player response YouTube writes into the first page
    var v;
    Object.defineProperty(window, 'ytInitialPlayerResponse', {
      configurable: true,
      get: function() { return v; },
      set: function(x) { v = clean(x); }
    });
  } catch (e) {}
})();
