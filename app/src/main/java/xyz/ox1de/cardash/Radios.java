package xyz.ox1de.cardash;

import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothClass;
import android.bluetooth.BluetoothDevice;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.hardware.usb.UsbDevice;
import android.hardware.usb.UsbInterface;
import android.hardware.usb.UsbManager;
import android.os.Build;
import android.os.Handler;

import java.util.Locale;

/**
 * For the diagnostic log only: when Bluetooth devices come and go, and what is plugged into USB. Shows whether
 * a phone connecting is what throws the OBD-II plug off, and what an extra adaptor is. Says what kind of device
 * it is; never its name or address.
 */
final class Radios extends BroadcastReceiver {

    // hidden in Android, but sent by units that act as a hands-free kit and speaker for a phone
    private static final String CALLS = "android.bluetooth.headsetclient.profile.action.CONNECTION_STATE_CHANGED",
            MUSIC = "android.bluetooth.a2dp-sink.profile.action.CONNECTION_STATE_CHANGED";
    private static final String[] STATES = {"disconnected", "connecting", "connected", "disconnecting"};

    private final Context ctx;
    private final SharedPreferences sp;

    Radios(Context c, SharedPreferences p) { ctx = c; sp = p; }

    void start(Handler h) {
        IntentFilter f = new IntentFilter(BluetoothDevice.ACTION_ACL_CONNECTED);
        for (String s : new String[]{BluetoothDevice.ACTION_ACL_DISCONNECTED, BluetoothAdapter.ACTION_STATE_CHANGED, CALLS, MUSIC,
                UsbManager.ACTION_USB_DEVICE_ATTACHED, UsbManager.ACTION_USB_DEVICE_DETACHED}) f.addAction(s);
        try {
            if (Build.VERSION.SDK_INT >= 33) ctx.registerReceiver(this, f, null, h, Context.RECEIVER_EXPORTED);
            else ctx.registerReceiver(this, f, null, h);
            UsbManager m = (UsbManager) ctx.getSystemService(Context.USB_SERVICE);
            int n = 0;
            if (m != null) for (UsbDevice d : m.getDeviceList().values()) { n++; Diag.log("usb", "plugged in: " + usb(d)); }
            if (n == 0) Diag.log("usb", "nothing plugged in that apps can see");
            BluetoothAdapter a = BluetoothAdapter.getDefaultAdapter();
            if (a != null) Diag.log("bt", "Bluetooth " + (a.isEnabled() ? "on" : "off") + ", phone calls " + state(a, 16) + ", phone music " + state(a, 11));
        } catch (RuntimeException e) {
            Diag.log("bt", "can't watch: " + e);
        }
    }

    void stop() { try { ctx.unregisterReceiver(this); } catch (RuntimeException ignored) { } }

    private static String state(BluetoothAdapter a, int profile) {
        try { return word(a.getProfileConnectionState(profile)); } catch (RuntimeException e) { return "?"; }
    }

    private static String word(int s) { return s >= 0 && s < STATES.length ? STATES[s] : "state " + s; }

    @Override public void onReceive(Context c, Intent i) {
        String a = String.valueOf(i.getAction());
        try {
            if (a.equals(BluetoothAdapter.ACTION_STATE_CHANGED)) {
                int s = i.getIntExtra(BluetoothAdapter.EXTRA_STATE, 0);
                if (s == BluetoothAdapter.STATE_ON || s == BluetoothAdapter.STATE_OFF) Diag.log("bt", "Bluetooth " + (s == BluetoothAdapter.STATE_ON ? "on" : "off"));
            } else if (a.startsWith("android.hardware.usb")) {
                UsbDevice d = i.getParcelableExtra(UsbManager.EXTRA_DEVICE);
                if (d != null) Diag.log("usb", (a.equals(UsbManager.ACTION_USB_DEVICE_ATTACHED) ? "plugged in: " : "taken out: ") + usb(d));
            } else {
                String who = kind(i.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE));
                if (a.equals(BluetoothDevice.ACTION_ACL_CONNECTED)) Diag.log("bt", who + " connected");
                else if (a.equals(BluetoothDevice.ACTION_ACL_DISCONNECTED)) Diag.log("bt", who + " disconnected");
                else Diag.log("bt", who + (a.equals(CALLS) ? ", calls " : ", music ") + word(i.getIntExtra("android.bluetooth.profile.extra.STATE", -1)));
            }
        } catch (RuntimeException e) {
            Diag.log("bt", "unreadable event: " + e.getClass().getSimpleName());
        }
    }

    private String kind(BluetoothDevice d) {
        if (d == null) return "a device";
        if (d.getAddress().equals(sp.getString("obdAddr", ""))) return "the OBD-II plug";
        BluetoothClass k = d.getBluetoothClass();             // needs a permission on Android 12+
        int major = k == null ? -1 : k.getMajorDeviceClass();
        return major == BluetoothClass.Device.Major.PHONE ? "a phone" : major == BluetoothClass.Device.Major.AUDIO_VIDEO ? "an audio device" : "another device";
    }

    /** Its numbers and what it can do, which is enough to tell the chip. */
    static String usb(UsbDevice d) {
        StringBuilder b = new StringBuilder(String.format(Locale.US, "%04x:%04x", d.getVendorId(), d.getProductId()));
        boolean radio = bluetooth(d.getDeviceClass(), d.getDeviceSubclass(), d.getDeviceProtocol());
        b.append(" class ").append(d.getDeviceClass());
        for (int i = 0; i < Math.min(8, d.getInterfaceCount()); i++) {
            UsbInterface f = d.getInterface(i);
            b.append(i == 0 ? ", parts " : " ").append(f.getInterfaceClass()).append('/').append(f.getInterfaceSubclass()).append('/').append(f.getInterfaceProtocol());
            radio |= bluetooth(f.getInterfaceClass(), f.getInterfaceSubclass(), f.getInterfaceProtocol());
        }
        return b + (radio ? " (a Bluetooth adaptor)" : UsbLine.kind(d.getVendorId(), d.getProductId()) != 0 ? " (USB to serial)" : "");
    }

    static boolean bluetooth(int cls, int sub, int proto) { return cls == 0xE0 && sub == 1 && proto == 1; }
}
