package xyz.ox1de.cardash;

import java.util.List;

/** Checks for Routines: which rule goes off when. Run by CI; needs only a JDK. */
public final class RoutinesCheck {
    static int ok, bad;
    static void is(String what, Object got, Object want) { if (String.valueOf(got).equals(String.valueOf(want))) ok++; else { bad++; System.out.println("FAILED " + what + ": " + got + ", wanted " + want); } }

    static long t = 1_800_000_000_000L;
    static Routines.Rule rule(Routines r, int when, int value) { Routines.Rule x = new Routines.Rule(); x.when = when; x.value = value; x.name = Routines.WHEN[when]; x.acts.add(new Routines.Act(Routines.PLAY, "")); r.rules.add(x); return x; }
    /** One fix a second; the names of what went off. */
    static String go(Routines r, float v, int s) { StringBuilder b = new StringBuilder(); for (int i = 0; i < s; i++) { t += 1000; for (Routines.Rule x : r.fix(t, v)) b.append(x.when).append(' '); } return b.toString().trim(); }

    public static void main(String[] a) {
        Routines r = new Routines();
        rule(r, Routines.DRIVE, 0);
        rule(r, Routines.PARK, 2);
        rule(r, Routines.FAST, 100);
        is("standing at first", go(r, 0, 400), "");
        is("one jump", go(r, 9, 1) + go(r, 0, 5), "");
        is("driving off", go(r, 10, 5), "1");
        is("only once", go(r, 10, 60), "");
        is("a red light", go(r, 0, 90) + go(r, 12, 30), "");
        is("a long stop counts as parked", go(r, 0, 125), "2");
        is("said once", go(r, 0, 100), "");
        is("moving on within five minutes isn't driving off again", go(r, 10, 20), "");
        is("parked for six minutes", go(r, 0, 360), "2");
        is("then it is", go(r, 10, 5), "1");
        is("over the limit", go(r, 28.5f, 10), "3");
        is("wobbling around it", go(r, 27.5f, 5) + go(r, 28.5f, 5) + go(r, 26, 5) + go(r, 28.5f, 5), "");
        is("again after slowing down", go(r, 20, 5) + go(r, 28.5f, 5), "3");
        go(r, 10, 5); go(r, 0, 10);
        t += 9 * 3600_000L;
        is("asleep overnight: parking is old news", go(r, 0, 200), "");
        is("next morning", go(r, 10, 3), "1");
        Routines r2 = new Routines();
        rule(r2, Routines.DRIVE, 0);
        r2.movedAt = r.movedAt;
        is("restarted mid-drive", go(r2, 15, 10), "");
        Routines r3 = new Routines();
        rule(r3, Routines.DRIVE, 0);
        is("first time ever", go(r3, 15, 10), "1");

        Routines.Rule w = new Routines.Rule();
        w.from = 6 * 60; w.to = 9 * 60; w.days = 0b0111110;
        is("Monday 7:00", w.fits(420, 1), true);
        is("Monday 9:00 is past it", w.fits(540, 1), false);
        is("Sunday", w.fits(420, 0), false);
        w.from = 22 * 60; w.to = 5 * 60; w.days = 1 << 5;
        is("Friday 23:00", w.fits(1380, 5), true);
        is("Saturday 1:00 belongs to Friday night", w.fits(60, 6), true);
        is("Friday 1:00 does not", w.fits(60, 5), false);
        is("noon", w.fits(720, 5), false);
        w.from = w.to = -1;
        is("any time", w.fits(720, 5), true);

        r.rules.get(0).name = "Work, 100%\tnow\nyes %09";
        r.rules.get(0).acts.add(new Routines.Act(Routines.SAY, "Hello: you"));
        r.rules.get(1).on = false;
        Routines b = new Routines();
        b.load(r.text() + "9\tnonsense\n1\t77\t0\t-1\t-1\t127\tx\n");
        is("kept and read back", b.text(), r.text());
        is("names survive", b.rules.get(0).name, "Work, 100%\tnow\nyes %09");
        is("words survive", b.rules.get(0).acts.get(1).arg, "Hello: you");
        is("switched off is not due", b.due(Routines.PARK, 0, 0).size(), 0);
        is("switched on is", b.due(Routines.DRIVE, 0, 0).size(), 1);
        is("needs GPS", b.needsGps(), true);
        b.load("1\t0\t0\t-1\t-1\t127\tx\t1:\n");
        is("starting doesn't", b.needsGps(), false);
        System.out.println(ok + " passed, " + bad + " failed");
        if (bad > 0) System.exit(1);
    }
}
