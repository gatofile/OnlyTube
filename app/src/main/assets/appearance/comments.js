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
    /** YouTube puts the cursor on a button of the box for a reply. */
    async function write() {
        const end = performance.now() + 1500;
        let box;
        while (!(box = document.querySelector('.YtmCommentReplyDialogRendererInput')) && performance.now() < end) await frame();
        await frame();
        await frame();
        box?.focus();
    }
    /** The keyboard covers the page, which stays as high as it was. So the box goes where the page can be seen. Only while it is written in. */
    window.addEventListener('focusin', ({ target }) => {
        const seen = window.visualViewport;
        const around = target.matches?.('.YtmCommentReplyDialogRendererInput') && target.closest('.dialog-container');
        if (!around || !seen || around.hasAttribute('data-onlytube-seen')) return;
        around.setAttribute('data-onlytube-seen', '');
        const follow = () => {
            if (!around.isConnected) {
                for (const type of ['resize', 'scroll']) seen.removeEventListener(type, follow);
                return;
            }
            around.style.setProperty('--onlytube-top', seen.offsetTop + 'px');
            around.style.setProperty('--onlytube-height', seen.height + 'px');
        };
        for (const type of ['resize', 'scroll']) seen.addEventListener(type, follow);
        follow();
    }, true);
    let busy = false;
    async function act({ icon, kind }) {
        busy = true;
        root.setAttribute(BUSY, '');
        let told = false;
        const tell = () => { told = /^#(bottom-sheet|menu)$/.test(location.hash); };
        window.addEventListener('hashchange', tell);
        try {
            let row, end = performance.now() + 1500;
            while (!(row = rowOf(kind))) {
                if (row === null || performance.now() > end) return;
                await frame();
            }
            // The menu is a step in the history, and the browser tells of it later. YouTube would take that for the step back
            // which closes the menu.
            end = performance.now() + 300;
            while (!told && performance.now() < end) await frame();
            if (!row.isConnected) return;
            // Reply closes the menu, and the menu around it does so too. After a tap of a finger YouTube sees that it is closing
            // already. After this one it does not, and goes back twice: out of the video.
            const around = row.closest('bottom-sheet-container ytm-menu-navigation-item-renderer');
            around?.addEventListener('click', event => event.stopPropagation(), { once: true });
            row.click();
            if (kind !== REPLY && !root.hasAttribute('data-onlytube-still'))
                icon.querySelector('c3-icon')?.animate([{ scale: 1 }, { scale: 1.3 }, { scale: 1 }], { duration: 260, easing: 'ease-out' });
            end = performance.now() + 1000;
            while (row.getClientRects().length && performance.now() < end) await frame();
            // motion.js looks at this once more, so that no copy of it slides out.
            await frame();
            if (kind === REPLY) await write();
        } finally { window.removeEventListener('hashchange', tell); busy = false; root.removeAttribute(BUSY); }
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
