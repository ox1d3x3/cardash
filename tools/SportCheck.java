package xyz.ox1de.cardash;

/** Checks for the stopwatch of the sport look. Run by CI; needs only a JDK. */
public final class SportCheck {
    static int ok, bad;
    static void is(String what, Object got, Object want) { if (String.valueOf(got).equals(String.valueOf(want))) ok++; else { bad++; System.out.println("FAILED " + what + ": " + got + ", wanted " + want); } }

    /** Stands still, then gains so many km/h a second from "go" on, read every step ms and rounded like a plug does. */
    static Sport run(int from, int step, float gain, boolean whole, int go) {
        Sport s = new Sport();
        for (int t = 0; t < 40_000 && s.state != Sport.DONE; t += step) {
            float v = Math.max(0, (t - go) / 1000f * gain);
            s.speed(whole ? (int) v : v, t, from);
        }
        return s;
    }

    static void near(String what, float got, float want, float off) { is(what + " " + got, Math.abs(got - want) <= off, true); }

    public static void main(String[] a) {
        for (int go = 3000; go < 4000; go += 170) {
            Sport s = run(Sport.PLUG, 250, 10, true, go);
            is("done", s.state, Sport.DONE);
            near("10 s car by plug, off at " + go, s.last, 10, 0.25f);
            near("8 s car by GPS, off at " + go, run(Sport.GPS, 1000, 12.5f, false, go).last, 8, 0.5f);
        }
        Sport s = new Sport();
        for (int t = 0; t < 1500; t += 250) s.speed(0, t, Sport.PLUG);
        is("ready after a second", s.state, Sport.READY);
        s.speed(5, 1500, Sport.PLUG); s.speed(20, 2500, Sport.PLUG); s.speed(40, 3500, Sport.PLUG);
        is("running", s.state, Sport.RUNNING);
        s.speed(20, 4000, Sport.PLUG);
        is("braking ends it", s.state, Sport.MOVING);
        s.speed(120, 5000, Sport.PLUG);
        is("no time without a stop", s.state + " " + s.last, "0 0.0");
        s = new Sport();
        for (int t = 0; t < 2000; t += 250) s.speed(0, t, Sport.PLUG);
        s.speed(10, 2000, Sport.PLUG); s.speed(20, 2500, Sport.PLUG); s.speed(110, 9000, Sport.PLUG);
        is("a hole in the readings gives no time", s.last, 0f);
        s = new Sport();
        s.speed(50, 1000, Sport.PLUG); s.speed(0, 1500, Sport.GPS);
        is("the plug is preferred", s.source, Sport.PLUG);
        s.speed(0, 5000, Sport.GPS);
        is("GPS when the plug is quiet", s.source, Sport.GPS);
        is("ring", Sport.top(6000) + " " + Sport.top(4500) + " " + Sport.top(6500) + " " + Sport.top(8000), "7000 6000 8000 9000");
        System.out.println(ok + " passed, " + bad + " failed");
        if (bad > 0) System.exit(1);
    }
}
