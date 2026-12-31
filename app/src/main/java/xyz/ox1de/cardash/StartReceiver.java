package xyz.ox1de.cardash;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** The unit has started: see {@link First}. */
public class StartReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent i) {
        if (Intent.ACTION_BOOT_COMPLETED.equals(i.getAction())) First.booted(c);
    }
}
