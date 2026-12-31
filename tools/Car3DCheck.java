package xyz.ox1de.cardash;

/** Checks for the 3D car: its shape is whole, and a tap finds the right door. Run by CI; needs only a JDK. */
public final class Car3DCheck {
    static int ok, bad;
    static void is(String w, boolean x) { if (x) ok++; else { bad++; System.out.println("FAILED " + w); } }

    public static void main(String[] a) {
        Car3D c = new Car3D();
        int n = c.verts.length / Car3D.FLOATS;
        is("few enough corners for short numbers", n < 32768 && c.index.length % 3 == 0);
        boolean whole = true, unit = true, inside = true;
        for (float v : c.verts) whole &= !Float.isNaN(v) && !Float.isInfinite(v);
        for (int i = 0; i < n; i++) { int o = i * Car3D.FLOATS; float x = c.verts[o + 3], y = c.verts[o + 4], z = c.verts[o + 5]; unit &= Math.abs(Math.sqrt(x * x + y * y + z * z) - 1) < 1e-3; }
        for (short s : c.index) inside &= s >= 0 && s < n;
        is("every number is one", whole);
        is("directions are one long", unit);
        is("the index stays inside", inside);
        for (float x = -2.3f; x < 2.3f; x += .1f) {
            float[] p = new float[3], q = new float[3];
            Car3D.across(x, 0, p);
            Car3D.across(x, 1, q);
            is("no wider than a car at " + x, p[1] > .4f && p[1] < 1 && Math.abs(q[1]) < 1e-4 && q[2] > p[2] + .3f && q[2] < 1.6f);
        }
        for (int d = 0; d < 6; d++) c.open[d] = d % 2;
        boolean range = true;
        for (Car3D.Part p : c.parts()) { range &= p.at >= 0 && p.n > 0 && p.at + p.n <= c.index.length; for (float v : p.place) range &= !Float.isNaN(v); }
        is("each part is a piece of the index", range);
        for (int d = 0; d < 6; d++) c.open[d] = 0;
        c.yaw = 90; c.pitch = 10; c.zoom = 1.2f;                       // from its left; the front is on the left
        is("front left", c.hit(-.12f, 0, 1.8f) == Car3D.FL);
        is("rear left", c.hit(.17f, 0, 1.8f) == Car3D.RL);
        is("beside the car", c.hit(0, .95f, 1.8f) == -1);
        c.yaw = -90;
        is("front right", c.hit(.12f, 0, 1.8f) == Car3D.FR);
        c.yaw = 180;
        is("the boot from behind", c.hit(0, .1f, 1.8f) == Car3D.BOOT);
        c.yaw = 0;
        is("the bonnet from the front", c.hit(0, .1f, 1.8f) == Car3D.BONNET);
        c.yaw = 180; c.pitch = 10; c.open[Car3D.BOOT] = 1;
        float[] m = c.camera(1.8f);
        float w = m[7] * 0 + m[3] * -1.6f + m[11] * 2.2f + m[15], top = (m[1] * -1.6f + m[9] * 2.2f + m[13]) / w;
        is("an open boot fits in the picture", top < 1);
        System.out.println(ok + " passed, " + bad + " failed");
        if (bad > 0) System.exit(1);
    }
}
