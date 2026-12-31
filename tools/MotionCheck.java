package xyz.ox1de.cardash;

/** Checks for Spring and Beat: the island's movement. Run by CI; needs only a JDK. */
public final class MotionCheck {
    static int ok, bad;
    static void is(String what, Object got, Object want) { if (String.valueOf(got).equals(String.valueOf(want))) ok++; else { bad++; System.out.println("FAILED " + what + ": " + got + ", wanted " + want); } }

    /** @return seconds until still, or -1 */
    static float run(Spring s, float dt) { for (int i = 0; i < 2000; i++) if (!s.step(dt)) return i * dt; return -1; }

    public static void main(String[] a) {
        for (float dt : new float[]{1 / 60f, 1 / 30f, 0.05f, 0.1f}) {
            Spring s = new Spring(116, 210, 0.68f, 0.1f);
            s.to = 560;
            float top = 0, t = 0;
            for (int i = 0; i < 400 && s.step(dt); i++) { top = Math.max(top, s.x); t += dt; }
            is("arrives at " + dt, s.x, 560f);
            is("swings a little at " + dt, top > 561 && top < 640, true);
            is("soon at " + dt, t < 1.2f, true);
        }
        Spring s = new Spring(0, 300, 1f, 0.01f);
        s.to = 1;
        float top = 0;
        while (s.step(1 / 60f)) top = Math.max(top, s.x);
        is("a calm spring doesn't swing", top <= 1.0001f, true);
        is("still costs nothing", s.still() + " " + s.step(1), "true false");
        s = new Spring(0, 230, 0.72f, 0.1f);
        s.to = 100;
        for (int i = 0; i < 6; i++) s.step(1 / 60f);
        float v = s.v;
        s.to = 0;
        s.step(1 / 60f);
        is("turned round halfway it keeps its speed at first", v > 0 && s.v > 0, true);
        is("and gets there", run(s, 1 / 60f) > 0 && s.x == 0, true);
        s.to = 50; s.set(7);
        is("set puts it there", s.x + " " + s.to + " " + s.still(), "7.0 7.0 true");

        float lo = 1, hi = 0, jump = 0;
        for (int i = 0; i < 15; i++) for (long t = 0; t < 20_000; t += 16) {
            float l = Beat.level(i, 15, t);
            lo = Math.min(lo, l); hi = Math.max(hi, l);
        }
        is("bars stay inside", lo >= 0 && hi <= 1, true);
        is("bars really move", lo < 0.2f && hi > 0.8f, true);
        Beat.heard = new float[]{1, 0, 0, 0, 0, 0};
        is("the real sound leads", Beat.level(0, 6, 0) > 0.7f && Beat.level(5, 6, 0) == 0, true);
        is("one bar only", Beat.level(0, 1, 0) > 0.7f, true);
        Beat.heard = null;

        float[] out = new float[Beat.BANDS];
        is("silence", Beat.hear(new byte[256], out), false);
        byte[] f = new byte[256];
        f[2] = 120; f[3] = 60;                       // a deep note
        is("a deep note is heard", Beat.hear(f, out) + " " + (out[0] > 0.8f) + " " + (out[5] == 0), "true true true");
        float was = out[0];
        Beat.hear(new byte[256], out);
        is("and fades", out[0] < was && out[0] > 0.3f, true);
        f = new byte[256];
        f[2 * 60] = -128; f[2 * 60 + 1] = -128;
        out = new float[Beat.BANDS];
        Beat.hear(f, out);
        is("a high one is on the right, and never too tall", out[0] == 0 && out[5] > 0.8f && out[5] <= 1, true);
        is("tiny measurements don't break it", Beat.hear(new byte[4], new float[Beat.BANDS]), false);
        System.out.println(ok + " passed, " + bad + " failed");
        if (bad > 0) System.exit(1);
    }
}
