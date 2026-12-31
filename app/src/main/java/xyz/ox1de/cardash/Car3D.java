package xyz.ox1de.cardash;

import java.util.ArrayList;
import java.util.List;

/**
 * The car as a solid model: its shape, what is drawn for one picture, and the two small programs the graphics
 * chip runs for it. Made from formulas, so there is no model file. Plain Java, no Android: tools/Car3DCheck.java
 * runs it as is, and its two programs are plain OpenGL ES 2.
 *
 * Metres; x forward, y left, z up, the road at z = 0. The body is one smooth skin. Doors, windows, lamps and the
 * lines between panels aren't cut into it: the pixel program works them out from where a pixel lies on the car,
 * so they are sharp at any size. An open door is the same skin drawn again, turned round its hinge, showing only the door.
 */
final class Car3D {
    static final int FL = 0, FR = 1, RL = 2, RR = 3, BOOT = 4, BONNET = 5;      // as MainActivity.DOORS
    static final int FLOATS = 8;                         // place, direction, and where along and across the skin

    final float[] verts;
    final short[] index;
    private final int[] rowAt;                           // where each strip of the skin starts in index
    private int skinEnd, wheelAt, wheelN, boxAt, boxN, ballAt, ballN, floorAt, floorN;

    // what the picture shows
    float yaw = 215, pitch = 13, zoom = 1.22f, steer = 0;
    final float[] open = new float[6];                   // 0 shut to 1 wide open
    float lamps = 1, brake;

    /** One thing to draw: a stretch of the index, where it stands, and what it is. */
    static final class Part {
        int at, n;
        float[] place = new float[16];                   // columns first
        float kind, part, side, inner;                   // see the pixel program
        float[] tone = {0.1f, 0.1f, 0.11f};
    }

    // ------------------------------------------------------------------ shape

    private static final float[][] TOP = {{-2.36f, .90f}, {-2.28f, .985f}, {-2.1f, 1.035f}, {-1.9f, 1.09f}, {-1.4f, 1.265f}, {-.8f, 1.41f}, {-.25f, 1.455f}, {.2f, 1.42f}, {.6f, 1.265f}, {1.05f, 1.03f}, {1.3f, .975f}, {1.8f, .885f}, {2.15f, .78f}, {2.32f, .69f}};
    private static final float[][] WIDE = {{-2.36f, .76f}, {-2.2f, .845f}, {-1.9f, .905f}, {-1.4f, .935f}, {-.5f, .92f}, {.5f, .92f}, {1.4f, .935f}, {1.85f, .895f}, {2.15f, .80f}, {2.32f, .68f}};
    private static final float[][] ROOF = {{-2.36f, .62f}, {-1.9f, .64f}, {-1.2f, .60f}, {-.3f, .605f}, {.4f, .62f}, {1f, .69f}, {1.4f, .70f}, {2.32f, .52f}};
    private static final float[][] LOW = {{-2.36f, .34f}, {-2.0f, .25f}, {-1.4f, .21f}, {1.5f, .20f}, {2.0f, .21f}, {2.32f, .25f}};

    /** A smooth line through a few points. */
    static float along(float[][] p, float x) {
        int n = p.length, i = 0;
        if (x <= p[0][0]) return p[0][1];
        if (x >= p[n - 1][0]) return p[n - 1][1];
        while (x > p[i + 1][0]) i++;
        float h = p[i + 1][0] - p[i][0], u = (x - p[i][0]) / h, m0 = lean(p, i) * h, m1 = lean(p, i + 1) * h, u2 = u * u, u3 = u2 * u;
        return (2 * u3 - 3 * u2 + 1) * p[i][1] + (u3 - 2 * u2 + u) * m0 + (3 * u2 - 2 * u3) * p[i + 1][1] + (u3 - u2) * m1;
    }

    private static float lean(float[][] p, int i) {
        int a = Math.max(0, i - 1), b = Math.min(p.length - 1, i + 1);
        return (p[b][1] - p[a][1]) / (p[b][0] - p[a][0]);
    }

    static final float REAR_END = -2.36f, FRONT_END = 2.32f;

    /** One half of the skin's outline across the car at x, from the sill (t = 0) to the middle of the roof (t = 1). */
    static void across(float x, float t, float[] out) {
        float cx = Math.max(REAR_END, Math.min(FRONT_END, x)), w = along(WIDE, cx), top = along(TOP, cx), low = along(LOW, cx), roof = along(ROOF, cx);
        float belt = Math.min(.955f - .018f * cx, top - .055f), h = top - belt;
        float[][] c = {{w * .90f, low}, {w * .955f, low + .015f}, {w * .985f, low + .13f}, {w * 1.0f, .52f}, {w * 1.005f, .66f}, {w * .992f, belt - .10f}, {w * .975f, belt - .02f}, {w * .945f, belt + h * .04f},
                {w * .945f + (roof - w * .945f) * .5f, belt + h * .47f}, {roof * 1.02f, belt + h * .86f}, {roof * .86f, belt + h * .965f}, {roof * .45f, belt + h}, {0, top}};
        int n = c.length;
        float s = t * (n - 1);
        int i = Math.min(n - 2, (int) s);
        float u = s - i, y = 0, z = 0;
        float[] k = {(1 - u) * (1 - u) * (1 - u) / 6, (3 * u * u * u - 6 * u * u + 4) / 6, (-3 * u * u * u + 3 * u * u + 3 * u + 1) / 6, u * u * u / 6};
        for (int j = 0; j < 4; j++) {
            int q = i - 1 + j;
            float qy, qz;
            if (q < 0) { qy = 2 * c[0][0] - c[1][0]; qz = 2 * c[0][1] - c[1][1]; }
            else if (q >= n) { qy = -c[2 * (n - 1) - q][0]; qz = c[2 * (n - 1) - q][1]; }
            else { qy = c[q][0]; qz = c[q][1]; }
            y += k[j] * qy;
            z += k[j] * qz;
        }
        // the ends close in a rounded face
        float over = x > FRONT_END ? (x - FRONT_END) / .16f : x < REAR_END ? (REAR_END - x) / .10f : 0;
        float mid = x > 0 ? .46f : .62f, shut = over <= 0 ? 1 : (float) Math.sqrt(Math.max(0, 1 - over * over));
        out[0] = x;
        out[1] = y * shut;                               // closed towards the middle, and leaning in a little above and below
        out[2] = mid + (z - mid) * (.84f + .16f * shut);
    }

    private static final int ROWS = 104, HALF = 44;

    Car3D() {
        List<float[]> v = new ArrayList<>();
        List<Integer> ix = new ArrayList<>();
        // the skin
        int wide = HALF * 2 + 1;
        float[][][] g = new float[ROWS + 1][wide][3];
        float[] xs = new float[ROWS + 1];
        for (int i = 0; i <= ROWS; i++) {
            float u = i / (float) ROWS;
            // closer together at the ends, where it curves most
            xs[i] = u < .1f ? REAR_END - .10f * (float) Math.cos(u / .1f * Math.PI / 2) : u > .9f ? FRONT_END + .16f * (float) Math.sin((u - .9f) / .1f * Math.PI / 2) : REAR_END + (FRONT_END - REAR_END) * (u - .1f) / .8f;
            for (int j = 0; j < wide; j++) {
                float t = 1 - Math.abs(j - HALF) / (float) HALF;
                across(xs[i], t, g[i][j]);
                if (i == 0 || i == ROWS) g[i][j][1] = 0;
                if (j > HALF) g[i][j][1] = -g[i][j][1];
            }
        }
        for (int i = 0; i <= ROWS; i++) for (int j = 0; j < wide; j++) {
            float[] a = g[Math.min(ROWS, i + 1)][j], b = g[Math.max(0, i - 1)][j], c = g[i][Math.min(wide - 1, j + 1)], d = g[i][Math.max(0, j - 1)];
            float[] n = cross(a[0] - b[0], a[1] - b[1], a[2] - b[2], d[0] - c[0], d[1] - c[1], d[2] - c[2]);
            if (i == 0 || i == ROWS) n = new float[]{i == 0 ? -1 : 1, 0, 0};
            v.add(new float[]{g[i][j][0], g[i][j][1], g[i][j][2], n[0], n[1], n[2], xs[i], 1 - Math.abs(j - HALF) / (float) HALF});
        }
        rowAt = new int[ROWS + 1];
        for (int i = 0; i < ROWS; i++) {
            rowAt[i] = ix.size();
            for (int j = 0; j < wide - 1; j++) quad(ix, i * wide + j, i * wide + j + 1, (i + 1) * wide + j + 1, (i + 1) * wide + j);
        }
        rowAt[ROWS] = skinEnd = ix.size();
        // a wheel, its axle along y, the outside at y = +1
        wheelAt = ix.size();
        float[][] ring = {{.60f, .93f}, {.70f, 1f}, {.93f, 1f}, {1f, .84f}, {1f, -.84f}, {.93f, -1f}, {.60f, -1f}};
        int seg = 48;
        for (int k = 0; k + 1 < ring.length; k++) {
            int s = v.size();
            float nr = ring[k][1] - ring[k + 1][1], ny = ring[k + 1][0] - ring[k][0], l = (float) Math.hypot(nr, ny);
            for (int j = 0; j <= seg; j++) for (int e = 0; e < 2; e++) {
                double q = j * 2 * Math.PI / seg;
                float cs = (float) Math.cos(q), sn = (float) Math.sin(q), r = ring[k + e][0];
                v.add(new float[]{r * cs, ring[k + e][1], r * sn, nr / l * cs, ny / l, nr / l * sn, 1, r});
            }
            for (int j = 0; j < seg; j++) quad(ix, s + j * 2, s + j * 2 + 1, s + j * 2 + 3, s + j * 2 + 2);
        }
        int hub = v.size();                                      // the rim: a dished disc, its spokes are worked out per pixel
        v.add(new float[]{0, .80f, 0, 0, 1, 0, 0, 0});
        for (int j = 0; j <= seg; j++) { double q = j * 2 * Math.PI / seg; float cs = (float) Math.cos(q), sn = (float) Math.sin(q); v.add(new float[]{.72f * cs, .90f, .72f * sn, -.14f * cs, .99f, -.14f * sn, 0, .72f}); }
        for (int j = 0; j < seg; j++) { ix.add(hub); ix.add(hub + 1 + j); ix.add(hub + 2 + j); }
        wheelN = ix.size() - wheelAt;
        // a box with soft edges, from -1 to 1: seats, floor, dashboard
        boxAt = ix.size();
        ball(v, ix, 16, .28f);
        boxN = ix.size() - boxAt;
        ballAt = ix.size();
        ball(v, ix, 16, 1f);
        ballN = ix.size() - ballAt;
        floorAt = ix.size();
        int f = v.size();
        for (int j = 0; j < 4; j++) { float x = j == 0 || j == 3 ? -1 : 1, y = j < 2 ? -1 : 1; v.add(new float[]{x, y, 0, 0, 0, 1, x, y}); }
        quad(ix, f, f + 1, f + 2, f + 3);
        floorN = ix.size() - floorAt;

        verts = new float[v.size() * FLOATS];
        for (int i = 0; i < v.size(); i++) System.arraycopy(v.get(i), 0, verts, i * FLOATS, FLOATS);
        index = new short[ix.size()];
        for (int i = 0; i < index.length; i++) index[i] = (short) (int) ix.get(i);
    }

    /** A ball squeezed towards a box; e = 1 is a ball. */
    private static void ball(List<float[]> v, List<Integer> ix, int n, float e) {
        int s = v.size();
        for (int i = 0; i <= n; i++) for (int j = 0; j <= n * 2; j++) {
            double a = Math.PI * (i / (double) n - .5), b = Math.PI * j / n;
            float x = (float) (Math.cos(a) * Math.cos(b)), y = (float) (Math.cos(a) * Math.sin(b)), z = (float) Math.sin(a);
            float[] w = {pow(x, e), pow(y, e), pow(z, e), pow(x, 2 - e), pow(y, 2 - e), pow(z, 2 - e)};
            float l = (float) Math.sqrt(w[3] * w[3] + w[4] * w[4] + w[5] * w[5]);
            v.add(new float[]{w[0], w[1], w[2], w[3] / l, w[4] / l, w[5] / l, 0, 0});
        }
        for (int i = 0; i < n; i++) for (int j = 0; j < n * 2; j++) quad(ix, s + i * (n * 2 + 1) + j, s + i * (n * 2 + 1) + j + 1, s + (i + 1) * (n * 2 + 1) + j + 1, s + (i + 1) * (n * 2 + 1) + j);
    }

    private static float pow(float x, float e) { return Math.signum(x) * (float) Math.pow(Math.abs(x), e); }
    private static void quad(List<Integer> l, int a, int b, int c, int d) { l.add(a); l.add(b); l.add(c); l.add(a); l.add(c); l.add(d); }

    private static float[] cross(float ax, float ay, float az, float bx, float by, float bz) {
        float x = ay * bz - az * by, y = az * bx - ax * bz, z = ax * by - ay * bx, l = (float) Math.sqrt(x * x + y * y + z * z);
        return l < 1e-9f ? new float[]{0, 0, 1} : new float[]{x / l, y / l, z / l};
    }

    // ------------------------------------------------------------------ one picture

    private Part skin(float from, float to, float part, float side, float inner, float[] place) {
        Part p = new Part();
        int a = 0, b = ROWS;
        for (int i = 0; i <= ROWS; i++) { float x = verts[i * (HALF * 2 + 1) * FLOATS + 6]; if (x <= from) a = i; if (x <= to) b = Math.min(ROWS, i + 1); }
        p.at = rowAt[a];
        p.n = rowAt[b] - p.at;
        p.part = part;
        p.side = side;
        p.inner = inner;
        p.place = place;
        return p;
    }

    private Part thing(int at, int n, float kind, float x, float y, float z, float sx, float sy, float sz, float r, float g, float b) {
        Part p = new Part();
        p.at = at;
        p.n = n;
        p.kind = kind;
        p.place = new float[]{sx, 0, 0, 0, 0, sy, 0, 0, 0, 0, sz, 0, x, y, z, 1};
        p.tone = new float[]{r, g, b};
        return p;
    }

    static final float AXLE = 1.42f, WHEEL = .355f;

    /** Everything in the picture, in drawing order. */
    List<Part> parts() {
        List<Part> l = new ArrayList<>();
        l.add(thing(floorAt, floorN, 3, 0, 0, 0, 4.6f, 4.6f, 1, 0, 0, 0));
        float[] same = turn(2, 0, 0, 0, 0);
        l.add(skin(-9, 9, 0, 0, 0, same));
        l.add(skin(-9, 9, 0, 0, 1, same));
        for (int d = FL; d <= RR; d++) {
            float side = d == FL || d == RL ? 1 : -1;
            boolean front = d < RL;
            if (open[d] <= 0) continue;
            float[] m = turn(2, side * -open[d] * (front ? 58 : 60), front ? .93f : -.15f, side * .87f, 0);
            for (int inner = 0; inner < 2; inner++) l.add(skin(front ? -.2f : -1.15f, front ? 1.05f : -.1f, front ? 1 : 2, side, inner, m));
        }
        if (open[BOOT] > 0) for (int inner = 0; inner < 2; inner++) l.add(skin(-9, -.7f, 3, 0, inner, turn(1, open[BOOT] * 58, -.86f, 0, 1.40f)));
        if (open[BONNET] > 0) for (int inner = 0; inner < 2; inner++) l.add(skin(1f, 9, 4, 0, inner, turn(1, -open[BONNET] * 48, 1.16f, 0, .98f)));
        for (int i = 0; i < 4; i++) {
            float side = i % 2 == 0 ? 1 : -1, r = i < 2 && steer != 0 ? steer : 0;
            float[] m = turn(2, r + (side < 0 ? 180 : 0), 0, 0, 0);
            Part p = thing(wheelAt, wheelN, 1, i < 2 ? AXLE : -AXLE, side * .80f, WHEEL, 1, 1, 1, .05f, .05f, .055f);
            for (int c = 0; c < 3; c++) { float s = c == 1 ? .115f : WHEEL; for (int k = 0; k < 3; k++) p.place[c * 4 + k] = m[c * 4 + k] * s; }
            l.add(p);
        }
        for (int s = -1; s <= 1; s += 2) {
            Part p = thing(ballAt, ballN, 4, .74f, s * 1.015f, 1.035f, .085f, .115f, .07f, 0, 0, 0);       // mirrors go with their door
            int d = s > 0 ? FL : FR;
            if (open[d] > 0) p.place = times(turn(2, s * -open[d] * 58, .93f, s * .87f, 0), p.place);
            l.add(p);
        }
        // inside
        l.add(thing(boxAt, boxN, 2, 0, 0, .27f, 2.15f, .74f, .05f, .05f, .05f, .055f));
        l.add(thing(boxAt, boxN, 2, .93f, 0, .82f, .20f, .76f, .13f, .075f, .078f, .085f));
        l.add(thing(boxAt, boxN, 2, .76f, 0, .97f, .015f, .20f, .105f, .02f, .05f, .10f));                      // its screen
        l.add(thing(boxAt, boxN, 2, .35f, 0, .43f, .55f, .10f, .15f, .09f, .09f, .10f));
        for (int i = 0; i < 4; i++) l.add(thing(boxAt, boxN, 2, i < 2 ? AXLE : -AXLE, i % 2 == 0 ? .66f : -.66f, i < 2 ? .50f : .57f, .46f, .03f, i < 2 ? .27f : .36f, .012f, .012f, .014f));      // behind the wheels
        for (int s = -1; s <= 1; s += 2) seat(l, .22f, s * .37f, .245f);
        for (int s = -1; s <= 1; s += 2) seat(l, -.68f, s * .32f, .28f);
        l.add(thing(boxAt, boxN, 2, -1.55f, 0, .56f, .62f, .62f, .04f, .11f, .11f, .12f));                      // boot floor
        l.add(thing(boxAt, boxN, 2, 1.62f, 0, .56f, .50f, .55f, .04f, .10f, .10f, .11f));
        Part w = thing(ballAt, ballN, 5, .64f, .37f, .86f, .035f, .19f, .19f, .03f, .03f, .035f);
        l.add(w);
        return l;
    }

    private void seat(List<Part> l, float x, float y, float wide) {
        l.add(thing(boxAt, boxN, 2, x, y, .50f, .26f, wide, .09f, .34f, .27f, .21f));
        Part b = thing(boxAt, boxN, 2, 0, 0, .33f, .075f, wide * .93f, .33f, .36f, .29f, .23f);
        b.place = times(times(turn(2, 0, 0, 0, 0), new float[]{1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, x - .25f, y, .50f, 1}), times(turn(1, -16, 0, 0, 0), b.place));
        l.add(b);
        Part h = thing(boxAt, boxN, 2, x - .25f - .205f, y, 1.17f, .05f, .12f, .075f, .36f, .29f, .23f);
        l.add(h);
    }

    // ------------------------------------------------------------------ sums, columns first

    /** Turns by degrees round an axis (1 = across the car, 2 = upright) through a point. */
    static float[] turn(int axis, float deg, float x, float y, float z) {
        float c = (float) Math.cos(Math.toRadians(deg)), s = (float) Math.sin(Math.toRadians(deg));
        float[] m = axis == 2 ? new float[]{c, s, 0, 0, -s, c, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1} : new float[]{c, 0, -s, 0, 0, 1, 0, 0, s, 0, c, 0, 0, 0, 0, 1};
        m[12] = x - (m[0] * x + m[4] * y + m[8] * z);
        m[13] = y - (m[1] * x + m[5] * y + m[9] * z);
        m[14] = z - (m[2] * x + m[6] * y + m[10] * z);
        return m;
    }

    static float[] times(float[] a, float[] b) {
        float[] r = new float[16];
        for (int c = 0; c < 4; c++) for (int i = 0; i < 4; i++) for (int k = 0; k < 4; k++) r[c * 4 + i] += a[k * 4 + i] * b[c * 4 + k];
        return r;
    }

    /** How high the picture's middle is: higher while the boot is up. */
    private float middle() { return .66f + .26f * open[BOOT]; }

    float[] eye() {
        double y = Math.toRadians(yaw), p = Math.toRadians(pitch);
        float d = 7.4f / zoom * (1 + .16f * open[BOOT]);
        return new float[]{(float) (Math.cos(y) * Math.cos(p)) * d, (float) (Math.sin(y) * Math.cos(p)) * d, middle() + (float) Math.sin(p) * d};
    }

    /** From the car's metres to the screen. */
    float[] camera(float aspect) {
        float[] e = eye(), f = cross(0, 0, 0, 0, 0, 0);
        float l = (float) Math.sqrt(e[0] * e[0] + e[1] * e[1] + (e[2] - middle()) * (e[2] - middle()));
        f = new float[]{-e[0] / l, -e[1] / l, (middle() - e[2]) / l};
        float[] r = cross(f[0], f[1], f[2], 0, 0, 1), u = cross(r[0], r[1], r[2], f[0], f[1], f[2]);
        float[] view = {r[0], u[0], -f[0], 0, r[1], u[1], -f[1], 0, r[2], u[2], -f[2], 0, -(r[0] * e[0] + r[1] * e[1] + r[2] * e[2]), -(u[0] * e[0] + u[1] * e[1] + u[2] * e[2]), f[0] * e[0] + f[1] * e[1] + f[2] * e[2], 1};
        float tall = (float) Math.tan(Math.toRadians(17)) * (aspect < 1.75f ? 1.75f / aspect : 1), near = 1.2f, far = 30;    // the whole car fits, upright too
        float[] flat = {1 / (tall * aspect), 0, 0, 0, 0, 1 / tall, 0, 0, 0, 0, -(far + near) / (far - near), -1, 0, 0, -2 * far * near / (far - near), 0};
        return times(flat, view);
    }

    private static final float[][] MIDDLE = {{.4f, .95f, .7f}, {.4f, -.95f, .7f}, {-.55f, .95f, .7f}, {-.55f, -.95f, .7f}, {-2.1f, 0, 1.0f}, {1.75f, 0, .9f}};

    /** Which door, boot or bonnet a tap at (x, y), each from -1 to 1, y up, is on; -1 = none. */
    int hit(float x, float y, float aspect) {
        float[] m = camera(aspect), e = eye();
        int best = -1;
        float near = .16f;
        for (int d = 0; d < 6; d++) {
            float[] p = MIDDLE[d];
            if (d < 4 && e[1] * p[1] < .9f && open[d] < .5f) continue;                   // on the far side
            if (d == BOOT && e[0] > 1.5f || d == BONNET && e[0] < -1.5f) continue;
            float w = m[3] * p[0] + m[7] * p[1] + m[11] * p[2] + m[15];
            float px = (m[0] * p[0] + m[4] * p[1] + m[8] * p[2] + m[12]) / w, py = (m[1] * p[0] + m[5] * p[1] + m[9] * p[2] + m[13]) / w;
            float q = (float) Math.hypot((px - x) * aspect, py - y) * (aspect < 1 ? 1 / aspect : 1) / 2;
            if (q < near) { near = q; best = d; }
        }
        return best;
    }

    // ------------------------------------------------------------------ the two programs

    static final String VERTEX = String.join("\n",
            "uniform mat4 u_cam, u_place;",
            "uniform float u_shift;",                                                 // not u_inner: a chip may count finer here than per pixel, and one name can't be both
            "attribute vec3 a_pos, a_nor;",
            "attribute vec2 a_uv;",
            "varying vec3 v_pos, v_world, v_nor;",
            "varying vec2 v_uv;",
            "void main() {",
            "  v_pos = a_pos;",                                                     // on the shut car
            "  v_uv = a_uv;",
            "  vec4 w = u_place * vec4(a_pos - a_nor * u_shift * 0.045, 1.0);",
            "  v_world = w.xyz;",
            "  v_nor = mat3(u_place[0].xyz, u_place[1].xyz, u_place[2].xyz) * a_nor;",
            "  gl_Position = u_cam * w;",
            "}");

    /** kind: 0 skin, 1 wheel, 2 things inside, 3 ground, 4 mirror, 5 steering wheel. part: 0 body, 1 front door, 2 rear door, 3 boot, 4 bonnet. */
    static final String PIXEL = String.join("\n",
            "#ifdef GL_FRAGMENT_PRECISION_HIGH",
            "precision highp float;",
            "#else",
            "precision mediump float;",
            "#endif",
            "uniform float u_kind, u_part, u_side, u_inner, u_lamps, u_brake, u_day, u_pass;",
            "uniform vec3 u_eye, u_paint, u_tone, u_ground;",
            "uniform vec4 u_doors;",                                                 // open: front left, front right, rear left, rear right
            "uniform vec2 u_size;",                                                  // of the picture, in pixels
            "uniform vec2 u_lids;",                                                  // boot, bonnet
            "varying vec3 v_pos, v_world, v_nor;",
            "varying vec2 v_uv;",
            // a studio round the car: a light ceiling panel, two strips, a dark floor
            "vec3 room(vec3 d) {",
            "  float up = d.z;",
            "  vec3 c = mix(vec3(0.30, 0.33, 0.38), vec3(0.42, 0.47, 0.55), smoothstep(-0.05, 0.9, up));",
            "  c = mix(vec3(0.07, 0.075, 0.085), c, smoothstep(-0.16, 0.06, up));",
            "  c += vec3(1.0, 1.0, 1.02) * 1.25 * smoothstep(0.62, 0.72, up) * smoothstep(0.75, 0.45, abs(d.y)) ;",
            "  c += vec3(0.95, 0.98, 1.05) * 0.8 * smoothstep(0.10, 0.16, up) * smoothstep(0.34, 0.26, up) * smoothstep(0.25, 0.55, abs(d.y));",
            "  return c * mix(0.9, 1.25, u_day);",
            "}",
            // distance inside each panel, in metres; below 0 = outside
            "float frontDoor(vec3 p, float t) { float z = max(0.0, p.z - 0.97); return min(min(min(p.x + 0.135, 0.93 - 1.62 * z - p.x), p.z - 0.315 ), (0.775 - t) * 1.6); }",
            "float rearDoor(vec3 p, float t) { float z = max(0.0, p.z - 0.97); float d = min(min(-0.155 - p.x, p.x + 1.07 - 0.25 * z), min(p.z - 0.315, (0.775 - t) * 1.6));",
            "  return min(d, length(vec2(p.x + 1.42, p.z - 0.355)) - 0.45); }",
            "float bootLid(vec3 p) { return min(min(-0.88 - p.x, 0.655 - abs(p.y)), p.z - 0.80); }",
            "float bonnetLid(vec3 p) { return min(min(p.x - 1.13, 0.70 - abs(p.y) - 0.10 * max(0.0, p.x - 1.5)), min(p.z - 0.66, 2.30 - p.x)); }",
            "float line(float d) { return smoothstep(0.0105, 0.0035, abs(d)); }",
            "void main() {",
            "  vec3 e = normalize(u_eye - v_world), n = normalize(v_nor);",
            "  if (dot(n, e) < 0.0) n = -n;",
            "  vec3 r = reflect(-e, n);",
            "  float edge = pow(1.0 - max(0.0, dot(n, e)), 4.0);",
            "  float light = 0.60 + 0.34 * n.z + 0.18 * max(0.0, dot(n, normalize(u_eye)));",
            "  vec3 c;",
            "  if (u_kind > 4.5) {",                                                  // steering wheel: only its rim and a spoke
            "    float q = length(v_pos.yz); if (q < 0.80 && abs(v_pos.z) > 0.16) discard;",
            "    c = u_tone * light + 0.05 * edge;",
            "  } else if (u_kind > 3.5) {",
            "    c = v_pos.x < -0.45 ? vec3(0.05) + 0.5 * room(r) : u_paint * light * 0.85 + room(r) * (0.07 + 0.6 * edge);",
            "  } else if (u_kind > 2.5) {",
            "    vec2 q = v_world.xy; float d = length(max(abs(q) - vec2(1.75, 0.45), 0.0));",
            "    float shade = smoothstep(0.95, 0.05, d);",
            "    float pool = smoothstep(4.4, 1.4, length(q * vec2(0.8, 1.0)));",
            "    c = u_ground * (1.0 + mix(0.30, 0.06, u_day) * pool) * (1.0 - 0.74 * shade);",
            "    float beam = smoothstep(1.9, 3.0, q.x) * smoothstep(4.6, 2.8, q.x) * smoothstep(0.62, 0.1, abs(abs(q.y) - 0.62) - 0.10 * (q.x - 2.3));",
            "    c += vec3(0.75, 0.80, 0.9) * 0.34 * beam * u_lamps * mix(1.0, 0.35, u_day);",
            "    c += vec3(0.9, 0.05, 0.05) * 0.30 * (0.4 * u_lamps + 0.6 * u_brake) * smoothstep(-2.2, -2.6, q.x) * smoothstep(-4.2, -2.6, q.x) * smoothstep(1.3, 0.2, abs(q.y));",
            "    vec2 rim = min(gl_FragCoord.xy, u_size - gl_FragCoord.xy) / u_size;",         // melts into the page before the picture ends
            "    c = mix(u_ground, c, smoothstep(4.6, 3.2, length(q)) * smoothstep(0.0, 0.10, rim.x) * smoothstep(0.0, 0.16, rim.y));",
            "  } else if (u_kind > 1.5) {",
            "    c = u_tone * (0.45 + 0.75 * light) + 0.06 * edge;",
            "  } else if (u_kind > 0.5) {",
            "    float q = length(v_pos.xz), a = atan(v_pos.z, v_pos.x);",
            "    if (v_uv.x < 0.5) {",                                                // rim: ten blades, bright on one side
            "      float b = abs(fract(a * 0.7957747 + 0.5) - 0.5) * 2.0;",           // 5 pairs
            "      float blade = smoothstep(0.30, 0.36, b) * smoothstep(0.86, 0.80, b);",
            "      float metal = max(blade, max(smoothstep(0.655, 0.67, q), smoothstep(0.17, 0.155, q)));",
            "      c = mix(vec3(0.025), vec3(0.50, 0.52, 0.55) * light + room(r) * 0.42, metal);",
            "      c = mix(c, vec3(0.03), smoothstep(0.075, 0.065, q));",
            "    } else c = u_tone * light + 0.05 * edge;",
            "  } else {",
            "    vec3 p = v_pos; float t = v_uv.y, l = p.y > 0.0 ? 1.0 : 0.0;",
            "    float df = frontDoor(p, t), dr = rearDoor(p, t), db = bootLid(p), dn = bonnetLid(p);",
            "    float openF = mix(u_doors.y, u_doors.x, l), openR = mix(u_doors.w, u_doors.z, l);",
            "    if (u_part < 0.5) {",
            "      if (df > 0.0 && openF > 0.0 || dr > 0.0 && openR > 0.0 || db > 0.0 && u_lids.x > 0.0 || dn > 0.0 && u_lids.y > 0.0) discard;",
            "    } else {",
            "      float own = u_part < 1.5 ? df : u_part < 2.5 ? dr : u_part < 3.5 ? db : dn;",
            "      if (own < 0.004 || u_part < 2.5 && p.y * u_side < 0.0) discard;",
            "    }",
            "    float wheel = min(length(vec2(p.x - 1.42, p.z - 0.355)), length(vec2(p.x + 1.42, p.z - 0.355)));",
            "    if (wheel < 0.402 && abs(p.y) > 0.5) discard;",
            // windows: the sides, then everything from the windscreen over the roof to the tail
            "    float z = p.z, slope = max(0.0, z - 0.97);",
            "    float side = min(min(z - 0.985 + 0.018 * p.x, (0.745 - t) * 1.6), min(0.80 - 1.62 * slope - p.x, p.x + 1.72 - 1.9 * slope));",
            "    float top = min(min((t - 0.80) * 1.6, 1.04 - p.x), p.x + 1.93);",
            "    float seam = min(abs(p.x - 0.33), abs(p.x + 0.86));",                // where windscreen, roof and rear window meet
            "    float glass = max(smoothstep(-0.003, 0.003, side), smoothstep(-0.003, 0.003, top));",
            "    if (u_inner > 0.5) {",                                               // the trim behind the skin; windows stay open
            "      if (glass > 0.5 || p.x > 2.12 || p.x < -2.25) discard;",
            "      c = mix(vec3(0.055, 0.056, 0.062), vec3(0.30, 0.24, 0.19), smoothstep(0.66, 0.67, z) * smoothstep(0.86, 0.85, z) * step(0.5, u_part) * step(u_part, 2.5)) * (0.4 + 0.8 * light);",
            "      gl_FragColor = vec4(c, 1.0); return;",
            "    }",
            "    vec3 paint = u_paint * light * 0.86 + u_paint * 0.10 * room(r) + room(r) * (0.055 + 0.62 * edge);",
            "    c = paint;",
            // black trim along the bottom, round the wheels and in the bumpers
            "    float low = smoothstep(0.315, 0.305, z);",
            "    low = max(low, smoothstep(0.428, 0.421, wheel) * step(0.5, abs(p.y)));",
            "    low = max(low, step(2.0, p.x) * smoothstep(0.012, 0.0, max(abs(z - 0.40) - 0.055, abs(p.y) - 0.66)));",
            "    low = max(low, smoothstep(0.005, -0.005, z - mix(0.31, 0.44, smoothstep(-1.85, -2.2, p.x))));",
            "    c = mix(c, vec3(0.028) + room(r) * (0.02 + 0.2 * edge), low);",
            // lines between panels
            "    float gap = max(max(line(df) , line(dr)), max(line(db) * step(p.x, -0.5), line(dn) * step(0.5, p.x)));",
            "    if (glass < 0.5) c = mix(c, vec3(0.012), gap * 0.9 * (1.0 - low));",
            // handles, flush with the door
            "    float hx = min(abs(p.x + 0.02), abs(p.x + 0.90));",
            "    float handle = smoothstep(0.008, 0.0, max(hx - 0.085, abs(z - 0.845) - 0.013));",
            "    c = mix(c, c * 0.45, handle * step(t, 0.6));",
            // lamps
            "    float ay = abs(p.y);",
            "    float head = max(max(0.40 - ay, ay - 1.0), abs(z - 0.665 - 0.05 * (ay - 0.4)) - 0.026 - 0.018 * smoothstep(0.4, 0.8, ay));",
            "    head = smoothstep(0.006, -0.004, head) * step(1.72, p.x);",
            "    float bar = smoothstep(0.004, -0.002, abs(z - 0.658) - 0.007) * step(ay, 0.42) * step(2.2, p.x);",
            "    float core = smoothstep(0.014, 0.004, abs(z - 0.668 - 0.05 * (ay - 0.4)));",
            "    c = mix(c, vec3(0.05) + room(r) * 0.16 + vec3(0.95, 0.98, 1.0) * core * (0.25 + 1.1 * u_lamps), head);",
            "    c = mix(c, vec3(0.30) + vec3(0.80, 0.83, 0.86) * u_lamps, bar);",
            "    float tail = smoothstep(0.004, -0.004, abs(z - 0.865 - 0.02 * ay) - 0.030 - 0.022 * smoothstep(0.45, 0.8, ay)) * step(p.x, -1.98);",
            "    float glow = 0.35 + 0.45 * u_lamps + 0.9 * u_brake;",
            "    float thread = smoothstep(0.016, 0.004, abs(z - 0.865 - 0.02 * ay));",
            "    c = mix(c, vec3(0.42, 0.012, 0.02) * glow + vec3(1.0, 0.22, 0.18) * thread * (0.25 * u_lamps + 0.85 * u_brake) + room(r) * (0.05 + 0.4 * edge), tail);",
            // number plate
            "    float plate = smoothstep(0.006, 0.0, max(ay - 0.26, abs(z - 0.62) - 0.055)) * step(p.x, -2.2);",
            "    float frame = smoothstep(0.006, 0.0, max(ay - 0.275, abs(z - 0.62) - 0.07)) * step(p.x, -2.2);",
            "    c = mix(mix(c, vec3(0.03), frame), vec3(0.80, 0.81, 0.83) * light, plate);",
            "    if (glass > 0.0) {",
            "      vec3 g = vec3(0.012, 0.015, 0.02) + room(r) * (0.13 + 0.75 * edge);",
            "      float rim = max(smoothstep(0.022, 0.016, max(side, top)), top > 0.0 ? smoothstep(0.016, 0.010, seam) : smoothstep(0.030, 0.024, abs(p.x + 0.145)));",
            "      if (rim > 0.5) c = mix(c, vec3(0.012) + room(r) * (0.04 + 0.5 * edge), glass);",
            "      else { if (u_pass < 0.5) discard; gl_FragColor = vec4(g, 0.62 + 0.35 * edge); return; }",
            "    }",
            "    if (u_pass > 0.5) discard;",
            "  }",
            "  gl_FragColor = vec4(c, 1.0);",
            "}");
}
