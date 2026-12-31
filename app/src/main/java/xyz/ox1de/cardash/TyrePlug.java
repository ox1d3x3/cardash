package xyz.ox1de.cardash;

import android.app.Activity;
import android.os.Bundle;

/**
 * Shows nothing. It is here so Android offers "always" when it asks whether CarDash may use the tyre
 * receiver: without it the question comes back at every start of the car. Off unless tyre pressure is on.
 */
public class TyrePlug extends Activity {
    @Override protected void onCreate(Bundle b) { super.onCreate(b); finish(); }
}
