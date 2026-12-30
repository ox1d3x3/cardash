package xyz.ox1de.cardash;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.Executor;

/**
 * Trips, fill-ups and service reminders. Plain Java, no Android: tools/TripLogCheck.java runs it as is.
 *
 * Everything stays in small text files in the app's own folder. A trip is a line of numbers (when, how
 * far, how long, how fast): the route is not kept, only the last place the car stood.
 *
 * Times come from the GPS, because a head unit's own clock can be wrong for minutes after it starts.
 * CarDash can also be closed at any moment, so the running trip is written down every 15 seconds.
 * All calls on the main thread; the writing itself is handed to {@link #disk}, one job after another.
 */
final class TripLog {

    static final long GAP = 10 * 60_000;       // parked this long: the next move is a new trip
    static final float MIN_M = 200;            // shorter than this is moving the car on the drive
    static final int KEEP = 3000;

    static final class Trip {
        long start, end, movingMs;
        double m;
        float max;                             // m/s
        float avg() { return end > start ? (float) (m / ((end - start) / 1000.0)) : 0; }
        String line() { return String.format(Locale.US, "%d,%d,%d,%.0f,%.1f", start, end, movingMs, m, max); }
        static Trip of(String s) {
            String[] w = s.split(",");
            Trip t = new Trip();
            t.start = Long.parseLong(w[0]);
            t.end = Long.parseLong(w[1]);
            t.movingMs = Long.parseLong(w[2]);
            t.m = Double.parseDouble(w[3]);
            t.max = Float.parseFloat(w[4]);
            return t;
        }
    }

    static final class Fill {
        long t;
        double km, litres, cost;
        boolean full;
        String line() { return String.format(Locale.US, "%d,%.1f,%.2f,%.2f,%d", t, km, litres, cost, full ? 1 : 0); }
        static Fill of(String s) {
            String[] w = s.split(",");
            Fill f = new Fill();
            f.t = Long.parseLong(w[0]);
            f.km = Double.parseDouble(w[1]);
            f.litres = Double.parseDouble(w[2]);
            f.cost = Double.parseDouble(w[3]);
            f.full = w[4].equals("1");
            return f;
        }
    }

    static final class Job {
        String name = "";
        int everyKm, everyMonths;              // 0 = doesn't count
        double lastKm;
        long lastT;
        String line() { return String.format(Locale.US, "%d,%d,%.1f,%d,", everyKm, everyMonths, lastKm, lastT) + name.replace('\n', ' '); }
        static Job of(String s) {
            String[] w = s.split(",", 5);
            Job j = new Job();
            j.everyKm = Integer.parseInt(w[0]);
            j.everyMonths = Integer.parseInt(w[1]);
            j.lastKm = Double.parseDouble(w[2]);
            j.lastT = Long.parseLong(w[3]);
            j.name = w[4];
            return j;
        }
        /** Kilometres left, or NaN if this job doesn't go by distance. */
        double kmLeft(double odo) { return everyKm == 0 ? Double.NaN : lastKm + everyKm - odo; }
        /** Days left, or NaN if this job doesn't go by time. */
        double daysLeft(long now) {
            if (everyMonths == 0) return Double.NaN;
            java.util.Calendar c = java.util.Calendar.getInstance();
            c.setTimeInMillis(lastT);
            c.add(java.util.Calendar.MONTH, everyMonths);
            return (c.getTimeInMillis() - now) / 86_400_000.0;
        }
        /** 2 = overdue, 1 = soon, 0 = fine. */
        int state(double odo, long now) {
            double k = kmLeft(odo), d = daysLeft(now);
            if (k <= 0 || d <= 0) return 2;    // comparisons with NaN are false
            return k <= 500 || d <= 14 ? 1 : 0;
        }
    }

    interface Watcher { void tripChanged(); }

    final File dir;
    Executor disk = Runnable::run;             // slow storage must not hold up the screen: TripService gives a thread
    final List<Trip> trips = new ArrayList<>();
    final List<Fill> fills = new ArrayList<>();
    final List<Job> jobs = new ArrayList<>();
    Trip cur;
    Watcher watcher;

    double totalM;                             // every metre logged, ever
    double odoKm = -1, odoAtM;                 // the odometer as last typed in, and totalM at that moment

    // the last fix
    long lastT;
    double lat = Double.NaN, lon;
    float v;
    private int quick;
    private long savedAt, toldAt;

    TripLog(File dir) {
        this.dir = dir;
        dir.mkdirs();
        for (String s : read("trips.csv")) try { trips.add(Trip.of(s)); } catch (RuntimeException ignored) { }
        for (String s : read("fuel.csv")) try { fills.add(Fill.of(s)); } catch (RuntimeException ignored) { }
        for (String s : read("service.csv")) try { jobs.add(Job.of(s)); } catch (RuntimeException ignored) { }
        for (String s : read("state.txt")) try {
            int eq = s.indexOf('=');
            String k = s.substring(0, eq), x = s.substring(eq + 1);
            switch (k) {
                case "total": totalM = Double.parseDouble(x); break;
                case "odo": odoKm = Double.parseDouble(x); break;
                case "odoAt": odoAtM = Double.parseDouble(x); break;
                case "t": lastT = Long.parseLong(x); break;
                case "lat": lat = Double.parseDouble(x); break;
                case "lon": lon = Double.parseDouble(x); break;
                case "v": v = Float.parseFloat(x); break;
                case "trip": cur = Trip.of(x); break;
                default: break;
            }
        } catch (RuntimeException ignored) { }
    }

    // ------------------------------------------------------------------ driving

    /** One GPS fix: its own time, place, speed in m/s and accuracy in metres. */
    void fix(long t, double la, double lo, float speed, float acc) {
        if (acc > 60 || t <= lastT && lastT - t < 86_400_000L) return;   // too vague, or seen already
        if (speed < 0.6f) speed = 0;
        long dt = t - lastT;
        if (lastT == 0 || dt < 0) dt = Long.MAX_VALUE;
        if (cur != null && (t - cur.end > GAP || t < cur.end)) finish();

        boolean steady = dt <= 5000;
        double step = 0;
        if (steady) step = (v + speed) / 2.0 * dt / 1000;
        else if (cur != null && dt <= GAP && !Double.isNaN(lat)) {       // a tunnel, or CarDash was restarted: straight line
            double d = metres(lat, lon, la, lo);
            if (d > 100 && d / (dt / 1000.0) < 70) step = d;
        }

        if (cur == null) {
            quick = speed >= 2.5f ? quick + 1 : 0;                       // two in a row: not GPS jitter
            if (quick >= 2 && steady) { cur = new Trip(); cur.start = lastT; cur.end = t; }
        }
        if (cur != null && step > 0) {
            cur.m += step;
            totalM += step;
            cur.movingMs += dt;
            cur.end = t;
            if (steady) cur.max = Math.max(cur.max, Math.min(v, speed)); // one wild reading doesn't count
        }
        boolean stopped = speed == 0 && v > 0;
        lastT = t;
        lat = la;
        lon = lo;
        v = speed;
        if (stopped || t - savedAt >= 15_000 || t < savedAt) {
            if (cur != null || t - savedAt >= 60_000 || t < savedAt) save(t);
        }
        if (watcher != null && (t - toldAt >= 5000 || t < toldAt)) { toldAt = t; watcher.tripChanged(); }
    }

    private void finish() {
        Trip t = cur;
        cur = null;
        quick = 0;
        if (t.m < MIN_M) return;
        trips.add(t);
        if (trips.size() > KEEP) {
            trips.subList(0, trips.size() - KEEP).clear();
            writeTrips();
        } else append("trips.csv", t.line());
    }

    private void save(long t) {
        savedAt = t;
        saveState();
    }

    void saveState() {
        List<String> l = new ArrayList<>();
        l.add("total=" + totalM);
        l.add("odo=" + odoKm);
        l.add("odoAt=" + odoAtM);
        l.add("t=" + lastT);
        if (!Double.isNaN(lat)) { l.add("lat=" + lat); l.add("lon=" + lon); }
        l.add("v=" + v);
        if (cur != null) l.add("trip=" + cur.line());
        write("state.txt", l);
    }

    static double metres(double a1, double o1, double a2, double o2) {
        double r = Math.PI / 180, x = Math.sin((a2 - a1) * r / 2), y = Math.sin((o2 - o1) * r / 2);
        double h = x * x + Math.cos(a1 * r) * Math.cos(a2 * r) * y * y;
        return 2 * 6_371_000 * Math.asin(Math.min(1, Math.sqrt(h)));
    }

    /** {metres, moving ms, trips} since a moment, the running trip included. */
    double[] since(long t0) {
        double[] r = new double[3];
        for (int i = trips.size() - 1; i >= 0; i--) if (trips.get(i).start >= t0) add(r, trips.get(i));
        if (cur != null && cur.start >= t0 && cur.m >= MIN_M) add(r, cur);
        return r;
    }

    private static void add(double[] r, Trip t) { r[0] += t.m; r[1] += t.movingMs; r[2]++; }

    void clearTrips() { trips.clear(); cur = null; quick = 0; writeTrips(); saveState(); }

    void forgetPlace() { lat = Double.NaN; lon = 0; saveState(); }

    // ------------------------------------------------------------------ odometer, fuel, service

    /** The odometer now: the reading typed in plus what was driven since. -1 = never typed in. */
    double odo() { return odoKm < 0 ? -1 : odoKm + (totalM - odoAtM) / 1000; }

    void setOdo(double km) { odoKm = km; odoAtM = totalM; saveState(); }

    void addFill(Fill f) {
        int i = fills.size();
        while (i > 0 && fills.get(i - 1).km > f.km) i--;
        fills.add(i, f);
        if (f.km > odo()) setOdo(f.km);
        writeFills();
    }

    void removeFill(Fill f) { fills.remove(f); writeFills(); }

    /** Litres per 100 km between full tanks (the latest six at most), or NaN until there are two. */
    double litresPer100() {
        int last = -1, first = -1, n = 0;
        for (int i = fills.size() - 1; i >= 0 && n < 6; i--) if (fills.get(i).full) { if (last < 0) last = i; first = i; n++; }
        if (n < 2) return Double.NaN;
        double l = 0, km = fills.get(last).km - fills.get(first).km;
        for (int i = first + 1; i <= last; i++) l += fills.get(i).litres;
        return km < 1 ? Double.NaN : l * 100 / km;
    }

    /** What a litre cost at the latest fill-up with a price, or NaN. */
    double litrePrice() {
        for (int i = fills.size() - 1; i >= 0; i--) { Fill f = fills.get(i); if (f.cost > 0 && f.litres > 0) return f.cost / f.litres; }
        return Double.NaN;
    }

    double costPerKm() { return litresPer100() / 100 * litrePrice(); }

    void saveJobs() {
        List<String> l = new ArrayList<>();
        for (Job j : jobs) l.add(j.line());
        write("service.csv", l);
    }

    /** The job that needs doing first, or null if none is due soon. */
    Job due(long now) {
        Job best = null;
        int s = 0;
        for (Job j : jobs) { int x = j.state(Math.max(0, odo()), now); if (x > s) { s = x; best = j; } }
        return best;
    }

    // ------------------------------------------------------------------ files

    private void writeTrips() { List<String> l = new ArrayList<>(); for (Trip t : trips) l.add(t.line()); write("trips.csv", l); }
    private void writeFills() { List<String> l = new ArrayList<>(); for (Fill f : fills) l.add(f.line()); write("fuel.csv", l); }

    private List<String> read(String name) {
        List<String> l = new ArrayList<>();
        File f = new File(dir, name);
        if (!f.exists()) return l;
        try (BufferedReader r = new BufferedReader(new InputStreamReader(new FileInputStream(f), StandardCharsets.UTF_8))) {
            for (String s; (s = r.readLine()) != null; ) if (!s.isEmpty()) l.add(s);
        } catch (IOException ignored) { }
        return l;
    }

    private void append(String name, String line) {
        disk.execute(() -> {
            try (FileOutputStream o = new FileOutputStream(new File(dir, name), true)) {
                o.write((line + "\n").getBytes(StandardCharsets.UTF_8));
                o.getFD().sync();
            } catch (IOException ignored) { }
        });
    }

    /** Written beside the old file, then swapped in: a power cut leaves one or the other, never half. */
    private void write(String name, List<String> lines) {
        File tmp = new File(dir, name + ".new");
        StringBuilder b = new StringBuilder();
        for (String s : lines) b.append(s).append('\n');
        disk.execute(() -> {
            try (FileOutputStream o = new FileOutputStream(tmp)) {
                o.write(b.toString().getBytes(StandardCharsets.UTF_8));
                o.getFD().sync();                                       // really on the storage before the old one goes
            } catch (IOException e) { return; }
            tmp.renameTo(new File(dir, name));
        });
    }
}
