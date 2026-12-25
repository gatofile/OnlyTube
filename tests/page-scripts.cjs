// What OnlyTube adds to YouTube's pages, on small copies of those pages: node tests/page-scripts.cjs
const { chromium } = require('playwright');
const { readFileSync } = require('fs');
const { join } = require('path');
const assert = require('assert');

const DIR = join(__dirname, '../app/src/main/assets/appearance');
const read = name => readFileSync(join(DIR, name), 'utf8');
const PAGE = body => `<!doctype html><html lang="pt-PT"><head><link rel="stylesheet" href="https://m.youtube.com/s/app.css"></head>
<body><ytm-app><ytm-mobile-topbar-renderer><a class="mobile-topbar-header-endpoint" href="#logo">YouTube</a>
</ytm-mobile-topbar-renderer>${body}<ytm-pivot-bar-renderer>
<ytm-pivot-bar-item-renderer><div class="pivot-bar-item-tab" id="home">Home</div></ytm-pivot-bar-item-renderer>
<ytm-pivot-bar-item-renderer><div class="pivot-bar-item-tab" id="me">You</div></ytm-pivot-bar-item-renderer></ytm-pivot-bar-renderer></ytm-app></body></html>`;
const CSS = `.badge{color:white;background-color:#ff0033;margin:0}.half{background:rgba(255,0,0,.5)}.panel{background:#0f0f0f}
.light-button{color:#0f0f0f;background:#f1f1f1}@media (min-width:1px){.wide{color:#f03}}:root{--t1a:#0f0f0f;--t2b:#0f0f0f}.named{background-color:var(--t1a)}.both{background:var(--t2b)}.words{color:var(--t2b)}.long{color:#ff00334d}`;
const BODY = `<div class="badge">Live</div><div class="panel">Panel</div><button class="light-button">Subscribe</button>
<div class="named">A</div><div class="both">B</div><div class="wide">Wide</div><video></video><div style="height:3000px"></div>`;
const SETTINGS = '<ytm-settings><ytm-setting-category-collection-renderer><p>Account</p></ytm-setting-category-collection-renderer></ytm-settings>';

(async () => {
    const browser = await chromium.launch();
    const context = await browser.newContext({ viewport: { width: 400, height: 800 }, hasTouch: true, isMobile: true });
    await context.route('**/*', route => {
        const url = new URL(route.request().url());
        if (url.pathname.endsWith('.css')) return route.fulfill({ contentType: 'text/css', body: CSS });
        return route.fulfill({ contentType: 'text/html', body: PAGE(url.pathname === '/select_site' ? SETTINGS : BODY) });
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
    const page = await context.newPage();
    const errors = [];
    page.on('pageerror', error => errors.push(String(error)));
    const open = async path => {
        await page.goto('https://m.youtube.com' + path);
        await page.addStyleTag({ content: read('dark.css') });
        for (const name of ['settings.js', 'home-refresh.js']) await page.evaluate(read(name));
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

    assert.deepEqual(errors, []);
    await browser.close();
    console.log('PASS: language, black theme, accent color, update dot, fade, refresh and settings buttons on the page.');
})().catch(error => { console.error('FAIL:', error); process.exit(1); });
