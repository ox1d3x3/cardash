package xyz.ox1de.cardash;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;

/** Starts CarDash afresh after a restore. It lives in a process of its own, because an app can't end itself and then open itself. */
public final class AgainActivity extends Activity {

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        int pid = getIntent().getIntExtra("pid", 0);
        if (pid > 0 && pid != android.os.Process.myPid()) android.os.Process.killProcess(pid);     // Android only allows this for our own
        startActivity(new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
        finish();
        Runtime.getRuntime().exit(0);
    }
}
