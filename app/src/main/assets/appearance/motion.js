// Movement when a video opens, when a page changes, and when a menu leaves. motion.css has the rest, and mini.js has
// closing. Here the player itself is not moved: a picture of the video travels above it, and is gone when it arrives.
(() => {
    'use strict';
    const page = globalThis.onlytubePage;
    if (!page) return;
    const EASE = 'cubic-bezier(.05, .7, .1, 1)', PLAYER = '#player-container-id', SHEET = '.ytSpecBottomSheetLayoutContainer';
    const calm = matchMedia('(prefers-reduced-motion: reduce)');
    /** YouTube has a fullscreen of its own too, for when the browser's is refused. */
    page.fullscreen = () => !!document.fullscreenElement || document.body?.getAttribute('faux-fullscreen') === 'true';
    /** Whether the large video is here, whose sides are for brightness and volume. */
    page.large = () => page.fullscreen() || !page.small && /^\/(?:watch|live)\b/.test(location.pathname);
    /** Whether a finger there is for that. VideoSwipes.java has the same sides. */
    page.onSide = ({ clientX }) => {
        const middle = Math.abs(clientX / innerWidth - .5);
        return !!page.choices?.swipe && page.large() && middle > .15 && middle <= .4;
    };
    const moves = () => !page.small && !calm.matches && !document.fullscreenElement && !!document.body
        && !document.documentElement.hasAttribute('data-onlytube-still');
    const watching = () => location.pathname === '/watch';
    const idOf = address => { try { return new URL(address, location.href).searchParams.get('v'); } catch (_) { return null; } };
    const frame = () => new Promise(done => requestAnimationFrame(done));

    function boxOf(element) {
        const box = element?.getBoundingClientRect();
        return box && box.width > 40 && box.height > 30 && box.bottom > 0 && box.top < innerHeight && box.right > 0 && box.left < innerWidth ? box : null;
    }
    /** The place kept for the player is there before the player is, and scrolls away when the player stays. */
    function playerBox() {
        for (const place of [PLAYER + ' #player', PLAYER, 'ytm-watch .player-placeholder']) {
            const box = boxOf(document.querySelector(place));
            if (box) return box;
        }
        // Not laid out yet: as wide as the screen, below the bar.
        const { left, top, width } = document.querySelector(PLAYER)?.getBoundingClientRect() || {};
        if (!(width > 40) || innerWidth > innerHeight) return null;
        return { left, top, width, height: width * 9 / 16 };
    }
    const between = (from, to) => `translate(${from.left - to.left}px, ${from.top - to.top}px) scale(${from.width / to.width}, ${from.height / to.height})`;
    function ghost(content, box) {
        const made = document.createElement('div');
        made.className = 'onlytube-ghost';
        made.setAttribute('aria-hidden', 'true');
        for (const side of ['left', 'top', 'width', 'height']) made.style[side] = box[side] + 'px';
        made.append(content);
        document.body.append(made);
        return made;
    }
    /** Whatever happens to the animation, nothing may stay above the page. */
    function run(made, steps, duration, easing = EASE) {
        const gone = setTimeout(() => made.remove(), duration + 400);
        return made.animate(steps, { duration, easing, fill: 'both' }).finished.then(() => clearTimeout(gone), () => { clearTimeout(gone); made.remove(); });
    }
    const pictures = '.video-thumbnail-container-large, .media-item-thumbnail-container, .compact-media-item-image';
    function pictureOf(link) {
        const card = link.closest('ytm-media-item, ytm-compact-video-renderer, ytm-playlist-video-renderer, ytm-video-card-renderer, yt-lockup-view-model') || link;
        const image = [...card.querySelectorAll('img')].find(found => found.naturalWidth > 0 && boxOf(found)?.width > 80);
        return image && { image, box: boxOf(image.closest(pictures)) || boxOf(image) };
    }

    // Opening: the picture that was tapped grows into the player. It starts at the tap, not when YouTube has the
    // page: until then a sketch of the page is below it.
    let turn = 0, opened = { id: null, source: '' }, touched = 0;
    window.addEventListener('pointerdown', () => { touched = performance.now(); }, true);
    /** Where YouTube puts the player on a phone that is held upright. */
    function placeOfPlayer() {
        if (watching()) return playerBox();
        if (innerWidth > innerHeight || innerWidth > 700) return null;
        const bar = document.querySelector('ytm-mobile-topbar-renderer')?.getBoundingClientRect();
        return { left: 0, top: bar?.bottom > 0 ? bar.bottom : 48, width: innerWidth, height: innerWidth * 9 / 16 };
    }
    function coverPage(player) {
        const made = document.createElement('div');
        made.className = 'onlytube-cover';
        made.setAttribute('aria-hidden', 'true');
        made.style.top = player.top + 'px';
        made.style.paddingTop = player.height + 'px';
        for (let i = 0; i < 6; i++) made.append(document.createElement('i'));
        document.body.append(made);
        made.animate([{ opacity: 0 }, { opacity: 1 }], { duration: 200, easing: 'ease-out' });
        return made;
    }
    const underPlayer = () => document.querySelector('.watch-below-the-player');
    const wordsBelow = () => underPlayer()?.textContent.slice(0, 300) || '';
    async function open(link) {
        const mine = ++turn, found = pictureOf(link), id = idOf(link.href);
        opened = { id, source: found?.image.currentSrc || '' };
        const there = () => watching() && idOf(location.href) === id;
        if (!found?.box || !id || there()) return;
        const image = found.image.cloneNode(), from = found.box, before = watching() ? wordsBelow() : '';
        for (const name of ['id', 'class', 'style', 'loading']) image.removeAttribute(name);
        const started = performance.now();
        /** False when something else was opened meanwhile, or it took too long. */
        const until = async (test, longest) => {
            const end = performance.now() + longest;
            while (mine === turn && moves() && performance.now() < end) { if (test()) return true; await frame(); }
            return false;
        };
        let to = placeOfPlayer();
        if (!to && !(await until(() => there() && (to = playerBox()), 1200))) return;
        const cover = coverPage(to), made = ghost(image, to), parts = [cover, made];
        const drop = () => parts.forEach(part => part.remove());
        const last = setTimeout(drop, 9000);
        const leave = (part, time) => part.isConnected && mine === turn
            ? part.animate([{ opacity: 1 }, { opacity: 0 }], { duration: time, easing: 'linear', fill: 'both' }).finished.then(() => part.remove(), () => part.remove()) : part.remove();
        try {
            const grown = made.animate([{ transform: between(from, to), borderRadius: '14px' }, { transform: 'none', borderRadius: '0px' }], { duration: 380, easing: EASE, fill: 'both' }).finished;
            const arrived = await until(there, 5000);
            await grown;
            if (!arrived) { await Promise.all(parts.map(part => leave(part, 160))); return; }
            const since = performance.now(), wanted = () => touched > since;
            const real = playerBox();
            if (real && Math.abs(real.height - to.height) + Math.abs(real.top - to.top) > 3)
                await made.animate([{ transform: 'none' }, { transform: between(real, to) }], { duration: 140, easing: EASE, fill: 'both' }).finished;
            // The text and the video do not wait for each other. A finger on the page ends the waiting.
            await Promise.all([
                until(() => wanted() || underPlayer()?.getBoundingClientRect().height > 160 && wordsBelow() !== before, 2500).then(() => leave(cover, 200)),
                until(() => wanted() || [...document.querySelectorAll(PLAYER + ' video')].some(video => !video.paused && video.readyState > 2 && video.currentTime > 0), Math.max(400, 1800 - (since - started))).then(() => leave(made, 180))
            ]);
        } catch (_) { /* Taken away below. */ }
        finally { clearTimeout(last); drop(); }
    }

    // Closing is in mini.js.
    page.motion = { EASE, pictures, moves, frame, boxOf, run, placeOfPlayer, coverPage };

    // Other pages come in from the side they are on: a tab from its place in the bar, the last page from before.
    const TAB = 'ytm-pivot-bar-item-renderer';
    const comeFrom = distance => document.documentElement?.style.setProperty('--ot-from', distance + 'px');
    function choosePageSide(target) {
        const tab = target.closest(TAB);
        if (tab) {
            const tabs = [...document.querySelectorAll(TAB)], now = tabs.findIndex(found => found.querySelector('[aria-selected="true"]'));
            comeFrom(now < 0 || tabs[now] === tab ? 0 : tabs.indexOf(tab) > now ? 28 : -28);
        } else if (target.closest('a[href]')) comeFrom(target.closest('a[href*="/watch?"]') ? 0 : 28);
    }

    // Before YouTube's own listeners: these are registered before its scripts run.
    window.addEventListener('popstate', () => {
        const leaving = !watching() && document.querySelector('ytm-watch');
        comeFrom(leaving || watching() ? 0 : -28);
        turn++;
    }, true);
    window.addEventListener('click', event => {
        if (!event.target.closest) return;
        if (!moves()) return;
        choosePageSide(event.target);
        const link = event.target.closest('a[href*="/watch?"]');
        if (link) open(link);
        else if (event.target.closest('ytm-mobile-topbar-renderer, ytm-pivot-bar-renderer')) turn++;
    }, true);

    // Menus slide in by motion.css. YouTube takes them away at once, so a copy slides out.
    function sheetGone(records) {
        if (!moves()) return;
        for (const record of records) for (const node of record.removedNodes) {
            const sheet = node instanceof Element && (node.matches(SHEET) ? node : node.querySelector(SHEET));
            if (!sheet || document.querySelector(SHEET + ':not(.onlytube-ghost *)')) continue;
            const copy = sheet.cloneNode(true);
            for (const part of [copy, ...copy.querySelectorAll('[id]')]) part.removeAttribute('id');
            const made = document.createElement('div');
            made.className = 'onlytube-ghost onlytube-ghost-menu';
            made.setAttribute('aria-hidden', 'true');
            made.append(copy);
            document.body.append(made);
            run(made, [{ transform: 'none' }, { transform: 'translateY(100%)' }], 220, 'cubic-bezier(.3, 0, .8, .5)').then(() => made.remove());
            return;
        }
    }
    const menus = new MutationObserver(sheetGone), seen = new WeakSet();
    function sync() {
        for (const place of document.querySelectorAll('bottom-sheet-container')) {
            if (seen.has(place)) continue;
            seen.add(place);
            menus.observe(place, { childList: true, subtree: true });
        }
    }
    /** Marked before it is first drawn, and for good: another animation later on would start anew. */
    const marked = new WeakSet();
    function markHome() {
        for (const shown of document.querySelector('.page-container')?.children || []) {
            if (marked.has(shown)) continue;
            marked.add(shown);
            if (location.pathname === '/') shown.setAttribute('data-onlytube-home', '');
        }
    }
    let pending = false;
    new MutationObserver(() => {
        markHome();
        if (pending) return;
        pending = true;
        requestAnimationFrame(() => { pending = false; sync(); });
    }).observe(document, { childList: true, subtree: true });
})();
