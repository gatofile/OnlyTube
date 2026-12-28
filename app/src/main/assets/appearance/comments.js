// Like, dislike and reply below a comment. YouTube only draws them: a tap anywhere on a comment opens its menu, where the
// same three are. Here a tap on one of them does it: the menu opens unseen, and its row is tapped. When the row is not
// there for certain, the menu is shown as YouTube does.
(() => {
    'use strict';
    const page = globalThis.onlytubePage;
    if (!page) return;
    const root = document.documentElement, BUSY = 'data-onlytube-comment', ICONS = '.YtmCommentRendererIcons', TOGGLE = 'ytm-toggle-menu-service-item-renderer';
    const MENU = ':is(bottom-sheet-container, #menu)', LIKE = 0, DISLIKE = 1, REPLY = 2, ROOM = 10;
    const frame = () => new Promise(done => requestAnimationFrame(done));

    /** By the place of the finger: the browser may name the whole comment, which is one button, as what was tapped. */
    function iconAt({ target, clientX, clientY }) {
        const comment = target.closest?.('.YtmCommentRendererContent');
        if (!comment || target.closest('a, .YtmCommentRendererMenu')) return null;
        const dots = comment.querySelector('.YtmCommentRendererMenu')?.getBoundingClientRect();
        if (dots && clientX >= dots.left && clientX <= dots.right && clientY >= dots.top && clientY <= dots.bottom) return null;
        const icons = [...comment.querySelectorAll(ICONS)];
        const found = icons.map((icon, kind) => {
            const box = icon.getBoundingClientRect();
            const right = Math.max(box.left - clientX, clientX - box.right, 0), down = Math.max(box.top - clientY, clientY - box.bottom, 0);
            return { icon, kind, far: box.width > 0 && right <= ROOM && down <= ROOM ? right + down : Infinity };
        }).sort((a, b) => a.far - b.far)[0];
        return found?.far < Infinity && found.kind <= REPLY ? found : null;
    }
    /** The menu has Reply, Like, Dislike, and then what differs, such as Report. Undefined while there is no menu. */
    function rowOf(kind) {
        const menu = document.querySelector(`${MENU} ${TOGGLE}`)?.parentElement;
        if (!menu) return undefined;
        const rows = [...menu.children], votes = rows.filter(row => row.matches(TOGGLE)), first = rows.indexOf(votes[0]);
        if (votes.length !== 2 || rows[first + 1] !== votes[1]) return null;
        const row = kind === REPLY ? first === 1 && rows[0] : votes[kind === LIKE ? 0 : 1];
        return row && row.querySelector('.menu-item-button') || null;
    }
    let busy = false;
    async function act({ icon, kind }) {
        busy = true;
        root.setAttribute(BUSY, '');
        try {
            let row, end = performance.now() + 1500;
            while (!(row = rowOf(kind))) {
                if (row === null || performance.now() > end) return;
                await frame();
            }
            // Its step in the history is made a moment later. Without that YouTube would not close it again.
            end = performance.now() + 300;
            while (!/^#(bottom-sheet|menu)$/.test(location.hash) && performance.now() < end) await frame();
            if (!row.isConnected) return;
            row.click();
            if (kind !== REPLY && !root.hasAttribute('data-onlytube-still'))
                icon.querySelector('c3-icon')?.animate([{ scale: 1 }, { scale: 1.3 }, { scale: 1 }], { duration: 260, easing: 'ease-out' });
            end = performance.now() + 1000;
            while (row.getClientRects().length && performance.now() < end) await frame();
            // motion.js looks at this once more, so that no copy of it slides out.
            await frame();
        } finally { busy = false; root.removeAttribute(BUSY); }
    }
    window.addEventListener('click', event => {
        if (!event.isTrusted || page.small) return;
        const found = iconAt(event);
        if (!found) return;
        // The one before is on its way.
        if (busy) { event.preventDefault(); event.stopImmediatePropagation(); return; }
        act(found);
    }, true);
})();
