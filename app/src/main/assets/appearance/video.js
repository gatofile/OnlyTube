// What the choices about videos do on YouTube's page: quality, speed, likes and dislikes, sound alone, and where a finger may
// swipe for brightness and volume.
(() => {
    'use strict';
    const page = globalThis.onlytubePage, choices = page?.choices;
    if (!choices) return;
    const root = document.documentElement;
    const watching = () => /^\/(?:watch|live)\b/.test(location.pathname);
    const opened = () => watching() || /^\/shorts\//.test(location.pathname);
    const read = (from, name) => { try { return from[name]?.(); } catch (_) { return undefined; } };

    /** YouTube's own player, with the functions that its menus use. Firefox keeps those apart from extensions. */
    function player() {
        const element = document.getElementById('movie_player'), own = element?.wrappedJSObject || element;
        return typeof own?.getPlaybackRate === 'function' ? own : null;
    }
    const addressed = () => watching() ? new URLSearchParams(location.search).get('v') || /^\/live\/([\w-]+)/.exec(location.pathname)?.[1] || '' : '';
    const playing = own => read(own, 'getVideoData')?.video_id || addressed();

    // Quality. Once for each video, so that another choice in the player's own menu stays.
    const LEVELS = ['tiny', 'small', 'medium', 'large', 'hd720', 'hd1080', 'hd1440', 'hd2160', 'hd2880', 'highres'], SET = 'onlytube-quality-set';
    // Enough for when nobody looks, without the worse sound that comes with the smallest ones.
    const UNSEEN = 'medium';
    let before = null, quality = null, tries = 0, trying = null;
    const wasSet = () => { try { return !!localStorage.getItem(SET); } catch (_) { return false; } };
    const noteSet = on => { try { if (on) localStorage.setItem(SET, '1'); else localStorage.removeItem(SET); } catch (_) { /* Set again next time. */ } };
    function setQuality() {
        const own = player(), video = own && playing(own);
        // Not for the small previews in lists.
        if (!video || !opened() && !(page.mini && (page.away || before)) || typeof own.setPlaybackQualityRange !== 'function') return;
        const sound = choices.audio && (watching() || page.mini), chosen = sound ? 'tiny' : choices.quality;
        const less = page.away && !(LEVELS.includes(chosen) && LEVELS.indexOf(chosen) < LEVELS.indexOf(UNSEEN)), wanted = less ? UNSEEN : chosen, now = `${video} ${wanted}`;
        if (now === quality) return;
        if (!page.away && before) {
            // Back to what the video had, which may come from the player's own menu.
            const { video: of, level, chosen: then } = before;
            before = null;
            if (of === video && then === chosen && [...LEVELS, 'auto'].includes(level)) {
                own.setPlaybackQualityRange(level, level);
                noteSet(level !== 'auto');
                quality = now;
                return;
            }
        }
        if (!LEVELS.includes(wanted)) {
            // Back to YouTube's own choice, but only from one that was made here.
            if (wasSet()) { own.setPlaybackQualityRange('auto', 'auto'); noteSet(false); }
            quality = now;
            return;
        }
        const offered = Array.from(read(own, 'getAvailableQualityLevels') || []).filter(level => LEVELS.includes(level))
            .sort((a, b) => LEVELS.indexOf(a) - LEVELS.indexOf(b));
        if (!offered.length) {
            // The player does not know them yet.
            if (tries++ < 40) trying ??= setTimeout(() => { trying = null; setQuality(); }, 500);
            return;
        }
        const best = offered.findLast(level => LEVELS.indexOf(level) <= LEVELS.indexOf(wanted)) || offered[0];
        if (less) {
            // The next video in a list starts without a choice of its own.
            const level = quality === `${video} ${chosen}` ? read(own, 'getPreferredQuality') : undefined;
            before = { video, chosen, level };
            if (LEVELS.includes(level) && LEVELS.indexOf(level) <= LEVELS.indexOf(best)) { quality = now; return; }
        }
        own.setPlaybackQualityRange(best, best);
        noteSet(true);
        quality = now;
        tries = 0;
    }

    // Speed. Only one chosen in a menu is remembered, not the one while a finger rests on the video.
    const MENUS = 'variable-speed-controller-view-model, bottom-sheet-container, player-settings-menu';
    let chose = 0;
    for (const type of ['pointerdown', 'pointermove', 'pointerup', 'click', 'input', 'change', 'keydown'])
        window.addEventListener(type, event => { if (event.isTrusted && event.target instanceof Element && event.target.closest(MENUS)) chose = Date.now(); }, { capture: true, passive: true });
    window.addEventListener('ratechange', event => {
        const video = event.target, speed = video.playbackRate;
        if (!choices.remember || !watching() || Date.now() - chose > 1500 || !video.closest?.('#movie_player') || !(speed >= .1 && speed <= 4)) return;
        if (speed === choices.speed) return;
        choices.speed = speed;
        page.keepChoices();
        page.tell({ speed });
    }, true);
    function setSpeed() {
        const own = player();
        if (!own || !choices.remember || !choices.speed || choices.speed === 1 || !watching() || read(own, 'getPlaybackRate') !== 1) return;
        if (read(own, 'getVideoData')?.isLive || Date.now() - chose < 1500 || document.body?.classList.contains('prevent-highlights')) return;
        try { own.setPlaybackRate(choices.speed); } catch (_) { /* It plays at the normal speed. */ }
    }

    // Likes and dislikes. YouTube no longer shows them, but still says the likes to a screen reader. The service that
    // knows the dislikes gets the video's ID and nothing else.
    const counts = new Map();
    function short(count) {
        try { return new Intl.NumberFormat(root.lang || 'en', { notation: 'compact', maximumFractionDigits: count < 1e4 ? 1 : 0 }).format(count); }
        catch (_) { return String(count); }
    }
    async function count(video) {
        counts.set(video, {});
        try {
            const answer = await fetch('https://returnyoutubedislikeapi.com/votes?videoId=' + encodeURIComponent(video),
                { credentials: 'omit', referrerPolicy: 'no-referrer', signal: AbortSignal.timeout(10000) });
            // A video it does not know stays without; a service that is busy is asked again later.
            if (!answer.ok && answer.status !== 404 && answer.status !== 400) throw new Error(String(answer.status));
            const { likes, dislikes } = answer.ok ? await answer.json() : {}, known = count => Number.isSafeInteger(count) && count >= 0 ? count : undefined;
            counts.set(video, { likes: known(likes), dislikes: known(dislikes) });
            showCounts();
        } catch (_) { setTimeout(() => { if (counts.get(video)?.dislikes === undefined) counts.delete(video); }, 60000); }
        if (counts.size > 100) counts.delete(counts.keys().next().value);
    }
    /** The number in "like this video along with 111,095 other people". */
    function saidLikes(button, about) {
        const name = button.querySelector('[aria-label]')?.getAttribute('aria-label') || '';
        const digits = /\d{1,3}(?:[.,\s'’٬]\d{2,3})+(?!\d)|\d+/.exec(name)?.[0].replace(/\D/g, '');
        const likes = digits ? Number(digits) : undefined;
        // "111 thousand" in some languages.
        return Number.isSafeInteger(likes) && !(about > likes * 20) ? likes : about;
    }
    function showCount(buttons, name, countOf) {
        for (const button of buttons) {
            const count = countOf(button), text = count === undefined || /\d/.test(button.textContent) ? '' : short(count);
            if (!text) button.removeAttribute(name);
            else if (button.getAttribute(name) !== text) button.setAttribute(name, text);
        }
    }
    function showCounts() {
        const video = choices.dislikes ? addressed() : '';
        const likes = document.querySelectorAll('ytm-watch like-button-view-model'), dislikes = document.querySelectorAll('ytm-watch dislike-button-view-model');
        if (/^[\w-]{11}$/.test(video) && dislikes.length && !counts.has(video)) count(video);
        const known = counts.get(video);
        showCount(likes, 'data-onlytube-likes', button => video ? saidLikes(button, known?.likes) : undefined);
        showCount(dislikes, 'data-onlytube-dislikes', () => known?.dislikes);
    }

    // Sound alone: the smallest picture there is, behind the video's cover.
    let cover = null;
    function showCover() {
        const mini = page.mini, on = choices.audio && (mini || watching());
        const place = on && (mini ? mini.element : document.getElementById('movie_player')), video = mini ? mini.id : addressed();
        root.toggleAttribute('data-onlytube-audio', !!place);
        if (!place) { cover?.remove(); cover = null; return; }
        if (!cover) {
            cover = document.createElement('div');
            cover.id = 'onlytube-audio-cover';
            cover.append(document.createElement('i'), document.createElement('span'));
        }
        if (cover.parentElement !== place) {
            const picture = place.querySelector('.html5-video-container');
            if (picture?.parentElement === place) picture.after(cover); else place.append(cover);
        }
        const name = page.say('Audio only');
        if (cover.lastChild.textContent !== name) cover.lastChild.textContent = name;
        if (cover.dataset.video !== video) {
            cover.dataset.video = video;
            cover.firstChild.style.backgroundImage = /^[\w-]{11}$/.test(video) ? `url("https://i.ytimg.com/vi/${video}/hqdefault.jpg")` : '';
        }
    }

    // Whether a finger is on the video itself, and not on a list or menu above it, which has to scroll.
    function onVideo({ target, touches: [finger] }) {
        if (!(target instanceof Element) || target.closest('bottom-sheet-container, [role="dialog"], [role="menu"], [role="slider"], input, [class*="ProgressBar"], [class*="progress-bar"], [class*="scrubber"]')) return false;
        for (let part = target; part && part !== document.body && part !== root; part = part.parentElement)
            if (part.scrollHeight > part.clientHeight + 1 && /auto|scroll/.test(getComputedStyle(part).overflowY)) return false;
        return [...document.querySelectorAll('video, #player')].some(video => {
            const box = video.getBoundingClientRect();
            return box.width > 0 && finger.clientX >= box.left && finger.clientX <= box.right && finger.clientY >= box.top && finger.clientY <= box.bottom;
        });
    }
    page.onVideo = onVideo;
    let swiped = false, side = null;
    window.addEventListener('touchstart', event => {
        side = null;
        if (!choices.swipe || !event.isTrusted || !page.fullscreen()) return;
        const [finger] = event.touches, swipe = event.touches.length === 1 && onVideo(event);
        if (swipe && page.onSide(finger)) side = { x: finger.clientX, y: finger.clientY };
        swiped = true;
        page.tell({ swipe });
    }, { capture: true, passive: true });
    // Until the app takes the finger, the page stays where it is.
    window.addEventListener('touchmove', event => {
        if (!side) return;
        const [finger] = event.touches, x = Math.abs(finger.clientX - side.x), y = Math.abs(finger.clientY - side.y);
        if (event.touches.length > 1 || x > 16 && x > y) side = null;
        else if (y > x && event.cancelable) event.preventDefault();
    }, { capture: true, passive: false });
    // Out of fullscreen the phone has its own brightness again.
    function showBrightness() {
        if (!swiped || page.fullscreen()) return;
        swiped = false;
        page.tell({ swipesOver: true });
    }

    function sync() { setQuality(); setSpeed(); showCounts(); showCover(); showBrightness(); }
    let soon = null;
    const later = () => { soon ??= setTimeout(() => { soon = null; sync(); }, 150); };
    for (const type of ['loadstart', 'loadedmetadata', 'playing']) window.addEventListener(type, () => { tries = 0; sync(); }, true);
    for (const type of ['popstate', 'resize', 'fullscreenchange']) window.addEventListener(type, later);
    new MutationObserver(later).observe(root, { subtree: true, childList: true, attributes: true, attributeFilter: ['aria-label', 'faux-fullscreen'] });
    page.changes.add(sync);
    sync();
})();
