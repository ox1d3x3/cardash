package xyz.ox1de.cardash;

import android.opengl.GLES20;
import android.opengl.GLSurfaceView;
import android.view.Choreographer;
import android.view.MotionEvent;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.nio.ShortBuffer;
import java.util.List;

import javax.microedition.khronos.egl.EGL10;
import javax.microedition.khronos.egl.EGLConfig;
import javax.microedition.khronos.egl.EGLDisplay;
import javax.microedition.khronos.opengles.GL10;

/**
 * Shows {@link Car3D}: one finger turns it, two come closer, a tap opens a door. A frame is only drawn while
 * something moves. If the car shares its doors, they open and shut here as they do outside.
 */
final class Car3DView extends GLSurfaceView implements GLSurfaceView.Renderer, Choreographer.FrameCallback {
    private final MainActivity a;
    private final Car3D car = new Car3D();                     // both threads: only while holding it
    private final Spring[] doors = new Spring[6];
    private final Spring yaw = new Spring(262, 26, 1f, .05f), pitch = new Spring(7, 26, 1f, .05f), zoom = new Spring(1.05f, 26, 1f, .001f), lamps = new Spring(0, 60, 1f, .004f);
    private final float[] told = new float[6];                 // what the car itself last said of each door
    private float slide;                                       // degrees a second it goes on turning after the finger left
    private boolean ticking;
    private long frameAt;
    private final float[] ground = new float[3], paint = new float[3];
    private float day;
    Runnable changed;                                          // a door or the lights were switched here

    Car3DView(MainActivity m) {
        super(m);
        a = m;
        for (int i = 0; i < 6; i++) { doors[i] = new Spring(0, 34, .92f, .002f); told[i] = Float.NaN; }
        look();
        setEGLContextClientVersion(2);
        final boolean smooth = a.unit.tier != Unit.LIGHT;
        setEGLConfigChooser((egl, d) -> choose(egl, d, smooth));
        setRenderer(this);
        setRenderMode(RENDERMODE_WHEN_DIRTY);
        setContentDescription("Your car. Drag to turn it, tap a door to open it");
        yaw.to = 215;
        pitch.to = 13;
        zoom.to = 1.22f;
        lamps.to = 1;
        carSaid();
        copy();
    }

    /** The colours of the theme and the car's paint. */
    private void look() {
        rgb(a.look.bg, ground, 1);
        rgb(a.drive.carColor, paint, .93f);
        day = a.look.light ? 1 : 0;
    }

    private static void rgb(int c, float[] to, float f) { for (int i = 0; i < 3; i++) to[i] = (c >> (16 - 8 * i) & 255) / 255f * f; }

    /** Four samples a pixel where the unit has room for it: smooth edges. */
    private static EGLConfig choose(EGL10 egl, EGLDisplay d, boolean smooth) {
        for (int samples : smooth ? new int[]{4, 2, 0} : new int[]{0}) for (int depth : new int[]{24, 16}) {
            int[] want = {EGL10.EGL_RED_SIZE, 8, EGL10.EGL_GREEN_SIZE, 8, EGL10.EGL_BLUE_SIZE, 8, EGL10.EGL_DEPTH_SIZE, depth, EGL10.EGL_SAMPLE_BUFFERS, samples > 0 ? 1 : 0, EGL10.EGL_SAMPLES, samples, 0x3040, 4, EGL10.EGL_NONE};
            EGLConfig[] got = new EGLConfig[1];
            int[] n = new int[1];
            if (egl.eglChooseConfig(d, want, got, 1, n) && n[0] > 0) return got[0];
        }
        throw new IllegalArgumentException("no picture format for 3D");
    }

    // ------------------------------------------------------------------ what moves (UI thread)

    boolean anyOpen() { for (Spring s : doors) if (s.to > 0) return true; return false; }
    boolean lit() { return lamps.to > 0; }

    void lights(boolean on) { lamps.to = on ? 1 : 0; go(); }

    void all(boolean on) {
        for (Spring s : doors) s.to = on ? 1 : 0;
        if (on) { yaw.to = near(yaw.x, 140); pitch.to = 20; zoom.to = 1.05f; }
        go();
    }

    /** The same direction, reached without a full turn. */
    private static float near(float from, float to) { return from + ((to - from) % 360 + 540) % 360 - 180; }

    /** The car's own doors, when it shares them. */
    void carSaid() {
        for (int i = 0; i < 6; i++) {
            float x = a.door(MainActivity.DOORS[i]);
            if (Float.isNaN(x) || x == told[i]) continue;
            told[i] = x;
            doors[i].to = x > 0 ? 1 : 0;
        }
        go();
    }

    private void copy() {
        synchronized (car) {
            car.yaw = yaw.x; car.pitch = pitch.x; car.zoom = zoom.x; car.lamps = lamps.x;
            for (int i = 0; i < 6; i++) car.open[i] = Math.max(0, Math.min(1.03f, doors[i].x));
        }
        requestRender();
    }

    private void go() {
        if (ticking || !isAttachedToWindow()) return;
        ticking = true;
        frameAt = 0;
        Choreographer.getInstance().postFrameCallback(this);
    }

    @Override public void doFrame(long now) {
        if (!ticking) return;
        if (frameAt != 0 && Pace.half() && now - frameAt < 28_000_000L) { Choreographer.getInstance().postFrameCallback(this); return; }
        float dt = frameAt == 0 ? .016f : Math.min(.05f, (now - frameAt) / 1e9f);
        frameAt = now;
        if (Math.abs(slide) > 2 && !held) { yaw.set(yaw.x + slide * dt); slide *= (float) Math.exp(-2.6 * dt); } else if (!held) slide = 0;
        boolean on = slide != 0 && !held;
        on |= yaw.step(dt) | pitch.step(dt) | zoom.step(dt) | lamps.step(dt);
        for (Spring s : doors) on |= s.step(dt);
        copy();
        ticking = on;
        if (on) Choreographer.getInstance().postFrameCallback(this);
    }

    @Override protected void onAttachedToWindow() { super.onAttachedToWindow(); go(); }

    @Override protected void onDetachedFromWindow() {
        ticking = false;
        Choreographer.getInstance().removeFrameCallback(this);
        super.onDetachedFromWindow();
    }

    private float lastX, lastY, downX, downY, apart;
    private boolean held, dragged;
    private long movedAt;

    @Override public boolean onTouchEvent(MotionEvent e) {
        if (a.lastSpeed > 1.4f) { if (e.getActionMasked() == MotionEvent.ACTION_DOWN) a.toast("Do this parked"); held = false; return true; }
        float x = e.getX(), y = e.getY();
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                held = true;
                dragged = false;
                slide = 0;
                yaw.set(yaw.x);
                pitch.set(pitch.x);
                lastX = downX = x;
                lastY = downY = y;
                movedAt = e.getEventTime();
                break;
            case MotionEvent.ACTION_POINTER_DOWN:
                dragged = true;
                apart = gap(e);
                break;
            case MotionEvent.ACTION_MOVE:
                if (e.getPointerCount() > 1) {
                    float g = gap(e);
                    if (apart > 0) zoom.set(Math.max(.8f, Math.min(2.2f, zoom.x * g / apart)));
                    apart = g;
                    copy();
                } else if (held && apart == 0) {
                    if (!dragged && Math.hypot(x - downX, y - downY) < a.dp(10)) break;
                    dragged = true;
                    float dx = (x - lastX) * 200 / Math.max(1, getWidth());
                    float s = Math.max(1, e.getEventTime() - movedAt) / 1000f;
                    slide = slide * .6f - dx / s * .4f;
                    yaw.set(yaw.x - dx);
                    pitch.set(Math.max(3, Math.min(62, pitch.x + (y - lastY) * 70 / Math.max(1, getHeight()))));
                    copy();
                }
                lastX = x;
                lastY = y;
                movedAt = e.getEventTime();
                break;
            case MotionEvent.ACTION_UP:
                if (!dragged) { slide = 0; performClick(); tap(x, y); }
                else if (e.getEventTime() - movedAt > 80) slide = 0;
                slide = Math.max(-420, Math.min(420, slide));
                // fall through
            case MotionEvent.ACTION_CANCEL:
                held = false;
                apart = 0;
                go();
        }
        return true;
    }

    private static float gap(MotionEvent e) { return (float) Math.hypot(e.getX(0) - e.getX(1), e.getY(0) - e.getY(1)); }

    @Override public boolean performClick() { return super.performClick(); }

    private void tap(float x, float y) {
        int w = getWidth(), h = getHeight(), d;
        if (w == 0 || h == 0) return;
        synchronized (car) { d = car.hit(x * 2 / w - 1, 1 - y * 2 / h, w / (float) h); }
        if (d < 0) return;
        doors[d].to = doors[d].to > 0 ? 0 : 1;
        go();
        if (changed != null) changed.run();
    }

    // ------------------------------------------------------------------ drawing (its own thread)

    private int prog, cam, place, inner, shift, kind, part, side, tone, pass;
    private int[] buf = new int[2];
    private float aspect = 1.6f;
    private boolean broken;

    @Override public void onSurfaceCreated(GL10 gl, EGLConfig c) {
        prog = GLES20.glCreateProgram();
        broken = !add(GLES20.GL_VERTEX_SHADER, Car3D.VERTEX) | !add(GLES20.GL_FRAGMENT_SHADER, Car3D.PIXEL);
        String[] at = {"a_pos", "a_nor", "a_uv"};
        for (int i = 0; i < 3; i++) GLES20.glBindAttribLocation(prog, i, at[i]);
        GLES20.glLinkProgram(prog);
        int[] ok = new int[1];
        GLES20.glGetProgramiv(prog, GLES20.GL_LINK_STATUS, ok, 0);
        if (ok[0] == 0) broken = true;
        if (broken) {
            Diag.log("3d", "can't draw: " + GLES20.glGetProgramInfoLog(prog) + " on " + GLES20.glGetString(GLES20.GL_RENDERER));
            post(() -> a.toast("This unit's graphics chip can't show the 3D car"));
            return;
        }
        GLES20.glUseProgram(prog);
        cam = u("u_cam"); place = u("u_place"); inner = u("u_inner"); shift = u("u_shift"); kind = u("u_kind"); part = u("u_part"); side = u("u_side"); tone = u("u_tone"); pass = u("u_pass");
        FloatBuffer v = ByteBuffer.allocateDirect(car.verts.length * 4).order(ByteOrder.nativeOrder()).asFloatBuffer().put(car.verts);
        ShortBuffer ix = ByteBuffer.allocateDirect(car.index.length * 2).order(ByteOrder.nativeOrder()).asShortBuffer().put(car.index);
        v.position(0);
        ix.position(0);
        GLES20.glGenBuffers(2, buf, 0);
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, buf[0]);
        GLES20.glBufferData(GLES20.GL_ARRAY_BUFFER, car.verts.length * 4, v, GLES20.GL_STATIC_DRAW);
        GLES20.glBindBuffer(GLES20.GL_ELEMENT_ARRAY_BUFFER, buf[1]);
        GLES20.glBufferData(GLES20.GL_ELEMENT_ARRAY_BUFFER, car.index.length * 2, ix, GLES20.GL_STATIC_DRAW);
        int[] n = {3, 3, 2}, from = {0, 12, 24};
        for (int i = 0; i < 3; i++) {
            GLES20.glEnableVertexAttribArray(i);
            GLES20.glVertexAttribPointer(i, n[i], GLES20.GL_FLOAT, false, Car3D.FLOATS * 4, from[i]);
        }
        GLES20.glEnable(GLES20.GL_DEPTH_TEST);
        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA);
        Diag.log("3d", "ready on " + GLES20.glGetString(GLES20.GL_RENDERER));
    }

    private boolean add(int type, String text) {
        int s = GLES20.glCreateShader(type);
        GLES20.glShaderSource(s, text);
        GLES20.glCompileShader(s);
        int[] ok = new int[1];
        GLES20.glGetShaderiv(s, GLES20.GL_COMPILE_STATUS, ok, 0);
        if (ok[0] == 0) { Diag.log("3d", "program: " + GLES20.glGetShaderInfoLog(s)); return false; }
        GLES20.glAttachShader(prog, s);
        return true;
    }

    private int u(String n) { return GLES20.glGetUniformLocation(prog, n); }

    @Override public void onSurfaceChanged(GL10 gl, int w, int h) {
        GLES20.glViewport(0, 0, w, h);
        aspect = w / (float) Math.max(1, h);
        if (!broken) GLES20.glUniform2f(u("u_size"), w, h);
    }

    @Override public void onDrawFrame(GL10 gl) {
        GLES20.glClearColor(ground[0], ground[1], ground[2], 1);
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT | GLES20.GL_DEPTH_BUFFER_BIT);
        if (broken) return;
        List<Car3D.Part> all;
        synchronized (car) {
            all = car.parts();
            GLES20.glUniformMatrix4fv(cam, 1, false, car.camera(aspect), 0);
            GLES20.glUniform3fv(u("u_eye"), 1, car.eye(), 0);
            GLES20.glUniform4fv(u("u_doors"), 1, car.open, 0);
            GLES20.glUniform2f(u("u_lids"), car.open[Car3D.BOOT], car.open[Car3D.BONNET]);
            GLES20.glUniform1f(u("u_lamps"), car.lamps);
            GLES20.glUniform1f(u("u_brake"), car.brake);
        }
        GLES20.glUniform3fv(u("u_paint"), 1, paint, 0);
        GLES20.glUniform3fv(u("u_ground"), 1, ground, 0);
        GLES20.glUniform1f(u("u_day"), day);
        GLES20.glUniform1f(pass, 0);
        for (Car3D.Part q : all) draw(q);
        // then the windows, over everything that shows through them
        GLES20.glUniform1f(pass, 1);
        GLES20.glEnable(GLES20.GL_BLEND);
        GLES20.glDepthMask(false);
        for (Car3D.Part q : all) if (q.kind == 0 && q.inner == 0) draw(q);
        GLES20.glDepthMask(true);
        GLES20.glDisable(GLES20.GL_BLEND);
    }

    private void draw(Car3D.Part q) {
        GLES20.glUniformMatrix4fv(place, 1, false, q.place, 0);
        GLES20.glUniform1f(kind, q.kind);
        GLES20.glUniform1f(part, q.part);
        GLES20.glUniform1f(side, q.side);
        GLES20.glUniform1f(inner, q.inner);
        GLES20.glUniform1f(shift, q.inner);
        GLES20.glUniform3fv(tone, 1, q.tone, 0);
        GLES20.glDrawElements(GLES20.GL_TRIANGLES, q.n, GLES20.GL_UNSIGNED_SHORT, q.at * 2);
    }
}
