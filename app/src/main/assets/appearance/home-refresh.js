(() => {
    const pullThreshold = 72;
    const logo = 'ytm-mobile-topbar-renderer .mobile-topbar-logo, '
        + 'ytm-mobile-topbar-renderer .mobile-topbar-header-endpoint, '
        + 'ytm-mobile-topbar-renderer [aria-label="YouTube Home"]';
    const blocked = 'input,textarea,select,[contenteditable="true"],[role="dialog"],[aria-modal="true"]';
    const isHome = () => location.pathname === '/' && !document.fullscreenElement;
    let pull = null;
    let lastRefresh = -Infinity;

    function refresh() {
        const now = performance.now();
        if (!isHome() || now - lastRefresh < 1200) return;
        lastRefresh = now;
        window.scrollTo(0, 0);
        browser.runtime.sendNativeMessage('onlytube_settings', 'refresh-home')
            .catch(error => console.warn('OnlyTube could not refresh Home', error));
    }

    window.addEventListener('click', event => {
        if (!event.isTrusted || !isHome() || !event.target.closest?.(logo)) return;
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
            return;
        }
        const dy = touch.clientY - pull.y;
        const dx = Math.abs(touch.clientX - pull.x);
        if (dy < -12 || (dx > 16 && dx > dy)) {
            pull = null;
        } else if (dy > 12 && dy > dx && event.cancelable) {
            event.preventDefault();
        }
    }, { capture: true, passive: false });

    window.addEventListener('touchend', event => {
        if (!pull) return;
        const start = pull;
        pull = null;
        const touch = Array.from(event.changedTouches).find(point => point.identifier === start.id);
        if (!event.isTrusted || !touch || event.touches.length || !atTop(event.target)) return;
        const dy = touch.clientY - start.y;
        const dx = Math.abs(touch.clientX - start.x);
        if (dy >= pullThreshold && dx < dy * 0.65) refresh();
    }, { capture: true, passive: true });

    window.addEventListener('touchcancel', () => { pull = null; }, true);
})();
