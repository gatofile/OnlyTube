// Temporary: a video with sound on YouTube's own page.
if (window === top) setTimeout(() => {
    const v = document.createElement('video');
    v.loop = true; v.playsInline = true; v.src = CLIP;
    v.style.cssText = 'position:fixed;top:60px;left:0;width:100%;z-index:99999';
    document.body.append(v);
    let said = 'waiting';
    setInterval(() => { document.title = 'LAB play() ' + said + ' paused ' + v.paused + ' time ' + v.currentTime.toFixed(1) + ' error ' + (v.error && v.error.message); }, 500);
    v.play().then(() => said = 'ok', e => said = e.name);
    setTimeout(() => v.pause(), 20000);
    setTimeout(() => v.play(), 21000);
}, 1500);
