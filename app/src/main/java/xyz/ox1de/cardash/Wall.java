package xyz.ox1de.cardash;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.net.Uri;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.Random;

/**
 * The wallpapers: four drawn from the theme's own colours, or a picture of the owner's. Each is painted once into
 * one still picture, off the main thread, and dimmed just enough that the speed on top stays easy to read.
 */
final class Wall {

    static final String[] NAMES = {"The road", "Dunes", "Aurora", "Contours", "City", "Your picture"};
    static final int OFF = 0, DUNES = 1, AURORA = 2, CONTOURS = 3, CITY = 4, OWN = 5;

    private Wall() { }

    static File file(Context c) { return new File(c.getFilesDir(), "wall.jpg"); }

    /** Keeps the owner's picture, made small enough for the screen. @return null when done, else what went wrong */
    static String take(Context c, Uri from) {
        try {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            try (InputStream in = c.getContentResolver().openInputStream(from)) { BitmapFactory.decodeStream(in, null, o); }
            if (o.outWidth <= 0) return "That file isn't a picture Android can open";
            android.util.DisplayMetrics dm = c.getResources().getDisplayMetrics();
            int most = Math.max(1600, Math.min(3840, Math.max(dm.widthPixels, dm.heightPixels)));      // as sharp as this screen can show
            o.inJustDecodeBounds = false;
            o.inSampleSize = 1;
            while (Math.max(o.outWidth, o.outHeight) / (o.inSampleSize * 2) >= most) o.inSampleSize *= 2;
            Bitmap b;
            try (InputStream in = c.getContentResolver().openInputStream(from)) { b = BitmapFactory.decodeStream(in, null, o); }
            if (b == null) return "That file isn't a picture Android can open";
            float s = (float) most / Math.max(b.getWidth(), b.getHeight());
            if (s < 1) b = Bitmap.createScaledBitmap(b, Math.round(b.getWidth() * s), Math.round(b.getHeight() * s), true);
            File tmp = new File(file(c).getPath() + ".tmp");
            try (FileOutputStream out = new FileOutputStream(tmp)) { b.compress(Bitmap.CompressFormat.JPEG, 90, out); }
            b.recycle();
            return tmp.renameTo(file(c)) ? null : "Couldn't save the picture";
        } catch (SecurityException e) {
            return "Android didn't give CarDash access to that file";
        } catch (Exception | OutOfMemoryError e) {
            return "Couldn't read the picture";
        }
    }

    /** @return the finished wallpaper, or null if there is none to show */
    static Bitmap make(Context c, int which, Look L, int w, int h) {
        Bitmap b;
        try { b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); } catch (OutOfMemoryError e) { return null; }
        Canvas v = new Canvas(b);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG);
        v.drawColor(L.bg);
        if (which == OFF) road(v, p, L, w, h);
        else if (which == DUNES) dunes(v, p, L, w, h);
        else if (which == AURORA) aurora(v, p, L, w, h);
        else if (which == CONTOURS) contours(v, p, L, w, h);
        else if (which == CITY) city(v, p, L, w, h);
        else {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(file(c).getPath(), o);
            if (o.outWidth <= 0) return null;
            o.inJustDecodeBounds = false;
            o.inSampleSize = 1;
            while (o.outWidth / (o.inSampleSize * 2) >= w && o.outHeight / (o.inSampleSize * 2) >= h) o.inSampleSize *= 2;
            Bitmap own;
            try { own = BitmapFactory.decodeFile(file(c).getPath(), o); } catch (OutOfMemoryError e) { return null; }
            if (own == null) return null;
            float s = Math.max((float) w / own.getWidth(), (float) h / own.getHeight());   // fills the screen, middle kept
            v.translate((w - own.getWidth() * s) / 2, (h - own.getHeight() * s) / 2);
            v.scale(s, s);
            v.drawBitmap(own, 0, 0, p);
            v.setBitmap(b);
            own.recycle();
            v = new Canvas(b);
        }
        float f = Palette.fade(worst(b, L.light), L.bg, L.text2);
        if (f > 0) v.drawColor(Math.round(f * 255) << 24 | L.bg & 0xFFFFFF);
        return b;
    }

    /** The colour that is hardest to read on, where the words are: the left part. Specks don't count. */
    private static int worst(Bitmap b, boolean light) {
        Bitmap s = Bitmap.createScaledBitmap(b, 48, 27, true);
        int[] px = new int[29 * 27];
        s.getPixels(px, 0, 29, 0, 0, 29, 27);
        if (s != b) s.recycle();
        Integer[] by = new Integer[px.length];
        for (int i = 0; i < px.length; i++) by[i] = px[i];
        java.util.Arrays.sort(by, (x, y) -> Double.compare(Palette.bright(x), Palette.bright(y)));
        return by[light ? by.length / 33 : by.length - 1 - by.length / 33];
    }

    private static int mix(int a, int b, float t) { return Palette.mix(a, b, t); }

    /** Stands for the moving road in the list of choices; never shown big. */
    private static void road(Canvas v, Paint p, Look L, int w, int h) {
        p.setShader(new LinearGradient(0, 0, 0, h * .42f, L.bg, mix(L.bg, L.accent, .35f), Shader.TileMode.CLAMP));
        v.drawRect(0, 0, w, h * .42f, p);
        p.setShader(null);
        Path q = new Path();
        q.moveTo(w * .47f, h * .42f); q.lineTo(w * .53f, h * .42f); q.lineTo(w * .95f, h); q.lineTo(w * .05f, h); q.close();
        p.setColor(L.track);
        v.drawPath(q, p);
        p.setColor(L.text2);
        for (float t = .12f; t < 1; t += .3f) {
            float y = h * (.42f + .58f * t * t), z = h * (.42f + .58f * (t + .13f) * (t + .13f)), s = w * .012f;
            q = new Path();
            q.moveTo(w * .5f - s * t, y); q.lineTo(w * .5f + s * t, y); q.lineTo(w * .5f + s * (t + .13f), z); q.lineTo(w * .5f - s * (t + .13f), z); q.close();
            v.drawPath(q, p);
        }
    }

    private static void dunes(Canvas v, Paint p, Look L, int w, int h) {
        int glow = mix(L.bg, L.accent, L.light ? .30f : .34f);
        p.setShader(new LinearGradient(0, 0, 0, h * .7f, L.bg, glow, Shader.TileMode.CLAMP));
        v.drawRect(0, 0, w, h, p);
        p.setShader(null);
        p.setColor(mix(glow, L.light ? 0xFFFFFFFF : L.accent, L.light ? .8f : .45f));
        v.drawCircle(w * .40f, h * .47f, h * .085f, p);
        for (int i = 0; i < 5; i++) {
            float y = h * (.52f + i * .105f), t = i / 4f;
            Path q = new Path();
            q.moveTo(0, h);
            for (int x = 0; x <= w; x += 8) {
                double u = (double) x / w;
                q.lineTo(x, y - (float) (h * (.052 * Math.sin(u * (5.2 + i * .9) + i * 2.1) + .021 * Math.sin(u * (12.5 - i) + i * 1.3))));
            }
            q.lineTo(w, h);
            q.close();
            int near = L.light ? mix(L.bg, L.accent, .42f) : mix(L.bg, 0xFF000000, .38f);
            p.setShader(new LinearGradient(0, y - h * .07f, 0, y + h * .16f, mix(glow, near, .25f + .75f * t), mix(glow, near, Math.min(1, .5f + .75f * t)), Shader.TileMode.CLAMP));
            v.drawPath(q, p);
        }
        p.setShader(null);
    }

    private static void aurora(Canvas v, Paint p, Look L, int w, int h) {
        int[] c = {L.accent, Palette.turn(L.accent, 170, .8f), Palette.turn(L.accent, 285, .8f)};
        float[][] at = {{.18f, .92f, .62f, 0}, {.52f, .62f, .46f, 1}, {.36f, .18f, .42f, 2}, {.78f, .22f, .55f, 0}};
        for (float[] a : at) {
            int k = c[(int) a[3]] & 0xFFFFFF, s = L.light ? 0x66 : 0x58;
            p.setShader(new RadialGradient(w * a[0], h * a[1], w * a[2], new int[]{s << 24 | k, s / 3 << 24 | k, k}, new float[]{0, .5f, 1}, Shader.TileMode.CLAMP));
            v.drawRect(0, 0, w, h, p);
        }
        p.setShader(null);
    }

    private static void contours(Canvas v, Paint p, Look L, int w, int h) {
        p.setStyle(Paint.Style.STROKE);
        for (int i = 1; i < 30; i++) {
            Path q = new Path();
            float r = i * h * .056f;
            for (int d = 0; d <= 360; d += 3) {
                double t = Math.toRadians(d);
                double k = r * (1 + .16 * Math.sin(2 * t + .6 + i * .05) + .09 * Math.sin(3 * t + i * .11) + .035 * Math.sin(5 * t - i * .17));
                float x = w * .36f + (float) (k * 1.25 * Math.cos(t)), y = h * .66f + (float) (k * .85 * Math.sin(t));
                if (d == 0) q.moveTo(x, y); else q.lineTo(x, y);
            }
            boolean main = i % 5 == 0;
            p.setStrokeWidth(h / 720f * (main ? 2.6f : 1.4f));
            p.setColor(mix(L.bg, L.accent, main ? .42f : .22f));
            v.drawPath(q, p);
        }
        p.setStyle(Paint.Style.FILL);
    }

    private static void city(Canvas v, Paint p, Look L, int w, int h) {
        int glow = mix(L.bg, L.accent, L.light ? .28f : .30f);
        p.setShader(new LinearGradient(0, h * .2f, 0, h, L.bg, glow, Shader.TileMode.CLAMP));
        v.drawRect(0, 0, w, h, p);
        p.setShader(null);
        Random r = new Random(7);
        for (int row = 0; row < 3; row++) {
            int wall = mix(glow, L.light ? L.accent : mix(L.bg, 0xFF000000, .45f), L.light ? .10f + row * .14f : .35f + row * .32f);
            int lamp = L.light ? mix(wall, 0xFFFFFFFF, .45f) : mix(wall, L.warn, .30f + row * .14f);
            float u = h * (.020f + row * .006f);
            for (float x = -u * r.nextInt(5); x < w; ) {
                int cols = 4 + r.nextInt(5);
                float bw = cols * u, top = h * (.60f + row * .11f - r.nextFloat() * .20f);
                p.setColor(wall);
                v.drawRect(x, top, x + bw, h, p);
                p.setColor(lamp);
                for (float y = top + u; y < h; y += u * 1.5f)
                    for (int i = 0; i < cols - 1; i++) if (r.nextInt(100) < 26)
                        v.drawRect(x + u * (i + .72f), y, x + u * (i + 1.28f), y + u * .62f, p);
                x += bw + u * (r.nextInt(3) == 0 ? 1 : 0);
            }
        }
    }
}
