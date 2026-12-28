// Two fingers make the video in fullscreen larger, up to five times, and one finger moves it then. On the sides that one
// is still for brightness and volume. It ends with fullscreen, and with the video.
(() => {
    'use strict';
    const page = globalThis.onlytubePage;
    if (!page?.letGo) return;
    const LARGEST = 5, SLACK = 10, PLAYER = '.html5-video-player';
    const ON = `${PLAYER}, #player-container-id, #player-control-container, #player-control-overlay`;
    const NOT_ON = 'input, [role="slider"], [class*="ProgressBar"], [class*="progress-bar"], [class*="scrubber"], bottom-sheet-container, [role="dialog"], [role="menu"]';
    /** The video that is larger: how much, how far from its own place, and that place. */
    let zoom = null, hand = null;

    const between = (a, b) => Math.hypot(a.clientX - b.clientX, a.clientY - b.clientY);
    const middle = fingers => ({ x: fingers.reduce((sum, { clientX }) => sum + clientX, 0) / fingers.length, y: fingers.reduce((sum, { clientY }) => sum + clientY, 0) / fingers.length });
    const screenSize = () => innerWidth + ' ' + innerHeight;

    function start() {
        if (zoom?.video.isConnected) return zoom;
        reset();
        hand.over = false;
        const player = document.querySelector('#movie_player') || document.querySelector(PLAYER), video = player?.querySelector('video');
        const box = video?.getBoundingClientRect(), around = player?.getBoundingClientRect();
        if (!(box?.width > 0 && box.height > 0 && video.videoWidth > 0)) return null;
        // The picture may be smaller than its element.
        const fit = Math.min(box.width / video.videoWidth, box.height / video.videoHeight);
        zoom = { video, scale: 1, x: 0, y: 0, box, centerX: box.left + box.width / 2, centerY: box.top + box.height / 2,
            offX: around.left + around.width / 2 - box.left - box.width / 2, offY: around.top + around.height / 2 - box.top - box.height / 2,
            width: video.videoWidth * fit, height: video.videoHeight * fit, roomX: around.width, roomY: around.height, screen: screenSize() };
        ends.observe(document.body, { attributes: true, attributeFilter: ['faux-fullscreen'] });
        return zoom;
    }
    /** How far the picture may go from the middle: its edges stay outside the screen. */
    const reach = (size, room) => Math.max(0, (size * zoom.scale - room) / 2);
    const within = (value, off, far) => far > 0 ? Math.min(off + far, Math.max(off - far, value)) : 0;
    function show() {
        zoom.x = within(zoom.x, zoom.offX, reach(zoom.width, zoom.roomX));
        zoom.y = within(zoom.y, zoom.offY, reach(zoom.height, zoom.roomY));
        zoom.video.style.scale = String(zoom.scale);
        zoom.video.style.translate = `${zoom.x}px ${zoom.y}px`;
    }
    function reset() {
        ends.disconnect();
        if (zoom) for (const name of ['scale', 'translate']) zoom.video.style.removeProperty(name);
        zoom = null;
        if (hand) hand.over = true;
    }
    const over = () => { if (zoom && (!page.fullscreen() || zoom.screen !== screenSize())) reset(); };
    const ends = new MutationObserver(over);
    document.addEventListener('fullscreenchange', over);
    window.addEventListener('resize', () => { if (!page.small) over(); });
    window.addEventListener('loadstart', ({ target }) => { if (target === zoom?.video) reset(); }, true);
    /** Where the video is without this, for picture-in-picture. */
    page.unzoomed = video => zoom?.video === video ? zoom.box : null;

    /** From where these fingers go on. */
    function hold(fingers) {
        const at = middle(fingers);
        hand.count = fingers.length;
        hand.far = fingers.length > 1 ? Math.max(1, between(fingers[0], fingers[1])) : 0;
        hand.from = { ...at, scale: zoom.scale, pointX: (at.x - zoom.centerX - zoom.x) / zoom.scale, pointY: (at.y - zoom.centerY - zoom.y) / zoom.scale };
    }
    function follow(fingers) {
        if (fingers.length !== hand.count) hold(fingers);
        const at = middle(fingers), { from } = hand;
        if (hand.far) zoom.scale = Math.min(LARGEST, Math.max(1, from.scale * between(fingers[0], fingers[1]) / hand.far));
        zoom.x = at.x - zoom.centerX - from.pointX * zoom.scale;
        zoom.y = at.y - zoom.centerY - from.pointY * zoom.scale;
        show();
        // A finger that comes back from beyond the edge moves the picture at once.
        if (!hand.far) hold(fingers);
    }
    const onPlayer = ({ target }) => target instanceof Element && !!target.closest(ON) && !target.closest(NOT_ON);
    const take = event => { if (event.cancelable) event.preventDefault(); event.stopImmediatePropagation(); };

    window.addEventListener('touchstart', event => {
        if (!event.isTrusted) return;
        // YouTube has let go of these fingers, and hears nothing of another.
        if (hand?.on && event.touches.length > 1) { take(event); return; }
        hand = null;
        const fingers = [...event.touches];
        if (!page.fullscreen() || page.small || fingers.length > 2 || !fingers.every(onPlayer)) return;
        if (fingers.length === 1 && !(zoom && page.onVideo?.(event))) return;
        // Not taken yet: two fingers that tap twice are YouTube's.
        hand = { on: false, over: false, target: fingers[0].target, start: fingers.map(({ clientX, clientY }) => ({ clientX, clientY })) };
    }, { capture: true, passive: true });
    window.addEventListener('touchmove', event => {
        if (!hand || !event.isTrusted) return;
        const fingers = [...event.touches].slice(0, 2);
        if (!hand.on) {
            const { start: before } = hand;
            if (fingers.length !== before.length) { hand = null; return; }
            if (fingers.length === 1) {
                const right = fingers[0].clientX - before[0].clientX, down = fingers[0].clientY - before[0].clientY, upright = Math.abs(down) > Math.abs(right);
                if (!zoom) { hand = null; return; }
                // Brightness or volume. And where nothing is hidden, a swipe is YouTube's, which ends fullscreen.
                if (Math.hypot(right, down) >= SLACK && upright && (page.onSide(before[0]) || !reach(zoom.height, zoom.roomY))) { hand = null; return; }
                if (upright && page.onSide(before[0])) return;
            }
            // YouTube would begin its own swipe meanwhile.
            take(event);
            if (Math.max(...fingers.map((finger, i) => between(finger, before[i]))) < SLACK) return;
            if (!start()) { hand = null; return; }
            hand.on = true;
            page.letGo(hand.target);
            hold(fingers);
            return;
        }
        take(event);
        if (!hand.over) follow(fingers);
    }, { capture: true, passive: false });
    for (const type of ['touchend', 'touchcancel']) window.addEventListener(type, event => {
        if (!hand || !event.isTrusted) return;
        if (hand.on) take(event);
        if (event.touches.length) return;
        hand = null;
        // As good as its own size: YouTube has all the swipes again.
        if (zoom?.scale < 1.04) reset();
    }, { capture: true, passive: false });
})();
