package xyz.ox1de.cardash;

import android.location.Location;
import android.os.SystemClock;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.file.Files;
import java.util.HashMap;
import java.util.Map;

/**
 * Keeps the speed limit block for where you are: fetched once from the project's "speed-data" branch, then
 * read from this unit's storage, so the limits also work without internet. Called on the UI thread; files
 * and the network are handled on the background thread.
 */
final class LimitFeed {
    private static final String BASE = "https://raw.githubusercontent.com/" + Updater.REPO + "/speed-data/";
    private static final long RENEW = 30L * 24 * 3600_000;

    static final int WAITING = 0, READY = 1, LOADING = 2, NONE = 3, NO_NET = 4;

    final MainActivity a;
    final Limits limits = new Limits();
    int state = WAITING;
    private String want = "";                  // the block for this place
    private boolean busy;
    private long tried;
    private int fails;
    private Map<String, Integer> index;        // what there is, with sizes; read once per run

    LimitFeed(MainActivity m) { a = m; }

    boolean on() { return a.sp.getBoolean("limits", false); }

    private File file(String block) { return new File(new File(a.getFilesDir(), "speed"), block + ".lim"); }

    /** Bytes kept on this unit. */
    long kept() {
        long n = 0;
        File[] l = new File(a.getFilesDir(), "speed").listFiles();
        if (l != null) for (File f : l) n += f.length();
        return n;
    }

    void turn(boolean on) {
        a.sp.edit().putBoolean("limits", on).apply();
        fails = 0;
        tried = 0;
        limits.reset();
        if (!on) {
            limits.load("", null);
            state = WAITING;
            a.bg.execute(() -> { File[] l = new File(a.getFilesDir(), "speed").listFiles(); if (l != null) for (File f : l) //noinspection ResultOfMethodCallIgnored
                f.delete(); });
        }
        a.showLimit();
    }

    void fix(Location l) {
        if (!on() || !l.hasAccuracy() || l.getAccuracy() > 50) return;
        String block = Limits.block(l.getLatitude(), l.getLongitude());
        if (!block.equals(want)) { want = block; fails = 0; tried = 0; state = WAITING; }
        if (!limits.has(block) || state != READY) { fetch(block); if (!limits.has(block)) { limits.reset(); a.showLimit(); return; } }
        boolean moving = l.hasBearing() && l.hasSpeed() && l.getSpeed() > 2;
        if (limits.fix(l.getLatitude(), l.getLongitude(), moving ? l.getBearing() : Double.NaN, l.getAccuracy())) a.showLimit();
    }

    private void fetch(final String block) {
        long now = SystemClock.elapsedRealtime();
        if (busy || state == NONE && limits.has(block) && now - tried < 6 * 3600_000L) return;
        if (tried != 0 && now - tried < Math.min(30, 1L << Math.min(5, fails)) * 60_000) return;      // 1, 2, 4 ... 30 minutes after a failure
        busy = true;
        tried = now;
        final boolean net = a.cm != null && a.cm.getActiveNetwork() != null;
        final File f = file(block);
        a.bg.execute(() -> {
            byte[] got = null;
            int end;
            try {
                if (f.exists()) got = Files.readAllBytes(f.toPath());
                boolean stale = got != null && Math.abs(System.currentTimeMillis() - f.lastModified()) > RENEW;
                if (got != null && !stale) end = READY;
                else if (!net) end = got != null ? READY : NO_NET;
                else {
                    try {
                        if (index == null) index = readIndex(new String(get("index.txt", 1 << 20), "UTF-8"));
                        Integer size = index.get(block);
                        if (size == null) end = got != null ? READY : NONE;
                        else if (got != null && got.length == size) { //noinspection ResultOfMethodCallIgnored
                            f.setLastModified(System.currentTimeMillis()); end = READY; }
                        else {
                            a.ui.post(() -> { state = LOADING; a.pages.limitsChanged(); });
                            byte[] b = get(block + ".lim", 40 << 20);
                            if (b.length != size) throw new java.io.IOException("incomplete");
                            save(f, b);
                            got = b;
                            end = READY;
                        }
                    } catch (Exception e) {
                        if (got == null) throw e;                  // an old block is better than none
                        end = READY;
                    }
                }
            } catch (Exception e) {
                Diag.log("limits", "not fetched (" + e.getClass().getSimpleName() + ")");
                end = NO_NET;
            }
            final byte[] b = got;
            final int s = end;
            a.ui.post(() -> {
                busy = false;
                if (!on()) return;
                if (s == NO_NET) fails++; else fails = 0;
                state = s;
                if (s == READY && !limits.load(block, b)) { state = NO_NET; fails++; //noinspection ResultOfMethodCallIgnored
                    f.delete(); }
                if (s == NONE) limits.load(block, null);
                Diag.log("limits", "block " + block + (s == READY ? ", " + b.length / 1024 + " KB" : s == NONE ? ": no data" : ": not here yet"));
                a.pages.limitsChanged();
            });
        });
    }

    private static void save(File f, byte[] b) throws java.io.IOException {
        File dir = f.getParentFile(), part = new File(f.getPath() + ".part");
        if (!dir.isDirectory() && !dir.mkdirs()) throw new java.io.IOException("no folder");
        try (FileOutputStream o = new FileOutputStream(part)) { o.write(b); o.getFD().sync(); }
        if (!part.renameTo(f)) throw new java.io.IOException("can't save");
    }

    static Map<String, Integer> readIndex(String s) {
        Map<String, Integer> m = new HashMap<>();
        for (String l : s.split("\n")) {
            String[] w = l.trim().split(" ");
            if (w.length == 2 && w[0].matches("-?\\d+_-?\\d+") && w[1].matches("\\d{1,8}")) m.put(w[0], Integer.parseInt(w[1]));
        }
        return m;
    }

    private static byte[] get(String name, int most) throws java.io.IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(BASE + name).openConnection();
        c.setConnectTimeout(15000);
        c.setReadTimeout(30000);
        c.setRequestProperty("User-Agent", "CarDash");
        try {
            if (c.getResponseCode() != 200) throw new java.io.IOException("HTTP " + c.getResponseCode());
            try (InputStream in = c.getInputStream()) {
                java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream(1 << 16);
                byte[] buf = new byte[32768];
                for (int n; (n = in.read(buf)) > 0; ) { o.write(buf, 0, n); if (o.size() > most) throw new java.io.IOException("too big"); }
                return o.toByteArray();
            }
        } finally {
            c.disconnect();
        }
    }
}
