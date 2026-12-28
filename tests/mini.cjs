// Leaving a video, the small player, swipes on the video, skipping and the hold for 2x speed, on a small copy of
// YouTube's app with the functions of its player: node tests/mini.cjs
const { chromium } = require('playwright');
const { readFileSync } = require('fs');
const { join } = require('path');
const assert = require('assert');

const DIR = join(__dirname, '../app/src/main/assets/appearance');
const read = name => readFileSync(join(DIR, name), 'utf8');
const LINK = (id, name) => `<ytm-media-item style="display:block;height:260px"><a class="${name}" href="/watch?v=${id}"><div class="video-thumbnail-container-large" style="height:200px;background:teal"><img src="/p.svg" style="width:100%;height:200px"></div>${id}</a></ytm-media-item>`;
const PAGE = `<!doctype html><html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width, initial-scale=1"><style>body{margin:0;background:#0f0f0f;color:#fff}
#player-container-id{position:fixed;z-index:2;top:48px;left:0;right:0}#player{position:relative;height:225px;background:#000}#player[hidden]{display:none}
.html5-video-player{position:absolute;inset:0}.html5-main-video{position:absolute;width:400px;height:225px;left:0;top:0}#overlay{position:absolute;inset:0;z-index:5}
.page-container{position:relative;top:48px}.rich-grid-sticky-header ytm-feed-filter-chip-bar-renderer{position:fixed;z-index:3;top:48px;left:0;right:0;height:48px;background:#a00}
ytm-pivot-bar-renderer{position:fixed;z-index:4;bottom:0;left:0;right:0;height:48px;background:#222}</style></head><body><ytm-app>
<div id="player-container-id"><div id="player" hidden></div><div id="player-control-container"></div></div><div class="page-container"></div><ytm-pivot-bar-renderer><a href="/feed/library" class="you">You</a></ytm-pivot-bar-renderer></ytm-app>
<script>(() => {
const page = document.querySelector('.page-container'), place = document.getElementById('player'), controls = document.getElementById('player-control-container');
window.yt = { calls: [], says: [], made: 0, slow: 0, feeds: 0, blank: 0, quiet: false };
let player = null;
function make() {
    yt.made++;
    player = document.createElement('div');
    player.id = 'movie_player';
    player.className = 'html5-video-player';
    player.innerHTML = '<div class="html5-video-container"><video class="html5-main-video" muted loop></video></div><div class="ytp-chrome">Controls</div>';
    const mine = player, video = mine.querySelector('video'), heard = [], native = mine.addEventListener, own = {
        addEventListener(name, use, ...more) { if (/^on[A-Z]/.test(name)) heard.push([name, use]); else native.call(mine, name, use, ...more); },
        removeEventListener(name, use) { const at = heard.findIndex(one => one[0] === name && one[1] === use); if (at >= 0) heard.splice(at, 1); },
        getPlayerState: () => video.ended ? 0 : video.paused ? 2 : 1, isMuted: () => false, getVolume: () => 100,
        loadVideoByPlayerVars({ id, t }) { mine.video = id; tell('onVideoDataChange', {}); tell('onVolumeChange', { muted: false }); tell('onStateChange', -1); video.src = '/clip.webm?' + id; video.muted = true; video.addEventListener('loadedmetadata', () => { if (t) video.currentTime = t; }, { once: true }); video.play().catch(() => {}); },
        stopVideo() { video.pause(); video.removeAttribute('src'); video.load(); },
        pauseVideo() { video.pause(); }, playVideo() { video.play().catch(() => {}); }, destroy() { video.pause(); mine.remove(); },
        seekBy(by) { if (yt.time != null) yt.time = Math.max(0, yt.time + by); else video.currentTime += by; }, seekTo(to) { if (yt.time != null) yt.time = to; else video.currentTime = to; }, getCurrentTime: () => yt.time ?? video.currentTime, getDuration: () => yt.time != null ? 600 : video.duration,
        getVideoData: () => ({ video_id: mine.video }), getPlaybackRate: () => video.playbackRate, setPlaybackRate(rate) { video.playbackRate = rate; }, getAvailableQualityLevels: () => []
    };
    const tell = (name, what) => heard.slice().forEach(one => one[0] === name && one[1](what));
    // A video takes its time to start: whoever listens by then hears it.
    video.addEventListener('playing', () => setTimeout(() => { tell('onVolumeChange', { muted: false }); tell('onStateChange', own.getPlayerState()); }, 90));
    video.addEventListener('pause', () => tell('onStateChange', 2));
    for (const [name, use] of Object.entries(own)) mine[name] = /^(get|is|add|remove)/.test(name) ? use : function (...given) { yt.calls.push([name, ...given.map(g => g?.id || g)]); return use(...given); };
    mine.addEventListener('player-state-change', () => yt.says.push('state'));
    place.append(mine);
}
// YouTube's dot on the bar and the red line of a video without chapters. While it is skipping, it draws them from its own
// count of ten seconds for every tap, not from the player.
function bar(time) {
    const at = time / player.getDuration() * 100 + '%';
    for (const dot of controls.querySelectorAll('.ytProgressBarPlayheadHost')) dot.style.marginLeft = at;
    for (const line of controls.querySelectorAll('.ytProgressBarLineProgressBarPlayed')) line.style.width = at;
}
// What YouTube does with a finger on the video, from its own code.
let forget = null, hold = null, rate = 1, fast = false, taps = 0, way = 0, target = 0, done = null;
function noHold() { document.body.classList.remove('prevent-highlights'); clearTimeout(hold); if (fast) { fast = false; overlayText('2x', false); player.setPlaybackRate(rate); } }
function overlayText(text, on) { controls.querySelector('.fast').textContent = on ? text : ''; }
function overlay() {
    controls.innerHTML = '<div id="overlay" style="height:225px"><span class="fast"></span><ytw-player-seek-overlay><span class="ytwPlayerSeekOverlayDuration"></span></ytw-player-seek-overlay></div><div class="ytPlayerProgressBarHost"><div class="ytProgressBarLineProgressBarPlayed"></div><div class="ytProgressBarPlayheadHost"></div></div>';
    const over = controls.firstChild, state = { player: -1, muted: true }, on = [];
    // Hidden until the player says that it plays, to listeners that come after YouTube's page has.
    const show = () => { over.style.display = state.player > 0 && !state.muted ? '' : 'none'; };
    const listen = (name, use) => { const mine = what => { use(what); show(); }; player.addEventListener(name, mine); on.push([player, name, mine]); };
    show();
    const late = setTimeout(() => { listen('onStateChange', now => { state.player = now; }); listen('onVolumeChange', ({ muted }) => { state.muted = muted; }); }, 40);
    forget = () => { clearTimeout(late); for (const [from, ...given] of on) from.removeEventListener(...given); };
    let start = null;
    over.addEventListener('touchstart', event => { start = event.touches[0]; document.body.classList.add('prevent-highlights');
        hold = setTimeout(() => { fast = true; player.playVideo(); overlayText('2x', true); rate = player.getPlaybackRate(); player.setPlaybackRate(2); }, 500); });
    over.addEventListener('touchmove', event => { yt.moved = (yt.moved || 0) + 1; if (Math.hypot(event.touches[0].clientX - start.clientX, event.touches[0].clientY - start.clientY) > 10 && !fast) noHold(); });
    over.addEventListener('touchcancel', noHold);
    over.addEventListener('touchend', event => {
        const long = fast; noHold(); if (long) return;
        const side = start.clientX < 200 ? -1 : 1;
        if (++taps === 1 || side !== way) { taps = 1; way = side; target = player.getCurrentTime(); }
        else { target += side * 10; player.seekBy(side * 10, undefined, undefined, 4); over.querySelector('.ytwPlayerSeekOverlayDuration').textContent = (side < 0 ? '− ' : '+ ') + (taps - 1) * 10; bar(target); }
        clearTimeout(done);
        done = setTimeout(() => { if (taps > 1) { player.seekTo(target); bar(target); } taps = 0; }, 600);
    });
}
function render() {
    const { pathname, searchParams } = new URL(location.href);
    if (pathname === '/watch' && yt.blank-- > 0) { page.replaceChildren(); controls.replaceChildren(); place.hidden = true; return; }
    if (pathname === '/watch') {
        page.innerHTML = '<ytm-watch style="display:block;padding-top:225px"><h1>Video ' + searchParams.get('v') + '</h1><a class="next" href="/watch?v=second00002">Next</a><a class="channel" href="/@someone">Channel</a><div style="height:1500px"></div></ytm-watch>';
        place.hidden = false;
        if (!document.getElementById('movie_player')) make();
        if (!controls.firstChild) overlay();
        // It does not ask for what it takes for open, and at times it asks late.
        if (!yt.quiet) setTimeout(() => player.loadVideoByPlayerVars({ id: searchParams.get('v'), t: parseInt(searchParams.get('t')) || 0 }), yt.late || 0);
    } else {
        if (player) player.stopVideo();
        place.hidden = true;
        forget?.();
        controls.replaceChildren();
        yt.feeds++;
        page.innerHTML = '<ytm-search style="display:block;padding-top:60px">' + (pathname === '/' ? '<div class="rich-grid-sticky-header"><ytm-feed-filter-chip-bar-renderer>All Gaming</ytm-feed-filter-chip-bar-renderer></div>' : '') + '${LINK('first000001', 'one')}${LINK('second00002', 'two')}<div style="height:1500px"></div></ytm-search>';
    }
}
const show = () => setTimeout(render, yt.slow);
addEventListener('popstate', show);
addEventListener('click', event => { const link = event.target.closest('a[href]'); if (!link) return; event.preventDefault(); if (yt.stuck) return; history.pushState({}, '', link.getAttribute('href')); show(); });
render();
})();</script></body></html>`;

(async () => {
    const browser = await chromium.launch({ args: ['--autoplay-policy=no-user-gesture-required'] });
    const context = await browser.newContext({ viewport: { width: 400, height: 800 }, hasTouch: true, isMobile: true });
    await context.route('**/*', route => {
        const { pathname } = new URL(route.request().url());
        if (pathname.endsWith('.webm')) return route.fulfill({ contentType: 'video/webm', body: readFileSync(join(__dirname, '../app/src/androidTest/assets/pip-test.webm')) });
        if (pathname.endsWith('.svg')) return route.fulfill({ contentType: 'image/svg+xml', body: '<svg xmlns="http://www.w3.org/2000/svg" width="320" height="180"><rect width="320" height="180" fill="teal"/></svg>' });
        return route.fulfill({ contentType: 'text/html', body: PAGE });
    });
    await context.addInitScript(() => {
        const heard = [];
        window.app = { told: [], asked: [], send: message => heard.forEach(listener => listener(message)) };
        window.browser = { runtime: { sendNativeMessage: async (_, message) => { window.app.asked.push(message); }, connectNative: () => ({ onMessage: { addListener: f => heard.push(f) }, onDisconnect: { addListener() {} }, postMessage: m => window.app.told.push(m), disconnect() {} }) } };
    });
    for (const name of ['player-hook.js', 'lists.js', 'theme.js', 'app-link.js', 'choices.js', 'motion.js', 'mini.js']) await context.addInitScript(read(name));

    const CHOICES = { type: 'choices', hideShorts: false, quality: '', remember: false, speed: 0, dislikes: false, swipe: false, audio: false, mini: true, miniLeft: false, originalTitles: false, skip: 10, hold: true };
    const MINI = '#onlytube-mini';
    async function start(path, more = {}) {
        const page = await context.newPage(), errors = [];
        page.setDefaultTimeout(8000);
        page.on('pageerror', error => errors.push(String(error)));
        await page.goto('https://m.youtube.com' + path);
        await page.addStyleTag({ content: read('dark.css') + read('look.css') + read('motion.css') });
        for (const name of ['settings.js', 'player.js', 'video.js', 'home-refresh.js']) await page.evaluate(read(name));
        const cdp = await context.newCDPSession(page);
        const send = message => page.evaluate(m => window.app.send(m), message);
        const t = {
            page, errors, send, choose: choices => send({ ...CHOICES, ...choices }),
            touch: (type, x, y) => cdp.send('Input.dispatchTouchEvent', { type, touchPoints: type === 'touchEnd' ? [] : [{ x, y }] }),
            back: () => send({ type: 'back', asked: true }),
            path: () => page.evaluate(() => location.pathname),
            video: () => page.evaluate(() => { const v = document.querySelector('.html5-video-player video'); return v && { paused: v.paused, id: v.closest('.html5-video-player').video, mini: !!v.closest('#onlytube-mini'), home: v.closest('.html5-video-player').parentElement.id, count: document.querySelectorAll('.html5-video-player').length }; }),
            plays: () => page.waitForFunction(() => { const v = document.querySelector('#player .html5-video-player video'); return v && !v.paused && v.currentTime > .1; }),
            async drag(from, to, x = 200, step = 15) {
                await t.touch('touchStart', x, from);
                for (let y = from; Math.abs(to - y) >= step;) { y += Math.sign(to - from) * step; await t.touch('touchMove', x, y); await page.waitForTimeout(8); }
            },
            async watch(link = 'one') { await page.click('.page-container a.' + link); await page.waitForFunction(() => location.pathname === '/watch' && document.querySelector('ytm-watch')); await t.plays(); },
            async inCorner() {
                await page.waitForSelector(MINI + ':not([data-moving])');
                const box = await page.locator(MINI).boundingBox();
                assert.deepEqual([Math.round(box.x + box.width), Math.round(box.y + box.height), Math.round(box.width)], [388, 739, 200], 'Not in the corner: ' + JSON.stringify(box));
                const { paused, mini, count } = await t.video();
                assert.deepEqual({ paused, mini, count }, { paused: false, mini: true, count: 1 }, 'The video does not play on in the corner');
            }
        };
        await t.choose(more);
        return t;
    }
    const tests = {
        async 'the back gesture, the corner and its buttons'() {
            const t = await start('/results'), { page } = t;
            await t.watch();
            await page.evaluate(() => { window.moved = 0; const own = Element.prototype.animate; Element.prototype.animate = function (...a) { if (this.id === 'onlytube-mini') window.moved++; return own.apply(this, a); }; });
            // The box for a reply closes first, and the video stays.
            await page.evaluate(() => {
                const box = document.createElement('div');
                box.id = 'dialog-container';
                box.innerHTML = '<dialog-layout><textarea class="YtmCommentReplyDialogRendererInput"></textarea><div class="ytSpecDialogLayoutFooter"><button>Cancel</button><button>Reply</button></div></dialog-layout>';
                box.querySelector('button').onclick = () => box.remove();
                document.body.append(box);
            });
            await t.back();
            await page.waitForFunction(() => !document.getElementById('dialog-container'));
            await page.waitForTimeout(200);
            assert.equal(await page.evaluate(() => location.pathname), '/watch', 'Back left the video with the box for a reply open');
            await t.back();
            assert((await page.evaluate(() => window.app.told)).some(m => m.back === true), 'The app does not hear that the page goes back');
            await page.waitForFunction(() => location.pathname === '/results');
            await t.inCorner();
            assert.equal(await page.evaluate(() => window.moved), 1, 'No movement');
            await page.evaluate(() => document.querySelector('.html5-video-player').dispatchEvent(new Event('player-state-change', { bubbles: true })));
            const time = await page.evaluate(() => document.querySelector('video').currentTime);
            await page.waitForFunction(before => document.querySelector('video').currentTime !== before, time);
            assert.deepEqual(await page.evaluate(() => ['open', 'play', 'close'].map(n => document.getElementById('onlytube-mini-' + n).getAttribute('aria-label'))), ['Open video', 'Pause', 'Close']);
            // Other pages leave it alone.
            await page.click('.you');
            await page.waitForFunction(() => location.pathname === '/feed/library');
            await t.inCorner();
            await page.waitForTimeout(1600);
            await page.click(MINI + '-play');
            await page.waitForFunction(() => document.querySelector('video').paused);
            await page.waitForFunction(() => document.querySelector('#onlytube-mini-play').getAttribute('aria-label') === 'Play');
            await page.click(MINI + '-play');
            await page.waitForFunction(() => !document.querySelector('video').paused);
            await page.evaluate(() => document.querySelector('#onlytube-mini-close').click());
            await page.waitForTimeout(300);
            assert.equal(await page.locator(MINI).count(), 1, 'A page script closed it');
            await page.click(MINI + '-close');
            await page.waitForSelector(MINI, { state: 'detached' });
            const { paused, home, count } = await t.video();
            assert.deepEqual({ paused, home, count }, { paused: true, home: 'player', count: 1 }, 'The video plays although it was closed');
            assert.deepEqual((await page.evaluate(() => window.yt.calls)).at(-1), ['stopVideo']);
            // And the next one opens as usual.
            await t.watch('two');
            assert.deepEqual([(await t.video()).id, await page.locator(MINI).count()], ['second00002', 0]);
            return t;
        },
        async 'a finger throws it out, or opens the video'() {
            const t = await start('/results'), { page } = t;
            const box = () => page.locator(MINI).boundingBox();
            const pull = async (right, down, { step = 12, pause = 10, rest = 0, end = false } = {}) => {
                const at = await box(), x = at.x + at.width / 2, y = at.y + at.height / 2, steps = Math.round(Math.hypot(right, down) / step);
                await t.touch('touchStart', x, y);
                for (let i = 1; i <= steps; i++) { await t.touch('touchMove', x + right * i / steps, y + down * i / steps); await page.waitForTimeout(pause); }
                if (end && !rest) return t.touch('touchEnd');
                await page.waitForTimeout(rest);
                if (end) return t.touch('touchEnd');
                return { x: (await box()).x - at.x, y: (await box()).y - at.y };
            };
            const again = async () => { if (await t.path() !== '/watch') await t.watch(); else await t.plays(); await t.back(); await page.waitForFunction(() => location.pathname === '/results'); await page.waitForSelector(MINI + ':not([data-moving])'); };
            for (const miniLeft of [false, true]) {
                await t.choose({ miniLeft });
                const out = miniLeft ? -1 : 1, name = miniLeft ? ' on the left' : ' on the right';
                await again();
                const { x, y, width } = await box();
                assert.deepEqual([Math.round(miniLeft ? x : 400 - x - width), Math.floor(y)], [12, 626], 'The wrong corner' + name);
                // Not far enough, or the wrong way: it comes back and plays on.
                for (const [right, down] of [[out * 45, 0], [-out * 150, 0], [0, 40], [0, -40]]) {
                    const moved = await pull(right, down, { rest: 150 });
                    if (right === -out * 150) assert(Math.abs(moved.x) < 30, 'It follows the wrong way' + name + ': ' + moved.x);
                    else assert(Math.sign(moved.x) === Math.sign(right) && Math.sign(moved.y) === Math.sign(down) && Math.hypot(moved.x, moved.y) > 20, 'It does not follow the finger' + name + ': ' + JSON.stringify(moved));
                    await t.touch('touchEnd');
                    await page.waitForTimeout(330);
                    const now = await box();
                    assert.deepEqual([now.x, now.y, (await t.video()).paused, await t.path(), await page.evaluate(() => scrollY)], [x, y, false, '/results', 0], 'It did not come back' + name);
                }
                // Out at its side and down, slowly far enough or with a flick.
                for (const [right, down, how] of [[out * 110, 0, { rest: 150 }], [out * 60, 0, { step: 20, pause: 0 }], [0, 90, { rest: 150 }], [0, 50, { step: 17, pause: 0 }]]) {
                    await page.evaluate(() => { window.way = []; const look = () => { const one = document.querySelector('#onlytube-mini'); if (one) { const b = one.getBoundingClientRect(); window.way.push([b.left, b.top, b.right]); requestAnimationFrame(look); } }; look(); });
                    await pull(right, down, { ...how, end: true });
                    await page.waitForSelector(MINI, { state: 'detached', timeout: 1500 });
                    const last = (await page.evaluate(() => window.way)).at(-1), what = JSON.stringify([right, down, last]) + name;
                    assert(right ? (miniLeft ? last[2] < 60 : last[0] > 340) : last[1] > 730, 'It did not leave the screen: ' + what);
                    const { paused, home, count } = await t.video();
                    assert.deepEqual({ paused, home, count, path: await t.path() }, { paused: true, home: 'player', count: 1, path: '/results' }, 'Not closed like the cross does: ' + what);
                    await again();
                }
                // Up, over a button too: only the video opens.
                await page.evaluate(() => { window.yt.calls = []; });
                await pull(0, -90, { rest: 100 });
                await t.touch('touchEnd');
                await page.waitForSelector(MINI, { state: 'detached' });
                assert.equal(await t.path(), '/watch', 'It did not open' + name);
                await t.plays();
                const { paused, home, count, id } = await t.video();
                assert.deepEqual({ paused, home, count, id }, { paused: false, home: 'player', count: 1, id: 'first000001' }, 'The video did not go on' + name);
                assert(!(await page.evaluate(() => window.yt.calls)).some(([name]) => name === 'pauseVideo'), 'It was paused on the way');
                await page.waitForFunction(() => !document.querySelector('.onlytube-cover'));
            }
            // A tap still does what it did, and the other corner is taken at once.
            await again();
            await t.choose({ miniLeft: false });
            await t.inCorner();
            await page.tap(MINI + '-play');
            await page.waitForFunction(() => document.querySelector('video').paused);
            // Without movement.
            await t.send({ type: 'animations', enabled: false });
            await pull(120, 0, { rest: 100 });
            await t.touch('touchEnd');
            await page.waitForSelector(MINI, { state: 'detached', timeout: 300 });
            return t;
        },
        async 'it goes to the left corner too'() {
            const t = await start('/results', { miniLeft: true }), { page } = t;
            await t.watch();
            await t.drag(100, 420);
            const around = await page.evaluate(() => document.querySelector('#player').getBoundingClientRect().toJSON());
            assert(around.left < 13 && around.right < 350, 'The finger does not take it to the left: ' + JSON.stringify(around));
            await page.evaluate(() => { window.way = []; const look = () => { const one = document.querySelector('#onlytube-mini'); if (one) { const b = one.getBoundingClientRect(); window.way.push([b.left, b.right]); } if (window.way.length < 40) requestAnimationFrame(look); }; look(); });
            await t.touch('touchEnd');
            await page.waitForFunction(() => location.pathname === '/results');
            await page.waitForSelector(MINI + ':not([data-moving])');
            const way = await page.evaluate(() => window.way);
            assert(way.every(([left]) => left > -2 && left < 14), 'It leaves the left side on its way: ' + JSON.stringify(way.slice(0, 5)));
            assert.deepEqual(await page.locator(MINI).boundingBox().then(b => [b.x, b.width].map(Math.round)), [12, 200]);
            return t;
        },
        async 'the same video goes on, with its buttons'() {
            const t = await start('/results'), { page } = t;
            await t.watch();
            await page.waitForFunction(() => document.querySelector('#overlay').style.display === '');
            await page.evaluate(() => { window.stops = []; for (const type of ['pause', 'emptied', 'seeking', 'waiting']) document.querySelector('video').addEventListener(type, event => { if (!event.target.loop || type !== 'seeking') window.stops.push(type); }); });
            for (const [how, set] of Object.entries({ usual: {}, late: { late: 1500 }, quiet: { late: 0, quiet: true }, blank: { quiet: false, blank: 1 } })) {
                await page.evaluate(more => { Object.assign(window.yt, more, { blank: 0, calls: [] }); }, set);
                if (how === 'usual') { await t.drag(100, 420); await t.touch('touchEnd'); } else await t.back();
                await page.waitForFunction(() => location.pathname === '/results');
                await t.inCorner();
                await page.evaluate(blank => { window.yt.blank = blank; }, set.blank || 0);
                await page.click(MINI + '-open', { position: { x: 90, y: 40 } });
                await page.waitForSelector(MINI, { state: 'detached' });
                assert.equal(await t.path(), '/watch', how);
                await page.waitForFunction(() => document.querySelector('#overlay')?.style.display === '', null, { timeout: 2000 }).catch(() => assert.fail('The buttons of the player are gone: ' + how));
                if (how === 'late') await page.waitForTimeout(1300);
                const { paused, home, count, id } = await t.video();
                assert.deepEqual({ paused, home, count, id, stops: await page.evaluate(() => window.stops) }, { paused: false, home: 'player', count: 1, id: 'first000001', stops: [] }, 'The video did not simply go on: ' + how);
                await page.waitForFunction(() => !document.querySelector('.onlytube-cover'));
                assert.deepEqual(await page.evaluate(() => ['.page-container', '#player-container-id'].map(name => getComputedStyle(document.querySelector(name)).opacity)), ['1', '1']);
            }
            // Its events reach the page again.
            await page.evaluate(() => { window.reached = 0; document.addEventListener('player-state-change', () => window.reached++); document.querySelector('.html5-video-player').dispatchEvent(new Event('player-state-change', { bubbles: true })); });
            assert.equal(await page.evaluate(() => window.reached), 1);
            // And the next video loads as usual.
            await page.evaluate(() => { window.yt.quiet = false; });
            await page.click('.next');
            await page.waitForFunction(() => document.querySelector('.html5-video-player').video === 'second00002');
            await t.plays();
            // Left again before the page has come: back to the corner.
            await t.back();
            await t.inCorner();
            await page.evaluate(() => { window.yt.blank = 9; });
            await page.click(MINI + '-open', { position: { x: 90, y: 40 } });
            await page.waitForFunction(() => location.pathname === '/watch');
            await page.waitForTimeout(500);
            await page.evaluate(() => history.back());
            await page.waitForFunction(() => location.pathname === '/results');
            await page.waitForTimeout(700);
            await t.inCorner();
            return t;
        },
        async 'new videos on Home'() {
            const t = await start('/'), { page } = t;
            await t.watch();
            await t.back();
            await page.waitForFunction(() => location.pathname === '/');
            await t.inCorner();
            let feeds = await page.evaluate(() => window.yt.feeds);
            // A finger on the small video means that video, and not Home behind it.
            await t.drag(650, 780, 290);
            assert.equal(await page.locator('#onlytube-pull').count(), 0, 'The small video pulls Home down');
            await t.touch('touchEnd');
            await page.waitForTimeout(300);
            assert.equal(await page.evaluate(() => window.yt.feeds), feeds, 'A swipe on the small video brings new videos');
            // It went away with that. Home is pulled down with it there.
            await page.waitForSelector(MINI, { state: 'detached' });
            await t.watch();
            await t.back();
            await page.waitForFunction(() => location.pathname === '/');
            await t.inCorner();
            feeds = await page.evaluate(() => window.yt.feeds);
            await t.drag(200, 420);
            await t.touch('touchEnd');
            await page.waitForFunction(before => window.yt.feeds === before + 1, feeds);
            await page.waitForSelector('#onlytube-pull', { state: 'detached' });
            await t.inCorner();
            assert.equal(await t.path(), '/');
            assert(!(await page.evaluate(() => window.app.asked)).includes('refresh-home'), 'The page loads again, which ends the video');
            await page.click(MINI + '-close');
            await page.waitForSelector(MINI, { state: 'detached' });
            return t;
        },
        async 'the topics of Home stay in their place'() {
            const t = await start('/'), { page } = t;
            await t.watch();
            await page.evaluate(() => {
                window.seen = [];
                (function look() {
                    const topics = document.querySelector('ytm-feed-filter-chip-bar-renderer'), cover = document.querySelector('.onlytube-cover');
                    if (topics) window.seen.push({ top: Math.round(topics.getBoundingClientRect().top), covered: cover ? Number(getComputedStyle(cover).opacity) : null, opacity: Number(getComputedStyle(topics).opacity) });
                    requestAnimationFrame(look);
                })();
            });
            for (const how of ['swipe', 'back']) {
                await page.evaluate(() => { window.seen = []; window.yt.slow = 0; });
                if (how === 'swipe') { await t.drag(100, 420); await t.touch('touchEnd'); } else await t.back();
                await page.waitForFunction(() => location.pathname === '/');
                await t.inCorner();
                const came = await page.evaluate(() => window.seen);
                assert(came.length > 5, 'Home was not seen');
                assert.deepEqual([...new Set(came.map(({ top }) => top))], [48], 'The topics were in another place: ' + how);
                assert.equal(came.at(-1).opacity, 1);
                // YouTube takes its time for the page of the video: Home is still there, below the cover.
                await page.evaluate(() => { window.seen = []; window.yt.slow = 900; });
                await page.click(MINI + '-open', { position: { x: 90, y: 40 } });
                await page.waitForSelector(MINI, { state: 'detached' });
                const left = (await page.evaluate(() => window.seen)).filter(({ covered }) => covered === 1);
                assert(left.length > 5, 'The cover was not seen');
                assert.deepEqual(left.filter(({ opacity }) => opacity > .1), [], 'The topics are above the page that opens: ' + how);
                await t.plays();
                await page.waitForFunction(() => !document.querySelector('.onlytube-cover'));
            }
            return t;
        },
        async 'back to the page of the video'() {
            const t = await start('/results'), { page } = t;
            await t.watch();
            await t.back();
            await t.inCorner();
            await page.click(MINI + '-open', { position: { x: 90, y: 40 } });
            await page.waitForFunction(() => location.pathname === '/watch' && new URLSearchParams(location.search).get('v') === 'first000001');
            await page.waitForSelector(MINI, { state: 'detached' });
            await t.plays();
            assert.deepEqual([(await t.video()).home, (await t.video()).count], ['player', 1]);
            await page.waitForFunction(() => !document.querySelector('.onlytube-cover'));
            // Another video from the list takes the place of the small one.
            await t.back();
            await t.inCorner();
            await t.watch('two');
            assert.deepEqual([(await t.video()).id, await page.locator(MINI).count()], ['second00002', 0]);
            return t;
        },
        async 'links and pages that do not come'() {
            const t = await start('/results'), { page } = t;
            await t.watch();
            // From one video to the next, no small player. Back goes to the list, not to the video before.
            await page.click('.next');
            await page.waitForFunction(() => new URLSearchParams(location.search).get('v') === 'second00002' && document.querySelector('h1').textContent === 'Video second00002');
            await t.plays();
            assert.equal(await page.locator(MINI).count(), 0);
            await t.back();
            await page.waitForFunction(() => location.pathname === '/results');
            await t.inCorner();
            assert.equal((await t.video()).id, 'second00002');
            await page.click(MINI + '-close');
            await page.waitForSelector(MINI, { state: 'detached' });
            await t.watch();
            await page.click('.channel');
            await page.waitForFunction(() => location.pathname === '/@someone');
            await t.inCorner();
            // The page of the video does not open: it stays small.
            await page.evaluate(() => { window.yt.stuck = true; });
            await page.click(MINI + '-open', { position: { x: 90, y: 40 } });
            await page.waitForTimeout(6600);
            await t.inCorner();
            return t;
        },
        async 'a swipe for brightness or volume does not move the video'() {
            const t = await start('/results', { swipe: true }), { page } = t;
            await t.watch();
            const swiped = async x => {
                await page.evaluate(() => { window.app.told.length = 0; });
                await t.drag(60, 210, x);
                const moved = await page.evaluate(() => !!document.querySelector('#player-container-id').style.transform);
                await t.touch('touchMove', x, 60);
                await page.waitForTimeout(150);
                await t.touch('touchEnd');
                await page.waitForFunction(() => !document.querySelector('#player-container-id').style.transform);
                return [moved, (await page.evaluate(() => window.app.told)).some(m => m.swipe === true)];
            };
            // Without fullscreen a finger moves the video anywhere, upright and on its side, and changes nothing else.
            for (const x of [20, 60, 200, 340, 380]) assert.deepEqual(await swiped(x), [true, false], 'Upright at ' + x);
            await page.setViewportSize({ width: 800, height: 360 });
            await page.waitForTimeout(300);
            for (const x of [40, 160, 350]) assert.deepEqual(await swiped(x), [true, false], 'On its side at ' + x);
            // In both kinds of fullscreen the sides are for brightness and volume.
            await page.evaluate(() => document.body.setAttribute('faux-fullscreen', 'true'));
            for (const x of [60, 350]) assert.deepEqual(await swiped(x), [false, true], 'YouTube\'s fullscreen at ' + x);
            await page.evaluate(() => { window.app.told.length = 0; document.body.setAttribute('faux-fullscreen', 'false'); });
            await page.waitForFunction(() => window.app.told.some(m => m.swipesOver));
            await page.evaluate(() => { window.app.told.length = 0; document.querySelector('h1').onclick = () => document.querySelector('#player-container-id').requestFullscreen(); });
            await page.setViewportSize({ width: 400, height: 800 });
            await page.waitForTimeout(400);
            await page.click('h1');
            await page.waitForFunction(() => document.fullscreenElement);
            assert.deepEqual(await swiped(60), [false, true], 'Fullscreen');
            // At the edges and in the middle YouTube gets the finger as it is.
            await page.evaluate(() => { window.held = []; addEventListener('touchmove', event => held.push(event.defaultPrevented)); });
            for (const [x, wanted] of [[20, false], [60, true], [200, false], [380, false]]) {
                await page.evaluate(() => { held.length = 0; });
                await swiped(x);
                assert.equal(await page.evaluate(() => held.includes(true)), wanted, 'Fullscreen at ' + x);
            }
            // Off, nothing is for brightness.
            await t.choose({ swipe: false });
            assert.deepEqual((await swiped(60))[1], false, 'Off');
            await t.choose({ swipe: true });
            await swiped(60);
            await page.evaluate(() => { window.app.told.length = 0; return document.exitFullscreen(); });
            await page.waitForFunction(() => window.app.told.some(m => m.swipesOver));
            return t;
        },
        async 'a swipe down'() {
            const t = await start('/results'), { page } = t;
            await t.watch();
            const moved = () => page.evaluate(() => document.querySelector('#player-container-id').style.transform);
            await t.drag(100, 250);
            assert.match(await moved(), /translate.*scale/, 'The video does not follow the finger');
            await t.touch('touchMove', 200, 130);
            await page.waitForTimeout(200);
            await t.touch('touchEnd');
            await page.waitForFunction(() => !document.querySelector('#player-container-id').style.transform);
            assert.deepEqual([await t.path(), await page.locator(MINI).count()], ['/watch', 0], 'It left although the finger went back');
            await t.drag(200, 80);
            await t.touch('touchEnd');
            await t.touch('touchStart', 100, 150);
            for (let x = 100; x < 300; x += 15) await t.touch('touchMove', x, 155);
            assert.equal(await moved(), '', 'Moved by another swipe');
            await t.touch('touchEnd');
            await t.drag(500, 700);
            await t.touch('touchEnd');
            assert.equal(await t.path(), '/watch', 'A swipe on the page closed the video');
            await page.evaluate(() => scrollTo(0, 0));
            await t.drag(100, 420);
            await t.touch('touchEnd');
            await page.waitForFunction(() => location.pathname === '/results');
            await t.inCorner();
            assert.equal(await moved(), '');
            assert.equal(await page.evaluate(() => document.querySelector('.page-container').style.opacity), '');
            assert.equal(await page.evaluate(() => document.querySelector('.fast')?.textContent || ''), '', 'The swipe played it twice as fast');
            // The first page of the app.
            const direct = await start('/watch?v=first000001');
            await direct.plays();
            await direct.drag(100, 420);
            await direct.touch('touchEnd');
            await direct.page.waitForFunction(() => location.pathname === '/');
            await direct.inCorner();
            assert.deepEqual(direct.errors, []);
            return t;
        },
        async 'without the small player, and without movement'() {
            const t = await start('/results', { mini: false }), { page } = t;
            await page.evaluate(() => { window.boxes = 0; new MutationObserver(records => { for (const r of records) for (const n of r.addedNodes) if (n.id === 'onlytube-mini') window.boxes++; }).observe(document.body, { childList: true }); });
            for (const how of ['back', 'swipe', 'browser']) {
                const before = await page.evaluate(() => window.boxes);
                await t.watch();
                if (how === 'back') await t.back(); else if (how === 'browser') await page.evaluate(() => history.back()); else { await t.drag(100, 420); await t.touch('touchEnd'); }
                await page.waitForFunction(() => location.pathname === '/results');
                await page.waitForFunction(n => window.boxes === n + 1, before);
                assert.equal(await page.locator('#onlytube-mini-close').count(), 0);
                await page.waitForSelector(MINI, { state: 'detached' });
                assert.deepEqual([(await t.video()).paused, (await t.video()).home], [true, 'player'], how);
            }
            // YouTube takes its player apart meanwhile.
            await t.watch();
            await t.back();
            await page.waitForSelector(MINI, { state: 'attached' });
            await page.evaluate(() => document.querySelector('.html5-video-player')?.destroy());
            await page.waitForSelector(MINI, { state: 'detached' });
            assert.equal(await page.locator('.html5-video-player').count(), 0);
            await t.watch();
            await t.send({ type: 'animations', enabled: false });
            const before = await page.evaluate(() => window.boxes);
            await t.back();
            await page.waitForFunction(() => location.pathname === '/results');
            await page.waitForTimeout(400);
            assert.equal(await page.evaluate(() => window.boxes), before, 'Movement although it is off');
            await t.choose({ mini: true });
            await t.watch();
            await t.back();
            await t.inCorner();
            await t.choose({ mini: false });
            await page.waitForSelector(MINI, { state: 'detached' });
            assert.equal((await t.video()).paused, true, 'Turning it off left the video on');
            return t;
        },
        async 'another player that YouTube makes'() {
            const t = await start('/results'), { page } = t;
            // As YouTube's player script does it: one player for each place, known by a number on it.
            await page.evaluate(() => {
                const known = {}; let number = 0;
                window.yt.ended = [];
                window.yt.player = { Application: { create(place) {
                    const key = typeof place === 'string' ? place : place.closure_uid_1 ??= ++number;
                    known[key]?.();
                    const made = document.getElementById('movie_player') || Object.assign(document.createElement('div'), { id: 'movie_player', className: 'html5-video-player' });
                    if (!made.isConnected) place.append(made);
                    known[key] = () => { window.yt.ended.push(made.querySelector('video') ? 'video' : 'empty'); made.remove(); };
                } } };
            });
            await t.watch();
            await page.evaluate(() => { const place = document.getElementById('player'); place.closure_uid_2 = 77; window.yt.player.Application.create(place); });
            await t.back();
            await t.inCorner();
            await page.evaluate(() => { document.getElementById('movie_player').destroy(); window.yt.player.Application.create(document.getElementById('player')); });
            assert.deepEqual(await page.evaluate(() => [window.yt.ended, document.getElementById('player').closure_uid_2, !!document.querySelector('#onlytube-mini video'), document.querySelector('video').paused]), [[], 77, true, false], 'YouTube ended the small player');
            // Its own ones still end each other, during and after.
            await page.evaluate(() => window.yt.player.Application.create(document.getElementById('player')));
            assert.deepEqual(await page.evaluate(() => window.yt.ended), ['empty']);
            await page.click(MINI + '-close');
            await page.waitForSelector(MINI, { state: 'detached' });
            await page.evaluate(() => window.yt.player.Application.create(document.getElementById('player')));
            assert.deepEqual(await page.evaluate(() => [window.yt.ended, document.querySelectorAll('.html5-video-player').length]), [['empty', 'empty'], 1]);
            return t;
        },
        async 'skipping and the hold for 2x speed'() {
            const t = await start('/results'), { page } = t;
            await t.watch();
            const said = () => page.evaluate(() => document.querySelector('.ytwPlayerSeekOverlayDuration').textContent);
            const calls = () => page.evaluate(() => window.yt.calls.filter(([name]) => name.startsWith('seek')));
            const drawn = () => page.evaluate(() => [document.querySelector('.ytProgressBarPlayheadHost').style.marginLeft, document.querySelector('.ytProgressBarLineProgressBarPlayed').style.width].map(at => Math.round(parseFloat(at) * 6)));
            for (const [skip, words, to] of [[10, '+ 20', 320], [30, '+ 60', 360], [5, '+ 10', 310]]) {
                await t.choose({ skip });
                await page.waitForFunction(s => document.documentElement.getAttribute('data-onlytube-skip') === String(s), skip);
                await page.evaluate(() => { window.yt.time = 300; window.yt.calls = []; });
                for (let i = 0; i < 3; i++) { await t.touch('touchStart', 350, 150); await t.touch('touchEnd'); await page.waitForTimeout(80); }
                assert.equal(await said(), words);
                assert.deepEqual(await drawn(), [to, to], 'The dot and the line while skipping ' + skip);
                await page.waitForTimeout(750);
                assert.deepEqual(await drawn(), [to, to], 'The dot and the line after skipping ' + skip);
                assert.deepEqual((await calls()).map(([name, by]) => [name, by]), [['seekBy', skip], ['seekBy', skip], ['seekTo', to]], 'Skipping ' + skip);
            }
            await page.evaluate(() => { window.yt.time = 12; window.yt.calls = []; });
            await t.choose({ skip: 30 });
            await page.waitForFunction(() => document.documentElement.getAttribute('data-onlytube-skip') === '30');
            for (let i = 0; i < 2; i++) { await t.touch('touchStart', 50, 150); await t.touch('touchEnd'); await page.waitForTimeout(80); }
            assert.equal(await said(), '− 30');
            await page.waitForTimeout(750);
            assert.deepEqual((await calls()).at(-1), ['seekTo', 0], 'Before the start');

            // Some time after the last tap, the bar is YouTube's alone again.
            await page.waitForTimeout(1600);
            await page.evaluate(() => { document.querySelector('.ytProgressBarPlayheadHost').style.marginLeft = '1%'; });
            await page.waitForTimeout(100);
            assert.equal(await page.evaluate(() => document.querySelector('.ytProgressBarPlayheadHost').style.marginLeft), '1%', 'Nothing watches the bar while nothing is skipped');

            const rate = () => page.evaluate(() => [document.querySelector('video').playbackRate, document.querySelector('.fast').textContent]);
            for (const hold of [true, false, true]) {
                await t.choose({ hold });
                await t.touch('touchStart', 200, 150);
                await page.waitForTimeout(900);
                assert.deepEqual(await rate(), hold ? [2, '2x'] : [1, ''], 'Holding, with the switch ' + (hold ? 'on' : 'off'));
                await t.touch('touchEnd');
                await page.waitForTimeout(100);
                assert.deepEqual(await rate(), [1, '']);
                await page.waitForTimeout(650);
            }
            return t;
        }
    };
    const only = process.argv[2];
    const results = await Promise.all(Object.entries(tests).filter(([name]) => !only || name.includes(only)).map(async ([name, run]) => {
        try { const { errors } = await run(); assert.deepEqual(errors, []); return null; } catch (error) { return `${name}: ${error.stack}`; }
    }));
    await browser.close();
    const failed = results.filter(Boolean);
    if (failed.length) { console.error('FAIL:', failed.join('\n\n')); process.exit(1); }
    console.log('PASS: ' + Object.keys(tests).join('; ') + '.');
})().catch(error => { console.error('FAIL:', error); process.exit(1); });
