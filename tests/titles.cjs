// The original titles on a small copy of YouTube's lists and its player: node tests/titles.cjs
const { chromium } = require('playwright');
const { readFileSync } = require('fs');
const { join } = require('path');
const assert = require('assert');
const DIR = join(__dirname, '../app/src/main/assets/appearance'), read = name => readFileSync(join(DIR, name), 'utf8');

const id = n => 'video' + String(n).padStart(6, '0');
const item = (n, more = '') => `<ytm-media-item style="display:block;height:150px"><a class="pic" href="/watch?v=${id(n)}${more}">3:21</a><div class="media-item-metadata"><a href="/watch?v=${id(n)}${more}"><h3 class="media-item-headline"><span class="ytAttributedStringHost" role="text" aria-label="Título ${n} de Alguien 5 minutos">Título ${n}</span></h3><div>Alguien</div></a></div></ytm-media-item>`;
const SHORT = `<ytm-shorts-lockup-view-model style="display:block;height:200px"><a href="/shorts/${id(90)}"><h3 class="shortsLockupViewModelHostMetadataTitle"><span class="ytAttributedStringHost">Título 90</span></h3></a><h3 class="shortsLockupViewModelHostOutsideMetadataTitle shortsLockupViewModelHostOutsideMetadataTitleHasInlineMetadata"><a href="/shorts/${id(90)}"><span class="ytAttributedStringHost">Canal</span></a></h3></ytm-shorts-lockup-view-model>`;
const LIST = SHORT + item(1) + item(2) + item(3, '&list=RDmix') + item(4, '&list=PLlist&index=4') + item(5) + Array.from({ length: 30 }, (_, i) => item(i + 10)).join('');
const PAGE = body => `<!doctype html><html lang="es"><meta charset="utf-8"><meta name="viewport" content="width=device-width"><body style="margin:0"><ytm-app><div class="page-container">${body}</div></ytm-app>
<script>window.yt = { id: '${id(7)}' }; const player = document.createElement('div'); player.id = 'movie_player';
player.getVideoData = () => ({ video_id: yt.id, title: 'Título ' + Number(yt.id.slice(5)) });
player.getPlayerResponse = () => ({ videoDetails: { videoId: yt.id, title: 'Title ' + Number(yt.id.slice(5)) } });
if (location.pathname === '/watch') document.body.append(player);</script></body></html>`;

(async () => {
    const browser = await chromium.launch(), context = await browser.newContext({ viewport: { width: 400, height: 800 }, hasTouch: true, isMobile: true });
    const asked = [];
    let status = 200, open = 0, most = 0;
    await context.route('**/*', async route => {
        const request = route.request(), url = new URL(request.url());
        if (url.pathname === '/oembed') {
            const video = new URL(url.searchParams.get('url')).searchParams.get('v'), n = Number(video.slice(5));
            assert.equal(url.host, 'www.youtube.com');
            assert(!request.headers().cookie && !request.headers().referer, 'The account goes with it');
            asked.push(n);
            most = Math.max(most, ++open);
            await new Promise(done => setTimeout(done, 30));
            open--;
            const answer = n === 5 ? 401 : status;
            return route.fulfill({ status: answer, headers: { 'access-control-allow-origin': '*' }, contentType: 'application/json', body: answer === 200 ? JSON.stringify({ title: n === 2 ? 'Título 2' : `Title ${n}` }) : 'Unauthorized' });
        }
        const watch = url.pathname === '/watch';
        return route.fulfill({ contentType: 'text/html', body: PAGE(watch ? `<ytm-watch><h2 class="ytVideoMetadataViewModelTitle"><span class="ytAttributedStringHost">Título 7</span></h2></ytm-watch>` : LIST) });
    });
    await context.addInitScript(() => {
        const heard = [];
        window.app = { told: [], send: message => heard.forEach(listener => listener(message)) };
        window.browser = { runtime: { sendNativeMessage: async () => {}, connectNative: () => ({ onMessage: { addListener: f => heard.push(f) }, onDisconnect: { addListener() {} }, postMessage: m => window.app.told.push(m), disconnect() {} }) } };
    });
    for (const name of ['app-link.js', 'choices.js']) await context.addInitScript(read(name));
    const page = await context.newPage(), errors = [];
    page.on('pageerror', error => errors.push(String(error)));
    const go = async path => { await page.goto('https://m.youtube.com' + path); await page.evaluate(read('titles.js')); };
    const choose = on => page.evaluate(on => window.app.send({ type: 'choices', originalTitles: on }), on);
    const titles = () => page.evaluate(() => [...document.querySelectorAll('h2, h3')].slice(0, 7).map(head => head.textContent));
    const settle = () => page.waitForTimeout(500);

    await go('/results');
    await settle();
    // A mix has a title of its own, and a video that says nothing keeps what it had.
    const written = ['Title 90', 'Canal', 'Title 1', 'Título 2', 'Título 3', 'Title 4', 'Título 5'];
    assert.deepEqual(await titles(), written);
    assert.equal(await page.getAttribute('a:not(.pic) h3 [aria-label^="Tit"]', 'aria-label'), 'Title 1 de Alguien 5 minutos');
    assert(asked.length <= 6 && !asked.includes(3) && !asked.includes(20), 'It asks for what nobody sees: ' + asked);
    // More of the list, a few at a time.
    await page.evaluate(() => scrollTo(0, 2600));
    await settle();
    assert(await page.evaluate(() => [...document.querySelectorAll('h3')].filter(h => { const b = h.getBoundingClientRect(); return b.top > 0 && b.bottom < innerHeight; }).every(h => /^Title/.test(h.textContent))), 'A title on the screen is still translated');
    assert(asked.length < 16 && most <= 4, 'Too much at once: ' + [asked.length, most]);
    assert.equal(new Set(asked).size, asked.length, 'It asks twice: ' + asked);
    // YouTube uses the place again for another video, and draws the same one again.
    await page.evaluate(() => { scrollTo(0, 0); const [first] = document.querySelectorAll('ytm-media-item'); for (const a of first.querySelectorAll('a')) a.href = '/watch?v=video000008'; const name = first.querySelector('h3 span'); name.firstChild.data = 'Título 8'; name.setAttribute('aria-label', 'Título 8 de Alguien'); });
    await settle();
    assert.equal((await titles())[2], 'Title 8');
    await page.evaluate(() => { document.querySelector('ytm-media-item h3 span').firstChild.data = 'Título 8'; });
    await settle();
    assert.equal((await titles())[2], 'Title 8');
    // Off: as YouTube has them. On again: without a question.
    await choose(false);
    await settle();
    assert.deepEqual(await titles(), ['Título 90', 'Canal', 'Título 8', 'Título 2', 'Título 3', 'Título 4', 'Título 5']);
    assert.equal(await page.getAttribute('ytm-media-item h3 [aria-label]', 'aria-label'), 'Título 8 de Alguien');
    const before = asked.length;
    await page.evaluate(() => document.body.append(document.createElement('p')));
    await settle();
    assert.equal((await titles())[0], 'Título 90', 'It works although it is off');
    await choose(true);
    await settle();
    assert.equal((await titles())[0], 'Title 90');
    assert.equal(asked.length, before, 'It forgot what it knew');
    // Kept for the next page.
    await go('/results');
    await settle();
    assert.deepEqual([await titles(), asked.length], [written, before], 'Not kept');

    // An open video: its player knows, the app hears both titles once, and nothing is asked.
    await go('/watch?v=' + id(7));
    await settle();
    assert.deepEqual(await titles(), ['Title 7']);
    const told = () => page.evaluate(() => window.app.told.filter(m => m.titles).map(m => m.titles));
    assert.deepEqual(await told(), [{ was: 'Título 7', now: 'Title 7' }]);
    await choose(false);
    await settle();
    assert.deepEqual([await titles(), (await told()).at(-1)], [['Título 7'], { was: '', now: '' }]);
    assert.equal(asked.length, before);

    // YouTube does not answer: it is left alone for a while.
    await page.evaluate(() => localStorage.clear());
    status = 429;
    await go('/results');
    await page.evaluate(() => localStorage.clear());
    await choose(true);
    await settle();
    await page.evaluate(() => document.body.append(document.createElement('p')));
    await settle();
    assert(asked.length - before <= 6, 'It keeps asking: ' + (asked.length - before));
    assert.deepEqual(errors, []);
    await browser.close();
    console.log('PASS: original titles in lists, on the video and for the lock screen, each asked for once.');
})().catch(error => { console.error(error); process.exit(1); });
