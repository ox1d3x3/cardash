package xyz.ox1de.cardash;

import java.nio.ByteBuffer;
import java.util.Arrays;

/**
 * Finds the speed limit of the road you are on, from the block files tools/limits.py makes. Plain Java, no
 * Android (tools/LimitsCheck.java runs it as is). One block covers 2 x 2 degrees; only the 0.02 degree
 * cell you are in is unpacked, once each time you enter it.
 */
final class Limits {

    static final int CELL = 2000, SIDE = 100, BLOCK = CELL * SIDE;

    static String block(double lat, double lon) { return Math.floorDiv(e5(lat), BLOCK) * 2 + "_" + Math.floorDiv(e5(lon), BLOCK) * 2; }

    static int e5(double d) { return (int) Math.round(d * 1e5); }

    private ByteBuffer file;                       // read straight from storage: a block can be 4 MB
    private String name;                       // the block that is loaded
    private long cell = Long.MIN_VALUE;        // the cell that is unpacked
    private int[][] road = {};                 // latitude, longitude, latitude...
    private int[] flags = {}, limit = {};

    // what was decided so far
    private int now, nowUnit, next, nextUnit, seen, lost;
    private int last = -1;                     // the road of the last fix, in this cell

    /** The limit here, 0 = not known; in miles per hour if {@link #mph}. */
    int limit() { return now; }
    boolean mph() { return nowUnit == 1; }

    boolean has(String block) { return block.equals(name); }

    /** @return false if this isn't a block file */
    boolean load(String block, byte[] b) { return load(block, b == null ? null : ByteBuffer.wrap(b)); }

    boolean load(String block, ByteBuffer b) {
        cell = Long.MIN_VALUE;
        road = new int[0][];
        name = block;
        file = null;
        if (b == null) return false;
        if (b.capacity() < 6 || b.get(0) != 'C' || b.get(1) != 'D' || b.get(2) != 'L' || b.get(3) != '1' || b.capacity() < 6 + 6 * u16(b, 4)) return false;
        file = b;
        return true;
    }

    void reset() { now = next = seen = lost = 0; last = -1; }

    private static int u16(ByteBuffer b, int i) { return (b.get(i) & 255) << 8 | b.get(i + 1) & 255; }
    private static int i32(ByteBuffer b, int i) { return u16(b, i) << 16 | u16(b, i + 2); }

    private int p;
    private int var() { int v = 0, s = 0, x; do { x = file.get(p++); v |= (x & 127) << s; s += 7; } while (x < 0); return v; }
    private int zig() { int v = var(); return v >>> 1 ^ -(v & 1); }

    private void unpack(int la, int lo) {
        int row = Math.floorDiv(la, CELL), col = Math.floorDiv(lo, CELL);
        long key = (long) row << 32 | col & 0xFFFFFFFFL;
        if (key == cell) return;
        cell = key;
        last = -1;
        road = read(row, col);
    }

    /** The roads of one cell; their directions and limits go to flags and limit. */
    private int[][] read(int row, int col) {
        if (file == null) return new int[0][];
        int want = Math.floorMod(row, SIDE) * SIDE + Math.floorMod(col, SIDE), a = 0, z = u16(file, 4) - 1, at = -1;
        while (a <= z) {
            int m = (a + z) >>> 1, c = u16(file, 6 + 6 * m);
            if (c == want) { at = i32(file, 8 + 6 * m); break; }
            if (c < want) a = m + 1; else z = m - 1;
        }
        if (at < 0) return new int[0][];
        try {
            p = at;
            int n = var();
            int[][] r = new int[n][];
            int[] f = new int[n], l = new int[n];
            for (int i = 0; i < n; i++) {
                f[i] = file.get(p++);
                l[i] = file.get(p++) & 255;
                int[] q = new int[var() * 2];
                int y = row * CELL, x = col * CELL;
                for (int k = 0; k < q.length; k += 2) { q[k] = y += zig(); q[k + 1] = x += zig(); }
                r[i] = q;
            }
            flags = f; limit = l;
            return r;
        } catch (RuntimeException e) { return new int[0][]; }      // a damaged file: nothing known here
    }

    /** The roads within about this many metres, as latitude, longitude pairs in 0.00001 degrees: for the parking map. */
    java.util.List<int[]> around(double lat, double lon, double metres) {
        java.util.List<int[]> l = new java.util.ArrayList<>();
        if (!block(lat, lon).equals(name)) return l;
        int dy = (int) (metres / 1.11195), dx = (int) (dy / Math.max(0.05, Math.cos(Math.toRadians(lat)))), la = e5(lat), lo = e5(lon);
        for (int r = Math.floorDiv(la - dy, CELL); r <= Math.floorDiv(la + dy, CELL); r++)
            for (int c = Math.floorDiv(lo - dx, CELL); c <= Math.floorDiv(lo + dx, CELL); c++)
                if (block((r + 0.5) * CELL / 1e5, (c + 0.5) * CELL / 1e5).equals(name)) java.util.Collections.addAll(l, read(r, c));
        cell = Long.MIN_VALUE;                                       // the limits read their own cell again
        return l;
    }

    /**
     * One GPS fix. The block for this place must be loaded.
     * @param bearing degrees, NaN when standing or not known
     * @param acc     the fix's accuracy in metres
     * @return true if the limit changed
     */
    boolean fix(double lat, double lon, double bearing, double acc) {
        int la = e5(lat), lo = e5(lon);
        unpack(la, lo);
        double my = 1.11195, mx = my * Math.cos(Math.toRadians(lat));       // metres per 0.00001 degrees
        double reach = Math.max(18, Math.min(40, acc * 1.5 + 8)), best = 1e9;
        int hit = -1;
        for (int i = 0; i < road.length; i++) {
            int[] q = road[i];
            int dir = flags[i] & 3;
            for (int k = 0; k + 3 < q.length; k += 2) {
                double ay = (q[k] - la) * my, ax = (q[k + 1] - lo) * mx, by = (q[k + 2] - la) * my, bx = (q[k + 3] - lo) * mx;
                if (ax > reach && bx > reach || ax < -reach && bx < -reach || ay > reach && by > reach || ay < -reach && by < -reach) continue;
                double dx = bx - ax, dy = by - ay, len = dx * dx + dy * dy, t = len == 0 ? 0 : Math.max(0, Math.min(1, -(ax * dx + ay * dy) / len));
                double d = Math.hypot(ax + t * dx, ay + t * dy);
                if (d > reach) continue;
                if (!Double.isNaN(bearing)) {
                    double turn = Math.abs(((bearing - Math.toDegrees(Math.atan2(dx, dy))) % 360 + 540) % 360 - 180);      // 0 = along the line, 180 = against it
                    if (dir == 1 && turn > 90 || dir == 2 && turn < 90) continue;
                    if (turn > 90) turn = 180 - turn;
                    if (turn > 40) continue;                                 // a road that crosses this one
                    d += turn * 0.35;
                }
                if (i == last) d -= 6;                                       // stay on the road it was, unless another is clearly nearer
                if (limit[i] == 0) d += 1.5;
                if (d < best) { best = d; hit = i; }
            }
        }
        last = hit;
        int v = hit < 0 ? 0 : limit[hit], u = hit < 0 ? 0 : flags[hit] >> 2 & 1;
        if (v == 0) {                                                        // unknown: keep the sign for a moment, crossings and ramps are short
            seen = 0;
            if (now == 0 || ++lost < 4) return false;
            now = 0;
            return true;
        }
        lost = 0;
        if (v == now && u == nowUnit) { seen = 0; return false; }
        if (v != next || u != nextUnit) { next = v; nextUnit = u; seen = 0; }
        if (++seen < (now == 0 ? 2 : 3)) return false;                       // a new limit has to hold for a few fixes
        now = v;
        nowUnit = u;
        seen = 0;
        return true;
    }

    /** The limit in the unit that is shown. */
    static int in(int limit, boolean isMph, boolean wantMph) {
        return isMph == wantMph ? limit : (int) Math.round(isMph ? limit * 1.609344 : limit / 1.609344);
    }

    // ------------------------------------------------------------------ for the checks

    /** A block with these roads in every cell they are given for: {cell, flags, limit, lat, lon, lat, lon...}. */
    static byte[] make(int blockLat, int blockLon, int[]... roads) {
        java.util.TreeMap<Integer, java.io.ByteArrayOutputStream> cells = new java.util.TreeMap<>();
        java.util.TreeMap<Integer, Integer> count = new java.util.TreeMap<>();
        for (int[] r : roads) {
            java.io.ByteArrayOutputStream o = cells.computeIfAbsent(r[0], k -> new java.io.ByteArrayOutputStream());
            count.merge(r[0], 1, Integer::sum);
            o.write(r[1]);
            o.write(r[2]);
            put(o, (r.length - 3) / 2);
            int y = blockLat * BLOCK / 2 + r[0] / SIDE * CELL, x = blockLon * BLOCK / 2 + r[0] % SIDE * CELL;
            for (int k = 3; k < r.length; k += 2) {
                int dy = r[k] - y, dx = r[k + 1] - x;
                put(o, dy << 1 ^ dy >> 31);
                put(o, dx << 1 ^ dx >> 31);
                y = r[k]; x = r[k + 1];
            }
        }
        java.io.ByteArrayOutputStream head = new java.io.ByteArrayOutputStream(), body = new java.io.ByteArrayOutputStream();
        for (char c : "CDL1".toCharArray()) head.write(c);
        head.write(cells.size() >> 8);
        head.write(cells.size());
        for (int c : cells.keySet()) {
            int at = 6 + 6 * cells.size() + body.size();
            for (int v : new int[]{c >> 8, c, at >> 24, at >> 16, at >> 8, at}) head.write(v);
            put(body, count.get(c));
            byte[] b = cells.get(c).toByteArray();
            body.write(b, 0, b.length);
        }
        byte[] h = head.toByteArray(), b = body.toByteArray(), all = Arrays.copyOf(h, h.length + b.length);
        System.arraycopy(b, 0, all, h.length, b.length);
        return all;
    }

    private static void put(java.io.ByteArrayOutputStream o, int v) { while ((v & ~127) != 0) { o.write(v & 127 | 128); v >>>= 7; } o.write(v); }
}
