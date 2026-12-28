// What OnlyTube adds to YouTube's pages, on small copies of those pages: node tests/page-scripts.cjs
const { chromium } = require('playwright');
const { readFileSync } = require('fs');
const { join } = require('path');
const assert = require('assert');

const DIR = join(__dirname, '../app/src/main/assets/appearance');
const read = name => readFileSync(join(DIR, name), 'utf8');
const PAGE = body => `<!doctype html><html lang="pt-PT"><head><meta name="viewport" content="width=device-width, initial-scale=1"><link rel="stylesheet" href="https://m.youtube.com/s/app.css"></head>
<body><ytm-app><ytm-mobile-topbar-renderer><a class="mobile-topbar-header-endpoint" href="#logo">YouTube</a>
</ytm-mobile-topbar-renderer>${body}<ytm-pivot-bar-renderer>
<ytm-pivot-bar-item-renderer><div class="pivot-bar-item-tab" id="home">Home</div></ytm-pivot-bar-item-renderer>
<ytm-pivot-bar-item-renderer><div class="pivot-bar-item-tab" id="me">You</div></ytm-pivot-bar-item-renderer></ytm-pivot-bar-renderer></ytm-app></body></html>`;
const CSS = `.badge{color:white;background-color:#ff0033;margin:0}.half{background:rgba(255,0,0,.5)}.panel{background:#0f0f0f}
.light-button{color:#0f0f0f;background:#f1f1f1}@media (min-width:1px){.wide{color:#f03}}:root{--t1a:#0f0f0f;--t2b:#0f0f0f}.named{background-color:var(--t1a)}.both{background:var(--t2b)}.words{color:var(--t2b)}.long{color:#ff00334d}
.ytSpecButtonShapeNextHost,.ytSpecButtonShapeNextButtonTextContent{background:green;color:#0a0}
:root{--t3c:#0f0f0f;--t3c:#f1f1f1}.ytSwitchShapeTrack{background-color:var(--t3c)}.words2{background:var(--t3c)}`;
const BODY = `<div class="badge">Live</div><div class="panel">Panel</div><button class="light-button">Subscribe</button>
<div class="named">A</div><div class="both">B</div><div class="wide">Wide</div><div class="words2">Twice</div><video></video><div style="height:3000px"></div>`;
const ROW = (name, value, more = '') => `<yt-list-item-view-model class="ytListItemViewModelHost" aria-label="${name}"><div class="ytListItemViewModelLayoutWrapper ytListItemViewModelContainer">
<div class="ytListItemViewModelMainContainer"><div class="ytListItemViewModelImageContainer ytListItemViewModelLeading"><svg id="old-${name}"></svg></div>
<button class="ytListItemViewModelButtonOrAnchor ytListItemViewModelTextWrapper"><span class="ytListItemViewModelTitle">${name}</span></button>
${value ? `<span class="ytListItemViewModelSelectionText ytListItemViewModelTrailingSelectionText">${value}</span><div class="ytListItemViewModelChevronIcon"></div>` : ''}${more}</div></div></yt-list-item-view-model>`;
const SWITCH = '<div class="ytSwitchShapeTrack ytSwitchShapeTrackActive"></div><div class="ytSwitchShapeKnob ytSwitchShapeKnobActive"></div>';
const SHEET = `<button class="close-button" onclick="this.parentNode.remove()">Close</button><player-settings-menu role="menu">
<div>${ROW('Quality', 'Auto')}</div>${ROW('Captions', 'Off')}<switch-list-item-view-model>${ROW('Loop', '', SWITCH)}</switch-list-item-view-model>${ROW('Copy', '')}</player-settings-menu>`;
const YOU = `<yt-page-header-view-model class="ytPageHeaderViewModelHost"><div class="ytPageHeaderViewModelBackground" style="background:green">Tint</div>
<button id="channel" style="background-color:green">View channel</button>
<button id="shaped" class="ytSpecButtonShapeNextHost"><yt-light-shape class="contribYtLightShapeHost">Glow</yt-light-shape><div class="ytSpecButtonShapeNextButtonTextContent"><span>View channel</span></div></button></yt-page-header-view-model>`;
const WATCH = `<div id="outer" style="transform:translateY(40px);overflow:hidden;height:200px"><div id="player" style="opacity:.9"><video muted loop style="position:absolute;top:10px;width:320px;height:180px"></video></div></div><p id="title">Title</p>`;
const CARD = '<ytm-search><ytm-video-with-context-renderer><ytm-media-item><a id="card" href="/watch?v=abc" class="media-item-thumbnail-container"><div class="video-thumbnail-container-large"><img style="width:100%;height:200px" src="/picture.svg"></div></a></ytm-media-item></ytm-video-with-context-renderer></ytm-search>';
const LIST = `<div id="player-container-id" style="position:fixed;top:48px;left:0;right:0"></div><div style="height:300px"></div><div class="page-container">${CARD}</div>`;
const SETTINGS = '<ytm-settings><ytm-setting-category-collection-renderer><p>Account</p></ytm-setting-category-collection-renderer></ytm-settings>';

// A page with the functions of YouTube's own player.
const REAL = `<ytm-watch><div id="movie_player" class="html5-video-player" style="position:relative;width:400px;height:225px;background:#000"><div class="html5-video-container">
<video muted loop src="/clip.webm" style="position:absolute;width:400px;height:225px"></video></div><button id="pause" style="position:absolute;z-index:20;top:80px;left:180px">Pause</button></div>
<like-button-view-model><button id="like" aria-label="like this video along with 111,095 other people" style="width:48px;height:48px">L</button></like-button-view-model><dislike-button-view-model><button style="width:48px;height:48px">D</button></dislike-button-view-model></ytm-watch>
<div id="list" style="position:absolute;z-index:30;top:300px;height:80px;width:400px;overflow-y:auto"><div style="height:900px">More</div></div>
<script>(() => { const player = document.getElementById('movie_player'), video = document.querySelector('video');
window.yt = { levels: ['hd1080', 'hd720', 'large', 'tiny', 'auto'], id: new URLSearchParams(location.search).get('v') || location.pathname.split('/')[2], live: false, set: [], level: 'auto' };
Object.assign(player, { getAvailableQualityLevels: () => yt.levels, getPreferredQuality: () => yt.level, setPlaybackQualityRange: (a, b) => { yt.level = a; yt.set.push(a + ' ' + b); }, getVideoData: () => ({ video_id: yt.id, isLive: yt.live }),
getPlaybackRate: () => video.playbackRate, setPlaybackRate: rate => { video.playbackRate = rate; } }); })();</script>`;
const SHORTS = `<a href="/shorts/x" id="link">x</a><ytm-pivot-bar-item-renderer><div class="pivot-shorts">Shorts</div></ytm-pivot-bar-item-renderer><ytm-reel-shelf-renderer>Shelf</ytm-reel-shelf-renderer>
<grid-shelf-view-model id="grid"><ytm-shorts-lockup-view-model>S</ytm-shorts-lockup-view-model></grid-shelf-view-model><grid-shelf-view-model id="other">Videos</grid-shelf-view-model>
<ytm-rich-section-renderer><ytm-shorts-lockup-view-model>S</ytm-shorts-lockup-view-model></ytm-rich-section-renderer><yt-tab-shape tab-title="Shorts">Shorts</yt-tab-shape><yt-tab-shape tab-title="Videos">Videos</yt-tab-shape>
<ytm-video-with-context-renderer id="short"><a href="/shorts/y">y</a></ytm-video-with-context-renderer><ytm-video-with-context-renderer id="long"><a href="/watch?v=y">y</a></ytm-video-with-context-renderer>`;
// A comment, which is one button that opens its menu, and YouTube's menu, which is a step in the history.
const COMMENTS = `<style>.YtmCommentRendererContent{display:block;box-sizing:border-box;width:380px;height:160px;text-align:left}.YtmCommentRendererText{height:80px}.YtmCommentRendererDetails{display:flex}
.YtmCommentRendererIcons{width:24px;height:24px;margin-right:36px}.YtmCommentRendererMenu{width:24px;height:24px}c3-icon{display:block;width:16px;height:16px}bottom-sheet-container{position:fixed;inset:0;z-index:9}
.dialog-container{position:fixed;inset:0;display:flex;align-items:center;justify-content:center;z-index:4;margin:0 40px}.dialog{position:relative;display:flex;flex-direction:column;max-height:100%;box-sizing:border-box;margin:0 auto;border:none;min-width:250px;max-width:356px;padding:0;border-radius:24px}
.ytSpecDialogLayoutContainer{padding-bottom:24px}.ytSpecDialogLayoutTopPadding{padding-top:24px}.ytSpecDialogLayoutContentInner{padding:0 24px}.ytSpecDialogLayoutFooterContainer{padding:16px 24px 0}.ytSpecDialogLayoutButton{display:flex;padding:8px 0 0 8px}.ytSpecDialogLayoutFooter{display:flex;margin:-8px 0 0 -8px}.dialog-flex-button{flex:1}.YtmCommentReplyDialogRendererInput{width:100%;border:1px solid;padding:8px;margin:10px 0}
dialog button{position:relative}.contribYtLightShapeStaticRimLight{position:absolute;inset:-1px;border:1px solid red}</style>
<ytm-comment-renderer><button class="YtmCommentRendererContent"><p class="YtmCommentRendererText">Words</p><div class="YtmCommentRendererDetails" aria-hidden="true">
<div class="YtmCommentRendererIcons" id="up"><c3-icon></c3-icon></div><div class="YtmCommentRendererIcons" id="down"><c3-icon></c3-icon></div><div class="YtmCommentRendererIcons" id="answer"><c3-icon></c3-icon></div>
<div class="YtmCommentRendererMenu" id="dots"></div></div></button></ytm-comment-renderer><bottom-sheet-container hidden></bottom-sheet-container>
<script>(() => { const sheet = document.querySelector('bottom-sheet-container'), row = (tag, name) => '<' + tag + '><ytm-menu-item><button class="menu-item-button">' + name + '</button></ytm-menu-item></' + tag + '>';
window.comment = { done: [], opened: 0, seen: 0, copies: 0, rows: [['ytm-menu-navigation-item-renderer', 'Reply'], ['ytm-toggle-menu-service-item-renderer', 'Like'], ['ytm-toggle-menu-service-item-renderer', 'Dislike'], ['ytm-menu-service-item-renderer', 'Report']] };
new MutationObserver(() => { comment.copies += document.querySelectorAll('.onlytube-ghost-menu').length; }).observe(document.body, { childList: true });
const close = () => { sheet.hidden = true; sheet.replaceChildren(); };
/* As YouTube does it: Reply closes the menu, and so does the menu around it. The second waits for the first, if it can see it. */
let step = Promise.resolve();
const back = () => { step = new Promise(done => { const on = () => { removeEventListener('popstate', on); removeEventListener('hashchange', on); done(); }; addEventListener('popstate', on); addEventListener('hashchange', on); }); history.back(); };
const leave = async () => { await step; if (location.hash === '#bottom-sheet') { back(); await step; if (location.hash !== '#bottom-sheet') close(); } };
const answer = async () => { await step; const made = document.createElement('div'); made.id = made.className = 'dialog-container';
    made.innerHTML = '<dialog class="dialog modern-dialog-layout modern-dialog rounded-container" open><dialog-layout class="ytSpecDialogLayoutHost ytSpecDialogLayoutResponsive"><div class="ytSpecDialogLayoutContainer ytSpecDialogLayoutTopPadding"><div class="ytSpecDialogLayoutContent"><div class="ytSpecDialogLayoutContentInner"><textarea class="YtmCommentReplyDialogRendererInput" placeholder="Add a reply..."></textarea></div></div><div class="ytSpecDialogLayoutFooterContainer ytSpecDialogLayoutFooter"><div class="dialog-flex-button"><ytm-button-renderer class="ytSpecDialogLayoutButton ytSpecDialogLayoutDialogButtonsInlineStretched"><button class="ytSpecButtonShapeNextHost ytSpecButtonShapeNextOutline ytSpecButtonShapeNextMono ytSpecButtonShapeNextSizeM">Cancel<div class="contribYtLightShapeStaticRimLight contribYtLightShapeStaticRimLightOutline"></div></button></ytm-button-renderer></div><div class="dialog-flex-button"><ytm-button-renderer class="ytSpecDialogLayoutButton ytSpecDialogLayoutDialogButtonsInlineStretched"><button class="ytSpecButtonShapeNextHost ytSpecButtonShapeNextFilled ytSpecButtonShapeNextCallToAction ytSpecButtonShapeNextSizeM">Reply<div class="contribYtLightShapeStaticRimLight contribYtLightShapeStaticRimLightSolid"></div></button></ytm-button-renderer></div></div></div></dialog-layout></dialog>';
    document.body.append(made); for (const button of made.querySelectorAll('button')) button.onclick = () => made.remove(); };
addEventListener('hashchange', () => { if (location.hash !== '#bottom-sheet') close(); });
document.querySelector('.YtmCommentRendererContent').addEventListener('click', () => {
    comment.opened++; sheet.hidden = false; location.hash = 'bottom-sheet';
    sheet.innerHTML = '<ytw-scrim></ytw-scrim><div class="ytSpecBottomSheetLayoutContainer"><div class="bottom-sheet-comment-menu-item">' + comment.rows.map(([tag, name]) => row(tag, name)).join('') + '</div></div>';
    sheet.querySelector('.ytSpecBottomSheetLayoutContainer').onclick = leave;
    for (const button of sheet.querySelectorAll('button')) button.onclick = () => { comment.done.push(button.textContent); if (button.textContent === 'Reply') { leave(); answer(); } };
    requestAnimationFrame(function look() { if (!sheet.hidden) { if (getComputedStyle(sheet).opacity !== '0') comment.seen++; requestAnimationFrame(look); } });
}); })();</script>`;
const asked = [];

(async () => {
    const browser = await chromium.launch();
    const context = await browser.newContext({ viewport: { width: 400, height: 800 }, hasTouch: true, isMobile: true });
    await context.route('**/*', route => {
        const url = new URL(route.request().url());
        if (url.host === 'returnyoutubedislikeapi.com') {
            asked.push(route.request());
            if (url.searchParams.get('videoId') === 'broken-0000') return route.fulfill({ status: 500, body: 'no' });
            return route.fulfill({ headers: { 'Access-Control-Allow-Origin': '*' }, contentType: 'application/json', body: '{"likes":5,"dislikes":12345}' });
        }
        if (url.pathname.endsWith('.webm')) return route.fulfill({ contentType: 'video/webm', body: readFileSync(join(__dirname, '../app/src/androidTest/assets/pip-test.webm')) });
        if (url.pathname.endsWith('.svg')) return route.fulfill({ contentType: 'image/svg+xml', body: '<svg xmlns="http://www.w3.org/2000/svg" width="320" height="180"><rect width="320" height="180" fill="teal"/></svg>' });
        if (url.pathname.endsWith('.css')) return route.fulfill({ contentType: 'text/css', body: CSS });
        return route.fulfill({ contentType: 'text/html', body: PAGE({ '/select_site': SETTINGS, '/feed/library': YOU, '/watch': url.searchParams.has('real') ? REAL : WATCH, '/results': LIST, '/live/abcdefghij4': REAL, '/shorts/abcdefghij5': REAL, '/channel': SHORTS, '/comments': COMMENTS }[url.pathname] || BODY) });
    });
    // The app's side of the connection.
    await context.addInitScript(() => {
        const heard = [];
        window.app = {
            asked: [], told: [], connections: 0,
            send: message => heard.forEach(listener => listener(message))
        };
        window.browser = { runtime: {
            sendNativeMessage: (_, message) => { window.app.asked.push(message); return Promise.resolve(); },
            connectNative: () => {
                window.app.connections++;
                return { onMessage: { addListener: f => heard.push(f) }, onDisconnect: { addListener() {} },
                    postMessage: m => window.app.told.push(m), disconnect() {} };
            }
        } };
    });
    await context.addInitScript(read('player-hook.js'));
    await context.addInitScript(read('theme.js'));
    await context.addInitScript(read('app-link.js'));
    await context.addInitScript(read('choices.js'));
    await context.addInitScript(read('motion.js'));
    await context.addInitScript(read('mini.js'));
    const page = await context.newPage();
    page.setDefaultTimeout(10000);
    const errors = [];
    page.on('pageerror', error => errors.push(String(error)));
    const open = async path => {
        await page.goto('https://m.youtube.com' + path);
        await page.addStyleTag({ content: read('dark.css') + read('look.css') + read('motion.css') });
        for (const name of ['settings.js', 'player.js', 'video.js', 'zoom.js', 'comments.js', 'home-refresh.js']) await page.evaluate(read(name));
    };
    const send = message => page.evaluate(m => window.app.send(m), message);
    const style = (selector, name, part) => page.evaluate(([s, n, p]) => getComputedStyle(document.querySelector(s), p)[n], [selector, name, part]);
    const shows = async (selector, name, value, part) => {
        for (let i = 0; i < 40 && await style(selector, name, part) !== value; i++) await page.waitForTimeout(50);
        assert.equal(await style(selector, name, part), value, `${selector} ${name}`);
    };

    // Language, and the colors as YouTube has them.
    await open('/');
    assert((await page.evaluate(() => window.app.told)).some(m => m.language === 'pt-PT'), 'The app was not told the language');
    // The app's blue until the app says something else.
    await shows('.badge', 'backgroundColor', 'rgb(0, 175, 240)');
    await send({ type: 'theme', black: false, accent: '' });
    await shows('.badge', 'backgroundColor', 'rgb(255, 0, 51)');
    await page.waitForTimeout(100);
    await open('/');
    await shows('.badge', 'backgroundColor', 'rgb(255, 0, 51)');
    assert.equal(await page.evaluate(() => !!document.querySelector('#onlytube-theme-rules, #onlytube-buttons')), false, 'Changed a page without a theme');

    // Black and accent, also right away on the next page.
    await send({ type: 'theme', black: true, accent: '#00AFF0' });
    for (const again of [false, true]) {
        if (again) { await page.waitForTimeout(500); await open('/'); }
        await shows('.badge', 'backgroundColor', 'rgb(0, 175, 240)');
        await shows('.badge', 'color', 'rgb(255, 255, 255)');
        await shows('.wide', 'color', 'rgb(0, 175, 240)');
        await shows('.panel', 'backgroundColor', 'rgb(0, 0, 0)');
        await shows('.named', 'backgroundColor', 'rgb(0, 0, 0)');
        await shows('.both', 'backgroundColor', 'rgb(15, 15, 15)');
        await shows('.words2', 'backgroundColor', 'rgb(241, 241, 241)');
        await shows('.light-button', 'color', 'rgb(15, 15, 15)');
        await shows('body', 'backgroundColor', 'rgb(0, 0, 0)');
    }
    await send({ type: 'theme', black: false, accent: '' });
    await shows('.badge', 'backgroundColor', 'rgb(255, 0, 51)');
    await shows('.panel', 'backgroundColor', 'rgb(15, 15, 15)');
    await page.waitForTimeout(100);
    await open('/');
    await shows('.badge', 'backgroundColor', 'rgb(255, 0, 51)');

    // The update dot.
    await shows('#me', 'content', 'none', '::after');
    await send({ type: 'update', available: true });
    await shows('#me', 'width', '12px', '::after');
    await shows('#home', 'content', 'none', '::after');
    await send({ type: 'update', available: false });
    await shows('#me', 'content', 'none', '::after');

    // The sleep timer's fade, from and back to the video's own volume.
    const volume = () => page.evaluate(() => document.querySelector('video').volume);
    await page.evaluate(() => { document.querySelector('video').volume = 0.8; });
    await send({ type: 'volume', level: 0.5 });
    assert(Math.abs(await volume() - 0.4) < 0.001);
    await send({ type: 'volume', level: 0.25 });
    assert(Math.abs(await volume() - 0.2) < 0.001);
    await send({ type: 'volume', level: 1 });
    assert(Math.abs(await volume() - 0.8) < 0.001);

    // Refreshing Home with the logo still works.
    await page.click('.mobile-topbar-header-endpoint');
    assert.deepEqual(await page.evaluate(() => window.app.asked), ['refresh-home']);

    // The row on YouTube's settings page.
    await open('/select_site');
    assert.equal(await page.evaluate(() => document.querySelector('ytm-settings').firstElementChild.id), 'onlytube-buttons', 'OnlyTube is not the first row');
    assert.equal(await page.locator('#onlytube-settings-button').textContent(), 'OnlyTube settings');
    await send({ type: 'texts', texts: { 'OnlyTube settings': 'Definições do OnlyTube', 'Sleep timer': 'Temporizador' } });
    await page.waitForFunction(() => document.querySelector('#onlytube-settings-button').textContent === 'Definições do OnlyTube');
    assert.equal(await page.locator('#onlytube-buttons button').count(), 1, 'Only the settings belong on this page');
    await page.evaluate(() => document.querySelector('#onlytube-settings-button').click());
    assert.deepEqual(await page.evaluate(() => window.app.asked), [], 'A page script could open the settings');
    await page.click('#onlytube-settings-button');
    assert.deepEqual(await page.evaluate(() => window.app.asked), ['open-settings']);
    await page.evaluate(() => { history.pushState({}, '', '/'); document.querySelector('ytm-settings').hidden = true; });
    await page.waitForFunction(() => !document.querySelector('#onlytube-buttons'));

    // The sleep timer in the player's menu.
    await open('/watch');
    const openSheet = () => page.evaluate(html => { const s = document.createElement('bottom-sheet-container'); s.innerHTML = html; document.body.append(s); }, SHEET);
    const TIMER = '#onlytube-player-sleep';
    await openSheet();
    await page.waitForSelector(TIMER);
    assert.deepEqual(await page.evaluate(() => [...document.querySelectorAll('.ytListItemViewModelTitle')].map(e => e.textContent)),
        ['Quality', 'Captions', 'Audio only', 'Sleep timer', 'Loop', 'Copy']);
    const value = () => page.textContent(TIMER + ' .ytListItemViewModelTrailingSelectionText');
    assert.equal(await value(), 'Off');
    assert.equal(await page.getAttribute(TIMER, 'aria-label'), null);
    await send({ type: 'texts', texts: { 'Sleep timer': 'Temporizador', Off: 'Desativado' } });
    assert.equal(await value(), 'Desativado');
    assert.equal(await page.textContent(TIMER + ' .ytListItemViewModelTitle'), 'Temporizador');
    await send({ type: 'sleepTimer', active: true, left: 3_725_000, label: '' });
    assert.match(await value(), /^1:02:0[45]$/);
    await page.waitForFunction(() => /^1:02:0[0-3]$/.test(document.querySelector('#onlytube-player-sleep .ytListItemViewModelTrailingSelectionText').textContent));
    await send({ type: 'sleepTimer', active: true, left: 0, label: 'Fim do vídeo' });
    assert.equal(await value(), 'Fim do vídeo');
    await page.evaluate(() => document.querySelector('#onlytube-player-sleep button').click());
    assert.deepEqual(await page.evaluate(() => window.app.asked), [], 'A page script could open the sleep timer');
    await page.click(TIMER + ' button');
    assert.deepEqual(await page.evaluate(() => window.app.asked), ['open-sleep-timer']);
    assert.equal(await page.locator('bottom-sheet-container').count(), 0, 'The menu stayed open');
    await openSheet();
    await page.waitForSelector(TIMER);

    // Switches that are on, also in the black theme.
    for (const [accent, color] of [['#00aff0', 'rgb(0, 175, 240)'], ['', 'rgb(255, 0, 51)']]) {
        await send({ type: 'theme', black: true, accent });
        await shows('.ytSwitchShapeTrackActive', 'backgroundColor', color);
        await shows('.ytSwitchShapeKnobActive', 'backgroundColor', 'rgb(16, 16, 16)');
    }
    await page.evaluate(() => document.querySelector('bottom-sheet-container').remove());

    // Picture-in-picture: the app hears about the video, and the page shows it alone.
    const lastVideo = () => page.evaluate(() => window.app.told.filter(m => 'video' in m).at(-1)?.video);
    const told = async (test, message) => {
        for (let i = 0; i < 60 && !test(await lastVideo()); i++) await page.waitForTimeout(50);
        assert(test(await lastVideo()), message + JSON.stringify(await lastVideo()));
    };
    await told(v => v === null, 'A video before it played: ');
    await page.evaluate(() => { const v = document.querySelector('video'); v.src = '/clip.webm'; return v.play(); });
    await told(v => v?.width > 0 && v.height > 0 && v.right - v.left === 320 && v.bottom - v.top === 180, 'The app was not told about the video: ');
    const before = await page.evaluate(() => JSON.stringify(document.querySelector('video').getBoundingClientRect()));
    await send({ type: 'pip', enabled: true });
    await page.setViewportSize({ width: 240, height: 135 });
    assert.deepEqual(await page.evaluate(() => { const b = document.querySelector('video').getBoundingClientRect(); return [b.left, b.top, b.width, b.height]; }), [0, 0, 240, 135]);
    await shows('#title', 'visibility', 'hidden');
    await shows('video', 'visibility', 'visible');
    // The next video, in another element.
    await page.evaluate(() => { const old = document.querySelector('video'), v = old.cloneNode(); v.removeAttribute('data-onlytube-pip-part'); v.muted = true; old.replaceWith(v); return v.play(); });
    await page.waitForSelector('video[data-onlytube-pip-part="video"]');
    await page.setViewportSize({ width: 400, height: 800 });
    await send({ type: 'pip', enabled: false });
    await shows('#title', 'visibility', 'visible');
    assert.equal(await page.evaluate(() => JSON.stringify(document.querySelector('video').getBoundingClientRect())), before, 'The page did not come back');

    // It plays on when the small window stops it, unless the pause was meant.
    const stopped = () => page.evaluate(() => document.querySelector('video').paused);
    const smallVideo = () => page.evaluate(() => window.app.told.filter(m => m.smallVideo).map(m => m.smallVideo));
    await page.waitForTimeout(700); // Since the last touch: a pause right after one is meant.
    await page.evaluate(() => { window.resizes = 0; window.addEventListener('resize', () => window.resizes++); });
    await page.evaluate(() => document.querySelector('video').pause());
    await send({ type: 'pip', enabled: true });
    await page.setViewportSize({ width: 240, height: 135 });
    await page.waitForFunction(() => !document.querySelector('video').paused);
    await page.evaluate(() => document.querySelector('video').pause());
    await page.waitForFunction(() => !document.querySelector('video').paused);
    assert.equal(await page.evaluate(() => window.resizes), 0, 'YouTube heard about the small window');
    for (let i = 0; i < 60 && !(await smallVideo()).includes('moving'); i++) await page.waitForTimeout(100);
    assert((await smallVideo()).includes('resumed') && (await smallVideo()).includes('moving'), 'The app was not told that the video moves: ' + await smallVideo());
    await send({ type: 'rest', asked: true });
    await page.evaluate(() => document.querySelector('video').pause());
    await page.waitForTimeout(900);
    assert(await stopped(), 'A pause that was asked for did not last');
    await page.setViewportSize({ width: 400, height: 800 });
    await send({ type: 'pip', enabled: false });
    await page.waitForFunction(() => window.resizes > 0);
    await page.evaluate(() => document.querySelector('video').play());
    await told(v => v?.width > 0, 'The app was not told about the video after the small window: ');
    await page.evaluate(() => document.querySelector('video').pause());
    await page.waitForTimeout(500);
    assert(await stopped(), 'A pause outside picture-in-picture did not last');
    await told(v => v === null, 'The app was not told about the pause: ');

    // The You page without the color of the profile picture, and other pages as they are.
    await open('/feed/library');
    await shows('.ytPageHeaderViewModelBackground', 'display', 'none');
    await shows('#channel', 'backgroundColor', 'rgba(255, 255, 255, 0.1)');
    await shows('#shaped', 'backgroundColor', 'rgba(255, 255, 255, 0.1)');
    await shows('#shaped', 'color', 'rgb(241, 241, 241)');
    await shows('#shaped div', 'backgroundColor', 'rgba(0, 0, 0, 0)');
    await shows('#shaped span', 'color', 'rgb(241, 241, 241)');
    await shows('#shaped yt-light-shape', 'display', 'none');
    await page.evaluate(() => { history.pushState({}, '', '/@someone'); document.body.append(document.createElement('i')); });
    await shows('.ytPageHeaderViewModelBackground', 'display', 'block');

    // Movement when a video opens and closes, and none when it is turned off.
    const GHOST = '.onlytube-ghost';
    const count = selector => page.evaluate(s => document.querySelectorAll(s).length, selector);
    for (const still of [false, true]) {
        await open('/results');
        await send({ type: 'animations', enabled: !still });
        await page.evaluate(card => {
            window.ghosts = 0;
            new MutationObserver(records => { for (const r of records) for (const n of r.addedNodes) if (n.classList?.contains('onlytube-ghost')) window.ghosts++; }).observe(document.body, { childList: true });
            const place = document.querySelector('.page-container'), player = document.querySelector('#player-container-id');
            document.querySelector('#card').addEventListener('click', event => {
                event.preventDefault();
                // YouTube needs a moment for the page, and longer for its text.
                setTimeout(() => {
                    history.pushState({}, '', '/watch?v=abc');
                    player.style.height = '225px';
                    place.innerHTML = '<ytm-watch><div class="watch-below-the-player"></div></ytm-watch>';
                }, 300);
                setTimeout(() => { document.querySelector('.watch-below-the-player').innerHTML = '<p style="height:400px">Text</p>'; }, 700);
            });
            window.addEventListener('popstate', () => { player.style.height = ''; place.innerHTML = card; });
        }, CARD);
        await page.waitForFunction(() => document.querySelector('#card img').naturalWidth > 0);
        await page.click('#card');
        await page.waitForTimeout(150);
        // At once, before YouTube has the page.
        assert.equal(await page.evaluate(() => location.pathname), '/results');
        assert.equal(await count(GHOST), still ? 0 : 1);
        assert.equal(await count('.onlytube-cover'), still ? 0 : 1);
        await page.waitForSelector('.watch-below-the-player', { state: 'attached' });
        assert.equal(await style('.watch-below-the-player', 'animationName'), still ? 'none' : 'onlytube-rise');
        await page.waitForTimeout(2600);
        assert.equal(await count('.onlytube-cover'), 0, 'The sketch of the page stayed');
        assert.equal(await page.evaluate(() => window.ghosts), still ? 0 : 1, 'Opening a video, without movement: ' + still);
        assert.equal(await count(GHOST), 0, 'Something stayed above the video');
        assert.equal(await style('.watch-below-the-player', 'transform'), 'none');
        await page.evaluate(() => history.back());
        await page.waitForTimeout(900);
        assert.equal(await count(GHOST + ', #onlytube-mini'), 0, 'Something stayed above the list');
        // A menu.
        await page.evaluate(() => { const s = document.createElement('bottom-sheet-container'); document.body.append(s); });
        await page.waitForTimeout(100);
        await page.evaluate(() => { const l = document.createElement('div'); l.className = 'ytSpecBottomSheetLayoutContainer'; l.textContent = 'Menu'; document.querySelector('bottom-sheet-container').append(l); });
        assert.equal(await style('.ytSpecBottomSheetLayoutContainer', 'animationName'), still ? 'none' : 'onlytube-menu');
        await page.evaluate(() => document.querySelector('bottom-sheet-container').replaceChildren());
        await page.waitForTimeout(700);
        assert.equal(await page.evaluate(() => window.ghosts), still ? 0 : 2, 'Closing a menu, without movement: ' + still);
        assert.equal(await count(GHOST), 0, 'A menu stayed');
    }
    // The room beside the pictures.
    assert.deepEqual(await page.evaluate(() => { const b = document.querySelector('.video-thumbnail-container-large').getBoundingClientRect(); return [b.left, b.right]; }).then(([l, r]) => r - l < 400 || [l, r]), true, 'A picture goes from edge to edge');

    // Hide Shorts, off until it is turned on, and right away on the next page.
    const CHOICES = { type: 'choices', hideShorts: false, quality: '', remember: false, speed: 0, dislikes: false, swipe: false, audio: false, mini: true, miniLeft: false, originalTitles: false, skip: 10, hold: true };
    const choose = more => send({ ...CHOICES, ...more });
    const hidden = () => page.evaluate(() => [...document.querySelectorAll('ytm-pivot-bar-item-renderer:has(.pivot-shorts), ytm-reel-shelf-renderer, #grid, #other, ytm-rich-section-renderer, yt-tab-shape, #short, #long, #home')]
        .filter(part => getComputedStyle(part).display === 'none').length);
    await open('/channel');
    assert.equal(await hidden(), 0, 'Shorts were hidden without being asked');
    await choose({ hideShorts: true });
    assert.equal(await hidden(), 6, 'Shorts are still there, or something else went with them');
    assert(await page.locator('#other').isVisible() && await page.locator('#long').isVisible() && await page.locator('[tab-title="Videos"]').isVisible());
    await open('/channel');
    assert.equal(await hidden(), 6, 'Shorts came back on the next page');
    await choose({});
    assert.equal(await hidden(), 0);

    // The quality: once for each video, the best one up to the chosen one, and again for another connection.
    const set = () => page.evaluate(() => window.yt.set);
    const until = async (what, wanted, name) => {
        for (let i = 0; i < 60 && JSON.stringify(await what()) !== JSON.stringify(wanted); i++) await page.waitForTimeout(50);
        assert.deepEqual(await what(), wanted, name);
    };
    const settle = () => page.waitForTimeout(400);
    await open('/watch?v=abcdefghij1&real');
    await settle();
    assert.deepEqual(await set(), [], 'The quality changed without a choice');
    await page.evaluate(() => { window.yt.known = window.yt.levels; window.yt.levels = []; });
    await choose({ quality: 'hd1440' });
    await settle();
    assert.deepEqual(await set(), [], 'A quality was set before the player knew them');
    await page.evaluate(() => { window.yt.levels = window.yt.known; });
    await until(set, ['hd1080 hd1080'], 'The nearest quality');
    await page.evaluate(() => document.body.append(document.createElement('p')));
    await settle();
    assert.equal((await set()).length, 1, 'The quality was set twice, over a choice in the menu');
    await choose({ quality: 'large' });
    await until(set, ['hd1080 hd1080', 'large large'], 'The quality for mobile data');
    await page.evaluate(() => { window.yt.id = 'abcdefghij2'; document.body.append(document.createElement('p')); });
    await until(set, ['hd1080 hd1080', 'large large', 'large large'], 'The next video');
    await choose({});
    await until(set, ['hd1080 hd1080', 'large large', 'large large', 'auto auto'], 'Turned off');

    // While nobody looks, a smaller picture; then what there was before, also when that came from the player's own menu.
    const away = async enabled => { await send({ type: 'away', enabled }); await settle(); };
    const last = async () => (await set()).at(-1), many = async () => (await set()).length;
    await open('/watch?v=abcdefghij1&real');
    await choose({ quality: 'hd1080' });
    await until(set, ['hd1080 hd1080']);
    await away(true);
    assert.deepEqual(await set(), ['hd1080 hd1080', 'tiny tiny'], 'The picture stayed large while nobody looked');
    await away(false);
    assert.equal(await last(), 'hd1080 hd1080', 'The quality did not come back');
    await page.evaluate(() => { yt.levels = ['hd1080', 'hd720', 'large', 'medium', 'tiny', 'auto']; yt.level = 'hd720'; });
    await away(true);
    assert.equal(await last(), 'medium medium');
    await away(false);
    assert.equal(await last(), 'hd720 hd720', 'The choice in the menu was lost');
    // The next video starts in the meantime.
    await away(true);
    await page.evaluate(() => { yt.id = 'abcdefghij6'; document.body.append(document.createElement('p')); });
    await settle();
    assert.equal(await last(), 'medium medium');
    await away(false);
    assert.equal(await last(), 'hd1080 hd1080', 'The next video stayed small');
    // Smaller already, by the menu or by the settings.
    await page.evaluate(() => { yt.level = 'tiny'; });
    let times = await many();
    await away(true);
    assert.equal(await many(), times, 'The picture became larger');
    await away(false);
    assert.equal(await last(), 'tiny tiny');
    await choose({ quality: 'tiny' });
    await settle();
    times = await many();
    await away(true);
    await away(false);
    assert.equal(await many(), times, 'A small picture was changed');
    // Without a choice in the settings YouTube decides again.
    await choose({});
    await settle();
    await away(true);
    assert.equal(await last(), 'medium medium');
    await away(false);
    assert.equal(await last(), 'auto auto', 'YouTube does not decide any more');
    await open('/');
    await page.evaluate(() => { const player = document.createElement('div'); player.id = 'movie_player'; window.previewed = 0;
        Object.assign(player, { getPlaybackRate: () => 1, getVideoData: () => ({ video_id: 'abcdefghij1' }), getAvailableQualityLevels: () => ['tiny'], setPlaybackQualityRange: () => window.previewed++ }); document.body.append(player); });
    await choose({ quality: 'hd720' });
    await settle();
    assert.equal(await page.evaluate(() => window.previewed), 0, 'A preview in a list got the quality');

    // The speed: from a menu it is remembered, from a finger that rests on the video it is not.
    const rate = () => page.evaluate(() => document.querySelector('video').playbackRate);
    const heard = name => page.evaluate(n => window.app.told.filter(m => n in m).map(m => m[n]), name);
    const speedMenu = () => page.evaluate(() => { const menu = document.createElement('bottom-sheet-container'); menu.innerHTML = '<button id="faster" style="position:fixed;z-index:99;bottom:80px;left:0">1.5x</button>';
        menu.firstChild.onclick = () => { document.querySelector('video').playbackRate = 1.5; menu.remove(); }; document.body.append(menu); });
    await choose({ remember: true, speed: 1 });
    await open('/watch?v=abcdefghij1&real');
    await choose({ remember: true, speed: 1 });
    await page.evaluate(() => { document.body.classList.add('prevent-highlights'); document.querySelector('video').playbackRate = 2; });
    await settle();
    await page.evaluate(() => { document.querySelector('video').playbackRate = 1; document.body.classList.remove('prevent-highlights'); });
    await settle();
    assert.deepEqual(await heard('speed'), [], 'The speed of a resting finger was remembered');
    await speedMenu();
    await page.click('#faster');
    await until(() => heard('speed'), [1.5], 'The app was not told the speed');
    await open('/watch?v=abcdefghij2&real');
    await until(rate, 1.5, 'The next video plays at another speed');
    await page.evaluate(() => { window.yt.live = true; document.querySelector('video').playbackRate = 1; document.body.append(document.createElement('p')); });
    await settle();
    assert.equal(await rate(), 1, 'A live video was sped up');
    await choose({ speed: 1.5 });
    await open('/watch?v=abcdefghij2&real');
    await settle();
    assert.equal(await rate(), 1, 'The speed was kept although that is off');

    // Dislikes: only the ID leaves, once, and nothing is shown when there is no answer.
    const dislikes = () => page.evaluate(() => document.querySelector('dislike-button-view-model').getAttribute('data-onlytube-dislikes'));
    assert.equal(asked.length, 0, 'The service was asked while the counts are off');
    await choose({ dislikes: true });
    const written = new Intl.NumberFormat('pt-PT', { notation: 'compact', maximumFractionDigits: 0 }).format(12345);
    await until(dislikes, written, 'No dislikes');
    await shows('dislike-button-view-model', 'content', JSON.stringify(written), '::after');
    // Likes: YouTube's own number, and the service's when the page has none.
    const likes = () => page.evaluate(() => document.querySelector('like-button-view-model').getAttribute('data-onlytube-likes'));
    const short = number => new Intl.NumberFormat('pt-PT', { notation: 'compact', maximumFractionDigits: 0 }).format(number);
    await until(likes, short(111095), 'No likes');
    await shows('like-button-view-model', 'content', JSON.stringify(short(111095)), '::after');
    await page.evaluate(() => document.querySelector('#like').setAttribute('aria-label', 'like this video'));
    await until(likes, short(5), 'No likes from the service');
    await page.evaluate(() => document.body.append(document.createElement('p')));
    await settle();
    assert.equal(asked.length, 1, 'Asked more than once');
    assert.equal(asked[0].url(), 'https://returnyoutubedislikeapi.com/votes?videoId=abcdefghij2');
    const sentHeaders = await asked[0].allHeaders();
    assert(!sentHeaders.referer && !sentHeaders.cookie, 'More than the ID was sent');
    await page.evaluate(() => history.pushState({}, '', '/watch?v=broken-0000&real'));
    await page.evaluate(() => document.body.append(document.createElement('p')));
    await until(dislikes, null, 'The dislikes of another video stayed');
    await choose({});
    await until(dislikes, null);
    await until(likes, null, 'The likes stayed');

    // Audio only, from the player's menu and from the app.
    await open('/watch?v=abcdefghij1&real');
    await choose({ quality: 'hd720' });
    await until(set, ['hd720 hd720']);
    const COVER = '#onlytube-audio-cover', AUDIO = '#onlytube-player-audio';
    assert.equal(await page.locator(COVER).count(), 0);
    await page.evaluate(html => { const s = document.createElement('bottom-sheet-container'); s.style.cssText = 'position:fixed;z-index:99;bottom:0;background:#222'; s.innerHTML = html; document.body.append(s); }, SHEET);
    await page.waitForSelector(AUDIO);
    assert.equal(await page.locator(AUDIO + ' .ytListItemViewModelChevronIcon').count(), 0, 'A row that opens nothing has an arrow');
    await page.evaluate(selector => document.querySelector(selector + ' button').click(), AUDIO);
    assert.equal(await page.locator(COVER).count(), 0, 'A page script turned audio only on');
    await page.evaluate(() => document.querySelector('video').play());
    await until(async () => (await heard('video')).at(-1) != null, true, 'The app does not know the video');
    await page.click(AUDIO);
    await page.waitForSelector(COVER, { state: 'attached' });
    assert.equal(await page.locator('player-settings-menu').count(), 0, 'The menu stayed open');
    await until(() => heard('audio'), [true], 'The app was not told about audio only');
    await until(set, ['hd720 hd720', 'tiny tiny'], 'Audio only takes the smallest picture');
    assert.equal(await style('video', 'opacity'), '0');
    assert(await style(COVER + ' i', 'backgroundImage') === 'url("https://i.ytimg.com/vi/abcdefghij1/hqdefault.jpg")');
    await page.click('#pause', { trial: true });
    assert.equal(await page.evaluate(() => document.querySelector('video').paused), false, 'The sound stopped');
    if (process.env.PICTURES) await page.screenshot({ path: join(process.env.PICTURES, 'audio.png') });
    await open('/shorts/abcdefghij5');
    await settle();
    assert.equal(await page.locator(COVER).count(), 0, 'A Short was covered');
    await open('/live/abcdefghij4');
    await page.waitForSelector(COVER, { state: 'attached' });
    await choose({ quality: 'hd720' });
    await until(() => page.locator(COVER).count(), 0);
    await until(async () => (await set()).at(-1), 'hd720 hd720', 'The quality did not come back');
    assert.equal(await style('video', 'opacity'), '1');

    // Where a finger may swipe: on the video in fullscreen, not without it, not on a list above it, and not when it is off.
    const cdp = await context.newCDPSession(page);
    const touchAt = async (x, y) => {
        await cdp.send('Input.dispatchTouchEvent', { type: 'touchStart', touchPoints: [{ x, y }] });
        await cdp.send('Input.dispatchTouchEvent', { type: 'touchEnd', touchPoints: [] });
        await page.waitForTimeout(100);
    };
    await open('/watch?v=abcdefghij1&real');
    await choose({ swipe: true });
    const inline = await page.locator('video').boundingBox(), above = await page.locator('#list').boundingBox();
    await touchAt(50, inline.y + 50);
    await touchAt(50, above.y + 40);
    assert.deepEqual(await heard('swipe'), [], 'Without fullscreen');
    await page.evaluate(() => { document.querySelector('#pause').onclick = () => document.documentElement.requestFullscreen(); });
    await page.click('#pause');
    await page.waitForFunction(() => document.fullscreenElement);
    const earlier = (await heard('swipe')).length;
    const video = await page.locator('video').boundingBox(), list = await page.locator('#list').boundingBox();
    await touchAt(50, video.y + 150);
    await touchAt(50, list.y + 40);
    assert.deepEqual((await heard('swipe')).slice(earlier), [true, false], 'The place of the finger');
    await choose({});
    await touchAt(50, video.y + 150);
    assert.equal((await heard('swipe')).length, earlier + 2, 'Reported while off');
    await page.evaluate(() => document.exitFullscreen());

    // Two fingers in fullscreen make the video larger, and one finger moves it then.
    const hands = await context.newCDPSession(page);
    const fingers = (type, ...points) => hands.send('Input.dispatchTouchEvent', { type, touchPoints: points.map(([x, y], id) => ({ x, y, id })) });
    const place = () => page.evaluate(() => { const b = document.querySelector('video').getBoundingClientRect(); return [b.left, b.top, b.width, b.height].map(Math.round); });
    const corner = async () => (await place()).slice(0, 2);
    const pinch = async () => { await fingers('touchStart', [170, 110]); await fingers('touchStart', [170, 110], [230, 110]); await fingers('touchMove', [155, 110], [245, 110]); await fingers('touchMove', [110, 110], [290, 110]); await fingers('touchEnd'); };
    const fullscreen = async () => { await page.click('#pause'); await page.waitForFunction(() => document.fullscreenElement); };
    await open('/watch?v=abcdefghij1&real');
    await choose({ swipe: true });
    await page.evaluate(() => {
        const video = document.querySelector('video'), player = document.querySelector('#movie_player');
        document.querySelector('#pause').onclick = () => document.documentElement.requestFullscreen();
        window.moves = 0; window.ends = 0;
        player.addEventListener('touchmove', () => window.moves++);
        player.addEventListener('touchcancel', () => window.ends++);
        return video.play();
    });
    const own = await place(), [left, top, width, height] = own;
    await pinch();
    assert.deepEqual(await place(), own, 'The video became larger without fullscreen');
    await fullscreen();
    await page.evaluate(() => { window.moves = 0; window.ends = 0; });
    await pinch();
    const large = await place();
    assert(large[2] >= width * 1.9 && large[2] <= width * 3.1 && Math.abs(large[2] / large[3] - width / height) < .02, 'Two fingers do not make the video larger: ' + large);
    assert(large[0] <= left && large[1] <= top && large[0] + large[2] >= left + width && large[1] + large[3] >= top + height, 'There is black beside the large video: ' + large);
    assert.deepEqual(await page.evaluate(() => [window.moves, window.ends]), [0, 1], 'YouTube took the two fingers for a swipe');
    // One finger, further than the picture goes.
    await fingers('touchStart', [200, 60]);
    await fingers('touchMove', [230, 60]);
    await fingers('touchMove', [2000, 700]);
    await until(corner, [left, top], 'The picture stops at its corner');
    await fingers('touchMove', [1980, 690]);
    await until(corner, [left - 20, top - 10], 'The picture did not come back with the finger');
    await fingers('touchEnd');
    // The sides stay for brightness and volume.
    const moved = await place();
    await fingers('touchStart', [80, 60]);
    await fingers('touchMove', [80, 90]);
    await fingers('touchMove', [80, 160]);
    await fingers('touchEnd');
    assert.deepEqual(await place(), moved, 'A swipe for the brightness moved the picture');
    // Smaller again, and never smaller than it was.
    await fingers('touchStart', [40, 110], [360, 110]);
    await fingers('touchMove', [60, 110], [340, 110]);
    await fingers('touchMove', [190, 110], [210, 110]);
    await fingers('touchEnd');
    assert.deepEqual(await place(), own, 'The video did not get its own size back');
    await page.evaluate(() => { window.moves = 0; });
    await fingers('touchStart', [200, 60]);
    await fingers('touchMove', [200, 100]);
    await fingers('touchEnd');
    assert(await page.evaluate(() => window.moves) > 0, 'YouTube does not get its swipes back');
    // It ends with fullscreen, of either kind.
    await pinch();
    assert((await place())[2] > width);
    await page.evaluate(() => document.exitFullscreen());
    await page.waitForFunction(() => !document.fullscreenElement);
    await until(place, own, 'The video stayed large without fullscreen');
    await page.evaluate(() => document.body.setAttribute('faux-fullscreen', 'true'));
    await pinch();
    assert((await place())[2] > width, 'Not in the fullscreen of YouTube itself');
    await page.evaluate(() => document.body.removeAttribute('faux-fullscreen'));
    await until(place, own, 'The video stayed large without the fullscreen of YouTube itself');

    // Like, dislike and reply below a comment do what they say, and nobody sees the menu. The rest of the comment opens it.
    await open('/comments');
    const comment = name => page.evaluate(n => window.comment[n], name);
    const quiet = () => page.waitForFunction(() => !document.documentElement.hasAttribute('data-onlytube-comment') && !location.hash);
    for (const [icon, name] of [['#up', 'Like'], ['#down', 'Dislike'], ['#answer', 'Reply']]) {
        await page.click(icon);
        await page.waitForFunction(n => window.comment.done.at(-1) === n, name);
        await quiet();
        await page.waitForTimeout(250);
        assert.equal(await page.evaluate(() => location.pathname), '/comments', name + ' went back too far');
    }
    // The box for a reply stays, at the bottom, and can be written in.
    await page.waitForFunction(() => document.activeElement?.matches('.YtmCommentReplyDialogRendererInput'));
    const edges = () => page.evaluate(() => { const box = document.querySelector('dialog').getBoundingClientRect(); return [box.left, box.right - innerWidth, Math.round(box.bottom - innerHeight)]; });
    assert.deepEqual(await edges(), [8, -8, -8], 'The place of the box for a reply');
    assert.deepEqual(await page.evaluate(() => { const box = document.querySelector('dialog textarea').getBoundingClientRect(); return [box.left, innerWidth - box.right]; }), [20, 20], 'The place to type is too narrow');
    assert.deepEqual(await page.evaluate(() => [getComputedStyle(document.querySelector('dialog')).borderRadius, [...document.querySelectorAll('dialog button div')].filter(light => light.getClientRects().length).length]), ['24px', 0], 'The box for a reply or its buttons look cut');
    // The keyboard covers the page without making it shorter, and what is seen of it moves.
    for (const [offsetTop, height] of [[60, 420], [0, 300]]) {
        await page.evaluate(seen => { for (const [name, value] of Object.entries(seen)) Object.defineProperty(visualViewport, name, { value, configurable: true }); visualViewport.dispatchEvent(new Event('resize')); }, { offsetTop, height });
        const [top, bottom] = await page.evaluate(() => [document.querySelector('dialog').getBoundingClientRect().top, document.querySelector('dialog').getBoundingClientRect().bottom]);
        assert(top >= offsetTop && Math.round(bottom) === offsetTop + height - 8, 'The keyboard covers the box for a reply: ' + [top, bottom, offsetTop, height]);
    }
    await page.evaluate(() => { for (const name of ['offsetTop', 'height']) delete visualViewport[name]; });
    if (process.env.PICTURE) await page.screenshot({ path: process.env.PICTURE });
    await page.click('dialog button');
    assert.deepEqual([await comment('seen'), await comment('copies')], [0, 0], 'The menu was seen');
    // The same by hand, in the menu.
    await page.click('.YtmCommentRendererText');
    await page.waitForFunction(() => location.hash);
    await page.click('ytm-menu-navigation-item-renderer button');
    await page.waitForSelector('dialog textarea');
    await quiet();
    assert.equal(await page.evaluate(() => location.pathname), '/comments', 'The copy of the menu is not like YouTube');
    await page.waitForFunction(() => !document.querySelector('.onlytube-ghost-menu'));
    await page.click('dialog button');
    await page.evaluate(() => { window.comment.done.pop(); window.comment.seen = window.comment.copies = 0; });

    // Just beside it.
    const up = await page.locator('#up').boundingBox();
    await page.mouse.click(up.x + up.width + 6, up.y + up.height + 5);
    await page.waitForFunction(() => window.comment.done.length === 4);
    await quiet();
    assert.deepEqual(await comment('done'), ['Like', 'Dislike', 'Reply', 'Like']);
    assert.deepEqual([await comment('seen'), await comment('copies')], [0, 0], 'The menu was seen');
    const menuStays = async (where, name) => {
        const [done, seen] = [(await comment('done')).length, await comment('seen')];
        await page.click(where);
        await page.waitForFunction(before => window.comment.seen > before + 3, seen);
        await page.waitForTimeout(200);
        assert.equal((await comment('done')).length, done, name);
        assert(await page.locator('.ytSpecBottomSheetLayoutContainer').first().isVisible(), name);
        await page.evaluate(() => history.back());
        await quiet();
    };
    await menuStays('.YtmCommentRendererText', 'A tap on the words did something');
    await menuStays('#dots', 'A tap on the dots did something');
    // Another menu than the one that is known: it is shown, and nothing is guessed.
    await page.evaluate(() => { window.comment.rows.unshift(['ytm-menu-service-item-renderer', 'Delete']); });
    await menuStays('#answer', 'Something else than a reply was tapped');
    await page.evaluate(() => { window.comment.rows = [['ytm-menu-service-item-renderer', 'Report']]; });
    await menuStays('#up', 'Something else than a like was tapped');

    // Pulling Home down to refresh it.
    await open('/');
    const touch = await context.newCDPSession(page);
    const finger = (type, y) => touch.send('Input.dispatchTouchEvent', { type, touchPoints: type === 'touchEnd' ? [] : [{ x: 200, y }] });
    await finger('touchStart', 200);
    await finger('touchMove', 215);
    await finger('touchMove', 240);
    await page.waitForSelector('#onlytube-pull:not([data-ready])');
    await finger('touchMove', 205);
    await page.waitForFunction(() => !document.querySelector('#onlytube-pull'));
    await finger('touchMove', 300);
    await page.waitForSelector('#onlytube-pull[data-ready]');
    await finger('touchEnd');
    await page.waitForSelector('#onlytube-pull[data-turning]');
    assert.deepEqual(await page.evaluate(() => window.app.asked), ['refresh-home']);

    assert.deepEqual(errors, []);
    await browser.close();
    console.log('PASS: language, black theme, accent color, update dot, fade, refresh, settings row, sleep timer in the player, picture-in-picture, the You page, movement, Shorts, quality, a smaller picture while nobody looks, speed, likes, dislikes, audio only, swipes, zoom, the buttons of a comment and pulling to refresh.');
})().catch(error => { console.error('FAIL:', error); process.exit(1); });
