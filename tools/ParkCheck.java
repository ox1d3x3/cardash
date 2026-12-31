package xyz.ox1de.cardash;

/** Checks Park, Guide and the parking map. CI runs it; needs only a JDK. */
public final class ParkCheck {
    static int ok, bad;
    static long t = 1_800_000_000_000L;
    static double la = -31.95;

    static void is(String what, Object got, Object want) {
        if (String.valueOf(got).equals(String.valueOf(want))) ok++;
        else { bad++; System.out.println("FAILED " + what + ": " + got + ", wanted " + want); }
    }

    static int go(Park p, float v, float acc, int s) { int n = 0; for (int i = 0; i < s; i++) { t += 1000; la += v / 111_195.0; if (p.fix(t, la, 115.86, v, acc)) n++; } return n; }

    static String at(Guide g, float across, float metres) { float[] o = new float[2]; g.at(across, metres, o); return String.format(java.util.Locale.US, "%.3f %.3f", o[0], o[1]); }

    public static void main(String[] a) {
        Park p = new Park();
        is("nothing known", p.known() + " " + go(p, 0, 5, 30) + p.text(), "false 0");
        go(p, 3, 5, 1); go(p, 0, 5, 1);
        is("one jump isn't driving", p.known(), false);
        is("driving is written every 15 s", go(p, 15, 5, 62), 5);
        double before = la;
        is("a stop is written at once", go(p, 0, 8, 1) + " " + p.driving, "1 false");
        is("the place", Math.abs(p.lat - before) < 1e-9, true);
        long stood = p.since;
        go(p, 0, 5, 600); go(p, 1, 5, 3);
        is("parked, then jitter", p.since == stood && Math.abs(p.lat - before) < 1e-9, true);
        go(p, 10, 5, 20);
        double garage = la;
        go(p, 3, 90, 30);
        is("into a garage: the last good fix stays", p.driving + " " + (Math.abs(p.lat - garage) < 1e-9), "true true");
        go(p, 0, 5, 2);
        p.stay(t + 60 * 60_000);
        is("an hour", p.left(t) + " " + p.tell(t), "60 false");
        is("text and back", Park.of(p.text()).text(), p.text());
        is("told once", p.tell(t + 50 * 60_000) + " " + p.tell(t + 51 * 60_000), "true false");
        is("over", p.left(t + 60 * 60_000) + " " + p.left(t + 65 * 60_000), "0 -5");
        go(p, 2, 5, 5);
        is("moving up a little keeps the timer", p.until > 0, true);
        go(p, 12, 5, 5);
        is("driving off ends it", p.until, 0);
        is("rubbish", Park.of("x,1").known() + " " + Park.of("").known() + " " + Park.of("1,2").known(), "false false false");
        String e = Park.event(1_798_707_600_000L);
        is("calendar entry", e.replace('\n', '|'), "BEGIN:VEVENT|SUMMARY:Parking ends|DTSTART:20261231T085000Z|DTEND:20261231T090000Z|END:VEVENT");
        is("fits a code", e.length() <= Qr.MAX && Qr.of(e).length == 37, true);

        Guide g = new Guide(null);
        is("near corners", at(g, 0, 0.5f) + ", " + at(g, 1, 0.5f), "0.100 0.940, 0.900 0.940");
        is("far corners", at(g, 0, 3) + ", " + at(g, 1, 3), "0.330 0.450, 0.670 0.450");
        // a real pinhole camera: 1 m up, looking level, focal length 0.5, the car 2 m wide, the bumper 0.8 m from it
        float n = 0.8f + 0.5f, f = 0.8f + 3;
        Guide r = new Guide(String.format(java.util.Locale.US, "%f,%f,%f,%f,%f,%f,%f,%f", .5 - .5 * .5 / n, .3 + .5 / n, .5 + .5 * .5 / n, .3 + .5 / n, .5 - .5 * .5 / f, .3 + .5 / f, .5 + .5 * .5 / f, .3 + .5 / f));
        is("one metre, as a camera sees it", at(r, 1, 1), String.format(java.util.Locale.US, "%.3f %.3f", .5 + .25 / 1.8, .3 + .5 / 1.8));
        is("two metres", at(r, 0, 2), String.format(java.util.Locale.US, "%.3f %.3f", .5 - .25 / 2.8, .3 + .5 / 2.8));
        is("a corner can't cross over", g.move(2, 0.95f, 0.45f) + " " + g.q[4], "false 0.33");
        is("a corner moves", g.move(2, 0.3f, 0.5f) + " " + new Guide(g.text()).text().equals(g.text()), "true true");
        is("rubbish lines", new Guide("1,2").text() + new Guide("0,0,0,0,0,0,0,0").text().equals(new Guide(null).text()), new Guide(Guide.START).text() + "true");

        int y = -3200000, x = 11400000;
        Limits l = new Limits();
        l.load("-32_114", Limits.make(-32, 114, new int[]{0, 0, 60, y + 500, x, y + 500, x + 1000}, new int[]{1, 0, 0, y + 500, x + 2100, y + 900, x + 2100}));
        is("roads here and in the next cell", l.around(-31.995, 114.0195, 400).size(), 2);
        is("only near ones", l.around(-31.995, 114.005, 300).size(), 1);
        is("not in this block", l.around(-29.5, 114.005, 300).size(), 0);
        System.out.println(ok + " passed, " + bad + " failed");
        if (bad > 0) System.exit(1);
    }
}
