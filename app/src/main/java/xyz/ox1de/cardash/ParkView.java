package xyz.ox1de.cardash;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;

import java.util.List;

/**
 * A small map of the streets around the parked car, north up, drawn from the road data that is on the unit for
 * the speed limits. No internet, no names: just enough to recognise the corner. Drawn once per change.
 */
final class ParkView extends View {
    static final int REACH = 320;                              // metres from the car to the edge

    private final Paint road = new Paint(Paint.ANTI_ALIAS_FLAG), dot = new Paint(Paint.ANTI_ALIAS_FLAG), txt = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private List<int[]> roads;
    private int la, lo;
    private double squeeze;
    private Look look;

    ParkView(Context c) {
        super(c);
        road.setStyle(Paint.Style.STROKE);
        road.setStrokeCap(Paint.Cap.ROUND);
        road.setStrokeJoin(Paint.Join.ROUND);
        txt.setTypeface(c.getResources().getFont(R.font.ui));
        setClipToOutline(true);
    }

    void show(List<int[]> l, double lat, double lon, Look k, int corner) {
        roads = l;
        la = Limits.e5(lat);
        lo = Limits.e5(lon);
        squeeze = Math.cos(Math.toRadians(lat));
        look = k;
        setBackground(k.round(k.slot, corner));
        setContentDescription("Map of the streets around the car");
        invalidate();
    }

    @Override protected void onDraw(Canvas c) {
        if (roads == null) return;
        float w = getWidth(), h = getHeight(), cx = w / 2, cy = h / 2, px = Math.min(w, h) / 2 / REACH;       // pixels per metre
        double ky = -1.11195 * px, kx = 1.11195 * squeeze * px;
        path.rewind();
        for (int[] q : roads) for (int k = 0; k < q.length; k += 2) {
            float x = cx + (float) ((q[k + 1] - lo) * kx), y = cy + (float) ((q[k] - la) * ky);
            if (k == 0) path.moveTo(x, y); else path.lineTo(x, y);
        }
        road.setColor(look.text3);
        road.setStrokeWidth(Math.max(3, 9 * px));
        c.drawPath(path, road);
        float r = Math.min(w, h) / 34;
        dot.setColor((look.accent & 0xFFFFFF) | 0x44000000);
        c.drawCircle(cx, cy, r * 2.4f, dot);
        dot.setColor(0xFFFFFFFF);
        c.drawCircle(cx, cy, r * 1.35f, dot);
        dot.setColor(look.accent);
        c.drawCircle(cx, cy, r, dot);
        float bar = 100 * px, m = r * 1.8f;
        txt.setTextSize(r * 2);
        txt.setColor(look.text);
        dot.setColor(look.text);
        c.drawRect(m, h - m - r * 0.3f, m + bar, h - m, dot);
        c.drawText("100 m", m, h - m - r * 0.9f, txt);
        c.drawText("N", w - m - txt.measureText("N"), m + r * 1.4f, txt);
    }
}
