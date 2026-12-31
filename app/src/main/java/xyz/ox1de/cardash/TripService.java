package xyz.ox1de.cardash;

import android.Manifest;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Bundle;
import android.os.IBinder;
import android.os.Looper;

import java.io.File;

/**
 * Keeps the trip log and the driving routines going while maps or music is in front of the dashboard.
 * Only runs if the owner turned trips or parking on, or made a routine that depends on driving. One GPS fix a second and a few sums; Android asks for a notification in return.
 */
public class TripService extends Service {

    private static TripLog log;

    /** The one trip log of this process. Main thread only. */
    static TripLog log(Context c) {
        if (log == null) {
            log = new TripLog(new File(c.getFilesDir(), "trips"));
            log.disk = MainActivity.lowPriority("trips");
            log.keepRoutes = c.getSharedPreferences("cardash", 0).getBoolean("routes", false);
        }
        return log;
    }

    private static Routines routines;

    /** The owner's rules. Main thread only. */
    static Routines routines(Context c) {
        if (routines == null) {
            routines = new Routines();
            routines.load(c.getSharedPreferences("cardash", 0).getString("routines", ""));
            routines.movedAt = c.getSharedPreferences("cardash", 0).getLong("rtMoved", 0);
        }
        return routines;
    }

    static boolean logging(Context c) { return c.getSharedPreferences("cardash", 0).getBoolean("trips", false); }
    static boolean parking(Context c) { return c.getSharedPreferences("cardash", 0).getBoolean("park", false); }
    static boolean on(Context c) { return logging(c) || parking(c) || routines(c).needsGps(); }

    private static Park park;

    /** Where the car was left. Main thread only. */
    static Park park(Context c) {
        if (park == null) park = Park.of(c.getSharedPreferences("cardash", 0).getString("parked", ""));
        return park;
    }

    static void keep(Context c) { c.getSharedPreferences("cardash", 0).edit().putString("parked", park(c).text()).apply(); }

    private static long gpsAhead = Long.MIN_VALUE;       // GPS time less the time since the unit started

    /** The time by GPS if there was a fix, because the unit's own clock can be wrong after a start. */
    static long now() { return gpsAhead == Long.MIN_VALUE ? System.currentTimeMillis() : android.os.SystemClock.elapsedRealtime() + gpsAhead; }

    /** Starts or stops it to match the setting. Call with the dashboard on screen. */
    static void sync(Context c) {
        Intent i = new Intent(c, TripService.class);
        try {
            if (on(c) && c.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) c.startForegroundService(i);
            else c.stopService(i);
        } catch (RuntimeException e) { Diag.log("trips", "service: " + e); }
    }

    private boolean listening;
    private int filed;
    private long movedKept;

    private final LocationListener fixes = new LocationListener() {
        @Override public void onLocationChanged(Location l) {
            Routines r = routines(TripService.this);
            if (r.needsGps() && l.hasSpeed()) {
                for (Routines.Rule x : r.fix(l.getTime(), l.getSpeed())) if (MainActivity.live != null) MainActivity.live.routine(x);
                if (Math.abs(r.movedAt - movedKept) > 30_000) {
                    movedKept = r.movedAt;
                    getSharedPreferences("cardash", 0).edit().putLong("rtMoved", movedKept).apply();
                }
            }
            gpsAhead = l.getTime() - l.getElapsedRealtimeNanos() / 1_000_000;
            if (parking(TripService.this) && park(TripService.this).fix(l.getTime(), l.getLatitude(), l.getLongitude(), l.hasSpeed() ? l.getSpeed() : 0, l.hasAccuracy() ? l.getAccuracy() : 50)) {
                keep(TripService.this);
                if (MainActivity.live != null) MainActivity.live.parkChanged();
            }
            if (!logging(TripService.this)) return;
            TripLog t = log(TripService.this);
            t.fix(l.getTime(), l.getLatitude(), l.getLongitude(), l.hasSpeed() ? l.getSpeed() : 0, l.hasAccuracy() ? l.getAccuracy() : 50, l.hasBearing() ? l.getBearing() : Float.NaN);
            if (t.trips.size() > filed) Diag.log("trips", "trip filed, " + Math.round(t.trips.get(t.trips.size() - 1).m) + " m");
            filed = t.trips.size();
        }
        @Override public void onStatusChanged(String p, int s, Bundle e) { }
        @Override public void onProviderEnabled(String p) { }
        @Override public void onProviderDisabled(String p) { }
    };

    @Override public int onStartCommand(Intent i, int flags, int id) {
        NotificationManager nm = getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel("trips", "Trips and routines", NotificationManager.IMPORTANCE_MIN));
        startForeground(7, new Notification.Builder(this, "trips")
                .setSmallIcon(R.drawable.ic_map)
                .setContentTitle(logging(this) ? "Logging your trips" : parking(this) ? "Remembering where you park" : "Watching for your routines")
                .setContentText("Turn it off in CarDash, Settings, Driving")
                .setContentIntent(PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class), PendingIntent.FLAG_IMMUTABLE))
                .build());
        if (!on(this)) { stopSelf(); return START_NOT_STICKY; }
        if (!listening) try {
            filed = log(this).trips.size();
            getSystemService(LocationManager.class).requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000, 0f, fixes, Looper.getMainLooper());
            listening = true;
        } catch (RuntimeException e) {     // no GPS, or no permission any more
            Diag.log("trips", "no fixes: " + e);
            stopSelf();
            return START_NOT_STICKY;
        }
        return START_STICKY;
    }

    @Override public void onDestroy() {
        if (listening) getSystemService(LocationManager.class).removeUpdates(fixes);
        listening = false;
        log(this).saveState();
        super.onDestroy();
    }

    @Override public IBinder onBind(Intent i) { return null; }
}
