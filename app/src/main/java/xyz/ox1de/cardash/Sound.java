package xyz.ox1de.cardash;

import android.media.audiofx.Visualizer;
import android.os.SystemClock;

/**
 * Lets the island's bars follow what the unit plays. Off unless the owner turns it on: Android files this under
 * the microphone permission, though the microphone itself is not used. Only how loud each band is right now is
 * looked at; no sound is kept, written or sent.
 */
final class Sound implements Visualizer.OnDataCaptureListener {
    private Visualizer v;
    private final float[] bands = new float[Beat.BANDS];
    private long heardAt;

    /** @return false if this unit doesn't allow it */
    boolean turn(boolean on) {
        if (on == (v != null)) return true;
        if (!on) { stop(); return true; }
        try {
            v = new Visualizer(0);                              // 0 = everything that plays
            v.setEnabled(false);
            v.setCaptureSize(Math.max(Visualizer.getCaptureSizeRange()[0], Math.min(256, Visualizer.getCaptureSizeRange()[1])));
            v.setDataCaptureListener(this, Math.min(Visualizer.getMaxCaptureRate(), 15_000), false, true);
            v.setEnabled(true);
            Diag.log("media", "bars follow the sound");
            return true;
        } catch (RuntimeException | UnsatisfiedLinkError e) {
            Diag.log("media", "can't follow the sound: " + e);
            stop();
            return false;
        }
    }

    private void stop() {
        Beat.heard = null;
        if (v == null) return;
        try { v.setEnabled(false); } catch (RuntimeException ignored) { }
        try { v.release(); } catch (RuntimeException ignored) { }
        v = null;
    }

    @Override public void onWaveFormDataCapture(Visualizer x, byte[] w, int rate) { }

    @Override public void onFftDataCapture(Visualizer x, byte[] fft, int rate) {
        if (v == null) return;
        long now = SystemClock.uptimeMillis();
        if (Beat.hear(fft, bands)) heardAt = now;
        Beat.heard = now - heardAt < 1500 ? bands : null;       // a phone's sound may go past Android: the bars dance by themselves then
    }
}
