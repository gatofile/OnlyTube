// Leaving a video. Its player goes to a corner and plays on, until the cross ends it or another video opens. When that is
// off in the settings, it falls away. The way there is the same from a swipe down, the back gesture and a tapped link.
(() => {
    'use strict';
    const page = globalThis.onlytubePage, motion = page?.motion, choices = page?.choices;
    if (!motion || !choices) return;
    const HELD = 'data-onlytube-held', KEPT = 'data-onlytube-kept', PLACE = '#player', AROUND = '#player-container-id', PLAYER = '.html5-video-player';
    const { boxOf, moves } = motion;
    // Slower at the start than the rest of the app: the video goes a long way. After a swipe it is already on its way.
    const TRAVEL = 'cubic-bezier(.3, .1, .1, 1)', THROWN = 'cubic-bezier(.2, .5, .2, 1)', FALL = 'cubic-bezier(.35, .1, .7, 1)';
    const watching = () => /^\/(?:watch|live)\b/.test(location.pathname), shorts = () => /^\/shorts\b/.test(location.pathname);
    const idOf = address => { try { const { pathname, searchParams } = new URL(address, location.href); return searchParams.get('v') || /^\/live\/([\w-]+)/.exec(pathname)?.[1] || null; } catch (_) { return null; } };
    const plain = box => box && { left: box.left, top: box.top, width: box.width, height: box.height };
    const wait = time => new Promise(done => setTimeout(done, time));

    let held = null, seen = null, resume = null, leavingBy = 0;
    /** YouTube's player with its own functions, which Firefox keeps apart from extensions. */
    const functionsOf = element => element.wrappedJSObject || element;
    function ask(element, name, ...given) {
        const before = element.getAttribute(HELD);
        element.setAttribute(HELD, 'open');
        try {
            const own = functionsOf(element);
            if (typeof own[name] !== 'function') return false;
            own[name](...given);
            return true;
        } catch (_) { return false; }
        finally { if (before === null) element.removeAttribute(HELD); else element.setAttribute(HELD, before); }
    }
    function move(element, to) {
        try { if (to.moveBefore && to.isConnected && element.isConnected) { to.moveBefore(element, null); return; } } catch (_) { /* The usual way. */ }
        to.append(element);
    }
    /** What is known of the video while its page is there. */
    function remember() {
        if (!watching() || held && !held.falls) return;
        const id = idOf(location.href);
        if (id) seen = { id, address: location.href, box: plain(boxOf(document.querySelector(PLACE + ' ' + PLAYER))) || (seen?.id === id ? seen.box : null) };
    }

    // The corner.
    function bottom() {
        const bar = document.querySelector('ytm-pivot-bar-renderer')?.getBoundingClientRect();
        return 12 + (bar?.height > 0 && bar.top > innerHeight / 2 && bar.top < innerHeight ? innerHeight - bar.top : 0);
    }
    function corner(ratio) {
        let width = Math.min(240, innerWidth * .5), height = width / ratio;
        if (ratio < 1) { height = Math.min(230, innerHeight * .3); width = Math.max(112, height * ratio); }
        return { left: choices.miniLeft ? 12 : innerWidth - 12 - width, top: innerHeight - bottom() - height, width, height };
    }
    function put(box, at) { for (const side of ['left', 'top', 'width', 'height']) box.style[side] = at[side] + 'px'; }
    function settle() { if (held && !held.falls && !held.opens && !page.small) put(held.box, corner(held.ratio)); }
    const between = (from, to) => `translate(${from.left - to.left}px, ${from.top - to.top}px) scale(${from.width / to.width}, ${from.height / to.height})`;
    /** The picture in the player, without the black beside it. */
    function pictureIn(box, ratio) {
        const width = Math.min(box.width, box.height * ratio), height = width / ratio;
        return { left: box.left + (box.width - width) / 2, top: box.top + (box.height - height) / 2, width, height };
    }
    // YouTube must not take what this player says for something about the page that is open.
    const QUIET = ['player-state-change', 'player-ad-state-change', 'player-detailed-error', 'player-error', 'on-play-autonav-video', 'on-play-previous-autonav-video',
        'player-fullscreen-change', 'player-fullscreen-toggled', 'player-dom-paused', 'yt-show-toast', 'yt-innertube-command', 'yt-update-c3-companion', 'video-data-change',
        'video-progress', 'local-media-change', 'click', 'touchstart', 'touchmove', 'touchend', 'touchcancel', 'pointerdown', 'pointerup', 'mousedown', 'mouseup', 'contextmenu'];
    const SVG = 'http://www.w3.org/2000/svg';
    function button(name, shape, use) {
        const made = document.createElement('button'), svg = document.createElementNS(SVG, 'svg'), path = document.createElementNS(SVG, 'path');
        made.type = 'button';
        made.id = 'onlytube-mini-' + name;
        svg.setAttribute('viewBox', '0 0 24 24');
        svg.setAttribute('aria-hidden', 'true');
        path.setAttribute('d', shape);
        svg.append(path);
        made.append(svg);
        made.addEventListener('click', event => { event.preventDefault(); if (event.isTrusted) use(); });
        return made;
    }
    const PLAY = 'M8 5v14l11-7Z', PAUSE = 'M7 5h3.5v14H7ZM13.5 5H17v14h-3.5Z';
    function label() {
        if (!held?.controls) return;
        const { open, play, end } = held.controls, runs = !held.video.paused && !held.video.ended;
        open.setAttribute('aria-label', page.say('Open video'));
        end.setAttribute('aria-label', page.say('Close'));
        play.setAttribute('aria-label', page.say(runs ? 'Pause' : 'Play'));
        play.querySelector('path').setAttribute('d', runs ? PAUSE : PLAY);
    }
    function addControls() {
        const { video, box } = held, line = document.createElement('i');
        const open = button('open', '', expand), end = button('close', 'M6 6l12 12M18 6 6 18', close);
        const play = button('play', PAUSE, () => {
            const { element } = held;
            if (video.paused || video.ended) { if (!ask(element, 'playVideo')) video.play().catch(() => {}); }
            else if (!ask(element, 'pauseVideo')) video.pause();
        });
        line.id = 'onlytube-mini-line';
        held.controls = { open, play, end };
        box.append(open, play, end, line);
        followFinger(held);
        const passed = () => { line.style.transform = `scaleX(${video.duration > 0 && Number.isFinite(video.duration) ? Math.min(1, video.currentTime / video.duration) : 0})`; };
        for (const type of ['play', 'pause', 'ended', 'timeupdate', 'loadedmetadata']) video.addEventListener(type, () => {
            if (held?.video !== video) return;
            if (type !== 'timeupdate') label();
            passed();
        }, { signal: held.over.signal });
        video.addEventListener('resize', () => {
            if (held?.video !== video || !(video.videoWidth > 0)) return;
            held.ratio = video.videoWidth / video.videoHeight;
            settle();
        }, { signal: held.over.signal });
        label();
        passed();
    }

    /** The page of the video is gone, or about to be: the player leaves it before YouTube stops it. */
    function leave(thrown = false) {
        const { id, address, box: last } = seen || {};
        if (held || !id || page.small) return;
        seen = null;
        const element = document.querySelector(PLACE + ' ' + PLAYER) || document.getElementById('movie_player');
        if (!element || shorts()) { dropDrag(); return; }
        const video = element.querySelector('video'), from = plain(boxOf(element)) || last || plain(motion.placeOfPlayer());
        const plays = !!video && !video.ended && !video.error && (video.readyState > 1 || video.currentTime > 0), stays = choices.mini && plays, animated = moves() && !!from;
        if (!stays && !animated) { dropDrag(); return; }
        const ratio = video?.videoWidth > 0 ? video.videoWidth / video.videoHeight : 16 / 9, box = document.createElement('div');
        box.id = 'onlytube-mini';
        for (const type of QUIET) box.addEventListener(type, event => event.stopPropagation());
        element.setAttribute(HELD, '');
        document.dispatchEvent(new Event('onlytube-held'));
        held = { element, video, box, id, address, ratio, destroy: false, falls: !stays, opens: false, early: watching(), since: performance.now(), way: null, asked: false, over: new AbortController() };
        put(box, stays ? corner(ratio) : from);
        document.body.append(box);
        move(element, box);
        dropDrag();
        page.mini = stays ? { id, element } : null;
        if (stays) {
            addControls();
            if (held.early) setTimeout((mine => () => {
                // The other page did not come.
                if (held !== mine || !mine.early || !watching() || mine.id !== idOf(location.href)) return;
                release();
                ask(element, 'playVideo');
            })(held), 8000);
            if (animated) {
                box.toggleAttribute('data-moving', true);
                held.way = box.animate([{ transform: between(pictureIn(from, ratio), corner(ratio)) }, { transform: 'none' }], { duration: 420, easing: thrown ? THROWN : TRAVEL });
                held.way.finished.catch(() => {}).then(() => box.removeAttribute('data-moving'));
            }
            for (const change of page.changes) change();
        } else fall(held, from);
    }
    /** Down and out of the screen. */
    async function fall(mine, from) {
        const { box, element, video } = mine;
        box.toggleAttribute('data-moving', true);
        if (video && !video.paused && !ask(element, 'pauseVideo')) video.pause();
        const size = .72, to = `translate(${from.width * (1 - size) / 2}px, ${innerHeight - from.top}px) scale(${size})`;
        mine.way = box.animate([{ transform: 'none', opacity: 1 }, { opacity: 1, offset: .45 }, { transform: to, opacity: 0 }], { duration: 340, easing: FALL, fill: 'both' });
        await Promise.race([mine.way.finished.catch(() => {}), wait(800)]);
        // Its page may still be there.
        for (let i = 0; i < 60 && held === mine && mine.early && watching(); i++) await wait(50);
        if (held === mine) release();
    }
    /** The page that is left goes out while the video is on its way, and the next one finds everything as it was. */
    function fadePage() {
        const fades = parts().filter(Boolean).map(part => part.animate([{ opacity: getComputedStyle(part).opacity }, { opacity: 0 }], { duration: 160, easing: 'linear', fill: 'both' }));
        const end = performance.now() + 3000;
        (function check() {
            if (performance.now() < end && (watching() ? held : boxOf(document.querySelector('ytm-watch')))) { setTimeout(check, 30); return; }
            for (const fade of fades) fade.cancel();
        })();
    }
    /** The movement is handed to the phone's graphics before YouTube gets to work on the next page, which takes all of the page's time. */
    async function begun(way) {
        await Promise.race([way?.ready.catch(() => {}), wait(120)]);
        await Promise.race([motion.frame().then(motion.frame), wait(120)]);
    }
    /** YouTube gets its player back as it would have left it: stopped, or taken apart when it asked for that. */
    function release() {
        if (!held) return;
        const { element, video, box, destroy, over } = held, place = document.querySelector(PLACE);
        held = null;
        page.mini = null;
        over.abort();
        try { video?.pause(); } catch (_) { /* It is stopped below. */ }
        const back = !destroy && place && !place.querySelector(PLAYER);
        ask(element, back ? 'stopVideo' : 'destroy');
        element.removeAttribute(HELD);
        if (back) move(element, place); else element.remove();
        box.remove();
        for (const change of page.changes) change();
    }
    let kept = null;
    function letLoad() { kept?.element.removeAttribute(KEPT); kept = null; }
    /** The page of the video is there again: the player goes back into it and plays on. */
    function giveBack() {
        const { element, box, over, id } = held, place = document.querySelector(PLACE);
        held = null;
        // YouTube's page may ask for it later still.
        kept = { element, id };
        element.setAttribute(KEPT, '');
        setTimeout(mine => { if (kept === mine) letLoad(); }, 10000, kept);
        page.mini = null;
        resume = null;
        over.abort();
        move(element, place);
        element.removeAttribute(HELD);
        box.remove();
        document.dispatchEvent(new Event('onlytube-returned'));
        // YouTube's player measures its place then.
        window.dispatchEvent(new Event('resize'));
        for (const change of page.changes) change();
    }
    function close() {
        if (!held || held.closes) return;
        const mine = held;
        mine.closes = true;
        if (!ask(mine.element, 'pauseVideo')) mine.video.pause();
        if (!moves()) { release(); return; }
        motion.run(mine.box, [{ transformOrigin: '50% 50%', transform: 'none', opacity: 1 }, { transformOrigin: '50% 50%', transform: 'scale(.6)', opacity: 0 }], 170, 'ease-in').then(() => { if (held === mine) release(); });
    }

    // A finger on the small player. Down, or out at the side where it is, takes it away like the cross; up opens the video.
    const SLACK = 10, FLICK = .3;
    function followFinger(mine) {
        const { box } = mine, listen = (type, use, passive) => box.addEventListener(type, event => { if (event.isTrusted) use(event); }, { passive });
        let hand = null;
        const out = () => choices.miniLeft ? -1 : 1;
        const place = (x, y) => { box.style.transform = x || y ? `translate(${x}px, ${y}px)` : ''; };
        function back() {
            const from = box.style.transform;
            hand = null;
            place(0, 0);
            if (from && moves()) box.animate([{ transform: from }, { transform: 'none' }], { duration: 220, easing: THROWN });
        }
        listen('touchstart', event => {
            if (hand?.way) back();
            const [finger] = event.touches;
            hand = event.touches.length === 1 && !mine.opens && !mine.closes ? { id: finger.identifier, x: finger.clientX, y: finger.clientY, way: null, far: 0, path: [[performance.now(), 0]] } : null;
        }, true);
        listen('touchmove', event => {
            if (!hand || held !== mine || mine.opens || mine.closes) return;
            const finger = [...event.touches].find(({ identifier }) => identifier === hand.id);
            if (!finger || event.touches.length > 1) { back(); return; }
            const right = finger.clientX - hand.x, down = finger.clientY - hand.y;
            if (!hand.way) {
                if (Math.hypot(right, down) < SLACK) return;
                hand.way = Math.abs(right) > Math.abs(down) ? 'side' : down > 0 ? 'down' : 'up';
            }
            event.preventDefault();
            // How far it is on its way. The other way it hardly moves.
            const far = hand.far = hand.way === 'side' ? right * out() : hand.way === 'down' ? down : -down;
            const shown = far > 0 ? Math.max(0, far - SLACK) : far * .15;
            if (hand.way === 'side') place(shown * out(), 0); else place(0, hand.way === 'down' ? shown : -shown);
            hand.path.push([performance.now(), far]);
            hand.path = hand.path.filter(([time]) => performance.now() - time < 120);
        }, false);
        listen('touchend', event => {
            if (!hand?.way) { hand = null; return; }
            // No tap on the button below the finger.
            event.preventDefault();
            const { way, far, path } = hand, [time, from] = path[0] || [0, 0], [lastTime, last] = path.at(-1) || [0, 0];
            const speed = lastTime > time && performance.now() - lastTime < 80 ? (last - from) / (lastTime - time) : 0;
            const enough = way === 'side' ? box.offsetWidth * .4 : Math.min(70, box.offsetHeight * .5);
            if (held !== mine || mine.opens || mine.closes || !(far > enough && speed > -.2 || far > 20 && speed > FLICK)) { back(); return; }
            hand = null;
            if (way === 'up') expand(); else throwOut(mine, way === 'side' ? out() : 0, speed);
        }, false);
        listen('touchcancel', () => { if (hand?.way) back(); hand = null; }, true);
    }
    /** Out of the screen, from where the finger let it go. */
    function throwOut(mine, side, speed) {
        const { box, element, video } = mine, at = box.getBoundingClientRect(), from = box.style.transform || 'none', edge = 20;
        mine.closes = true;
        if (!ask(element, 'pauseVideo')) video.pause();
        if (!moves()) { release(); return; }
        const left = side > 0 ? innerWidth - at.left + edge : side < 0 ? -at.right - edge : 0, down = side ? 0 : innerHeight - at.top + edge;
        const time = Math.min(260, Math.max(120, Math.abs(left || down) / Math.max(speed, .9)));
        const to = `translate(${left}px, ${down}px)` + (from === 'none' ? '' : ' ' + from);
        box.toggleAttribute('data-moving', true);
        motion.run(box, [{ transform: from }, { transform: to }], time, speed > FLICK ? 'linear' : 'ease-in').then(() => { if (held === mine) release(); });
    }

    // Back to the page of the video, at the same second. The small player grows into the place and stays until that one plays.
    function goTo(address) {
        const link = document.createElement('a');
        link.href = address;
        link.hidden = true;
        (document.querySelector('ytm-app') || document.body).append(link);
        link.click();
        link.remove();
    }
    function shrink({ box }, grown) {
        settle();
        const { transform } = getComputedStyle(box);
        grown?.cancel();
        if (transform === 'none' || !moves()) { box.removeAttribute('data-moving'); return; }
        box.animate([{ transform }, { transform: 'none' }], { duration: 420, easing: TRAVEL }).finished.catch(() => {}).then(() => box.removeAttribute('data-moving'));
    }
    async function expand() {
        const mine = held;
        if (!mine || mine.opens || mine.closes) return;
        // A finger may have moved it.
        const start = mine.box.style.transform || 'none';
        mine.opens = true;
        const { box, video, id, address } = mine, target = new URL(address, location.href), ended = video.ended || video.duration - video.currentTime < 2;
        const live = !Number.isFinite(video.duration);
        const time = ended || live ? 0 : Math.floor(video.currentTime);
        target.hash = '';
        target.searchParams.delete('start');
        if (time > 0) target.searchParams.set('t', time + 's'); else target.searchParams.delete('t');
        resume = live ? null : { id, at: Date.now(), time: () => ended ? 0 : mine.last ?? video.currentTime };
        const to = moves() ? motion.placeOfPlayer() : null, cover = to && motion.coverPage(to);
        mine.ends = ended;
        mine.asked = mine.arrived = false;
        const grown = to && box.animate([{ transform: start }, { transform: between(pictureIn(to, mine.ratio), corner(mine.ratio)) }], { duration: 380, easing: TRAVEL, fill: 'both' });
        box.style.removeProperty('transform');
        box.toggleAttribute('data-moving', true);
        if (grown) await begun(grown);
        if (held !== mine) { cover?.remove(); return; }
        // The page comes as it was, with the same videos below: lists.js.
        document.dispatchEvent(new Event('onlytube-reopen'));
        goTo(target.pathname + target.search);
        const here = () => watching() && idOf(location.href) === id, until = async (test, longest) => {
            const end = performance.now() + longest;
            while (held === mine && mine.opens && !test() && performance.now() < end) await wait(50);
            return test();
        };
        const arrived = mine.arrived = await until(here, 6000);
        if (held === mine && !(arrived && mine.opens)) {
            // The page did not come, or was left again: back to the corner.
            mine.opens = false;
            resume = null;
            shrink(mine, grown);
        } else if (held === mine) {
            // YouTube takes the same player again, or has made another one: the start of that takes this away, in the listener below.
            // It does not ask for a video that it takes for open still.
            const since = performance.now(), alone = () => !mine.destroy && document.querySelector(PLACE)?.offsetHeight > 0 && !document.querySelector(PLACE + ' ' + PLAYER);
            const ready = () => alone() && (mine.asked || !ended && performance.now() - since > 350);
            await Promise.all([(async () => {
                // YouTube leaves the page empty at times. The same link again fills it.
                for (let i = 0; i < 3 && !(await until(ready, i ? 5000 : 2500)) && held === mine && mine.opens && !document.querySelector('ytm-watch'); i++) goTo(target.pathname + target.search);
                await until(ready, 5000);
            })(), grown && Promise.race([grown.finished.catch(() => {}), wait(800)])]);
            if (held === mine) {
                if (!mine.opens) { resume = null; shrink(mine, grown); }
                else if (alone() && !ended) giveBack(); else release();
            }
        }
        if (cover) {
            // The video is below it now.
            cover.style.clipPath = `inset(${to.height}px 0 0 0)`;
            await wait(arrived ? 250 : 0);
            cover.animate([{ opacity: 1 }, { opacity: 0 }], { duration: 180, fill: 'both' }).finished.catch(() => {}).then(() => cover.remove());
        }
    }
    window.addEventListener('playing', event => {
        const element = event.target.closest?.(PLAYER);
        if (!element || element === held?.element || !watching()) return;
        const from = resume;
        if (held) { held.last = held.video.currentTime; const { last } = held; release(); if (from) from.time = () => last; }
        // An advertisement comes first at times.
        if (!from || element.classList.contains('ad-showing')) return;
        resume = null;
        if (Date.now() - from.at > 30000 || from.id !== idOf(location.href)) return;
        const time = from.time();
        if (Math.abs(event.target.currentTime - time) > 3 && !ask(element, 'seekTo', time, true)) event.target.currentTime = time;
    }, true);

    // Where the page goes.
    function moved() {
        if (kept && idOf(location.href) !== kept.id) letLoad();
        if (watching()) {
            if (held && !((held.opens || held.early) && held.id === idOf(location.href))) release();
            remember();
        } else if (shorts()) { if (held) release(); leave(); seen = null; }
        else { leave(); if (held) { held.early = false; if (held.arrived) held.opens = false; } }
    }
    document.addEventListener('onlytube-moved', moved);
    window.addEventListener('popstate', moved, true);
    document.addEventListener('onlytube-asked', ({ detail }) => {
        if (!held) {
            if (!watching() || performance.now() - leavingBy < 8000) leave();
            return;
        }
        if (detail === 'destroy') { held.destroy = true; held.element.id = 'onlytube_player'; }
        // The page of a video wants its player.
        else if (detail === 'load' && watching()) {
            if (held.opens && !held.ends && held.id === idOf(location.href)) { held.asked = true; return; }
            held.last = held.video?.currentTime;
            const { last } = held;
            if (resume) resume.time = () => last;
            release();
        }
    });
    window.addEventListener('click', event => {
        remember();
        const link = event.target.closest?.('a[href]');
        leavingBy = link && watching() && !/^\/(?:watch|live|shorts)\b/.test(link.pathname) && link.origin === location.origin && !link.getAttribute('href').startsWith('#') ? performance.now() : -Infinity;
    }, true);

    /** From the page of a video to the last page that is none. */
    async function goAway(back) {
        if (held?.early && performance.now() - held.since < 1500) return;
        if (!held && moves()) {
            const { on, done } = drag || {};
            leave(!!(on && done));
            if (held) { const mine = held; fadePage(); await begun(mine.way); if (held !== mine || !watching()) return; }
        }
        const entries = (() => { try { return [...navigation.entries()]; } catch (_) { return []; } })(), now = (() => { try { return navigation.currentEntry.index; } catch (_) { return -1; } })();
        for (let i = now - 1; i >= 0; i--) {
            const { pathname, origin } = new URL(entries[i].url || 'about:blank');
            if (origin !== location.origin || /^\/(?:watch|live|shorts)\b/.test(pathname)) continue;
            // Loading a page again would end the video.
            if (entries[i].sameDocument || back) history.go(i - now); else goTo(entries[i].url);
            return;
        }
        if (back) history.back(); else goTo('/');
    }
    /** Android's back gesture, on the page of a video. */
    page.back = () => {
        // The box for a reply is no step in the history. Its first button is Cancel.
        const cancel = document.querySelector('#dialog-container dialog-layout:has(.YtmCommentReplyDialogRendererInput) .ytSpecDialogLayoutFooter button');
        if (cancel) { cancel.click(); return; }
        remember();
        let before = null;
        try { before = navigation.entries()[navigation.currentEntry.index - 1]?.url; } catch (_) { /* One page back. */ }
        // A menu or a panel is a step of its own.
        if (!watching() || location.hash.length > 1 || !before || idOf(before) === idOf(location.href)) history.back();
        else goAway(true);
    };

    // A finger pulls the video down.
    const NOT_HERE = 'input, [role="slider"], [class*="ProgressBar"], [class*="progress-bar"], [class*="scrubber"], .onlytube-ghost, bottom-sheet-container, [role="dialog"]';
    let drag = null, waiting = null;
    function letGo(target) {
        try { target.dispatchEvent(new TouchEvent('touchcancel', { bubbles: true, cancelable: true })); } catch (_) { /* It ends with the next touch. */ }
    }
    page.letGo = letGo;
    const parts = () => [document.querySelector(AROUND), document.querySelector('.page-container')];
    function dropDrag() {
        clearTimeout(waiting);
        waiting = null;
        if (drag?.on !== false) for (const part of parts()) for (const name of ['transform', 'transform-origin', 'opacity', 'transition']) part?.style.removeProperty(name);
        drag = null;
    }
    function show(down) {
        const [around, below] = parts(), { start } = drag, part = Math.min(1, Math.max(0, down) / (innerHeight * .6));
        const end = choices.mini ? corner(16 / 9) : { left: innerWidth * .1, top: innerHeight * .5, width: innerWidth * .8, height: innerWidth * .45 };
        const size = 1 + (end.width / start.width - 1) * part;
        drag.part = part;
        around.style.transformOrigin = `${start.originX}px ${start.originY}px`;
        around.style.transform = `translate(${(end.left - start.left) * part}px, ${(end.top - start.top) * part}px) scale(${size})`;
        if (below) below.style.opacity = String(1 - part * .85);
    }
    window.addEventListener('touchstart', event => {
        if (drag?.on) { if (event.touches.length > 1) return; dropDrag(); }
        drag = null;
        const [finger] = event.touches, target = event.target;
        if (!event.isTrusted || event.touches.length !== 1 || !watching() || page.fullscreen() || page.small || !(target instanceof Element) || target.closest(NOT_HERE)) return;
        const box = boxOf(document.querySelector(PLACE)) || boxOf(document.querySelector(AROUND + ' ' + PLAYER)), around = document.querySelector(AROUND)?.getBoundingClientRect();
        if (!box || !around || !target.closest(AROUND) && !target.closest('#player-control-container, #player-control-overlay')) return;
        drag = { id: finger.identifier, x: finger.clientX, y: finger.clientY, on: false, part: 0, target, path: [[performance.now(), finger.clientY]],
            start: { ...plain(box), originX: box.left - around.left, originY: box.top - around.top } };
    }, { capture: true, passive: true });
    document.addEventListener('fullscreenchange', dropDrag);
    window.addEventListener('touchmove', event => {
        if (!drag || drag.done || !event.isTrusted) return;
        const finger = [...event.touches].find(({ identifier }) => identifier === drag.id);
        if (!finger || event.touches.length > 1 && !drag.on) { dropDrag(); return; }
        const right = finger.clientX - drag.x, down = finger.clientY - drag.y;
        if (!drag.on) {
            if (down <= 0 || down < Math.abs(right)) { if (Math.hypot(right, down) > 10) drag = null; return; }
            event.preventDefault();
            if (down < 12) return;
            drag.on = true;
            remember();
            letGo(drag.target);
        }
        event.preventDefault();
        event.stopImmediatePropagation();
        drag.path.push([performance.now(), finger.clientY]);
        drag.path = drag.path.filter(([time]) => performance.now() - time < 120);
        show(down - 12);
    }, { capture: true, passive: false });
    for (const type of ['touchend', 'touchcancel']) window.addEventListener(type, event => {
        if (!drag || drag.done || !event.isTrusted) return;
        if (!drag.on) { drag = null; return; }
        event.preventDefault();
        event.stopImmediatePropagation();
        const [time, y] = drag.path[0] || [0, 0], [lastTime, lastY] = drag.path.at(-1) || [0, 0];
        const speed = lastTime > time && performance.now() - lastTime < 80 ? (lastY - y) / (lastTime - time) : 0;
        drag.done = true;
        if (type === 'touchend' && watching() && (drag.part > .25 && speed > -.2 || speed > .5)) {
            waiting = setTimeout(dropDrag, 3000);
            goAway(false);
            return;
        }
        for (const part of parts()) if (part) part.style.transition = 'transform .2s ease-out, opacity .2s ease-out';
        const [around, below] = parts();
        if (around) around.style.transform = 'translate(0px, 0px) scale(1)';
        if (below) below.style.opacity = '1';
        waiting = setTimeout(dropDrag, 220);
    }, { capture: true, passive: false });

    // A finger that rests on the video plays it twice as fast. When that is off, YouTube's player hears that the finger is
    // gone, before the half second is over that it waits for.
    let resting = null;
    window.addEventListener('touchstart', event => {
        clearTimeout(resting);
        const { target } = event;
        if (choices.hold || !event.isTrusted || !(target instanceof Element) || !target.closest(AROUND + ', #player-control-container, #player-control-overlay')) return;
        resting = setTimeout(() => letGo(target), 300);
    }, { capture: true, passive: true });
    for (const type of ['touchend', 'touchcancel']) window.addEventListener(type, event => { if (event.isTrusted) clearTimeout(resting); }, { capture: true, passive: true });

    // YouTube's own words for ten seconds, on the video.
    const SAID = '.ytwPlayerSeekOverlayDuration';
    const said = new MutationObserver(records => {
        for (const text of new Set(records.map(({ target }) => (target.parentElement?.closest(SAID) || target)))) skipText(text);
        said.takeRecords();
    }), heard = new WeakSet();
    function skipText(text) {
        const seconds = /\d+/.exec(text.textContent)?.[0];
        if (choices.skip === 10 || !seconds || seconds % 10) return;
        const mine = text.textContent.replace(seconds, seconds / 10 * choices.skip);
        // Only the letters: the text belongs to YouTube.
        const letters = [...text.childNodes].find(node => node.nodeType === Node.TEXT_NODE && node.data.includes(seconds));
        if (letters && mine !== letters.data) letters.data = mine;
    }

    let pending = false;
    function sync() {
        pending = false;
        document.documentElement?.setAttribute('data-onlytube-skip', choices.skip);
        remember();
        settle();
        for (const text of document.querySelectorAll(SAID)) if (!heard.has(text)) {
            heard.add(text);
            said.observe(text, { characterData: true, childList: true, subtree: true });
        }
    }
    const later = () => { if (!pending) { pending = true; requestAnimationFrame(sync); } };
    new MutationObserver(later).observe(document, { childList: true, subtree: true });
    window.addEventListener('resize', later);
    page.changes.add(() => {
        label();
        if (held && !held.falls && !choices.mini) close();
        later();
    });
    later();
})();
