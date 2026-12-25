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

(async () => {
    const browser = await chromium.launch();
    const context = await browser.newContext({ viewport: { width: 400, height: 800 }, hasTouch: true, isMobile: true });
    await context.route('**/*', route => {
        const url = new URL(route.request().url());
        if (url.pathname.endsWith('.webm')) return route.fulfill({ contentType: 'video/webm', body: readFileSync(join(__dirname, '../app/src/androidTest/assets/pip-test.webm')) });
        if (url.pathname.endsWith('.svg')) return route.fulfill({ contentType: 'image/svg+xml', body: '<svg xmlns="http://www.w3.org/2000/svg" width="320" height="180"><rect width="320" height="180" fill="teal"/></svg>' });
        if (url.pathname.endsWith('.css')) return route.fulfill({ contentType: 'text/css', body: CSS });
        return route.fulfill({ contentType: 'text/html', body: PAGE({ '/select_site': SETTINGS, '/feed/library': YOU, '/watch': WATCH, '/results': LIST }[url.pathname] || BODY) });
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
    await context.addInitScript(read('theme.js'));
    await context.addInitScript(read('app-link.js'));
    await context.addInitScript(read('motion.js'));
    const page = await context.newPage();
    page.setDefaultTimeout(10000);
    const errors = [];
    page.on('pageerror', error => errors.push(String(error)));
    const open = async path => {
        await page.goto('https://m.youtube.com' + path);
        await page.addStyleTag({ content: read('dark.css') + read('look.css') + read('motion.css') });
        for (const name of ['settings.js', 'player.js', 'home-refresh.js']) await page.evaluate(read(name));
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

    // The buttons on YouTube's settings page.
    await open('/select_site');
    assert.equal(await page.locator('#onlytube-settings-button').textContent(), 'OnlyTube settings');
    await send({ type: 'texts', texts: { 'OnlyTube settings': 'Definições do OnlyTube', 'Sleep timer': 'Temporizador' } });
    await page.waitForFunction(() => document.querySelector('#onlytube-settings-button').textContent === 'Definições do OnlyTube');
    assert.equal(await page.locator('#onlytube-sleep-button').textContent(), 'Temporizador');
    await send({ type: 'sleepTimer', active: true });
    await page.waitForSelector('#onlytube-sleep-button[data-active]');
    await page.evaluate(() => document.querySelector('#onlytube-settings-button').click());
    assert.deepEqual(await page.evaluate(() => window.app.asked), [], 'A page script could open the settings');
    await page.click('#onlytube-settings-button');
    await page.click('#onlytube-sleep-button');
    assert.deepEqual(await page.evaluate(() => window.app.asked), ['open-settings', 'open-sleep-timer']);
    await page.evaluate(() => { history.pushState({}, '', '/'); document.querySelector('ytm-settings').hidden = true; });
    await page.waitForFunction(() => !document.querySelector('#onlytube-buttons'));

    // The sleep timer in the player's menu.
    await open('/watch');
    const openSheet = () => page.evaluate(html => { const s = document.createElement('bottom-sheet-container'); s.innerHTML = html; document.body.append(s); }, SHEET);
    const TIMER = '#onlytube-player-sleep';
    await openSheet();
    await page.waitForSelector(TIMER);
    assert.deepEqual(await page.evaluate(() => [...document.querySelectorAll('.ytListItemViewModelTitle')].map(e => e.textContent)),
        ['Quality', 'Captions', 'Sleep timer', 'Loop', 'Copy']);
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
    await page.evaluate(() => { document.querySelector('video').muted = false; });
    await told(v => v?.silent === false, 'The app was not told that the video sounds: ');
    // When the browser missed that it plays, the app asks for one more start; a video without sound stays as it is.
    const restarts = () => page.evaluate(() => window.restarts.join());
    await page.waitForFunction(() => document.querySelector('video').readyState > 2);
    await page.evaluate(() => { window.restarts = []; for (const type of ['pause', 'play']) document.querySelector('video').addEventListener(type, () => window.restarts.push(type)); });
    for (const asked of [1, 3]) {
        await send({ type: 'unheard', asked });
        await page.waitForTimeout(1500);
        assert.equal(await restarts(), 'pause,play', 'The video was not started again');
        assert.equal(await page.evaluate(() => { window.restarts = []; return document.querySelector('video').paused; }), false);
    }
    await page.evaluate(() => { document.querySelector('video').muted = true; });
    await told(v => v?.silent === true, 'The app was not told that the video is silent: ');
    await send({ type: 'unheard', asked: 1 });
    await page.waitForTimeout(300);
    assert.equal(await restarts(), '', 'A silent video was started again');
    await page.evaluate(() => { document.querySelector('video').muted = false; });
    await told(v => v?.silent === false, 'The app was not told that the video sounds: ');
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
                history.pushState({}, '', '/watch?v=abc');
                player.style.height = '225px';
                place.innerHTML = '<ytm-watch><div class="watch-below-the-player">Text</div></ytm-watch>';
            });
            window.addEventListener('popstate', () => { player.style.height = ''; place.innerHTML = card; });
        }, CARD);
        await page.waitForFunction(() => document.querySelector('#card img').naturalWidth > 0);
        await page.click('#card');
        await page.waitForTimeout(100);
        assert.equal(await style('.watch-below-the-player', 'animationName'), still ? 'none' : 'onlytube-rise');
        await page.waitForTimeout(800);
        assert.equal(await page.evaluate(() => window.ghosts), still ? 0 : 1, 'Opening a video, without movement: ' + still);
        assert.equal(await count(GHOST), 0, 'Something stayed above the video');
        assert.equal(await style('.watch-below-the-player', 'transform'), 'none');
        await page.evaluate(() => history.back());
        await page.waitForTimeout(900);
        assert.equal(await page.evaluate(() => window.ghosts), still ? 0 : 2, 'Closing a video, without movement: ' + still);
        assert.equal(await count(GHOST), 0, 'Something stayed above the list');
        // A menu.
        await page.evaluate(() => { const s = document.createElement('bottom-sheet-container'); document.body.append(s); });
        await page.waitForTimeout(100);
        await page.evaluate(() => { const l = document.createElement('div'); l.className = 'ytSpecBottomSheetLayoutContainer'; l.textContent = 'Menu'; document.querySelector('bottom-sheet-container').append(l); });
        assert.equal(await style('.ytSpecBottomSheetLayoutContainer', 'animationName'), still ? 'none' : 'onlytube-menu');
        await page.evaluate(() => document.querySelector('bottom-sheet-container').replaceChildren());
        await page.waitForTimeout(700);
        assert.equal(await page.evaluate(() => window.ghosts), still ? 0 : 3, 'Closing a menu, without movement: ' + still);
        assert.equal(await count(GHOST), 0, 'A menu stayed');
    }
    // The room beside the pictures.
    assert.deepEqual(await page.evaluate(() => { const b = document.querySelector('.video-thumbnail-container-large').getBoundingClientRect(); return [b.left, b.right]; }).then(([l, r]) => r - l < 400 || [l, r]), true, 'A picture goes from edge to edge');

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
    console.log('PASS: language, black theme, accent color, update dot, fade, refresh, settings buttons, sleep timer in the player, picture-in-picture, the You page, movement and pulling to refresh.');
})().catch(error => { console.error('FAIL:', error); process.exit(1); });
