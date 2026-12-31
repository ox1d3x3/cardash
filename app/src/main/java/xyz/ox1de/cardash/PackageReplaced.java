package xyz.ox1de.cardash;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** After a self-update, bring the dashboard straight back (it is the home screen). */
public class PackageReplaced extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent i) {
        if (!Intent.ACTION_MY_PACKAGE_REPLACED.equals(i.getAction())) return;
        try {
            c.startActivity(First.toFront(c));
        } catch (Exception ignored) {
            // Android may block background starts; pressing Home brings it back anyway
        }
    }
}
