package xyz.ox1de.cardash;

import android.app.ActivityManager;
import android.app.usage.UsageEvents;
import android.app.usage.UsageStatsManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.PowerManager;
import android.os.SystemClock;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * CarDash first when the car starts. Many head units bring their own home screen to the front some seconds
 * after waking, whatever the owner chose as home screen. For half a minute after a start this looks whether
 * that has happened and puts the dashboard back. It only ever takes the place of another home screen: maps,
 * Android Auto, a reversing camera or anything else in front is left alone.
 *
 * Android ends CarDash while the car is off and brings back only its services, so the watch starts from
 * whichever part of CarDash comes back first.
 */
final class First {

    static final long WATCH = 30_000, STEP = 1000;

    private static First me;

    private final Context ctx;
    private final SharedPreferences sp;
    private HandlerThread thread;
    private Handler h;
    private long until;
    private Rule rule;
    private Set<String> homes;

    private First(Context c) {
        ctx = c;
        sp = c.getSharedPreferences("cardash", Context.MODE_PRIVATE);
    }

    /** From every part of CarDash that Android can start. */
    static synchronized void hook(Context c) {
        if (me != null) return;
        final First f = me = new First(c.getApplicationContext());
        IntentFilter i = new IntentFilter(Intent.ACTION_SCREEN_ON);
        i.addAction(Intent.ACTION_SCREEN_OFF);
        f.ctx.registerReceiver(new BroadcastReceiver() {
            @Override public void onReceive(Context x, Intent in) {
                if (Intent.ACTION_SCREEN_OFF.equals(in.getAction())) f.slept(); else f.watch("the unit woke");
            }
        }, i);
        // the screen went off with an earlier CarDash, and came on before this one was there to hear it
        PowerManager p = f.ctx.getSystemService(PowerManager.class);
        long off = f.sp.getLong("offAt", 0);
        if (off > 0 && p != null && p.isInteractive()) f.watch("CarDash was started after the unit woke");
    }

    static synchronized void booted(Context c) {
        hook(c);
        me.watch("the unit started");
    }

    static boolean on(Context c, SharedPreferences sp) { return sp.getBoolean("first", isHome(c) || sp.getBoolean("wasHome", false)); }

    /** Is CarDash the home screen Android has on record? */
    static boolean isHome(Context c) { return c.getPackageName().equals(home(c)); }

    /** As the home screen, if it is that: started by name, Android would open a second one beside it. */
    static Intent toFront(Context c) {
        Intent i = isHome(c) ? new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME) : new Intent(c, MainActivity.class);
        return i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
    }

    static String home(Context c) {
        try {
            ResolveInfo r = c.getPackageManager().resolveActivity(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), PackageManager.MATCH_DEFAULT_ONLY);
            return r == null || r.activityInfo == null ? null : r.activityInfo.packageName;      // "android" = it asks each time
        } catch (RuntimeException e) {
            return null;
        }
    }

    private void slept() {
        sp.edit().putLong("offAt", Math.max(1, SystemClock.elapsedRealtime())).apply();
        end();
    }

    private synchronized void end() {
        until = 0;
        if (thread != null) thread.quitSafely();
        thread = null;
        h = null;
    }

    private synchronized void watch(String why) {
        sp.edit().remove("offAt").apply();
        boolean home = isHome(ctx);
        if (home && !sp.getBoolean("wasHome", false)) sp.edit().putBoolean("wasHome", true).apply();
        boolean on = on(ctx, sp);
        Diag.log("first", why + ", home screen " + home(ctx) + (on ? "" : ", CarDash is not to come first"));
        if (!on) return;
        until = SystemClock.elapsedRealtime() + WATCH;
        rule = new Rule();
        if (thread != null) return;
        homes = null;
        thread = new HandlerThread("cardash-first", android.os.Process.THREAD_PRIORITY_BACKGROUND);
        thread.start();
        h = new Handler(thread.getLooper());
        h.postDelayed(this::look, 300);
    }

    private void look() {
        Rule r;
        synchronized (this) {
            if (h == null) return;
            if (SystemClock.elapsedRealtime() > until) { end(); return; }
            r = rule;
            h.postDelayed(this::look, STEP);
        }
        try {
            if (homes == null) homes = homes();
            String front = front();
            boolean go = r.go(MainActivity.inFront, front, homes, front == null && homeNewer());
            if (!go) return;
            Diag.log("first", (front == null ? "another home screen" : front) + " came up, dashboard back in front");
            ctx.startActivity(toFront(ctx));
        } catch (RuntimeException e) {
            Diag.log("first", "can't: " + e);              // newer Androids may not let an app come forward by itself
        }
    }

    /** When to step in. No Android in here. */
    static final class Rule {
        private int times;
        private boolean was;

        /**
         * @param mine  the dashboard is in front already
         * @param front the app in front, null if CarDash may not know
         * @param newer without that: another home screen has been opened since the dashboard was
         */
        boolean go(boolean mine, String front, Set<String> homes, boolean newer) {
            boolean came = newer && !was;                     // only as it happens: later, something else may be on top of it
            was = newer;
            if (mine || times >= 2) return false;             // twice is enough: after that the driver wants it there
            if (front != null ? !homes.contains(front) : !came) return false;
            times++;
            return true;
        }
    }

    private Set<String> homes() {
        Set<String> s = new HashSet<>();
        for (ResolveInfo r : ctx.getPackageManager().queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0))
            if (r.activityInfo != null) s.add(r.activityInfo.packageName);
        s.remove(ctx.getPackageName());
        s.remove("com.android.settings");                     // Android's stand-in while the unit starts
        return s;
    }

    /** The app in front. null without Usage access, or if nothing has changed lately. */
    private String front() {
        String p = null;
        try {
            UsageStatsManager m = ctx.getSystemService(UsageStatsManager.class);
            long now = System.currentTimeMillis();
            UsageEvents l = m == null ? null : m.queryEvents(now - 120_000, now + 1000);
            UsageEvents.Event e = new UsageEvents.Event();
            while (l != null && l.hasNextEvent()) {
                l.getNextEvent(e);
                if (e.getEventType() == UsageEvents.Event.MOVE_TO_FOREGROUND && !"com.android.systemui".equals(e.getPackageName())) p = e.getPackageName();
            }
        } catch (RuntimeException ignored) { }
        return p;
    }

    /** Android tells an app about its own tasks and home screens only, the latest first. */
    @SuppressWarnings("deprecation")
    private boolean homeNewer() {
        ActivityManager m = ctx.getSystemService(ActivityManager.class);
        List<ActivityManager.RunningTaskInfo> l = m == null ? null : m.getRunningTasks(5);
        return l != null && !l.isEmpty() && l.get(0).topActivity != null && homes.contains(l.get(0).topActivity.getPackageName());
    }
}
