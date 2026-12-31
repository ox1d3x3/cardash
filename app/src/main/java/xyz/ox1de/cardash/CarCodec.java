package xyz.ox1de.cardash;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Everything CarDash knows about car data on the wire, with no Android in it so it can be checked on
 * any computer (tools/CarCodecCheck.java):
 *  - the three frame formats aftermarket CAN boxes use on their serial line
 *  - profiles: which byte of which message is which door, the fuel, and so on. The built-in ones and
 *    the owner's own files are written in the same small text format (see {@link #parse})
 *  - a teacher that finds a door's bit by watching what changes when the door is opened
 *  - the OBD-II plug: standard values, the VIN, and the door messages some makes put on that plug
 *
 * Only decoding. Nothing in here can write to a car.
 */
final class CarCodec {
    private CarCodec() { }

    // ------------------------------------------------------------------ values

    static final int DOOR_FL = 0, DOOR_FR = 1, DOOR_RL = 2, DOOR_RR = 3, BOOT = 4, BONNET = 5, HANDBRAKE = 6, REVERSE = 7,
            LIGHTS = 8, FUEL = 9, FUEL_L = 10, VOLT = 11, OUTSIDE = 12, COOLANT = 13, RPM = 14,
            DOOR_DRIVER = 15, DOOR_PASS = 16, TYRE_FL = 17,       // tyres: FL, FR, RL, RR in kPa
            SPEED = 21, THROTTLE = 22, LOAD = 23, COUNT = 24;
    static final String[] KEYS = {"door_fl", "door_fr", "door_rl", "door_rr", "boot", "bonnet", "handbrake", "reverse",
            "lights", "fuel", "fuel_litres", "battery", "outside", "coolant", "rpm", "door_driver", "door_passenger",
            "tyre_fl", "tyre_fr", "tyre_rl", "tyre_rr", "speed", "throttle", "load"};
    static final String[] NAMES = {"Front left door", "Front right door", "Rear left door", "Rear right door", "Boot", "Bonnet",
            "Handbrake", "Reverse", "Lights", "Fuel", "Fuel", "Battery", "Outside", "Engine", "Engine speed", "Driver's door", "Passenger's door",
            "Front left tyre", "Front right tyre", "Rear left tyre", "Rear right tyre", "Speed", "Throttle", "Engine load"};

    static final class Values {
        private final float[] v = new float[COUNT];
        private final long[] at = new long[COUNT];

        Values() { Arrays.fill(v, Float.NaN); }

        synchronized float get(int k) { return v[k]; }
        synchronized boolean on(int k) { return v[k] == 1f; }
        synchronized boolean known(int k) { return !Float.isNaN(v[k]); }

        /** @return true if the value changed */
        synchronized boolean set(int k, float x, long now) {
            at[k] = now;
            if (Float.compare(v[k], x) == 0) return false;
            v[k] = x;
            return true;
        }

        /** Forget what hasn't been heard for a while: better no reading than an old one. */
        synchronized boolean expire(long now, long maxAge) {
            boolean ch = false;
            for (int i = 0; i < COUNT; i++) if (!Float.isNaN(v[i]) && now - at[i] > maxAge) { v[i] = Float.NaN; ch = true; }
            return ch;
        }

        synchronized void clear() { Arrays.fill(v, Float.NaN); }
    }

    // ------------------------------------------------------------------ frames on a box's serial line

    /** 2E id len data sum | FD len data sum | 5A A5 len id data sum */
    static final int F_2E = 0, F_FD = 1, F_5A = 2;
    static final String[] FRAME_NAMES = {"2E", "FD", "5A"};

    interface Sink { void frame(int id, byte[] data, int len); }

    /** Cuts a byte stream into frames. A frame counts only if its checksum is right. */
    static final class Framer {
        final int kind;
        final Sink sink;
        final byte[] buf = new byte[1024], data = new byte[256];
        int n;

        Framer(int kind, Sink s) { this.kind = kind; sink = s; }

        void feed(byte[] b, int len) {
            for (int off = 0; off < len; ) {
                int k = Math.min(len - off, buf.length - n);
                System.arraycopy(b, off, buf, n, k);
                n += k;
                off += k;
                int used = scan();
                if (used == 0 && n == buf.length) used = 1;       // can't happen with one-byte lengths, but never get stuck
                if (used > 0) { System.arraycopy(buf, used, buf, 0, n - used); n -= used; }
            }
        }

        private int u(int i) { return buf[i] & 255; }

        private int scan() {
            int i = 0;
            while (i < n) {
                int total, id, at, len, sum = 0, want;
                if (kind == F_2E) {
                    if (u(i) != 0x2E) { i++; continue; }
                    if (n - i < 3) break;
                    id = u(i + 1); len = u(i + 2); at = i + 3; total = len + 4;
                    if (len > 64) { i++; continue; }              // boxes send short messages: this wasn't a header
                    if (n - i < total) break;
                    for (int k = i + 1; k < at + len; k++) sum += u(k);
                    want = (sum ^ 0xFF) & 255;
                } else if (kind == F_FD) {
                    if (u(i) != 0xFD) { i++; continue; }
                    if (n - i < 2) break;
                    int l = u(i + 1);
                    if (l < 4 || l > 64) { i++; continue; }
                    // the length counts the data and checksum plus itself, and on some boxes the header too:
                    // whichever way the checksum works out
                    if (n - i < l) break;
                    for (int k = i + 1; k < i + l - 1; k++) sum += u(k);
                    total = l;
                    if ((sum & 255) != u(i + l - 1)) {
                        if (n - i < l + 1) break;
                        sum += u(i + l - 1);
                        total = l + 1;
                    }
                    id = u(i + 2); at = i + 3; len = total - 4;
                    want = sum & 255;
                } else {
                    if (u(i) != 0x5A) { i++; continue; }
                    if (n - i < 4) break;
                    if (u(i + 1) != 0xA5) { i++; continue; }
                    len = u(i + 2); id = u(i + 3); at = i + 4; total = len + 5;
                    if (len > 64) { i++; continue; }
                    if (n - i < total) break;
                    for (int k = i + 2; k < at + len; k++) sum += u(k);
                    want = (sum - 1) & 255;
                }
                if (u(i + total - 1) != want) { i++; continue; }
                System.arraycopy(buf, at, data, 0, len);
                sink.frame(id, data, len);
                i += total;
            }
            return i;
        }
    }

    // ------------------------------------------------------------------ profiles

    /** One value inside one message. */
    static final class Signal {
        int key, id, sub = -1, at, mask, is = -1, len = 1;
        boolean number, signed;
        float scale = 1f, add;

        void apply(byte[] d, int n, Values v, long now) {
            if (sub >= 0 && (n < 1 || (d[0] & 255) != sub)) return;
            if (at + (number ? len : 1) > n) return;
            if (!number) {
                int x = d[at] & mask & 255;
                v.set(key, (is >= 0 ? x == is : x != 0) ? 1f : 0f, now);
                return;
            }
            int x = signed ? d[at] : d[at] & 255;
            for (int i = 1; i < len; i++) x = (x << 8) | (d[at + i] & 255);
            v.set(key, x * scale + add, now);
        }

        String text() {
            StringBuilder b = new StringBuilder(KEYS[key]).append(" = ").append(String.format(Locale.US, "%02X", id));
            if (sub >= 0) b.append(String.format(Locale.US, " sub %02X", sub));
            b.append(" byte ").append(at);
            if (!number) {
                b.append(String.format(Locale.US, " mask %02X", mask));
                if (is >= 0) b.append(String.format(Locale.US, " is %02X", is));
            } else {
                if (len > 1) b.append(" len ").append(len);
                if (signed) b.append(" signed");
                if (scale != 1f) b.append(" scale ").append(scale);
                if (add != 0f) b.append(" add ").append(add);
            }
            return b.toString();
        }
    }

    static final class Profile {
        String key, name = "";
        int frame, baud;
        final List<Signal> signals = new ArrayList<>();

        void apply(int id, byte[] d, int n, Values v, long now) {
            for (int i = 0; i < signals.size(); i++) {
                Signal s = signals.get(i);
                if (s.id == id) s.apply(d, n, v, now);
            }
        }

        String text() {
            StringBuilder b = new StringBuilder("name = ").append(name).append("\nframe = ").append(FRAME_NAMES[frame])
                    .append("\nbaud = ").append(baud).append('\n');
            for (Signal s : signals) b.append(s.text()).append('\n');
            return b.toString();
        }
    }

    /**
     * The profile format, one thing per line (# starts a note, message ids and masks are in hex):
     *   name = My box
     *   frame = 2E                       2E, FD or 5A
     *   baud = 38400
     *   door_fr = 41 sub 01 byte 1 mask 02         a switch: on when any masked bit is set
     *   boot = 33 byte 1 mask 0F is 03             or when the masked bits are exactly this
     *   battery = 41 sub 02 byte 5 len 2 scale 0.01        a number, high byte first
     *   outside = 36 byte 0 signed scale 0.5 add -40
     * "sub" means: only when the message's first byte is this.
     */
    static Profile parse(String key, String text) {
        Profile p = new Profile();
        p.key = key;
        p.name = key;
        p.baud = 38400;
        int ln = 0;
        for (String raw : text.split("\n")) {
            ln++;
            String line = raw.trim();
            if (line.startsWith("\uFEFF")) line = line.substring(1).trim();
            int hash = line.indexOf('#');
            if (hash >= 0) line = line.substring(0, hash).trim();
            if (line.isEmpty()) continue;
            try {
                int eq = line.indexOf('=');
                String k = line.substring(0, eq).trim().toLowerCase(Locale.US), v = line.substring(eq + 1).trim();
                if (k.equals("name")) { p.name = v.length() > 40 ? v.substring(0, 40) : v; continue; }
                if (k.equals("baud")) { p.baud = Integer.parseInt(v); continue; }
                if (k.equals("frame")) {
                    p.frame = Arrays.asList(FRAME_NAMES).indexOf(v.toUpperCase(Locale.US));
                    if (p.frame < 0) throw new IllegalArgumentException("frame");
                    continue;
                }
                p.signals.add(signal(k, v));
            } catch (RuntimeException e) {
                throw new IllegalArgumentException("line " + ln + " isn't readable: " + line);
            }
        }
        return p;
    }

    private static Signal signal(String k, String v) {
        Signal s = new Signal();
        s.key = Arrays.asList(KEYS).indexOf(k);
        if (s.key < 0) throw new IllegalArgumentException(k);
        String[] w = v.split("\\s+");
        s.id = Integer.parseInt(w[0], 16);
        s.number = !v.contains(" mask ");
        for (int i = 1; i < w.length; i++) {
            switch (w[i]) {
                case "signed": s.signed = true; break;
                case "sub": s.sub = Integer.parseInt(w[++i], 16); break;
                case "byte": s.at = Integer.parseInt(w[++i]); break;
                case "mask": s.mask = Integer.parseInt(w[++i], 16); break;
                case "is": s.is = Integer.parseInt(w[++i], 16); break;
                case "len": s.len = Integer.parseInt(w[++i]); break;
                case "scale": s.scale = Float.parseFloat(w[++i]); break;
                case "add": s.add = Float.parseFloat(w[++i]); break;
                default: throw new IllegalArgumentException(w[i]);
            }
        }
        if (s.at < 0 || s.at > 63 || s.len < 1 || s.len > 3) throw new IllegalArgumentException("range");
        return s;
    }

    /**
     * Layouts published for the common box families. The byte positions come from open-source projects
     * that imitate such boxes (smartgauges/canbox, morcibacsi/JunsunPSARemote).
     */
    private static final String[][] BOXES = {
            {"box41", "name = Box type A (doors in message 41)\nframe = 2E\nbaud = 38400\n"
                    + "door_fl = 41 sub 01 byte 1 mask 01\ndoor_fr = 41 sub 01 byte 1 mask 02\ndoor_rl = 41 sub 01 byte 1 mask 04\n"
                    + "door_rr = 41 sub 01 byte 1 mask 08\nboot = 41 sub 01 byte 1 mask 10\n"
                    + "rpm = 41 sub 02 byte 1 len 2\nbattery = 41 sub 02 byte 5 len 2 scale 0.01\noutside = 41 sub 02 byte 7 len 2 signed scale 0.1\n"
                    + "fuel_litres = 41 sub 02 byte 12\nreverse = 24 byte 0 mask 01\nhandbrake = 24 byte 0 mask 02\nlights = 24 byte 0 mask 04\n"},
            {"box24", "name = Box type A (doors in message 24)\nframe = 2E\nbaud = 38400\n"
                    + "bonnet = 24 byte 0 mask 04\nboot = 24 byte 0 mask 08\ndoor_rl = 24 byte 0 mask 10\ndoor_rr = 24 byte 0 mask 20\n"
                    + "door_fl = 24 byte 0 mask 40\ndoor_fr = 24 byte 0 mask 80\n"},
            {"box01", "name = Box type A (trip data in message 01)\nframe = 2E\nbaud = 38400\n"
                    + "outside = 01 byte 9 signed\nbonnet = 01 byte 10 mask 04\nboot = 01 byte 10 mask 08\ndoor_rl = 01 byte 10 mask 10\n"
                    + "door_rr = 01 byte 10 mask 20\ndoor_fl = 01 byte 10 mask 40\ndoor_fr = 01 byte 10 mask 80\n"},
            {"box12", "name = Box type C (5A A5)\nframe = 5A\nbaud = 38400\n"
                    + "bonnet = 12 byte 2 mask 04\nboot = 12 byte 2 mask 08\ndoor_rr = 12 byte 2 mask 10\ndoor_rl = 12 byte 2 mask 20\n"
                    + "door_fr = 12 byte 2 mask 40\ndoor_fl = 12 byte 2 mask 80\n"},
            // this family is heard and shown raw; where its doors are isn't published, so they are taught
            {"boxfd", "name = Box type B (FD)\nframe = FD\nbaud = 19200\n"},
    };

    static String[] boxKeys() {
        String[] k = new String[BOXES.length];
        for (int i = 0; i < k.length; i++) k[i] = BOXES[i][0];
        return k;
    }

    static Profile builtIn(String key) {
        for (String[] b : BOXES) if (b[0].equals(key)) return parse(b[0], b[1]);
        return null;
    }

    /** What a box said while CarDash was listening for its type. */
    static final class Heard {
        final Map<Integer, Integer> count = new HashMap<>(), len = new HashMap<>();
        int frames;

        void add(int id, byte[] d, int n) {
            frames++;
            Integer c = count.get(id);
            count.put(id, c == null ? 1 : c + 1);
            len.put(id, n);
        }

        boolean has(int id, int minLen) { Integer l = len.get(id); return l != null && l >= minLen; }
    }

    /** The built-in profile that fits, or null: a box CarDash can hear but has to be taught. */
    static Profile match(int frame, Heard h) {
        if (frame == F_2E) {
            if (h.has(0x41, 2)) return builtIn("box41");
            if (h.has(0x01, 11)) return builtIn("box01");
            if (h.has(0x24, 1)) return builtIn("box24");
        }
        if (frame == F_5A && h.has(0x12, 3)) return builtIn("box12");
        return null;
    }

    // ------------------------------------------------------------------ teaching

    /**
     * Finds the bit for one switch: listen while it is off, then on, then off again. A bit that never
     * moved while off, sits at the other value while on, and goes back, is the one.
     */
    static final class Teacher {
        static final int MAX = 64;

        static final class Msg {
            int id, sub, n;
            final int[] first = new int[MAX], moved = new int[MAX], on = new int[MAX], off = new int[MAX];
            boolean heardOn, heardOff, late;   // late: a box that only speaks on a change, first heard when it was switched on
        }

        final Map<Integer, Msg> msgs = new HashMap<>();
        final Map<Integer, Integer> firstByte = new HashMap<>();
        int stage;

        /** Messages that carry a page number in their first byte are told apart by it (2E 41 01 / 41 02). */
        boolean paged(int id) { return id == 0x41; }

        synchronized void hear(int id, byte[] d, int n) {
            n = Math.min(n, MAX);
            if (n == 0) return;
            int sub = paged(id) ? d[0] & 255 : -1, k = id * 512 + sub + 1;
            Msg m = msgs.get(k);
            if (m == null) {
                if (stage == 2) return;                      // nothing to compare it with
                m = new Msg();
                m.id = id; m.sub = sub; m.n = n; m.late = stage == 1;
                for (int i = 0; i < n; i++) m.first[i] = d[i] & 255;
                msgs.put(k, m);
            }
            m.n = Math.min(m.n, n);
            for (int i = 0; i < m.n; i++) {
                int x = d[i] & 255;
                if (stage == 0) m.moved[i] |= x ^ m.first[i];
                else if (stage == 1) m.on[i] = x;
                else m.off[i] = x;
            }
            if (stage == 1) m.heardOn = true;
            if (stage == 2) m.heardOff = true;
        }

        synchronized void opened() { stage = 1; }
        synchronized void shut() { stage = 2; }

        synchronized List<Signal> result(int key) {
            List<Signal> r = new ArrayList<>();
            for (Msg m : msgs.values()) {
                if (!m.heardOn || (m.late && !m.heardOff)) continue;
                for (int i = 0; i < m.n; i++) {
                    int bits = m.late ? m.on[i] ^ m.off[i] : (m.first[i] ^ m.on[i]) & ~m.moved[i] & 255;
                    if (m.heardOff && !m.late) bits &= ~(m.first[i] ^ m.off[i]);
                    for (int b = 1; b < 256; b <<= 1) {
                        if ((bits & b) == 0) continue;
                        Signal s = new Signal();
                        s.key = key; s.id = m.id; s.sub = m.sub; s.at = i; s.mask = b;
                        if ((m.on[i] & b) == 0) s.is = 0;    // this one is set while shut
                        r.add(s);
                    }
                }
            }
            return r;
        }
    }

    // ------------------------------------------------------------------ OBD-II plug (ELM327 style adapters)

    static final int[] PIDS = {0x0C, 0x05, 0x2F, 0x46, 0x42};
    static final int[] PID_KEYS = {RPM, COOLANT, FUEL, OUTSIDE, VOLT};

    private static String clean(String s) {
        StringBuilder b = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c != ' ' && c != '>' && c != 0) b.append(c);
        }
        return b.toString().toUpperCase(Locale.US);
    }

    /** The hex after "want" in the first line that starts with it, or null. */
    private static String after(String reply, String want) {
        if (reply == null) return null;
        for (String l : clean(reply).split("[\r\n]+")) if (l.startsWith(want)) return l.substring(want.length());
        return null;
    }

    private static int hx(String s, int i) {
        return s != null && s.length() >= i * 2 + 2 ? Integer.parseInt(s.substring(i * 2, i * 2 + 2), 16) : -1;
    }

    /** One standard value from an adapter's reply; NaN if the car didn't answer. */
    static float obd(int pid, String reply) {
        try {
            String d = after(reply, String.format(Locale.US, "41%02X", pid));
            int a = hx(d, 0), b = hx(d, 1);
            if (a < 0) return Float.NaN;
            switch (pid) {
                case 0x0C: return b < 0 ? Float.NaN : (a * 256 + b) / 4f;
                case 0x05: case 0x46: return a - 40;
                case 0x0D: return a;
                case 0x2F: case 0x04: case 0x11: return a * 100f / 255f;
                case 0x42: return b < 0 ? Float.NaN : (a * 256 + b) / 1000f;
                default: return Float.NaN;
            }
        } catch (NumberFormatException e) {
            return Float.NaN;
        }
    }

    /** The adapter's own battery reading ("12.6V"). */
    static float volts(String reply) {
        if (reply == null) return Float.NaN;
        for (String l : clean(reply).split("[\r\n]+")) {
            if (!l.endsWith("V")) continue;
            try {
                float v = Float.parseFloat(l.substring(0, l.length() - 1));
                if (v > 5 && v < 32) return v;
            } catch (NumberFormatException ignored) { }
        }
        return Float.NaN;
    }

    /** Does the bitmap reply (4100…, 4120…, 4140…) list this value? */
    static boolean supported(String reply, int pid) {
        int base = (pid - 1) / 32 * 32, bit = pid - base - 1;
        try {
            for (String l : clean(reply == null ? "" : reply).split("[\r\n]+")) {     // several units may answer
                String want = String.format(Locale.US, "41%02X", base);
                if (!l.startsWith(want)) continue;
                int x = hx(l.substring(4), bit / 8);
                if (x >= 0 && (x & (0x80 >> (bit % 8))) != 0) return true;
            }
        } catch (NumberFormatException ignored) { }
        return false;
    }

    /** The car's 17-character number from a 0902 reply, in either of its two layouts; null if absent. */
    static String vin(String reply) {
        if (reply == null) return null;
        StringBuilder hex = new StringBuilder();
        for (String l : clean(reply).split("[\r\n]+")) {
            int colon = l.indexOf(':');
            if (colon == 1) {                                              // CAN: numbered lines
                String x = l.substring(2);
                hex.append(x.startsWith("4902") && hex.length() == 0 ? (x.length() > 6 ? x.substring(6) : "") : x);
            } else if (l.startsWith("4902") && l.length() > 6) {
                hex.append(l.substring(6));                                // older cars, or a single long line
            }
        }
        StringBuilder v = new StringBuilder();
        try {
            for (int i = 0; i + 2 <= hex.length(); i += 2) {
                char c = (char) Integer.parseInt(hex.substring(i, i + 2), 16);
                if ((c >= '0' && c <= '9') || (c >= 'A' && c <= 'Z')) v.append(c);
            }
        } catch (NumberFormatException e) {
            return null;
        }
        return v.length() >= 17 ? v.substring(0, 17) : null;
    }

    // ------------------------------------------------------------------ makes that put their doors on the plug

    /** make, VIN prefixes, ids its cars normally send. */
    private static final String[][] MAKES = {
            {"toyota", "JT 2T 4T 5T 6T1 MR0 MHF SB1 NMT VNK AHT 8AJ 9BR MBJ LVG LFM", "025 0B4 2C4 3B7 398 610 611 620 622"},
            {"hyundai", "KMH KNA KND KNE KNC KNH KMF KMJ MAL 5NP 5XX 5XY 3KP NLH TMA U5Y Z94 LBE", "164 220 316 329 4F0 4F1 541 545 553 5A0 5B0"},
            {"honda", "JHM JHL 1HG 2HG 2HK 5FN 5J6 SHH SHS 19X MRH", "158 17C 1A6 1DC 324 326 405"},
            {"nissan", "JN 1N4 1N6 5N1 3N1 SJN VSK MNT MDH", "002 280 284 285 354 454 551 60D"},
            {"subaru", "JF 4S3 4S4", "002 140 13A 13B 139 372 374 3AC"},
            {"gm", "1G 2G 3G KL 6G", "0BE 0C9 0F1 12A 1E9 3E9 4C1"},
            {"ford", "1F 2F 3F WF0 6FP MAJ NM0", "077 083 091 202 3B2 3B3 415"},
            {"chrysler", "1C 2C 3C 1B 2B 3D 1J", "101 11C 1F0 2FA 334 344"},
    };

    /**
     * Door messages on the OBD-II plug, from the opendbc project's public tables and the box projects
     * above. "driver" is the driver's side whichever side that is. Not every model or year sends them:
     * CarDash only uses one after actually hearing it.
     */
    private static final String[][] CARS = {
            {"toyota", "door_driver = 620 byte 5 mask 20\ndoor_passenger = 620 byte 5 mask 10\ndoor_rr = 620 byte 5 mask 08\ndoor_rl = 620 byte 5 mask 04\n"},
            {"hyundai", "door_driver = 541 byte 1 mask 03 is 01\nboot = 541 byte 1 mask 30 is 10\nbonnet = 541 byte 2 mask 06 is 02\n"
                    + "door_passenger = 541 byte 4 mask 08\ndoor_rr = 553 byte 2 mask 80\ndoor_rl = 553 byte 3 mask 01\n"},
            {"honda", "door_driver = 405 byte 4 mask 20\ndoor_passenger = 405 byte 4 mask 40\ndoor_rl = 405 byte 4 mask 80\ndoor_rr = 405 byte 5 mask 01\n"},
            {"nissan", "door_driver = 454 byte 5 mask 20\ndoor_passenger = 454 byte 5 mask 80\ndoor_rl = 454 byte 5 mask 08\ndoor_rr = 454 byte 5 mask 02\n"
                    + "door_driver = 60D byte 0 mask 08\ndoor_passenger = 60D byte 0 mask 10\ndoor_rl = 60D byte 0 mask 20\ndoor_rr = 60D byte 0 mask 40\n"},
            {"subaru", "door_driver = 3AC byte 4 mask 01\ndoor_passenger = 3AC byte 4 mask 02\ndoor_rl = 3AC byte 4 mask 04\ndoor_rr = 3AC byte 4 mask 08\nboot = 3AC byte 4 mask 10\n"
                    + "door_driver = 374 byte 3 mask 02\ndoor_passenger = 374 byte 3 mask 01\ndoor_rl = 374 byte 3 mask 04\ndoor_rr = 374 byte 3 mask 08\nboot = 374 byte 3 mask 10\n"},
            {"gm", "door_driver = 12A byte 1 mask 02\ndoor_passenger = 12A byte 1 mask 04\ndoor_rl = 12A byte 1 mask 01\ndoor_rr = 12A byte 2 mask 80\n"},
            {"ford", "door_driver = 3B3 byte 7 mask 20\ndoor_passenger = 3B3 byte 7 mask 10\ndoor_rl = 3B3 byte 6 mask 01\ndoor_rr = 3B3 byte 6 mask 02\n"},
            {"chrysler", "door_driver = 334 byte 2 mask 02\ndoor_passenger = 334 byte 2 mask 04\ndoor_rl = 334 byte 2 mask 08\ndoor_rr = 334 byte 2 mask 10\nboot = 334 byte 2 mask 40\n"},
    };

    static Profile car(String make) {
        for (String[] c : CARS) if (c[0].equals(make)) return parse(c[0], c[1]);
        return null;
    }

    static String make(String vin) {
        if (vin == null) return null;
        String best = null;
        int len = 0;
        for (String[] m : MAKES) for (String p : m[1].split(" "))
            if (p.length() > len && vin.startsWith(p)) { best = m[0]; len = p.length(); }
        return best;
    }

    /** Many cars don't give their VIN: go by which messages are on the wire instead. Needs a clear winner. */
    static String makeFromIds(int[] ids) {
        String best = null;
        int top = 0, second = 0;
        for (String[] m : MAKES) {
            int hit = 0;
            for (String x : m[2].split(" ")) for (int id : ids) if (Integer.parseInt(x, 16) == id) hit++;
            if (hit > top) { second = top; top = hit; best = m[0]; }
            else if (hit > second) second = hit;
        }
        return top >= 3 && top >= second + 2 ? best : null;
    }

    /** The id of an overheard line ("620 10 00 …"), or -1. 11-bit ids only: that is what these cars use. */
    static int canId(String line) {
        String l = clean(line).trim();
        if (l.length() < 5 || l.length() > 19 || l.length() % 2 == 0) return -1;
        for (int i = 0; i < l.length(); i++) if (Character.digit(l.charAt(i), 16) < 0) return -1;
        return Integer.parseInt(l.substring(0, 3), 16);
    }

    /** @return true if the line was a message this profile uses */
    static boolean canLine(String line, Profile p, Values v, long now) {
        int id = canId(line);
        if (id < 0) return false;
        String l = clean(line).trim();
        byte[] d = new byte[(l.length() - 3) / 2];
        for (int i = 0; i < d.length; i++) d[i] = (byte) Integer.parseInt(l.substring(3 + i * 2, 5 + i * 2), 16);
        boolean mine = false;
        for (Signal s : p.signals) if (s.id == id) mine = true;
        if (mine) p.apply(id, d, d.length, v, now);
        return mine;
    }
}
