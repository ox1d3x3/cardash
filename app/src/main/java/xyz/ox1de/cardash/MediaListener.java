package xyz.ox1de.cardash;

import android.app.Notification;
import android.app.PendingIntent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.Icon;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.Parcelable;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;

import java.util.Locale;

/**
 * Notification listener. Android only hands out the list of active media sessions (AIMP, Spotify,
 * radio apps...) to apps with notification access, and for that alone this class does nothing.
 *
 * If the owner switches on "Calls, messages and turns" for the island, it also passes calls, messages
 * and navigation notifications to the dashboard while that is on screen. They are shown, never stored,
 * never logged and never sent anywhere. Off by default.
 */
public class MediaListener extends NotificationListenerService {

    static final int CALL = 0, NAV = 1, MESSAGE = 2;

    static final class Note {
        int kind;
        String key, title, text;
        Bitmap icon;                         // the maps app's turn arrow
        PendingIntent answer, decline, open;
    }

    interface Sink {
        void onNote(Note n);
        void onNoteGone(String key);
    }

    private static volatile Sink sink;
    private static volatile boolean want;
    private static volatile MediaListener me;
    private static final Handler UI = new Handler(Looper.getMainLooper());

    /** The dashboard came on screen (or left: null). Nothing is looked at while it is away. */
    static void attach(Sink s, boolean on) {
        sink = s;
        want = on && s != null;
        MediaListener l = me;
        if (want && l != null) l.catchUp();
    }

    @Override public void onListenerConnected() {
        me = this;
        First.hook(this);
        if (want) catchUp();
    }

    @Override public void onListenerDisconnected() { me = null; }

    @Override public void onDestroy() {
        if (me == this) me = null;
        super.onDestroy();
    }

    /** A call or a route that was already going on. Old messages stay old. */
    private void catchUp() {
        try {
            for (StatusBarNotification s : getActiveNotifications()) {
                Note n = read(s);
                if (n != null && n.kind != MESSAGE) pass(n);
            }
        } catch (Exception ignored) { }
    }

    @Override public void onNotificationPosted(StatusBarNotification s) {
        if (!want) return;
        try {
            Note n = read(s);
            if (n != null) pass(n);
        } catch (Exception ignored) { }          // some apps' notifications can't be unpacked: skip them
    }

    @Override public void onNotificationRemoved(StatusBarNotification s) {
        if (!want) return;
        final String key = s.getKey();
        UI.post(() -> { Sink k = sink; if (k != null) k.onNoteGone(key); });
    }

    private static void pass(final Note n) {
        UI.post(() -> { Sink k = sink; if (k != null && want) k.onNote(n); });
    }

    private Note read(StatusBarNotification s) {
        if (s.getPackageName().equals(getPackageName())) return null;
        Notification x = s.getNotification();
        if ((x.flags & Notification.FLAG_GROUP_SUMMARY) != 0) return null;
        Bundle e = x.extras;
        Note n = new Note();
        n.key = s.getKey();
        n.open = x.contentIntent;
        n.title = str(e.getCharSequence(Notification.EXTRA_TITLE));
        n.text = str(e.getCharSequence(Notification.EXTRA_TEXT));
        String cat = x.category == null ? "" : x.category;
        if (cat.equals(Notification.CATEGORY_CALL)) {
            n.kind = CALL;
            if (x.actions != null) for (Notification.Action a : x.actions) {
                String t = str(a.title).toLowerCase(Locale.ROOT);
                if (t.matches(".*(answer|accept|pick up).*")) n.answer = a.actionIntent;
                else if (t.matches(".*(decline|reject|dismiss|hang|end|ignore).*")) n.decline = a.actionIntent;
            }
            return n.title.isEmpty() ? null : n;
        }
        if (cat.equals("navigation") && (x.flags & Notification.FLAG_ONGOING_EVENT) != 0) {
            n.kind = NAV;
            if (n.title.isEmpty()) return null;
            Icon i = x.getLargeIcon();
            Drawable d = i == null ? null : i.loadDrawable(this);
            if (d != null) {
                n.icon = Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888);
                d.setBounds(0, 0, 96, 96);
                d.draw(new Canvas(n.icon));
            }
            return n;
        }
        Parcelable[] lines = e.getParcelableArray(Notification.EXTRA_MESSAGES);
        if (cat.equals(Notification.CATEGORY_MESSAGE) || (lines != null && lines.length > 0)) {
            if ((x.flags & Notification.FLAG_ONGOING_EVENT) != 0) return null;
            n.kind = MESSAGE;
            if (lines != null && lines.length > 0 && lines[lines.length - 1] instanceof Bundle) {
                String t = str(((Bundle) lines[lines.length - 1]).getCharSequence("text"));
                if (!t.isEmpty()) n.text = t;
            }
            return n.title.isEmpty() || n.text.isEmpty() ? null : n;
        }
        return null;
    }

    private static String str(CharSequence c) { return c == null ? "" : c.toString().trim(); }
}
