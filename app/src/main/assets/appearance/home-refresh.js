(() => {
    const pullThreshold = 72;
    const logo = 'ytm-mobile-topbar-renderer .mobile-topbar-logo, '
        + 'ytm-mobile-topbar-renderer .mobile-topbar-header-endpoint, '
        + 'ytm-mobile-topbar-renderer [aria-label="YouTube Home"]';
    const blocked = 'input,textarea,select,[contenteditable="true"],[role="dialog"],[aria-modal="true"],#onlytube-mini';
    const isHome = () => location.pathname === '/' && !document.fullscreenElement;
    let pull = null;
    let lastRefresh = -Infinity;

    // The circle that comes down with the finger.
    let circle = null;
    function showPull(distance, turning = false) {
        if (!(distance > 0)) { circle?.remove(); circle = null; return; }
        if (!circle) {
            circle = document.createElement('div');
            circle.id = 'onlytube-pull';
            circle.setAttribute('aria-hidden', 'true');
            circle.append(document.createElement('i'));
            document.body.append(circle);
        }
        const part = Math.min(1, distance / pullThreshold);
        circle.style.setProperty('--pull', part);
        circle.toggleAttribute('data-ready', part === 1);
        circle.toggleAttribute('data-turning', turning);
        // Without an answer it must not stay.
        if (turning) { const shown = circle; setTimeout(() => { if (circle === shown) showPull(0); }, 6000); }
    }

    function refresh() {
        const now = performance.now();
        if (!isHome() || now - lastRefresh < 1200) return;
        lastRefresh = now;
        showPull(pullThreshold, true);
        window.scrollTo(0, 0);
        // Loading the page again would end the video in the corner. A link to Home makes YouTube ask for new videos,
        // which its logo and its Home tab do not.
        if (globalThis.onlytubePage?.mini) {
            const link = document.createElement('a'), videos = document.querySelector('.page-container');
            link.href = '/';
            link.hidden = true;
            (document.querySelector('ytm-app') || document.body).append(link);
            document.dispatchEvent(new Event('onlytube-refresh'));
            link.click();
            link.remove();
            const first = () => document.querySelector('.page-container a[href*="/watch?"]'), before = first(), address = before?.href;
            const done = () => { came.disconnect(); clearTimeout(last); showPull(0); }, last = setTimeout(done, 5000);
            // Pictures that load in the old list are not the answer.
            const came = new MutationObserver(() => { const now = first(); if (now && (now !== before || now.href !== address)) done(); });
            if (videos) came.observe(videos, { childList: true, subtree: true });
            return;
        }
        browser.runtime.sendNativeMessage('onlytube_settings', 'refresh-home')
            .catch(error => console.warn('OnlyTube could not refresh Home', error));
    }

    window.addEventListener('click', event => {
        if (!event.isTrusted || !isHome() || globalThis.onlytubePage?.mini || !event.target.closest?.(logo)) return;
        event.preventDefault();
        event.stopImmediatePropagation();
        refresh();
    }, true);

    function atTop(target) {
        if (window.scrollY > 1 || (document.scrollingElement?.scrollTop ?? 0) > 1) return false;
        for (let node = target; node instanceof Element; node = node.parentElement) {
            if (node.scrollTop > 1) return false;
        }
        return true;
    }

    window.addEventListener('touchstart', event => {
        pull = null;
        if (!event.isTrusted || event.touches.length !== 1 || !isHome()
                || event.target.closest?.(blocked) || !atTop(event.target)) return;
        const touch = event.touches[0];
        pull = { id: touch.identifier, x: touch.clientX, y: touch.clientY };
    }, { capture: true, passive: true });

    window.addEventListener('touchmove', event => {
        if (!pull) return;
        const touch = event.touches[0];
        if (!touch || event.touches.length !== 1 || touch.identifier !== pull.id || !isHome()) {
            pull = null;
            showPull(0);
            return;
        }
        const dy = touch.clientY - pull.y;
        const dx = Math.abs(touch.clientX - pull.x);
        if (dy < -12 || (dx > 16 && dx > dy)) {
            pull = null;
            showPull(0);
        } else if ((pull.begun || dy > 12 && dy > dx) && event.cancelable) {
            pull.begun = true;
            event.preventDefault();
            showPull(dy - 12);
        }
    }, { capture: true, passive: false });

    window.addEventListener('touchend', event => {
        if (!pull) return;
        const start = pull;
        pull = null;
        showPull(0);
        const touch = Array.from(event.changedTouches).find(point => point.identifier === start.id);
        if (!event.isTrusted || !touch || event.touches.length || !atTop(event.target)) return;
        const dy = touch.clientY - start.y;
        const dx = Math.abs(touch.clientX - start.x);
        if (dy >= pullThreshold && dx < dy * 0.65) refresh();
    }, { capture: true, passive: true });

    window.addEventListener('touchcancel', () => { pull = null; showPull(0); }, true);
})();
