package xyz.ox1de.cardash;

import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** Saving everything to a file the owner picks (a USB stick, the unit's storage), and putting it back. */
final class Backups {

    private final MainActivity a;

    Backups(MainActivity m) { a = m; }

    /** What was there before the last restore, so it can be undone. */
    private File before() { return new File(a.getFilesDir(), "before-restore" + Backup.END); }

    void show() {
        List<String> names = new ArrayList<>();
        List<Runnable> acts = new ArrayList<>();
        names.add("Save a backup");
        acts.add(this::ask);
        names.add("Restore from a backup");
        acts.add(() -> a.pickFile("*/*", MainActivity.REQ_LOAD));
        if (before().exists()) {
            names.add("Undo the last restore");
            acts.add(() -> load(Uri.fromFile(before())));
        }
        new AlertDialog.Builder(a, a.dlg()).setTitle("Backup and restore")
                .setItems(names.toArray(new String[0]), (d, w) -> acts.get(w).run())
                .setNegativeButton("Close", null).show();
    }

    private void ask() {
        new AlertDialog.Builder(a, a.dlg()).setTitle("Save a backup")
                .setMessage("The file holds your settings, dashboards, routines, wheel buttons, badge, wallpaper, trips, fuel and services.\n\n"
                        + "It leaves out the dash cam password, saved routes and where you parked. It does hold your name and number plate, so keep it to yourself.")
                .setPositiveButton("Choose where", (d, w) -> {
                    String name = "CarDash " + new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date()) + Backup.END;
                    try {
                        a.startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                                .setType("application/octet-stream").putExtra(Intent.EXTRA_TITLE, name), MainActivity.REQ_SAVE);
                    } catch (Exception e) { noPicker(name); }
                })
                .setNegativeButton("Cancel", null).show();
    }

    /** Some units have no file picker: the folder CarDash may write to is all there is. */
    private void noPicker(String name) {
        if (!Diag.topLevelAllowed(a)) { a.toast("This unit has no file picker. Allow file access under Diagnostic logs, then try again"); return; }
        save(Uri.fromFile(new File(Diag.pickDir(a), name)));
    }

    void save(final Uri to) {
        TripService.log(a).disk.execute(() -> {                        // after any trip still being written
            String err = null;
            try {
                Backup b = gather();
                try (OutputStream o = a.getContentResolver().openOutputStream(to)) { b.write(o); }
                try (InputStream i = a.getContentResolver().openInputStream(to)) {          // a pulled stick shows here
                    if (!Backup.read(i, b.version).values.equals(b.values)) err = "it didn't read back right";
                }
            } catch (Exception | OutOfMemoryError e) { err = "the file couldn't be written"; }
            final String wrong = err;
            Diag.log("backup", wrong == null ? "saved" : "not saved: " + wrong);
            a.ui.post(() -> a.toast(wrong == null ? "Backup saved and checked" : "No backup: " + wrong));
        });
    }

    private Backup gather() throws IOException {
        Backup b = new Backup();
        b.version = (int) a.updater.installedCode();
        b.made = System.currentTimeMillis();
        b.take(a.sp.getAll());
        for (String f : Backup.FILES) {
            File x = new File(a.getFilesDir(), f);
            if (!x.exists() || x.length() > 8 << 20) continue;
            byte[] c = new byte[(int) x.length()];
            try (java.io.DataInputStream i = new java.io.DataInputStream(new FileInputStream(x))) { i.readFully(c); }
            b.files.put(f, f.endsWith("state.txt") ? Backup.odometer(new String(c, StandardCharsets.UTF_8)).getBytes(StandardCharsets.UTF_8) : c);
        }
        return b;
    }

    void load(final Uri from) {
        a.bg.execute(() -> {
            Backup b = null;
            String err = null;
            try (InputStream i = a.getContentResolver().openInputStream(from)) { b = Backup.read(i, (int) a.updater.installedCode()); }
            catch (IOException e) { err = e.getMessage() != null && e.getMessage().startsWith("This ") ? e.getMessage() : "The file couldn't be read"; }
            catch (Exception | OutOfMemoryError e) { err = "The file couldn't be read"; }
            final Backup got = b;
            final String wrong = err;
            a.ui.post(() -> { if (wrong != null) a.toast(wrong); else sure(got); });
        });
    }

    private void sure(final Backup b) {
        if (a.isFinishing() || a.isDestroyed()) return;
        new AlertDialog.Builder(a, a.dlg()).setTitle("Restore this backup?")
                .setMessage("Saved " + new SimpleDateFormat("d MMMM yyyy, h:mm a", Locale.getDefault()).format(new Date(b.made)) + ", with " + b.values.size() + " settings"
                        + (b.files.containsKey("trips/trips.csv") ? " and your trips" : "") + ".\n\n"
                        + "It replaces what is on this unit now, and CarDash starts again. You can undo it afterwards.")
                .setPositiveButton("Restore", (d, w) -> restore(b))
                .setNegativeButton("Cancel", null).show();
    }

    private void restore(final Backup b) {
        TripService.log(a).disk.execute(() -> {
            try {
                File now = new File(before().getPath() + ".new");
                try (OutputStream o = new FileOutputStream(now)) { gather().write(o); }
                put(b);
                if (!now.renameTo(before())) Diag.log("backup", "nothing kept to undo with");
            } catch (Exception | OutOfMemoryError e) {
                Diag.log("backup", "restore failed: " + e);
                a.ui.post(() -> a.toast("Nothing was changed: the unit has no room to work"));
                return;
            }
            Diag.log("backup", "restored " + b.values.size() + " settings, " + b.files.size() + " files");
            a.ui.post(this::startAgain);
        });
    }

    /** The files first, each beside the old one and then swapped in; the settings last, all at once. */
    void put(Backup b) throws IOException {
        for (Map.Entry<String, byte[]> f : b.files.entrySet()) {
            File to = new File(a.getFilesDir(), f.getKey()), tmp = new File(to.getPath() + ".in");
            //noinspection ResultOfMethodCallIgnored
            to.getParentFile().mkdirs();
            try (FileOutputStream o = new FileOutputStream(tmp)) { o.write(f.getValue()); o.getFD().sync(); }
        }
        for (String f : Backup.FILES) {
            File to = new File(a.getFilesDir(), f), tmp = new File(to.getPath() + ".in");
            if (!b.files.containsKey(f)) { if (!f.startsWith("trips/")) to.delete(); }          // a backup without trips keeps yours
            else if (!tmp.renameTo(to)) throw new IOException("rename");
        }
        SharedPreferences.Editor e = a.sp.edit();
        for (String k : Backup.kinds().keySet()) e.remove(k);
        for (Map.Entry<String, Object> v : b.values.entrySet()) {
            Object x = v.getValue();
            if (x instanceof Integer) e.putInt(v.getKey(), (Integer) x);
            else if (x instanceof Long) e.putLong(v.getKey(), (Long) x);
            else if (x instanceof Float) e.putFloat(v.getKey(), (Float) x);
            else if (x instanceof Boolean) e.putBoolean(v.getKey(), (Boolean) x);
            else if (x instanceof Set) { Set<String> s = new HashSet<>(); for (Object o : (Set<?>) x) s.add(o.toString()); e.putStringSet(v.getKey(), s); }
            else e.putString(v.getKey(), x.toString());
        }
        if (!e.commit()) throw new IOException("settings");
    }

    /** Everything reads its settings when the app starts, so a clean start is the sure way to use the new ones. */
    void startAgain() {
        a.startActivity(new Intent(a, AgainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK)
                .putExtra("pid", android.os.Process.myPid()));
    }

    /** No file picker: the backups in the usual places, newest first. */
    void found() {
        a.bg.execute(() -> {
            final List<File> l = new ArrayList<>();
            List<File> in = new ArrayList<>();
            in.add(Diag.pickDir(a));
            File[] sticks = new File("/storage").listFiles();
            if (sticks != null) in.addAll(Arrays.asList(sticks));
            for (File d : in) { File[] f = d.listFiles((x, n) -> n.endsWith(Backup.END)); if (f != null) l.addAll(Arrays.asList(f)); }
            l.sort((x, y) -> Long.compare(y.lastModified(), x.lastModified()));
            a.ui.post(() -> {
                if (l.isEmpty()) { a.toast("No backup found on this unit or a USB stick"); return; }
                String[] n = new String[l.size()];
                for (int i = 0; i < n.length; i++) n[i] = l.get(i).getName();
                new AlertDialog.Builder(a, a.dlg()).setTitle("Which backup?").setItems(n, (d, w) -> load(Uri.fromFile(l.get(w)))).setNegativeButton("Cancel", null).show();
            });
        });
    }
}
