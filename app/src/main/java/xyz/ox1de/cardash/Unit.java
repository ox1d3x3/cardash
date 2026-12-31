package xyz.ox1de.cardash;

import android.app.ActivityManager;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.BatteryManager;
import android.os.Build;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;

/** What this head unit is made of, and how much of CarDash it can carry comfortably. */
final class Unit {
    static final int LIGHT = 0, MIDDLE = 1, STRONG = 2;
    static final String[] TITLES = {"This head unit is a light one", "This head unit is a middling one", "This head unit is a strong one"};

    final int cores = Runtime.getRuntime().availableProcessors();
    final boolean bits64 = Build.SUPPORTED_64_BIT_ABIS.length > 0;
    final float ramGb;       // as sold: 2, 3, 4 …
    final int tier;
    final String chip;

    Unit(Context c) {
        ActivityManager.MemoryInfo m = new ActivityManager.MemoryInfo();
        c.getSystemService(ActivityManager.class).getMemoryInfo(m);
        float real = m.totalMem / 1073741824f;
        ramGb = real <= 1.05f ? 1 : real <= 2.05f ? 2 : real <= 3.05f ? 3 : (float) Math.ceil(real / 2 - 0.02) * 2;
        tier = tier(real, cores, bits64);
        String h = Build.VERSION.SDK_INT >= 31 && !Build.UNKNOWN.equals(Build.SOC_MODEL) ? Build.SOC_MODEL : Build.HARDWARE;
        chip = (h == null ? "Unknown" : h.toUpperCase(java.util.Locale.US)) + (bits64 ? "" : ", 32-bit");
    }

    static int tier(float ramGb, int cores, boolean bits64) {
        if (!bits64 || ramGb < 2.2f || cores < 4) return LIGHT;
        return ramGb >= 5 && cores >= 8 ? STRONG : MIDDLE;
    }

    /** Warmest of the battery and chip sensors an app may read, in °C, or NaN. */
    static float temperature(Context c) {
        float best = Float.NaN;
        try {
            Intent b = c.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
            int t = b == null ? 0 : b.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0);
            if (t > 50 && t < 1200) best = t / 10f;
        } catch (Exception ignored) { }
        for (int i = 0; i < 12; i++) {
            try (BufferedReader r = new BufferedReader(new FileReader(new File("/sys/class/thermal/thermal_zone" + i + "/temp")))) {
                float t = Float.parseFloat(r.readLine().trim());
                if (t > 1000) t /= 1000f;
                if (t > 10 && t < 125 && !(t <= best)) best = t;
            } catch (Exception ignored) { }
        }
        return best;
    }

    // ------------------------------------------------------------------ what each feature costs

    /**
     * Rough share of the unit each feature takes while driving, in percent, for a light / middling / strong
     * unit. The road's figure on a light unit comes from drive logs of an MT6580 (about 35 % of the
     * processor at 30 fps, twice that at 60); the others are estimates scaled from it.
     */
    static final int[] BASE = {14, 8, 4}, ISLAND = {3, 2, 1}, ROAD30 = {34, 16, 7}, ROAD60 = {66, 30, 13},
            CAR = {3, 2, 1}, BLUR = {40, 18, 6}, CAM = {30, 16, 8}, RAIN = {8, 4, 2};
}
