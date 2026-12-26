// Home and a search stay as they were while a video is open, and only a finger that pulls Home down brings new videos,
// on a small copy of what YouTube does with its lists: node tests/lists.cjs
const { chromium } = require('playwright');
const { readFileSync } = require('fs');
const { join } = require('path');
const assert = require('assert');

const read = name => readFileSync(join(__dirname, '../app/src/main/assets/appearance', name), 'utf8');
const PAGE = `<!doctype html><html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width, initial-scale=1"><style>body{margin:0}.page-container a{display:block;height:200px}</style></head><body>
<ytm-app><ytm-mobile-topbar-renderer><a class="mobile-topbar-header-endpoint" href="/">YouTube</a></ytm-mobile-topbar-renderer><div class="page-container"></div>
<ytm-pivot-bar-renderer style="position:fixed;bottom:0"><ytm-pivot-bar-item-renderer><a class="home" href="/">Home</a></ytm-pivot-bar-item-renderer></ytm-pivot-bar-renderer></ytm-app><script>(() => {
const page = document.querySelector('.page-container'), store = new Map();
const nameOf = path => ({ '/': 'FEwhat_to_watch', '/gaming': 'gaming', '/results?q=cats': 'search' })[path] || path;
window.asked = [];
// As YouTube does: a page starts at its top.
history.scrollRestoration = 'manual';
function keep(path, answer) {
    const age = answer.responseContext.maxAgeSeconds;
    if (!(age > 0)) return;
    const timer = setTimeout(() => store.delete(nameOf(path)), age * 1000);
    store.set(nameOf(path), { entryData: { innertubeResponse: answer, expireTimestampMs: String(Date.now() + age * 1000) }, timer });
}
let grid;
function show(answer) {
    page.innerHTML = '<ytm-browse></ytm-browse>';
    grid = answer.contents.sectionListRenderer?.contents || answer.contents.singleColumnBrowseResultsRenderer.tabs[0].tabRenderer.content.richGridRenderer.contents;
    add(grid);
    scrollTo(0, 0);
}
const add = items => { for (const { v } of items) if (v) page.firstChild.insertAdjacentHTML('beforeend', '<a href="/watch?v=' + v + '">' + v + '</a>'); };
const ask = async (what, path) => { asked.push(what + ' ' + path); return (await fetch('/api?what=' + what + '&path=' + encodeURIComponent(path))).json(); };
window.more = async (what = 'more') => { const { onResponseReceivedActions: [one] } = await ask(what, here()); if (one.reloadContinuationItemsCommand) page.firstChild.replaceChildren(); add(Object.values(one)[0].continuationItems); };
const here = () => location.pathname + location.search;
function whole(path) {
    asked.push('page ' + path);
    return new Promise(done => { const x = new XMLHttpRequest(); x.open('GET', location.origin + path + (path.includes('?') ? '&' : '?') + 'pbj=1'); x.setRequestHeader('x-youtube-client-name', '2'); x.onload = () => done(JSON.parse(x.responseText).response); x.send(); });
}
async function go(path, state) {
    if (path.startsWith('/watch')) { page.innerHTML = '<ytm-watch>Video<div style="height:900px"></div></ytm-watch>'; scrollTo(0, 0); return; }
    const found = store.get(nameOf(path))?.entryData;
    if (state?.whole) { show(await whole(path)); return; }
    if (found && Number(found.expireTimestampMs) > Date.now()) { show(found.innertubeResponse); return; }
    const answer = await ask('list', path);
    keep(path, answer);
    show(answer);
}
addEventListener('popstate', event => go(here(), event.state));
addEventListener('click', event => {
    const link = event.target.closest('a[href]');
    if (!link) return;
    event.preventDefault();
    const path = link.getAttribute('href'), state = { whole: link.hidden };
    history[path === here() ? 'replaceState' : 'pushState'](state, '', path);
    go(path, state);
});
const first = JSON.parse(ANSWER);
keep(here(), first);
show(first);
})();</script></body></html>`;

(async () => {
    const browser = await chromium.launch();
    const context = await browser.newContext({ viewport: { width: 400, height: 800 }, hasTouch: true, isMobile: true });
    let number = 0;
    const videos = () => { number++; return [...Array(10)].map((_, i) => ({ v: `n${number}-${i}` })); };
    const next = () => ({ continuationItemRenderer: { token: number } });
    const list = path => {
        const contents = [...videos(), next()], search = path.startsWith('/results');
        const id = search ? 'other' : path === '/' ? 'FEwhat_to_watch' : 'UCgaming';
        return {
            responseContext: { maxAgeSeconds: path === '/gaming' ? 300 : 0, serviceTrackingParams: [{ params: [{ key: 'browse_id', value: id }] }] },
            ...search && { estimatedResults: '10' },
            contents: search ? { sectionListRenderer: { contents } } : { singleColumnBrowseResultsRenderer: { tabs: [{ tabRenderer: { content: { richGridRenderer: { contents } } } }] } }
        };
    };
    await context.route('**/*', route => {
        const { pathname, searchParams, search } = new URL(route.request().url()), json = body => route.fulfill({ contentType: 'application/json', body: JSON.stringify(body) });
        if (pathname === '/api') {
            const what = searchParams.get('what');
            if (what === 'list') return json(list(searchParams.get('path')));
            const continuationItems = [...videos(), next()];
            return json({ responseContext: {}, onResponseReceivedActions: [what === 'more' ? { appendContinuationItemsAction: { continuationItems } } : { reloadContinuationItemsCommand: { continuationItems } }] });
        }
        if (searchParams.has('pbj')) return json({ page: 'browse', url: pathname, response: list(pathname) });
        return route.fulfill({ contentType: 'text/html', body: PAGE.replace('ANSWER', () => JSON.stringify(JSON.stringify(list(pathname + search)))) });
    });
    for (const name of ['player-hook.js', 'lists.js']) await context.addInitScript(read(name));

    async function start(path) {
        const page = await context.newPage(), errors = [];
        page.setDefaultTimeout(5000);
        page.on('pageerror', error => errors.push(String(error)));
        await page.goto('https://m.youtube.com' + path);
        await page.evaluate(() => { window.onlytubePage = { mini: true }; });
        await page.evaluate(read('home-refresh.js'));
        const t = {
            page, errors,
            shown: () => page.evaluate(() => [...document.querySelectorAll('.page-container ytm-browse a')].map(a => a.textContent)),
            top: () => page.evaluate(() => Math.round(scrollY)),
            asked: () => page.evaluate(() => asked.splice(0)),
            link: (href, hidden = false) => page.evaluate(([href, hidden]) => { const a = document.createElement('a'); a.href = href; a.hidden = hidden; document.body.append(a); a.click(); a.remove(); }, [href, hidden]),
            async down(top) { await page.evaluate(top => { scrollTo(0, top); }, top); await page.waitForTimeout(60); },
            /** A tap by hand on the video that is in the middle of the screen. */
            async watch() { await page.touchscreen.tap(200, 400); await page.waitForSelector('ytm-watch'); },
            async back() { await page.evaluate(() => history.back()); await page.waitForSelector('ytm-browse'); await page.waitForTimeout(700); },
            async pull() {
                const cdp = await context.newCDPSession(page), touch = (type, y) => cdp.send('Input.dispatchTouchEvent', { type, touchPoints: type === 'touchEnd' ? [] : [{ x: 200, y }] });
                await touch('touchStart', 250);
                for (let y = 250; y <= 420; y += 17) await touch('touchMove', y);
                await touch('touchEnd');
                await page.waitForTimeout(400);
            },
            async same(before, top, what) { assert.deepEqual([await t.shown(), await t.top(), await t.asked()], [before, top, []], what); }
        };
        return t;
    }
    const tests = {
        async 'Home stays as it was, with all that was loaded'() {
            const t = await start('/');
            await t.page.evaluate(() => more());
            await t.page.evaluate(() => more());
            const before = await t.shown();
            assert.equal(before.length, 30);
            await t.asked();
            for (const top of [3100, 700]) { await t.down(top); await t.watch(); await t.back(); await t.same(before, top, 'After a video'); }
            // The next ones come after those.
            await t.page.evaluate(() => more());
            const further = await t.shown();
            assert.deepEqual([further.length, further.slice(0, 30)], [40, before]);
            await t.asked();
            // From the video on to another list, and back past both.
            await t.down(5000);
            await t.watch();
            await t.link('/gaming');
            await t.page.waitForSelector('ytm-browse');
            assert.deepEqual(await t.asked(), ['list /gaming']);
            await t.page.evaluate(() => history.go(-2));
            await t.page.waitForTimeout(800);
            await t.same(further, 5000, 'After a video and a channel');
            return t;
        },
        async 'pulling Home down brings new videos, which then stay'() {
            const t = await start('/');
            const before = await t.shown();
            await t.pull();
            assert.deepEqual(await t.asked(), ['page /'], 'Nothing new was asked for');
            const after = await t.shown();
            assert(after.length === 10 && !after.some(v => before.includes(v)), 'The old videos are back');
            await t.page.evaluate(() => more());
            const all = await t.shown();
            await t.asked();
            await t.down(1500);
            await t.watch();
            await t.page.evaluate(() => history.back());
            await t.page.waitForSelector('ytm-browse');
            await t.page.waitForTimeout(700);
            // The copy that is kept is asked for, but not YouTube.
            assert.deepEqual([await t.shown(), await t.top()], [all, 1500]);
            await t.down(0);
            await t.asked();
            await t.pull();
            assert.deepEqual(await t.asked(), ['page /']);
            assert(!(await t.shown()).some(v => all.includes(v)), 'The second pull brings nothing new');
            return t;
        },
        async 'a search, and a list that YouTube keeps itself'() {
            for (const path of ['/results?q=cats', '/gaming']) {
                const t = await start(path), before = await t.shown();
                await t.down(900);
                await t.watch();
                await t.back();
                await t.same(before, 900, path);
                assert.deepEqual(t.errors, []);
                await t.page.close();
            }
            return start('/');
        },
        async 'a finger ends the way back to the place'() {
            const t = await start('/');
            await t.down(900);
            await t.watch();
            await t.page.evaluate(() => { history.back(); });
            await t.page.waitForFunction(() => document.querySelector('ytm-browse') && scrollY === 900);
            await t.page.evaluate(() => { window.dispatchEvent(new Event('touchstart')); scrollTo(0, 200); });
            await t.page.waitForTimeout(300);
            assert.equal(await t.top(), 200, 'The page holds on to its place');
            return t;
        },
        async 'new videos for a tap on Home, and other topics are not mixed in'() {
            const t = await start('/');
            const before = await t.shown();
            await t.link('/gaming');
            await t.page.waitForTimeout(200);
            await t.asked();
            await t.page.click('.home');
            await t.page.waitForTimeout(300);
            assert.deepEqual(await t.asked(), ['list /']);
            const now = await t.shown();
            assert(!now.some(v => before.includes(v)));
            await t.page.evaluate(() => more('topic'));
            await t.page.evaluate(() => more());
            await t.down(300);
            await t.watch();
            await t.back();
            // All of Home, from its top: the place was one among the videos of the topic.
            assert.deepEqual([await t.shown(), await t.top()], [now, 0]);
            return t;
        }
    };
    const results = await Promise.all(Object.entries(tests).map(async ([name, test]) => {
        try { const t = await test(); assert.deepEqual(t.errors, []); console.log('PASS ' + name); return true; }
        catch (error) { console.log('FAIL ' + name + '\n' + error.stack.split('\n').slice(0, 40).join('\n')); return false; }
    }));
    await browser.close();
    if (results.includes(false)) process.exit(1);
})().catch(error => { console.error(error); process.exit(1); });
