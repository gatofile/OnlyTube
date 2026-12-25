(() => {
    const page = globalThis.onlytubePage;
    const say = page?.say ?? (english => english);
    const box = document.createElement('div');
    box.id = 'onlytube-buttons';

    function make(id, message) {
        const button = document.createElement('button');
        button.type = 'button';
        button.id = id;
        button.addEventListener('click', event => {
            if (!event.isTrusted || !settingsPage()?.contains(button)) return;
            event.preventDefault();
            event.stopPropagation();
            browser.runtime.sendNativeMessage('onlytube_settings', message)
                .catch(error => console.warn('OnlyTube could not open its menu', error));
        });
        box.append(button);
        return button;
    }
    const settingsButton = make('onlytube-settings-button', 'open-settings');
    const sleepButton = make('onlytube-sleep-button', 'open-sleep-timer');

    function settingsPage() {
        if (location.pathname !== '/select_site') return null;
        const settings = document.querySelector('ytm-settings');
        if (!settings || settings.closest('[hidden],[aria-hidden="true"]')) return null;
        return settings.querySelector('ytm-setting-category-collection-renderer') || settings;
    }

    function label(button, text) {
        if (button.textContent !== text) button.textContent = text;
    }

    function sync() {
        const settings = settingsPage();
        if (!settings) { box.remove(); return; }
        label(settingsButton, say('OnlyTube settings'));
        label(sleepButton, say('Sleep timer'));
        sleepButton.toggleAttribute('data-active', page?.sleeping === true);
        if (box.parentElement !== settings) settings.prepend(box);
    }

    let pending = false;
    const schedule = () => {
        if (pending) return;
        pending = true;
        requestAnimationFrame(() => { pending = false; sync(); });
    };
    if (page) page.changed = schedule;
    new MutationObserver(schedule).observe(document.documentElement, {
        subtree: true, childList: true, attributes: true,
        attributeFilter: ['hidden', 'aria-hidden']
    });
    window.addEventListener('popstate', schedule);
    sync();
})();
