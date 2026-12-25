// One row on YouTube's settings page, drawn like YouTube's own, that opens OnlyTube settings.
(() => {
    const page = globalThis.onlytubePage;
    const say = page?.say ?? (english => english);
    const box = document.createElement('div');
    box.id = 'onlytube-buttons';

    const button = document.createElement('button'), text = document.createElement('span');
    button.type = 'button';
    button.id = 'onlytube-settings-button';
    button.addEventListener('click', event => {
        if (!event.isTrusted || !settingsPage()?.contains(button)) return;
        event.preventDefault();
        event.stopPropagation();
        browser.runtime.sendNativeMessage('onlytube_settings', 'open-settings')
            .catch(error => console.warn('OnlyTube could not open its menu', error));
    });
    // Sliders: YouTube's first row already has the gear.
    const SVG = 'http://www.w3.org/2000/svg';
    const icon = document.createElementNS(SVG, 'svg'), lines = document.createElementNS(SVG, 'path');
    icon.setAttribute('viewBox', '0 0 24 24');
    icon.setAttribute('aria-hidden', 'true');
    lines.setAttribute('d', 'M3 7h9M18 7h3M15 4a3 3 0 1 0 0 6 3 3 0 0 0 0-6ZM3 17h3M12 17h9M9 14a3 3 0 1 0 0 6 3 3 0 0 0 0-6Z');
    icon.append(lines);
    button.append(icon, text);
    box.append(button);

    function settingsPage() {
        if (location.pathname !== '/select_site') return null;
        const settings = document.querySelector('ytm-settings');
        if (!settings || settings.closest('[hidden],[aria-hidden="true"]')) return null;
        return settings.querySelector('ytm-setting-category-collection-renderer') || settings;
    }

    function sync() {
        const settings = settingsPage();
        if (!settings) { box.remove(); return; }
        const words = say('OnlyTube settings');
        if (text.textContent !== words) text.textContent = words;
        if (box.parentElement !== settings) settings.prepend(box);
    }

    let pending = false;
    const schedule = () => {
        if (pending) return;
        pending = true;
        requestAnimationFrame(() => { pending = false; sync(); });
    };
    page?.changes.add(schedule);
    new MutationObserver(schedule).observe(document.documentElement, {
        subtree: true, childList: true, attributes: true,
        attributeFilter: ['hidden', 'aria-hidden']
    });
    window.addEventListener('popstate', schedule);
    sync();
})();
