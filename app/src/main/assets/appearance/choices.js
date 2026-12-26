// The choices about videos in OnlyTube settings. Kept on the page too, so that they hold before the app has answered.
(() => {
    'use strict';
    const page = globalThis.onlytubePage, SAVED = 'onlytube-choices';
    if (!page) return;
    // quality: the name YouTube uses, "auto", or empty to leave it to YouTube. speed: the one to go back to, or 0.
    const choices = page.choices = { hideShorts: false, quality: '', remember: false, speed: 0, dislikes: false, swipe: false, audio: false, mini: true, miniLeft: false, originalTitles: true, skip: 10, hold: true };

    function mark() {
        const root = document.documentElement;
        if (root) root.toggleAttribute('data-onlytube-no-shorts', choices.hideShorts);
        else new MutationObserver((_, watch) => { if (document.documentElement) { watch.disconnect(); mark(); } }).observe(document, { childList: true });
    }
    function take(from) {
        for (const [name, value] of Object.entries(choices)) if (typeof from?.[name] === typeof value) choices[name] = from[name];
        mark();
    }
    page.keepChoices = () => { try { localStorage.setItem(SAVED, JSON.stringify(choices)); } catch (_) { /* The app sends them again. */ } };
    page.heardChoices = message => { take(message); page.keepChoices(); };
    try { take(JSON.parse(localStorage.getItem(SAVED))); } catch (_) { /* The app sends them. */ }
})();
