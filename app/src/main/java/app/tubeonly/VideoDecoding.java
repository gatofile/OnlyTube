package app.tubeonly;

import android.media.MediaCodecInfo;
import android.media.MediaCodecList;
import android.os.Build;
import java.util.Locale;
import org.mozilla.geckoview.GeckoPreferenceController;

/** Which videos the phone decodes with a chip of its own. The browser engine takes the others too and decodes them with the
 * processor, and YouTube sends them to any phone with enough cores: that empties the battery. */
final class VideoDecoding {
    final boolean av1, vp9, h264;

    private VideoDecoding(boolean av1, boolean vp9, boolean h264) { this.av1 = av1; this.vp9 = vp9; this.h264 = h264; }

    static VideoDecoding ofPhone() {
        boolean av1 = false, vp9 = false, h264 = false;
        for (MediaCodecInfo codec : new MediaCodecList(MediaCodecList.REGULAR_CODECS).getCodecInfos()) {
            if (codec.isEncoder() || !chip(codec)) continue;
            for (String type : codec.getSupportedTypes()) {
                if ("video/av01".equalsIgnoreCase(type)) av1 = true;
                else if ("video/x-vnd.on2.vp9".equalsIgnoreCase(type)) vp9 = true;
                else if ("video/avc".equalsIgnoreCase(type)) h264 = true;
            }
        }
        return new VideoDecoding(av1, vp9, h264);
    }

    private static boolean chip(MediaCodecInfo codec) {
        if (Build.VERSION.SDK_INT >= 29) return codec.isHardwareAccelerated();
        String name = codec.getName().toLowerCase(Locale.ROOT);
        return !name.startsWith("omx.google.") && !name.startsWith("c2.android.") && !name.startsWith("c2.google.") && !name.contains(".sw.");
    }

    /** Something has to be left that the phone decodes well; without that, everything stays. */
    boolean offersAv1() { return av1 || !vp9 && !h264; }
    boolean offersVp9() { return vp9 || !h264; }

    /** The engine keeps this for the next start. Looking takes a moment, so not on the main thread. */
    static void choose(TubeApp app) {
        new Thread(() -> {
            VideoDecoding phone;
            try { phone = ofPhone(); }
            catch (RuntimeException error) { EventLog.w("OnlyTube", "Cannot tell what the phone decodes", error); return; }
            app.ui.post(() -> {
                app.decoding = phone;
                EventLog.add("Video decoding", phone.toString());
                offer("media.av1.enabled", phone.offersAv1());
                offer("media.mediasource.vp9.enabled", phone.offersVp9());
            });
        }, "onlytube-decoding").start();
    }

    private static void offer(String pref, boolean on) {
        GeckoPreferenceController.setGeckoPref(pref, on, GeckoPreferenceController.PREF_BRANCH_USER)
            .accept(done -> {}, error -> EventLog.w("OnlyTube", "Cannot choose the kinds of video", error));
    }

    private static String said(String name, boolean chip, boolean offered) { return name + (chip ? " by chip" : offered ? " by processor" : " off"); }
    @Override public String toString() { return said("AV1", av1, offersAv1()) + ", " + said("VP9", vp9, offersVp9()) + ", " + said("H.264", h264, true); }
}
