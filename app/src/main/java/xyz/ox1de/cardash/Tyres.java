package xyz.ox1de.cardash;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;

/**
 * Tyre pressures: reads the messages of add-on sensors, keeps the last word of each wheel, and says when
 * a tyre is low. Plain Java, no Android (tools/TyresCheck.java runs it as is). TyreFeed brings the bytes.
 */
final class Tyres {

    static final int FL = 0, FR = 1, RL = 2, RR = 3;
    static final String[] NAMES = {"Front left", "Front right", "Rear left", "Rear right"};
    static final int FINE = 0, BATTERY = 1, HOT = 2, LOW = 3, LEAK = 4, FLAT = 5;
    static final long KEEP = 6 * 3_600_000L;             // after a night the old number says nothing

    /** One message from one sensor. Pressure is what a gauge shows (0 = flat), in kPa. */
    static final class Reading {
        int wheel = -1;                                  // -1: the sensor doesn't say
        float kpa, temp;
        boolean leak, battery;                           // losing air; its battery is nearly empty

        boolean sane() { return kpa >= 0 && kpa < 1100 && temp > -50 && temp < 160; }
    }

    // ------------------------------------------------------------------ USB receivers: 55 AA 08 wheel pressure temperature status xor

    interface Sink { void on(Reading r); }

    static final class Usb {
        private final byte[] b = new byte[8];
        private int n;
        private final Sink sink;
        Usb(Sink s) { sink = s; }

        void feed(byte[] d, int len) {
            for (int i = 0; i < len; i++) {
                b[n++] = d[i];
                while (n > 0 && !start()) shift();
                if (n < 8) continue;
                int x = 0;
                for (int j = 0; j < 7; j++) x ^= b[j];
                // a message cut short and the next one's start always add up: seen by its 55 AA 08 in the middle
                if (x != b[7] || (b[4] == 0x55 && b[5] == (byte) 0xAA)) { shift(); while (n > 0 && !start()) shift(); continue; }
                n = 0;
                int w = b[3] & 255;
                Reading r = new Reading();
                r.wheel = w == 0 ? FL : w == 1 ? FR : w == 0x10 ? RL : w == 0x11 ? RR : -1;
                r.kpa = (b[4] & 255) * 3.44f;
                r.temp = (b[5] & 255) - 50;
                r.leak = (b[6] & 8) != 0;
                r.battery = (b[6] & 1) != 0;
                if (r.wheel >= 0 && r.sane()) sink.on(r);  // 05 is the spare: receivers make up a value for it
            }
        }

        /** Could what is held so far be the start of a message? */
        private boolean start() { return b[0] == 0x55 && (n < 2 || b[1] == (byte) 0xAA) && (n < 3 || b[2] == 8); }

        private void shift() { System.arraycopy(b, 1, b, 0, --n); }
    }

    // ------------------------------------------------------------------ Bluetooth valve caps

    /** What a valve cap says about itself, or null if this is some other gadget. */
    static Reading cap(String name, int company, byte[] d) {
        if (d == null) return null;
        Reading r = new Reading();
        if (company == 0x0100 && d.length >= 16 && (d[0] & 0xFC) == 0x80) {        // wheel, address, Pa, 1/100 degree, battery %, alarm
            r.wheel = d[0] & 3;
            r.kpa = le32(d, 6) / 1000f;
            r.temp = le32(d, 10) / 100f;
            r.battery = (d[14] & 255) <= 10;
            r.leak = d[15] == 1 && r.kpa > 0;
        } else if ("BR".equals(name) && d.length == 5) {                            // status and volts travel in the company number
            r.kpa = Math.max(0, ((d[1] & 255) << 8 | d[2] & 255) / 10f - 14.7f) * 6.894757f;   // it measures from vacuum
            r.temp = d[0];
            r.battery = (company >> 8 & 255) < 23;
        } else return null;
        return r.sane() ? r : null;
    }

    private static int le32(byte[] d, int i) { return d[i] & 255 | (d[i + 1] & 255) << 8 | (d[i + 2] & 255) << 16 | d[i + 3] << 24; }

    // ------------------------------------------------------------------ the four wheels

    final float[] kpa = new float[4], temp = new float[4];
    private final long[] at = new long[4];
    private final boolean[] leak = new boolean[4], battery = new boolean[4], low = new boolean[4];
    float front = 228, rear = 228;                       // what they should have, cold: 33 psi

    Tyres() { clear(); }

    synchronized void clear() { Arrays.fill(kpa, Float.NaN); Arrays.fill(temp, Float.NaN); Arrays.fill(low, false); }

    synchronized boolean put(int w, Reading r, long now) {
        boolean ch = !(Math.abs(kpa[w] - r.kpa) < 0.5f) || !(Math.abs(temp[w] - r.temp) < 0.5f) || leak[w] != r.leak || battery[w] != r.battery || now - at[w] > 60_000;
        kpa[w] = r.kpa;
        temp[w] = r.temp;
        leak[w] = r.leak;
        battery[w] = r.battery;
        at[w] = now;
        return ch;
    }

    /** @return true if a reading was too old to keep */
    synchronized boolean expire(long now) {
        boolean ch = false;
        for (int i = 0; i < 4; i++) if (known(i) && now - at[i] > KEEP) { kpa[i] = temp[i] = Float.NaN; low[i] = false; ch = true; }
        return ch;
    }

    boolean known(int w) { return !Float.isNaN(kpa[w]); }
    boolean any() { return known(0) || known(1) || known(2) || known(3); }
    long age(int w, long now) { return now - at[w]; }

    /** Low from a fifth under what it should have, until it is back above 84%, so it doesn't come and go. */
    synchronized int state(int w) {
        if (!known(w)) return FINE;
        float want = w < 2 ? front : rear, part = kpa[w] / want;
        low[w] = part < (low[w] ? 0.84f : 0.80f);
        return part < 0.5f ? FLAT : leak[w] ? LEAK : low[w] ? LOW : temp[w] >= 90 ? HOT : battery[w] ? BATTERY : FINE;
    }

    /** The wheel that needs attention most, or -1. A weak sensor battery is only told on the page. */
    int worst() {
        int best = -1, s = BATTERY;
        for (int i = 0; i < 4; i++) { int x = state(i); if (x > s) { s = x; best = i; } }
        return best;
    }

    static String title(int w, int state) {
        String n = NAMES[w];
        return state == FLAT ? n + " tyre is flat" : state == LEAK ? n + " tyre is losing air" : state == LOW ? n + " tyre is low" : state == HOT ? n + " tyre is hot" : n + " sensor battery is low";
    }

    String hint(int w, int unit) {
        int s = state(w);
        String has = "It has " + show(kpa[w], unit) + " " + UNITS[unit];
        if (s == FLAT || s == LEAK) return has + ". Slow down gently and stop where it is safe.";
        if (s == HOT) return "It is " + Math.round(temp[w]) + " °C. Slow down, and let it cool at the next stop.";
        return has + " and should have " + show(w < 2 ? front : rear, unit) + ". Pump it up soon.";
    }

    // ------------------------------------------------------------------ units

    static final int PSI = 0, BAR = 1, KPA = 2;
    static final String[] UNITS = {"psi", "bar", "kPa"};

    static String show(float kpa, int unit) {
        return unit == PSI ? "" + Math.round(kpa / 6.894757f) : unit == BAR ? String.format(java.util.Locale.US, "%.1f", kpa / 100) : "" + Math.round(kpa);
    }

    // ------------------------------------------------------------------ whose sensor is on which wheel ("address=wheel" lines)

    static Map<String, Integer> spots(String text) {
        Map<String, Integer> m = new HashMap<>();
        for (String s : (text == null ? "" : text).split("\n")) if (s.matches(".+=[0-3]")) m.put(s.substring(0, s.length() - 2), s.charAt(s.length() - 1) - '0');
        return m;
    }

    /** One sensor per wheel, one wheel per sensor. wheel -1 forgets it. */
    static String place(Map<String, Integer> m, String address, int wheel) {
        m.remove(address);
        while (wheel >= 0 && m.values().remove(wheel)) { }
        if (wheel >= 0) m.put(address, wheel);
        StringBuilder b = new StringBuilder();
        for (Map.Entry<String, Integer> e : m.entrySet()) b.append(e.getKey()).append('=').append(e.getValue()).append('\n');
        return b.toString();
    }
}
