/* Bestie 2.0 — DM-only Instagram shell.
   Injected by MainActivity on every page. Safe to run repeatedly.
   Job: open in DMs, keep the dark Konvo-style shell, and make a reel opened
   from a chat a dead end: watch it once, no swiping to any other reel. */
(function () {
  'use strict';
  if (window.__bestie && window.__bestie.installed) {
    window.__bestie.apply();
    return;
  }
  var B = { installed: true, version: '2.0.0' };
  window.__bestie = B;

  var INBOX = '/direct/inbox/';
  var styleEl = null;
  var timer = null;
  var overlay = null;
  var lastLockAt = 0;
  var lastKeep = null;
  var lastKeepAt = 0;
  var hidden = (typeof WeakSet !== 'undefined') ? new WeakSet() : null;

  function p() { return location.pathname || '/'; }

  function isReelRoute(path) {
    return /^\/reels?\/[^\/]+\/?$/.test(path || p());
  }

  function isReelsFeed(path) {
    var q = path || p();
    if (q === '' || q === '/') return true;
    if (/^\/explore/.test(q)) return true;
    if (/^\/reels\/?$/.test(q)) return true;
    return false;
  }

  function markHidden(el) {
    if (!el || el.nodeType !== 1) return;
    el.style.setProperty('display', 'none', 'important');
    if (hidden) hidden.add(el);
  }

  /* ---------------- dark shell + chrome we do not want ---------------- */

  var CSS = [
    'html,body{background:#000 !important;}',
    ':root,html{color-scheme:dark;',
    '--ig-primary-background:#000000;',
    '--ig-secondary-background:#121212;',
    '--ig-elevated-background:#1c1c1c;',
    '--ig-primary-text:#f5f5f5;',
    '--ig-secondary-text:#a8a8a8;',
    '--ig-separator:#262626;',
    '--ig-banner-background:#1c1c1c;',
    '--ig-highlight-background:#262626;',
    '--ig-tertiary-background:#1c1c1c;',
    '--ig-link:#4a9eff;}',
    '[aria-label="Next"],[aria-label="Previous"]{display:none !important;}',
    'a[href="/explore/"],a[href="/reels/"]{display:none !important;}'
  ].join('');

  function applyCss() {
    if (!document.documentElement) return;
    if (!styleEl || !styleEl.parentNode) {
      styleEl = document.createElement('style');
      styleEl.id = 'bestie-style';
      (document.head || document.documentElement).appendChild(styleEl);
    }
    if (styleEl.textContent !== CSS) styleEl.textContent = CSS;
    try { document.documentElement.style.colorScheme = 'dark'; } catch (e) {}
  }

  /* Instagram's own bottom bar / side rail: hide the container that holds an
     explore or reels link, without touching the DM header. */
  function hideChrome() {
    var links = document.querySelectorAll('a[href="/explore/"],a[href="/reels/"],a[href^="/explore/"]');
    for (var i = 0; i < links.length; i++) {
      var a = links[i];
      if (hidden && hidden.has(a)) continue;
      markHidden(a);
      /* Only the item itself: never the whole bar, Instagram's other tabs stay. */
      var item = a.closest ? a.closest('li,[role="listitem"]') : null;
      if (item && item !== document.body && !(hidden && hidden.has(item))) markHidden(item);
    }
  }

  /* Instagram's own bottom nav and the "Use the app" banner sit on top of our bar.
     Hide both: the nav by position (only bars pinned to the bottom), the banner by
     its text, walking up to the fixed container that holds it. */
  function nearBottom(el, tol) {
    try {
      var r = el.getBoundingClientRect();
      return r.height > 0 && r.bottom >= ((window.innerHeight || 640) - tol);
    } catch (e) { return false; }
  }

  /* The app draws its own bottom bar in native views, so Instagram's own bar has to
     go: hiding it is what leaves exactly one footer on every screen. */
  function tabLinks(nav) {
    var links = nav.querySelectorAll('a[href]');
    var n = 0;
    for (var j = 0; j < links.length; j++) {
      var h = links[j].getAttribute('href') || '';
      if (h === '/' || h.indexOf('/direct') === 0 || h.indexOf('/explore') === 0 ||
          h.indexOf('/reels') === 0 || h.indexOf('/notifications') === 0 ||
          h.indexOf('/accounts/activity') === 0 || /^\/[A-Za-z0-9._]+\/?$/.test(h)) n++;
    }
    return n;
  }

  /* A bottom bar is a short, wide strip of icons. Anything bigger than that is page
     content that happens to be marked as navigation, and hiding it would blank the
     app, so the size and content checks matter more than the tag. */
  function looksLikeBar(n) {
    var r;
    try { r = n.getBoundingClientRect(); } catch (e) { return false; }
    if (!r || r.height <= 0 || r.height > 140) return false;
    if (r.width < (window.innerWidth || 360) * 0.6) return false;
    if (n.querySelector('main, article, [role="main"]')) return false;
    var txt = (n.textContent || '').replace(/\s+/g, '');
    if (txt.length > 160) return false;
    return true;
  }

  function hideIgNav() {
    var navs = document.querySelectorAll('nav, [role="navigation"]');
    for (var i = 0; i < navs.length; i++) {
      var n = navs[i];
      if (hidden && hidden.has(n)) continue;
      if (!looksLikeBar(n)) continue;
      var pos = '';
      try { pos = getComputedStyle(n).position; } catch (e) {}
      if (nearBottom(n, 60) || pos === 'fixed') markHidden(n);
    }
    /* Some builds use a plain fixed strip instead of a nav element. */
    if (!document.elementsFromPoint) return;
    var stack = [];
    try { stack = document.elementsFromPoint((window.innerWidth || 360) / 2, (window.innerHeight || 640) - 6) || []; } catch (e) { return; }
    for (var s = 0; s < stack.length && s < 6; s++) {
      var el = stack[s];
      if (hidden && hidden.has(el)) continue;
      var cs;
      try { cs = getComputedStyle(el); } catch (e2) { continue; }
      if (cs.position !== 'fixed' && cs.position !== 'sticky') continue;
      if (!looksLikeBar(el)) continue;
      if (el.querySelectorAll('a').length >= 2) markHidden(el);
      break;
    }
  }

  var lastBannerAt = 0;

  /* The install banner is a short strip. Only a short strip gets hidden: walking up
     without a size check could reach the app shell and blank the page. */
  function shortStrip(el) {
    var r;
    try { r = el.getBoundingClientRect(); } catch (e) { return false; }
    if (!r || r.height <= 0 || r.height > 160) return false;
    if (r.width < (window.innerWidth || 360) * 0.5) return false;
    return true;
  }

  function hideAppBanner() {
    var now = Date.now();
    if (now - lastBannerAt < 1200) return;
    lastBannerAt = now;
    var node = null;
    try {
      var res = document.evaluate(
        "//*[normalize-space(text())='Use the app' or normalize-space(text())='Open in app']",
        document, null, 9, null);
      node = res && res.singleNodeValue;
    } catch (e) { node = null; }
    if (!node) {
      var cands = document.querySelectorAll('a,button,span,div');
      for (var i = 0; i < cands.length; i++) {
        var el = cands[i];
        if (el.children.length) continue;
        var t = (el.textContent || '').replace(/\s+/g, ' ').trim().toLowerCase();
        if (t === 'use the app' || t === 'open in app') { node = el; break; }
      }
    }
    if (!node) return;
    var box = node;
    for (var k = 0; k < 7 && box && box.parentElement && box !== document.body; k++) {
      var cs;
      try { cs = getComputedStyle(box); } catch (e3) { break; }
      if ((cs.position === 'fixed' || cs.position === 'sticky') && shortStrip(box)) {
        markHidden(box);
        return;
      }
      box = box.parentElement;
    }
    var up = node.parentElement;
    if (up && up !== document.body && shortStrip(up) && (up.textContent || '').length < 80) markHidden(up);
  }

  /* ---------------- reel dead end ---------------- */

  function mostVisibleVideo() {
    var now = Date.now();
    if (lastKeepAt && now - lastKeepAt < 400 && lastKeep && lastKeep.isConnected) return lastKeep;
    var vids = document.querySelectorAll('video');
    var best = null, bestArea = 0;
    var vw = window.innerWidth || 360, vh = window.innerHeight || 640;
    for (var i = 0; i < vids.length; i++) {
      var r = vids[i].getBoundingClientRect();
      var w = Math.max(0, Math.min(r.right, vw) - Math.max(r.left, 0));
      var h = Math.max(0, Math.min(r.bottom, vh) - Math.max(r.top, 0));
      if (w * h > bestArea) { bestArea = w * h; best = vids[i]; }
    }
    lastKeep = best;
    lastKeepAt = now;
    return best;
  }

  /* A reel viewer: the reel permalink route, or any video big enough to be a player
     (this is how a reel opened from a DM shows up — a modal over /direct/). */
  function inViewer() {
    if (isReelRoute()) return true;
    var vids = document.querySelectorAll('video');
    if (!vids.length) return false;
    var area = (window.innerWidth || 360) * (window.innerHeight || 640);
    for (var i = 0; i < vids.length; i++) {
      var r = vids[i].getBoundingClientRect();
      if (r.width * r.height > area * 0.3) return true;
    }
    return false;
  }

  function scrollers() {
    var out = [];
    var nodes = document.querySelectorAll('div,section,main,[role="dialog"]');
    for (var i = 0; i < nodes.length; i++) {
      var el = nodes[i], cs;
      try { cs = getComputedStyle(el); } catch (e) { continue; }
      if ((cs.overflowY === 'auto' || cs.overflowY === 'scroll') && el.scrollHeight > el.clientHeight + 10) {
        out.push(el);
      } else if (cs.scrollSnapType && cs.scrollSnapType !== 'none') {
        out.push(el);
      }
    }
    return out;
  }

  function lockReel() {
    var now = Date.now();
    if (now - lastLockAt < 600) return;
    lastLockAt = now;

    var keep = mostVisibleVideo();
    var sc = scrollers();
    var vh = window.innerHeight || 640;
    for (var i = 0; i < sc.length; i++) {
      /* Only the scroller that holds the playing reel gets frozen. Comment sheets and
         other small panels keep scrolling, so reading comments still works. */
      if (keep && !sc[i].contains(keep)) continue;
      if (sc[i].clientHeight < vh * 0.5) continue;
      sc[i].style.setProperty('overflow', 'hidden', 'important');
      sc[i].style.setProperty('scroll-snap-type', 'none', 'important');
      sc[i].style.setProperty('touch-action', 'none', 'important');
    }

    var vids = document.querySelectorAll('video');
    for (var v = 0; v < vids.length; v++) {
      var vid = vids[v];
      if (vid === keep) {
        vid.loop = false;
        vid.removeAttribute('loop');
        if (!vid.__bestieEnd) {
          vid.__bestieEnd = 1;
          vid.addEventListener('ended', showEndCard);
        }
        continue;
      }
      var node = vid;
      while (node.parentElement && !node.parentElement.contains(keep) && node.parentElement !== document.body) {
        node = node.parentElement;
      }
      markHidden(node);
      try { vid.pause(); } catch (e) {}
    }

    /* anything that offers "more reels" next to the player */
    var more = document.querySelectorAll('a[href="/reels/"],a[href^="/explore/"]');
    for (var m = 0; m < more.length; m++) markHidden(more[m]);
  }

  function showEndCard() {
    if (overlay || !inViewer()) return;
    overlay = document.createElement('div');
    overlay.setAttribute('role', 'dialog');
    overlay.style.cssText =
      'position:fixed;left:50%;top:50%;transform:translate(-50%,-50%);z-index:2147483647;' +
      'background:rgba(18,18,18,0.97);color:#fff;padding:22px 24px;border-radius:18px;text-align:center;' +
      'font:15px -apple-system,sans-serif;max-width:82%;box-shadow:0 8px 32px rgba(0,0,0,0.6);';
    var t = document.createElement('div');
    t.textContent = 'That is the end of this reel.';
    t.style.marginBottom = '16px';
    var b = document.createElement('div');
    b.textContent = 'Back to chat';
    b.style.cssText = 'background:#7C3AED;color:#fff;border-radius:12px;padding:11px 22px;' +
      'font-size:15px;display:inline-block;';
    b.addEventListener('click', backToChat);
    overlay.appendChild(t);
    overlay.appendChild(b);
    document.body.appendChild(overlay);
  }

  function hideEndCard() {
    if (overlay && overlay.parentNode) overlay.parentNode.removeChild(overlay);
    overlay = null;
  }

  function backToChat() {
    hideEndCard();
    if (history.length > 1) history.back();
    else location.href = INBOX;
  }

  /* Freeze vertical swipes in the viewer, but let comment sheets scroll. */
  function nearestScroller(el) {
    while (el && el !== document.body && el.nodeType === 1) {
      var cs;
      try { cs = getComputedStyle(el); } catch (e) { return null; }
      if ((cs.overflowY === 'auto' || cs.overflowY === 'scroll') && el.scrollHeight > el.clientHeight + 10) return el;
      el = el.parentElement;
    }
    return null;
  }

  function blockMove(e) {
    if (!inViewer()) return;
    var t = e.target;
    if (t && t.closest && t.closest('textarea,input,[contenteditable="true"]')) return;
    var keep = mostVisibleVideo();
    var sc = nearestScroller(t);
    if (sc && (!keep || !sc.contains(keep))) return;
    if (e.cancelable) e.preventDefault();
  }

  document.addEventListener('touchmove', blockMove, { capture: true, passive: false });
  document.addEventListener('wheel', blockMove, { capture: true, passive: false });
  document.addEventListener('keydown', function (e) {
    if (!inViewer()) return;
    if (e.key === 'ArrowDown' || e.key === 'ArrowUp' || e.key === 'PageDown' || e.key === 'PageUp') {
      var t = e.target;
      if (t && t.closest && t.closest('textarea,input,[contenteditable="true"]')) return;
      e.preventDefault();
    }
  }, true);

  /* ---------------- bottom bar navigation ---------------- */

  /* The logged-in handle. The cookie is the surest source, but Instagram's web app
     does not always set it, so the page itself is read as a fallback: the profile
     link carries the handle in its href. */
  function ownUser() {
    var m = (document.cookie || '').match(/(?:^|;\s*)ds_user=([^;]+)/);
    if (m) return decodeURIComponent(m[1]);
    var a = document.querySelector('a[aria-label="Profile"], a[aria-label*="Profile"]');
    if (a) {
      var mm = (a.getAttribute('href') || '').match(/^\/([A-Za-z0-9._]+)\/?$/);
      if (mm) return mm[1];
    }
    var links = document.querySelectorAll('a[href]');
    for (var i = 0; i < links.length; i++) {
      var hh = links[i].getAttribute('href') || '';
      var m2 = hh.match(/^\/([A-Za-z0-9._]+)\/?$/);
      if (m2 && links[i].querySelector('img')) return m2[1];
    }
    return null;
  }

  function clickHref(re) {
    var as = document.querySelectorAll('a[href]');
    for (var i = 0; i < as.length; i++) {
      var h = as[i].getAttribute('href') || '';
      if (re.test(h)) {
        try { as[i].click(); return true; } catch (e) {}
      }
    }
    return false;
  }

  B.nav = function (which) {
    try {
      if (which === 'chat') {
        if (p().indexOf('/direct') === 0) return true;
        location.href = INBOX;
        return true;
      }
      if (which === 'activity') {
        if (clickHref(/^\/notifications\/?$|^\/accounts\/activity/)) return true;
        location.href = '/notifications/';
        return true;
      }
      if (which === 'profile') {
        var u = ownUser();
        if (u) {
          var esc = u.replace(/[.*+?^${}()|[\]\\]/g, '\\$&');
          if (clickHref(new RegExp('^/' + esc + '/?$'))) return true;
          location.href = '/' + u + '/';
          return true;
        }
        /* No handle found yet: use Instagram's own profile link if it is there. */
        var pl = document.querySelector('a[aria-label="Profile"], a[aria-label*="Profile"]');
        if (pl) { try { pl.click(); return true; } catch (e2) {} }
      }
    } catch (e) {}
    return false;
  };

  /* ---------------- apply loop ---------------- */

  /* Instagram can put '/' in the address bar for a moment while it moves between
     tabs (profile, activity). Bouncing straight away killed those navigations, so
     wait for the route to settle and only then go back to the inbox. */
  var bounceTimer = null;
  var lastBounceAt = 0;
  var lastPath = '';

  /* Where leaving the feed should land. From inside DMs (the inbox has no bar of its
     own, because Instagram does not draw one there) going back to the inbox would be a
     dead end, so it lands on the activity page, which does have the bar. */
  B.bounceTarget = function () {
    return (lastPath && lastPath.indexOf('/direct') === 0) ? '/notifications/' : INBOX;
  };

  function maybeBounceFromFeed() {
    if (!isReelsFeed(p())) return false;
    if (Date.now() - lastBounceAt < 2000) return true;
    if (!bounceTimer) {
      bounceTimer = setTimeout(function () {
        bounceTimer = null;
        if (!isReelsFeed(p())) return;   /* Instagram routed somewhere real */
        lastBounceAt = Date.now();
        location.replace(B.bounceTarget());
      }, 400);
    }
    return true;
  }

  function apply() {
    if (!document.documentElement) return;
    var here = p();
    if (here !== lastPath && !isReelsFeed(here)) lastPath = here;
    applyCss();

    if (maybeBounceFromFeed()) return;

    hideChrome();
    hideIgNav();
    hideAppBanner();
    if (inViewer()) lockReel();
    else hideEndCard();
  }

  function schedule() {
    if (document.hidden) return;
    if (timer) clearTimeout(timer);
    timer = setTimeout(function () { timer = null; apply(); }, 120);
  }

  function start() {
    apply();
    try {
      var mo = new MutationObserver(function (muts) {
        if (document.hidden) return;
        for (var i = 0; i < muts.length; i++) {
          if (muts[i].addedNodes.length) { schedule(); return; }
        }
      });
      mo.observe(document.documentElement, { childList: true, subtree: true });
    } catch (e) {}

    ['pushState', 'replaceState'].forEach(function (name) {
      var orig = history[name];
      history[name] = function () {
        var r = orig.apply(this, arguments);
        setTimeout(schedule, 0);
        return r;
      };
    });
    window.addEventListener('popstate', schedule);
    window.addEventListener('resize', schedule);
    document.addEventListener('visibilitychange', function () {
      if (!document.hidden) schedule();
    });
  }

  B.apply = schedule;
  B.whoami = ownUser;

  if (document.documentElement) start();
  else document.addEventListener('DOMContentLoaded', start);
})();
