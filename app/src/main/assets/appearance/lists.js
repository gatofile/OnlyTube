// Runs among the page's own scripts. YouTube asks for Home, the subscriptions and a search again on the way back from a
// video, and other videos take the place of the ones that were there. Its other lists it keeps for as long as they say, so
// these say it too: they are kept while a video is open, with all that was loaded further down, and shown where they were.
(() => {
    'use strict';
    // A search has no pull that brings new results, so it is not kept for long.
    const KEEP = { FEwhat_to_watch: 12 * 60 * 60, FEsubscriptions: 60 * 60, search: 30 * 60 }, HERE = { FEwhat_to_watch: /^\/$/, FEsubscriptions: /^\/feed\/subscriptions\/?$/, search: /^\/results\b/ };
    const watching = path => /^\/(?:watch|live|shorts)\b/.test(path);
    const here = () => location.pathname + location.search;
    /** The lists that are kept: what YouTube answered, how to take it out of YouTube's store, and whether all of it is there. */
    const kept = new Set();
    /** The places in the lists that were left. */
    const tops = new Map();
    let expected = null, until = 0, last = here(), restoring = 0, byHand = false;

    function kindOf(answer) {
        if (answer.onResponseReceivedActions || answer.onResponseReceivedCommands || !answer.contents) return null;
        for (const { params } of answer.responseContext.serviceTrackingParams || []) for (const { key, value } of params || []) if (key === 'browse_id' && HERE[value]) return value;
        return answer.estimatedResults && answer.contents.sectionListRenderer ? 'search' : null;
    }
    function read(answer) {
        try {
            // For a tapped link the answer comes with the rest of the page around it.
            if (Array.isArray(answer)) { if (answer.length < 9) for (const { response } of answer.filter(Boolean)) if (response) read(response); return; }
            if (answer?.response?.responseContext) { readPage(answer); return; }
            if (!answer?.responseContext) return;
            const more = answer.onResponseReceivedActions || answer.onResponseReceivedCommands;
            if (Array.isArray(more)) { addMore(more); return; }
            const kind = kindOf(answer);
            if (!kind) return;
            answer.responseContext.maxAgeSeconds = KEEP[kind];
            expected = { kind, contents: answer.contents };
            until = performance.now() + 60000;
            if (Map.prototype.set !== set) Map.prototype.set = set;
        } catch (_) { /* YouTube asks again, as it does by itself. */ }
    }
    /** Where YouTube puts the answer, so that it can be taken out again. */
    const ownSet = Map.prototype.set;
    function set(name, value) {
        if (expected) {
            const entry = value?.entryData;
            if (entry?.innertubeResponse && entry.innertubeResponse.contents === expected.contents) {
                const { kind } = expected, store = this;
                keep({ kind, answer: entry.innertubeResponse, forget() { if (store.get(name) === value) store.delete(name); } });
                clearTimeout(value.timer);
                entry.expireTimestampMs = String(Date.now() + KEEP[kind] * 1000);
                expected = null;
            } else if (performance.now() > until) expected = null;
            if (!expected && Map.prototype.set === set) Map.prototype.set = ownSet;
        }
        return ownSet.call(this, name, value);
    }
    function keep(list) {
        for (const other of [...kept]) if (other.kind === list.kind) drop(other);
        kept.add({ address: here(), whole: true, end: Date.now() + KEEP[list.kind] * 1000, ...list });
    }
    function drop(list) { kept.delete(list); list.forget?.(); }
    function dropAll() { for (const list of [...kept]) drop(list); tops.clear(); restoring++; }
    const keptAt = address => [...kept].find(list => list.address === address && Date.now() < list.end);

    // Home that was pulled down comes as a whole page, which YouTube never keeps. It is given again from here.
    const open = XMLHttpRequest.prototype.open;
    function pageAddress(url) {
        const { origin, pathname, searchParams } = new URL(url, location.href);
        if (origin !== location.origin || !searchParams.has('pbj')) return null;
        searchParams.delete('pbj');
        return pathname + (searchParams.size ? '?' + searchParams : '');
    }
    function readPage(page) {
        const kind = kindOf(page.response);
        if (kind && typeof page.url === 'string') {
            const { pathname, search } = new URL(page.url, location.href);
            if (HERE[kind].test(pathname)) keep({ kind, page, answer: page.response, address: pathname + search });
        }
    }
    XMLHttpRequest.prototype.open = function (method, url, ...rest) {
        try {
            const list = method === 'GET' && !byHand && keptAt(pageAddress(url));
            if (list?.page) {
                const copy = URL.createObjectURL(new Blob([JSON.stringify(list.page)], { type: 'application/json' }));
                this.addEventListener('loadend', () => URL.revokeObjectURL(copy), { once: true });
                url = copy;
            }
        } catch (_) { /* YouTube asks again. */ }
        return open.call(this, method, url, ...rest);
    };

    /** The same answer with other things in its list. The page that is open has the one before, and is left alone. */
    function withItems(part, change, deep = 0) {
        if (!part || typeof part !== 'object' || deep > 9) return null;
        if (Array.isArray(part) && part.at(-1)?.continuationItemRenderer) return change(part);
        for (const [name, value] of Object.entries(part)) {
            // A single video has none of this.
            if (!Array.isArray(value) && !/Renderer$|^(?:contents|content|tabs|\d+)$/.test(name)) continue;
            const changed = withItems(value, change, deep + 1);
            if (changed) { const copy = Array.isArray(part) ? [...part] : { ...part }; copy[name] = changed; return copy; }
        }
        return null;
    }
    function addMore(actions) {
        const list = keptAt(here());
        if (!list?.whole) return;
        for (const action of actions) {
            // Another topic of Home, or another order.
            if (action?.reloadContinuationItemsCommand) { list.whole = false; return; }
            const items = action?.appendContinuationItemsAction?.continuationItems;
            if (!Array.isArray(items)) continue;
            const { answer } = list, contents = withItems(answer.contents, before => [...before.slice(0, -1), ...items]);
            if (contents) answer.contents = contents; else list.whole = false;
        }
    }

    const parse = JSON.parse, json = Response.prototype.json;
    JSON.parse = function (...given) { const answer = parse.apply(this, given); read(answer); return answer; };
    Response.prototype.json = function (...given) { return json.apply(this, given).then(answer => { read(answer); return answer; }); };

    /** Back to where the list was, once it is long enough again. A finger on the page comes first. */
    function restore(address, top) {
        const turn = ++restoring;
        let end = performance.now() + 4000, there = false;
        const stop = () => { restoring++; };
        window.addEventListener('touchstart', stop, { capture: true, passive: true, once: true });
        (function look() {
            if (turn !== restoring) return;
            if (here() !== address || performance.now() > end) { window.removeEventListener('touchstart', stop, true); return; }
            const page = document.querySelector('.page-container');
            if (page && !page.querySelector('ytm-watch') && document.documentElement.scrollHeight >= top + innerHeight) {
                // YouTube goes to the top itself once more when the list is there.
                if (!there) { there = true; end = performance.now() + 500; }
                if (Math.abs(window.scrollY - top) > 1) window.scrollTo(0, top);
            }
            requestAnimationFrame(look);
        })();
    }
    function moved(tapped) {
        const from = last, to = here();
        if (from === to) return;
        last = to;
        restoring++;
        // A tap on a link goes to the top of what it opens. The way back, and the small player's own link, do not.
        if (watching(location.pathname) || tapped && byHand) return;
        // Other lists of YouTube's are kept by YouTube, without what was loaded further down.
        const top = tops.get(to), list = keptAt(to);
        if (top > 0 && (list?.whole || !Object.values(HERE).some(address => address.test(location.pathname)))) restore(to, top);
    }
    /** The place in the list, before YouTube makes room for the video. */
    function noteTop(event) {
        byHand = event.isTrusted;
        const tab = event.isTrusted && event.target.closest?.('ytm-pivot-bar-item-renderer, ytm-mobile-topbar-renderer .mobile-topbar-header-endpoint');
        // To another tab by hand: that one is new. On Home itself this only goes to the top.
        if (tab && !tab.querySelector('[aria-selected="true"]') && !(location.pathname === '/' && tab.closest('ytm-mobile-topbar-renderer'))) dropAll();
        if (watching(location.pathname)) return;
        tops.delete(here());
        tops.set(here(), window.scrollY);
        if (tops.size > 30) tops.delete(tops.keys().next().value);
    }
    window.addEventListener('click', noteTop, true);
    document.addEventListener('onlytube-moved', () => moved(true));
    window.addEventListener('popstate', () => { byHand = false; moved(false); }, true);
    // Asked for by a finger that pulls Home down.
    document.addEventListener('onlytube-refresh', dropAll);
})();
