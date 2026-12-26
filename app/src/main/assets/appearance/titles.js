// The titles as they were written, where YouTube shows its own translations. Its lists do not say which ones it has
// translated, so YouTube is asked for the title of each video that is on the screen, once, and without the account.
(() => {
    'use strict';
    const page = globalThis.onlytubePage, choices = page?.choices;
    if (!choices) return;
    const SAVED = 'onlytube-titles', MOST = 600, AT_ONCE = 4, HOUR = 60 * 60 * 1000;
    // Titles are changed at times, and a video that is private now may not stay so.
    const KEPT = 72 * HOUR, KEPT_NONE = 6 * HOUR;
    const CARDS = 'ytm-media-item, ytm-compact-video-renderer, ytm-playlist-video-renderer, ytm-playlist-panel-video-renderer, ytm-shorts-lockup-view-model, yt-lockup-view-model';
    const OPENED = 'h2.ytVideoMetadataViewModelTitle, h2.ytVideoTitleHeaderViewModelTitle';
    const VIDEO = 'a[href*="/watch?"], a[href*="/shorts/"]';
    // Below a Short with its title on the picture, the same heading has the name of the channel.
    const HEADS = `:is(${CARDS}, a) :is(h3, h4):not(.shortsLockupViewModelHostOutsideMetadataTitleHasInlineMetadata), ${OPENED}`;
    const usable = id => /^[\w-]{11}$/.test(id || '');

    /** The titles by video: [title, or empty when YouTube does not say it, and until when that holds]. */
    const known = new Map();
    let saving = null;
    function titleOf(id) {
        const [title, end] = known.get(id) || [];
        if (title !== undefined && Date.now() < end) return title;
        known.delete(id);
        return undefined;
    }
    function learn(id, title) {
        known.delete(id);
        known.set(id, [title, Date.now() + (title ? KEPT : KEPT_NONE)]);
        while (known.size > MOST) known.delete(known.keys().next().value);
        saving ??= setTimeout(save, 4000);
    }
    function save() {
        clearTimeout(saving);
        saving = null;
        try { localStorage.setItem(SAVED, JSON.stringify([...known])); } catch (_) { /* Asked again the next time. */ }
    }
    try {
        for (const [id, [title, end]] of JSON.parse(localStorage.getItem(SAVED)) || []) if (usable(id) && typeof title === 'string' && end > Date.now()) known.set(id, [title, end]);
    } catch (_) { /* None yet. */ }
    window.addEventListener('pagehide', () => { if (saving) save(); });

    function idIn(address) {
        try {
            const { pathname, searchParams } = new URL(address, location.href);
            // A list or a mix has a title of its own. The videos in it say their place.
            if (searchParams.has('list') && !searchParams.has('index')) return null;
            const id = searchParams.get('v') || /^\/(?:shorts|live)\/([\w-]+)/.exec(pathname)?.[1];
            return usable(id) ? id : null;
        } catch (_) { return null; }
    }
    function idOf(head) {
        if (head.matches(OPENED)) return usable(new URLSearchParams(location.search).get('v')) ? new URLSearchParams(location.search).get('v') : idIn(location.href);
        const link = head.closest('a[href]') || head.querySelector('a[href]') || head.closest(CARDS)?.querySelector(VIDEO);
        return link ? idIn(link.href) : null;
    }
    /** The letters of a title, which belong to YouTube: only what they say is changed. */
    function lettersOf(head) {
        const walk = document.createTreeWalker(head, NodeFilter.SHOW_TEXT);
        let found = null;
        while (walk.nextNode()) if (walk.currentNode.data.trim()) { if (found) return null; found = walk.currentNode; }
        return found;
    }

    const changed = new WeakMap(), visible = new Set(), watched = new WeakSet();
    let used = false;
    /** The name for a screen reader has the title in it, with more. */
    function rename(letters, head, from, to) {
        for (let part = letters.parentElement; part && head.contains(part); part = part.parentElement) {
            const name = part.getAttribute('aria-label');
            if (name?.includes(from)) part.setAttribute('aria-label', name.replace(from, () => to));
        }
    }
    function show(head) {
        const letters = lettersOf(head);
        if (!letters) return null;
        const before = changed.get(letters);
        if (before && letters.data === before.now) {
            if (!choices.originalTitles) { letters.data = before.was; rename(letters, head, before.now, before.was); changed.delete(letters); }
            return null;
        }
        if (!choices.originalTitles) return null;
        const id = idOf(head), title = id && titleOf(id);
        if (title && title !== letters.data.trim()) {
            const was = letters.data;
            changed.set(letters, { was, now: title });
            letters.data = title;
            rename(letters, head, was.trim(), title);
        }
        return title === undefined ? id : null;
    }

    // What YouTube is asked for: a few at a time, and only for what is still on the screen by then.
    const asked = new Set();
    let restUntil = 0;
    async function ask(id) {
        asked.add(id);
        try {
            const answer = await fetch('https://www.youtube.com/oembed?format=json&url=' + encodeURIComponent('https://www.youtube.com/watch?v=' + id),
                { credentials: 'omit', referrerPolicy: 'no-referrer', signal: AbortSignal.timeout(10000) });
            if (answer.ok) {
                const { title } = await answer.json();
                learn(id, typeof title === 'string' ? title.trim().slice(0, 300) : '');
            // Private, or not to be shown on other pages: that stays so.
            } else if ([400, 401, 403, 404].includes(answer.status)) learn(id, '');
            else throw new Error(String(answer.status));
        } catch (_) { restUntil = Date.now() + 60000; }
        asked.delete(id);
        sync();
    }
    const look = new IntersectionObserver(entries => {
        for (const { target, isIntersecting } of entries) if (isIntersecting) visible.add(target); else visible.delete(target);
        later();
    }, { rootMargin: '200px 0px' });

    /** The video that plays: its player knows both titles. The app shows the title too, on the lock screen. */
    let told = '';
    function read(from, name) { try { return from[name]?.(); } catch (_) { return undefined; } }
    function opened() {
        const element = page.mini?.element || document.getElementById('movie_player'), own = element?.wrappedJSObject || element;
        const shown = own && read(own, 'getVideoData'), written = own && read(own, 'getPlayerResponse')?.videoDetails, id = shown?.video_id;
        if (!usable(id) || written?.videoId !== id || typeof written.title !== 'string' || !written.title.trim()) return;
        const now = written.title.trim(), was = String(shown.title || '').trim();
        if (known.get(id)?.[0] !== now) learn(id, now);
        tell(was && was !== now ? { was, now } : null);
    }
    function tell(titles) {
        const text = titles ? titles.was + '\n' + titles.now : '';
        if (told !== text && page.tell({ titles: titles || { was: '', now: '' } })) told = text;
    }

    function sync() {
        if (!choices.originalTitles && !used) return;
        if (choices.originalTitles) { used = true; opened(); } else tell(null);
        const wanted = new Set();
        for (const head of document.querySelectorAll(HEADS)) {
            if (!watched.has(head)) { watched.add(head); look.observe(head); }
            const id = show(head);
            if (id && visible.has(head)) wanted.add(id);
        }
        for (const head of visible) if (!head.isConnected) visible.delete(head);
        if (!choices.originalTitles) { used = false; return; }
        if (Date.now() < restUntil) return;
        for (const id of wanted) { if (asked.size >= AT_ONCE) break; if (!asked.has(id)) ask(id); }
    }
    let soon = null;
    const later = () => { if (choices.originalTitles || used) soon ??= setTimeout(() => { soon = null; sync(); }, 150); };
    new MutationObserver(later).observe(document.documentElement, { subtree: true, childList: true, characterData: true });
    for (const type of ['loadedmetadata', 'playing']) window.addEventListener(type, () => { if (choices.originalTitles) opened(); }, true);
    page.changes.add(sync);
    sync();
})();
