package xyz.ox1de.cardash;

import java.util.ArrayList;
import java.util.List;

/**
 * The owner's rules: when this happens, do that. Plain Java, no Android: it only works out which rules
 * are due (tools/RoutinesCheck.java runs it as is). MainActivity does what they say.
 */
final class Routines {

    // when
    static final int START = 0, DRIVE = 1, PARK = 2, FAST = 3, DARK = 4, LIGHT = 5;
    static final String[] WHEN = {"I start the car", "I drive off", "I have parked", "I drive faster than", "It gets dark", "It gets light"};
    // then
    static final int OPEN = 0, PLAY = 1, PAUSE = 2, VOLUME = 3, SAVER = 4, HOME = 5, SAY = 6, LAYOUT = 7;
    static final String[] THEN = {"Open an app", "Play music", "Pause music", "Set the volume", "Start the screensaver", "Show the dashboard", "Say something", "Switch the dashboard"};
    static final int MOST = 5;

    static final class Act {
        int what;
        String arg = "";                       // OPEN: package, VOLUME: percent, SAY: the words, LAYOUT: its name
        Act(int w, String a) { what = w; arg = a == null ? "" : a; }
    }

    static final class Rule {
        String name = "";
        boolean on = true;
        int when;
        int value;                             // PARK: minutes, FAST: km/h
        int from = -1, to = -1;                // minutes of the day; -1 = any time
        int days = 127;                        // bit 0 = Sunday
        final List<Act> acts = new ArrayList<>();

        /** @param day 0 = Sunday. After midnight a rule that runs overnight still belongs to the evening before. */
        boolean fits(int minute, int day) {
            if (from >= 0 && from != to) {
                boolean over = from > to;
                if (over ? minute < from && minute >= to : minute < from || minute >= to) return false;
                if (over && minute < to) day = (day + 6) % 7;
            }
            return (days >> day & 1) == 1;
        }
    }

    final List<Rule> rules = new ArrayList<>();

    boolean needsGps() {
        for (Rule r : rules) if (r.on && !r.acts.isEmpty() && (r.when == DRIVE || r.when == PARK || r.when == FAST)) return true;
        return false;
    }

    /** The rules for an event, at this time of day. */
    List<Rule> due(int event, int minute, int day) {
        List<Rule> l = new ArrayList<>();
        for (Rule r : rules) if (r.on && r.when == event && !r.acts.isEmpty() && r.fits(minute, day)) l.add(r);
        return l;
    }

    // ------------------------------------------------------------------ driving

    static final long PARKED = 5 * 60_000;     // standing this long is parked, not a red light
    long movedAt;                              // GPS time the car last moved; kept across restarts by the owner of this object
    private long lastT;
    private int quick;
    private boolean parked = true, first = true;
    private final List<Rule> done = new ArrayList<>(), fast = new ArrayList<>();

    /** One GPS fix (its own time, m/s). @return the rules it sets off, not yet checked against the time of day */
    List<Rule> fix(long t, float v) {
        List<Rule> l = new ArrayList<>();
        if (t <= lastT && lastT - t < 86_400_000L) return l;
        if (first) { first = false; parked = t - movedAt > PARKED || t < movedAt; }   // restarted in the middle of a drive?
        boolean gap = lastT != 0 && t - lastT > 60_000;          // the unit slept: nothing to say about that stop any more
        lastT = t;
        if (gap) { quick = 0; if (t - movedAt > PARKED) parked = true; for (Rule r : rules) if (r.when == PARK && !done.contains(r)) done.add(r); }

        quick = v >= 2.5f ? quick + 1 : 0;
        if (quick >= 2 || v >= 1.4f && !parked) {
            movedAt = t;
            done.clear();
            if (parked) { parked = false; for (Rule r : rules) if (r.when == DRIVE) l.add(r); }
        }
        if (!parked && t - movedAt >= PARKED) parked = true;
        for (Rule r : rules) {
            if (r.when == PARK && movedAt > 0 && !done.contains(r) && t - movedAt >= Math.max(1, r.value) * 60_000L && v < 1.4f) { done.add(r); l.add(r); }
            if (r.when != FAST) continue;
            float k = v * 3.6f;
            if (quick >= 2 && k > r.value && !fast.contains(r)) { fast.add(r); l.add(r); }
            else if (k < r.value - 10) fast.remove(r);           // once per time, not at every wobble around the limit
        }
        return l;
    }

    // ------------------------------------------------------------------ kept as text

    private static String esc(String s) { return s.replace("%", "%25").replace("\t", "%09").replace("\n", "%0A").replace("\r", ""); }
    private static String un(String s) { return s.replace("%0A", "\n").replace("%09", "\t").replace("%25", "%"); }

    String text() {
        StringBuilder b = new StringBuilder();
        for (Rule r : rules) {
            b.append(r.on ? 1 : 0).append('\t').append(r.when).append('\t').append(r.value).append('\t').append(r.from).append('\t').append(r.to)
                    .append('\t').append(r.days).append('\t').append(esc(r.name));
            for (Act a : r.acts) b.append('\t').append(a.what).append(':').append(esc(a.arg));
            b.append('\n');
        }
        return b.toString();
    }

    void load(String text) {
        rules.clear();
        for (String l : text.split("\n")) {
            if (l.isEmpty()) continue;
            try {
                String[] w = l.split("\t", -1);
                Rule r = new Rule();
                r.on = w[0].equals("1");
                r.when = in(w[1], WHEN.length);
                r.value = Integer.parseInt(w[2]);
                r.from = Integer.parseInt(w[3]);
                r.to = Integer.parseInt(w[4]);
                r.days = Integer.parseInt(w[5]) & 127;
                r.name = un(w[6]);
                for (int i = 7; i < w.length; i++) { int c = w[i].indexOf(':'); r.acts.add(new Act(in(w[i].substring(0, c), THEN.length), un(w[i].substring(c + 1)))); }
                rules.add(r);
            } catch (RuntimeException ignored) { }               // a line from a newer version: leave it out
        }
    }

    private static int in(String s, int n) { int v = Integer.parseInt(s); if (v < 0 || v >= n) throw new IllegalArgumentException(s); return v; }
}
