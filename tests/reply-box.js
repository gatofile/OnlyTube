// Only for the test phones: device-lab.yml adds it to the app it builds there, never to a release. It puts YouTube's box for a
// reply on the page, and tells in the title where the place to type and the buttons are in what can be seen of the page.
// The address the page was opened with: YouTube may have changed it by now.
if (performance.getEntriesByType('navigation')[0]?.name.includes('onlytube-reply')) {
    const box = document.createElement('div');
    box.id = box.className = 'dialog-container';
    box.innerHTML = '<dialog class="dialog modern-dialog-layout modern-dialog rounded-container" open><dialog-layout class="ytSpecDialogLayoutHost ytSpecDialogLayoutResponsive"><div class="ytSpecDialogLayoutContainer ytSpecDialogLayoutTopPadding"><div class="ytSpecDialogLayoutContent"><div class="ytSpecDialogLayoutContentInner"><textarea class="YtmCommentReplyDialogRendererInput" placeholder="Add a reply..."></textarea></div></div><div class="ytSpecDialogLayoutFooterContainer ytSpecDialogLayoutFooter"><div class="dialog-flex-button"><ytm-button-renderer class="ytSpecDialogLayoutButton ytSpecDialogLayoutDialogButtonsInlineStretched"><button class="ytSpecButtonShapeNextHost ytSpecButtonShapeNextOutline ytSpecButtonShapeNextMono ytSpecButtonShapeNextSizeM">Cancel<div class="contribYtLightShapeStaticRimLight contribYtLightShapeStaticRimLightOutline"></div></button></ytm-button-renderer></div><div class="dialog-flex-button"><ytm-button-renderer class="ytSpecDialogLayoutButton ytSpecDialogLayoutDialogButtonsInlineStretched"><button class="ytSpecButtonShapeNextHost ytSpecButtonShapeNextFilled ytSpecButtonShapeNextCallToAction ytSpecButtonShapeNextSizeM">Reply<div class="contribYtLightShapeStaticRimLight contribYtLightShapeStaticRimLightSolid"></div></button></ytm-button-renderer></div></div></div></dialog-layout></dialog>';
    const seen = window.visualViewport;
    setInterval(() => {
        if (!box.isConnected) document.body.append(box);
        const type = box.querySelector('textarea').getBoundingClientRect(), send = box.querySelectorAll('button')[1].getBoundingClientRect();
        document.title = ['REPLY', type.top - seen.offsetTop, send.bottom - seen.offsetTop, seen.height, document.documentElement.clientHeight, innerWidth, type.width].map(part => Number.isFinite(part) ? Math.round(part) : part).join(' ');
    }, 250);
}
