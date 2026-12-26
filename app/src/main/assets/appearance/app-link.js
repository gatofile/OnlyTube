// What the app says to the page: words, colors, choices, the sleep timer's volume and the update dot.
(() => {
    'use strict';
    let port = null, retry = null, waits = 0;

    // The player can leave the page while it plays, as on the way to the miniplayer, so remember what was played.
    const played = [], ownVolumes = new WeakMap();
    let level = 1;
    function fade() {
        for (const media of new Set([...played, ...document.querySelectorAll('audio, video')])) {
            if (level < 1) {
                if (!ownVolumes.has(media)) ownVolumes.set(media, media.volume);
                media.volume = ownVolumes.get(media) * level;
            } else if (ownVolumes.has(media)) {
                media.volume = ownVolumes.get(media);
                ownVolumes.delete(media);
            }
        }
    }
    window.addEventListener('play', event => {
        const media = event.target;
        if (!(media instanceof HTMLMediaElement)) return;
        if (!played.includes(media)) played.unshift(media);
        played.length = Math.min(played.length, 4);
        if (level < 1) fade();
    }, true);

    const page = globalThis.onlytubePage = { texts: {}, sleeping: false, sleepsAt: 0, sleepLabel: '', changes: new Set(), small: false, away: false, restUntil: 0, pip: null, connected: null, mini: null, back: null };
    page.say = english => page.texts[english] || english;
    page.tell = message => {
        if (!port) return false;
        try { port.postMessage(message); return true; } catch (_) { return false; }
    };

    // YouTube would lay out its page and its player again for the small window, and stop the video on the way.
    const tiny = () => page.small || innerWidth < 300 && innerHeight < 300 && played.some(media => !media.paused);
    function unseen(event) {
        if ((event.target === window || event.target === window.visualViewport) && tiny()) event.stopImmediatePropagation();
    }
    for (const type of ['resize', 'orientationchange']) window.addEventListener(type, unseen, true);
    window.visualViewport?.addEventListener('resize', unseen, true);
    function showSmall(small) {
        const before = page.small;
        page.small = small;
        page.pip?.(small);
        // What it missed meanwhile.
        if (before && !small) setTimeout(() => { if (!page.small) window.dispatchEvent(new Event('resize')); }, 300);
    }

    function heard(message) {
        waits = 0;
        const root = document.documentElement;
        if (message?.type === 'texts') page.texts = message.texts || {};
        else if (message?.type === 'theme') globalThis.onlytubeTheme?.(message);
        else if (message?.type === 'choices') page.heardChoices?.(message);
        else if (message?.type === 'sleepTimer') {
            page.sleeping = message.active === true;
            page.sleepsAt = Date.now() + (Number(message.left) || 0);
            page.sleepLabel = String(message.label || '');
        }
        else if (message?.type === 'volume' && Number.isFinite(message.level)) { level = Math.min(1, Math.max(0, message.level)); fade(); return; }
        else if (message?.type === 'pip') { showSmall(message.enabled === true); return; }
        // Nobody sees the page, so only the sound matters.
        else if (message?.type === 'away') page.away = message.enabled === true;
        // The app is about to pause the video, and means it.
        else if (message?.type === 'rest') { page.restUntil = Date.now() + 2000; return; }
        else if (message?.type === 'back') { if (page.back) { page.tell({ back: true }); page.back(); } return; }
        else if (message?.type === 'update') root?.toggleAttribute('data-onlytube-update', message.available === true);
        else if (message?.type === 'animations') root?.toggleAttribute('data-onlytube-still', message.enabled === false);
        for (const change of page.changes) change();
    }
    function tellLanguage() {
        const language = document.documentElement?.lang;
        if (language) page.tell({ language });
    }
    function connect() {
        clearTimeout(retry);
        retry = null;
        if (port) return;
        try {
            const opened = port = browser.runtime.connectNative('onlytube_phone');
            opened.onMessage.addListener(heard);
            opened.onDisconnect.addListener(() => {
                if (port !== opened) return;
                port = null;
                // At a start the app may not listen yet.
                if (waits < 6) retry = setTimeout(connect, 500 * 2 ** waits++);
            });
            tellLanguage();
            page.connected?.();
        } catch (_) {
            port = null;
            if (waits < 6) retry = setTimeout(connect, 500 * 2 ** waits++);
        }
    }
    document.addEventListener('DOMContentLoaded', tellLanguage, { once: true });
    // A page that comes back from the browser's memory has lost its connection.
    window.addEventListener('pagehide', () => { const old = port; port = null; clearTimeout(retry); try { old?.disconnect(); } catch (_) { /* Already closed. */ } });
    window.addEventListener('pageshow', () => { waits = 0; connect(); });
    connect();
})();
