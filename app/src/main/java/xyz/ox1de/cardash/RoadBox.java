package xyz.ox1de.cardash;

import android.content.Context;
import android.graphics.Canvas;
import android.util.AttributeSet;
import android.widget.FrameLayout;

/** Holds the sky and the road. With frosted glass on, what they draw also goes to the glass. */
public final class RoadBox extends FrameLayout {
    Glass glass;                                          // null: off, or older than Android 12

    public RoadBox(Context c, AttributeSet s) { super(c, s); }

    @Override protected void dispatchDraw(Canvas c) {
        if (glass != null && c.isHardwareAccelerated() && getWidth() > 0) glass.through(this, c, x -> super.dispatchDraw(x));
        else super.dispatchDraw(c);
    }

    /** The road or the sky asked for a new frame. */
    void moved() { if (glass != null) glass.moved(); }
}
