// What OnlyTube adds to YouTube's player: two rows in its settings menu, and the video alone in
// picture-in-picture. Also marks the You page, which dark.css keeps free of the color of the profile picture.
(() => {
    'use strict';
    const page = globalThis.onlytubePage;
    if (!page) return;
    const root = document.documentElement, SVG = 'http://www.w3.org/2000/svg';

    function icon(size, shape) {
        const svg = document.createElementNS(SVG, 'svg'), path = document.createElementNS(SVG, 'path');
        for (const [name, value] of Object.entries({ viewBox: '0 0 24 24', width: size, height: size, 'aria-hidden': 'true' })) svg.setAttribute(name, value);
        for (const [name, value] of Object.entries({ d: shape, fill: 'none', stroke: 'currentColor', 'stroke-width': 1.7, 'stroke-linejoin': 'round', 'stroke-linecap': 'round' }))
            path.setAttribute(name, value);
        svg.append(path);
        return svg;
    }

    // The sleep timer and sound alone, as more rows in the menu behind the player's gear.
    const VALUE = '.ytListItemViewModelTrailingSelectionText';
    let ticking = null;
    function clock(milliseconds) {
        const seconds = Math.max(0, Math.ceil(milliseconds / 1000)), two = number => String(number).padStart(2, '0');
        const hours = Math.floor(seconds / 3600), minutes = Math.floor(seconds / 60) % 60;
        return (hours ? `${hours}:${two(minutes)}` : minutes) + `:${two(seconds % 60)}`;
    }
    const ROWS = [{
        id: 'onlytube-player-audio', title: 'Audio only', shape: 'M4 14v-2a8 8 0 0 1 16 0v2M4 14h3v6H5.5A1.5 1.5 0 0 1 4 18.5ZM20 14h-3v6h1.5a1.5 1.5 0 0 0 1.5-1.5Z', row: null,
        offered: () => !!page.choices && /^\/(?:watch|live)\b/.test(location.pathname),
        value: () => page.say(page.choices.audio ? 'On' : 'Off'),
        use() {
            page.choices.audio = !page.choices.audio;
            page.keepChoices();
            page.tell({ audio: page.choices.audio });
            for (const change of page.changes) change();
        }
    }, {
        id: 'onlytube-player-sleep', title: 'Sleep timer', shape: 'M20 14.2A8.3 8.3 0 1 1 9.8 4a6.6 6.6 0 0 0 10.2 10.2Z', row: null, opens: true,
        offered: () => true,
        value: () => !page.sleeping ? page.say('Off') : page.sleepLabel || clock(page.sleepsAt - Date.now()),
        use: () => browser.runtime.sendNativeMessage('onlytube_settings', 'open-sleep-timer')
            .catch(error => console.warn('OnlyTube could not open its menu', error))
    }];
    const OURS = ROWS.map(({ id }) => '#' + id).join(', ');
    function label(element, text) {
        if (element && element.textContent !== text) element.textContent = text;
    }
    function tellRows() {
        const shown = ROWS.filter(({ row }) => row?.isConnected);
        if (!shown.length) { clearInterval(ticking); ticking = null; return; }
        for (const { row, title, value } of shown) {
            label(row.querySelector('.ytListItemViewModelTitle'), page.say(title));
            label(row.querySelector(VALUE), value());
        }
    }
    /** A copy of one of YouTube's own rows, so it looks like the others in every version. */
    function makeRow(pattern, kind) {
        const made = pattern.cloneNode(true);
        made.id = kind.id;
        for (const part of [made, ...made.querySelectorAll('*')]) {
            if (part !== made) part.removeAttribute('id');
            part.removeAttribute('aria-label');
            part.removeAttribute('aria-disabled');
            part.removeAttribute('disabled');
            part.classList.remove('ytListItemViewModelDisabled', 'ytListItemViewModelHovered');
        }
        made.querySelector('.ytListItemViewModelSubtitleContainer')?.remove();
        made.querySelector('.ytListItemViewModelLeading')?.replaceChildren(icon(24, kind.shape));
        // YouTube's own arrow may still be on its way. A row that only turns something on has none.
        const arrow = made.querySelector('.ytListItemViewModelChevronIcon');
        if (!kind.opens) arrow?.remove();
        else if (arrow && !arrow.querySelector('svg')) arrow.replaceChildren(icon(18, 'm9 5 7 7-7 7'));
        made.addEventListener('click', event => {
            event.preventDefault();
            event.stopPropagation();
            if (!event.isTrusted) return;
            made.closest('bottom-sheet-container')?.querySelector('.close-button')?.click();
            kind.use();
        }, true);
        return made;
    }
    function addRows() {
        const menu = [...document.querySelectorAll('player-settings-menu')].find(found => !found.closest('.onlytube-ghost'));
        if (!menu) { for (const kind of ROWS) kind.row = null; return; }
        const rows = [...menu.querySelectorAll('yt-list-item-view-model')].filter(item => !item.matches(OURS) && !item.closest('switch-list-item-view-model'));
        const valued = rows.filter(item => item.querySelector(VALUE));
        const last = valued.at(-1) || rows.at(-1);
        if (!last) return;
        let place = last;
        while (place.parentElement !== menu) place = place.parentElement;
        for (const kind of ROWS) {
            const { row } = kind;
            // Made again when it came before the rows with a value were there.
            if (!row || !menu.contains(row) || !row.querySelector(VALUE) && valued.length) {
                row?.remove();
                kind.row = null;
                if (!kind.offered()) continue;
                kind.row = makeRow(valued.findLast(item => !item.querySelector('.ytListItemViewModelDisabled')) || last, kind);
                place.after(kind.row);
            }
            place = kind.row;
        }
        tellRows();
        ticking ??= setInterval(tellRows, 1000);
    }

    // The video that picture-in-picture would show. Silent previews in a list are not worth a window.
    let told = null, alone = false, shown = null;
    const size = video => { const { width, height } = video.getBoundingClientRect(); return width * height; };
    function playingVideo() {
        const watching = /^\/(?:watch|shorts|live)\b/.test(location.pathname);
        return [...document.querySelectorAll('video')]
            .filter(video => !video.paused && !video.ended && video.videoWidth > 0 && (watching || !video.muted && video.volume > 0))
            .sort((a, b) => size(b) - size(a))[0] || null;
    }
    function tellVideo() {
        // Sound alone has nothing to show in a small window.
        const video = !alone && page.choices?.audio && root.hasAttribute('data-onlytube-audio') ? null : playingVideo();
        if (alone && !video) return;
        let state = null;
        if (alone) state = { width: video.videoWidth, height: video.videoHeight }; // Its place in the small window says nothing.
        else if (video) {
            const box = page.unzoomed?.(video) || video.getBoundingClientRect(), scale = devicePixelRatio;
            state = { width: video.videoWidth, height: video.videoHeight };
            for (const side of ['left', 'top', 'right', 'bottom']) state[side] = Math.round(box[side] * scale);
        }
        const now = JSON.stringify(state);
        if (now !== told && page.tell({ video: state })) told = now;
    }
    function markVideo() {
        const video = alone ? playingVideo() || shown : null;
        for (const part of document.querySelectorAll('[data-onlytube-pip-part]')) part.removeAttribute('data-onlytube-pip-part');
        if (alone && video) {
            video.setAttribute('data-onlytube-pip-part', 'video');
            for (let part = video.parentElement; part && part !== root; part = part.parentElement) part.setAttribute('data-onlytube-pip-part', 'around');
        }
        shown = video;
    }

    // The video must go on in the small window. YouTube, or the browser, may stop it while the window changes.
    let paused = { video: null, at: 0 }, touched = 0, opened = 0, tries = 0, watching = null, last = null, still = 0, moving = 0;
    window.addEventListener('pause', event => {
        if (!(event.target instanceof HTMLVideoElement)) return;
        paused = { video: event.target, at: Date.now() };
        if (!alone) return;
        if (!shown?.isConnected && event.target.videoWidth > 0) shown = event.target;
        setTimeout(goOn, 250);
    }, true);
    window.addEventListener('pointerdown', () => { touched = Date.now(); }, true);
    /** Asked for in the app, or with a finger on the page: which the small window does not have. */
    const meant = () => Date.now() < page.restUntil || paused.at < opened && paused.at >= touched && paused.at - touched < 600;
    function goOn() {
        const video = shown;
        if (!alone || !video?.isConnected || !video.paused || video.ended || meant() || tries >= 5 || Date.now() - opened > 6000) return;
        tries++;
        video.play().then(() => page.tell({ smallVideo: 'resumed' }), () => setTimeout(goOn, 500));
    }
    /** Playing is not enough: the picture has to move as well. */
    function checkPicture() {
        const video = shown;
        if (!alone || !video) return;
        const now = { video, time: video.currentTime, frames: video.getVideoPlaybackQuality?.().totalVideoFrames ?? video.currentTime };
        if (!video.paused && !video.ended && video.readyState > 2 && last?.video === video) {
            if (now.time !== last.time && now.frames !== last.frames) { still = 0; if (++moving === 3) page.tell({ smallVideo: 'moving' }); }
            else if (++still % 3 === 2 && still < 12) page.tell({ smallVideo: 'stuck' });
        }
        last = now;
    }
    function guard() {
        clearInterval(watching);
        watching = null;
        if (!alone) return;
        opened = Date.now();
        tries = still = moving = 0;
        last = null;
        watching = setInterval(checkPicture, 1000);
        goOn();
    }
    page.pip = on => {
        const changes = on !== alone;
        alone = on;
        // It may have stopped just before the window got small.
        if (on && changes && !playingVideo() && paused.video?.isConnected && paused.video.videoWidth > 0 && Date.now() - paused.at < 3000) shown = paused.video;
        markVideo();
        if (changes) guard();
        root.toggleAttribute('data-onlytube-pip', on && !!shown);
        if (!on) { told = null; requestAnimationFrame(tellVideo); }
    };
    page.connected = () => { told = null; tellVideo(); };
    let soon = null;
    const videoChanged = () => { soon ??= setTimeout(() => { soon = null; if (alone) page.pip(true); tellVideo(); }, 100); };
    for (const type of ['play', 'playing', 'pause', 'ended', 'emptied', 'loadedmetadata', 'volumechange', 'resize']) window.addEventListener(type, videoChanged, true);
    for (const type of ['fullscreenchange', 'scrollend']) document.addEventListener(type, videoChanged, true);

    let path = null;
    function sync() {
        if (path !== location.pathname) {
            path = location.pathname;
            root.toggleAttribute('data-onlytube-you', /^\/feed\/(?:you|library|account)\/?$/.test(path));
            videoChanged();
        }
        addRows();
    }
    let pending = false;
    const schedule = () => {
        if (pending) return;
        pending = true;
        requestAnimationFrame(() => { pending = false; sync(); });
    };
    page.changes.add(tellRows);
    page.changes.add(videoChanged);
    new MutationObserver(schedule).observe(root, { subtree: true, childList: true });
    window.addEventListener('popstate', schedule);
    sync();
    if (page.small) page.pip(true);
    page.connected();
})();
