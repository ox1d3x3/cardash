package xyz.ox1de.cardash;

import android.Manifest;
import android.app.PendingIntent;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothManager;
import android.bluetooth.le.BluetoothLeScanner;
import android.bluetooth.le.ScanCallback;
import android.bluetooth.le.ScanFilter;
import android.bluetooth.le.ScanRecord;
import android.bluetooth.le.ScanResult;
import android.bluetooth.le.ScanSettings;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.hardware.usb.UsbConstants;
import android.hardware.usb.UsbDevice;
import android.hardware.usb.UsbDeviceConnection;
import android.hardware.usb.UsbEndpoint;
import android.hardware.usb.UsbInterface;
import android.hardware.usb.UsbManager;
import android.os.Build;
import android.os.ParcelUuid;
import android.os.SystemClock;
import android.util.SparseArray;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Listens to add-on tyre sensors while the dashboard is on screen: a USB receiver, and Bluetooth valve
 * caps. Both are found by themselves. A receiver knows its own four wheels; valve caps of every car
 * nearby can be heard, so a cap counts only once the owner has said which wheel it is on.
 */
@SuppressWarnings("MissingPermission")
final class TyreFeed {

    /** A valve cap within reach. */
    static final class Cap {
        String address;
        Tyres.Reading last;
        long at;
    }

    final MainActivity a;
    final Tyres tyres = new Tyres();
    final Map<String, Cap> caps = new LinkedHashMap<>();         // UI thread
    Map<String, Integer> spots = new HashMap<>();
    volatile String usb = "";                                    // one line for the page, "" = no receiver
    private Receiver receiver;
    private ScanCallback scan;
    static volatile String proven, using;                         // the USB device sensors were heard on, and the one listened to
    private boolean asked;                                       // for the receiver, once until it is unplugged

    TyreFeed(MainActivity m) { a = m; }

    boolean on() { return a.sp.getBoolean("tyres", false); }
    int unit() { return Math.max(0, Math.min(2, a.sp.getInt("tyreUnit", Tyres.PSI))); }

    boolean mayScan() { return Build.VERSION.SDK_INT < 31 || a.checkSelfPermission(Manifest.permission.BLUETOOTH_SCAN) == PackageManager.PERMISSION_GRANTED; }

    void turn(boolean on) {
        a.sp.edit().putBoolean("tyres", on).apply();
        // Android remembers "always allow this receiver" only for an app that says it handles it
        UsbLine.remember(a, on || a.sp.getString("obdAddr", "").startsWith("usb:"));
        if (on && !mayScan()) a.requestPermissions(new String[]{Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT}, MainActivity.REQ_CAPS);
        if (on) start(); else { stop(); caps.clear(); tyres.clear(); }
        a.tyresChanged();
    }

    // ------------------------------------------------------------------ life cycle (UI thread)

    void start() {
        if (!on() || receiver != null) return;
        tyres.front = a.sp.getFloat("tyreFront", 228);
        tyres.rear = a.sp.getFloat("tyreRear", 228);
        spots = Tyres.spots(a.sp.getString("tyreSpots", ""));
        receiver = new Receiver();
        Thread t = new Thread(receiver, "cardash-tyres");
        t.setDaemon(true);
        receiver.thread = t;
        t.start();
        scan();
    }

    void stop() {
        a.ui.removeCallbacks(rescan);
        noScan();
        if (receiver != null) receiver.quit();
        receiver = null;
        usb = "";
    }

    private void got(int wheel, Tyres.Reading r) {
        if (receiver == null) return;                            // switched off meanwhile
        if (tyres.put(wheel, r, SystemClock.elapsedRealtime())) a.tyresChanged();
    }

    /** Readings from the car's own system, when a CAN box passes them on. */
    void fromCar(CarCodec.Values v) {
        if (receiver == null) return;
        for (int i = 0; i < 4; i++) {
            float k = v.get(CarCodec.TYRE_FL + i);
            if (Float.isNaN(k) || k == tyres.kpa[i]) continue;
            Tyres.Reading r = new Tyres.Reading();
            r.kpa = k;
            r.temp = Float.NaN;
            if (k >= 0 && k < 1100) got(i, r);
        }
    }

    // ------------------------------------------------------------------ valve caps

    /** null when all is well, otherwise why caps can't be heard. */
    String capTrouble() {
        if (!a.getPackageManager().hasSystemFeature(PackageManager.FEATURE_BLUETOOTH_LE)) return "This unit's Bluetooth is too old for valve caps. A USB receiver works";
        if (!mayScan()) return "CarDash needs the nearby devices permission to hear valve caps";
        BluetoothAdapter b = adapter();
        if (b == null || !b.isEnabled()) return "Bluetooth is off, so valve caps can't be heard";
        return null;
    }

    private BluetoothAdapter adapter() {
        BluetoothManager m = (BluetoothManager) a.getSystemService(Context.BLUETOOTH_SERVICE);
        return m == null ? null : m.getAdapter();
    }

    // Android quietly stops listening properly after half an hour: start afresh before that. Also picks up Bluetooth being switched on.
    private final Runnable rescan = this::scan;

    private void scan() {
        a.ui.removeCallbacks(rescan);
        noScan();
        a.ui.postDelayed(rescan, capTrouble() == null ? 20 * 60_000L : 60_000L);
        if (capTrouble() != null) return;
        BluetoothLeScanner s = adapter().getBluetoothLeScanner();
        if (s == null) return;
        List<ScanFilter> only = new ArrayList<>();               // the Bluetooth chip drops everything else by itself
        only.add(new ScanFilter.Builder().setServiceUuid(ParcelUuid.fromString("000027a5-0000-1000-8000-00805f9b34fb")).build());
        only.add(new ScanFilter.Builder().setServiceUuid(ParcelUuid.fromString("0000fbb0-0000-1000-8000-00805f9b34fb")).build());
        only.add(new ScanFilter.Builder().setManufacturerData(0x0100, new byte[0]).build());
        ScanCallback c = new Caps();
        try {
            s.startScan(only, new ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_POWER).build(), c);
            scan = c;
        } catch (RuntimeException e) {
            Diag.log("tyres", "can't listen: " + e);
        }
    }

    private void noScan() {
        if (scan == null) return;
        BluetoothAdapter b = adapter();
        BluetoothLeScanner s = b == null ? null : b.getBluetoothLeScanner();
        try { if (s != null) s.stopScan(scan); } catch (RuntimeException ignored) { }
        scan = null;
    }

    class Caps extends ScanCallback {
        @Override public void onScanResult(int type, ScanResult r) {
            ScanRecord rec = r.getScanRecord();
            SparseArray<byte[]> m = rec == null ? null : rec.getManufacturerSpecificData();
            if (m != null && m.size() > 0) heard(r.getDevice().getAddress(), rec.getDeviceName(), m.keyAt(0), m.valueAt(0));
        }

        @Override public void onScanFailed(int why) { Diag.log("tyres", "Bluetooth refused to listen: " + why); }
    }

    void heard(String address, String name, int company, byte[] data) {
        Tyres.Reading r = Tyres.cap(name, company, data);
        if (r == null) return;
        Cap c = caps.get(address);
        if (c == null) {
            if (caps.size() >= 24) caps.remove(caps.keySet().iterator().next());       // a car park full of them
            c = new Cap();
            c.address = address;
            caps.put(address, c);
        }
        c.last = r;
        c.at = SystemClock.elapsedRealtime();
        Integer w = spots.get(address);
        if (w != null) got(w, r); else a.pages.tyresChanged();
    }

    /** @param wheel -1 forgets the cap */
    void place(String address, int wheel) {
        Integer was = spots.get(address);
        a.sp.edit().putString("tyreSpots", Tyres.place(spots, address, wheel)).apply();
        if (was != null && was != wheel) tyres.kpa[was] = tyres.temp[was] = Float.NaN;
        Cap c = caps.get(address);
        if (wheel >= 0 && c != null) tyres.put(wheel, c.last, c.at);
        a.tyresChanged();
    }

    // ------------------------------------------------------------------ the USB receiver (they all use the same USB-to-serial chip)

    static boolean fits(UsbDevice d) {
        int v = d.getVendorId(), p = d.getProductId();
        return v == 0x1A86 && (p == 0x7523 || p == 0x7522 || p == 0x5523) || v == 0x4348 && p == 0x5523;
    }

    class Receiver implements Runnable {
        volatile boolean quit;
        Thread thread;

        void quit() { quit = true; if (thread != null) thread.interrupt(); }

        private void tell(String s) {
            if (quit || s.equals(usb)) return;
            usb = s;
            Diag.log("tyres", s.isEmpty() ? "no USB receiver" : s);
            a.ui.post(a.pages::tyresChanged);
        }

        @Override public void run() {
            UsbManager m = (UsbManager) a.getSystemService(Context.USB_SERVICE);
            while (!quit) {
                try {
                    UsbDevice d = null;
                    if (m != null) for (UsbDevice x : m.getDeviceList().values()) if (fits(x) && !x.getDeviceName().equals(UsbLine.taken) && !maybePlug(x)) d = x;
                    if (d == null) { asked = false; proven = null; tell(""); }
                    else if (m.hasPermission(d)) listen(m, d);
                    else {
                        tell("USB receiver found. Android asks if CarDash may use it");
                        if (!asked) {
                            asked = true;
                            m.requestPermission(d, PendingIntent.getBroadcast(a, 5, new Intent("xyz.ox1de.cardash.USB").setPackage(a.getPackageName()),
                                    PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0)));
                        }
                    }
                } catch (RuntimeException e) {
                    Diag.log("tyres", "USB receiver: " + e);
                }
                try { Thread.sleep(5000); } catch (InterruptedException e) { return; }
            }
        }

        /** The OBD plug's cable often has the same chip. Whichever one the plug may be on is left to it, unless sensors were heard there. */
        private boolean maybePlug(UsbDevice x) {
            return a.car.source() == CarLink.OBD && UsbLine.taken == null && !x.getDeviceName().equals(proven) && UsbLine.id(x).equals(a.sp.getString("obdAddr", ""));
        }

        private void listen(UsbManager m, UsbDevice d) {
            UsbInterface f = d.getInterface(0);
            UsbEndpoint in = null;
            for (int i = 0; i < f.getEndpointCount(); i++) {
                UsbEndpoint e = f.getEndpoint(i);
                if (e.getType() == UsbConstants.USB_ENDPOINT_XFER_BULK && e.getDirection() == UsbConstants.USB_DIR_IN) in = e;
            }
            UsbDeviceConnection c = in == null ? null : m.openDevice(d);
            if (c == null) { tell("The USB receiver doesn't open"); return; }
            using = d.getDeviceName();
            try {
                if (!c.claimInterface(f, true)) { tell("Another app is using the USB receiver"); return; }
                // the chip's own start-up: 19200 baud, 8 bits, no parity, both lines ready
                c.controlTransfer(0xC0, 0x5F, 0, 0, new byte[2], 2, 1000);
                int ok = c.controlTransfer(0x40, 0xA1, 0, 0, null, 0, 1000);
                ok |= c.controlTransfer(0x40, 0x9A, 0x1312, 0xD982, null, 0, 1000);
                ok |= c.controlTransfer(0x40, 0x9A, 0x2518, 0x00C3, null, 0, 1000);
                ok |= c.controlTransfer(0x40, 0xA4, 0xFF9F, 0, null, 0, 1000);
                if (ok < 0) { tell("The USB receiver doesn't answer"); return; }
                tell("USB receiver connected. Waiting for the sensors");
                Tyres.Usb u = new Tyres.Usb(r -> {
                    proven = d.getDeviceName();
                    tell("USB receiver connected");
                    a.ui.post(() -> got(r.wheel, r));
                });
                byte[] b = new byte[Math.max(32, in.getMaxPacketSize())];
                while (!quit && !d.getDeviceName().equals(UsbLine.taken)) {
                    int n = c.bulkTransfer(in, b, b.length, 1500);
                    if (n > 0) u.feed(b, n);
                    else if (!m.getDeviceList().containsKey(d.getDeviceName())) return;      // unplugged
                    else if (n < 0) SystemClock.sleep(50);                                     // silence, or a hiccup: never spin
                }
            } finally {
                using = null;
                try { c.releaseInterface(f); } catch (RuntimeException ignored) { }
                c.close();
            }
        }
    }
}
