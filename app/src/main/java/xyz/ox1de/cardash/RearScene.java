package xyz.ox1de.cardash;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;

/**
 * "Chase cam" view: the car from behind on a road running to the horizon, under a sky:
 *  - day: blue sky, the sun with its glow, soft clouds drifting by
 *  - night: deep blue-black sky, a crescent moon, twinkling stars, the odd shooting star
 *  - at 6 pm / 5 am the sun sets (warm dusk glow on the horizon) and the moon rises, or back
 * Lane dashes rush towards you and roadside buildings stream past with GPS speed.
 *
 * World: X across the road (lane lines at +-1), z = distance ahead of the camera (the car's rear
 * contact patch is at z = 1), Y = height (camera at HC). A ground point projects to
 *   x = cx + X * L / z,   y = hY + D / z
 * which is exact perspective for a flat road.
 *
 * Cost: everything that doesn't move (sky gradients, stars, sun, moon, clouds) is painted once into
 * small bitmaps when the size changes; a frame is a few bitmap draws plus ~40 flat convex shapes.
 * Paints and shaders are built once; nothing is allocated while drawing.
 */
final class RearScene {

    static final float HC = 1f;                              // camera height
    static final float LANE_X = 1f, EDGE_X = 2.7f, ROAD_X = 3.2f, BLOCK_X = 4.6f, BLOCK_X2 = 7.6f;
    static final float DASH_P = 2.6f, DASH_L = 1.15f, DASH_W = 0.035f, EDGE_W = 0.05f;
    static final float BLOCK_P = 3.6f, BLOCK_L = 2.3f, BLOCKS = 32;   // block heights repeat every 32 blocks
    static final float Z_FAR = 60f, Z_DASH = 30f, Z_BLOCK = 34f;

    // palette: day / night
    static final int SKY_TOP_D = 0xFF8FBDE6, SKY_MID_D = 0xFFBBD8F0, HORIZON_D = 0xFFEEF4F8;
    static final int SKY_TOP_N = 0xFF0C1424, SKY_MID_N = 0xFF27365C, HORIZON_N = 0xFF3A3F5E, GLOW_N = 0xFFC98A72;
    static final int GROUND_D = 0xFFC3D0DC, GROUND_N = 0xFF131C2F;
    static final int ROAD_D = 0xFF8A97A8, ROAD_N = 0xFF1E283D;
    static final int FACE_D = 0xFF9DB3CB, FRONT_D = 0xFFB4C6D9, FACE_N = 0xFF141D33, FRONT_N = 0xFF1A2540;
    static final int WIN_D = 0xFF8297AE, WIN_N = 0xFFFFC879;         // window glass by day, lit windows at night

    float w, h, cx, hY, D, L, s, carL, carT, yG, zNear, top, bottom, skyH, dens;
    int bg;
    boolean light;

    final Paint lane = new Paint(Paint.ANTI_ALIAS_FLAG);
    final Paint edge = new Paint(Paint.ANTI_ALIAS_FLAG);
    final Paint face = new Paint(Paint.ANTI_ALIAS_FLAG);
    final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    final Paint beam = new Paint(Paint.ANTI_ALIAS_FLAG);
    final Paint groundD = new Paint(), groundN = new Paint(), hazeD = new Paint(), hazeN = new Paint(), dusk = new Paint();
    final Paint roadD = new Paint(Paint.ANTI_ALIAS_FLAG), roadN = new Paint(Paint.ANTI_ALIAS_FLAG);
    final Paint star = new Paint(Paint.ANTI_ALIAS_FLAG), shoot = new Paint(Paint.ANTI_ALIAS_FLAG);
    final Paint fade = new Paint();   // the right side melting into the dashboard
    float fadeL;
    final Paint tailGlow = new Paint(Paint.ANTI_ALIAS_FLAG);
    final Paint roadRed = new Paint(Paint.ANTI_ALIAS_FLAG);
    final Paint bmp = new Paint(Paint.FILTER_BITMAP_FLAG);
    final Path roadPath = new Path(), edgePath = new Path(), beamPath = new Path(), q = new Path();

    // Android 8.1 and older draw with HWUI's OpenGL renderer, which has no fast path for drawPath:
    // every path is rasterised on the CPU into a mask texture and uploaded. The static paths above
    // are cached, but the buildings, windows and dashes change shape every frame (~100 paths a frame
    // while driving). There each quad is drawn instead as a plain rectangle under a perspective
    // matrix that maps it exactly onto the quad: the GPU just transforms 4 corners. Android 9+ (Skia)
    // draws small convex paths fast, so it keeps them.
    static final boolean RECT_QUADS = android.os.Build.VERSION.SDK_INT < 28;
    final android.graphics.Matrix qm = new android.graphics.Matrix();
    final float[] qs = new float[8], qd = new float[8];
    float qw, qh;
    final Paint dash = new Paint(Paint.ANTI_ALIAS_FLAG);   // the dashes' paint for the matrix route (no shader)
    float glowR;

    // the weather outside, if the owner wants it on the road (0..1 each)
    float gloom, fog, fall;
    boolean snow;
    final Paint fogD = new Paint(), fogN = new Paint(), drops = new Paint(Paint.FILTER_BITMAP_FLAG);
    private Bitmap dropTile;
    private boolean tileSnow;
    private final android.graphics.Matrix dm = new android.graphics.Matrix();
    static final int GLOOM_D = 0xFF93A1B1, GLOOM_N = 0xFF161E2D, FOG_D = 0xFFCDD6DF, FOG_N = 0xFF3A465C;

    /** Rain or snow over the scene: one repeating picture of drops that slides, so a frame costs one rectangle. */
    private void drawFall(Canvas c, long now, float k, float n) {
        if (dropTile == null || tileSnow != snow) {
            tileSnow = snow;
            dropTile = Bitmap.createBitmap(256, 256, Bitmap.Config.ARGB_8888);
            Canvas t = new Canvas(dropTile);
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            p.setStrokeCap(Paint.Cap.ROUND);
            java.util.Random r = new java.util.Random(7);
            for (int i = 0; i < (snow ? 26 : 30); i++) {
                float x = r.nextFloat() * 256, y = r.nextFloat() * 256, z = 0.5f + r.nextFloat() * 0.5f, len = 34 * z;
                p.setColor(((int) (200 * z) << 24) | 0xFFFFFF);
                p.setStrokeWidth(snow ? 5.5f * z : 1.7f * z);
                for (int ox = -256; ox <= 256; ox += 256) for (int oy = -256; oy <= 256; oy += 256)     // drops over the edge come back on the other side
                    if (snow) t.drawPoint(x + ox, y + oy, p); else t.drawLine(x + ox, y + oy, x + ox - len * 0.16f, y + oy + len, p);
            }
            drops.setShader(new android.graphics.BitmapShader(dropTile, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT));
        }
        float z = Math.max(1f, dens), run = 256 * z;
        float y = (now % 100_000) / 1000f * (snow ? 90 : 760) * z % run, x = snow ? (float) Math.sin(now % 6283 / 1000f) * 14 * z : -y * 0.16f;
        dm.setScale(z, z);
        dm.postTranslate(x, y);
        drops.getShader().setLocalMatrix(dm);
        drops.setColorFilter(null);
        drops.setAlpha((int) (255 * k * (snow ? 0.9f : 0.5f + 0.1f * n)));
        c.drawRect(0, top, w, h, drops);
    }

    // sky (built once per size)
    Bitmap skyDay, skyNight, clouds, sun, moon;
    int skyW, skyHt;
    float sunX, sunY, moonX, moonY, sunR, moonR;
    float falling = 1f;      // how much of the rain shows: a light unit lets it fade out at a standstill
    final float[][] twinkle = new float[3][];
    long nextShoot = -1, shootAt = -1;
    float shX, shY, shDx, shDy;
    int seed = 12345;

    float sx(float x, float z) { return cx + x * L / z; }
    float sy(float z) { return hY + D / z; }
    float syH(float y, float z) { return hY + D * (1f - y / HC) / z; }

    /** @return the car scale (px per artwork unit). */
    boolean flip;            // the cards stand on the left: the scene melts away there instead
    float under;             // px on the outer side that lie under the app rail

    float layout(int vw, int vh, int padTop, int padBottom, boolean lightTheme, int bgColor, float density) {
        w = vw; h = vh; top = padTop; bottom = vh - padBottom;
        light = lightTheme;
        bg = bgColor;
        dens = density;
        float availH = bottom - top;
        // The scene has no frame: it runs off the screen on the left and melts into the dashboard's own
        // colour on the right, under the car. So the car stands a little left of the middle.
        cx = flip ? w * 0.53f - under / 2 : w * 0.47f + under / 2;
        s = Math.min(w * 0.578f / CarArt.RW, availH * 0.46f / CarArt.RH);
        yG = bottom - availH * 0.115f;
        hY = top + availH * 0.464f;           // horizon: room above it for the speed
        skyH = hY - top;
        D = yG - hY;
        L = 225f * s;
        carL = cx - CarArt.RW / 2f * s;
        carT = yG - CarArt.R_GROUND * s;
        zNear = D / Math.max(1f, h - hY) * 0.98f;   // the road runs off the bottom of the view
        glowR = 40f * s;
        fadeL = flip ? w * 0.436f : w * 0.564f;
        fade.setShader(new LinearGradient(fadeL, 0, w * (flip ? 0.03f : 0.97f), 0, bg & 0x00FFFFFF, bg, Shader.TileMode.CLAMP));

        // lane paint and road edges fade in out of the haze
        Shader fadeIn = new LinearGradient(0, hY, 0, hY + D * 0.35f, 0x00FFFFFF, 0xFFFFFFFF, Shader.TileMode.CLAMP);
        lane.setShader(fadeIn);
        edge.setShader(fadeIn);
        quadPath(roadPath, -ROAD_X, ROAD_X, -ROAD_X, ROAD_X, zNear, Z_FAR);
        edgePath.reset();
        for (float x : new float[]{-EDGE_X, EDGE_X}) addQuad(edgePath, x - EDGE_W, x + EDGE_W, x - EDGE_W, x + EDGE_W, zNear, Z_FAR);

        groundD.setShader(new LinearGradient(0, hY, 0, bottom, HORIZON_D, GROUND_D, Shader.TileMode.CLAMP));
        groundN.setShader(new LinearGradient(0, hY, 0, bottom, HORIZON_N, GROUND_N, Shader.TileMode.CLAMP));
        roadD.setShader(new LinearGradient(0, hY, 0, bottom, new int[]{HORIZON_D, ROAD_D, 0xFF8291A3}, new float[]{0f, 0.3f, 1f}, Shader.TileMode.CLAMP));
        roadN.setShader(new LinearGradient(0, hY, 0, bottom, new int[]{HORIZON_N, ROAD_N, 0xFF222D45}, new float[]{0f, 0.3f, 1f}, Shader.TileMode.CLAMP));
        float hz = hY + D * 0.16f;
        hazeD.setShader(new LinearGradient(0, hY - 2, 0, hz, HORIZON_D, HORIZON_D & 0x00FFFFFF, Shader.TileMode.CLAMP));
        hazeN.setShader(new LinearGradient(0, hY - 2, 0, hz, HORIZON_N, HORIZON_N & 0x00FFFFFF, Shader.TileMode.CLAMP));
        float[] at = {0f, 0.55f, 1f};
        fogD.setShader(new LinearGradient(0, top, 0, hY + D * 0.7f, new int[]{FOG_D & 0x33FFFFFF, FOG_D, FOG_D & 0x00FFFFFF}, at, Shader.TileMode.CLAMP));
        fogN.setShader(new LinearGradient(0, top, 0, hY + D * 0.7f, new int[]{FOG_N & 0x33FFFFFF, FOG_N, FOG_N & 0x00FFFFFF}, at, Shader.TileMode.CLAMP));
        dusk.setShader(new LinearGradient(0, hY - skyH * 0.75f, 0, hY + 2, new int[]{0x00FF7A3C, 0x99FF8A4A, 0xFFFFB067},
                new float[]{0f, 0.65f, 1f}, Shader.TileMode.CLAMP));

        // night: the headlights' pool of light on the road ahead of the car
        quadPath(beamPath, -0.7f, 0.7f, -1.9f, 1.9f, 1.8f, 10f);
        beam.setShader(new LinearGradient(0, sy(1.8f), 0, sy(10f), 0x60E8F2FF, 0x00E8F2FF, Shader.TileMode.CLAMP));

        tailGlow.setShader(new RadialGradient(0, 0, glowR, new int[]{0xFFFF3B3B, 0x88FF2020, 0x00FF2020},
                new float[]{0f, 0.4f, 1f}, Shader.TileMode.CLAMP));
        roadRed.setShader(new RadialGradient(0, 0, glowR, new int[]{0x99FF2A2A, 0x33FF2020, 0x00FF2020},
                new float[]{0f, 0.45f, 1f}, Shader.TileMode.CLAMP));

        star.setStyle(Paint.Style.STROKE);
        star.setStrokeCap(Paint.Cap.ROUND);
        star.setColor(0xFFFFFFFF);
        star.setStrokeWidth(Math.max(1.5f, 1.7f * dens));
        shoot.setStrokeCap(Paint.Cap.ROUND);
        shoot.setColor(0xFFFFFFFF);

        groundY = (int) hY - 1;
        groundDay = groundNight = null;
        buildSky();
        return s;
    }

    boolean fadeBottom;
    Bitmap groundDay, groundNight;
    int groundY;

    /** The still part of the road. Kept as a picture, a frame of it is one plain copy. */
    Bitmap ground(boolean night) {
        Bitmap b = night ? groundNight : groundDay;
        if (b != null) return b;
        b = Bitmap.createBitmap(Math.max(1, Math.round(w)), Math.max(1, Math.round(h) - groundY), Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        c.translate(0, -groundY);
        c.drawRect(0, groundY, w, h, night ? groundN : groundD);
        c.drawPath(roadPath, night ? roadN : roadD);
        edge.setAlpha(night ? 130 : 200);
        c.drawPath(edgePath, edge);
        c.drawRect(0, hY, w, hY + D * 0.16f, night ? hazeN : hazeD);
        if (fadeBottom) {
            Paint p = new Paint();
            p.setShader(new LinearGradient(0, h - D * 0.28f, 0, h, bg & 0x00FFFFFF, bg, Shader.TileMode.CLAMP));
            c.drawRect(0, h - D * 0.28f, w, h, p);
        }
        b.setHasAlpha(false);      // nothing shines through: the screen chip copies it instead of blending it
        b.prepareToDraw();
        if (night) groundNight = b; else groundDay = b;
        return b;
    }

    float rnd() {                                  // tiny deterministic PRNG (same sky every time)
        seed = seed * 1103515245 + 12345;
        return ((seed >>> 8) & 0xFFFF) / 65535f;
    }

    /** Paint the sky layers once per size. */
    void buildSky() {
        int sw = Math.max(1, Math.round(w)), sh = Math.max(1, Math.round(skyH + 4));
        sunX = moonX = w * (flip ? 0.40f : 0.60f);
        if (skyDay != null && sw == skyW && sh == skyHt) return;
        skyW = sw; skyHt = sh;
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        float t0 = top;                                     // sky bitmaps are drawn at y = top

        skyDay = Bitmap.createBitmap(sw, sh, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(skyDay);
        p.setShader(new LinearGradient(0, 0, 0, sh, new int[]{SKY_TOP_D, SKY_MID_D, HORIZON_D}, new float[]{0f, 0.68f, 1f}, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, sw, sh, p);

        skyNight = Bitmap.createBitmap(sw, sh, Bitmap.Config.ARGB_8888);
        c = new Canvas(skyNight);
        p.setShader(new LinearGradient(0, 0, 0, sh, new int[]{SKY_TOP_N, SKY_MID_N, GLOW_N}, new float[]{0f, 0.68f, 1f}, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, sw, sh, p);
        p.setShader(null);
        // faint stars, baked in (the bright ones twinkle on top, per frame)
        seed = 7;
        for (int i = 0; i < 90; i++) {
            float x = rnd() * sw, y = rnd() * sh * 0.92f, b = rnd();
            p.setColor(0xFFFFFFFF);
            p.setAlpha((int) (40 + 120 * b * (1f - y / sh)));
            c.drawCircle(x, y, (0.5f + 0.7f * b) * dens, p);
        }
        for (int g = 0; g < 3; g++) {
            float[] pts = new float[2 * 9];
            for (int i = 0; i < 9; i++) {
                pts[2 * i] = 8 * dens + rnd() * (sw - 16 * dens);
                pts[2 * i + 1] = t0 + 4 * dens + rnd() * sh * 0.72f;
            }
            twinkle[g] = pts;
        }

        // sun: white-hot disc in a big warm glow
        sunR = Math.max(6f, skyH * 0.07f);
        float sg = skyH * 0.6f;
        sun = Bitmap.createBitmap(Math.round(sg * 2), Math.round(sg * 2), Bitmap.Config.ARGB_8888);
        c = new Canvas(sun);
        p.setShader(new RadialGradient(sg, sg, sg, new int[]{0xCCFFF6D6, 0x55FFE9A8, 0x14FFE0A0, 0x00FFE0A0},
                new float[]{0f, sunR * 1.6f / sg, 0.55f, 1f}, Shader.TileMode.CLAMP));
        c.drawCircle(sg, sg, sg, p);
        p.setShader(new RadialGradient(sg - sunR * 0.25f, sg - sunR * 0.25f, sunR, new int[]{0xFFFFFFFF, 0xFFFFF7DC, 0xFFFFE9A6},
                new float[]{0f, 0.6f, 1f}, Shader.TileMode.CLAMP));
        c.drawCircle(sg, sg, sunR, p);
        sun.prepareToDraw();

        // moon: crescent with a soft glow, faint earthshine on the dark side, a few craters
        moonR = Math.max(5f, skyH * 0.062f);
        float mg = skyH * 0.36f;
        moon = Bitmap.createBitmap(Math.round(mg * 2), Math.round(mg * 2), Bitmap.Config.ARGB_8888);
        c = new Canvas(moon);
        p.setShader(new RadialGradient(mg, mg, mg, new int[]{0x55C8D8FF, 0x18A8C0FF, 0x00A8C0FF},
                new float[]{moonR / mg, 0.45f, 1f}, Shader.TileMode.CLAMP));
        c.drawCircle(mg, mg, mg, p);
        p.setShader(null);
        p.setColor(0x26C9D4E8);
        c.drawCircle(mg, mg, moonR, p);                                     // earthshine
        Path disc = new Path(), bite = new Path();
        disc.addCircle(mg, mg, moonR, Path.Direction.CW);
        bite.addCircle(mg + moonR * 0.55f, mg - moonR * 0.18f, moonR * 0.92f, Path.Direction.CW);
        disc.op(bite, Path.Op.DIFFERENCE);
        p.setShader(new LinearGradient(mg - moonR, mg - moonR, mg + moonR, mg + moonR, 0xFFFFFDF4, 0xFFE2DDCB, Shader.TileMode.CLAMP));
        c.drawPath(disc, p);
        p.setShader(null);
        p.setColor(0x22887F66);
        c.save();
        c.clipPath(disc);
        c.drawCircle(mg - moonR * 0.45f, mg - moonR * 0.25f, moonR * 0.16f, p);
        c.drawCircle(mg - moonR * 0.6f, mg + moonR * 0.3f, moonR * 0.11f, p);
        c.drawCircle(mg - moonR * 0.2f, mg + moonR * 0.62f, moonR * 0.09f, p);
        c.restore();
        moon.prepareToDraw();

        // clouds: a few puffs with a clean edge and a shaded underside, painted once, then just slid across
        clouds = Bitmap.createBitmap(sw, Math.max(1, Math.round(sh * 0.75f)), Bitmap.Config.ARGB_8888);
        c = new Canvas(clouds);
        seed = 99;
        for (int i = 0; i < 4; i++) {
            float ccx = sw * (0.12f + 0.25f * i + 0.06f * rnd()), ccy = clouds.getHeight() * (0.3f + 0.4f * rnd());
            float sc = skyH * (0.055f + 0.03f * rnd()), flat = ccy + sc * 0.62f;
            Path puff = new Path(), one = new Path();
            puff.addRoundRect(ccx - sc * 2.45f, flat - sc * 0.95f, ccx + sc * 2.45f, flat, sc * 0.47f, sc * 0.47f, Path.Direction.CW);
            float[] px = {-1.45f, -0.55f, 0.5f, 1.4f}, up = {0.62f, 1.05f, 0.85f, 0.5f}, pr = {0.62f, 0.9f, 0.78f, 0.55f};
            for (int m = 0; m < 4; m++) {
                one.reset();
                one.addCircle(ccx + px[m] * sc, flat - up[m] * sc, pr[m] * sc, Path.Direction.CW);
                puff.op(one, Path.Op.UNION);
            }
            c.save();
            c.clipRect(0, 0, sw, flat);
            p.setShader(new LinearGradient(0, flat - sc * 1.95f, 0, flat, new int[]{0xFFFFFFFF, 0xFFFFFFFF, 0xFFD5E2EF}, new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP));
            c.drawPath(puff, p);
            c.restore();
        }
        p.setShader(null);
        clouds.prepareToDraw();
        skyDay.setHasAlpha(false);
        skyNight.setHasAlpha(false);
        skyDay.prepareToDraw();
        skyNight.prepareToDraw();

        sunY = top + skyH * 0.52f;
        moonY = top + skyH * 0.42f;
    }

    void quadPath(Path p, float xa0, float xa1, float xb0, float xb1, float z0, float z1) {
        p.reset();
        addQuad(p, xa0, xa1, xb0, xb1, z0, z1);
    }

    /** Ground quad: x range [xa0,xa1] at z0, [xb0,xb1] at z1. */
    void addQuad(Path p, float xa0, float xa1, float xb0, float xb1, float z0, float z1) {
        float y0 = sy(z0), y1 = sy(z1);
        p.moveTo(sx(xa0, z0), y0);
        p.lineTo(sx(xa1, z0), y0);
        p.lineTo(sx(xb1, z1), y1);
        p.lineTo(sx(xb0, z1), y1);
        p.close();
    }

    static int mix(int a, int b, float t) {
        int r = (int) (((a >> 16) & 255) + (((b >> 16) & 255) - ((a >> 16) & 255)) * t);
        int g = (int) (((a >> 8) & 255) + (((b >> 8) & 255) - ((a >> 8) & 255)) * t);
        int bl = (int) ((a & 255) + ((b & 255) - (a & 255)) * t);
        return 0xFF000000 | (r << 16) | (g << 8) | bl;
    }

    /** Deterministic block height for block number k (0..BLOCKS-1). */
    static float blockH(int k, int side) {
        int x = (k * 73 + side * 151 + 17) * 0x9E3779B1;
        x ^= x >>> 15;
        float r = ((x >>> 8) & 0xFFFF) / 65535f;
        return 1.0f + 2.0f * r;
    }

    static int hash(int k, int side, int band) {
        int x = (k * 131 + side * 977 + band * 7919 + 3) * 0x9E3779B1;
        return (x ^ (x >>> 15)) >>> 8;
    }

    void drawBlocks(Canvas c, float blkOff, float n) {
        int fogCol = mix(HORIZON_D, HORIZON_N, n);
        int faceCol = mix(FACE_D, FACE_N, n), frontCol = mix(FRONT_D, FRONT_N, n);
        int kMax = (int) Math.floor((Z_BLOCK + blkOff) / BLOCK_P);   // beyond that the haze has swallowed them
        int kMin = (int) Math.ceil((zNear - BLOCK_L + blkOff) / BLOCK_P);
        for (int k = kMax; k >= kMin; k--) {               // far to near: near blocks cover far ones
            float z0 = k * BLOCK_P - blkOff, z1 = z0 + BLOCK_L;
            if (z1 <= zNear) continue;
            float zc0 = Math.max(z0, zNear);
            float fog = Math.min(1f, Math.max(0f, (z0 - 4f) / (Z_BLOCK - 4f)));
            fog = (float) Math.sqrt(fog);
            if (fog >= 0.995f) continue;
            int idx = ((k % (int) BLOCKS) + (int) BLOCKS) % (int) BLOCKS;
            for (int side = -1; side <= 1; side += 2) {
                float yTop = blockH(idx, side);
                float xi = side * BLOCK_X, xo = side * BLOCK_X2;
                face.setColor(mix(faceCol, fogCol, fog));
                if (RECT_QUADS && drawFaceRects(c, idx, side, xi, yTop, z0, zc0, z1, fog, n, faceCol, fogCol)) {
                    if (z0 > zNear) {
                        face.setColor(mix(frontCol, fogCol, fog));
                        float l = sx(Math.min(xi, xo), z0), r = sx(Math.max(xi, xo), z0);
                        c.drawRect(l, syH(yTop, z0), r, sy(z0), face);
                    }
                    continue;
                }
                q.rewind();
                q.moveTo(sx(xi, zc0), sy(zc0));
                q.lineTo(sx(xi, zc0), syH(yTop, zc0));
                q.lineTo(sx(xi, z1), syH(yTop, z1));
                q.lineTo(sx(xi, z1), sy(z1));
                q.close();
                c.drawPath(q, face);
                // window rows on the road-facing wall: blue glass by day, some warmly lit at night
                if (fog < 0.85f) {
                    float wz0 = Math.max(zc0, z0 + 0.25f), wz1 = z1 - 0.25f;
                    if (wz1 > wz0) {
                        for (int b = 0; b < 5; b++) {
                            float y0 = 0.42f + b * 0.5f, y1 = y0 + 0.2f;
                            if (y1 > yTop - 0.2f) break;
                            int hsh = hash(idx, side, b);
                            float litA = (hsh & 3) != 0 ? n : 0.12f * n;          // 3 in 4 rows lit at night
                            float dayA = 1f - n;
                            int col = mix(mix(WIN_D, faceCol, 0.35f), WIN_N, n * ((hsh & 3) != 0 ? 1f : 0.15f));
                            face.setColor(mix(col, fogCol, fog * (1f - 0.55f * litA)));
                            face.setAlpha((int) (255 * Math.min(1f, 0.55f * dayA + 0.9f * litA)));
                            q.rewind();
                            q.moveTo(sx(xi, wz0), syH(y0, wz0));
                            q.lineTo(sx(xi, wz0), syH(y1, wz0));
                            q.lineTo(sx(xi, wz1), syH(y1, wz1));
                            q.lineTo(sx(xi, wz1), syH(y0, wz1));
                            q.close();
                            c.drawPath(q, face);
                        }
                        face.setAlpha(255);
                    }
                }
                if (z0 > zNear) {
                    face.setColor(mix(frontCol, fogCol, fog));
                    float l = sx(Math.min(xi, xo), z0), r = sx(Math.max(xi, xo), z0);
                    c.drawRect(l, syH(yTop, z0), r, sy(z0), face);
                }
            }
        }
    }

    /**
     * The road-facing wall of a block and its window rows, as rectangles in the wall's own
     * coordinates under one perspective matrix (see RECT_QUADS).
     * @return false if the wall is too thin to map (the caller falls back to a path)
     */
    boolean drawFaceRects(Canvas c, int idx, int side, float xi, float yTop, float z0, float zc0, float z1,
                          float fog, float n, int faceCol, int fogCol) {
        float xn = sx(xi, zc0), xf = sx(xi, z1);
        int sv = c.save();
        // wall-local: u along the road (near edge u = 0), v down from the roof line (v = 0) to the ground
        if (!quadMatrix(c, xn, syH(yTop, zc0), xf, syH(yTop, z1), xf, sy(z1), xn, sy(zc0))) {
            c.restoreToCount(sv);
            return false;
        }
        c.drawRect(0, 0, qw, qh, face);
        if (fog < 0.85f) {
            float wz0 = Math.max(zc0, z0 + 0.25f), wz1 = z1 - 0.25f;
            if (wz1 > wz0) {
                float ku = qw / (z1 - zc0), kv = qh / yTop;
                float u0 = (wz0 - zc0) * ku, u1 = (wz1 - zc0) * ku;
                for (int b = 0; b < 5; b++) {
                    float y0 = 0.42f + b * 0.5f, y1 = y0 + 0.2f;
                    if (y1 > yTop - 0.2f) break;
                    int hsh = hash(idx, side, b);
                    float litA = (hsh & 3) != 0 ? n : 0.12f * n;          // 3 in 4 rows lit at night
                    float dayA = 1f - n;
                    int col = mix(mix(WIN_D, faceCol, 0.35f), WIN_N, n * ((hsh & 3) != 0 ? 1f : 0.15f));
                    face.setColor(mix(col, fogCol, fog * (1f - 0.55f * litA)));
                    face.setAlpha((int) (255 * Math.min(1f, 0.55f * dayA + 0.9f * litA)));
                    c.drawRect(u0, (yTop - y1) * kv, u1, (yTop - y0) * kv, face);
                }
                face.setAlpha(255);
            }
        }
        c.restoreToCount(sv);
        return true;
    }

    /**
     * Concat the perspective map that takes the rectangle (0,0)-(qw,qh) exactly onto the quad
     * tl, tr, br, bl. qw / qh are the quad's own size on screen, so one local unit is about a pixel
     * and the renderer's edge anti-aliasing stays about a pixel wide.
     */
    boolean quadMatrix(Canvas c, float tlx, float tly, float trx, float tr_y, float brx, float bry, float blx, float bly) {
        float minX = Math.min(Math.min(tlx, trx), Math.min(brx, blx)), maxX = Math.max(Math.max(tlx, trx), Math.max(brx, blx));
        float minY = Math.min(Math.min(tly, tr_y), Math.min(bry, bly)), maxY = Math.max(Math.max(tly, tr_y), Math.max(bry, bly));
        if (maxX - minX < 0.5f || maxY - minY < 0.5f) return false;
        qw = Math.max(1f, maxX - minX);
        qh = Math.max(1f, maxY - minY);
        qs[0] = 0;  qs[1] = 0;  qs[2] = qw; qs[3] = 0;  qs[4] = qw; qs[5] = qh; qs[6] = 0;  qs[7] = qh;
        qd[0] = tlx; qd[1] = tly; qd[2] = trx; qd[3] = tr_y; qd[4] = brx; qd[5] = bry; qd[6] = blx; qd[7] = bly;
        if (!qm.setPolyToPoly(qs, 0, qd, 0, 4)) return false;
        c.concat(qm);
        return true;
    }

    void drawDashes(Canvas c, float dashOff, int alpha) {
        if (RECT_QUADS) { drawDashRects(c, dashOff, alpha); return; }
        lane.setAlpha(alpha);
        int kMax = (int) Math.floor((Z_DASH + dashOff) / DASH_P);
        int kMin = (int) Math.ceil((zNear - DASH_L + dashOff) / DASH_P);
        // one small convex quad per dash: the GPU's fast path for convex shapes, nothing to triangulate
        for (int k = kMin; k <= kMax; k++) {
            float z0 = Math.max(zNear, k * DASH_P - dashOff), z1 = k * DASH_P - dashOff + DASH_L;
            if (z1 <= z0) continue;
            for (int side = -1; side <= 1; side += 2) {
                float x = side * LANE_X;
                q.rewind();
                addQuad(q, x - DASH_W, x + DASH_W, x - DASH_W, x + DASH_W, z0, z1);
                c.drawPath(q, lane);
            }
        }
    }

    /** Dashes as rectangles under a perspective matrix each (see RECT_QUADS). */
    void drawDashRects(Canvas c, float dashOff, int alpha) {
        dash.setColor(0xFFFFFFFF);
        float fadeH = D * 0.35f;                  // same fade out of the haze as the lane shader
        int kMax = (int) Math.floor((Z_DASH + dashOff) / DASH_P);
        int kMin = (int) Math.ceil((zNear - DASH_L + dashOff) / DASH_P);
        for (int k = kMin; k <= kMax; k++) {
            float z0 = Math.max(zNear, k * DASH_P - dashOff), z1 = k * DASH_P - dashOff + DASH_L;
            if (z1 <= z0) continue;
            float yN = sy(z0), yF = sy(z1);
            float fade = Math.min(1f, Math.max(0f, ((yN + yF) / 2f - hY) / fadeH));
            int a = (int) (alpha * fade);
            if (a < 2) continue;
            dash.setAlpha(a);
            for (int side = -1; side <= 1; side += 2) {
                float x = side * LANE_X;
                int sv = c.save();
                if (quadMatrix(c, sx(x - DASH_W, z1), yF, sx(x + DASH_W, z1), yF, sx(x + DASH_W, z0), yN, sx(x - DASH_W, z0), yN)) {
                    c.drawRect(0, 0, qw, qh, dash);
                }
                c.restoreToCount(sv);
            }
        }
    }

    static void glow(Canvas c, float x, float y, float sxk, float syk, float r, Paint p) {
        int sv = c.save();
        c.translate(x, y);
        c.scale(sxk, syk);
        c.drawCircle(0, 0, r, p);
        c.restoreToCount(sv);
    }

    static float smooth(float a, float b, float t) {
        t = Math.max(0f, Math.min(1f, (t - a) / (b - a)));
        return t * t * (3 - 2 * t);
    }

    /** Stars are out: the sky view keeps a gentle twinkle going. */
    boolean starsVisible(float n) { return gloom < 0.5f && smooth(0.55f, 1f, n) > 0.01f; }

    /** A shooting star is flying (or about to): the sky view draws at full rate for it. */
    boolean shooting(long now) { return shootAt >= 0 || (nextShoot >= 0 && nextShoot - now < 100); }

    void drawSky(Canvas c, float n, long now) {
        if (skyDay == null) return;
        // sky: day gradient, night gradient on top as it gets dark
        if (n < 0.999f) { bmp.setAlpha(255); c.drawBitmap(skyDay, 0, top, bmp); }
        if (n > 0.001f) { bmp.setAlpha((int) (255 * n)); c.drawBitmap(skyNight, 0, top, bmp); }
        bmp.setAlpha(255);
        // twinkling stars + the odd shooting star
        float sa = smooth(0.55f, 1f, n);
        if (sa > 0.01f && gloom < 0.5f) {
            float t = now / 1000f;
            for (int g = 0; g < 3; g++) {
                float tw = 0.55f + 0.45f * (float) Math.sin(t * (1.7f + 0.6f * g) + g * 2.1f);
                star.setAlpha((int) (255 * sa * tw));
                c.drawPoints(twinkle[g], star);
            }
            drawShootingStar(c, now, sa);
        }
        // the sun sets in the first half of the change, the moon rises in the second
        float set = smooth(0f, 0.6f, n), rise = 1f - smooth(0.45f, 1f, n);
        if (set < 1f) {
            float y = sunY + (hY + sunR * 1.5f - sunY) * set;
            bmp.setAlpha((int) (255 * (1f - 0.4f * set)));
            c.drawBitmap(sun, sunX - sun.getWidth() / 2f, y - sun.getHeight() / 2f, bmp);
        }
        if (rise < 1f) {
            float y = moonY + (hY + moonR * 1.6f - moonY) * rise;
            bmp.setAlpha((int) (255 * (1f - 0.5f * rise)));
            c.drawBitmap(moon, moonX - moon.getWidth() / 2f, y - moon.getHeight() / 2f, bmp);
        }
        // (the clouds are a separate sliding layer: SkyView)
        // sunset / sunrise glow on the horizon while the change happens
        float dk = (float) Math.sin(Math.PI * Math.max(0f, Math.min(1f, n)));
        if (dk > 0.01f) {
            dusk.setAlpha((int) (210 * dk));
            c.drawRect(0, top, w, hY + 2, dusk);
        }
        if (gloom > 0.01f) {                               // a closed sky over the sun, the moon and the stars
            if (n < 0.999f) { fill.setColor(GLOOM_D); fill.setAlpha((int) (235 * gloom * (1f - n))); c.drawRect(0, top, w, hY + 2, fill); }
            if (n > 0.001f) { fill.setColor(GLOOM_N); fill.setAlpha((int) (235 * gloom * n)); c.drawRect(0, top, w, hY + 2, fill); }
            fill.setAlpha(255);
        }
    }

    void drawShootingStar(Canvas c, long now, float sa) {
        if (nextShoot < 0) nextShoot = now + 4000 + (long) (rnd() * 9000);
        if (shootAt < 0 && now >= nextShoot) {
            shootAt = now;
            shX = w * (0.15f + 0.6f * rnd());
            shY = top + skyH * (0.1f + 0.3f * rnd());
            shDx = w * 0.22f * (rnd() < 0.5f ? -1 : 1);
            shDy = skyH * 0.28f;
        }
        if (shootAt < 0) return;
        float t = (now - shootAt) / 900f;
        if (t > 1f) { shootAt = -1; nextShoot = now + 9000 + (long) (rnd() * 14000); return; }
        float a = (float) Math.sin(Math.PI * t) * sa;
        float hx = shX + shDx * t, hy = shY + shDy * t;
        for (int i = 0; i < 6; i++) {                       // tail: segments fading away from the head
            float f0 = i / 6f * 0.35f, f1 = (i + 1) / 6f * 0.35f;
            shoot.setAlpha((int) (255 * a * (1f - i / 6f)));
            shoot.setStrokeWidth(Math.max(1f, (1.8f - i * 0.22f) * dens));
            c.drawLine(hx - shDx * f0, hy - shDy * f0, hx - shDx * f1, hy - shDy * f1, shoot);
        }
    }

    /**
     * @param n     0 = day .. 1 = night (animated across sunset / sunrise)
     * @param lamp  tail lamp intensity 0..1 (night running ~0.5, braking 1)
     * @param halo  bloom around the tail lamps 0..1
     * @param brake road reflection 0..1
     * @param pop   brake "pop" 0..1 (just pressed)
     * @param appear start-up fade/rise 0..1
     */
    void draw(Canvas c, long now, float n, Bitmap car, Bitmap oldCar, float swapT, Bitmap tail, int pad, CarArt.RearSpec sp,
              float dashOff, float blkOff, float moveT, float head, float lamp, float halo, float brake, float pop, float appear) {
        // the sky is drawn underneath by SkyView; this view leaves it transparent

        // ground, road, edge lines and haze never move: one picture each for day and night, painted once
        if (n < 0.999f) { bmp.setAlpha(255); c.drawBitmap(ground(false), 0, groundY, bmp); }
        if (n > 0.001f) { bmp.setAlpha((int) (255 * n)); c.drawBitmap(ground(true), 0, groundY, bmp); }
        drawDashes(c, dashOff, (int) ((175 + 60 * moveT) * (1f - 0.3f * n)));
        drawBlocks(c, blkOff, n);
        if (fog > 0.01f) {
            if (n < 0.999f) { fogD.setAlpha((int) (255 * fog * (1f - n))); c.drawRect(0, top, w, hY + D * 0.7f, fogD); }
            if (n > 0.001f) { fogN.setAlpha((int) (255 * fog * n)); c.drawRect(0, top, w, hY + D * 0.7f, fogN); }
        }
        if (fall > 0.01f && falling > 0.01f) drawFall(c, now, fall * falling, n);
        c.drawRect(flip ? 0 : fadeL, 0, flip ? fadeL : w, h, fade);

        if (head > 0.01f) {
            beam.setAlpha((int) (255 * Math.min(1f, head * head) * (0.7f + 0.3f * moveT) * appear));
            c.drawPath(beamPath, beam);
        }

        // car: rises in at start-up; the rear lifts a touch when the brakes bite
        float dy = (1f - appear) * 46f * s - pop * 2.6f * s;
        // whole pixels: a bitmap placed between pixels gets resampled and looks soft
        float x = Math.round(carL) - pad, y = Math.round(carT) - pad + dy;
        if (oldCar != null && swapT < 1f) {
            bmp.setAlpha((int) (255 * appear * (1f - swapT * swapT)));
            c.drawBitmap(oldCar, x, y, bmp);
            bmp.setAlpha((int) (255 * appear * swapT));
        } else {
            bmp.setAlpha((int) (255 * appear));
        }
        if (car != null) c.drawBitmap(car, x, y, bmp);
        float litK = appear * ((oldCar == null || swapT >= 1f) ? 1f : swapT);

        if (lamp > 0.01f && tail != null) {
            bmp.setAlpha((int) (Math.min(1f, lamp) * 255 * litK));
            c.drawBitmap(tail, x, Math.round(carT) + Math.round(sp.bandY0 * s) + dy, bmp);
        }
        bmp.setAlpha(255);
        if (halo > 0.01f) {
            float a = Math.min(1f, halo) * appear;
            float r = 0.85f + 0.25f * Math.min(1f, halo) + 0.3f * pop;
            tailGlow.setAlpha((int) (255 * a));
            float lx = carL + sp.lampLX * s, ly = carT + sp.lampLY * s + dy;
            float rx = carL + sp.lampRX * s, ry = carT + sp.lampRY * s + dy;
            glow(c, lx + 6 * s, ly, r * 0.9f, r * 0.5f, glowR, tailGlow);  // flat bloom round both ends of the bar
            glow(c, rx - 6 * s, ry, r * 0.9f, r * 0.5f, glowR, tailGlow);
            tailGlow.setAlpha((int) (150 * a));
            glow(c, (lx + rx) / 2f, (ly + ry) / 2f, (rx - lx) / 2f / glowR * r * 1.15f, r * 0.3f, glowR, tailGlow); // along the bar
        }
        if (brake > 0.01f) {
            float a = Math.min(1f, brake) * appear;
            roadRed.setAlpha((int) (255 * a * (0.55f + 0.35f * n)));
            glow(c, cx, yG + 4f * s, 3.4f, 0.32f, glowR, roadRed);
        }

    }
}
