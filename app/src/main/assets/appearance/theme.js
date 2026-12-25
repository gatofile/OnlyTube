// The black theme and the accent color of OnlyTube settings. YouTube names most of its colors, and dark.css
// changes those. The others are written out in YouTube's style sheets, under names that change with every
// version, so this reads the sheets and adds the same rules again in the chosen colors.
(() => {
    'use strict';
    const SAVED = 'onlytube-theme', RULES = 2, MOST_SHEETS = 40;
    const SHEET = /^https:\/\/(?:m|www)\.youtube\.com\//;
    const RED = /#(?:ff0033|ff0000|cc0000|ff2791|f03|f00|c00)(?![0-9a-f])|#(?:ff0033|ff0000)([0-9a-f]{2})(?![0-9a-f])|rgba?\(\s*255[\s,]+0[\s,]+(?:0|51)(?:\s*[,/]\s*([\d.]+%?))?\s*\)/gi;
    const DARK = /#0f0f0f(?![0-9a-f])|rgb\(\s*15[\s,]+15[\s,]+15\s*\)/gi;
    const DARK_PART = /#0f0f0f([0-9a-f]{2})(?![0-9a-f])/gi;
    const DARK_CLEAR = /rgba\(\s*15\s*,\s*15\s*,\s*15\s*,/gi;
    // Text on a light button has the same shade, and must keep it.
    const BACKGROUND = /^\s*(?:background(?:-color|-image)?|--[\w-]*background[\w-]*)\s*:/i;

    function redToAccent(line) {
        return line.replace(RED, (found, alpha, part) => {
            const seen = alpha ? parseInt(alpha, 16) / 2.55 : part ? parseFloat(part) * (part.endsWith('%') ? 1 : 100) : 100;
            return seen >= 100 ? 'var(--ot-accent)' : `color-mix(in srgb,var(--ot-accent) ${Math.round(seen * 10) / 10}%,transparent)`;
        });
    }
    /** YouTube's own names for colors say nothing, so go by what they are used for most. */
    function backgroundNames(css) {
        const uses = new Map();
        const count = (property, by) => {
            for (const [, value] of css.matchAll(property))
                for (const [, name] of value.matchAll(/var\(\s*(--[\w-]+)/g)) uses.set(name, (uses.get(name) || 0) + by);
        };
        count(/[;{\s/]background(?:-color|-image)?\s*:([^;{}]*)/g, 1);
        count(/[;{\s/](?:color|fill|stroke)\s*:([^;{}]*)/g, -1);
        return new Set([...uses].filter(([, balance]) => balance > 0).map(([name]) => name));
    }
    function recolor(line, theme, names) {
        let changed = theme.accent ? redToAccent(line) : line;
        if (theme.black && (BACKGROUND.test(line) || names.has(/^\s*(--[\w-]+)\s*:/.exec(line)?.[1])))
            changed = changed.replace(DARK, '#000').replace(DARK_PART, '#000000$1').replace(DARK_CLEAR, 'rgba(0,0,0,');
        return changed;
    }
    /** Only the rules with one of those colors in them, as strong as the originals: they win by coming later. */
    function changedRules(css, theme) {
        // YouTube names a color twice, for light and then for dark. After a changed one, the next ones must follow too.
        const again = new Set();
        css = css.replace(/\/\*[\s\S]*?\*\//g, '');
        const names = theme.black ? backgroundNames(css) : new Set();
        const stack = [{ head: '', kept: '' }], brace = /[{}]/g;
        let at = 0, match;
        while ((match = brace.exec(css))) {
            const text = css.slice(at, match.index);
            at = match.index + 1;
            if (match[0] === '{') { stack.push({ head: text.slice(text.lastIndexOf(';') + 1).trim(), kept: '', changed: false }); continue; }
            if (stack.length === 1) continue;
            const { head, kept, changed } = stack.pop(), parent = stack.at(-1);
            const moves = /^@(?:-\w+-)?keyframes/.test(parent.head);
            if (head[0] === '@') {
                // An animation is only complete with all of its steps.
                if (kept && (!/keyframes/.test(head) || changed)) parent.kept += `${head}{${kept}}`;
            } else if (moves) {
                const step = recolor(text, theme, names);
                if (step !== text) parent.changed = true;
                parent.kept += `${head}{${step}}`;
            } else {
                const lines = [];
                for (const line of text.split(/;(?![^(]*\))/)) {
                    const now = recolor(line, theme, names);
                    const name = /^\s*(--[\w-]+)\s*:/.exec(line)?.[1];
                    if (now !== line && name) again.add(name);
                    if (now !== line || again.has(name)) lines.push(now.trim());
                }
                if (lines.length) parent.kept += `${head}{${lines.join(';')}}`;
            }
        }
        return stack[0].kept;
    }

    let shown = { black: false, accent: '' }, sheets = {}, style = null, observer = null, saving = null;
    const reading = new Set(), inside = new Map();
    const active = () => shown.black || !!shown.accent;
    const same = theme => theme.black === shown.black && theme.accent === shown.accent;

    function save() {
        clearTimeout(saving);
        // Read before the next page draws; the app's answer comes later.
        saving = setTimeout(() => {
            const kept = Object.fromEntries(Object.entries(sheets).slice(-MOST_SHEETS));
            try { localStorage.setItem(SAVED, JSON.stringify({ ...shown, rules: RULES, sheets: kept })); } catch (_) { /* The app sends it again. */ }
        }, active() ? 300 : 0);
    }
    function draw() {
        const root = document.documentElement;
        if (!active()) { style?.remove(); return; }
        if (!style) { style = document.createElement('style'); style.id = 'onlytube-theme-rules'; }
        const rules = [...Object.values(sheets), ...inside.values()].join('\n');
        if (style.textContent !== rules) style.textContent = rules;
        // After YouTube's sheets, also when the page began without any.
        const last = document.body || document.head;
        if (!style.isConnected || last && style.compareDocumentPosition(last) & Node.DOCUMENT_POSITION_FOLLOWING) root.append(style);
    }
    async function read(link) {
        const url = link.href, theme = shown;
        if (!SHEET.test(url) || url in sheets || reading.has(url)) return;
        reading.add(url);
        try {
            const answer = await fetch(url, { credentials: 'omit' });
            if (!answer.ok) return;
            const rules = changedRules(await answer.text(), theme);
            if (same(theme)) {
                sheets[url] = rules;
                if (rules) draw();
                save();
            }
        } catch (_) { /* The named colors still change. */ }
        finally { reading.delete(url); }
        if (active() && !same(theme)) read(link);
    }
    function readInside(element) {
        if (element === style || inside.has(element)) return;
        inside.set(element, changedRules(element.textContent, shown));
    }
    function found(node) {
        if (node.nodeName === 'LINK' && /\bstylesheet\b/.test(node.rel)) read(node);
        else if (node.nodeName === 'STYLE') { readInside(node); draw(); }
    }
    function readAll() {
        if (!active()) return;
        for (const node of document.querySelectorAll('link[rel~="stylesheet"], style')) found(node);
        draw();
    }
    function show(theme) {
        const color = /^#[0-9a-f]{6}$/i.test(theme.accent || '') ? theme.accent : '';
        const next = { black: theme.black === true, accent: color };
        if (!same(next)) { sheets = {}; inside.clear(); }
        shown = next;
        const root = document.documentElement;
        if (!root) {
            new MutationObserver((_, watch) => { if (document.documentElement) { watch.disconnect(); show(shown); } }).observe(document, { childList: true });
            return;
        }
        root.toggleAttribute('data-onlytube-black', shown.black);
        root.toggleAttribute('data-onlytube-accent', !!color);
        if (color) root.style.setProperty('--ot-accent', color);
        else root.style.removeProperty('--ot-accent');
        draw();
        observer?.disconnect();
        observer = null;
        if (!active()) return;
        readAll();
        // YouTube loads more sheets as pages open.
        let head = document.head;
        observer = new MutationObserver(records => {
            if (!head && document.head) {
                head = document.head;
                observer.observe(head, { childList: true });
                readAll();
                return;
            }
            for (const record of records) {
                for (const node of record.addedNodes) if (node !== style) found(node);
                for (const node of record.removedNodes) inside.delete(node);
            }
            draw();
        });
        if (head) observer.observe(head, { childList: true });
        observer.observe(root, { childList: true });
    }

    globalThis.onlytubeTheme = theme => { show(theme); save(); };
    try {
        // Before the app has ever said anything: its own blue.
        const saved = JSON.parse(localStorage.getItem(SAVED)) || { black: false, accent: '#00aff0' };
        if (saved && typeof saved === 'object' && (saved.black || saved.accent)) {
            shown = { black: saved.black === true, accent: saved.accent || '' };
            if (saved.rules === RULES && saved.sheets && typeof saved.sheets === 'object') sheets = saved.sheets;
            show(saved);
        }
    } catch (_) { /* The app sends it. */ }
    document.addEventListener('DOMContentLoaded', readAll, { once: true });
})();
