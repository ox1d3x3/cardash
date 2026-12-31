package xyz.ox1de.cardash;

import android.app.PendingIntent;
import android.content.ComponentName;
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

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * A serial line over a USB cable, for OBD-II plugs with a cable. Android has no driver for these, so this
 * speaks to the chip in the cable itself. It knows the five kinds that such cables are made with.
 */
class UsbLine {
    static final int CH340 = 1, FTDI = 2, CP210X = 3, PL2303 = 4, CDC = 5;
    static final int[] SPEEDS = {38400, 115200, 9600, 57600, 230400, 500000};      // what these plugs are set to, the commonest first

    /** The device the plug is on, so that the tyre receiver (often the same chip) keeps its hands off. */
    static volatile String taken;

    /** @return which chip, 0 = not one of these */
    static int kind(int vendor, int product) {
        switch (vendor) {
            case 0x1A86: return product == 0x7523 || product == 0x7522 || product == 0x5523 ? CH340 : product == 0x55D3 || product == 0x55D4 ? CDC : 0;
            case 0x4348: return product == 0x5523 ? CH340 : 0;
            case 0x0403: return product == 0x6001 || product == 0x6015 ? FTDI : 0;
            case 0x10C4: return product == 0xEA60 ? CP210X : 0;
            case 0x067B: return product == 0x2303 || (product & 0xFF0F) == 0x2303 && product >= 0x23A3 ? PL2303 : 0;
            case 0x04D8: return product == 0x000A ? CDC : 0;                       // the plug's own chip, without a cable chip between
            case 0x0483: return product == 0x5740 ? CDC : 0;
            default: return 0;
        }
    }

    static final String[] CHIPS = {"", "CH340", "FTDI", "CP210x", "PL2303", "USB serial"};

    /** The CH340's two numbers for a speed. */
    static int[] ch340(int baud) {
        long f = 1532620800L / baud;
        int d = 3;
        while (f > 0xFFF0 && d > 0) { f >>= 3; d--; }
        f = 0x10000 - f;
        return new int[]{(int) (f & 0xFF00) | d | 0x80, (int) (f & 0xFF)};
    }

    /** The FTDI's two numbers for a speed: eighths of a divisor of 3 MHz, in the chip's own order. */
    static int[] ftdi(int baud) {
        int x = (48_000_000 / baud + 1) >> 1, eighths = x & 7;
        return new int[]{x >> 3 | new int[]{0, 0xC000, 0x8000, 0, 0x4000, 0x4000, 0x8000, 0xC000}[eighths], eighths == 3 || eighths > 4 ? 1 : 0};
    }

    // ------------------------------------------------------------------ finding one

    static String id(UsbDevice d) { return String.format(Locale.US, "usb:%04x:%04x", d.getVendorId(), d.getProductId()); }

    static UsbManager manager(Context c) { return (UsbManager) c.getSystemService(Context.USB_SERVICE); }

    /** Cables that could hold a plug. @param only an id, or null for all */
    static List<UsbDevice> all(Context c, String only) {
        List<UsbDevice> r = new ArrayList<>();
        UsbManager m = manager(c);
        try {
            if (m != null) for (UsbDevice d : m.getDeviceList().values())
                if (kind(d.getVendorId(), d.getProductId()) != 0 && !d.getDeviceName().equals(TyreFeed.proven) && (only == null || id(d).equals(only))) r.add(d);
        } catch (RuntimeException e) { Diag.log("car", "usb: " + e); }
        return r;
    }

    static void ask(Context c, UsbDevice d) {
        manager(c).requestPermission(d, PendingIntent.getBroadcast(c, 6, new Intent("xyz.ox1de.cardash.USB").setPackage(c.getPackageName()),
                PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0)));
    }

    /** Android offers "always" for a USB device only to an app that says it handles it. */
    static void remember(Context c, boolean on) {
        c.getPackageManager().setComponentEnabledSetting(new ComponentName(c, TyrePlug.class),
                on ? PackageManager.COMPONENT_ENABLED_STATE_ENABLED : PackageManager.COMPONENT_ENABLED_STATE_DEFAULT, PackageManager.DONT_KILL_APP);
    }

    // ------------------------------------------------------------------ the line itself

    final int kind;
    private final UsbManager m;
    private final UsbDevice d;
    private UsbDeviceConnection c;
    private UsbInterface data, control;
    private UsbEndpoint from, to;
    private volatile boolean open;

    private final byte[] ring = new byte[8192];
    private int head, count;

    /** For the checks: a line without a cable. */
    UsbLine(int k) { m = null; d = null; kind = k; }

    UsbLine(Context x, UsbDevice dev) { m = manager(x); d = dev; kind = kind(dev.getVendorId(), dev.getProductId()); }

    private void out(int type, int request, int value, int index, byte[] b) throws IOException {
        if (c.controlTransfer(type, request, value, index, b, b == null ? 0 : b.length, 1000) < 0) throw new IOException("the cable's chip refuses " + Integer.toHexString(request));
    }

    private void peek(int request, int value) { c.controlTransfer(0xC0, request, value, 0, new byte[2], kind == PL2303 ? 1 : 2, 1000); }

    void open() throws IOException {
        for (int i = 0; i < d.getInterfaceCount(); i++) {
            UsbInterface f = d.getInterface(i);
            UsbEndpoint in = null, o = null;
            for (int j = 0; j < f.getEndpointCount(); j++) {
                UsbEndpoint e = f.getEndpoint(j);
                if (e.getType() != UsbConstants.USB_ENDPOINT_XFER_BULK) continue;
                if (e.getDirection() == UsbConstants.USB_DIR_IN) in = e; else o = e;
            }
            if (in != null && o != null && data == null) { data = f; from = in; to = o; }
            else if (f.getInterfaceClass() == UsbConstants.USB_CLASS_COMM) control = f;
        }
        if (data == null) throw new IOException("not a serial cable");
        c = m.openDevice(d);
        if (c == null) throw new IOException("the cable doesn't open");
        try {
            if (!c.claimInterface(data, true)) throw new IOException("another app uses the cable");
            if (kind == CDC && control != null) c.claimInterface(control, true);
            begin();
        } catch (IOException e) { c.close(); throw e; }
        open = true;
        taken = d.getDeviceName();
        Thread t = new Thread(this::pump, "cardash-usb");
        t.setDaemon(true);
        t.start();
    }

    /** Each chip's own start-up: awake, 8 bits, no parity, both lines ready. */
    private void begin() throws IOException {
        switch (kind) {
            case CH340:
                peek(0x5F, 0);
                out(0x40, 0xA1, 0, 0, null);
                speed(9600);
                peek(0x95, 0x2518);
                out(0x40, 0x9A, 0x2518, 0x00C3, null);
                peek(0x95, 0x0706);
                out(0x40, 0xA1, 0x501F, 0xD90A, null);
                speed(9600);
                out(0x40, 0xA4, 0xFF9F, 0, null);
                break;
            case FTDI:
                out(0x40, 0, 0, 1, null);
                out(0x40, 1, 0x0101, 1, null);
                out(0x40, 1, 0x0202, 1, null);
                out(0x40, 2, 0, 1, null);
                out(0x40, 4, 8, 1, null);
                out(0x40, 9, 32, 1, null);                     // wait up to 32 ms for more before sending
                out(0x40, 6, 0x100 | '>', 1, null);            // but send at once when an answer ends
                break;
            case CP210X:
                out(0x41, 0x00, 1, data.getId(), null);
                out(0x41, 0x07, 0x0303, data.getId(), null);
                out(0x41, 0x03, 0x0800, data.getId(), null);
                break;
            case PL2303:
                if (d.getProductId() == 0x2303) {
                    int[][] s = {{1, 0x8484, 0}, {0, 0x0404, 0}, {1, 0x8484, 0}, {1, 0x8383, 0}, {1, 0x8484, 0}, {0, 0x0404, 1}, {1, 0x8484, 0}, {1, 0x8383, 0}, {0, 0, 1}, {0, 1, 0}, {0, 2, 0x44}};
                    for (int[] x : s) if (x[0] == 1) peek(1, x[1]); else out(0x40, 1, x[1], x[2], null);
                }
                out(0x21, 0x22, 3, 0, null);
                break;
            default:
                c.controlTransfer(0x21, 0x22, 3, control == null ? 0 : control.getId(), null, 0, 1000);     // some do without
        }
    }

    void speed(int baud) throws IOException {
        byte[] b = {(byte) baud, (byte) (baud >> 8), (byte) (baud >> 16), (byte) (baud >> 24), 0, 0, 8};
        switch (kind) {
            case CH340: { int[] x = ch340(baud); out(0x40, 0x9A, 0x1312, x[0], null); out(0x40, 0x9A, 0x0F2C, x[1], null); break; }
            case FTDI: { int[] x = ftdi(baud); out(0x40, 3, x[0], x[1], null); break; }
            case CP210X: out(0x41, 0x1E, 0, data.getId(), java.util.Arrays.copyOf(b, 4)); break;
            default: out(0x21, 0x20, 0, control == null ? 0 : control.getId(), b);
        }
        synchronized (ring) { count = 0; }
    }

    private void pump() {
        int packet = Math.max(8, from.getMaxPacketSize());
        byte[] b = new byte[packet * 4];
        while (open) {
            int n = c.bulkTransfer(from, b, b.length, 500);
            if (n > 0) feed(b, n, kind == FTDI ? packet : 0);
            else if (n < 0) {                                                      // silence, or gone
                if (!m.getDeviceList().containsKey(d.getDeviceName())) open = false;
                else android.os.SystemClock.sleep(5);
            }
        }
    }

    /** @param packet FTDI: every packet of this size starts with two bytes about the line itself */
    void feed(byte[] b, int n, int packet) {
        synchronized (ring) {
            for (int i = 0; i < n; i++) {
                if (packet > 0 && i % packet < 2 || count == ring.length) continue;
                ring[(head + count++) % ring.length] = b[i];
            }
        }
    }

    final InputStream in = new InputStream() {
        @Override public int available() throws IOException { synchronized (ring) { if (count == 0 && !open) throw new IOException("cable gone"); return count; } }
        @Override public int read() { synchronized (ring) { if (count == 0) return -1; int x = ring[head] & 255; head = (head + 1) % ring.length; count--; return x; } }
    };

    final OutputStream out = new OutputStream() {
        @Override public void write(int x) throws IOException { write(new byte[]{(byte) x}, 0, 1); }
        @Override public void write(byte[] b, int at, int n) throws IOException {
            if (!open || c.bulkTransfer(to, at == 0 ? b : java.util.Arrays.copyOfRange(b, at, at + n), n, 1000) != n) throw new IOException("cable gone");
        }
    };

    void close() {
        boolean was = open;
        open = false;
        if (d.getDeviceName().equals(taken)) taken = null;
        if (!was && c == null) return;
        try { if (control != null) c.releaseInterface(control); c.releaseInterface(data); } catch (RuntimeException ignored) { }
        c.close();
    }
}
