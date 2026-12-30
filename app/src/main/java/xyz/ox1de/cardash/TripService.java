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
 * Only runs if the owner turned trips on or made a routine that depends on driving. One GPS fix a second and a few sums; Android asks for a notification in return.
 */
public class TripService extends Service {

    private static TripLog log;

    /** The one trip log of this process. Main thread only. */
    static TripLog log(Context c) {
        if (log == null) {
            log = new TripLog(new File(c.getFilesDir(), "trips"));
            log.disk = MainActivity.lowPriority("trips");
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
    static boolean on(Context c) { return logging(c) || routines(c).needsGps(); }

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
            if (!logging(TripService.this)) return;
            TripLog t = log(TripService.this);
            t.fix(l.getTime(), l.getLatitude(), l.getLongitude(), l.hasSpeed() ? l.getSpeed() : 0, l.hasAccuracy() ? l.getAccuracy() : 50);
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
                .setContentTitle(logging(this) ? "Logging your trips" : "Watching for your routines")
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
