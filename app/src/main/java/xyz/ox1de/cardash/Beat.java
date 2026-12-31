package xyz.ox1de.cardash;

/**
 * How tall the island's music bars are at a moment. Drawn from a few waves and a steady pulse, so they dance
 * without listening to anything; with "Follow the real sound" on, {@link #heard} holds what the unit plays.
 * Plain Java: tools/MotionCheck.java runs it.
 */
final class Beat {
    private Beat() { }

    static final int BANDS = 6;

    /** Loudness per band, low to high, 0..1. null = not listening, or nothing to hear. Kept only for the next frame. */
    static volatile float[] heard;

    /** @param i which bar, @param n of how many, @param ms the time @return 0..1 */
    static float level(int i, int n, long ms) {
        float t = (ms % 600_000) / 1000f;
        float[] h = heard;
        if (h != null) {
            float at = n <= 1 ? 0 : i * (h.length - 1f) / (n - 1);
            int a = (int) at, b = Math.min(h.length - 1, a + 1);
            float e = h[a] + (h[b] - h[a]) * (at - a);
            return clamp(e * (0.86f + 0.14f * (float) Math.sin(t * 11 + i * 2.4f)));       // neighbours don't move as one
        }
        float beat = 1 - t * 1.9f % 1;                                                      // a pulse, 114 a minute
        float low = 1 - i / (float) Math.max(1, n);                                          // the left bars feel it most
        float w = 0.5f + 0.26f * (float) Math.sin(t * 5.3f + i * 1.7f) + 0.18f * (float) Math.sin(t * 8.9f + i * 2.9f);
        return clamp(w * 0.72f + 0.34f * beat * beat * (0.35f + 0.65f * low));
    }

    /** The bars when nothing moves. */
    static float rest(int i) { return i % 4 == 0 ? 0.4f : i % 4 == 1 ? 0.9f : i % 4 == 2 ? 0.6f : 0.78f; }

    static float clamp(float v) { return Math.max(0f, Math.min(1f, v)); }

    /**
     * Turns one measurement of the sound (the Visualizer's FFT bytes) into bands. Rises at once, falls slowly.
     * @return true if there was anything to hear
     */
    static boolean hear(byte[] fft, float[] out) {
        int n = fft.length / 2, lo = 1;
        float all = 0;
        for (int b = 0; b < out.length; b++) {
            int hi = Math.max(lo + 1, (int) Math.round(Math.pow(n * 0.5, (b + 1) / (double) out.length)));
            hi = Math.min(n, hi);
            float top = 0;
            for (int i = lo; i < hi; i++) top = Math.max(top, (float) Math.hypot(fft[2 * i], fft[2 * i + 1]));
            lo = Math.min(hi, n - 1);
            float v = clamp((float) (Math.log1p(top) / Math.log(128)) * 1.05f);
            out[b] = v > out[b] ? v : out[b] + (v - out[b]) * 0.35f;
            all += v;
        }
        return all > 0.05f * out.length;
    }
}
