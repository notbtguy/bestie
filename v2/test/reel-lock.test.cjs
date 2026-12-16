const { JSDOM, VirtualConsole } = require('jsdom');
const fs = require('fs');
const src = fs.readFileSync('/tmp/app/assets/bestie.js', 'utf8');

const BIG = { width: 390, height: 844, top: 0, left: 0, right: 390, bottom: 844, x: 0, y: 0 };
const ZERO = { width: 0, height: 0, top: 0, left: 0, right: 0, bottom: 0, x: 0, y: 0 };

function setup(url, { bigVideo = true } = {}) {
  const html = `<!doctype html><html><body>
    <div id="shellwrap" role="navigation">
    <div id="thread" style="overflow-y:auto"><div>message</div></div>
    <div id="viewer" role="dialog">
      <div id="scroller" style="overflow-y:auto">
        <video id="v1"></video>
        <div id="wrap2"><video id="v2"></video></div>
        <div id="wrap3"><video id="v3"></video></div>
      </div>
      <div id="comments" style="overflow-y:auto"><div>c</div></div>
    </div>
    <nav id="ignav" style="display:none"><a href="/">home</a><a href="/notifications/">act</a><a href="/direct/inbox/">dm</a><a href="/me/">me</a></nav>
    <div id="appbanner" style="position:fixed"><span>Use the app</span></div>
    </div>
  </body></html>`;
  const navs = [];
  const vc = new VirtualConsole();
  vc.on('jsdomError', (e) => navs.push(String((e && e.message) || e)));
  vc.on('error', (e) => navs.push(String(e)));
  const dom = new JSDOM(html, { url, runScripts: 'outside-only', pretendToBeVisual: true, virtualConsole: vc });
  const w = dom.window;
  w.__navs = navs;
  Object.defineProperty(w, 'innerWidth', { value: 390, configurable: true });
  Object.defineProperty(w, 'innerHeight', { value: 844, configurable: true });
  const BOTTOM = { width: 390, height: 64, top: 780, left: 0, right: 390, bottom: 844, x: 0, y: 0 };
  w.Element.prototype.getBoundingClientRect = function () {
    if (this.id === 'v1') return bigVideo ? BIG : ZERO;
    if (this.id === 'ignav' || this.id === 'appbanner') return BOTTOM;
    if (this.id === 'shellwrap') return { width: 390, height: 844, top: 0, left: 0, right: 390, bottom: 844, x: 0, y: 0 };
    return ZERO;
  };
  const scrollable = ['scroller', 'thread', 'comments'];
  Object.defineProperty(w.HTMLElement.prototype, 'scrollHeight', {
    configurable: true, get() { return scrollable.includes(this.id) ? 2000 : 0; }
  });
  Object.defineProperty(w.HTMLElement.prototype, 'clientHeight', {
    configurable: true, get() { return scrollable.includes(this.id) ? 600 : 0; }
  });
  w.HTMLMediaElement.prototype.play = function () {};
  w.HTMLMediaElement.prototype.pause = function () {};
  return w;
}

const sleep = (ms) => new Promise((r) => setTimeout(r, ms));
let pass = 0, fail = 0;
function check(name, cond, extra) {
  if (cond) { pass++; console.log('PASS  ' + name); }
  else { fail++; console.log('FAIL  ' + name + (extra ? '  -> ' + extra : '')); }
}

(async () => {
  // 1. reel opened from a DM: big video in a modal over /direct/
  {
    const w = setup('https://www.instagram.com/direct/t/123456/');
    w.eval(src);
    await sleep(500);
    const d = w.document;
    const scroller = d.getElementById('scroller');
    check('modal reel: scroll container frozen', scroller.style.overflow === 'hidden', 'overflow=' + scroller.style.overflow);
    check('modal reel: touch-action none', scroller.style.touchAction === 'none', 'touchAction=' + scroller.style.touchAction);
    check('modal reel: next reel 1 hidden', d.getElementById('v2').closest('[style*="display: none"]') !== null);
    check('modal reel: next reel 2 hidden', d.getElementById('v3').closest('[style*="display: none"]') !== null);
    check('modal reel: playing video kept visible', d.getElementById('v1').style.display !== 'none');
    check('modal reel: loop disabled', d.getElementById('v1').loop === false);

    const swipe = new w.Event('touchmove', { cancelable: true, bubbles: true });
    scroller.dispatchEvent(swipe);
    check('modal reel: swipe blocked', swipe.defaultPrevented === true);

    const nav = d.getElementById('ignav');
    check('instagram own nav hidden (the app draws its own)', nav.style.display === 'none', 'display=' + nav.style.display);
    check('full-page navigation wrapper is never hidden', d.getElementById('shellwrap').style.display !== 'none', 'display=' + d.getElementById('shellwrap').style.display);
    check('use-the-app banner hidden', d.getElementById('appbanner').style.display === 'none', 'display=' + d.getElementById('appbanner').style.display);

    const comments = d.getElementById('comments');
    const cScroll = new w.Event('touchmove', { cancelable: true, bubbles: true });
    comments.dispatchEvent(cScroll);
    check('modal reel: comment sheet still scrolls', cScroll.defaultPrevented === false);
  }

  // 2. plain DM thread with no video: nothing locked
  {
    const w = setup('https://www.instagram.com/direct/t/123456/', { bigVideo: false });
    w.eval(src);
    await sleep(400);
    const d = w.document;
    const scroller = d.getElementById('scroller');
    check('dm thread: no lock without a reel', scroller.style.overflow !== 'hidden', 'overflow=' + scroller.style.overflow);
    check('dm thread: videos untouched', d.getElementById('v2').closest('[style*="display: none"]') === null);
    const swipe = new w.Event('touchmove', { cancelable: true, bubbles: true });
    d.getElementById('thread').dispatchEvent(swipe);
    check('dm thread: scrolling allowed', swipe.defaultPrevented === false);
  }

  // 3. reel permalink route with no big video yet: still locked
  {
    const w = setup('https://www.instagram.com/reel/Cxyz123/', { bigVideo: false });
    w.eval(src);
    await sleep(400);
    const d = w.document;
    check('reel route: scroll container frozen', d.getElementById('scroller').style.overflow === 'hidden');
    const swipe = new w.Event('touchmove', { cancelable: true, bubbles: true });
    d.getElementById('scroller').dispatchEvent(swipe);
    check('reel route: swipe blocked', swipe.defaultPrevented === true);
  }

  // 4. end card appears when the reel finishes
  {
    const w = setup('https://www.instagram.com/reel/Cxyz123/');
    w.eval(src);
    await sleep(400);
    const d = w.document;
    d.getElementById('v1').dispatchEvent(new w.Event('ended'));
    await sleep(50);
    const card = [...d.querySelectorAll('div')].find((el) => (el.textContent || '').includes('end of this reel'));
    check('end card shown after reel ends', !!card);
    check('end card offers back to chat', !!card && card.textContent.includes('Back to chat'));
  }

  // 5a. on the DM inbox Instagram's nav must be hidden too, so only one bar shows
  {
    const w = setup('https://www.instagram.com/direct/inbox/');
    w.eval(src);
    await sleep(500);
    const nav = w.document.getElementById('ignav');
    check('ig nav hidden on the inbox as well', nav.style.display === 'none', 'display=' + nav.style.display);
  }
  {
    const w = setup('https://www.instagram.com/direct/t/1/');
    w.eval(src);
    await sleep(400);
    const w2 = w;
    const clicked = [];
    w.document.querySelectorAll('a[href]').forEach((a) => {
      a.addEventListener('click', (e) => { e.preventDefault(); clicked.push(a.getAttribute('href')); });
    });
    const ok = w2.__bestie.nav('activity');
    await sleep(50);
    check('activity tab clicks Instagram own activity link', ok === true && clicked.indexOf('/notifications/') >= 0, JSON.stringify(clicked));
  }
  {
    const w = setup('https://www.instagram.com/direct/t/1/');
    w.eval(src);
    await sleep(300);
    w.history.pushState({}, '', '/');
    await sleep(200);
    check('leaving the feed from DMs lands on activity', w.__bestie.bounceTarget() === '/notifications/', w.__bestie.bounceTarget());
  }
  {
    const w = setup('https://www.instagram.com/notifications/');
    w.eval(src);
    await sleep(300);
    w.history.pushState({}, '', '/');
    await sleep(200);
    check('leaving the feed elsewhere lands on the inbox', w.__bestie.bounceTarget() === '/direct/inbox/', w.__bestie.bounceTarget());
  }

  // 5b. profile tab must reach the logged-in account's own profile
  {
    const w = setup('https://www.instagram.com/direct/inbox/');
    w.eval(src);
    await sleep(400);
    const d = w.document;
    const a = d.createElement('a');
    a.setAttribute('href', '/pratibha_sangle_/');
    a.setAttribute('aria-label', 'Profile');
    d.body.appendChild(a);
    const clicked = [];
    a.addEventListener('click', (e) => { e.preventDefault(); clicked.push(a.getAttribute('href')); });
    const who = w.__bestie.whoami();
    check('handle read from the profile link when no cookie', who === 'pratibha_sangle_', String(who));
    const ok = w.__bestie.nav('profile');
    await sleep(50);
    check('profile tab clicks the logged-in profile link', ok === true && clicked[0] === '/pratibha_sangle_/', JSON.stringify(clicked));
  }

  // 5. routing: profile and activity must not be bounced, the home feed must be
  {
    const w = setup('https://www.instagram.com/notifications/');
    w.eval(src);
    await sleep(800);
    check('notifications route: no bounce', w.__navs.length === 0, JSON.stringify(w.__navs));
  }
  {
    const w = setup('https://www.instagram.com/thatbtmedico/');
    w.eval(src);
    await sleep(800);
    check('profile route: no bounce', w.__navs.length === 0, JSON.stringify(w.__navs));
  }
  {
    const w = setup('https://www.instagram.com/');
    w.eval(src);
    await sleep(1000);
    check('home feed: bounced to the inbox', w.__navs.length > 0, JSON.stringify(w.__navs));
  }

  console.log(`\n${pass} passed, ${fail} failed`);
  process.exit(fail ? 1 : 0);
})();
