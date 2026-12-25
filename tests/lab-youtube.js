// Temporary: a video with sound on YouTube's own page.
let events = '';
if (window === top) setTimeout(() => {
    const v = document.createElement('video');
    v.loop = true; v.playsInline = true;
    v.style.cssText = 'position:fixed;top:60px;left:0;width:100%;z-index:99999';
    document.body.append(v);
    const later = f => setTimeout(f, 60), turn = Math.floor(Math.random() * 4);
    const ways = [
        ['mute', () => { v.muted = true; later(() => { v.muted = false; }); }],
        ['volume', () => { v.volume = 0; later(() => { v.volume = 1; }); }],
        ['seek', () => { v.currentTime = v.currentTime + 0.01; }],
        ['pauseseek', () => { v.pause(); v.currentTime = v.currentTime + 0.01; later(() => v.play()); }]];
    onlytubePage.beHeard = asked => { const [name, way] = ways[(asked + turn) % 4]; events += ' FIX-' + name + ' '; way(); };
    let said = 'waiting';
    setInterval(() => { document.title = 'LAB play() ' + said + ' paused ' + v.paused + ' time ' + v.currentTime.toFixed(1) + ' error ' + (v.error && v.error.message) + ' ' + events; }, 500);
    const start = () => v.play().then(() => said = 'ok', e => said = e.name);
    for (const type of ['durationchange', 'loadedmetadata', 'canplay']) v.addEventListener(type, () => events += type + Math.round(performance.now()) + '(' + v.duration + '),');
    if (KIND === 'mse') {
        const media = new MediaSource();
        media.addEventListener('sourceopen', () => {
            const part = media.addSourceBuffer('video/webm; codecs="vp8,opus"');
            part.appendBuffer(Uint8Array.from(atob(CLIP.split(',')[1]), c => c.charCodeAt(0)));
        }, { once: true });
        v.src = URL.createObjectURL(media);
        start();
    } else if (KIND === 'canplay') { v.addEventListener('canplay', start, { once: true }); v.src = CLIP; v.load(); }
    else { v.src = CLIP; start(); }
    for (const type of ['pause', 'play', 'playing']) v.addEventListener(type, () => events += type + Math.round(performance.now()) + ',');
}, 1500);
