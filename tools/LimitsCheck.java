package xyz.ox1de.cardash;

import java.nio.file.Files;
import java.nio.file.Paths;

/** Checks for Limits: which road you are on and what may be driven there. Run by CI; needs only a JDK. */
public final class LimitsCheck {
    static int ok, bad;
    static void is(String what, Object got, Object want) { if (String.valueOf(got).equals(String.valueOf(want))) ok++; else { bad++; System.out.println("FAILED " + what + ": " + got + ", wanted " + want); } }

    static double lat, lon;
    /** n fixes, moving east (dx) and north (dy) in 0.00001 degrees each. */
    static String go(Limits l, int n, int dx, int dy, double acc) {
        double b = dx == 0 && dy == 0 ? Double.NaN : (Math.toDegrees(Math.atan2(dx * Math.cos(Math.toRadians(lat)), dy)) + 360) % 360;
        StringBuilder s = new StringBuilder();
        for (int i = 0; i < n; i++) { lat += dy / 1e5; lon += dx / 1e5; if (l.fix(lat, lon, b, acc)) s.append(l.limit()).append(' '); }
        return s.toString().trim();
    }
    static void at(double a, double o) { lat = a; lon = o; }

    public static void main(String[] a) throws Exception {
        if (a.length > 0) { real(a); return; }
        is("block south-east", Limits.block(-31.95, 115.86), "-32_114");
        is("block on the line", Limits.block(-32.0, 116.0), "-32_116");
        is("block north-west", Limits.block(51.5, -0.12), "50_-2");

        // block -32_114: cell 0 is at -32.00000, 114.00000. A 60 road going east, a 100 road 25 m north of it with
        // each direction apart, an 80 road crossing north, and one with no limit further on.
        int Y = -3200000, X = 11400000;
        byte[] f = Limits.make(-32, 114,
                new int[]{0, 0, 60, Y + 500, X, Y + 500, X + 1000},
                new int[]{0, 0, 70, Y + 500, X + 1000, Y + 500, X + 1500},
                new int[]{0, 0, 0, Y + 500, X + 1500, Y + 500, X + 2100},
                new int[]{0, 0, 80, Y, X + 600, Y + 2000, X + 600},
                new int[]{0, 1, 110, Y + 1500, X, Y + 1500, X + 2000},
                new int[]{0, 2, 90, Y + 1500, X, Y + 1500, X + 2000},
                new int[]{1, 4, 55, Y + 500, X + 2000, Y + 500, X + 4000});
        Limits l = new Limits();
        is("a real block", l.load("-32_114", f), true);
        is("loaded", l.has("-32_114") + " " + l.has("-32_116"), "true false");
        at(-31.995, 114.0);
        is("onto the road", go(l, 5, 15, 0, 5), "60");
        is("past the crossing road", go(l, 55, 15, 0, 5), "");
        is("the next stretch, not at the first fix", go(l, 13, 15, 0, 5), "70");
        is("a gap isn't shown at once", go(l, 27, 15, 0, 5), "");
        is("then no sign", go(l, 10, 15, 0, 5), "0");
        is("miles", go(l, 40, 15, 0, 5) + " " + l.mph(), "55 true");
        l.reset();
        at(-32.0, 114.006);
        is("north on the crossing road", go(l, 20, 0, 20, 5), "80");
        l.reset();
        at(-31.985, 114.0);
        is("one way", go(l, 10, 20, 0, 5), "110");
        l.reset();
        at(-31.985, 114.015);
        is("the other way", go(l, 10, -20, 0, 5), "90");
        l.reset();
        at(-31.99, 114.012);
        is("far from any road", go(l, 10, 20, 0, 5), "");
        l.reset();
        at(-31.995, 114.001);
        is("standing on it", go(l, 5, 0, 0, 5), "60");
        at(-31.9948, 114.001);
        is("a loose fix 22 m off still counts", go(l, 3, 15, 0, 15) + l.limit(), "60");
        is("empty cell", go(l, 1, 0, 0, 5) + new Limits().fix(-31.5, 114.5, 0, 5), "false");
        is("not a block", new Limits().load("x", new byte[]{1, 2, 3}) + " " + new Limits().load("x", (byte[]) null), "false false");
        Limits cut = new Limits();
        cut.load("-32_114", java.util.Arrays.copyOf(f, f.length - 60));
        at(-31.995, 114.0);
        is("a damaged file knows nothing", go(cut, 5, 15, 0, 5), "");
        is("km/h to mph", Limits.in(100, false, true) + " " + Limits.in(65, true, false) + " " + Limits.in(60, false, false), "62 105 60");
        System.out.println(ok + " passed, " + bad + " failed");
        if (bad > 0) System.exit(1);
    }

    /** By hand: LimitsCheck FOLDER lat lon bearing: what a real block says there, and how long it takes. */
    static void real(String[] a) throws Exception {
        double la = Double.parseDouble(a[1]), lo = Double.parseDouble(a[2]), b = Double.parseDouble(a[3]);
        String n = Limits.block(la, lo);
        Limits l = new Limits();
        l.load(n, Files.readAllBytes(Paths.get(a[0], n + ".lim")));
        long t = System.nanoTime();
        l.fix(la, lo, b, 5);
        long first = System.nanoTime() - t;
        for (int i = 0; i < 2000; i++) l.fix(la, lo, b, 5);
        t = System.nanoTime();
        for (int i = 0; i < 1000; i++) l.fix(la, lo, b, 5);
        System.out.println(n + " limit " + l.limit() + (l.mph() ? " mph" : " km/h") + ", first " + first / 1000 + " us, then " + (System.nanoTime() - t) / 1000000 + " us");
    }
}
