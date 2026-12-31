package xyz.ox1de.cardash;

import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothSocket;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.hardware.usb.UsbDevice;
import android.os.Build;
import android.os.Handler;
import android.os.SystemClock;
import android.system.Os;
import android.system.OsConstants;
import android.system.StructPollfd;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileDescriptor;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;

/**
 * Where the car's own readings come from: the CAN box wired to the head unit (its serial line) or an
 * OBD-II plug paired over Bluetooth. Finds either by itself, works out which kind it is, and keeps
 * {@link #values} up to date while the dashboard is on screen. Nothing runs otherwise.
 *
 * The box is only ever listened to: its port is opened read-only. The OBD-II plug is asked for
 * standard readings (what any scan tool reads) and for a listen at the door messages; no command that
 * changes anything in a car exists in here.
 */
@SuppressWarnings("MissingPermission")
final class CarLink {

    interface Listener {
        /** A reading or the state changed (UI thread, at most ~10 times a second). */
        void onCar();
        /** The car's own speed in km/h, and when it was true (UI thread). Only while the sport look is open. */
        default void onSpeed(float kmh, long at) { }
    }

    static final int OFF = 0, BOX = 1, OBD = 2;

    final Context ctx;
    final SharedPreferences sp;
    final Handler ui;
    final Listener listener;
    final CarCodec.Values values = new CarCodec.Values();

    /** One line for the car data page. */
    volatile String state = "Off";
    volatile boolean live;              // readings are arriving
    volatile boolean finding;
    volatile String make, vinTail;      // OBD: what the car says it is
    volatile CarCodec.Profile profile;  // the box's (or the car's door messages)
    volatile CarCodec.Teacher teacher;
    volatile Health.Report report;      // OBD: the car's own fault codes, null until it has answered
    volatile long reportAt;             // when (elapsedRealtime)
    volatile boolean checkNow;          // the owner asked for a fresh look
    volatile boolean rawOn;             // the raw data page is open
    volatile boolean fast;              // the sport look is open: engine and speed are asked for all the time
    final Sport sport = new Sport();    // UI thread
    final ArrayDeque<String> raw = new ArrayDeque<>();

    private volatile Worker worker;

    CarLink(Context c, SharedPreferences p, Handler h, Listener l) {
        ctx = c.getApplicationContext();
        sp = p;
        ui = h;
        listener = l;
    }

    int source() { return sp.getInt("carSrc", OFF); }

    // ------------------------------------------------------------------ life cycle (UI thread)

    private static CarLink active;           // the one that has the plug: there is only one car

    void start() {
        if (active != this) {
            if (active != null) active.stop();
            active = this;
        }
        Worker w = worker;
        if (w != null) {                     // the plug stayed connected while another app was in front
            resting = false;
            w.wake();
            changed();
            return;
        }
        resting = false;
        if (source() == OFF) return;
        run(source() == BOX ? new BoxWorker() : new ObdWorker());
    }

    /** Another app is in front. The plug stays connected, asked far less often: connecting again takes many seconds. */
    void rest() {
        if (source() == OBD && !finding && worker != null) resting = true;
        else stop();
    }

    volatile boolean resting;

    void stop() {
        Worker w = worker;
        worker = null;
        finding = false;
        live = false;
        report = null;
        checkNow = false;
        if (w != null) w.quit();
        values.clear();
    }

    void turnOff() {
        stop();
        sp.edit().putInt("carSrc", OFF).apply();
        say("Off");
    }

    /** Look for a box first, then a plug. The first one that makes sense is kept and started. */
    void find() {
        stop();
        finding = true;
        run(new FindWorker());
    }

    void usePlug(String address) {
        Worker w = worker;                   // the same plug, and it's connected: hanging up would only cost time
        if (source() == OBD && address.equals(sp.getString("obdAddr", "")) && w instanceof ObdWorker && ((ObdWorker) w).talking) { changed(); return; }
        stop();
        sp.edit().putInt("carSrc", OBD).putString("obdAddr", address).remove("obdMake").apply();
        UsbLine.remember(ctx, address.startsWith("usb:") || sp.getBoolean("tyres", false));
        start();
    }

    /** Engine and speed as often as the plug can, for the sport look; or back to every now and then. */
    void quick(boolean on) {
        if (fast == on) return;
        fast = on;
        Worker w = worker;
        if (w != null) w.wake();
    }

    /** Another make was chosen: the doors are looked up again, on the same connection. */
    void makeChanged() {
        Worker w = worker;
        if (w instanceof ObdWorker && ((ObdWorker) w).talking) { ((ObdWorker) w).makeNow = true; w.wake(); return; }
        stop();
        start();
    }

    void useProfile(CarCodec.Profile p) {
        sp.edit().putString("carProfile", p.key).putInt("carFrame", p.frame).apply();
        if (source() == BOX) { stop(); start(); }
    }

    private void run(Worker w) {
        worker = w;
        Thread t = new Thread(w, "cardash-car");
        t.setDaemon(true);
        w.thread = t;
        t.start();
    }

    // ------------------------------------------------------------------ telling the screen

    private volatile boolean posted;
    private final Runnable tell = new Runnable() {
        @Override public void run() { posted = false; if (!resting) listener.onCar(); }
    };

    void changed() {
        if (posted) return;
        posted = true;
        ui.postDelayed(tell, 100);
    }

    private volatile boolean rawPosted;
    private final Runnable tellRaw = () -> { rawPosted = false; changed(); };

    /** A raw line is only for the page that lists them: a talkative box sends dozens a second. */
    private void rawChanged() {
        if (!rawOn || rawPosted) return;
        rawPosted = true;
        ui.postDelayed(tellRaw, 300);
    }

    void say(String s) {
        if (!s.equals(state)) Diag.log("car", s);
        state = s;
        changed();
    }

    void addRaw(String s) {
        synchronized (raw) {
            raw.addLast(s);
            while (raw.size() > 60) raw.removeFirst();
        }
        rawChanged();
    }

    static String hex(int id, byte[] d, int n) {
        StringBuilder b = new StringBuilder(8 + n * 3).append(String.format(Locale.US, "%02X  ", id));
        for (int i = 0; i < n; i++) {
            b.append(Character.forDigit((d[i] >> 4) & 15, 16)).append(Character.forDigit(d[i] & 15, 16)).append(' ');
        }
        return b.toString().toUpperCase(Locale.US);
    }

    // ------------------------------------------------------------------ profiles

    static File folder() { return new File(android.os.Environment.getExternalStorageDirectory(), "cardash"); }

    /** Profiles the owner put in Internal storage/cardash as something.box.txt. */
    static List<File> files() {
        List<File> r = new ArrayList<>();
        File[] f = folder().listFiles();
        if (f != null) for (File x : f) if (x.getName().toLowerCase(Locale.US).endsWith(".box.txt") && x.length() < 64_000) r.add(x);
        return r;
    }

    static CarCodec.Profile fromFile(File f) throws Exception {
        StringBuilder b = new StringBuilder();
        try (BufferedReader r = new BufferedReader(new InputStreamReader(new java.io.FileInputStream(f), "UTF-8"))) {
            String l;
            while ((l = r.readLine()) != null) b.append(l).append('\n');
        }
        return CarCodec.parse("file", b.toString());
    }

    /** Keep a profile from a file or from teaching: its text goes into the settings. */
    void keep(CarCodec.Profile p) {
        p.key = "own";
        sp.edit().putString("carOwn", p.text()).apply();
        useProfile(p);
    }

    CarCodec.Profile savedProfile() {
        String k = sp.getString("carProfile", "");
        try {
            if (k.equals("own")) return CarCodec.parse("own", sp.getString("carOwn", ""));
        } catch (IllegalArgumentException e) {
            Diag.log("car", "own profile: " + e.getMessage());
        }
        CarCodec.Profile p = CarCodec.builtIn(k);
        if (p != null) return p;
        p = new CarCodec.Profile();       // heard, but its layout isn't known yet: raw data and teaching work
        p.key = "";
        p.name = "Unknown box";
        p.frame = Math.max(0, Math.min(2, sp.getInt("carFrame", 0)));
        p.baud = sp.getInt("carBaud", 38400);
        return p;
    }

    // ------------------------------------------------------------------ workers

    abstract class Worker implements Runnable {
        volatile boolean quit;
        Thread thread;

        void quit() {
            quit = true;
            Thread t = thread;
            if (t != null) t.interrupt();
        }

        private final Object bed = new Object();
        private boolean woken;

        boolean nap(long ms) {
            long end = SystemClock.uptimeMillis() + ms;
            synchronized (bed) {
                try { for (long left; !quit && !woken && (left = end - SystemClock.uptimeMillis()) > 0; ) bed.wait(left); }
                catch (InterruptedException e) { return false; }
                woken = false;
            }
            return !quit;
        }

        /** Ends a nap early. */
        void wake() { synchronized (bed) { woken = true; bed.notifyAll(); } }

        void tell(String s) { if (!quit) say(s); }

        void setLive(boolean l) {
            if (quit || live == l) return;
            live = l;
            changed();
        }

        @Override public void run() {
            android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND);
            try {
                work();
            } catch (Throwable t) {
                if (!quit) { Diag.log("car", "stopped: " + t); tell("Stopped: " + t.getClass().getSimpleName()); }
            }
        }

        abstract void work() throws Exception;
    }

    // ------------------------------------------------------------------ the box's serial line

    static final String[] PORTS = {"ttyS0", "ttyS1", "ttyS2", "ttyS3", "ttyS4", "ttyMT0", "ttyMT1", "ttyMT2", "ttyMT3",
            "ttyHS0", "ttyHS1", "ttyHSL0", "ttyHSL1", "ttyUSB0", "ttyACM0"};

    /** A serial port, opened for reading only. */
    static final class Port {
        final String path;
        FileDescriptor fd;
        Process su;
        InputStream suIn;
        String before;            // the line's settings before CarDash changed its speed, to put back

        Port(String p) { path = p; }

        boolean open(boolean root) {
            try {
                fd = Os.open(path, OsConstants.O_RDONLY | OsConstants.O_NOCTTY | OsConstants.O_NONBLOCK, 0);
                return true;
            } catch (Exception e) {
                fd = null;
            }
            if (!root) return false;
            try {
                su = new ProcessBuilder("su", "-c", "exec cat " + path).start();
                suIn = su.getInputStream();
                return true;
            } catch (Exception e) {
                return false;
            }
        }

        /** @return bytes read, 0 if nothing came within the time, -1 when the port is gone */
        int read(byte[] b, int ms) throws Exception {
            if (fd != null) {
                StructPollfd p = new StructPollfd();
                p.fd = fd;
                p.events = (short) OsConstants.POLLIN;
                if (Os.poll(new StructPollfd[]{p}, ms) <= 0) return 0;
                if ((p.revents & OsConstants.POLLIN) == 0) return -1;
                try {
                    int n = Os.read(fd, b, 0, b.length);
                    return n;
                } catch (android.system.ErrnoException e) {
                    return e.errno == OsConstants.EAGAIN ? 0 : -1;
                }
            }
            long end = SystemClock.uptimeMillis() + ms;
            while (suIn.available() == 0) {
                if (SystemClock.uptimeMillis() >= end) {
                    try { su.exitValue(); return -1; } catch (IllegalThreadStateException e) { return 0; }
                }
                Thread.sleep(20);
            }
            return suIn.read(b);
        }

        /** @return false if this unit has no way to change the line's speed */
        boolean speed(int baud, boolean root) {
            if (before == null) {
                String g = stty("-g", root);
                if (g == null || !g.trim().matches("[0-9a-fA-F:]+")) return false;
                before = g.trim();
            }
            return stty(baud + " raw -echo", root) != null;
        }

        void close() {
            if (before != null) stty(before, su != null);
            if (fd != null) try { Os.close(fd); } catch (Exception ignored) { }
            if (su != null) su.destroy();
            fd = null;
            su = null;
        }

        private String stty(String args, boolean root) {
            for (String tool : new String[]{"/system/bin/stty", "/system/bin/toybox stty", "/system/xbin/busybox stty"}) {
                if (!new File(tool.split(" ")[0]).exists()) continue;
                String cmd = tool + " -F " + path + " " + args;
                try {
                    Process p = root ? new ProcessBuilder("su", "-c", cmd).start() : new ProcessBuilder(cmd.split(" ")).start();
                    if (!p.waitFor(3, java.util.concurrent.TimeUnit.SECONDS)) { p.destroy(); continue; }
                    if (p.exitValue() != 0) continue;
                    String l = new BufferedReader(new InputStreamReader(p.getInputStream())).readLine();
                    return l == null ? "" : l;
                } catch (Exception ignored) { }
            }
            return null;
        }
    }

    boolean root() { return sp.getBoolean("boostRoot", false); }

    class BoxWorker extends Worker {
        @Override void work() throws Exception {
            final CarCodec.Profile p = savedProfile();
            profile = p;
            String path = sp.getString("carPort", "");
            if (!path.matches("/dev/tty[A-Za-z]+[0-9]+")) { tell("No box set up yet"); return; }
            CarCodec.Framer f = new CarCodec.Framer(p.frame, (id, d, n) -> {
                p.apply(id, d, n, values, SystemClock.elapsedRealtime());
                CarCodec.Teacher t = teacher;
                if (t != null) t.hear(id, d, n);
                if (rawOn) addRaw(hex(id, d, n));
                heardAt = SystemClock.elapsedRealtime();
                fresh = true;
            });
            byte[] b = new byte[512];
            int fails = 0;
            while (!quit) {
                Port port = new Port(path);
                if (!port.open(root())) { tell("This unit doesn't let CarDash read the box"); return; }
                try {
                    if (sp.getBoolean("carSetSpeed", false)) port.speed(sp.getInt("carBaud", 38400), root());
                    tell("Listening for the box");
                    while (!quit) {
                        int n = port.read(b, 1000);
                        if (n < 0) break;
                        if (n > 0) f.feed(b, n);
                        if (fresh) {
                            fresh = false;
                            fails = 0;
                            if (!live) { tell(p.name); setLive(true); }
                            changed();
                        }
                        // a box speaks only when something changes, so its last word stands for a good while
                        if (values.expire(SystemClock.elapsedRealtime(), 30 * 60_000L)) changed();
                    }
                } finally {
                    port.close();
                }
                setLive(false);
                if (++fails > 5) { tell("The box's port keeps closing"); return; }
                if (!nap(3000L * fails)) return;
            }
        }

        volatile long heardAt;
        volatile boolean fresh;
    }

    // ------------------------------------------------------------------ the search

    class FindWorker extends Worker {
        private volatile Elm elm;

        @Override void quit() {
            super.quit();
            Elm e = elm;
            if (e != null) e.close();
        }

        /** @return true once a plug has answered */
        private boolean tryPlugs() throws Exception {
            for (UsbDevice d : UsbLine.all(ctx, null)) {
                if (quit) return false;
                tell("Trying the USB cable");
                if (!allowed(d, this)) continue;
                Elm e = elm = new Elm(ctx, d);
                boolean ok;
                try { ok = !quit && e.connect() && e.hello(); } finally { e.close(); }
                if (!ok || quit) continue;
                sp.edit().putInt("carSrc", OBD).putString("obdAddr", UsbLine.id(d)).remove("obdMake").apply();
                UsbLine.remember(ctx, true);
                done("Found a plug on a USB cable");
                return true;
            }
            for (BluetoothDevice d : plugs(true)) {
                if (quit) return false;
                tell("Trying the plug \"" + d.getName() + "\"");
                Elm e = elm = new Elm(d);
                boolean ok;
                try { ok = !quit && e.connect() && e.hello(); } finally { e.close(); }
                if (!ok || quit) continue;
                sp.edit().putInt("carSrc", OBD).putString("obdAddr", d.getAddress()).remove("obdMake").apply();
                done("Found a plug");
                return true;
            }
            return false;
        }

        @Override void work() throws Exception {
            boolean bytes = false, opened = false;
            // a paired plug is quick to try; the serial lines take a while each
            PLUG.lockInterruptibly();
            try { if (tryPlugs()) return; } finally { PLUG.unlock(); }
            for (String name : PORTS) {
                if (quit) return;
                String path = "/dev/" + name;
                if (!new File(path).exists()) continue;
                Port port = new Port(path);
                if (!port.open(root())) continue;
                opened = true;
                try {
                    int got = listen(port, name, 0, 2600);
                    if (got == FOUND) return;
                    if (got == SILENT) continue;                   // nothing on this line at any speed
                    bytes = true;
                    for (int baud : new int[]{38400, 19200, 9600, 115200, 57600}) {
                        if (quit) return;
                        if (!port.speed(baud, root())) break;
                        if (listen(port, name, baud, 1800) == FOUND) return;
                    }
                } finally {
                    port.close();
                }
            }
            if (quit) return;
            finding = false;
            if (bytes) tell("Something is talking on this unit's serial line, but not in a way CarDash knows");
            else if (opened) tell("No box or plug found. The box may stay silent until a door opens, so try again and open one");
            else tell("No plug is paired or plugged in, and this unit doesn't let CarDash read its serial lines");
        }

        static final int SILENT = 0, NOISE = 1, FOUND = 2;

        int listen(Port port, String name, int baud, int ms) throws Exception {
            tell("Listening on " + name + (baud > 0 ? " at " + baud : ""));
            final CarCodec.Heard[] h = {new CarCodec.Heard(), new CarCodec.Heard(), new CarCodec.Heard()};
            CarCodec.Framer[] f = new CarCodec.Framer[3];
            for (int i = 0; i < 3; i++) {
                final CarCodec.Heard x = h[i];
                f[i] = new CarCodec.Framer(i, x::add);
            }
            byte[] b = new byte[512];
            int total = 0;
            long end = SystemClock.uptimeMillis() + ms;
            while (!quit && SystemClock.uptimeMillis() < end) {
                int n = port.read(b, 200);
                if (n < 0) break;
                if (n == 0) continue;
                total += n;
                for (CarCodec.Framer x : f) x.feed(b, n);
            }
            int best = 0;
            for (int i = 1; i < 3; i++) if (h[i].frames > h[best].frames) best = i;
            // checksums are one byte, so one good frame can be luck; two in a couple of seconds isn't
            if (h[best].frames >= 2 && !quit) {
                CarCodec.Profile p = CarCodec.match(best, h[best]);
                sp.edit().putInt("carSrc", BOX).putString("carPort", port.path).putInt("carFrame", best)
                        .putInt("carBaud", baud > 0 ? baud : best == CarCodec.F_FD ? 19200 : 38400).putBoolean("carSetSpeed", baud > 0)
                        .putString("carProfile", p == null ? "" : p.key).apply();
                done("Found a box on " + name);
                return FOUND;
            }
            return total == 0 ? SILENT : NOISE;
        }

        void done(String s) {
            tell(s);
            final Worker me = this;
            ui.post(() -> {
                if (worker != me) return;
                worker = null;
                finding = false;
                start();
            });
        }
    }

    // ------------------------------------------------------------------ the OBD-II plug

    /** A plug takes one connection. Whoever comes next waits until the one before has really let go. */
    static final java.util.concurrent.locks.ReentrantLock PLUG = new java.util.concurrent.locks.ReentrantLock();

    static final UUID SPP = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB");

    boolean mayUseBluetooth() {
        return Build.VERSION.SDK_INT < 31
                || ctx.checkSelfPermission(android.Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED;
    }

    /** Paired Bluetooth devices; with likely, only those named like an OBD-II plug. */
    List<BluetoothDevice> plugs(boolean likely) {
        List<BluetoothDevice> r = new ArrayList<>();
        try {
            BluetoothAdapter a = BluetoothAdapter.getDefaultAdapter();
            if (a == null || !mayUseBluetooth()) return r;
            for (BluetoothDevice d : a.getBondedDevices()) {
                String n = d.getName();
                if (!likely || (n != null && n.toLowerCase(Locale.US).matches(".*(obd|elm|v-?link|vgate|icar|konnwei|viecar|scan).*"))) r.add(d);
            }
        } catch (Exception e) {
            Diag.log("car", "bluetooth: " + e);
        }
        return r;
    }

    private final java.util.Set<String> asked = java.util.Collections.synchronizedSet(new java.util.HashSet<>());

    /** Android asks the owner once for each time a cable is plugged in. Waits a while for the answer. */
    boolean allowed(UsbDevice d, Worker w) {
        android.hardware.usb.UsbManager m = UsbLine.manager(ctx);
        if (m.hasPermission(d)) return true;
        if (asked.add(d.getDeviceName())) UsbLine.ask(ctx, d);
        w.tell("Android asks if CarDash may use the USB cable. Tick \"always\"");
        for (int i = 0; i < 30 && !m.hasPermission(d); i++) if (!w.nap(1000)) return false;
        return m.hasPermission(d);
    }

    /** An ELM327-style adapter: one text command, one text answer ending in ">". */
    static final class Elm {
        final BluetoothDevice dev;
        private final Context ctx;
        private final UsbDevice cable;
        UsbLine line;
        BluetoothSocket sock;
        InputStream in;
        OutputStream out;

        Elm(BluetoothDevice d) { dev = d; ctx = null; cable = null; }

        Elm(Context c, UsbDevice d) { dev = null; ctx = c; cable = d; }

        private static int way;                    // how the last connection was made: tried first next time
        int misses;                                // questions in a row without any end to the answer

        private volatile boolean closed;           // for good: a connection still being made must not come up afterwards

        boolean connect() {
            if (cable != null) return plugIn();
            try { BluetoothAdapter.getDefaultAdapter().cancelDiscovery(); } catch (Exception ignored) { }   // a search for devices starves a connection
            int first = way;
            for (int n = 0; n < 3 && !closed; n++) {
                int i = (first + n) % 3;
                try {
                    sock = i == 0 ? dev.createRfcommSocketToServiceRecord(SPP) : i == 1 ? dev.createInsecureRfcommSocketToServiceRecord(SPP)
                            : (BluetoothSocket) dev.getClass().getMethod("createRfcommSocket", int.class).invoke(dev, 1);   // plugs that don't list their service
                    if (closed) break;
                    sock.connect();
                    if (closed) break;
                    in = sock.getInputStream();
                    out = sock.getOutputStream();
                    way = i;
                    return true;
                } catch (Exception e) {
                    if (!closed) Diag.log("car", "plug, way " + i + ": " + e.getMessage());
                    drop();
                }
            }
            drop();
            return false;
        }

        private boolean plugIn() {
            try {
                UsbLine.taken = cable.getDeviceName();
                if (cable.getDeviceName().equals(TyreFeed.using)) Thread.sleep(1800);        // the tyre receiver's listener lets go first
                UsbLine l = line = new UsbLine(ctx, cable);
                l.open();
                if (closed) { drop(); return false; }
                in = l.in;
                out = l.out;
                if (findSpeed()) return true;
                Diag.log("car", "usb cable: no plug answers at any speed");
            } catch (Exception e) {
                if (!closed) Diag.log("car", "usb cable: " + e.getMessage());
            }
            drop();
            return false;
        }

        private static int speed;                  // what the last one answered at

        boolean findSpeed() throws Exception {
            for (int i = speed > 0 ? -1 : 0; i < UsbLine.SPEEDS.length && !closed; i++) {
                int b = i < 0 ? speed : UsbLine.SPEEDS[i];
                line.speed(b);
                for (int n = 0; n < 2; n++) {
                    out.write('\r');                           // ends whatever it made of the last try
                    until(250);
                    while (in.available() > 0) in.read();
                    out.write("ATI\r".getBytes("US-ASCII"));
                    String r = until(700).toUpperCase(Locale.US);
                    if (r.contains("ELM") || r.contains("OBD") || r.contains("STN")) { speed = b; Diag.log("car", "usb cable: " + UsbLine.CHIPS[line.kind] + " at " + b); return true; }
                }
            }
            return false;
        }

        void close() { closed = true; drop(); }

        private void drop() {
            UsbLine l = line;
            line = null;
            if (l != null) l.close();
            if (cable != null && cable.getDeviceName().equals(UsbLine.taken)) UsbLine.taken = null;
            BluetoothSocket s = sock;
            sock = null;
            try { if (s != null) s.close(); } catch (Exception ignored) { }
        }

        /** @return the answer without the prompt; whatever had arrived if the time ran out */
        String ask(String cmd, long ms) throws Exception {
            if (closed) throw new java.io.IOException("hung up");
            while (in.available() > 0) in.read();
            out.write((cmd + "\r").getBytes("US-ASCII"));
            out.flush();
            String r = until(ms);
            if (ended) { misses = 0; return r; }
            // out of time: end that question, or its late answer would be taken for the next one's
            out.write('\r');
            out.flush();
            until(700);
            if (ended) misses = 0;
            else if (++misses >= 3) throw new java.io.IOException("plug silent");
            return r;
        }

        private boolean ended;

        String until(long ms) throws Exception {
            StringBuilder b = new StringBuilder();
            long end = SystemClock.uptimeMillis() + ms;
            ended = false;
            while (SystemClock.uptimeMillis() < end && b.length() < 20_000) {
                if (closed) throw new java.io.IOException("hung up");
                if (in.available() == 0) { Thread.sleep(10); continue; }
                int c = in.read();
                if (c < 0) throw new java.io.IOException("plug gone");
                if (c == '>') { ended = true; break; }
                b.append((char) c);
            }
            return b.toString();
        }

        /** Listens to the car's own messages for a moment. id 0 = all of them. Sends nothing to the car. */
        String listen(int id, long ms) throws Exception {
            ask("ATCAF0", 500);
            ask("ATH1", 500);
            if (id > 0) ask(String.format(Locale.US, "ATCRA%03X", id), 500);
            else ask("ATAR", 500);
            out.write("ATMA\r".getBytes("US-ASCII"));
            out.flush();
            String r = until(ms);
            out.write('\r');                       // any key ends the listening
            out.flush();
            r += until(700);
            ask("ATAR", 500);
            ask("ATH0", 500);
            ask("ATCAF1", 500);
            return r;
        }

        /** Is this really such an adapter? */
        boolean hello() {
            try {
                String r = ask("ATZ", 2500) + ask("ATI", 1000);
                return r.toUpperCase(Locale.US).contains("ELM") || r.toUpperCase(Locale.US).contains("OBD");
            } catch (Exception e) {
                return false;
            }
        }
    }

    class ObdWorker extends Worker {
        volatile Elm elm;
        volatile boolean talking, makeNow;

        @Override void quit() {
            super.quit();
            Elm e = elm;
            if (e != null) e.close();             // unblocks a read or a connect
        }

        @Override void work() throws Exception {
            if (PLUG.isLocked()) tell("Waiting for the last connection to close");
            PLUG.lockInterruptibly();
            try { hold(); } finally { PLUG.unlock(); }
        }

        private void hold() throws Exception {
            int fails = 0;
            while (!quit) {
                BluetoothDevice dev = null;
                String addr = sp.getString("obdAddr", "");
                for (BluetoothDevice d : plugs(false)) if (d.getAddress().equals(addr)) dev = d;
                boolean usb = addr.startsWith("usb:");
                UsbDevice cord = null;
                if (usb) for (UsbDevice d : UsbLine.all(ctx, addr)) { cord = d; if (fails % 2 == 0) break; }     // two alike: take turns
                if (usb && cord == null) tell("The plug's USB cable isn't plugged in");
                else if (usb && !allowed(cord, this)) tell("CarDash may not use the USB cable yet. Unplug it, plug it in again and allow it");
                else if (dev == null && cord == null) {
                    tell(mayUseBluetooth() ? "The plug isn't paired, or Bluetooth is off" : "CarDash needs Bluetooth access for the plug");
                } else {
                    tell("Connecting to the plug");
                    elm = usb ? new Elm(ctx, cord) : new Elm(dev);
                    long t0 = SystemClock.elapsedRealtime();
                    try {
                        if (!quit && elm.connect() && (elm.hello() || elm.hello())) {
                            Diag.log("car", "plug connected in " + (SystemClock.elapsedRealtime() - t0) + " ms");
                            fails = 0;
                            t0 = SystemClock.elapsedRealtime();
                            talking = true;
                            talk();
                        } else tell("The plug isn't answering");
                    } catch (Exception e) {
                        if (!quit) {
                            Diag.log("car", "plug lost after " + (SystemClock.elapsedRealtime() - t0) / 1000 + " s: " + e.getMessage());
                            tell("Lost the plug, connecting again");
                        }
                    } finally {
                        talking = false;
                        elm.close();
                    }
                }
                if (quit) return;                             // the values may be the next one's already
                setLive(false);
                values.clear();
                report = null;
                checkNow = false;
                changed();
                fails++;
                if (usb && cord == null) { if (!nap(resting ? 15_000 : 4000)) return; continue; }     // looking costs nothing
                if (!nap(fails == 1 ? 1500 : Math.min(120_000L, 8_000L * (fails - 1)))) return;     // a dropped line comes back at once; plug out: less and less often
            }
        }

        /** Stays with a connected plug for as long as the line holds, whether the car answers or not. */
        void talk() throws Exception {
            for (String s : new String[]{"ATE0", "ATL0", "ATS0", "ATH0"}) elm.ask(s, 1000);
            while (!quit) {
                String p0 = waitForCar();
                if (p0 == null) return;
                read(p0);
                if (quit) return;
                setLive(false);
                values.clear();
                changed();
            }
        }

        /** Asks until the car answers. The way that worked last time is tried first: looking for it takes up to ten seconds. */
        String waitForCar() throws Exception {
            for (int tries = 0; !quit; tries++) {
                String known = sp.getString("obdProto", "");
                if (tries % 4 == 0 && (!known.matches("[1-9A-C]") || elm.ask("ATSPA" + known, 1000).contains("?"))) elm.ask("ATSP0", 1000);
                String r = elm.ask("0100", 12_000);
                if (CarCodec.supported(r, 0x0C) || r.replace(" ", "").contains("4100")) return r;
                if (tries == 0) Diag.log("car", "plug connected, no answer from the car: " + r.trim().replaceAll("[\r\n]+", " / "));
                tell("Plug connected. Waiting for the car: is the ignition on?");
                elm.ask("ATI", 1000);                         // throws once the plug itself is gone
                if (!nap(resting ? 30_000 : Math.min(20_000, 3000L + 3000L * tries))) return null;
            }
            return null;
        }

        /** Reads until the ignition goes off. */
        void read(String p0) throws Exception {
            long t0 = SystemClock.elapsedRealtime();
            String p2 = elm.ask("0120", 2000), p4 = elm.ask("0140", 2000);
            List<Integer> pids = new ArrayList<>();
            for (int pid : CarCodec.PIDS) if (CarCodec.supported(pid <= 0x20 ? p0 : pid <= 0x40 ? p2 : p4, pid)) pids.add(pid);
            String proto = protocol();
            if (proto.matches("[1-9A-C]") && !proto.equals(sp.getString("obdProto", ""))) sp.edit().putString("obdProto", proto).apply();
            boolean can = "6".equals(proto);                  // 11-bit CAN at 500k: what the door tables are for
            boolean anyCan = proto.length() == 1 && "6789".contains(proto);
            CarCodec.Profile doors = null;
            List<Integer> heard = new ArrayList<>();
            boolean known = false;
            long slowAt = 0, faultsAt = 0;
            boolean speed = CarCodec.supported(p0, 0x0D), throttle = CarCodec.supported(p0, 0x11), load = CarCodec.supported(p0, 0x04);
            int silent = 0;
            while (!quit) {
                long now = SystemClock.elapsedRealtime();
                if (slowAt == 0 || now - slowAt > (resting ? 30_000 : 10_000)) {   // fuel, temperatures, battery: they don't move fast
                    slowAt = now;
                    boolean any = false;
                    for (int i = 0; i < CarCodec.PIDS.length && !quit; i++) {
                        if (!pids.contains(CarCodec.PIDS[i])) continue;
                        String r = elm.ask(String.format(Locale.US, "01%02X", CarCodec.PIDS[i]), 1500);
                        if (rawOn) addRaw(r.trim());
                        any |= put(CarCodec.PID_KEYS[i], CarCodec.obd(CarCodec.PIDS[i], r));
                    }
                    if (!pids.contains(0x42)) put(CarCodec.VOLT, CarCodec.volts(elm.ask("ATRV", 1000)));
                    if (!any && !pids.isEmpty() && ++silent >= 3) { Diag.log("car", "the car stopped answering"); return; }     // ignition off: the plug stays
                    if (any || pids.isEmpty()) {
                        silent = 0;
                        if (!live) {
                            Diag.log("car", "first readings after " + (SystemClock.elapsedRealtime() - t0) + " ms, protocol " + proto + ", values " + pids);
                            tell("Reading the car");
                            setLive(true);
                        }
                    }
                }
                if (live && (!known || makeNow) && !resting) {             // which car it is can wait until its readings show
                    known = true;
                    makeNow = false;
                    heard.clear();
                    String mk = who(can);
                    doors = can && mk != null ? CarCodec.car(mk) : null;
                    if (doors != null) {
                        Set<Integer> ids = new TreeSet<>();
                        for (CarCodec.Signal s : doors.signals) ids.add(s.id);
                        for (int id : ids) if (!quit && overhear(id, doors, 1200)) heard.add(id);
                        Diag.log("car", "door messages for " + mk + ": " + heard.size() + " of " + ids.size() + " heard");
                    }
                    profile = heard.isEmpty() ? null : doors;
                }
                if (live && !resting && (faultsAt == 0 || checkNow || now - faultsAt > 5 * 60_000)) {
                    faultsAt = now;
                    faults(anyCan);
                }
                if (fast && live && !resting) {
                    long until = slowAt + 10_000;
                    for (int n = 0; fast && !quit && !resting && !checkNow && SystemClock.elapsedRealtime() < until; n++) {
                        long r0 = SystemClock.elapsedRealtime();
                        if (pids.contains(0x0C)) dash(0x0C, CarCodec.RPM);
                        if (speed) dash(0x0D, CarCodec.SPEED);
                        if (n % 2 == 0 ? throttle : load) dash(n % 2 == 0 ? 0x11 : 0x04, n % 2 == 0 ? CarCodec.THROTTLE : CarCodec.LOAD);
                        if (values.expire(SystemClock.elapsedRealtime(), 40_000)) changed();
                        long left = r0 + 60 - SystemClock.elapsedRealtime();           // faster than the eye needs, slower than a spin
                        if (left > 0 && !nap(left)) return;
                    }
                    continue;
                }
                if (!resting) for (int id : heard) if (!quit) overhear(id, doors, 350);
                if (values.expire(SystemClock.elapsedRealtime(), resting ? 100_000 : 40_000)) changed();
                if (resting) { if (!nap(10_000)) return; slowAt = resting ? slowAt : 0; continue; }
                for (int i = 0; i < (heard.isEmpty() ? 4 : 1) && !checkNow && !fast; i++) if (!nap(heard.isEmpty() ? 500 : 700)) return;
            }
        }

        private String one = "1";               // "stop after one answer" saves the plug's own waiting time; old ones don't know it

        /** One reading for the sport look. */
        void dash(int pid, int key) throws Exception {
            long t = SystemClock.elapsedRealtime();
            String r = elm.ask(String.format(Locale.US, "01%02X", pid) + one, 1000);
            if (r.contains("?") && !one.isEmpty()) { one = ""; return; }
            final float v = CarCodec.obd(pid, r);
            if (!put(key, v)) return;
            if (rawOn) addRaw(r.trim());
            if (key != CarCodec.SPEED) return;
            final long at = (t + SystemClock.elapsedRealtime()) / 2;
            ui.post(() -> listener.onSpeed(v, at));
        }

        /** Asks for the engine light and the stored and pending faults. Never clears any. */
        void faults(boolean anyCan) throws Exception {
            int[] st = Health.status(elm.ask("0101", 3000));
            if (st != null) {
                Health.Report r = new Health.Report();
                r.lamp = st[0] == 1;
                if (anyCan) elm.ask("ATH1", 500);         // headers tell the car's units apart
                r.stored.addAll(Health.codes(elm.ask("03", 5000), 3, anyCan));
                r.pending.addAll(Health.codes(elm.ask("07", 5000), 7, anyCan));
                if (anyCan) elm.ask("ATH0", 500);
                r.pending.removeAll(r.stored);
                Health.Report was = report;
                if (was == null || was.lamp != r.lamp || !was.stored.equals(r.stored) || !was.pending.equals(r.pending))
                    Diag.log("car", "engine light " + (r.lamp ? "on" : "off") + ", stored " + r.stored + ", pending " + r.pending);
                report = r;
                reportAt = SystemClock.elapsedRealtime();
            }
            checkNow = false;
            changed();
        }

        boolean put(int key, float v) {
            if (Float.isNaN(v)) return false;
            if (values.set(key, v, SystemClock.elapsedRealtime())) changed();
            return true;
        }

        String protocol() throws Exception {
            String r = elm.ask("ATDPN", 1000).trim().toUpperCase(Locale.US);
            return r.startsWith("A") ? r.substring(1) : r;
        }

        /** The car's make: from its VIN, or if it doesn't give one, from the messages on its wire. */
        String who(boolean can) throws Exception {
            String set = sp.getString("carMake", "");         // chosen by hand
            String vin = CarCodec.vin(elm.ask("0902", 5000));
            vinTail = vin == null ? null : vin.substring(0, 3);
            String m = set.isEmpty() ? CarCodec.make(vin) : set;
            if (m == null && can) {
                Set<Integer> ids = new TreeSet<>();
                for (String l : elm.listen(0, 900).split("[\r\n]+")) { int id = CarCodec.canId(l); if (id >= 0) ids.add(id); }
                int[] a = new int[ids.size()];
                int i = 0;
                for (int id : ids) a[i++] = id;
                m = CarCodec.makeFromIds(a);
            }
            make = m;
            Diag.log("car", "make " + m + (vin == null ? " (no VIN)" : ""));
            return m;
        }

        boolean overhear(int id, CarCodec.Profile p, long ms) throws Exception {
            boolean hit = false;
            for (String l : elm.listen(id, ms).split("[\r\n]+")) {
                if (!CarCodec.canLine(l, p, values, SystemClock.elapsedRealtime())) continue;
                hit = true;
                if (rawOn) addRaw(l.trim());
            }
            if (hit) changed();
            return hit;
        }
    }
}
