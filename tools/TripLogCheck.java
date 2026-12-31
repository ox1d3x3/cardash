package xyz.ox1de.cardash;

import java.io.File;
import java.nio.file.Files;

/** Checks for TripLog and Qr. Run by CI; needs only a JDK. With an argument, writes that text's QR code as a picture (PBM) to standard output. */
public final class TripLogCheck {
    static int ok, bad;
    static void is(String what, boolean x) { if (x) ok++; else { bad++; System.out.println("FAILED " + what); } }
    static void near(String what, double got, double want, double by) { is(what + ": " + got + ", wanted " + want, Math.abs(got - want) <= by); }

    static final long T0 = 1_800_000_000_000L;
    static double la = -30, lo = 120;
    static long t;
    /** Drives north at a speed for some seconds, one fix each. */
    static void go(TripLog l, float v, int s) { for (int i = 0; i < s; i++) { t += 1000; la += v / 111_195.0; l.fix(t, la, lo, v, 5); } }

    public static void main(String[] a) throws Exception {
        if (a.length > 0) {
            boolean[][] m = Qr.of(a[0]);
            int z = 8, q = 4, N = m.length, n = (N + 2 * q) * z;
            StringBuilder b = new StringBuilder("P1\n" + n + " " + n + "\n");
            for (int y = 0; y < n; y++) { for (int x = 0; x < n; x++) { int r = y / z - q, c = x / z - q; b.append(r >= 0 && c >= 0 && r < N && c < N && m[r][c] ? "1 " : "0 "); } b.append('\n'); }
            System.out.print(b);
            return;
        }
        File d = Files.createTempDirectory("trips").toFile();
        TripLog l = new TripLog(d);
        t = T0;
        go(l, 0, 60);
        is("standing still is no trip", l.cur == null);
        t += 1000; l.fix(t, la, lo, 9, 5); go(l, 0, 5);
        is("one jump is no trip", l.cur == null);
        go(l, 20, 600);
        is("driving starts a trip", l.cur != null);
        near("ten minutes at 72 km/h", l.cur.m, 12_000, 50);
        near("top speed", l.cur.max, 20, 0.01);
        go(l, 0, 120);
        go(l, 20, 300);
        is("a red light doesn't split it", l.trips.isEmpty());
        near("distance goes on", l.cur.m, 18_000, 80);
        near("moving time leaves out the light", l.cur.movingMs / 1000.0, 900, 5);
        near("average counts the light", l.cur.avg(), 18_000 / 1020.0, 0.3);
        t += 1000; l.fix(t, la, lo, 60, 5); t += 1000; l.fix(t, la, lo, 20, 5);
        near("a wild speed isn't the top speed", l.cur.max, 20, 0.01);

        // tunnel: no fixes for 60 s, 1.2 km further on
        double before = l.cur.m;
        t += 60_000; la += 1200 / 111_195.0; l.fix(t, la, lo, 20, 5);
        near("a tunnel counts as a straight line", l.cur.m - before, 1200, 5);

        // closed and started again mid-drive: at most 15 s are measured as a straight line instead
        go(l, 20, 31);
        before = l.cur.m;
        TripLog l2 = new TripLog(d);
        is("the trip is still there after a restart", l2.cur != null);
        go(l2, 20, 10);
        near("and lost nothing", l2.cur.m, before + 200, 25);
        l = l2;

        go(l, 0, 5);
        double m = l.cur.m, total = l.totalM;
        t += 8 * 3600_000L;
        go(l, 0, 3);
        is("parked: the trip is filed", l.cur == null && l.trips.size() == 1);
        near("with its distance", l.trips.get(0).m, m, 1);
        go(l, 3, 20); go(l, 0, 2); t += TripLog.GAP + 1000; go(l, 0, 1);
        is("60 metres is not kept as a trip", l.trips.size() == 1);
        is("but counts for the odometer", l.totalM > total + 40);
        go(l, 15, 100); t += TripLog.GAP + 1000; go(l, 0, 1);
        is("the next one is filed too", l.trips.size() == 2 && l.cur == null);
        near("totals", l.since(T0)[0], l.trips.get(0).m + l.trips.get(1).m, 0.1);
        near("totals from later on", l.since(l.trips.get(1).start)[2], 1, 0);
        long lt = l.lastT; total = l.totalM;
        l.fix(lt, la + 1, lo, 30, 5); l.fix(lt + 1000, la + 1, lo, 30, 200);
        is("repeated and vague fixes are ignored", l.lastT == lt && l.totalM == total);
        TripLog l3 = new TripLog(d);
        is("files read back", l3.trips.size() == 2 && l3.cur == null && Math.abs(l3.totalM - l.totalM) < 1);

        // odometer
        is("odometer unknown at first", l.odo() == -1);
        l.setOdo(100_000);
        go(l, 25, 400);
        near("odometer follows", l.odo(), 100_010, 0.1);

        // fuel: 40 L over 500 km, with a part fill in between
        is("no figure yet", Double.isNaN(l.litresPer100()));
        fill(l, 100_100, 45, 90, true); fill(l, 100_300, 10, 21, false);
        is("one full tank says nothing", Double.isNaN(l.litresPer100()));
        fill(l, 100_600, 30, 60, true);
        near("litres per 100 km", l.litresPer100(), 8, 0.001);
        near("cost per km", l.costPerKm(), 0.16, 0.001);
        near("a fill-up moves the odometer on", l.odo(), 100_600, 0.1);
        fill(l, 100_200, 1, 0, false);
        is("fill-ups stay in order", l.fills.get(1).km == 100_200);
        near("price skips fill-ups without one", l.litrePrice(), 2, 0.001);
        is("fill-ups read back", new TripLog(d).fills.size() == 4);

        // service
        TripLog.Job j = new TripLog.Job();
        j.name = "Oil, and filter"; j.everyKm = 10_000; j.everyMonths = 12; j.lastKm = 95_000; j.lastT = T0;
        l.jobs.add(j); l.saveJobs();
        is("not due", j.state(100_600, T0) == 0 && l.due(T0) == null);
        is("soon by distance", j.state(104_600, T0) == 1);
        is("overdue by distance", j.state(105_000, T0) == 2);
        is("soon by date", j.state(95_000, T0 + 355L * 86_400_000) == 1);
        is("overdue by date", j.state(95_000, T0 + 370L * 86_400_000) == 2);
        TripLog.Job k = new TripLog(d).jobs.get(0);
        is("names may hold commas", k.name.equals("Oil, and filter") && k.everyKm == 10_000);
        j.everyKm = 0;
        is("date only", Double.isNaN(j.kmLeft(1)) && j.state(999_999, T0) == 0);
        l.clearTrips(); l.forgetPlace();
        TripLog e = new TripLog(d);
        is("cleared", e.trips.isEmpty() && Double.isNaN(e.lat) && e.fills.size() == 4);

        System.out.println(ok + " passed, " + bad + " failed");
        if (bad > 0) System.exit(1);
    }

    static void fill(TripLog l, double km, double litres, double cost, boolean full) {
        TripLog.Fill f = new TripLog.Fill();
        f.t = T0; f.km = km; f.litres = litres; f.cost = cost; f.full = full;
        l.addFill(f);
    }
}
