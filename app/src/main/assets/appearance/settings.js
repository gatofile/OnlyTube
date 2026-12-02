(() => {
    const button = document.createElement('button');
    button.type = 'button';
    button.id = 'onlytube-settings-button';
    button.textContent = 'OnlyTube settings';

    function settingsPage() {
        if (location.pathname !== '/select_site') return null;
        const settings = document.querySelector('ytm-settings');
        if (!settings || settings.closest('[hidden],[aria-hidden="true"]')) return null;
        return settings.querySelector('ytm-setting-category-collection-renderer') || settings;
    }

    button.addEventListener('click', event => {
        if (!event.isTrusted || !settingsPage()?.contains(button)) return;
        event.preventDefault();
        event.stopPropagation();
        browser.runtime.sendNativeMessage('onlytube_settings', 'open-settings')
            .catch(error => console.warn('OnlyTube could not open settings', error));
    });

    function sync() {
        const settings = settingsPage();
        if (!settings) button.remove();
        else if (button.parentElement !== settings) settings.prepend(button);
    }

    let pending = false;
    const schedule = () => {
        if (pending) return;
        pending = true;
        requestAnimationFrame(() => { pending = false; sync(); });
    };
    new MutationObserver(schedule).observe(document.documentElement, {
        subtree: true, childList: true, attributes: true,
        attributeFilter: ['hidden', 'aria-hidden']
    });
    window.addEventListener('popstate', schedule);
    sync();
})();
