// Runs among the page's own scripts. YouTube's player element gets its functions when the player starts, and YouTube
// keeps copies of them, so this is there first. The small player lives on it: a video that mini.js holds does not hear
// that its page is gone. A double tap on the video skips as far as the settings say.
(() => {
    'use strict';
    const HELD = 'data-onlytube-held', SKIP = 'data-onlytube-skip', TAPPED = 4; // YouTube's own number for a double tap.
    const NAMES = ['stopVideo', 'pauseVideo', 'playVideo', 'cancelPlayback', 'destroy', 'clearVideo', 'loadVideoByPlayerVars', 'loadVideoById',
        'cueVideoByPlayerVars', 'cueVideoById', 'mute', 'unMute', 'setVolume', 'setSize', 'setPlaybackRate', 'seekBy', 'seekTo'];
    const LOADS = /^(?:load|cue)/, LEAVES = new Set(['stopVideo', 'cancelPlayback', 'destroy']), GOES_ON = new Set(['playVideo', 'seekBy', 'seekTo']);
    const tell = (type, detail) => { try { document.dispatchEvent(new CustomEvent(type, { detail })); } catch (_) { /* YouTube goes on. */ } };
    const skip = () => Number(document.documentElement?.getAttribute(SKIP)) || 10;
    let heldSince = 0, tapped = null;

    /** What a tap after a tap adds up to. YouTube seeks once more at the end, to where ten seconds each would be. */
    function seek(player, name, given) {
        const now = Date.now(), seconds = skip();
        if (name === 'seekBy' && given[3] === TAPPED && Math.abs(given[0]) === 10 && seconds !== 10) {
            const time = Number(player.getCurrentTime?.()), way = Math.sign(given[0]), last = Number(player.getDuration?.()) || Infinity;
            const from = tapped && now - tapped.at < 1500 ? tapped.to : time;
            tapped = { at: now, to: Math.min(last, Math.max(0, from + way * seconds)) };
            return [way * seconds, ...given.slice(1)];
        }
        if (name === 'seekTo' && tapped) {
            const { at, to } = tapped;
            tapped = null;
            if (given.length === 1 && now - at < 1500 && Number.isFinite(to)) return [to];
        }
        return given;
    }
    function wrap(player, name, own) {
        return function (...given) {
            if (player.getAttribute(HELD) !== 'open') {
                if (player.hasAttribute(HELD) || LEAVES.has(name)) tell('onlytube-asked', LOADS.test(name) ? 'load' : name);
                if (player.hasAttribute(HELD)) {
                    heldSince ||= Date.now();
                    // The lock screen may stop the video as well, but not YouTube on its way to another page.
                    if (!GOES_ON.has(name) && !(name === 'pauseVideo' && Date.now() - heldSince > 1500)) return undefined;
                } else heldSince = 0;
            }
            return own.apply(this, name === 'seekBy' || name === 'seekTo' ? seek(player, name, given) : given);
        };
    }
    for (const name of NAMES) {
        if (name in HTMLElement.prototype) continue;
        Object.defineProperty(HTMLElement.prototype, name, {
            configurable: true,
            get() { return undefined; },
            set(value) {
                const player = typeof value === 'function' && (this.id === 'movie_player' || this.classList?.contains('html5-video-player'));
                Object.defineProperty(this, name, { configurable: true, writable: true, enumerable: true, value: player ? wrap(this, name, value) : value });
            }
        });
    }

    // YouTube makes another player for some pages, for its previews, and takes the one before it in the same place apart,
    // also when mini.js holds that one. It knows them by a number it writes on the place, so that starts anew.
    const NUMBER = 'closure_uid_', places = new WeakMap(), own = new WeakSet();
    function besideHeld(make) {
        const beside = function (place, ...given) {
            const held = document.querySelector('[' + HELD + ']'), element = typeof place === 'string' ? document.getElementById(place) : place;
            if (!(element instanceof Element) || !held && !places.has(element)) return make.call(this, place, ...given);
            const before = !held || places.get(element) === held ? [] : Object.keys(element).filter(name => name.startsWith(NUMBER)).map(name => [name, element[name]]);
            if (held) places.set(element, held);
            for (const [name] of before) delete element[name];
            try { return make.call(this, element, ...given); }
            // Other scripts of YouTube have numbers of their own there.
            finally { for (const [name, number] of before) if (!(name in element)) element[name] = number; }
        };
        own.add(beside);
        return beside;
    }
    function guard() {
        try {
            const maker = window.yt?.player?.Application;
            for (const name of ['create', 'createAlternate']) if (typeof maker?.[name] === 'function' && !own.has(maker[name])) maker[name] = besideHeld(maker[name]);
        } catch (_) { /* The small player ends with a new one. */ }
    }
    window.addEventListener('popstate', guard, true);

    // The page changes without a load.
    for (const name of ['pushState', 'replaceState']) {
        const change = History.prototype[name];
        History.prototype[name] = function (...given) {
            const done = change.apply(this, given);
            guard();
            tell('onlytube-moved', name);
            return done;
        };
    }
})();
