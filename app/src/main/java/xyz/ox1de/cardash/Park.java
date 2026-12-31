package xyz.ox1de.cardash;

import java.util.Locale;
import java.util.TimeZone;

/**
 * Where the car was left, since when, and how long it may stay. Plain Java: tools/ParkCheck.java runs it.
 *
 * In a garage the GPS is lost on the way in, so the last good fix is kept while driving too. Times come from
 * the GPS where possible: a head unit's own clock can be most of an hour wrong after a start.
 */
final class Park {
    double lat = Double.NaN, lon;
    long since;                         // the last moment it drove, 0 = never seen
    long until;                         // the parking timer, 0 = off
    boolean driving, told;
    private int quick;
    private float kept = 999;           // accuracy of the place kept
    private long savedAt;

    boolean known() { return !Double.isNaN(lat); }

    /** One GPS fix. @return true when it is worth writing down */
    boolean fix(long t, double la, double lo, float speed, float acc) {
        if (acc > 60) return false;
        if (speed < 0.6f) speed = 0;
        quick = speed >= 2.5f ? quick + 1 : 0;
        boolean was = driving;
        if (quick >= 2) { driving = true; if (speed > 5) { until = 0; told = false; } }      // two in a row: not GPS jitter
        if (!driving) return false;
        if (speed > 0) kept = 999;
        if (speed > 0 || acc < kept) { lat = la; lon = lo; kept = acc; }
        since = t;
        if (speed == 0) { driving = false; savedAt = t; return true; }                          // every stop could be the last one
        if (was && t >= savedAt && t - savedAt < 15_000) return false;
        savedAt = t;
        return true;
    }

    void stay(long end) { until = end; told = false; }

    /** Minutes left, rounded up; 0 or less when it is over. Only while {@link #until} is set. */
    long left(long now) { return Math.floorDiv(until - now + 59_999, 60_000L); }

    /** Once, ten minutes before the end. */
    boolean tell(long now) {
        if (until == 0 || told || left(now) > 10) return false;
        told = true;
        return true;
    }

    /** What a phone turns into a calendar entry, starting ten minutes before the time is up. */
    static String event(long end) {
        java.text.SimpleDateFormat f = new java.text.SimpleDateFormat("yyyyMMdd'T'HHmmss'Z'", Locale.US);
        f.setTimeZone(TimeZone.getTimeZone("UTC"));
        return "BEGIN:VEVENT\nSUMMARY:Parking ends\nDTSTART:" + f.format(end - 10 * 60_000) + "\nDTEND:" + f.format(end) + "\nEND:VEVENT";
    }

    String text() { return known() ? lat + "," + lon + "," + since + "," + until + "," + (driving ? 1 : 0) + "," + (told ? 1 : 0) : ""; }

    static Park of(String s) {
        Park p = new Park();
        try {
            String[] w = s.split(",");
            double la = Double.parseDouble(w[0]);
            p.lon = Double.parseDouble(w[1]);
            p.since = Long.parseLong(w[2]);
            p.until = Long.parseLong(w[3]);
            p.driving = w[4].equals("1");
            p.told = w[5].equals("1");
            p.lat = la;
        } catch (RuntimeException e) { return new Park(); }
        return p;
    }
}
