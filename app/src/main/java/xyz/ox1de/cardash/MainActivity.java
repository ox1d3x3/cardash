package xyz.ox1de.cardash;

import android.Manifest;
import android.app.Activity;
import android.app.ActivityManager;
import android.app.AlertDialog;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.media.AudioManager;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.text.TextUtils;
import android.text.format.DateFormat;
import android.util.TypedValue;
import android.view.Choreographer;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.widget.BaseAdapter;
import android.widget.FrameLayout;
import android.widget.GridView;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import java.text.Collator;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

public class MainActivity extends Activity {

    static final String AIMP = "com.aimp.player";
    static final int SLOTS = 6;

    // index 0 = Auto: white car on the dark theme, black car on the light theme
    static final String[] CAR_COLOR_NAMES = {"Auto (white at night, black by day)", "White", "Silver", "Grey", "Black", "Red", "Blue", "Teal", "Orange", "Beige",
            "Champagne", "Bronze", "Yellow", "Burgundy", "Midnight", "Sky", "Forest", "Purple"};
    static final int[] CAR_COLORS = {0, 0xFFF4F5F7, 0xFFC4C8CE, 0xFF70757D, 0xFF2C2F35, 0xFFC2242C, 0xFF2E5BB8, 0xFF1E8C93, 0xFFE0702A, 0xFFCBB896,
            0xFFD9CBA8, 0xFF8A6242, 0xFFE8B923, 0xFF8E2036, 0xFF27437E, 0xFF6FA8D6, 0xFF2C6B4A, 0xFF6E48A3};
    static final String[] CAR_STYLE_NAMES = {"Hatchback", "Sedan"};
    static final String[] THEME_NAMES = {"Auto: light 5 am – 6 pm", "Auto: real sunrise / sunset (GPS)", "Always dark", "Always light"};
    static final int[] ALERTS = {0, 40, 50, 60, 70, 80, 90, 100, 110, 120, 130};

    final Handler ui = new Handler(Looper.getMainLooper());
    /** Background work (app icons, badge import, …) at background priority: never steals CPU from an animation. */
    final ExecutorService bg = lowPriority("cardash-bg");
    /** The internet, which can take half a minute: apart, so nothing on the screen has to wait for it. */
    final ExecutorService net = lowPriority("cardash-net");

    SharedPreferences sp;
    PackageManager pm;
    AudioManager am;
    LocationManager lm;
    MediaSessionManager msm;
    ConnectivityManager cm;
    ComponentName listenerCn;

    TextView speedTv, unitTv, gpsTv, headingTv, clockTv, dateTv;
    TextView appTv, titleTv, artistTv, posTv, durTv, volTxt;
    ImageView artIv, wifiIv;
    IslandView island;
    CarLink car;
    Unit unit;
    Pages pages;
    FrameLayout page;
    View carBox, carCard, statusBox, dateBox;
    TextView carLine, carNote;
    LinearLayout carTiles;
    ImageButton playBtn, muteBtn;
    ProgressBar prog;
    SeekBar volBar;
    LinearLayout content, drivePanel, rightCol, dock;
    LinearLayout drawer;
    GridView grid;
    DriveView drive;
    View volCard, speedBox, mediaCard, prevBtn, nextBtn;
    Look look;
    Booster booster;
    Updater updater;
    TextView updChip;
    AlertDialog updDlg;
    boolean updManual, updInstallWhenReady;
    String updAutoTried;   // the release the parked auto-install already tried, so a cancel isn't retried every 30 s
    TextView ramTv;
    // optional: a music app's own widget in place of the music card
    android.appwidget.AppWidgetHost widgetHost;
    android.appwidget.AppWidgetManager awm;
    WidgetCard widgetCard;
    android.appwidget.AppWidgetHostView widgetView;
    int widgetW, widgetH;
    boolean widgetListening;

    void widgetListen(boolean on) {
        if (on == widgetListening) return;
        widgetListening = on;
        try { if (on) widgetHost.startListening(); else widgetHost.stopListening(); } catch (Exception ignored) { }
    }
    View greetBox;
    TextView greetLabel, greetName;
    boolean greetShown, greetWelcome, greetPendingWelcome;
    int greetMoving;
    float greetNamePx;
    long stoppedAt, saverAt, sleepGap = -1;
    ClockView saver;
    View mainView;
    boolean saverOn, swallowTouch;
    View camView, camBar;
    AspectFrame camFrame;
    android.view.SurfaceView camSurface;
    TextView camStatus, camInfo, camFront, camRear, camLive;
    DashCam cam;
    boolean camOpen, camRearOn, camHasFailed;
    boolean lastPlaying, lastMuteIcon, iconsInit, lastSkipBack;
    String trackKey;
    SimpleDateFormat clockFmt, dateFmt;
    String clockKey;

    final List<AppEntry> apps = new ArrayList<>();
    final Map<String, AppEntry> byPkg = new HashMap<>();
    final List<Runnable> afterLoad = new ArrayList<>();
    boolean appsLoaded, appsLoading, appsDirty;
    AppAdapter gridAdapter;

    MediaController ctl;
    Bitmap artBmp;
    long artSig;   // fingerprint of the picture on screen: players re-send the same art several times per track
    int artGen;
    /** Album art is scaled to the card's size and colour-picked here, never on the UI thread. */
    final ExecutorService artEx = lowPriority("art");

    static ExecutorService lowPriority(final String name) {
        // work that arrives after the shutdown is dropped: the usual answer, an exception, would close the app
        return new ThreadPoolExecutor(1, 1, 0, TimeUnit.SECONDS, new LinkedBlockingQueue<>(), r -> new Thread(() -> {
            android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND);
            r.run();
        }, name), new ThreadPoolExecutor.DiscardPolicy());
    }
    long duration;
    boolean needAccess, resumed, locating, draggingVol, receiversOn;
    long lastFix;
    float lastSpeed = -1;
    int iconPx;

    static class AppEntry {
        String pkg, label;
        Bitmap icon;
        boolean sys;
    }

    // ------------------------------------------------------------------ lifecycle

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        if (getSharedPreferences("cardash", MODE_PRIVATE).getBoolean("diagOn", false))
            Diag.start(this, getSharedPreferences("cardash", MODE_PRIVATE), getSharedPreferences("cardash", MODE_PRIVATE).getBoolean("boostRoot", false));
        long t0 = SystemClock.uptimeMillis();
        setContentView(R.layout.activity_main);

        sp = getSharedPreferences("cardash", MODE_PRIVATE);
        pm = getPackageManager();
        am = getSystemService(AudioManager.class);
        lm = getSystemService(LocationManager.class);
        msm = getSystemService(MediaSessionManager.class);
        cm = getSystemService(ConnectivityManager.class);
        listenerCn = new ComponentName(this, MediaListener.class);
        iconPx = dp(52); // exactly the drawer icon size: no per-frame bitmap scaling

        speedTv = findViewById(R.id.speed);
        unitTv = findViewById(R.id.unit);
        gpsTv = findViewById(R.id.gps);
        headingTv = findViewById(R.id.heading);
        clockTv = findViewById(R.id.clock);
        dateTv = findViewById(R.id.date);
        appTv = findViewById(R.id.mApp);
        titleTv = findViewById(R.id.title);
        artistTv = findViewById(R.id.artist);
        posTv = findViewById(R.id.pos);
        durTv = findViewById(R.id.dur);
        volTxt = findViewById(R.id.volTxt);
        artIv = findViewById(R.id.art);
        wifiIv = findViewById(R.id.wifi);
        playBtn = findViewById(R.id.play);
        muteBtn = findViewById(R.id.mute);
        prog = findViewById(R.id.prog);
        volBar = findViewById(R.id.vol);
        content = findViewById(R.id.content);
        drivePanel = findViewById(R.id.drivePanel);
        rightCol = findViewById(R.id.rightCol);
        dock = findViewById(R.id.dock);
        drawer = findViewById(R.id.drawer);
        grid = findViewById(R.id.grid);
        drive = findViewById(R.id.car);
        drive.setSky(findViewById(R.id.sky));
        volCard = findViewById(R.id.volCard);
        speedBox = findViewById(R.id.speedBox);
        mediaCard = findViewById(R.id.media);
        prevBtn = findViewById(R.id.prev);
        nextBtn = findViewById(R.id.next);
        ramTv = findViewById(R.id.ram);
        saver = findViewById(R.id.saver);
        mainView = findViewById(R.id.main);
        findViewById(R.id.root).setOnApplyWindowInsetsListener((v, in) -> { applyInsets(in); return in; });
        carBox = findViewById(R.id.carBox);
        wallIv = new ImageView(this);
        wallIv.setScaleType(ImageView.ScaleType.CENTER_CROP);
        wallIv.setAlpha(0f);
        wallIv.setVisibility(View.GONE);
        ((ViewGroup) carBox.getParent()).addView(wallIv, 1, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        statusBox = findViewById(R.id.status);
        dateBox = findViewById(R.id.dateBox);
        carCard = findViewById(R.id.carCard);
        carLine = findViewById(R.id.carLine);
        carNote = findViewById(R.id.carNote);
        carTiles = findViewById(R.id.carTiles);
        page = findViewById(R.id.page);
        island = findViewById(R.id.island);
        island.getLayoutParams().height = island.heightNeeded();
        island.host = new IslandHost();
        island.enabled = sp.getBoolean("island", true);
        unit = new Unit(this);
        ViewGroup over = (ViewGroup) island.getParent();
        over.addView(island.beat = new BeatView(this), over.indexOfChild(island) + 1, new FrameLayout.LayoutParams(1, 1));
        island.setMotion(islandMotion());
        camKey = new ImageButton(this);
        camKey.setImageResource(R.drawable.ic_cam);
        camKey.setScaleType(ImageView.ScaleType.FIT_CENTER);
        camKey.setContentDescription("Dash cam");
        camKey.setOnClickListener(v -> openCam());
        camKey.setOnLongClickListener(v -> { showCamSettings(); return true; });
        Anim.press(camKey, 0.88f);
        ((ViewGroup) statusBox.getParent()).addView(camKey, 1);
        pages = new Pages(this);
        // Android keeps a CarDash opened by its icon apart from the one that is the home screen. Two would fight over
        // the plug, the camera and the sound, so the earlier one goes
        MainActivity before = live;
        live = this;
        if (before != null && before != this) {
            before.car.stop();
            if (!before.isFinishing()) { Diag.log("life", "an earlier dashboard was still there: closed"); before.finishAndRemoveTask(); }
        }
        car = new CarLink(this, sp, ui, new CarLink.Listener() {
            private long all;
            @Override public void onCar() {
                long now = SystemClock.uptimeMillis();
                if (car.fast && now - all < 1000) { pages.sportChanged(); return; }        // the sport look is on top: the rest can wait
                all = now;
                tyreFeed.fromCar(car.values);
                renderCar();
                watchCar();
            }
            @Override public void onSpeed(float kmh, long at) { sportSpeed(kmh, at, Sport.PLUG); pages.sportChanged(); }
        });
        wheelKeys = Keys.load(sp.getString("wheelKeys", null));
        greetBox = findViewById(R.id.greet);
        greetLabel = findViewById(R.id.greetLabel);
        greetName = findViewById(R.id.greetName);
        widgetCard = findViewById(R.id.widgetCard);
        boards = Board.load(sp.getString("boards", null), sp.getBoolean("carCard", true));
        tripBox = new InfoCard(this);
        clockBox = new InfoCard(this);
        rightCol.addView(tripBox);
        rightCol.addView(clockBox);
        sign = new SignView(this);
        ((FrameLayout) findViewById(R.id.speedSlot)).addView(sign);
        sign.setOnClickListener(v -> pages.open(Pages.LIMITS));
        turnBox = new TurnView(this);
        ((LinearLayout) drivePanel).addView(turnBox, 1);
        turnBox.setOnClickListener(v -> fire(navOpen));
        weatherBox = new InfoCard(this);
        rightCol.addView(weatherBox);
        tyreBox = new TyreView(this);
        rightCol.addView(tyreBox);
        tyreBox.setOnClickListener(v -> pages.open(Pages.TYRES));
        weatherBox.setOnClickListener(v -> pages.open(Pages.WEATHER));
        for (View v : new View[]{tripBox, clockBox, weatherBox, tyreBox, carCard}) v.setOnLongClickListener(x -> { pages.open(Pages.BOARD); return true; });
        tripBox.setOnClickListener(v -> pages.open(Pages.TRIPS));
        clockBox.setOnClickListener(v -> showSaver(true));
        speedBox.setOnLongClickListener(v -> { pages.open(Pages.BOARD); return true; });
        applyOrientation(getResources().getConfiguration());
        refreshTheme(true); // before the first frame, so there is never a wrong-theme flash
        drive.welcome();    // car fades in, lamps flash once
        booster = new Booster(this, sp, ui, listenerCn, new BoostL());
        updChip = findViewById(R.id.updChip);
        updater = new Updater(this, sp, ui, this::onUpdateState);
        InstallReceiver.active = updater;
        updChip.setOnClickListener(v -> showUpdateDialog());
        styleUpdChip();
        Anim.press(updChip, 0.9f);
        String ver = updater.installedName(), lastVer = sp.getString("lastVer", null);
        if (lastVer != null && !lastVer.equals(ver)) ui.postDelayed(() -> toast("Updated to CarDash " + ver), 1500);
        if (!ver.equals(lastVer)) sp.edit().putString("lastVer", ver).apply();
        setupCam();
        greetBox.setOnClickListener(v -> { if (greetUser().isEmpty()) editGreetName(); else hideGreeting(true); });
        greetBox.setOnLongClickListener(v -> { editGreetName(); return true; });
        Anim.press(greetBox, 0.96f);
        // First start after install, or the first start since the head unit booted: "Welcome"
        if (Boot.isNew(this, sp, "greetBoot")) {
            Boot.mark(this, sp, "greetBoot");
            queueGreeting(true, b == null ? 650 : 200); // after the cards have risen in
        }
        ramTv.setOnClickListener(v -> manualClean());
        ramTv.setOnLongClickListener(v -> { showOptimizer(); return true; });
        dateTv.setOnLongClickListener(v -> { showSaver(true); return true; });
        ui.postDelayed(bootClean, 30_000); // after boot, once the head unit's own services have started
        maybeResumeMusic();
        speedTv.setFontFeatureSettings("tnum"); // fixed-width digits: no jitter as speed changes

        artIv.setClipToOutline(true);
        mediaCard.addOnLayoutChangeListener((v, l, t, r, bt, ol, ot, or, ob) -> {
            if (r - l != or - ol || bt - t != ob - ot) ui.post(this::sizeMediaButtons);
        });

        // touch feedback: everything you can press gives a little (GPU scale, no redraw)
        for (View v : new View[]{playBtn, prevBtn, nextBtn, muteBtn, ramTv}) if (v != null) Anim.press(v, 0.88f);
        mediaCard.setOnTouchListener(new Swipe(artIv, getResources().getDisplayMetrics().density, this::skip)); // swipe = next / previous
        widgetCard.onLongPress = this::showWidgetMenu;
        widgetCard.setClipToOutline(true); // the widget gets the card's rounded corners
        widgetCard.addOnLayoutChangeListener((v, l, t, r, bt, ol, ot, or, ob) -> sizeWidget());
        awm = android.appwidget.AppWidgetManager.getInstance(this);
        widgetHost = new android.appwidget.AppWidgetHost(getApplicationContext(), WIDGET_HOST_ID);
        restoreWidget();
        Anim.press(speedBox, 0.95f);
        Anim.press(carCard, 0.97f);
        Anim.press(tripBox, 0.97f);
        Anim.press(clockBox, 0.97f);
        Anim.press(weatherBox, 0.97f);
        Anim.press(tyreBox, 0.97f);
        carCard.setOnClickListener(v -> pages.open(cardPage));
        findViewById(R.id.keyBack).setOnClickListener(v -> navBack());
        findViewById(R.id.keyRecents).setOnClickListener(v -> showRecents());
        findViewById(R.id.keyMoon).setOnClickListener(v -> { hideDrawer(); showSaver(true); });
        findViewById(R.id.keyMore).setOnClickListener(v -> showKeysPanel());
        if (b == null) { // cold start: the dashboard rises in, card by card
            float d = dp(26);
            // the first frames after start-up are the heaviest (layout, first textures): let them pass
            // before anything moves, so the rise itself runs smooth on a slow unit
            Anim.rise(drivePanel, d, 140);
            Anim.rise(rightCol, d, 220);
            Anim.rise(dock, d, 300);
        }

        gridAdapter = new AppAdapter();
        grid.setAdapter(gridAdapter);
        grid.setOnItemClickListener((p, v, pos, id) -> {
            hideDrawer();
            launch(shownApps.get(pos).pkg);
        });
        grid.setOnItemLongClickListener((p, v, pos, id) -> {
            appMenu(shownApps.get(pos));
            return true;
        });

        playBtn.setOnClickListener(v -> playPause());
        findViewById(R.id.prev).setOnClickListener(v -> skip(false));
        findViewById(R.id.next).setOnClickListener(v -> skip(true));
        View media = findViewById(R.id.media);
        media.setOnClickListener(v -> openPlayer());
        media.setOnLongClickListener(v -> { pickPlayer(); return true; });
        findViewById(R.id.speedBox).setOnClickListener(v -> toggleUnits());
        wifiIv.setOnClickListener(v -> startSafe(new Intent(Settings.ACTION_WIFI_SETTINGS)));

        muteBtn.setOnClickListener(v -> {
            am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_TOGGLE_MUTE, 0);
            syncVolume();
        });
        volBar.setMax(am.getStreamMaxVolume(AudioManager.STREAM_MUSIC));
        volBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int p, boolean user) {
                if (!user) return;
                am.setStreamVolume(AudioManager.STREAM_MUSIC, p, 0);
                setT(volTxt, String.valueOf(p));
            }
            @Override public void onStartTrackingTouch(SeekBar s) { draggingVol = true; }
            @Override public void onStopTrackingTouch(SeekBar s) { draggingVol = false; syncVolume(); }
        });

        unitTv.setText(unitName());
        applyOrientation(getResources().getConfiguration());
        registerReceivers();
        First.hook(this);
        try { cm.registerDefaultNetworkCallback(netCb); } catch (Exception ignored) { }

        loadApps(null);          // applyOrientation above has just built the rail

        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION}, 1);
        }
        Diag.log("life", "onCreate (" + (b == null ? "cold start" : "recreated") + ") in " + (SystemClock.uptimeMillis() - t0) + " ms");
        Diag.watchFrames(getWindow());
        Pace.setMode(sp.getInt("motion", Pace.AUTO));
        Pace.watch(getWindow());
        Diag.log("perf", "motion " + Pace.describe() + (Pace.mode != Pace.AUTO ? "" : Pace.LOW_POWER ? " (fixed: 32-bit chip)" : " (first guess for this unit)"));
    }

    @Override
    protected void onResume() {
        super.onResume();
        resumed = inFront = true;
        resumedAt = SystemClock.uptimeMillis();
        Diag.log("life", "onResume");
        if (diagPending) { diagPending = false; setDiag(true); }
        updateClock();
        syncVolume();
        applyImmersive();
        syncDriveActive();
        ui.removeCallbacks(weatherTick);
        ui.postDelayed(weatherTick, 6000);     // the unit's network needs a moment after waking
        // The rest talks to system services (location, media sessions, memory, camera), which can be
        // slow just after the unit wakes up, when everything else is waking too: it waits until the
        // dashboard has been drawn, so the screen comes back at once instead of after half a second.
        Choreographer.getInstance().removeFrameCallback(afterFirstFrame);
        Choreographer.getInstance().postFrameCallback(afterFirstFrame);
        if (dashLayout()) ui.postDelayed(linkCheck, 5000);
        ui.postDelayed(ramTick, 15_000);
        ui.postDelayed(homeClean, 1500);   // you just came back home: tidy up after the app you left
        ui.postDelayed(periodicClean, 3 * 60_000);
        if (updater.dueForAutoCheck()) ui.postDelayed(updCheckR, 25_000); // give the unit's network time to come up
        if (updater.state == Updater.State.READY) ui.postDelayed(updInstallR, 30_000);
        resetIdle();
    }

    long resumedAt;
    static volatile boolean inFront;                         // for First, which runs beside the activity

    /** Runs in the first frame after onResume and queues {@link #resumeWork} behind that frame's drawing. */
    final Choreographer.FrameCallback afterFirstFrame = new AfterFirstFrame();
    class AfterFirstFrame implements Choreographer.FrameCallback {
        @Override public void doFrame(long nanos) { ui.removeCallbacks(resumeWork); ui.post(resumeWork); }
    }

    final Runnable resumeWork = new ResumeWork();
    class ResumeWork implements Runnable {
        @Override public void run() {
            if (!resumed) return;
            long t0 = SystemClock.uptimeMillis();
            startLocation();
            connectMedia();
            updateCamSession(); // Dash cam layout: bring the tile back
            linkBack();
            car.start();
            tyreFeed.start();
            trips().watcher = MainActivity.this::tripChanged;
            TripService.sync(MainActivity.this);
            routineStart();
            renderCar();
            MediaListener.attach(noteSink, sp.getBoolean("islandNotes", false));
            updateRam();
            if (Diag.on != null) Diag.log("life", "dashboard back on screen " + (t0 - resumedAt) + " ms after onResume; "
                    + "location, media and memory took " + (SystemClock.uptimeMillis() - t0) + " ms after that");
        }
    }

    @Override
    protected void onStart() {
        super.onStart();
        // widget updates only while the home screen is on show (they queue up and arrive here otherwise)
        if (widgetView != null) widgetListen(true);
        // Back after 10+ minutes away (ignition off, screen off, a long time in another app): new drive, new greeting
        if (stoppedAt > 0 && SystemClock.elapsedRealtime() - stoppedAt >= NEW_SESSION_MS) queueGreeting(false, 700);
        stoppedAt = 0;
    }

    @Override
    protected void onStop() {
        super.onStop();
        widgetListen(false);
        stoppedAt = SystemClock.elapsedRealtime();
    }

    @Override
    protected void onPause() {
        super.onPause();
        hushVoice();
        ui.removeCallbacks(linkLook);
        leftAt = SystemClock.elapsedRealtime();
        ui.removeCallbacks(weatherTick);
        resumed = inFront = false;
        Diag.log("life", "onPause (another app or the screen took over)");
        drive.setActive(false);
        syncIsland();
        hideSaver();
        closeCam(); // leaving home: give the Wi-Fi back
        ui.removeCallbacks(linkCheck);
        updateCamSession();
        ui.removeCallbacks(ramTick);
        ui.removeCallbacks(homeClean);
        ui.removeCallbacks(periodicClean);
        ui.removeCallbacks(updCheckR);
        ui.removeCallbacks(updInstallR);
        ui.removeCallbacks(idleR);
        Choreographer.getInstance().removeFrameCallback(afterFirstFrame);
        ui.removeCallbacks(resumeWork);
        // Do nothing while another app (maps, player) is in front: saves CPU + RAM on 2GB units.
        stopLocation();
        disconnectMedia();
        car.rest();
        tyreFeed.stop();
        trips().watcher = null;
        MediaListener.attach(null, false);
        hush();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (live == this) live = null;
        car.stop();
        tyreFeed.stop();
        if (voice != null) { voice.shutdown(); voice = null; }
        Diag.unwatchFrames(getWindow());
        Pace.unwatch(getWindow());
        if (receiversOn) {
            try { unregisterReceiver(timeRx); } catch (Exception ignored) { }
            try { unregisterReceiver(volRx); } catch (Exception ignored) { }
            try { unregisterReceiver(pkgRx); } catch (Exception ignored) { }
        }
        try { cm.unregisterNetworkCallback(netCb); } catch (Exception ignored) { }
        ui.removeCallbacksAndMessages(null);
        bg.shutdownNow();
        net.shutdownNow();
        artEx.shutdownNow();
        updater.ex.shutdown();
        if (InstallReceiver.active == updater) InstallReceiver.active = null;
    }

    @Override
    protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        hideDrawer(); // Home pressed while we're already on top
        pages.close();
        hideSaver();
        closeCam();
    }

    @Override
    public void onBackPressed() {
        if (camOpen) { closeCam(); return; }
        if (pages.back()) return;
        if (drawerOpen) hideDrawer();
        // a launcher never finishes on back
    }

    @Override
    public void onConfigurationChanged(Configuration c) {
        super.onConfigurationChanged(c);
        applyOrientation(c);
    }

    @Override
    public void onWindowFocusChanged(boolean f) {
        super.onWindowFocusChanged(f);
        if (f) applyImmersive();
    }

    @Override
    public void onTrimMemory(int level) {
        super.onTrimMemory(level);
        Diag.log("mem", "onTrimMemory level " + level);
        if (level >= TRIM_MEMORY_UI_HIDDEN && !resumed) {
            artBmp = null;
            artSig = 0;
            artIv.setImageDrawable(null); // re-bound on resume
        }
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] perms, int[] res) {
        if (code == REQ_STORAGE) {         // storage, for diagnostic logs in Internal storage/cardash
            if (diagPending) { diagPending = false; if (Diag.on != null) Diag.stop(); setDiag(true); }
            return;
        }
        if (code == 2) { // camera, for the rear view
            boolean ok = res.length > 0 && res[0] == PackageManager.PERMISSION_GRANTED;
            if (ok) startRear(); else if (camOpen && rearOn()) rearSay("Camera access was refused, so the rear view can't be shown.");
            return;
        }
        if (code == REQ_MIC) { if (res.length > 0 && res[0] == PackageManager.PERMISSION_GRANTED) setVoiceKey(true); return; }
        if (code == REQ_BARS) { if (res.length > 0 && res[0] == PackageManager.PERMISSION_GRANTED) setFollow(true); return; }
        if (code == REQ_CAPS) { if (tyreFeed.on() && resumed) { tyreFeed.stop(); tyreFeed.start(); } tyresChanged(); return; }
        if (code == REQ_BT) { if (res.length > 0 && res[0] == PackageManager.PERMISSION_GRANTED) car.find(); return; }
        if (resumed) startLocation();
    }

    static final int REQ_BT = 61, REQ_MIC = 62, REQ_CAPS = 63, REQ_BARS = 64;

    // ------------------------------------------------------------------ layout

    /**
     * Everything is measured against the real screen instead of the dots-per-inch a unit claims, which on head units
     * is rarely true. One design unit then is one whole dot at 1280x720, two at 2K, three at 4K: no part is sized to
     * a fraction of a dot, or stays small while the rest grows.
     */
    @Override protected void attachBaseContext(Context c) {
        super.attachBaseContext(c);
        try {
            android.util.DisplayMetrics m = new android.util.DisplayMetrics();
            c.getSystemService(android.view.WindowManager.class).getDefaultDisplay().getRealMetrics(m);
            Configuration o = new Configuration();
            o.fontScale = 0;                                  // 0 = as it was
            o.densityDpi = dpiFor(m.widthPixels, m.heightPixels);
            applyOverrideConfiguration(o);
        } catch (RuntimeException e) {
            Diag.log("ui", "screen size not known in time: " + e);
        }
    }

    /** The design is 1280x720. On very small screens the parts you touch and read stay a little larger. */
    static int dpiFor(int w, int h) { return Math.round(160 * Math.max(0.8f, Math.min(Math.max(w, h) / 1280f, Math.min(w, h) / 720f))); }

    float k = 1f;          // px per design unit (the design is drawn for 1280x720, or 720x1280 upright)
    boolean port;
    int dk(float v) { return Math.round(v * k); }

    static void px(TextView t, float size) { if (Math.abs(t.getTextSize() - size) > 0.5f) t.setTextSize(TypedValue.COMPLEX_UNIT_PX, size); }

    static void pad(View v, int l, int t, int r, int b) {
        if (v.getPaddingLeft() != l || v.getPaddingTop() != t || v.getPaddingRight() != r || v.getPaddingBottom() != b) v.setPadding(l, t, r, b);
    }

    void applyOrientation(Configuration c) {
        android.util.DisplayMetrics m = getResources().getDisplayMetrics();
        port = c.orientation == Configuration.ORIENTATION_PORTRAIT;
        k = port ? Math.min(m.widthPixels / 720f, m.heightPixels / 1280f) : Math.min(m.widthPixels / 1280f, m.heightPixels / 720f);
        sizeDash(m.widthPixels, m.heightPixels);
        placeCams();
        if (gridAdapter != null) buildDock();
    }

    /**
     * Places and sizes everything from the screen's real size. All of it is known before the first
     * layout pass, so the road scene is built once, at its final size.
     */
    void sizeDash(int sw, int sh) {
        boolean dash = dashLayout();
        Board bd = board();
        int shown = dash ? 1 : bd.cards.size();
        boolean road = shown == 0;                 // no cards at all: the road takes their room
        tight = dash || bd.has(Board.MUSIC) && shown > 2;
        final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT, WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;
        int cards = dk(dash ? 560 : CARD_WIDE[cardWide()]), rail = dk(92), gap = dk(18), edge = dk(20), top = dk(70);

        FrameLayout.LayoutParams box = (FrameLayout.LayoutParams) carBox.getLayoutParams();
        boolean left = !port && cardsLeft(), railL = !port && railLeft(), apart = left != railL && !road;   // apart: the rail lies over the road's outer side
        box.width = port ? MATCH : road ? sw - rail - edge : apart ? sw - cards - edge + dk(28) : sw - cards - gap - rail - edge + dk(28);
        boolean flip = road ? railL : left;
        box.gravity = Gravity.TOP | (flip ? Gravity.RIGHT : Gravity.LEFT);
        drive.setSide(flip, apart ? rail + edge : 0);
        box.height = port ? Math.round(sh * (road ? 0.86f : 0.45f)) : MATCH;
        carBox.setLayoutParams(box);
        drive.setFadeBottom(port);
        padScene();

        content.setOrientation(port ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
        View[] order = railL ? left ? new View[]{dock, rightCol, drivePanel} : new View[]{dock, drivePanel, rightCol}
                : left ? new View[]{rightCol, drivePanel, dock} : new View[]{drivePanel, rightCol, dock};
        if (content.getChildAt(0) != order[0] || content.getChildAt(1) != order[1]) { content.removeAllViews(); for (View v : order) content.addView(v); }
        content.setPadding(port || order[0] != drivePanel ? edge : dk(36), dk(14), order[2] == drivePanel ? dk(36) : edge, port ? edge : dk(24));
        LinearLayout.LayoutParams a = port ? new LinearLayout.LayoutParams(MATCH, 0, 42f) : new LinearLayout.LayoutParams(0, MATCH, 1f);
        a.topMargin = port ? top : dk(8);
        a.leftMargin = order[0] == drivePanel ? 0 : dk(30);
        drivePanel.setLayoutParams(a);
        LinearLayout.LayoutParams b = port ? new LinearLayout.LayoutParams(MATCH, 0, 58f) : new LinearLayout.LayoutParams(cards, MATCH);
        b.topMargin = port ? dk(16) : top;
        b.leftMargin = order[1] == rightCol && order[0] == dock ? gap : 0;
        rightCol.setLayoutParams(b);
        vis(rightCol, !road);
        LinearLayout.LayoutParams d = port ? new LinearLayout.LayoutParams(MATCH, rail) : new LinearLayout.LayoutParams(rail, MATCH);
        d.topMargin = port ? dk(16) : top;
        d.leftMargin = port || railL ? 0 : gap;
        dock.setLayoutParams(d);
        dock.setOrientation(port ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);

        FrameLayout.LayoutParams dt = (FrameLayout.LayoutParams) dateBox.getLayoutParams();
        dt.topMargin = dk(14);
        dt.rightMargin = dt.leftMargin = edge;
        dt.gravity = Gravity.TOP | (left ? Gravity.LEFT : Gravity.RIGHT);
        dt.height = dk(52);
        dateBox.setLayoutParams(dt);
        showDate();
        vis(statusBox, sp.getBoolean("showStatus", true));
        int ck = dp(46);
        LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(ck, ck);
        cl.leftMargin = sp.getBoolean("showStatus", true) ? dk(10) : 0;
        camKey.setLayoutParams(cl);
        camKey.setPadding(dp(11), dp(11), dp(11), dp(11));
        vis(camKey, camKeyAt() == 0 || camKeyAt() == 2);
        padDrawer();

        // fixed widths for text that changes while driving: a new number is a redraw, never a layout pass
        boolean ring = bd.speed == Board.RING;
        px(speedTv, dk(ring ? 104 : port ? 128 : 148));
        speedTv.getLayoutParams().width = (int) Math.ceil(speedTv.getPaint().measureText("888")) + dk(4);
        speedTv.setGravity(ring ? Gravity.CENTER_HORIZONTAL : Gravity.START);
        ((LinearLayout) speedBox).setGravity(ring ? Gravity.CENTER : Gravity.START);
        speedBox.getLayoutParams().width = ring ? dk(232) : bd.speed == Board.BAR ? dk(260) : WRAP;
        speedBox.getLayoutParams().height = ring ? dk(232) : WRAP;
        speedBox.setPadding(0, 0, 0, bd.speed == Board.BAR ? dk(30) : 0);
        vis(headingTv, !ring);
        FrameLayout.LayoutParams sg = (FrameLayout.LayoutParams) sign.getLayoutParams();       // beside the speed, clear of its widest number
        sg.width = sg.height = dk(78);
        sg.leftMargin = left ? 0 : ring ? dk(244) : speedTv.getLayoutParams().width + dk(10);
        ((FrameLayout.LayoutParams) speedBox.getLayoutParams()).leftMargin = left ? dk(88) : 0;      // cards on the left: the speed goes to the far side, clear of the island
        ((LinearLayout.LayoutParams) findViewById(R.id.speedSlot).getLayoutParams()).gravity = left ? Gravity.RIGHT : Gravity.LEFT;
        ((FrameLayout.LayoutParams) greetBox.getLayoutParams()).gravity = Gravity.TOP | (left ? Gravity.RIGHT : Gravity.LEFT);
        ((LinearLayout) greetBox).setGravity(left ? Gravity.RIGHT : Gravity.LEFT);
        sg.topMargin = dk(ring ? 140 : 22);
        sign.setLayoutParams(sg);
        LinearLayout.LayoutParams tb = new LinearLayout.LayoutParams(dk(400), dk(108));
        tb.topMargin = dk(ring ? 14 : 6);
        tb.gravity = left ? Gravity.RIGHT : Gravity.LEFT;
        turnBox.setLayoutParams(tb);
        gauge.style = bd.speed;
        gauge.thick = dk(10);
        gauge.invalidateSelf();
        // the numerals' font leaves tall empty bands above and below the digits: pull them in
        ((LinearLayout.LayoutParams) speedTv.getLayoutParams()).topMargin = -Math.round(speedTv.getTextSize() * 0.30f);
        ((LinearLayout.LayoutParams) findViewById(R.id.unitRow).getLayoutParams()).topMargin = -Math.round(speedTv.getTextSize() * 0.31f);
        px(unitTv, dk(22));
        px(headingTv, dk(22));
        px(gpsTv, dk(18));
        gpsTv.getLayoutParams().width = (int) Math.ceil(gpsTv.getPaint().measureText("GPS within 88 m")) + 2;
        px(ramTv, dk(18));
        ramTv.getLayoutParams().width = (int) Math.ceil(ramTv.getPaint().measureText("Memory 100%")) + ramTv.getPaddingLeft() + ramTv.getPaddingRight() + 2;
        px(dateTv, dk(port ? 18 : 20));
        px(greetLabel, dk(24));
        greetNamePx = dk(52);
        fitGreetName();

        int pd = dk(tight ? 20 : 24);
        pad(mediaCard, pd, dk(tight ? 14 : 20), pd, dk(tight ? 10 : 14));
        int art = dk(tight ? 92 : 148);
        artIv.getLayoutParams().width = artIv.getLayoutParams().height = art;
        appTv.setVisibility(tight ? View.GONE : View.VISIBLE);
        findViewById(R.id.mTimes).setVisibility(tight ? View.GONE : View.VISIBLE);
        px(appTv, dk(17));
        px(titleTv, dk(tight ? 25 : 28));
        titleTv.setMaxLines(tight ? 1 : 2);
        px(artistTv, dk(tight ? 19 : 21));
        px(posTv, dk(17));
        px(durTv, dk(17));
        ((LinearLayout.LayoutParams) prog.getLayoutParams()).topMargin = dk(tight ? 12 : 18);
        ((LinearLayout.LayoutParams) findViewById(R.id.mKeys).getLayoutParams()).topMargin = dk(tight ? 4 : 8);
        volCard.getLayoutParams().height = dk(48);
        muteBtn.getLayoutParams().width = muteBtn.getLayoutParams().height = dk(48);
        ctlW = -1;
        sizeMediaButtons();

        pad(carCard, dk(24), dk(8), dk(24), dk(8));
        tripBox.size(k);
        clockBox.size(k);
        weatherBox.size(k);
        px(clockBox.line, dk(62));
        clockBox.line.setTypeface(getResources().getFont(R.font.num_light));
        clockBox.line.setIncludeFontPadding(false);
        px(clockBox.note, dk(20));
        placeCards();
        px(carLine, dk(21));
        px(carNote, dk(17));
        buildCarTiles();
        placeVolume();
        content.requestLayout();
    }

    // ---- where things stand: the owner's own arrangement

    static final int[] CARD_WIDE = {348, 398, 460};
    static final String[] WIDTHS = {"Narrow, more road", "Standard", "Wide, bigger cards"};
    static final String[] SIDES = {"Cards and apps on the right", "Cards and apps on the left", "Cards on the right, apps on the left", "Cards on the left, apps on the right"};
    static final String[] CAM_KEYS = {"At the bottom, beside the GPS line", "On the app rail", "Both", "Nowhere"};
    static final String[] CAR_TAPS = {"Nothing", "Opens the dash cam", "Opens the car's readings", "Turns the car: from behind or from above", "Opens the sport look", "Opens the 3D car"};
    ImageButton camKey;

    private int choice(String key, int def, int n) { return Math.max(0, Math.min(n - 1, sp.getInt(key, def))); }
    int side() { return choice("side", 0, SIDES.length); }
    boolean cardsLeft() { return side() == 1 || side() == 3; }
    boolean railLeft() { return side() == 1 || side() == 2; }
    int cardWide() { return choice("cardWide", 1, CARD_WIDE.length); }
    int camKeyAt() { return choice("camKey", 0, CAM_KEYS.length); }
    /** Whoever had switched the camera on by hand before v4.17 keeps it. */
    int carTap() { return choice("carTap", sp.getBoolean("camTapCar", false) ? 1 : 0, CAR_TAPS.length); }

    void tapCar() {
        int t = carTap();
        if (t == 1) openCam();
        else if (t == 2) pages.open(cardPage);
        else if (t == 4) pages.open(Pages.SPORT);
        else if (t == 5) pages.open(Pages.CAR3D);
        else if (t == 3) { sp.edit().putInt("carView", carView() == DriveView.REAR ? DriveView.TOP : DriveView.REAR).apply(); applyCar(); }
    }

    void showDate() { dateBox.setVisibility(drawerOpen ? View.INVISIBLE : sp.getBoolean("showDate", true) ? View.VISIBLE : View.GONE); }

    /** The drawer stops at the rail, which already clears the unit's own bar on that side. */
    void padDrawer() {
        boolean l = !port && railLeft();
        drawer.setPadding(l ? 0 : mainView.getPaddingLeft(), mainView.getPaddingTop(), l ? mainView.getPaddingRight() : 0, 0);
    }

    /** Picks one of a few and lays the dashboard out again. */
    void pick(String title, String[] names, int now, String key) {
        new AlertDialog.Builder(this, dlg()).setTitle(title).setSingleChoiceItems(names, now, (d, w) -> {
            d.dismiss();
            sp.edit().putInt(key, w).apply();
            arranged();
        }).setNegativeButton("Cancel", null).show();
    }

    void arranged() { applyLayout(); buildDock(); }

    // ---- all apps: their order, and the ones that needn't be seen

    static final String[] SORTS = {"A to Z", "Most used first", "Last used first"};
    final List<AppEntry> shownApps = new ArrayList<>();
    int appSort() { return choice("appSort", 0, SORTS.length); }
    Set<String> hiddenApps() { return sp.getStringSet("appHide", new HashSet<>()); }

    /** Fills the drawer again. What CarDash counts for this stays on the unit. */
    void listApps() {
        Set<String> hide = hiddenApps();
        shownApps.clear();
        for (AppEntry e : apps) if (!hide.contains(e.pkg)) shownApps.add(e);
        int s = appSort();
        if (s != 0 && booster != null) {
            final Map<String, Long> at = new HashMap<>();
            for (AppEntry e : shownApps) at.put(e.pkg, s == 1 ? booster.opened(e.pkg) : booster.lastOpened(e.pkg));
            Collections.sort(shownApps, (x, y) -> Long.compare(at.get(y.pkg), at.get(x.pkg)));       // stable: the rest stays A to Z
        }
        if (gridAdapter != null) gridAdapter.notifyDataSetChanged();
    }

    void hideApp(String pkg, boolean on) {
        Set<String> h = new HashSet<>(hiddenApps());
        if (on) h.add(pkg); else h.remove(pkg);
        sp.edit().putStringSet("appHide", h).apply();
        listApps();
    }

    void appMenu(final AppEntry e) {
        new AlertDialog.Builder(this, dlg()).setTitle(e.label).setItems(new String[]{"Put it on the app rail", "Hide it here", "App info and uninstall"}, (d, w) -> {
            if (w == 2) { openAppInfo(e.pkg); return; }
            if (w == 1) { hideApp(e.pkg, true); toast("Hidden. Show it again in Settings, Apps and screen"); return; }
            for (int i = 0; i < SLOTS; i++) if (e.pkg.equals(sp.getString("dock" + i, null))) { toast("It is there already"); return; }
            for (int i = 0; i < SLOTS; i++) {
                String p = sp.getString("dock" + i, null);
                if (p == null || !byPkg.containsKey(p)) { sp.edit().putString("dock" + i, e.pkg).apply(); buildDock(); return; }
            }
            toast("The app rail is full. Take one off first");
        }).setNegativeButton("Cancel", null).show();
    }

    void showHidden() {
        final List<AppEntry> l = new ArrayList<>();
        for (AppEntry e : apps) if (hiddenApps().contains(e.pkg)) l.add(e);
        if (l.isEmpty()) { toast("No app is hidden. Long-press one in All apps to hide it"); return; }
        new AlertDialog.Builder(this, dlg()).setTitle("Tap an app to show it again").setAdapter(appListAdapter(l, null), (d, w) -> hideApp(l.get(w).pkg, false)).setNegativeButton("Close", null).show();
    }

    /** Swaps an app on the rail with the next one in that direction. */
    void moveDock(int slot, int by) {
        int to = slot + by;
        while (to >= 0 && to < SLOTS && sp.getString("dock" + to, null) == null) to += by;
        if (to < 0 || to >= SLOTS) return;
        String a = sp.getString("dock" + slot, null), b = sp.getString("dock" + to, null);
        sp.edit().putString("dock" + slot, b).putString("dock" + to, a).apply();
        buildDock();
    }

    // ---- the owner's own dashboards: which cards, in which order, and the look of the speed

    List<Board> boards;
    InfoCard tripBox, clockBox, weatherBox;
    TyreView tyreBox;
    boolean tight;                             // the music card has little room: its smaller form
    final Gauge gauge = new Gauge();

    Board board() { return boards.get(Math.max(0, Math.min(boards.size() - 1, sp.getInt("board", 0)))); }

    /** Is this card on the screen? The dash cam layout has its own arrangement: the camera over the music. */
    boolean shows(int card) { return dashLayout() ? card == Board.MUSIC : board().has(card); }

    void saveBoards() {
        sp.edit().putString("boards", Board.text(boards)).apply();
        applyLayout();
    }

    /** @return false if there is no dashboard with that name */
    boolean useBoard(int i) {
        if (i < 0 || i >= boards.size()) return false;
        sp.edit().putInt("board", i).apply();
        Diag.log("ui", "dashboard " + (i + 1) + " of " + boards.size());
        if (dashLayout()) setLayoutMode(0); else applyLayout();
        return true;
    }

    private View cardView(int c) { return c == Board.CAR ? carCard : c == Board.TRIP ? tripBox : c == Board.CLOCK ? clockBox : c == Board.TYRES ? tyreBox : weatherBox; }

    private void placeCards() {
        List<Integer> want = new ArrayList<>();
        if (dashLayout()) want.add(Board.MUSIC); else want.addAll(board().cards);
        boolean music = want.contains(Board.MUSIC);
        List<View> order = new ArrayList<>();
        for (int c : want) {
            if (c != Board.MUSIC) { order.add(cardView(c)); continue; }
            order.add(mediaCard);
            order.add(widgetCard);
            if (volCard.getParent() == rightCol) order.add(volCard);
        }
        for (View v : new View[]{mediaCard, widgetCard, carCard, tripBox, clockBox, weatherBox, tyreBox}) if (!order.contains(v)) order.add(v);
        boolean same = rightCol.getChildCount() == order.size() + 1;
        for (int i = 0; same && i < order.size(); i++) same = rightCol.getChildAt(i + 1) == order.get(i);     // 0 is the camera
        if (!same) {
            while (rightCol.getChildCount() > 1) rightCol.removeViewAt(1);
            for (View v : order) rightCol.addView(v);
        }
        for (int c : new int[]{Board.CAR, Board.TRIP, Board.CLOCK, Board.WEATHER, Board.TYRES}) {
            View v = cardView(c);
            LinearLayout.LayoutParams p = (LinearLayout.LayoutParams) v.getLayoutParams();
            p.width = ViewGroup.LayoutParams.MATCH_PARENT;
            p.height = music ? dk(162) : 0;            // without music they share the height
            p.weight = music ? 0 : 1;
            p.topMargin = want.indexOf(c) > 0 ? dk(16) : 0;
            v.setLayoutParams(p);
            vis(v, want.contains(c));
        }
        int top = !dashLayout() && want.indexOf(Board.MUSIC) > 0 ? dk(16) : 0;
        ((LinearLayout.LayoutParams) mediaCard.getLayoutParams()).topMargin = top;
        ((LinearLayout.LayoutParams) widgetCard.getLayoutParams()).topMargin = top;
        vis(mediaCard, music && widgetView == null);
        vis(widgetCard, music && widgetView != null);
        // beside two more cards the big buttons matter more than the slider: the unit's own knob does the volume
        if (volCard.getParent() == rightCol) vis(volCard, music); else vis(volCard, dashLayout() || !tight);
        renderTrip();
        renderWeather();
        renderTyres();
    }

    private void renderTrip() {
        if (tripBox == null || look == null || !shows(Board.TRIP)) return;
        if (!tripsOn()) { tripBox.show("Trips are off", "Tap to have CarDash count your drives"); return; }
        TripLog l = trips();
        TripLog.Trip t = l.cur != null && l.cur.m >= TripLog.MIN_M ? l.cur : l.trips.isEmpty() ? null : l.trips.get(l.trips.size() - 1);
        if (t == null) { tripBox.show("No trips yet", "Drive off and it starts counting by itself"); return; }
        String[] f = tripFigures(t);
        tripBox.show(t == l.cur ? "This trip" : "Last trip", null, f[0], f[1], "Distance", f[2], f[3], "Time", f[4], f[5], "Average");
    }

    /** Distance, time and average, each as number and unit. */
    private String[] tripFigures(TripLog.Trip t) {
        String[] f = far(t.m);
        long min = Math.round((t.end - t.start) / 60_000.0);
        return new String[]{f[0], f[1], min < 60 ? "" + min : min / 60 + ":" + (min % 60 < 10 ? "0" : "") + min % 60, min < 60 ? "min" : "h",
                "" + Math.round(t.avg() * (mph() ? 2.23694f : 3.6f)), unitName()};
    }

    static final String[] BAR_NAMES = {"Show status bar + nav bar", "Hide status bar (more room, swipe down to peek)", "Hide status bar + nav bar"};

    /** 0 = show both, 1 = hide the status bar (default: most head units leave it empty), 2 = hide both. */
    int barsMode() {
        if (!sp.contains("bars")) return sp.getBoolean("immersive", false) ? 2 : 1; // older setting
        return Math.max(0, Math.min(2, sp.getInt("bars", 1)));
    }

    /**
     * Edge to edge: the window always covers the whole screen and CarDash pads itself only for the
     * bars that are really there. Head units often keep reporting the space of a status bar that was
     * hidden, which left an empty strip at the top; a hidden bar now gets no room at all (if you swipe
     * it down it slides over the dashboard for a moment).
     */
    @SuppressWarnings("deprecation")
    void applyInsets(WindowInsets in) {
        int mode = barsMode();
        int l = 0, t = 0, r = 0, b = 0;
        if (Build.VERSION.SDK_INT >= 30) {
            if (mode == 0 && in.isVisible(WindowInsets.Type.statusBars())) t = in.getInsets(WindowInsets.Type.statusBars()).top;
            if (mode < 2 && in.isVisible(WindowInsets.Type.navigationBars())) {
                android.graphics.Insets n = in.getInsets(WindowInsets.Type.navigationBars());
                l = n.left; r = n.right; b = n.bottom;
                if (mode == 0) t = Math.max(t, n.top);
            }
            android.graphics.Insets cut = in.getInsets(WindowInsets.Type.displayCutout());
            l = Math.max(l, cut.left); r = Math.max(r, cut.right); b = Math.max(b, cut.bottom);
            if (mode == 0) t = Math.max(t, cut.top);
        } else {
            if (mode == 0) t = in.getSystemWindowInsetTop();
            if (mode < 2) { l = in.getSystemWindowInsetLeft(); r = in.getSystemWindowInsetRight(); b = in.getSystemWindowInsetBottom(); }
        }
        if (mainView.getPaddingTop() != t || mainView.getPaddingBottom() != b || mainView.getPaddingLeft() != l || mainView.getPaddingRight() != r) {
            mainView.setPadding(l, t, r, b);
            padDrawer();
            page.setPadding(l, t, r, b);
            island.setTranslationY(t);
        }
    }

    @SuppressWarnings("deprecation")
    void applyImmersive() {
        int mode = barsMode();
        Window w = getWindow();
        if (Build.VERSION.SDK_INT >= 30) {
            w.setDecorFitsSystemWindows(false);
            WindowInsetsController c = w.getInsetsController();
            if (c == null) return;
            c.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
            if (mode == 0) {
                c.show(WindowInsets.Type.systemBars());
            } else if (mode == 1) {
                c.hide(WindowInsets.Type.statusBars());
                c.show(WindowInsets.Type.navigationBars());
            } else {
                c.hide(WindowInsets.Type.systemBars());
            }
        } else {
            int lightBars = look != null && look.light
                    ? View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR : 0;
            int hide = mode == 0 ? 0 : mode == 1 ? View.SYSTEM_UI_FLAG_FULLSCREEN
                    : View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_FULLSCREEN
                    | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION;
            int edge = View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION;
            w.getDecorView().setSystemUiVisibility(lightBars | hide | edge);
        }
        View root = findViewById(R.id.root);
        if (root != null) root.requestApplyInsets();
    }

    void pickBars() {
        new AlertDialog.Builder(this, dlg())
                .setTitle("System bars on the home screen")
                .setSingleChoiceItems(BAR_NAMES, barsMode(), (d, w) -> {
                    sp.edit().putInt("bars", w).remove("immersive").apply();
                    d.dismiss();
                    applyImmersive();
                })
                .show();
    }

    // ------------------------------------------------------------------ receivers

    final BroadcastReceiver timeRx = new TimeRx();
    class TimeRx extends BroadcastReceiver {
        @Override public void onReceive(Context c, Intent i) { updateClock(); }
    };
    final BroadcastReceiver volRx = new VolRx();
    class VolRx extends BroadcastReceiver {
        @Override public void onReceive(Context c, Intent i) { syncVolume(); }
    };
    final BroadcastReceiver pkgRx = new PkgRx();
    class PkgRx extends BroadcastReceiver {
        @Override public void onReceive(Context c, Intent i) {
            Uri d = i.getData();
            if (d == null) return;
            // an update sends REMOVED(replacing) + ADDED: only the ADDED matters
            if (Intent.ACTION_PACKAGE_REMOVED.equals(i.getAction()) && i.getBooleanExtra(Intent.EXTRA_REPLACING, false)) return;
            pendingPkgs.add(d.getSchemeSpecificPart());
            if (booster != null) booster.invalidateCarApps();
            ui.removeCallbacks(pkgFlush);
            ui.postDelayed(pkgFlush, 1500); // coalesce bursts into one refresh
        }
    };

    final Set<String> pendingPkgs = new HashSet<>();
    final Runnable pkgFlush = new PkgFlush();

    /** Refresh only the packages that changed, instead of reloading every icon on the unit. */
    class PkgFlush implements Runnable {
        @Override public void run() {
            final Set<String> pk = new HashSet<>(pendingPkgs);
            pendingPkgs.clear();
            if (!appsLoaded) { if (appsLoading) appsDirty = true; else loadApps(null); return; }
            final String self = getPackageName();
            bg.execute(() -> {
                final Map<String, AppEntry> fresh = new HashMap<>();
                for (String p : pk) {
                    if (p.equals(self)) continue;
                    Intent q = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setPackage(p);
                    List<ResolveInfo> r = pm.queryIntentActivities(q, 0);
                    if (!r.isEmpty()) fresh.put(p, entry(r.get(0)));
                }
                ui.post(() -> {
                    for (int i = apps.size() - 1; i >= 0; i--) if (pk.contains(apps.get(i).pkg)) apps.remove(i);
                    for (String p : pk) byPkg.remove(p);
                    apps.addAll(fresh.values());
                    byPkg.putAll(fresh);
                    final Collator col = Collator.getInstance();
                    Collections.sort(apps, (a, b) -> col.compare(a.label, b.label));
                    listApps();
                    buildDock();
                    shareLabels();
                });
            });
        }
    }

    void registerReceivers() {
        IntentFilter t = new IntentFilter();
        t.addAction(Intent.ACTION_TIME_TICK);
        t.addAction(Intent.ACTION_TIME_CHANGED);
        t.addAction(Intent.ACTION_TIMEZONE_CHANGED);
        reg(timeRx, t);

        IntentFilter v = new IntentFilter();
        v.addAction("android.media.VOLUME_CHANGED_ACTION");
        v.addAction("android.media.STREAM_MUTE_CHANGED_ACTION");
        reg(volRx, v);

        IntentFilter p = new IntentFilter();
        p.addAction(Intent.ACTION_PACKAGE_ADDED);
        p.addAction(Intent.ACTION_PACKAGE_REMOVED);
        p.addAction(Intent.ACTION_PACKAGE_CHANGED);
        p.addDataScheme("package");
        reg(pkgRx, p);
        receiversOn = true;
    }

    void reg(BroadcastReceiver r, IntentFilter f) {
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(r, f, Context.RECEIVER_EXPORTED);
        else registerReceiver(r, f);
    }

    final ConnectivityManager.NetworkCallback netCb = new NetCb();
    class NetCb extends ConnectivityManager.NetworkCallback {
        @Override public void onCapabilitiesChanged(Network n, NetworkCapabilities c) {
            final boolean wifi = c.hasTransport(NetworkCapabilities.TRANSPORT_WIFI);
            ui.post(() -> wifiIv.setAlpha(wifi ? 1f : 0.3f));
        }
        @Override public void onLost(Network n) {
            ui.post(() -> wifiIv.setAlpha(0.3f));
        }
    };

    static float clamp(float v, float lo, float hi) { return Math.max(lo, Math.min(hi, v)); }

    // ------------------------------------------------------------------ clock

    void updateClock() {
        Date d = new Date();
        boolean h24 = DateFormat.is24HourFormat(this);
        String key = h24 + Locale.getDefault().toString();
        if (!key.equals(clockKey)) { // formatters are cached; rebuilt only if locale / 24h setting changes
            clockKey = key;
            clockFmt = new SimpleDateFormat(h24 ? "HH:mm" : "h:mm", Locale.getDefault());
            dateFmt = new SimpleDateFormat(DateFormat.getBestDateTimePattern(Locale.getDefault(), "EEEEdMMMM"), Locale.getDefault());
        }
        setT(clockTv, clockFmt.format(d));
        island.setClock(clockTv.getText().toString());
        parkMinute();
        if (saverOn) saverFacts();
        setT(dateTv, dateFmt.format(d));
        clockBox.show(clockTv.getText().toString(), dateTv.getText().toString());
        // Head units often just suspend on ignition off and keep this screen "open". Suspended time counts
        // in elapsedRealtime but not in uptimeMillis, so a jump in the gap means the unit slept: new drive.
        long gap = SystemClock.elapsedRealtime() - SystemClock.uptimeMillis();
        if (sleepGap >= 0 && gap - sleepGap >= NEW_SESSION_MS) queueGreeting(false, 700);
        sleepGap = gap;
        if (resumed) routineStart();
        if (greetShown && !greetWelcome && !dayGreeting().equals(greetPhrase)) setGreetingText(false, true); // 11:59 -> 12:00
        refreshTheme(false);
        updateCamInfo();
    }

    // ------------------------------------------------------------------ speed (GPS)

    final LocationListener locL = new LocL();
    class LocL implements LocationListener {
        @Override public void onLocationChanged(Location l) { onFix(l); }
        @Override public void onStatusChanged(String p, int s, Bundle e) { }
        @Override public void onProviderEnabled(String p) { setT(gpsTv, "Looking for GPS"); }
        @Override public void onProviderDisabled(String p) { setT(gpsTv, "GPS is off"); renderSpeed(-1); }
    };

    final Runnable gpsWatch = new GpsWatch();
    class GpsWatch implements Runnable {
        @Override public void run() {
            if (SystemClock.elapsedRealtime() - lastFix > 4000) {
                if (!"GPS is off".contentEquals(gpsTv.getText())) setT(gpsTv, "Looking for GPS");
                renderSpeed(-1);
            }
            if (!wallKey.isEmpty()) wallCheck();
            ui.postDelayed(this, 3000);
        }
    };

    void startLocation() {
        if (locating) return;
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            setT(gpsTv, "No GPS access");
            return;
        }
        try {
            lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 500, 0f, locL, Looper.getMainLooper());
            locating = true;
            if (!lm.isProviderEnabled(LocationManager.GPS_PROVIDER)) setT(gpsTv, "GPS is off");
            else setT(gpsTv, "Looking for GPS");
            ui.postDelayed(gpsWatch, 3000);
        } catch (Exception e) {
            setT(gpsTv, "No GPS");
        }
    }

    void stopLocation() {
        ui.removeCallbacks(gpsWatch);
        if (!locating) return;
        try { lm.removeUpdates(locL); } catch (Exception ignored) { }
        locating = false;
    }

    long diagFixAt;

    void onFix(Location l) {
        long nowFix = SystemClock.elapsedRealtime();
        if (Diag.on != null && nowFix - diagFixAt > 10_000) {   // GPS: one line every 10 s at most
            diagFixAt = nowFix;
            Diag.log("gps", String.format(Locale.US, "fix %.1f km/h, ±%.0f m, %s", l.hasSpeed() ? l.getSpeed() * 3.6f : -1f,
                    l.hasAccuracy() ? l.getAccuracy() : -1f, l.getProvider()));
        }
        lastFix = SystemClock.elapsedRealtime();
        float s = l.hasSpeed() ? l.getSpeed() : 0f;
        if (s < 0.6f) s = 0f; // kill standstill jitter
        if (s > 1.4f) { movedAt = SystemClock.uptimeMillis(); movedReal = SystemClock.elapsedRealtime(); }   // 5 km/h: creeping along in a queue counts
        renderSpeed(s);
        saverSpeedCheck(s);
        if (greetShown) { // the car moved off: the speed takes the greeting's place (two fixes, so GPS jitter can't do it)
            if (s >= 2f) { if (++greetMoving >= 2 || s >= 4f) hideGreeting(true); }
            else greetMoving = 0;
        }
        setT(gpsTv, l.hasAccuracy() ? "GPS within " + Math.min(99, Math.round(l.getAccuracy())) + " m" : "GPS found");
        if (l.hasBearing() && s > 1.5f) setT(headingTv, compass(l.getBearing()));
        rememberPlace(l);
        weatherMoved(l);
        limitFeed.fix(l);
        sportSpeed(s < 0 ? 0 : s * 3.6f, l.getElapsedRealtimeNanos() / 1_000_000, Sport.GPS);
        pages.sportChanged();
    }

    /** For the stopwatch of the sport look. */
    void sportSpeed(float kmh, long at, int from) {
        Sport s = car.sport;
        if (s.state == Sport.MOVING || s.state == Sport.READY) s.goal = mph() ? 96.56f : 100;
        s.speed(kmh, at, from);
        if (!s.fresh) return;
        s.fresh = false;
        String k = mph() ? "sportBest60" : "sportBest";
        float best = sp.getFloat(k, 0);
        if (best <= 0 || s.last < best) sp.edit().putFloat(k, s.last).apply();
    }

    void rememberPlace(Location l) {
        float lat = sp.getFloat("lat", 999f), lon = sp.getFloat("lon", 999f);
        if (Math.abs(lat - l.getLatitude()) + Math.abs(lon - l.getLongitude()) > 0.5) {
            sp.edit().putFloat("lat", (float) l.getLatitude()).putFloat("lon", (float) l.getLongitude()).apply();
            sunDay = -1; // recompute
        }
    }

    void renderSpeed(float ms) {
        lastSpeed = ms;
        if (wallOn && ms >= 2f) wallCheck();
        drive.setSpeed(ms > 0 && !roadMoves() ? 0 : ms);
        updateCamInfo();
        if (ms < 0) {
            if (speedAnim != null) speedAnim.cancel();
            shownV = -1;
            setT(speedTv, "--");
            gauge.value(0);
            speedTv.setTextColor(look.text);
            if (saverOn) saver.setSpeed("");
            return;
        }
        int v = Math.round(ms * (mph() ? 2.23694f : 3.6f));
        showSpeedNumber(v);
        if (saverOn) saver.setSpeed(v >= 5 ? v + " " + unitName() : "");
        int alert = sp.getInt("alert", 0);
        int lm = limitHere();
        boolean over = lm > 0 && v > lm + sp.getInt("limitOver", 3);
        sign.show(lm, over);
        if (over && !wasOver && sp.getBoolean("limitBeep", false)) beep();
        wasOver = over || wasOver && lm > 0 && v > lm;         // one beep each time, not at every wobble
        int col = alert > 0 && v > alert || over ? look.alert : look.text;
        if (speedTv.getCurrentTextColor() != col) speedTv.setTextColor(col);
        gauge.color(col == look.alert ? look.alert : look.accent);
        float lim = lm > 0 ? Math.min(1f, lm / scale()) : alert > 0 ? Math.min(1f, alert / scale()) : -1;
        if (lim != gauge.limit) { gauge.limit = lim; gauge.invalidateSelf(); }
    }

    SignView sign;
    private TurnView turnBox;
    private Turn turnNow;
    private android.graphics.Bitmap turnIcon;

    /** The next turn, large on the road, while a maps app guides. */
    void showTurn() {
        if (turnBox == null) return;
        boolean on = turnNow != null && !(turnNow.far.isEmpty() && turnNow.what.isEmpty()) && sp.getBoolean("bigTurn", true);
        if (on) turnBox.show(turnNow, turnIcon);
        vis(turnBox, on);
    }

    final LimitFeed limitFeed = new LimitFeed(this);
    private boolean wasOver;

    /** The limit of this road in the unit that is shown, 0 = not known. */
    int limitHere() { return limitFeed.on() ? Limits.in(limitFeed.limits.limit(), limitFeed.limits.mph(), mph()) : 0; }

    void showLimit() {
        if (look == null || sign == null) return;
        if (lastSpeed < 0) sign.show(limitHere(), false); else renderSpeed(lastSpeed);
    }

    private void beep() {
        bg.execute(() -> {
            try {
                android.media.ToneGenerator t = new android.media.ToneGenerator(AudioManager.STREAM_MUSIC, 70);
                t.startTone(android.media.ToneGenerator.TONE_PROP_BEEP2, 300);
                SystemClock.sleep(400);
                t.release();
            } catch (RuntimeException e) { Diag.log("limits", "beep: " + e); }
        });
    }

    /** The end of the ring or bar. */
    private float scale() { return mph() ? 110f : 180f; }

    android.animation.ValueAnimator speedAnim;
    int shownV = -1, fromV, toV;

    /**
     * The speed number rolls through the values in between (48, 49, 50, 51) instead of jumping once
     * a second. One reusable animator; the text is only touched when the shown integer changes, and
     * the view's size never changes (fixed-width digits), so it's an invalidate, never a re-layout.
     */
    void showSpeedNumber(int v) {
        if (shownV < 0 || !resumed || saverOn || Math.abs(v - shownV) > 60) {
            if (speedAnim != null) speedAnim.cancel();
            shownV = v;
            setT(speedTv, Integer.toString(v));
            gauge.value(v / scale());
            return;
        }
        if (v == toV && speedAnim != null && speedAnim.isRunning()) return;
        if (v == shownV) { if (speedAnim != null) speedAnim.cancel(); toV = v; return; }
        if (speedAnim == null) {
            speedAnim = android.animation.ValueAnimator.ofFloat(0f, 1f);
            speedAnim.setInterpolator(new android.view.animation.DecelerateInterpolator(1.4f));
            speedAnim.addUpdateListener(a -> {
                int cur = Math.round(fromV + (toV - fromV) * a.getAnimatedFraction());
                if (cur != shownV) { shownV = cur; setT(speedTv, Integer.toString(cur)); gauge.value(cur / scale()); }
            });
        }
        speedAnim.cancel();
        fromV = shownV;
        toV = v;
        speedAnim.setDuration(Math.min(800, 160 + 40L * Math.abs(v - fromV)));
        speedAnim.start();
    }

    static String compass(float b) {
        String[] d = {"N", "NE", "E", "SE", "S", "SW", "W", "NW"};
        return d[Math.round((((b % 360) + 360) % 360) / 45f) % 8];
    }

    String unitName() { return mph() ? "mph" : "km/h"; }

    /** Off = a still picture of the car: nothing is redrawn while driving. */
    boolean roadMoves() { return sp.getBoolean("roadMove", true) && Pace.heat.level < Heat.HOT; }

    /** The road starts or stops without the car doing so: forget the last speeds, or it looks like hard braking. */
    void roadChanged() {
        drive.setSpeed(-1);
        renderSpeed(lastSpeed);
    }

    /** Twice a minute: draws less while the unit is very hot, and as usual again once it has cooled down. */
    private void feelHeat() {
        bg.execute(() -> {
            final float t = Unit.temperature(this);
            ui.post(() -> {
                int was = Pace.heat.level;
                if (!resumed || !Pace.heat.look(t)) return;
                int now = Pace.heat.level;
                island.setMotion(islandMotion());
                Diag.log("perf", "heat " + Math.round(t) + " \u00b0C: " + (now == Heat.FINE ? "as usual again" : now == Heat.WARM ? "drawing less" : "the road stands still"));
                if (now == Heat.HOT) toast("This unit is very hot, so the road stands still until it cools down");
                if (was == Heat.HOT || now == Heat.HOT) roadChanged();
                renderWeather();
            });
        });
    }

    boolean mph() { return sp.getBoolean("mph", false); }

    void toggleUnits() {
        sp.edit().putBoolean("mph", !mph()).apply();
        unitTv.setText(unitName());
        renderSpeed(lastSpeed);
        renderCar();
    }

    // ------------------------------------------------------------------ media

    final MediaSessionManager.OnActiveSessionsChangedListener sessL = this::pickController;

    final MediaController.Callback mcb = new Mcb();
    class Mcb extends MediaController.Callback {
        @Override public void onMetadataChanged(MediaMetadata m) { renderMeta(); }
        @Override public void onPlaybackStateChanged(PlaybackState s) { renderState(); }
        @Override public void onSessionDestroyed() {
            ui.post(() -> {
                if (!resumed) return;
                try { pickController(msm.getActiveSessions(listenerCn)); }
                catch (Exception e) { setController(null); }
            });
        }
    };

    final Runnable ticker = new Ticker();
    class Ticker implements Runnable {
        @Override public void run() {
            ui.postDelayed(this, updateProgress());
        }
    };

    boolean listenerOk() {
        String s = Settings.Secure.getString(getContentResolver(), "enabled_notification_listeners");
        return s != null && s.contains(getPackageName() + "/");
    }

    void connectMedia() {
        if (!listenerOk()) { showNeedAccess(); return; }
        needAccess = false;
        try {
            msm.addOnActiveSessionsChangedListener(sessL, listenerCn, ui);
            pickController(msm.getActiveSessions(listenerCn));
        } catch (SecurityException e) {
            showNeedAccess();
        }
    }

    void disconnectMedia() {
        try { msm.removeOnActiveSessionsChangedListener(sessL); } catch (Exception ignored) { }
        if (ctl != null) { ctl.unregisterCallback(mcb); ctl = null; }
        ui.removeCallbacks(ticker);
    }

    void showNeedAccess() {
        needAccess = true;
        setController(null);
        setT(appTv, "Setup");
        setT(titleTv, "Tap to enable media access");
        setT(artistTv, "Lets CarDash show and control " + playerLabel());
    }

    void pickController(List<MediaController> list) {
        MediaController best = null;
        String pref = player();
        if (list != null) {
            for (MediaController c : list) if (isPlaying(c)) { best = c; break; }
            if (best == null && pref != null)
                for (MediaController c : list) if (pref.equals(c.getPackageName())) { best = c; break; }
            if (best == null && !list.isEmpty()) best = list.get(0);
        }
        if (best != null && ctl != null && best.getSessionToken().equals(ctl.getSessionToken())) {
            renderMeta();
            renderState();
            return;
        }
        setController(best);
    }

    static boolean isPlaying(MediaController c) {
        PlaybackState s = c.getPlaybackState();
        return s != null && (s.getState() == PlaybackState.STATE_PLAYING
                || s.getState() == PlaybackState.STATE_BUFFERING);
    }

    void setController(MediaController c) {
        if ((c == null) != (ctl == null) || (c != null && !c.getPackageName().equals(ctl.getPackageName())))
            Diag.log("media", "controller: " + (c == null ? "none" : c.getPackageName()));
        if (ctl != null) ctl.unregisterCallback(mcb);
        ctl = c;
        if (c != null) {
            c.registerCallback(mcb, ui);
            String pk = c.getPackageName();
            if (!pk.equals(sp.getString("lastSession", null))) sp.edit().putString("lastSession", pk).apply();
        }
        renderMeta();
        renderState();
    }

    void renderMeta() {
        if (saverOn) saverTrack();   // the screensaver follows the track in every mode
        feedIsland();
        if (widgetView != null) return; // the app's widget is showing the track: nothing to draw here
        if (needAccess) { loadArt(null, false); return; }
        MediaMetadata m = ctl == null ? null : ctl.getMetadata();
        setT(appTv, ctl == null ? playerLabel() : labelOf(ctl.getPackageName()));
        if (m == null) {
            setT(titleTv, ctl == null ? "Nothing playing" : "—");
            setT(artistTv, ctl == null ? "Press play to start " + playerLabel() : "");
            loadArt(null, false);
            duration = 0;
            return;
        }
        String t = first(m, MediaMetadata.METADATA_KEY_TITLE, MediaMetadata.METADATA_KEY_DISPLAY_TITLE);
        String a = first(m, MediaMetadata.METADATA_KEY_ARTIST, MediaMetadata.METADATA_KEY_ALBUM_ARTIST,
                MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE, MediaMetadata.METADATA_KEY_ALBUM);
        String key = t + "\u0000" + a;
        boolean newTrack = trackKey != null && !key.equals(trackKey);
        trackKey = key;
        setT(titleTv, t == null ? "Unknown title" : t);
        setT(artistTv, a == null ? "" : a);
        Bitmap b = m.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART);
        if (b == null) b = m.getBitmap(MediaMetadata.METADATA_KEY_ART);
        if (b == null) b = m.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON);
        loadArt(b, newTrack);
        if (resumed && !saverOn && newTrack) {
            // next track: title + artist slide in now; the art grows in when it's ready (GPU-only animations)
            float d = dp(lastSkipBack ? -18 : 18);
            Anim.slideIn(titleTv, d, 0);
            Anim.slideIn(artistTv, d, 50);
            lastSkipBack = false;
        }
        duration = m.getLong(MediaMetadata.METADATA_KEY_DURATION);
    }

    void feedIsland() {
        MediaMetadata m = ctl == null || needAccess ? null : ctl.getMetadata();
        if (m == null) { island.setMusic(false, "", ""); return; }
        island.setMusic(isPlaying(ctl), first(m, MediaMetadata.METADATA_KEY_TITLE, MediaMetadata.METADATA_KEY_DISPLAY_TITLE),
                first(m, MediaMetadata.METADATA_KEY_ARTIST, MediaMetadata.METADATA_KEY_ALBUM_ARTIST, MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE));
    }

    static String first(MediaMetadata m, String... keys) {
        for (String k : keys) {
            CharSequence v = m.getText(k);
            if (v != null && v.length() > 0) return v.toString();
        }
        return null;
    }

    /**
     * Players send big art (Spotify 640 px, some 1000 px+) and re-send it with every metadata update.
     * Off the UI thread: copy hardware bitmaps, fingerprint, scale to the size it's shown at, pick its
     * colour. Back on the UI thread only a new picture is applied: one small texture upload per track,
     * so the track-change animation never stutters.
     */
    void loadArt(final Bitmap b, final boolean newTrack) {
        final int g = ++artGen;
        if (b == null) {
            if (artBmp != null || artSig != -1) { artSig = -1; setArt(null); }
            return;
        }
        final int target = Math.max(dp(140), Math.max(artIv.getWidth(), artIv.getHeight())); // the size it's shown at: no GPU rescale
        artEx.execute(() -> {
            Bitmap small;
            long sig;
            int tint;
            try {
                Bitmap src = b;
                if (Build.VERSION.SDK_INT >= 26 && src.getConfig() == Bitmap.Config.HARDWARE) src = src.copy(Bitmap.Config.ARGB_8888, false);
                sig = artSignature(src);
                int w = src.getWidth(), h = src.getHeight(), m = Math.max(w, h);
                small = m > target ? CarArt.scaleHQ(src, Math.max(1, w * target / m), Math.max(1, h * target / m)) : src;
                tint = artColor(small);
            } catch (Throwable t) {
                small = b;
                sig = System.identityHashCode(b);
                tint = 0;
            }
            final Bitmap fs = small;
            final long fsig = sig;
            final int ftint = tint;
            ui.post(() -> {
                if (g != artGen) return;                       // a newer track got here first
                if (fsig == artSig && artBmp != null) return;  // the same picture again: nothing to redraw
                boolean arrived = artBmp == null;              // some players send the art a moment after the title
                artSig = fsig;
                showArt(fs, ftint);
                if (resumed && !saverOn && (newTrack || arrived)) Anim.growIn(artIv);
            });
        });
    }

    /** Size + 16 sampled pixels: tells "same picture re-sent" from "new picture" without comparing it all. */
    static long artSignature(Bitmap b) {
        int w = b.getWidth(), h = b.getHeight();
        long sig = w * 31L + h;
        for (int i = 1; i <= 4; i++) for (int j = 1; j <= 4; j++)
            sig = sig * 1_000_003L ^ b.getPixel(w * i / 5, h * j / 5);
        return sig == 0 || sig == -1 ? 1 : sig;
    }

    void setArt(Bitmap b) { showArt(b, b == null ? 0 : artColor(b)); }

    void showArt(Bitmap b, int tint) {
        if (b != null && b == artBmp) return;
        artBmp = b;
        if (b == null) {
            artIv.setScaleType(ImageView.ScaleType.CENTER);
            Drawable ph = getDrawable(R.drawable.ic_music).mutate();
            ph.setTint(look.text3);
            artIv.setImageDrawable(ph);
        } else {
            artIv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            artIv.setImageBitmap(b);
        }
        artTint = tint;
        applyMediaTint();
    }

    int artTint; // most vivid colour of the current album art, 0 = none

    /** The art's most vivid colour: 8x8 downscale, pick by saturation x brightness. Runs once per track. */
    static int artColor(Bitmap b) {
        try {
            Bitmap s = Bitmap.createScaledBitmap(b, 8, 8, true);
            float[] hsv = new float[3];
            float best = 0;
            int pick = 0;
            for (int y = 0; y < 8; y++) for (int x = 0; x < 8; x++) {
                int c = s.getPixel(x, y);
                android.graphics.Color.colorToHSV(c, hsv);
                float score = hsv[1] * (0.35f + hsv[2]);
                if (score > best) { best = score; pick = c; }
            }
            if (s != b) s.recycle();
            return best < 0.18f ? 0 : (pick | 0xFF000000); // greyscale art: no tint
        } catch (Exception e) {
            return 0;
        }
    }

    /** Media card picks up a soft wash of the album colour; the progress line takes the colour too. */
    void applyMediaTint() {
        if (look == null || mediaCard == null) return;
        if (artTint == 0) {
            mediaCard.setBackground(card(dk(36)));
            prog.setProgressTintList(look.csl(look.accent));
            island.setArt(artBmp, 0);
            saver.setArt(artBmp, 0);
            return;
        }
        float[] hsv = new float[3];
        android.graphics.Color.colorToHSV(artTint, hsv);
        int wash = blend(look.card, artTint, look.light ? 0.16f : 0.24f);
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TL_BR, new int[]{wash, look.card, look.card});
        g.setCornerRadius(dk(36));
        mediaCard.setBackground(glass == null ? g : glass.pane(dk(36), wash));
        // readable accent: deep on the light theme, bright on the dark one
        float[] a = {hsv[0], Math.max(hsv[1], 0.45f), look.light ? Math.min(hsv[2], 0.55f) : Math.max(hsv[2], 0.85f)};
        if (!look.light) a[1] = Math.min(a[1], 0.65f);
        prog.setProgressTintList(look.csl(android.graphics.Color.HSVToColor(a)));
        a[1] = Math.min(Math.max(hsv[1], 0.35f), 0.6f);   // the island is always dark: a light tone of the same colour
        a[2] = 1f;
        island.setArt(artBmp, android.graphics.Color.HSVToColor(a));
        saver.setArt(artBmp, android.graphics.Color.HSVToColor(a));
    }

    static int blend(int a, int b, float t) {
        int r = (int) (((a >> 16) & 255) * (1 - t) + ((b >> 16) & 255) * t);
        int g = (int) (((a >> 8) & 255) * (1 - t) + ((b >> 8) & 255) * t);
        int bl = (int) ((a & 255) * (1 - t) + (b & 255) * t);
        return 0xFF000000 | (r << 16) | (g << 8) | bl;
    }

    void renderState() {
        boolean p = ctl != null && isPlaying(ctl);
        if (saver != null) saver.setMedia(ctl != null && !needAccess, p);
        feedIsland();
        syncIsland();
        if (widgetView != null) { ui.removeCallbacks(ticker); return; }
        if (p != lastPlaying) Diag.log("media", p ? "playing" : "paused / stopped");
        if (p != lastPlaying || !iconsInit) {
            boolean change = iconsInit && p != lastPlaying;
            lastPlaying = p;
            if (change && resumed && !saverOn) {
                // the play triangle morphs into the pause bars (and back), drawn on the render thread
                Drawable d = getDrawable(p ? R.drawable.avd_play_to_pause : R.drawable.avd_pause_to_play);
                playBtn.setImageDrawable(d);
                if (d instanceof android.graphics.drawable.Animatable) ((android.graphics.drawable.Animatable) d).start();
                Anim.pop(playBtn);
            } else {
                playBtn.setImageResource(p ? R.drawable.ic_pause : R.drawable.ic_play);
            }
        }
        long next = updateProgress();
        ui.removeCallbacks(ticker);
        if (p && resumed && !saverOn) ui.postDelayed(ticker, next);
    }

    /** @return ms until the position next crosses a whole second, so the counter never skips. */
    long updateProgress() {
        PlaybackState s = ctl == null ? null : ctl.getPlaybackState();
        if (s == null || duration <= 0) {
            prog.setProgress(0);
            island.setProgress(0);
            setT(posTv, "");
            setT(durTv, duration > 0 ? fmt(duration) : "");
            return 1000;
        }
        long pos = s.getPosition();
        if (s.getState() == PlaybackState.STATE_PLAYING && s.getLastPositionUpdateTime() > 0) {
            pos += (long) ((SystemClock.elapsedRealtime() - s.getLastPositionUpdateTime()) * s.getPlaybackSpeed());
        }
        pos = Math.max(0, Math.min(pos, duration));
        int pv = (int) (pos * 1000 / duration);
        prog.setProgress(pv, Math.abs(pv - prog.getProgress()) > 25); // glide on seeks / new track, step otherwise
        setT(posTv, fmt(pos));
        island.setProgress(pos / (float) duration);
        setT(durTv, fmt(duration));
        float speed = Math.max(0.25f, Math.abs(s.getPlaybackSpeed()));
        return Math.max(50, (long) ((1000 - pos % 1000) / speed) + 20);
    }

    /** m:ss or h:mm:ss without String.format (which allocates a Formatter + parses a pattern every call). */
    static String fmt(long ms) {
        long s = ms / 1000;
        StringBuilder b = new StringBuilder(8);
        if (s >= 3600) {
            b.append(s / 3600).append(':');
            two(b, (s / 60) % 60);
        } else {
            b.append(s / 60);
        }
        b.append(':');
        two(b, s % 60);
        return b.toString();
    }

    static void two(StringBuilder b, long v) {
        if (v < 10) b.append('0');
        b.append(v);
    }

    void playPause() {
        if (needAccess) { openListenerSettings(); return; }
        if (ctl != null) {
            MediaController.TransportControls t = ctl.getTransportControls();
            if (isPlaying(ctl)) t.pause(); else t.play();
            return;
        }
        // No live session. If your chosen player (Spotify, YouTube Music…) isn't the app Android would resume,
        // open it; otherwise poke the last player with a media key, and open the chosen player if nothing wakes up.
        final String p = player();
        String last = sp.getString("lastSession", null);
        if (p != null && sp.contains("player") && last != null && !p.equals(last)) { launch(p); return; }
        sendKey(KeyEvent.KEYCODE_MEDIA_PLAY);
        ui.postDelayed(() -> { if (ctl == null && p != null && resumed) launch(p); }, 1200);
    }

    void skip(boolean next) {
        lastSkipBack = !next;
        if (ctl != null) {
            if (next) ctl.getTransportControls().skipToNext();
            else ctl.getTransportControls().skipToPrevious();
        } else {
            sendKey(next ? KeyEvent.KEYCODE_MEDIA_NEXT : KeyEvent.KEYCODE_MEDIA_PREVIOUS);
        }
    }

    void sendKey(int code) {
        am.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, code));
        am.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, code));
    }

    void openPlayer() {
        if (needAccess) { openListenerSettings(); return; }
        if (ctl != null) {
            booster.noteLaunch(ctl.getPackageName());
            PendingIntent pi = ctl.getSessionActivity();
            if (pi != null) {
                try { pi.send(); return; } catch (Exception ignored) { }
            }
            launch(ctl.getPackageName());
        } else {
            String p = player();
            if (p != null) launch(p); else pickPlayer();
        }
    }

    String player() {
        String p = sp.getString("player", null);
        if (p != null && installed(p)) return p;
        return installed(AIMP) ? AIMP : null;
    }

    String playerLabel() {
        String p = player();
        return p == null ? "your music app" : labelOf(p);
    }

    /** Spotify, YouTube Music, AIMP, Poweramp… : every app that can be a car-audio source (what Android Auto looks for). */
    Set<String> musicApps() {
        Set<String> out = new HashSet<>();
        try {
            for (ResolveInfo ri : pm.queryIntentServices(new Intent("android.media.browse.MediaBrowserService"), 0))
                out.add(ri.serviceInfo.packageName);
            for (ResolveInfo ri : pm.queryBroadcastReceivers(new Intent(Intent.ACTION_MEDIA_BUTTON), 0))
                out.add(ri.activityInfo.packageName);
        } catch (Exception ignored) { }
        for (String k : KNOWN_PLAYERS) out.add(k);
        out.remove(getPackageName());
        return out;
    }

    static final String[] KNOWN_PLAYERS = {AIMP, "com.spotify.music", "com.google.android.apps.youtube.music",
            "com.aspiro.tidal", "deezer.android.app", "com.apple.android.music", "com.amazon.mp3",
            "com.soundcloud.android", "com.maxmpz.audioplayer", "in.krosbits.musicolet"};

    void pickPlayer() {
        pickApp("Music player  ·  music apps first", player(), false, musicApps(), pkg -> {
            sp.edit().putString("player", pkg).apply();
            if (resumed) { disconnectMedia(); connectMedia(); }
        });
    }

    void openListenerSettings() {
        Intent i;
        if (Build.VERSION.SDK_INT >= 30) {
            i = new Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS);
            i.putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, listenerCn.flattenToString());
            if (tryStart(i)) return;
        }
        if (tryStart(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))) return;
        // Some head units hide this screen entirely: give the adb fallback.
        new AlertDialog.Builder(this, dlg())
                .setTitle("Media access")
                .setMessage("This head unit hides the notification-access screen. Grant it once over adb:\n\n"
                        + "adb shell cmd notification allow_listener " + listenerCn.flattenToString())
                .setPositiveButton("OK", null)
                .show();
    }

    // ------------------------------------------------------------------ volume

    int volSeen = -1;

    void syncVolume() {
        int v = am.getStreamVolume(AudioManager.STREAM_MUSIC);
        boolean muted = am.isStreamMute(AudioManager.STREAM_MUSIC);
        if (volSeen >= 0 && v != volSeen && !draggingVol && resumed && !saverOn) island.showVolume(v, volBar.getMax());   // steering wheel, knob
        volSeen = v;
        if (!draggingVol && v != volBar.getProgress()) volBar.setProgress(v, iconsInit && resumed);
        setT(volTxt, muted ? "" : String.valueOf(v));
        boolean off = muted || v == 0;
        if (off != lastMuteIcon || !iconsInit) {
            lastMuteIcon = off;
            muteBtn.setImageResource(off ? R.drawable.ic_volume_off : R.drawable.ic_volume);
        }
        iconsInit = true;
    }

    // ------------------------------------------------------------------ apps

    void loadApps(Runnable then) {
        if (then != null) {
            if (appsLoaded) { then.run(); return; }
            afterLoad.add(then);
        }
        if (appsLoading) { appsDirty = true; return; }
        appsLoading = true;
        appsDirty = false;
        final String self = getPackageName();
        final Set<String> dockPk = dockSet();
        final boolean first = apps.isEmpty();
        bg.execute(() -> {
            Intent i = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
            List<ResolveInfo> ris = pm.queryIntentActivities(i, 0);
            final Map<String, AppEntry> done = new HashMap<>();
            // 1) Dock first: on a cold boot the dock is usable after ~6 icons, not after all ~100.
            if (first && !dockPk.isEmpty()) {
                final List<AppEntry> quick = new ArrayList<>();
                for (ResolveInfo ri : ris) {
                    String pkg = ri.activityInfo.packageName;
                    if (dockPk.contains(pkg) && !done.containsKey(pkg)) { AppEntry e = entry(ri); done.put(pkg, e); quick.add(e); }
                }
                ui.post(() -> {
                    if (appsLoaded) return;
                    for (AppEntry e : quick) byPkg.put(e.pkg, e);
                    buildDock();
                });
            }
            // 2) Everything else
            final List<AppEntry> out = new ArrayList<>();
            Set<String> seen = new HashSet<>();
            for (ResolveInfo ri : ris) {
                String pkg = ri.activityInfo.packageName;
                if (pkg.equals(self) || !seen.add(pkg)) continue;
                AppEntry e = done.get(pkg);
                out.add(e != null ? e : entry(ri));
            }
            final String mp = resolvePkg(new Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q="))), ph = resolvePkg(new Intent(Intent.ACTION_DIAL));
            final Collator col = Collator.getInstance();
            Collections.sort(out, (a, b) -> col.compare(a.label, b.label));
            ui.post(() -> {
                apps.clear();
                apps.addAll(out);
                byPkg.clear();
                for (AppEntry e : out) byPkg.put(e.pkg, e);
                mapsPkg = mp;
                phonePkg = ph;
                appsLoaded = true;
                appsLoading = false;
                listApps();
                buildDock();
                shareLabels();
                linkApps = null;
                if (!needAccess && ctl == null) setT(appTv, playerLabel());
                List<Runnable> run = new ArrayList<>(afterLoad);
                afterLoad.clear();
                for (Runnable r : run) r.run();
                if (appsDirty) { appsLoaded = false; loadApps(null); }
            });
        });
    }

    AppEntry entry(ResolveInfo ri) {
        AppEntry e = new AppEntry();
        e.pkg = ri.activityInfo.packageName;
        e.label = String.valueOf(ri.loadLabel(pm));
        e.sys = (ri.activityInfo.applicationInfo.flags & android.content.pm.ApplicationInfo.FLAG_SYSTEM) != 0;
        try { e.icon = toBitmap(sharpIcon(ri)); } catch (Exception ignored) { }
        return e;
    }

    /** Give the optimiser the app names, so "ZLINK", "Apple CarPlay", "手机互联" etc. are recognised by label too. */
    void shareLabels() {
        if (booster == null) return;
        Map<String, String> m = new HashMap<>();
        for (AppEntry e : apps) m.put(e.pkg, e.label);
        booster.labels = m;
        booster.invalidateCarApps();
    }

    /**
     * The app's icon from its largest pictures. On a screen with few dots Android hands out a small one, about 51 px here,
     * and stretching that to the size CarDash draws made every app icon soft.
     */
    Drawable sharpIcon(ResolveInfo ri) {
        try {
            int id = ri.getIconResource();
            if (id != 0) {
                Drawable d = pm.getResourcesForApplication(ri.activityInfo.applicationInfo).getDrawableForDensity(id, iconPx > 72 ? android.util.DisplayMetrics.DENSITY_XXXHIGH : android.util.DisplayMetrics.DENSITY_XXHIGH, null);
                if (d != null) return d;
            }
        } catch (Exception | OutOfMemoryError ignored) { }
        return ri.loadIcon(pm);
    }

    /** Drawn four times as large and brought down in clean halves: finer edges than one jump to the small size. */
    Bitmap toBitmap(Drawable d) {
        int big = iconPx * 4;
        Bitmap b = Bitmap.createBitmap(big, big, Bitmap.Config.ARGB_8888);
        d.setBounds(0, 0, big, big);
        d.draw(new Canvas(b));
        Bitmap s = CarArt.scaleHQ(b, iconPx, iconPx);
        if (s != b) b.recycle();
        return s;
    }

    /** The road scene animates only while it can actually be seen. */
    void syncDriveActive() {
        drive.setActive(resumed && !wallOn && !saverOn && !drawerOpen && !camOpen && !pages.isOpen());
        syncIsland();
    }

    boolean installed(String pkg) {
        if (byPkg.containsKey(pkg)) return true;
        if (appsLoaded && !appsLoading && !appsDirty) return false;   // every launchable app is in byPkg: no package-manager call
        try { pm.getPackageInfo(pkg, 0); return true; } catch (Exception e) { return false; }
    }

    String labelOf(String pkg) {
        AppEntry e = byPkg.get(pkg);
        if (e != null) return e.label;
        try { return String.valueOf(pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0))); }
        catch (Exception ex) { return pkg; }
    }

    void launch(String pkg) {
        if (pkg == null) return;
        Intent i = pm.getLaunchIntentForPackage(pkg);
        if (i == null) { toast("App not found"); return; }
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
        booster.noteLaunch(pkg);
        noteRecent(pkg);
        launched = pkg;
        startSafe(i);
    }

    // ------------------------------------------------------------------ system keys (dock + shortcuts panel)

    /** Apps opened from CarDash, newest first (for Back and the built-in recent-apps list). */
    java.util.List<String> recents() {
        java.util.List<String> out = new ArrayList<>();
        for (String p : sp.getString("mru", "").split(",")) if (!p.isEmpty() && installed(p)) out.add(p);
        return out;
    }

    void noteRecent(String pkg) {
        java.util.List<String> l = recents();
        l.remove(pkg);
        l.add(0, pkg);
        while (l.size() > 10) l.remove(l.size() - 1);
        sp.edit().putString("mru", TextUtils.join(",", l)).apply();
    }

    /** Back (on the dock while All apps is open): close it, back to the dashboard. */
    void navBack() {
        if (drawerOpen) { hideDrawer(); return; }
        java.util.List<String> r = recents();
        if (!r.isEmpty()) { launch(r.get(0)); return; }
        if (!KeysService.press(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK)) toast("Nothing to go back to yet");
    }

    /** Android's recent apps (with CarDash buttons on), else CarDash's own list of apps you opened. */
    void showRecents() {
        if (KeysService.press(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_RECENTS)) return;
        final java.util.List<String> r = recents();
        if (!appsLoaded) { loadApps(this::showRecents); return; }
        final java.util.List<AppEntry> list = new ArrayList<>();
        for (String p : r) { AppEntry e = byPkg.get(p); if (e != null) list.add(e); }
        AlertDialog.Builder b = new AlertDialog.Builder(this, dlg()).setTitle("Recent apps")
                .setNeutralButton("Use Android's recent apps…", (d, w) -> showKeysSetup());
        if (list.isEmpty()) {
            b.setMessage("Apps you open from CarDash show up here.").setPositiveButton("OK", null).show();
            return;
        }
        b.setAdapter(appListAdapter(list, null), (d, w) -> launch(list.get(w).pkg)).show();
    }

    /** Presses one of Android's own keys; if CarDash buttons isn't switched on, explains how (once). */
    boolean pressKey(int action) {
        if (KeysService.press(action)) return true;
        showKeysSetup();
        return false;
    }

    void showKeysSetup() {
        boolean root = rootUpdates() || RootShell.present();
        AlertDialog.Builder b = new AlertDialog.Builder(this, dlg())
                .setTitle("Turn on CarDash buttons")
                .setMessage("Back, Recent apps, Notifications, Quick settings, Screenshot, Lock and the Power menu are "
                        + "Android's own keys. Android lets an app press them only through an accessibility service "
                        + "you switch on once:\n\nSettings → Accessibility → CarDash buttons → On\n\n"
                        + "It only presses those keys. CarDash doesn't read the screen, what you type, or anything "
                        + "from other apps.\n\nSwitch greyed out (\"restricted setting\")? Settings → Apps → CarDash → "
                        + "⋮ → Allow restricted settings, then try again.\n\nNo Accessibility menu on this unit? Over ADB:\n"
                        + "adb shell settings put secure enabled_accessibility_services " + KeysService.component(this).flattenToString())
                .setPositiveButton("Open Accessibility", (d, w) -> {
                    if (!tryStart(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))) toast("This head unit hides the Accessibility menu: use the ADB command");
                })
                .setNegativeButton("Cancel", null);
        if (root) b.setNeutralButton("Turn on with root", (d, w) -> enableKeysWithRoot());
        b.show();
    }

    void enableKeysWithRoot() {
        final String cn = KeysService.component(this).flattenToString();
        bg.execute(() -> {
            RootShell sh = RootShell.open();
            String out = null;
            if (sh != null) {
                out = sh.exec("cur=$(settings get secure enabled_accessibility_services); "
                        + "case \"$cur\" in *" + cn + "*) ;; ''|null) settings put secure enabled_accessibility_services " + cn + " ;; "
                        + "*) settings put secure enabled_accessibility_services \"$cur:" + cn + "\" ;; esac; "
                        + "settings put secure accessibility_enabled 1; echo done", 8000);
                sh.close();
            }
            final boolean ok = out != null && out.contains("done");
            ui.postDelayed(() -> toast(ok && KeysService.enabled(this) ? "CarDash buttons are on" : "Root couldn't turn it on: use Accessibility settings"), 900);
        });
    }

    /** The "⋯" shortcuts panel: Android's quick functions as big tiles. */
    void showKeysPanel() {
        final AlertDialog[] dlg = new AlertDialog[1];
        final int A_NOTIF = android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS;
        final int A_QS = android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_QUICK_SETTINGS;
        Object[][] tiles = {
                {R.drawable.ic_bell, "Notifications", (Runnable) () -> { if (!KeysService.press(A_NOTIF) && !expandStatusBar(false)) showKeysSetup(); }},
                {R.drawable.ic_toggle, "Quick settings", (Runnable) () -> { if (!KeysService.press(A_QS) && !expandStatusBar(true)) showKeysSetup(); }},
                {R.drawable.ic_nav_recents, "Recent apps", (Runnable) this::showRecents},
                {R.drawable.ic_screenshot, "Screenshot", (Runnable) () -> {
                    if (Build.VERSION.SDK_INT < 28) { toast("Needs Android 9 or newer"); return; }
                    if (!KeysService.enabled(this)) { showKeysSetup(); return; }
                    ui.postDelayed(() -> KeysService.press(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_TAKE_SCREENSHOT), 450);
                }},
                {R.drawable.ic_moon, "Screensaver", (Runnable) () -> showSaver(true)},
                {R.drawable.ic_volume, "Volume", (Runnable) () -> am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_SAME, AudioManager.FLAG_SHOW_UI)},
                {R.drawable.ic_wifi, "Wi-Fi", (Runnable) () -> {
                    if (Build.VERSION.SDK_INT < 29 || !tryStart(new Intent(Settings.Panel.ACTION_WIFI))) startSafe(new Intent(Settings.ACTION_WIFI_SETTINGS));
                }},
                {R.drawable.ic_bluetooth, "Bluetooth", (Runnable) () -> startSafe(new Intent(Settings.ACTION_BLUETOOTH_SETTINGS))},
                {R.drawable.ic_lock, "Screen off", (Runnable) () -> {
                    if (Build.VERSION.SDK_INT < 28) { toast("Needs Android 9 or newer"); return; }
                    pressKey(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN);
                }},
                {R.drawable.ic_power, "Power menu", (Runnable) () -> pressKey(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_POWER_DIALOG)},
                {R.drawable.ic_gear, "Android settings", (Runnable) () -> startSafe(new Intent(Settings.ACTION_SETTINGS))},
                {R.drawable.ic_tune, "CarDash settings", (Runnable) this::showSettings},
        };
        final int cols = 4;
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(12), dp(14), dp(12), dp(6));
        LinearLayout row = null;
        for (int i = 0; i < tiles.length; i++) {
            if (i % cols == 0) {
                row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                box.addView(row);
            }
            final Runnable act = (Runnable) tiles[i][2];
            LinearLayout t = new LinearLayout(this);
            t.setOrientation(LinearLayout.VERTICAL);
            t.setGravity(Gravity.CENTER);
            t.setPadding(dp(4), dp(12), dp(4), dp(10));
            t.setBackground(look.rippleRect(dp(14)));
            ImageView ic = new ImageView(this);
            ic.setImageResource((Integer) tiles[i][0]);
            ic.setImageTintList(look.csl(look.text));
            t.addView(ic, new LinearLayout.LayoutParams(dp(30), dp(30)));
            TextView tv = new TextView(this);
            tv.setText((String) tiles[i][1]);
            tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
            tv.setTextColor(look.text2);
            tv.setGravity(Gravity.CENTER);
            tv.setSingleLine(true);
            tv.setEllipsize(TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            tl.topMargin = dp(8);
            t.addView(tv, tl);
            t.setOnClickListener(v -> { if (dlg[0] != null) dlg[0].dismiss(); act.run(); });
            Anim.press(t, 0.94f);
            row.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }
        boolean on = KeysService.enabled(this);
        AlertDialog.Builder b = new AlertDialog.Builder(this, dlg()).setView(box).setNegativeButton("Close", null);
        if (!on) b.setNeutralButton("Turn on CarDash buttons…", (d, w) -> showKeysSetup());
        dlg[0] = b.show();
    }

    /** Fallback for the notification shade / quick settings without CarDash buttons (EXPAND_STATUS_BAR). */
    @SuppressWarnings({"JavaReflectionMemberAccess", "WrongConstant"})
    boolean expandStatusBar(boolean settings) {
        try {
            Object sb = getSystemService("statusbar");
            sb.getClass().getMethod(settings ? "expandSettingsPanel" : "expandNotificationsPanel").invoke(sb);
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    /** A plain icon + name list for dialogs. */
    BaseAdapter appListAdapter(final java.util.List<AppEntry> list, final String current) {
        return new BaseAdapter() {
            @Override public int getCount() { return list.size(); }
            @Override public Object getItem(int p) { return list.get(p); }
            @Override public long getItemId(int p) { return p; }
            @Override public View getView(int p, View v, ViewGroup parent) {
                if (v == null) {
                    LinearLayout l = new LinearLayout(MainActivity.this);
                    l.setOrientation(LinearLayout.HORIZONTAL);
                    l.setGravity(Gravity.CENTER_VERTICAL);
                    l.setPadding(dp(20), dp(10), dp(20), dp(10));
                    l.addView(new ImageView(MainActivity.this), new LinearLayout.LayoutParams(dp(36), dp(36)));
                    TextView tv = new TextView(MainActivity.this);
                    tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
                    tv.setSingleLine(true);
                    tv.setEllipsize(TextUtils.TruncateAt.END);
                    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                    lp.leftMargin = dp(16);
                    l.addView(tv, lp);
                    v = l;
                }
                AppEntry e = list.get(p);
                LinearLayout l = (LinearLayout) v;
                ((ImageView) l.getChildAt(0)).setImageBitmap(e.icon);
                TextView tv = (TextView) l.getChildAt(1);
                tv.setText(e.label);
                tv.setTextColor(e.pkg != null && e.pkg.equals(current) ? look.accent : look.text);
                return v;
            }
        };
    }

    void openAppInfo(String pkg) {
        startSafe(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + pkg)));
    }

    boolean drawerOpen;

    void showDrawer() {
        Diag.log("ui", "all apps open");
        if (!appsLoaded) loadApps(null);
        // the drawer leaves the rail on screen: its apps key closes it again
        FrameLayout.LayoutParams dl = (FrameLayout.LayoutParams) drawer.getLayoutParams();
        int beside = port ? 0 : dock.getWidth() + dk(20) + (railLeft() ? mainView.getPaddingLeft() : mainView.getPaddingRight());
        int left = railLeft() ? beside : 0, right = beside - left;
        if (appSort() != 0) listApps();
        int below = port ? dock.getHeight() + dk(20) + mainView.getPaddingBottom() : 0;
        if (dl.bottomMargin != below || dl.rightMargin != right || dl.leftMargin != left) { dl.bottomMargin = below; dl.leftMargin = left; dl.rightMargin = right; drawer.setLayoutParams(dl); }
        drawerOpen = true;
        showDate();                              // hidden: the drawer's own keys sit there
        dockForDrawer(true);
        blurBehind(true);
        drawer.animate().cancel();
        drawer.setAlpha(0f);
        drawer.setScaleX(1.02f);
        drawer.setScaleY(1.02f);
        drawer.setVisibility(View.VISIBLE);
        drive.setActive(false); // hidden behind the drawer: don't animate it
        // settles in from slightly zoomed: one GPU layer, composited, nothing re-drawn per frame
        // a short delay: the grid lays itself out (the heavy frame) before the fade starts
        drawer.animate().alpha(1f).scaleX(1f).scaleY(1f).setStartDelay(24).setDuration(200)
                .setInterpolator(Anim.OUT).withLayer().start();
    }

    void hideDrawer() {
        if (!drawerOpen) return;
        drawerOpen = false;
        showDate();
        dockForDrawer(false);
        blurBehind(false);
        drawer.animate().cancel();
        syncDriveActive();
        if (resumed) {
            drawer.animate().alpha(0f).scaleX(1.03f).scaleY(1.03f).setStartDelay(0).setDuration(140)
                    .setInterpolator(Anim.OUT).withLayer()
                    .withEndAction(() -> { if (!drawerOpen) { drawer.setVisibility(View.GONE); grid.setSelection(0); } })
                    .start();
        } else {
            drawer.setVisibility(View.GONE);
            grid.setSelection(0);
        }
    }

    class AppAdapter extends BaseAdapter {
        @Override public int getCount() { return shownApps.size(); }
        @Override public Object getItem(int p) { return shownApps.get(p); }
        @Override public long getItemId(int p) { return p; }

        @Override public View getView(int p, View v, ViewGroup parent) {
            if (v == null) {
                LinearLayout l = new LinearLayout(MainActivity.this);
                l.setOrientation(LinearLayout.VERTICAL);
                l.setGravity(Gravity.CENTER_HORIZONTAL);
                l.setPadding(dp(4), dp(10), dp(4), dp(10));
                l.setTag(null);
                ImageView iv = new ImageView(MainActivity.this);
                l.addView(iv, new LinearLayout.LayoutParams(dp(52), dp(52)));
                TextView tv = new TextView(MainActivity.this);
                tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
                tv.setTypeface(getResources().getFont(R.font.ui));
                tv.setSingleLine(true);
                tv.setEllipsize(TextUtils.TruncateAt.END);
                tv.setGravity(Gravity.CENTER);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                lp.topMargin = dp(8);
                l.addView(tv, lp);
                v = l;
            }
            AppEntry e = shownApps.get(p);
            LinearLayout l = (LinearLayout) v;
            if (l.getTag() != look) { // recycled view from the other theme
                l.setTag(look);
                l.setBackground(look.rippleRect(dp(24)));
                ((TextView) l.getChildAt(1)).setTextColor(look.text);
            }
            ((ImageView) l.getChildAt(0)).setImageBitmap(e.icon);
            ((TextView) l.getChildAt(1)).setText(e.label);
            return v;
        }
    }

    // ------------------------------------------------------------------ dock

    void ensureDockDefaults() {
        if (sp.getBoolean("dockInit", false)) return;
        String[] d = new String[SLOTS];
        d[0] = resolvePkg(new Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=")));
        d[1] = player();
        d[2] = resolvePkg(new Intent(Intent.ACTION_DIAL));
        d[3] = resolvePkg(new Intent(Settings.ACTION_SETTINGS));
        SharedPreferences.Editor ed = sp.edit();
        Set<String> used = new HashSet<>();
        for (int i = 0; i < SLOTS; i++) {
            if (d[i] != null && used.add(d[i])) ed.putString("dock" + i, d[i]);
        }
        ed.putBoolean("dockInit", true).apply();
    }

    String resolvePkg(Intent i) {
        try {
            ResolveInfo ri = pm.resolveActivity(i, PackageManager.MATCH_DEFAULT_ONLY);
            String p = ri == null || ri.activityInfo == null ? null : ri.activityInfo.packageName;
            if (p == null || "android".equals(p)) {
                List<ResolveInfo> all = pm.queryIntentActivities(i, PackageManager.MATCH_DEFAULT_ONLY);
                p = all.isEmpty() ? null : all.get(0).activityInfo.packageName;
            }
            return p != null && pm.getLaunchIntentForPackage(p) != null ? p : null;
        } catch (Exception e) {
            return null;
        }
    }

    int dockBtn;   // button size on the rail
    ImageButton allBtn;

    /** All apps open: the apps key becomes a close key. */
    void dockForDrawer(boolean open) {
        if (allBtn == null) return;
        allBtn.setImageResource(open ? R.drawable.ic_close : R.drawable.ic_grid);
        allBtn.setContentDescription(open ? "Close all apps" : "All apps");
    }

    /** Your apps, then the dash cam, all apps and settings. Empty slots don't take room: long-press "all apps" to add one. */
    void buildDock() {
        ensureDockDefaults();
        dock.removeAllViews();
        List<View> keys = new ArrayList<>();
        Set<Integer> drawn = new HashSet<>();     // each line icon once: a second maps app keeps its own icon
        for (int i = 0; i < SLOTS; i++) {
            final int slot = i;
            final String pkg = sp.getString("dock" + i, null);
            if (pkg == null || (appsLoaded && !byPkg.containsKey(pkg))) continue;
            ImageButton b = dockButton();
            AppEntry e = byPkg.get(pkg);
            int line = lineIcon(pkg);
            if (line != 0 && drawn.add(line)) { b.setImageResource(line); b.setImageTintList(look.csl(look.text)); b.setTag("line"); }
            else if (e != null && e.icon != null) b.setImageBitmap(e.icon);
            b.setContentDescription(e == null ? "App" : e.label);
            b.setOnClickListener(v -> { if (drawerOpen) hideDrawer(); launch(pkg); });
            b.setOnLongClickListener(v -> { pickDock(slot); return true; });
            keys.add(b);
        }
        if (sp.getBoolean("voiceKey", false)) keys.add(sysKey(R.drawable.ic_mic, "Voice control", v -> { if (drawerOpen) hideDrawer(); talk(); }, null));
        if (camKeyAt() == 1 || camKeyAt() == 2) keys.add(sysKey(R.drawable.ic_cam, "Dash cam", v -> { if (drawerOpen) hideDrawer(); openCam(); }, v -> { showCamSettings(); return true; }));
        allBtn = sysKey(R.drawable.ic_grid, "All apps", v -> { if (drawerOpen) hideDrawer(); else showDrawer(); }, v -> { addDockApp(); return true; });
        dockForDrawer(drawerOpen);
        keys.add(allBtn);
        keys.add(sysKey(R.drawable.ic_sliders, "Settings", v -> { if (drawerOpen) hideDrawer(); showSettings(); }, null));

        int ends = dk(20);
        if (port) dock.setPadding(ends, 0, ends, 0); else dock.setPadding(0, ends, 0, ends);
        int room = (port ? getResources().getDisplayMetrics().widthPixels - 2 * dk(20) : dock.getHeight() > 0 ? dock.getHeight() : dk(612)) - 2 * ends;
        dockBtn = Math.min(dk(76), room / keys.size()) & ~1;
        int line = Math.max(24, Math.round(dockBtn * 0.49f / 12) * 12);      // the icons are drawn on a grid of 24: at 36 or 48 px their lines fall on whole dots
        for (int i = 0; i < keys.size(); i++) {
            if (i > 0) {
                View g = new View(this);
                dock.addView(g, port ? new LinearLayout.LayoutParams(0, 1, 1f) : new LinearLayout.LayoutParams(1, 0, 1f));
            }
            ImageButton b = (ImageButton) keys.get(i);
            // app icons are rendered at exactly iconPx: pad so they're drawn 1:1 (no blurry rescale)
            int p = "line".equals(b.getTag()) ? (dockBtn - line) / 2 : Math.max(0, (dockBtn - iconPx) / 2);
            b.setPadding(p, p, p, p);
            if (!"line".equals(b.getTag())) b.setScaleType(ImageView.ScaleType.CENTER);
            dock.addView(b, new LinearLayout.LayoutParams(dockBtn, dockBtn));
        }
    }

    /** Maps, music and phone get CarDash's own line icon on the rail; everything else keeps the app's icon. */
    int lineIcon(String pkg) {
        if (pkg.equals(player())) return R.drawable.ic_note;
        if (pkg.equals(mapsPkg)) return R.drawable.ic_map;
        return pkg.equals(phonePkg) ? R.drawable.ic_phone : 0;
    }

    String mapsPkg, phonePkg;     // found with the app list, off the UI thread

    void resetDock() {
        SharedPreferences.Editor ed = sp.edit().remove("dockInit");
        for (int i = 0; i < SLOTS; i++) ed.remove("dock" + i);
        ed.apply();
        buildDock();
        toast("App rail reset");
    }

    void addDockApp() {
        for (int i = 0; i < SLOTS; i++) {
            String p = sp.getString("dock" + i, null);
            if (p == null || (appsLoaded && !byPkg.containsKey(p))) { pickDock(i); return; }
        }
        toast("The app rail is full. Long-press an app on it to change or remove it.");
    }

    /** One of CarDash's own keys on the rail: a line icon in the text colour. */
    ImageButton sysKey(int icon, String label, View.OnClickListener click, View.OnLongClickListener longClick) {
        ImageButton b = dockButton();
        b.setImageResource(icon);
        b.setImageTintList(look.csl(look.text));
        b.setTag("line");
        b.setContentDescription(label);
        b.setOnClickListener(click);
        if (longClick != null) b.setOnLongClickListener(longClick);
        return b;
    }

    ImageButton dockButton() {
        ImageButton b = new ImageButton(this);
        b.setBackground(look.rippleRound());
        b.setScaleType(ImageView.ScaleType.FIT_CENTER);
        Anim.press(b, 0.88f);
        return b;
    }

    void pickDock(int slot) {
        pickApp("App for the rail", sp.getString("dock" + slot, null), true, pkg -> {
            if (pkg == null) sp.edit().remove("dock" + slot).apply();
            else sp.edit().putString("dock" + slot, pkg).apply();
            buildDock();
        });
    }

    // ------------------------------------------------------------------ dialogs

    void pickApp(String title, String current, boolean allowClear, Consumer<String> done) {
        pickApp(title, current, allowClear, null, done);
    }

    /** @param top packages listed first (e.g. the music apps when choosing a player); the rest follow A-Z */
    void pickApp(String title, String current, boolean allowClear, Set<String> top, Consumer<String> done) {
        if (!appsLoaded) {
            toast("Loading apps…");
            loadApps(() -> pickApp(title, current, allowClear, top, done));
            return;
        }
        final List<AppEntry> list = new ArrayList<>();
        if (allowClear) {
            AppEntry none = new AppEntry();
            none.label = "— Empty slot —";
            list.add(none);
        }
        if (top != null && !top.isEmpty()) {
            for (AppEntry e : apps) if (top.contains(e.pkg)) list.add(e);
            for (AppEntry e : apps) if (!top.contains(e.pkg)) list.add(e);
        } else {
            list.addAll(apps);
        }
        BaseAdapter ad = new BaseAdapter() {
            @Override public int getCount() { return list.size(); }
            @Override public Object getItem(int p) { return list.get(p); }
            @Override public long getItemId(int p) { return p; }
            @Override public View getView(int p, View v, ViewGroup parent) {
                if (v == null) {
                    LinearLayout l = new LinearLayout(MainActivity.this);
                    l.setOrientation(LinearLayout.HORIZONTAL);
                    l.setGravity(Gravity.CENTER_VERTICAL);
                    l.setPadding(dp(20), dp(10), dp(20), dp(10));
                    l.addView(new ImageView(MainActivity.this), new LinearLayout.LayoutParams(dp(36), dp(36)));
                    TextView tv = new TextView(MainActivity.this);
                    tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
                    tv.setSingleLine(true);
                    tv.setEllipsize(TextUtils.TruncateAt.END);
                    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                    lp.leftMargin = dp(16);
                    l.addView(tv, lp);
                    v = l;
                }
                AppEntry e = list.get(p);
                LinearLayout l = (LinearLayout) v;
                ((ImageView) l.getChildAt(0)).setImageBitmap(e.icon);
                TextView tv = (TextView) l.getChildAt(1);
                tv.setText(e.label);
                boolean sel = e.pkg != null && e.pkg.equals(current);
                tv.setTextColor(sel ? look.accent : look.text);
                return v;
            }
        };
        new AlertDialog.Builder(this, dlg())
                .setTitle(title)
                .setAdapter(ad, (d, w) -> done.accept(list.get(w).pkg))
                .setNegativeButton("Cancel", null)
                .show();
    }

    void showSettings() { pages.open(Pages.SETTINGS); }

    int carColorIndex() {
        int c = sp.getInt("carColor", 0);
        for (int i = 0; i < CAR_COLORS.length; i++) if (CAR_COLORS[i] == c) return i;
        return -1;                             // a colour the owner mixed
    }

    // ------------------------------------------------------------------ wallpaper

    static final int REQ_WALL = 45, REQ_SAVE = 46, REQ_LOAD = 47;
    static final long WALL_AFTER_MS = 60_000;
    ImageView wallIv;
    boolean wallOn;                // the wallpaper is what shows, not the road
    String wallKey = "";           // what the picture in wallIv was made for
    long movedLast = Long.MIN_VALUE;

    int wall() { int w = sp.getInt("wall", 0); return w < 0 || w > Wall.OWN || w == Wall.OWN && !Wall.file(this).exists() ? 0 : w; }

    /** Paints the chosen wallpaper if what it depends on changed: which one, the colours, the screen. */
    void applyWall() {
        View all = findViewById(R.id.main);
        final int which = wall(), w = all.getWidth(), h = all.getHeight();
        if (which == Wall.OFF || w == 0) { wallKey = ""; wallCheck(); return; }
        final Look L = look;
        final String key = which + " " + L.theme + L.light + " " + w + "x" + h + (which == Wall.OWN ? " " + Wall.file(this).lastModified() : "");
        if (key.equals(wallKey)) { wallCheck(); return; }
        wallKey = key;
        bg.execute(() -> {
            final Bitmap b = Wall.make(this, which, L, w, h);
            ui.post(() -> {
                if (!key.equals(wallKey) || isDestroyed()) return;
                if (b == null) wallKey = "";
                wallIv.setImageBitmap(b);
                wallCheck();
            });
        });
    }

    /** The wallpaper shows once the car has stood for a minute; the road is back as soon as it moves. */
    void wallCheck() {
        if (wallIv == null) return;
        long now = SystemClock.elapsedRealtime();
        if (lastSpeed >= 2f && now - lastFix < 5000) movedLast = now;
        boolean parked = movedLast == Long.MIN_VALUE || now - movedLast > WALL_AFTER_MS;
        boolean want = !wallKey.isEmpty() && wallIv.getDrawable() != null && (parked || sp.getBoolean("wallDrive", false));
        if (want == wallOn) { if (wallKey.isEmpty() && wallIv.getVisibility() != View.VISIBLE) wallIv.setImageDrawable(null); return; }
        wallOn = want;
        if (glass != null) glass.again();
        wallIv.animate().cancel();
        carBox.setVisibility(View.VISIBLE);
        if (want) wallIv.setVisibility(View.VISIBLE);
        Runnable done = () -> {
            if (wallOn) carBox.setVisibility(View.INVISIBLE);          // under the picture: nothing there to draw
            else { wallIv.setVisibility(View.GONE); if (wallKey.isEmpty()) wallIv.setImageDrawable(null); }
        };
        syncDriveActive();
        if (resumed) wallIv.animate().alpha(want ? 1f : 0f).setDuration(want ? 900 : 350).withEndAction(done).start();
        else { wallIv.setAlpha(want ? 1f : 0f); done.run(); }
    }

    void setWall(int w) {
        if (w == Wall.OWN && !Wall.file(this).exists()) { pickFile("image/*", REQ_WALL); return; }
        sp.edit().putInt("wall", w).apply();
        applyWall();
    }

    /** Android's file picker, for a picture or a backup. */
    void pickFile(String type, int req) {
        for (String act : new String[]{Intent.ACTION_OPEN_DOCUMENT, Intent.ACTION_GET_CONTENT})
            try { startActivityForResult(new Intent(act).addCategory(Intent.CATEGORY_OPENABLE).setType(type), req); return; } catch (Exception ignored) { }
        if (req == REQ_LOAD) { backups.found(); return; }
        new AlertDialog.Builder(this, dlg()).setTitle("No file picker")
                .setMessage("This head unit has no app for choosing a file. Install a file manager or a gallery app, and try again.")
                .setPositiveButton("OK", null).show();
    }

    void onWallPicked(Uri uri) {
        bg.execute(() -> {
            final String err = Wall.take(this, uri);
            ui.post(() -> { if (err != null) toast(err); else setWall(Wall.OWN); });
        });
    }

    final Backups backups = new Backups(this);

    int carStyle() { return sp.getInt("carStyle", CarArt.HATCH) == CarArt.SEDAN ? CarArt.SEDAN : CarArt.HATCH; }

    void pickCarStyle() {
        new AlertDialog.Builder(this, dlg())
                .setTitle("Car style")
                .setSingleChoiceItems(CAR_STYLE_NAMES, carStyle(), (d, w) -> {
                    sp.edit().putInt("carStyle", w).apply();
                    applyCar();
                    d.dismiss();
                })
                .show();
    }

    /** Push style + colour + theme to the dashboard car (cross-fades) and the screensaver car. */
    int carView() { return sp.getInt("carView", DriveView.REAR) == DriveView.REAR ? DriveView.REAR : DriveView.TOP; }

    String plateText() { return sp.getString("plate", "CARDASH"); }

    void pickCarView() {
        String[] names = {"Top-down (bird's-eye)", "Behind the car (chase cam, number plate)"};
        new AlertDialog.Builder(this, dlg())
                .setTitle("Car view")
                .setSingleChoiceItems(names, carView(), (d, w) -> {
                    sp.edit().putInt("carView", w).apply();
                    applyCar();
                    d.dismiss();
                })
                .show();
    }

    /** Number plate text for the chase-cam view: letters, digits, space, dash, dot; up to 10. */
    void pickPlate() {
        final android.widget.EditText et = new android.widget.EditText(this);
        et.setSingleLine(true);
        et.setText(plateText());
        et.setSelectAllOnFocus(true);
        et.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22);
        et.setTypeface(android.graphics.Typeface.create("sans-serif-condensed", android.graphics.Typeface.BOLD));
        et.setLetterSpacing(0.08f);
        et.setTextColor(look.text);
        et.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS
                | android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        et.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.AllCaps(), new android.text.InputFilter.LengthFilter(10),
                (src, st, en, dst, ds, de) -> {
                    StringBuilder b = new StringBuilder();
                    for (int i = st; i < en; i++) {
                        char ch = src.charAt(i);
                        if (Character.isLetterOrDigit(ch) || ch == ' ' || ch == '-' || ch == '.') b.append(ch);
                    }
                    return b.length() == en - st ? null : b;
                }});
        FrameLayout box = new FrameLayout(this);
        int p = dp(22);
        box.setPadding(p, dp(8), p, 0);
        box.addView(et);
        AlertDialog dl = new AlertDialog.Builder(this, dlg())
                .setTitle("Number plate (chase-cam view)")
                .setView(box)
                .setPositiveButton("Save", (d, w) -> {
                    sp.edit().putString("plate", et.getText().toString().trim().replaceAll("\\s+", " ")).apply();
                    applyCar();
                })
                .setNeutralButton("Clear", (d, w) -> { sp.edit().putString("plate", "").apply(); applyCar(); })
                .setNegativeButton("Cancel", null)
                .create();
        if (dl.getWindow() != null) dl.getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE);
        dl.show();
        et.requestFocus();
    }

    /** Seen from above the car stands clear of the island and the status pill; upright, clear of the pill. */
    void padScene() {
        boolean top = carView() == DriveView.TOP;
        drive.setPadding(0, top ? dk(80) : 0, 0, top || port ? dk(74) : 0);
    }

    void applyCar() {
        applyBadge();
        padScene();
        drive.setLook(carView(), carStyle(), carColor(), look.light, plateText(), look.bg);
        saver.setCar(sp.getBoolean("saverCar", true) ? carStyle() : -1, sp.getInt("carColor", 0));
        saver.setCat(sp.getBoolean("saverCat", true));
        saver.setStyle(saverStyle());
    }

    // ------------------------------------------------------------------ boot-lid badge (owner's own)

    static final int REQ_BADGE = 43;
    Bitmap badgeImg;
    int badgeImgVer = -1;

    int badgeMode() { return sp.getInt("badgeMode", CarArt.Badge.NONE); }

    String badgeLabel() {
        switch (badgeMode()) {
            case CarArt.Badge.TEXT: return sp.getString("badgeText", "");
            case CarArt.Badge.IMAGE: return "your image" + (sp.getBoolean("badgeChrome", true) ? ", chrome" : "");
            default: return "none";
        }
    }

    /** Hands the car view the current badge; the image is read from disk only when it changed. */
    void applyBadge() {
        final int mode = badgeMode(), imgVer = sp.getInt("badgeImgVer", 0);
        final String text = sp.getString("badgeText", "");
        final boolean chrome = sp.getBoolean("badgeChrome", true);
        final int ver = java.util.Arrays.hashCode(new Object[]{mode, text, chrome, imgVer});
        if (mode != CarArt.Badge.IMAGE) { drive.setBadge(new CarArt.Badge(mode, text, null, chrome, ver)); return; }
        if (badgeImgVer == imgVer && badgeImg != null) { drive.setBadge(new CarArt.Badge(mode, text, badgeImg, chrome, ver)); return; }
        // a small PNG (max 256 px): read it right here so the car is rendered once, with the badge on
        badgeImg = Badges.load(this);
        badgeImgVer = imgVer;
        drive.setBadge(new CarArt.Badge(badgeImg == null ? CarArt.Badge.NONE : mode, text, badgeImg, chrome, ver));
    }

    void showBadgeMenu() {
        final int mode = badgeMode();
        final boolean chrome = sp.getBoolean("badgeChrome", true);
        java.util.List<String> labels = new ArrayList<>();
        java.util.List<Runnable> acts = new ArrayList<>();
        labels.add("None" + (mode == CarArt.Badge.NONE ? "   \u2713" : ""));
        acts.add(() -> setBadgeMode(CarArt.Badge.NONE));
        labels.add("Chrome lettering…" + (mode == CarArt.Badge.TEXT ? "   \u2713  " + sp.getString("badgeText", "") : "")
                + "   (e.g. your model name)");
        acts.add(() -> editText("Badge lettering (up to 12 characters)", sp.getString("badgeText", ""), v -> {
            String t = v.trim();
            if (t.length() > 12) t = t.substring(0, 12);
            sp.edit().putString("badgeText", t).apply();
            setBadgeMode(t.isEmpty() ? CarArt.Badge.NONE : CarArt.Badge.TEXT);
        }));
        labels.add("Your own badge image…" + (mode == CarArt.Badge.IMAGE ? "   \u2713" : "") + "   (PNG or JPG from this head unit)");
        acts.add(this::pickBadgeImage);
        if (mode == CarArt.Badge.IMAGE) {
            labels.add("Image finish:  " + (chrome ? "chrome" : "original colours"));
            acts.add(() -> { sp.edit().putBoolean("badgeChrome", !chrome).apply(); applyBadge(); });
        }
        new AlertDialog.Builder(this, dlg())
                .setTitle("Badge on the back of the car  ·  shows in the \"behind the car\" view")
                .setItems(labels.toArray(new String[0]), (d, w) -> acts.get(w).run())
                .setNegativeButton("Close", null)
                .show();
    }

    void setBadgeMode(int m) {
        sp.edit().putInt("badgeMode", m).apply();
        applyBadge();
        if (m != CarArt.Badge.NONE && carView() != DriveView.REAR) toast("Set Car view to \"behind the car\" to see the badge");
    }

    /** Any image the owner has on the unit: a file manager or gallery hands it over, CarDash cuts it out. */
    void pickBadgeImage() {
        Intent open = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*");
        Intent get = new Intent(Intent.ACTION_GET_CONTENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*");
        for (Intent i : new Intent[]{open, get}) {
            try { startActivityForResult(i, REQ_BADGE); return; } catch (Exception ignored) { }
        }
        new AlertDialog.Builder(this, dlg()).setTitle("No file picker")
                .setMessage("This head unit has no app for choosing a file. Install a file manager (or a gallery app), "
                        + "copy your badge image (PNG with a transparent background is best) to the unit, and try again.")
                .setPositiveButton("OK", null).show();
    }

    void onBadgePicked(final Uri uri) {
        toast("Preparing your badge…");
        bg.execute(() -> {
            final String err = Badges.importImage(this, uri);
            ui.post(() -> {
                if (err != null) { toast(err); return; }
                sp.edit().putInt("badgeImgVer", sp.getInt("badgeImgVer", 0) + 1).apply();
                setBadgeMode(CarArt.Badge.IMAGE);
                toast("Badge added");
            });
        });
    }

    // ------------------------------------------------------------------ the island

    class IslandHost implements IslandView.Host {
        @Override public void islandPrev() { skip(false); }
        @Override public void islandPlayPause() { playPause(); }
        @Override public void islandNext() { skip(true); }
        @Override public void islandOpenPlayer() { openPlayer(); }
        @Override public void islandClock() { if (drawerOpen) hideDrawer(); pages.close(); showSaver(true); }
        @Override public void islandBackToLink() { openLink(); }
        @Override public void islandSettings() { pages.section = 2; pages.open(Pages.SETTINGS); }
        @Override public void islandSeek(float p) {
            if (ctl == null || duration <= 0) return;
            ctl.getTransportControls().seekTo((long) (p * duration));
        }
        @Override public void islandHush() { hushVoice(); }
        @Override public void islandOpenHealth() { warnSeen = warnKey(); watchCar(); pages.open(warnSeen >= 100 ? Pages.TYRES : Pages.HEALTH); }
        @Override public void islandOpenCar() { pages.open(Pages.CAR); }
        @Override public void islandOpenNav() { fire(navOpen); }
        @Override public void islandOpenMessage() { fire(msgOpen); }
        @Override public boolean islandMoving() { return lastSpeed >= 1.4f && SystemClock.elapsedRealtime() - lastFix < 5000; }
        @Override public void islandRead() { readAloud(msgFrom, msgText); }
        @Override public void islandAnswer(boolean yes) {
            fire(yes ? callAnswer : callDecline);
            if (!yes) island.setCall(null, false, false);
        }
    }

    // Kept only while they are on the island, in memory: never written to the settings or the logs.
    String callKey, navKey, msgKey, msgFrom, msgText;
    android.app.PendingIntent callAnswer, callDecline, navOpen, msgOpen;

    final MediaListener.Sink noteSink = new NoteSink();
    class NoteSink implements MediaListener.Sink {
        @Override public void onNote(MediaListener.Note n) {
            if (n.kind == MediaListener.CALL) {
                callKey = n.key;
                callAnswer = n.answer;
                callDecline = n.decline;
                if (saverOn && n.answer != null) hideSaver();
                island.setCall(n.title, n.answer != null, n.decline != null);
            } else if (n.kind == MediaListener.NAV) {
                navKey = n.key;
                navOpen = n.open;
                island.setNav(n.title, n.text, n.icon);
                turnNow = Turn.of(n.title, n.text);
                turnIcon = n.icon;
                showTurn();
            } else {
                msgKey = n.key;
                msgOpen = n.open;
                msgFrom = n.title;
                msgText = n.text;
                island.showMessage(n.title, n.text);
            }
        }

        @Override public void onNoteGone(String key) {
            if (key.equals(callKey)) { callKey = null; callAnswer = callDecline = null; island.setCall(null, false, false); }
            if (key.equals(navKey)) { navKey = null; navOpen = null; island.setNav(null, null, null); turnNow = null; turnIcon = null; showTurn(); }
            if (key.equals(msgKey)) { msgKey = null; msgOpen = null; island.clearMessage(); }
        }
    }

    /** Leaving the dashboard: what was on the island from other apps is dropped. A call or route still going on comes back with it. */
    void hush() {
        callKey = navKey = msgKey = msgFrom = msgText = null;
        callAnswer = callDecline = navOpen = msgOpen = null;
        island.setCall(null, false, false);
        island.setNav(null, null, null);
        turnNow = null;
        turnIcon = null;
        showTurn();
        island.clearMessage();
        if (voice != null) voice.stop();
    }

    void fire(android.app.PendingIntent p) {
        if (p == null) return;
        try { p.send(); } catch (Exception e) { toast("That app didn't respond"); }
    }

    void setIsland(boolean on) {
        sp.edit().putBoolean("island", on).apply();
        island.enabled = on;
        island.update();
    }

    static final String[] MOTIONS = {"Automatic", "Everything moves", "Calm", "Still"};
    static final String[] MOTIONS_ABOUT = {"Automatic", "Everything moves. For a stronger unit", "Calm. The bars move a little slower, no glow", "Still. The bars stand still"};
    final Sound sound = new Sound();

    int islandMotion() {
        int m = choice("islandMotion", 0, MOTIONS.length);
        return m == 0 ? unit.tier == Unit.LIGHT ? IslandView.CALM : IslandView.FULL : m - 1;
    }

    void pickMotion() {
        new AlertDialog.Builder(this, dlg()).setTitle("Movement on the island").setSingleChoiceItems(MOTIONS_ABOUT, choice("islandMotion", 0, MOTIONS.length), (d, w) -> {
            d.dismiss();
            sp.edit().putInt("islandMotion", w).apply();
            island.setMotion(islandMotion());
            syncIsland();
        }).setNegativeButton("Cancel", null).show();
    }

    /** The bars move, and listen, only while they can be seen. */
    void syncIsland() {
        boolean up = resumed && !saverOn && !camOpen;
        island.setAwake(up);
        boolean want = up && island.enabled && island.playing && island.moves() != IslandView.STILL && sp.getBoolean("islandReal", false)
                && checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED;
        if (!sound.turn(want)) {
            sp.edit().putBoolean("islandReal", false).apply();
            toast("This unit doesn't let apps follow the sound. The bars move by themselves");
        }
    }

    void setFollow(boolean on) {
        if (on && checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, REQ_BARS);
            return;
        }
        sp.edit().putBoolean("islandReal", on).apply();
        syncIsland();
    }

    void setIslandNotes(boolean on) {
        sp.edit().putBoolean("islandNotes", on).apply();
        MediaListener.attach(noteSink, on);
        if (!on) hush();
        else if (!listenerOk()) openListenerSettings();
    }

    android.speech.tts.TextToSpeech voice;
    boolean voiceReady;

    /** The unit's own voice, started the first time it is needed. The music dips while it speaks. */
    void readAloud(final String who, final String text) {
        if (who == null) return;
        if (voice != null && voiceReady) { speak(who, text); return; }
        if (voice != null) return;               // still starting
        voice = new android.speech.tts.TextToSpeech(getApplicationContext(), st -> ui.post(() -> {
            if (voice == null) return;
            voiceReady = st == android.speech.tts.TextToSpeech.SUCCESS;
            if (voiceReady) { speak(who, text); return; }
            voice.shutdown();
            voice = null;
            toast("This unit has no voice installed. Add one in Android settings, under Text-to-speech.");
        }));
    }

    void speak(String who, String text) {
        final android.media.AudioAttributes aa = new android.media.AudioAttributes.Builder()
                .setUsage(android.media.AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
                .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SPEECH).build();
        final android.media.AudioFocusRequest f = new android.media.AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                .setAudioAttributes(aa).build();
        voice.setAudioAttributes(aa);
        voice.setOnUtteranceProgressListener(new android.speech.tts.UtteranceProgressListener() {
            @Override public void onStart(String id) { }
            @Override public void onDone(String id) { am.abandonAudioFocusRequest(f); }
            @Override public void onError(String id) { am.abandonAudioFocusRequest(f); }
            @Override public void onStop(String id, boolean interrupted) { am.abandonAudioFocusRequest(f); }
        });
        am.requestAudioFocus(f);
        voice.speak(who.isEmpty() ? text : "Message from " + who + ". " + text, android.speech.tts.TextToSpeech.QUEUE_FLUSH, null, "msg");
    }

    // ------------------------------------------------------------------ the car's own readings

    static final int[] DOORS = {CarCodec.DOOR_FL, CarCodec.DOOR_FR, CarCodec.DOOR_RL, CarCodec.DOOR_RR, CarCodec.BOOT, CarCodec.BONNET};

    /** Which side the driver sits on: decides which front door is "the driver's". Guessed from the time zone, changeable. */
    boolean driverRight() {
        if (sp.contains("driverRight")) return sp.getBoolean("driverRight", true);
        String z = java.util.TimeZone.getDefault().getID();
        return z.matches("(Australia/.*|Pacific/(Auckland|Fiji|Port_Moresby)|Europe/(London|Dublin|Malta|Jersey|Guernsey|Isle_of_Man)|Asia/(Nicosia|"
                + "Kolkata|Calcutta|Dhaka|Karachi|Colombo|Kathmandu|Thimphu|Tokyo|Hong_Kong|Macau|Singapore|Kuala_Lumpur|Kuching|Bangkok|Jakarta|"
                + "Makassar|Jayapura|Brunei)|Africa/(Johannesburg|Nairobi|Kampala|Dar_es_Salaam|Lusaka|Harare|Maputo|Blantyre|Gaborone|Windhoek|"
                + "Maseru|Mbabane)|Indian/(Mauritius|Maldives|Mahe)|America/(Jamaica|Barbados|Port_of_Spain|Guyana|Nassau))");
    }

    /** 1 open, 0 shut, NaN not known; sides sorted out for this car. */
    float door(int d) {
        CarCodec.Values v = car.values;
        boolean swap = sp.getBoolean("carSwap", false);
        int k = !swap ? d : d == CarCodec.DOOR_FL ? CarCodec.DOOR_FR : d == CarCodec.DOOR_FR ? CarCodec.DOOR_FL
                : d == CarCodec.DOOR_RL ? CarCodec.DOOR_RR : d == CarCodec.DOOR_RR ? CarCodec.DOOR_RL : d;
        float x = v.get(k);
        if (!Float.isNaN(x) || k > CarCodec.DOOR_FR) return x;
        return v.get((k == CarCodec.DOOR_FR) == driverRight() ? CarCodec.DOOR_DRIVER : CarCodec.DOOR_PASS);
    }

    /** What is open, in words; "" if everything CarDash can see is shut, null if it can't see any door. */
    String openDoors() {
        String first = null;
        int n = 0, known = 0;
        for (int d : DOORS) {
            float x = door(d);
            if (Float.isNaN(x)) continue;
            known++;
            if (x == 1f) { n++; if (first == null) first = CarCodec.NAMES[d]; }
        }
        return known == 0 ? null : n == 0 ? "" : n == 1 ? first + " open" : n + " doors open";
    }

    final TextView[] tileNum = new TextView[3], tileUnit = new TextView[3], tileName = new TextView[3];

    void buildCarTiles() {
        if (carTiles.getChildCount() == 0) for (int i = 0; i < 3; i++) {
            LinearLayout col = new LinearLayout(this), row = new LinearLayout(this);
            col.setOrientation(LinearLayout.VERTICAL);
            tileNum[i] = new TextView(this);
            tileUnit[i] = new TextView(this);
            tileName[i] = new TextView(this);
            tileNum[i].setTypeface(getResources().getFont(R.font.num_medium));
            tileNum[i].setFontFeatureSettings("tnum");
            tileUnit[i].setTypeface(getResources().getFont(R.font.num_medium));
            tileName[i].setTypeface(getResources().getFont(R.font.ui));
            tileNum[i].setIncludeFontPadding(false);
            tileUnit[i].setIncludeFontPadding(false);
            LinearLayout.LayoutParams ul = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            ul.leftMargin = dp(4);
            row.addView(tileNum[i]);
            row.addView(tileUnit[i], ul);
            col.addView(row);
            col.addView(tileName[i]);
            carTiles.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }
        for (int i = 0; i < 3; i++) { px(tileNum[i], dk(34)); px(tileUnit[i], dk(19)); px(tileName[i], dk(17)); }
    }

    static String carValue(int key, float v) {
        if (Float.isNaN(v)) return null;
        return key == CarCodec.VOLT ? String.format(Locale.US, "%.1f", v) : Integer.toString(Math.round(v));
    }

    static final int[] TILE_KEYS = {CarCodec.FUEL, CarCodec.FUEL_L, CarCodec.VOLT, CarCodec.OUTSIDE, CarCodec.COOLANT, CarCodec.RPM};
    static final String[] TILE_UNITS = {"%", "L", "V", "°C", "°C", "rpm"};

    // ---- trips and car care

    int cardPage = Pages.CAR;                  // what a tap on the car card opens

    TripLog trips() { return TripService.log(this); }

    boolean tripsOn() { return sp.getBoolean("trips", false); }

    // ---- parking

    boolean parkOn() { return sp.getBoolean("park", false); }

    /** Latitude and longitude of the car, or null. */
    double[] spot() {
        Park p = TripService.park(this);
        if (parkOn() && p.known()) return new double[]{p.lat, p.lon};
        return Double.isNaN(trips().lat) ? null : new double[]{trips().lat, trips().lon};
    }

    void parkChanged() { pages.parkChanged(); if (saverOn) saverFacts(); }

    /** @param end 0 = off */
    void setParkTimer(long end) {
        TripService.park(this).stay(end);
        TripService.keep(this);
        parkChanged();
    }

    /** "45 min left to park", or null without a timer. */
    String parkLine() {
        Park p = TripService.park(this);
        if (p.until == 0) return null;
        long m = p.left(TripService.now());
        return m <= 0 ? "Parking time is up" : (m < 60 ? m + " min" : m / 60 + " h " + m % 60 + " min") + " left to park";
    }

    private void parkMinute() {
        Park p = TripService.park(this);
        if (!p.tell(TripService.now())) return;
        TripService.keep(this);
        beep();
        toast(parkLine());
    }

    // ---- distance lines on the reversing camera

    GuideView guide;

    void showGuide() {
        if (guide == null) { guide = new GuideView(this); rearAspect.addView(guide); }
        vis(guide, sp.getBoolean("guides", true) || guide.adjusting);
    }

    void lineUp() {
        if (rearMode() != 1) { toast("Choose the head unit's camera first: Settings, Cameras"); return; }
        openCam();
        if (!camOpen) return;                          // it asked something first
        switchCam(REAR);
        showGuide();
        guide.adjust(true);
        showGuide();
        ui.removeCallbacks(hideCamBar);
        camBar.setVisibility(View.INVISIBLE);
    }

    void tripChanged() {                       // at most every 5 s while a trip is on
        if (!car.live && !shows(Board.TRIP)) renderCar();
        renderTrip();
        pages.tripChanged();
    }

    /** A distance in the owner's units, as {number, unit}. */
    String[] far(double metres) {
        double d = metres / (mph() ? 1609.344 : 1000);
        return new String[]{String.format(Locale.US, d < 100 ? "%.1f" : "%,.0f", d), mph() ? "mi" : "km"};
    }

    String farText(double metres) { String[] f = far(metres); return f[0] + " " + f[1]; }

    static String lasted(long ms) {
        long m = Math.round(ms / 60_000.0);
        return m < 60 ? m + " min" : m / 60 + " h " + m % 60 + " min";
    }

    /** "Oil and filter due in 300 km", or null when nothing is due soon. */
    String serviceDue() {
        long now = System.currentTimeMillis();
        TripLog.Job j = trips().due(now);
        return j == null ? null : j.name + " " + jobDue(j, now, true);
    }

    /** @param brief only the limit that is near, for the one line on the dashboard */
    String jobDue(TripLog.Job j, long now, boolean brief) {
        double km = trips().odo() < 0 ? Double.NaN : j.kmLeft(trips().odo()), days = j.daysLeft(now);
        if (km <= 0 || days <= 0) return "is overdue";
        if (brief && km <= 500) days = Double.NaN;
        else if (brief && days <= 14) km = Double.NaN;
        StringBuilder b = new StringBuilder("due in ");
        if (!Double.isNaN(km)) b.append(farText(Math.rint(km / 10) * 10_000).replace(".0 ", " "));
        if (!Double.isNaN(km) && !Double.isNaN(days)) b.append(" or ");
        if (!Double.isNaN(days)) b.append(days < 60 ? Math.round(days) + " days" : Math.round(days / 30.4) + " months");
        return Double.isNaN(km) && Double.isNaN(days) ? "needs an odometer reading" : b.toString();
    }

    // ---- routines

    static MainActivity live;                  // for TripService: the dashboard, also while it is behind another app
    Boolean wasNight;

    Routines routines() { return TripService.routines(this); }

    void saveRoutines() {
        sp.edit().putString("routines", routines().text()).apply();
        TripService.sync(this);
    }

    /**
     * Has the car been started since the last time? True after a boot, or after ten minutes asleep. The
     * unit may close CarDash seconds after waking, so what was seen last is kept in the settings.
     */
    private boolean carStarted(boolean mark) {
        int boot = Boot.count(this);
        long gap = SystemClock.elapsedRealtime() - SystemClock.uptimeMillis(), was = sp.getLong("rtGap", -1);
        boolean fresh = was < 0 || sp.getInt("rtBoot", -2) != boot || gap - was >= NEW_SESSION_MS;
        if (mark || !fresh && Math.abs(gap - was) > 5000) sp.edit().putLong("rtGap", gap).putInt("rtBoot", boot).apply();
        return fresh;
    }

    private final Runnable started = () -> {
        if (!resumed || !carStarted(true)) return;         // marked only now: closed before this, the next start does it
        routineEvent(Routines.START);
    };

    void routineStart() {
        if (!carStarted(false)) return;
        ui.removeCallbacks(started);
        ui.postDelayed(started, 6000);                      // the unit's own start-up comes first
    }

    void routineEvent(int event) { for (Routines.Rule r : routines().rules) if (r.when == event) routine(r); }

    /** Runs a rule if it is on and fits the time of day. */
    void routine(Routines.Rule r) {
        java.util.Calendar c = java.util.Calendar.getInstance();
        if (!r.on || !r.fits(c.get(java.util.Calendar.HOUR_OF_DAY) * 60 + c.get(java.util.Calendar.MINUTE), c.get(java.util.Calendar.DAY_OF_WEEK) - 1)) return;
        run(r);
    }

    void run(Routines.Rule r) {
        Diag.log("routine", Routines.WHEN[r.when] + ": " + r.acts.size() + " step(s)");
        for (int i = 0; i < r.acts.size(); i++) {
            final Routines.Act a = r.acts.get(i);
            ui.postDelayed(() -> act(a), i * 1200L);
        }
    }

    private void act(Routines.Act a) {
        switch (a.what) {
            case Routines.OPEN: launch(a.arg); break;
            case Routines.PLAY: if (!am.isMusicActive()) { if (ctl != null) ctl.getTransportControls().play(); else sendKey(KeyEvent.KEYCODE_MEDIA_PLAY); } break;
            case Routines.PAUSE: if (ctl != null) ctl.getTransportControls().pause(); else sendKey(KeyEvent.KEYCODE_MEDIA_PAUSE); break;
            case Routines.VOLUME:
                try { am.setStreamVolume(AudioManager.STREAM_MUSIC, Math.round(am.getStreamMaxVolume(AudioManager.STREAM_MUSIC) * Integer.parseInt(a.arg) / 100f), 0); }
                catch (RuntimeException e) { Diag.log("routine", "volume: " + e); }
                break;
            case Routines.SAVER:
                if (resumed) { showSaver(false); break; }
                comeBack();
                ui.postDelayed(() -> { if (resumed) showSaver(false); }, 1200);
                break;
            case Routines.HOME: if (!resumed) comeBack(); break;
            case Routines.LAYOUT: if (!useBoard(Board.find(boards, a.arg))) Diag.log("routine", "no such dashboard"); break;
            default: if (!a.arg.isEmpty()) readAloud("", a.arg); break;
        }
    }

    private void comeBack() { startSafe(First.toFront(this)); }

    // ---- voice control: a tap, one sentence, done. The unit's own speech service does the listening.

    private android.speech.SpeechRecognizer ear;
    private android.media.AudioFocusRequest earFocus;
    private final Runnable askOver = () -> island.setAsk(null, null);
    private final Runnable earLimit = () -> { if (ear != null) answer("I didn't hear anything", "Tap the microphone and try again", false); };

    boolean canHear() { return android.speech.SpeechRecognizer.isRecognitionAvailable(this); }

    void setVoiceKey(boolean on) {
        if (on && checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, REQ_MIC);
            return;
        }
        sp.edit().putBoolean("voiceKey", on).apply();
        buildDock();
    }

    void talk() {
        if (ear != null) { hushVoice(); return; }
        if (!canHear()) { answer("This unit has no speech service", "See Voice control in Settings", false); return; }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, REQ_MIC);
            return;
        }
        pages.close();
        ui.removeCallbacks(askOver);
        if (voice != null) voice.stop();
        earFocus = new android.media.AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE).build();
        am.requestAudioFocus(earFocus);
        island.setAsk("Listening", "Say \u201cplay music\u201d or \u201ctake me home\u201d");
        try {
            ear = android.speech.SpeechRecognizer.createSpeechRecognizer(this);
            ear.setRecognitionListener(new Ear());
            String lang = Locale.getDefault().getLanguage().equals("en") ? Locale.getDefault().toLanguageTag() : "en-US";
            ear.startListening(new Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                    .putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL, android.speech.RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    .putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE, lang)
                    .putExtra(android.speech.RecognizerIntent.EXTRA_CALLING_PACKAGE, getPackageName())
                    .putExtra(android.speech.RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                    .putExtra(android.speech.RecognizerIntent.EXTRA_PREFER_OFFLINE, cm.getActiveNetwork() == null)
                    .putExtra(android.speech.RecognizerIntent.EXTRA_MAX_RESULTS, 4));
            ui.postDelayed(earLimit, 15_000);
        } catch (RuntimeException e) {
            Diag.log("voice", "didn't start: " + e);
            answer("The speech service didn't start", "Try again, or check it in Android settings", false);
        }
    }

    /** Lets go of the microphone and gives the music back. */
    private void earOff() {
        ui.removeCallbacks(earLimit);
        if (ear != null) { try { ear.cancel(); ear.destroy(); } catch (RuntimeException ignored) { } ear = null; }
        if (earFocus != null) { am.abandonAudioFocusRequest(earFocus); earFocus = null; }
    }

    void hushVoice() {
        earOff();
        ui.removeCallbacks(askOver);
        if (island != null) island.setAsk(null, null);
    }

    private void answer(String text, String hint, boolean aloud) {
        earOff();
        island.setAsk(text, hint);
        ui.removeCallbacks(askOver);
        ui.postDelayed(askOver, 4500);
        if (aloud) readAloud("", text);
    }

    private class Ear implements android.speech.RecognitionListener {
        private List<String> words(Bundle b) {
            List<String> l = b == null ? null : b.getStringArrayList(android.speech.SpeechRecognizer.RESULTS_RECOGNITION);
            return l == null ? new ArrayList<>() : l;
        }
        @Override public void onPartialResults(Bundle b) {
            List<String> l = words(b);
            if (ear != null && !l.isEmpty() && l.get(0) != null && !l.get(0).isEmpty()) island.setAsk(l.get(0), "Listening");
        }
        @Override public void onResults(Bundle b) { if (ear != null) heard(words(b)); }
        @Override public void onError(int e) {
            if (ear == null) return;
            Diag.log("voice", "error " + e);
            boolean net = e == android.speech.SpeechRecognizer.ERROR_NETWORK || e == android.speech.SpeechRecognizer.ERROR_NETWORK_TIMEOUT || e == android.speech.SpeechRecognizer.ERROR_SERVER;
            boolean quiet = e == android.speech.SpeechRecognizer.ERROR_NO_MATCH || e == android.speech.SpeechRecognizer.ERROR_SPEECH_TIMEOUT;
            answer(net ? "Speech needs internet here" : quiet ? "I didn't catch that" : "The speech service had a problem",
                    net ? "Or download English for offline use in the speech app" : "Tap the microphone and try again", false);
        }
        @Override public void onReadyForSpeech(Bundle b) { }
        @Override public void onBeginningOfSpeech() { }
        @Override public void onRmsChanged(float v) { }
        @Override public void onBufferReceived(byte[] b) { }
        @Override public void onEndOfSpeech() { }
        @Override public void onEvent(int t, Bundle b) { }
    }

    void heard(List<String> guesses) {
        Voice.Order o = Voice.of(guesses);
        Diag.log("voice", "order " + o.what);              // never the words
        int max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
        String said = guesses.isEmpty() ? "" : guesses.get(0);
        switch (o.what) {
            case Voice.PLAY: answer("Playing", said, false); act(new Routines.Act(Routines.PLAY, "")); break;
            case Voice.PAUSE: answer("Paused", said, false); act(new Routines.Act(Routines.PAUSE, "")); break;
            case Voice.NEXT: answer("Next song", said, false); skip(true); break;
            case Voice.PREVIOUS: answer("Previous song", said, false); skip(false); break;
            case Voice.PLAY_THIS: {
                answer("Looking for " + o.arg, player() == null ? said : "In " + labelOf(player()), false);
                Intent i = new Intent(android.provider.MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH)
                        .putExtra(android.provider.MediaStore.EXTRA_MEDIA_FOCUS, "vnd.android.cursor.item/*")
                        .putExtra(android.app.SearchManager.QUERY, o.arg).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                if (player() != null && tryStart(new Intent(i).setPackage(player()))) break;
                if (!tryStart(i)) answer("Your player can't search by voice", "Try \u201cplay music\u201d", false);
                break;
            }
            case Voice.LOUDER: case Voice.SOFTER: {
                int v = Math.max(0, Math.min(max, am.getStreamVolume(AudioManager.STREAM_MUSIC) + (o.what == Voice.LOUDER ? 1 : -1) * Math.max(1, max / 8)));
                answer(o.what == Voice.LOUDER ? "Louder" : "Softer", said, false);
                act(new Routines.Act(Routines.VOLUME, "" + Math.round(v * 100f / max)));
                break;
            }
            case Voice.VOLUME: answer("Volume " + o.arg + "%", said, false); act(new Routines.Act(Routines.VOLUME, o.arg)); break;
            case Voice.MUTE: answer("Sound switched", said, false); am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_TOGGLE_MUTE, 0); break;
            case Voice.GO: {
                answer("Finding the way", o.arg, false);
                String q = Uri.encode(o.arg);
                if (!tryStart(new Intent(Intent.ACTION_VIEW, Uri.parse("google.navigation:q=" + q)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        && !tryStart(new Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=" + q)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)))
                    answer("No maps app took that", "Install one, then try again", false);
                break;
            }
            case Voice.CALL: {
                String n = o.arg.replaceAll("[^0-9+*#]", "");
                if (n.length() >= 3 && !o.arg.matches(".*[a-z].*")) {
                    answer("Ready to call " + o.arg, "Press call on the next screen", false);
                    if (tryStart(new Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(n))).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))) break;
                }
                if (phonePkg == null) { answer("No phone app found", "Pick one for the app rail first", false); break; }
                answer("Opening the phone", "CarDash can't see your contacts, so pick the name there", false);
                launch(phonePkg);
                break;
            }
            case Voice.LINK:
                if (linkApp() == null) { answer("I can't find that app", "Choose it in Settings, Island", false); break; }
                answer("Opening " + linkName(), said, false);
                openLink();
                break;
            case Voice.OPEN: {
                List<String> names = new ArrayList<>();
                for (AppEntry e : apps) names.add(e.label);
                int i = Voice.app(o.arg, names);
                if (i < 0) { answer("I can't find " + o.arg, "Say the name as it is under the icon", false); break; }
                answer("Opening " + names.get(i), said, false);
                launch(apps.get(i).pkg);
                break;
            }
            case Voice.HOME: hushVoice(); if (drawerOpen) hideDrawer(); break;
            case Voice.SAVER: hushVoice(); showSaver(true); break;
            case Voice.CAR3D: hushVoice(); if (drawerOpen) hideDrawer(); pages.open(Pages.CAR3D); break;
            case Voice.SPORT: hushVoice(); if (drawerOpen) hideDrawer(); pages.open(Pages.SPORT); break;
            case Voice.CAMERA: hushVoice(); openCam(); break;
            case Voice.SETTINGS: hushVoice(); showSettings(); break;
            case Voice.APPS: hushVoice(); showDrawer(); break;
            case Voice.STOP: hushVoice(); break;
            case Voice.READ:
                if (msgFrom == null) { answer("No new message", sp.getBoolean("islandNotes", false) ? said : "Turn on Calls, messages and turns in Settings", false); break; }
                hushVoice();
                readAloud(msgFrom, msgText);
                break;
            case Voice.LAYOUT: {
                List<String> names = new ArrayList<>();
                for (Board b : boards) names.add(b.name);
                int i = Voice.app(o.arg, names);
                if (i < 0) { answer("No dashboard called " + o.arg, "You have " + android.text.TextUtils.join(", ", names), false); break; }
                answer("Dashboard: " + names.get(i), said, false);
                useBoard(i);
                break;
            }
            case Voice.WEATHER: {
                if (!weatherOn()) { answer("Weather is off", "Turn it on in Settings, Driving", true); break; }
                boolean old = sky.old(System.currentTimeMillis());
                answer(old ? "I have no fresh forecast" : degrees(sky.temp) + " degrees, " + weatherLine().toLowerCase(Locale.getDefault()), old ? "It needs internet" : said, true);
                break;
            }
            case Voice.TIME: answer("It's " + clockTv.getText(), said, true); break;
            case Voice.LIMIT: {
                int n = limitHere();
                answer(n > 0 ? "The limit is " + n : "I don't know the limit here", limitFeed.on() ? said : "Turn speed limits on in Settings, Driving", true);
                break;
            }
            case Voice.TYRES: {
                Tyres t = tyreFeed.tyres;
                if (!tyreFeed.on() || !t.any()) { answer("I can't read the tyres", tyreFeed.on() ? "No sensor has spoken yet" : "Turn tyre pressure on in Settings, Driving", true); break; }
                StringBuilder b = new StringBuilder();
                for (int i = 0; i < 4; i++) if (t.known(i)) b.append(b.length() == 0 ? "" : ", ").append(Tyres.NAMES[i]).append(' ').append(Tyres.show(t.kpa[i], tyreFeed.unit()));
                answer(tyreLine() != null ? tyreLine() : "Your tyres are fine", b.toString(), true);
                break;
            }
            case Voice.SPEED:
                answer(lastSpeed < 0 ? "No GPS yet" : Math.round(lastSpeed * (mph() ? 2.23694f : 3.6f)) + (mph() ? " miles" : " kilometres") + " an hour", said, true);
                break;
            case Voice.FUEL: {
                String v = car.live ? carValue(CarCodec.FUEL, car.values.get(CarCodec.FUEL)) : null;
                String l = car.live ? carValue(CarCodec.FUEL_L, car.values.get(CarCodec.FUEL_L)) : null;
                answer(v != null ? "The tank is " + v + " percent full" : l != null ? l + " litres left" : "I can't read the fuel level", v == null && l == null ? "It needs car data" : said, true);
                break;
            }
            case Voice.DOORS: {
                String d = car.live ? openDoors() : null;
                answer(d == null ? "I can't read the doors" : d.isEmpty() ? "All doors are closed" : d, d == null ? "It needs car data" : said, true);
                break;
            }
            case Voice.FAULTS: {
                String f = watch.now != Health.FINE ? Health.TITLE[watch.now] : faultLine();
                answer(f != null ? f : car.report != null ? "The car reports no faults" : "I can't read faults", f == null && car.report == null ? "It needs an OBD-II plug" : said, true);
                if (f != null) pages.open(Pages.HEALTH);
                break;
            }
            case Voice.PARKED:
                if (spot() == null) { answer("I don't know where the car was parked", "Turn parking on in Settings, Driving", true); break; }
                hushVoice();
                pages.open(Pages.PARK);
                break;
            case Voice.TRIP: {
                TripLog l = trips();
                TripLog.Trip t = l.cur != null ? l.cur : l.trips.isEmpty() ? null : l.trips.get(l.trips.size() - 1);
                answer(t == null || !tripsOn() ? "No trip to tell you about" : farText(t.m) + " in " + lasted(t.end - t.start), tripsOn() ? said : "Turn trips on in Settings", true);
                break;
            }
            default: answer("I didn't understand that", said.isEmpty() ? "Tap the microphone and try again" : "I heard: " + said, false); break;
        }
    }

    // ---- weather, from open-meteo.com; only when the owner turned it on

    Weather sky = new Weather();
    private long skyTried, skyGot;             // elapsedRealtime
    private int skyFails;
    private double skyLat = Double.NaN, skyLon, hereLat = Double.NaN, hereLon;
    private boolean skyBusy;
    final Runnable weatherTick = this::weatherLook;

    boolean weatherOn() { return sp.getBoolean("weather", false); }

    boolean fahrenheit() { return sp.getBoolean("fahrenheit", "US".equals(Locale.getDefault().getCountry())); }

    /** "19", or "–" when it isn't known. */
    String degrees(double c) { return Double.isNaN(c) ? "\u2013" : "" + Math.round(fahrenheit() ? c * 1.8 + 32 : c); }

    void setWeather(boolean on) {
        sp.edit().putBoolean("weather", on).apply();
        skyFails = 0;
        skyTried = 0;
        weatherLook();
    }

    /** A long way from where the forecast is for: get the one for here. */
    private void weatherMoved(Location l) {
        boolean first = Double.isNaN(hereLat);
        hereLat = l.getLatitude();
        hereLon = l.getLongitude();
        if (!weatherOn() || skyBusy) return;
        if (first && skyGot == 0 || skyGot != 0 && far(skyLat, skyLon) && SystemClock.elapsedRealtime() - skyTried > 10 * 60_000) { ui.removeCallbacks(weatherTick); ui.post(weatherTick); }
    }

    private boolean far(double lat, double lon) { return Math.abs(lat - hereLat) + Math.abs(lon - hereLon) > 0.25; }      // roughly 25 km

    private void weatherLook() {
        ui.removeCallbacks(weatherTick);
        if (sky.code < 0 && weatherOn()) try { sky = readWeather(sp.getString("weatherLast", "{}"), sp.getLong("weatherAt", 0)); } catch (org.json.JSONException ignored) { }
        renderWeather();
        if (!weatherOn() || !resumed) return;
        double lat = Double.isNaN(hereLat) ? sp.getFloat("lat", 999f) : hereLat, lon = Double.isNaN(hereLat) ? sp.getFloat("lon", 999f) : hereLon;
        long now = SystemClock.elapsedRealtime();
        boolean moved = skyGot != 0 && !Double.isNaN(hereLat) && far(skyLat, skyLon);
        // after a failure: 1, 2, 4 ... 30 minutes
        long wait = skyFails > 0 ? skyTried + Math.min(30, 1L << Math.min(5, skyFails - 1)) * 60_000 - now : skyGot != 0 && !moved ? skyGot + Weather.FRESH - now : 0;
        if (skyBusy || lat > 90) wait = Math.max(wait, 60_000);
        if (wait > 0) { ui.postDelayed(weatherTick, wait + 500); return; }
        if (cm == null || cm.getActiveNetwork() == null) { ui.postDelayed(weatherTick, 2 * 60_000); return; }
        skyBusy = true;
        skyTried = now;
        final String url = Weather.url(lat, lon);
        net.execute(() -> {
            String got = null;
            Weather w = null;
            String wrong = null;
            try { got = updater.get(url); w = readWeather(got, System.currentTimeMillis()); if (w.code < 0) wrong = "no weather in the answer"; }
            catch (Exception e) { wrong = e.getClass().getSimpleName(); }
            final String text = got, why = wrong;
            final Weather fresh = w;
            ui.post(() -> {
                skyBusy = false;
                if (why == null) {
                    skyFails = 0;
                    skyGot = SystemClock.elapsedRealtime();
                    skyLat = lat;
                    skyLon = lon;
                    sky = fresh;
                    sp.edit().putString("weatherLast", text).putLong("weatherAt", fresh.at).apply();
                } else { skyFails++; Diag.log("weather", "not fetched (" + why + ")"); }
                if (isDestroyed()) return;
                weatherLook();
            });
        });
    }

    /** Whatever the service leaves out stays unknown. */
    static Weather readWeather(String text, long at) throws org.json.JSONException {
        org.json.JSONObject o = new org.json.JSONObject(text), now = o.optJSONObject("current"), h = o.optJSONObject("hourly"), d = o.optJSONObject("daily");
        Weather w = new Weather();
        w.at = at;
        if (now != null) { w.temp = now.optDouble("temperature_2m"); w.code = now.optInt("weather_code", -1); }
        org.json.JSONArray hi = d == null ? null : d.optJSONArray("temperature_2m_max"), lo = d == null ? null : d.optJSONArray("temperature_2m_min");
        if (hi != null) w.high = hi.optDouble(0);
        if (lo != null) w.low = lo.optDouble(0);
        org.json.JSONArray t = h == null ? null : h.optJSONArray("time");
        if (t == null) return w;
        org.json.JSONArray ht = h.optJSONArray("temperature_2m"), hc = h.optJSONArray("weather_code"), hr = h.optJSONArray("precipitation_probability");
        int n = Math.min(72, t.length());
        w.hour = new long[n];
        w.hourTemp = new double[n];
        w.hourRain = new double[n];
        w.hourCode = new int[n];
        for (int i = 0; i < n; i++) {
            w.hour[i] = t.optLong(i);
            w.hourTemp[i] = ht == null ? Double.NaN : ht.optDouble(i);
            w.hourRain[i] = hr == null ? Double.NaN : hr.optDouble(i);
            w.hourCode[i] = hc == null ? -1 : hc.optInt(i, -1);
        }
        return w;
    }

    String hourText(long s) {
        java.util.Calendar c = java.util.Calendar.getInstance();
        c.setTimeInMillis(s * 1000);
        return DateFormat.is24HourFormat(this) ? String.format(Locale.US, "%02d:%02d", c.get(java.util.Calendar.HOUR_OF_DAY), c.get(java.util.Calendar.MINUTE))
                : new SimpleDateFormat("h a", Locale.getDefault()).format(c.getTime());
    }

    /** What matters most for the drive, in a few words. */
    String weatherLine() {
        long now = System.currentTimeMillis();
        if (sky.icy()) return "Roads may be icy";
        int i = sky.nextWet(now);
        if (i >= 0) return Weather.words(sky.hourCode[i]) + " around " + hourText(sky.hour[i]);
        i = sky.nextDry(now);
        return Weather.words(sky.code) + (i >= 0 ? " until " + hourText(sky.hour[i]) : "");
    }

    void renderWeather() {
        if (look == null || weatherBox == null) return;
        long now = System.currentTimeMillis();
        boolean on = weatherOn(), old = sky.old(now);
        if (shows(Board.WEATHER)) {
            if (!on) weatherBox.show("Weather is off", "Tap to turn it on. It needs internet");
            else if (old) weatherBox.show("Waiting for the weather", skyFails > 0 ? "No answer yet. It needs internet, such as your phone's hotspot" : "It needs internet and your place from GPS");
            else {
                double r = sky.chance(now);
                String u = fahrenheit() ? "°F" : "°C";
                weatherBox.show(weatherLine(), null, degrees(sky.temp), u, "Now", degrees(sky.high), u, "Today's high", Double.isNaN(r) ? "\u2013" : "" + Math.round(r), "%", "Rain, 6 hours");
            }
            weatherBox.line.setTextColor(on && !old && sky.icy() ? look.warn : look.text);
        }
        float gloom = 0, fog = 0, fall = 0;
        int kind = on && !old && sp.getBoolean("weatherRoad", unit.tier != Unit.LIGHT) ? Weather.kind(sky.code) : Weather.CLEAR;
        if (kind == Weather.CLOUDY) gloom = 0.7f;
        else if (kind == Weather.FOG) { gloom = 0.8f; fog = 0.92f; }
        else if (kind >= Weather.RAIN) { fall = Weather.force(sky.code); gloom = 0.7f + 0.3f * fall; fog = 0.2f + 0.3f * fall; }
        if (Pace.heat.level > Heat.FINE) fall = 0;             // wet and grey still, but no drops to draw
        drive.fallStill = unit.tier != Unit.LIGHT;
        drive.setWeather(gloom, fog, fall, kind == Weather.SNOW);
        pages.weatherChanged();
    }

    // ---- car health

    final Health.Watch watch = new Health.Watch();
    int warnSeen = Health.FINE;                // the warning the owner has already opened
    private final Runnable watchAgain = this::watchCar;

    void watchCar() {
        ui.removeCallbacks(watchAgain);
        int was = watch.now;
        float nan = Float.NaN;
        int w = watch.look(SystemClock.elapsedRealtime(), car.live ? car.values.get(CarCodec.COOLANT) : nan, car.live ? car.values.get(CarCodec.RPM) : nan,
                car.live ? car.values.get(CarCodec.VOLT) : nan);
        if (w != was) Diag.log("car", w == Health.FINE ? "heat and battery fine" : "warning: " + Health.TITLE[w]);
        int key = warnKey(), t = tyreFeed.on() ? tyreFeed.tyres.worst() : -1;
        if (key != warnSeen) warnSeen = Health.FINE;
        boolean show = key != Health.FINE && warnSeen == Health.FINE;
        island.setWarn(!show ? null : key < 100 ? Health.TITLE[w] : tyreLine(), !show ? null : key < 100 ? Health.HINT[w] : tyreFeed.tyres.hint(t, tyreFeed.unit()));
        if (watch.again > 0) ui.postDelayed(watchAgain, watch.again + 50);
        if (w != was) renderCar();
    }

    /** Which warning is up, as one number: heat and battery first, then 100 and more for a tyre. */
    private int warnKey() {
        int t = watch.now == Health.FINE && tyreFeed.on() ? tyreFeed.tyres.worst() : -1;
        return t < 0 ? watch.now : 100 + t * 10 + tyreFeed.tyres.state(t);
    }

    // ---- the way back to Android Auto or CarPlay, while it runs behind the dashboard

    private static final Link link = new Link();             // outlives the activity, like the session it watches
    private long leftAt;
    private String launched;                                 // opened from here last
    private List<AppEntry> linkApps;                         // everything on this unit that carries a phone, likeliest first
    private static boolean linkPicked;                       // the owner said which: only what is really in front changes it
    private static String linkNow, linkScreen;               // the one in use, and its screen when it has no icon of its own
    private final Runnable linkLook = this::lookLink;

    boolean linkOn() { return sp.getBoolean("linkBack", true); }

    /** The owner's choice, or null when CarDash finds out by itself. */
    String linkOwn() { String own = sp.getString("linkApp", null); return own != null && installed(own) ? own : null; }

    private List<AppEntry> linkApps() {
        if (linkApps == null && appsLoaded) {
            linkApps = new ArrayList<>();
            for (AppEntry e : apps) if (Link.fits(e.pkg, e.label) > 0) linkApps.add(e);
            Collections.sort(linkApps, (x, y) -> Link.fits(y.pkg, y.label) - Link.fits(x.pkg, x.label));
        }
        return linkApps == null ? new ArrayList<>() : linkApps;
    }

    /** The app that carries Android Auto or CarPlay on this unit. A unit can have one for each: then the one used last. null = none. */
    String linkApp() {
        String own = linkOwn();
        if (own != null) return own;
        if (linkNow != null) return linkNow;
        String last = sp.getString("linkFront", null);
        if (last != null && installed(last)) return last;
        List<AppEntry> all = linkApps();
        if (all.isEmpty()) return null;
        String[] l = new String[all.size()];
        for (int i = 0; i < l.length; i++) l[i] = all.get(i).label;
        return all.get(Math.max(0, Link.forPhone(l, (linkSigns & 8) != 0))).pkg;       // named for this kind of phone, if one is
    }

    /** More than one app could be it, and nothing has shown which. */
    boolean linkUnsure() {
        String last = sp.getString("linkFront", null);
        return linkOwn() == null && linkNow == null && (last == null || !installed(last)) && linkApps().size() > 1;
    }

    /** Asked once, on the first tap. After that CarDash follows the one that was really open. */
    private void askLink() {
        final List<AppEntry> all = linkApps();
        String[] n = new String[all.size() + 1];
        for (int i = 0; i < all.size(); i++) n[i] = all.get(i).label;
        n[all.size()] = "Another app";
        new AlertDialog.Builder(this, dlg()).setTitle("Which app is your phone on?")
                .setItems(n, (d, w) -> {
                    if (w < all.size()) { pickedLink(all.get(w).pkg); return; }
                    pickApp("Android Auto or CarPlay app", null, false, p -> { if (p != null) { sp.edit().putString("linkApp", p).apply(); pickedLink(p); } });
                }).setNegativeButton("Cancel", null).show();
    }

    private void pickedLink(String pkg) { linkPicked = true; linkUse(pkg); lookLink(); openLink(); }

    private void linkUse(String pkg) {
        if (pkg == null || pkg.equals(linkNow)) return;
        linkNow = pkg;
        sp.edit().putString("linkFront", pkg).apply();
        Diag.log("link", "now " + pkg);
    }

    private boolean isLink(String pkg) {
        if (pkg == null) return false;
        String own = linkOwn();
        return own != null && pkg.equals(own) || Link.fits(pkg, labelOf(pkg)) > 0;
    }

    String linkName() {
        String p = linkApp();
        boolean other = false;
        for (AppEntry e : linkApps()) if (!e.pkg.equals(p) && e.label.toLowerCase(Locale.US).contains("android auto")) other = true;
        return Link.name(sp.getInt("linkName", 0), p == null ? null : labelOf(p), (linkSigns & 8) != 0, other);
    }

    void openLink() {
        if (linkUnsure()) { askLink(); return; }
        String p = linkApp();
        Diag.log("link", "back to " + p);
        Intent i = p == null ? null : pm.getLaunchIntentForPackage(p);
        if (i == null && p != null && linkScreen != null && linkScreen.startsWith(p + "/"))
            i = new Intent(Intent.ACTION_MAIN).setClassName(p, linkScreen.substring(p.length() + 1));
        if (i == null) { toast("Choose the Android Auto or CarPlay app in Settings, Island"); return; }
        booster.noteLaunch(p);
        noteRecent(p);
        launched = p;
        startSafe(i.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK));     // only brings it forward: a reset could restart the session
    }

    /** The dashboard is in front again. What was in front before it? */
    private void linkBack() {
        ui.removeCallbacks(linkLook);
        if (!linkOn()) { island.setLink(null); return; }
        final long away = leftAt == 0 ? 0 : SystemClock.elapsedRealtime() - leftAt;
        final String from = launched;
        launched = null;
        loadApps(() -> {
            final List<AppEntry> all = linkApps();
            bg.execute(() -> {
                String screen = away > 0 ? booster.lastInFront(away) : null;
                String seen = screen == null ? null : screen.substring(0, screen.indexOf('/'));
                int signs = readSigns(all);
                ui.post(() -> {
                    boolean was = isLink(seen != null ? seen : from);
                    if (was) { if (Link.counts(away)) linkUse(seen != null ? seen : from); if (screen != null) linkScreen = screen; }
                    // without Usage access: it came up by itself while the phone is on this unit's Wi-Fi
                    else if (seen == null && from == null && linkApp() != null && (signs & Link.WIFI) != 0)
                        was = away == 0 ? recents().indexOf(linkApp()) == 0 : away > 3000;
                    link.back(was, away >= NEW_SESSION_MS);
                    if (was) Diag.log("link", "came from " + (seen != null ? seen : from != null ? from : linkApp()) + " after " + away / 1000 + " s, signs " + signs);
                    if (resumed) lookLink();
                });
            });
        });
    }

    void linkChanged() { linkNow = null; linkPicked = false; if (resumed) lookLink(); }

    private volatile int linkSigns;                          // Link's signs, and 8 for an iPhone on the cable
    private volatile String linkSound;                       // the one that plays right now

    private void lookLink() {
        ui.removeCallbacks(linkLook);
        if (!linkOn() || linkApp() == null) { island.setLink(null); return; }
        final List<AppEntry> all = linkApps();
        bg.execute(() -> {
            linkSigns = readSigns(all);
            ui.post(() -> {
                if (!resumed) return;
                if (linkOwn() == null && !linkPicked) {
                    if (linkSound != null && linkNow == null) linkUse(linkSound);
                    else if ((linkSigns & Link.USB) != 0 && all.size() > 1) {
                        String[] l = new String[all.size()];
                        for (int i = 0; i < l.length; i++) l[i] = all.get(i).label;
                        int at = Link.forPhone(l, (linkSigns & 8) != 0);
                        if (at >= 0) linkUse(all.get(at).pkg);
                    }
                }
                boolean on = link.look(linkSigns & 7, SystemClock.elapsedRealtime());
                island.setLink(on ? linkName() : null);
                ui.postDelayed(linkLook, link.waiting() ? 3000 : on ? 10_000 : 30_000);
            });
        });
    }

    private int readSigns(List<AppEntry> all) {
        int s = PhoneLink.hosted() != null ? Link.WIFI : 0;
        try {
            for (android.hardware.usb.UsbDevice d : getSystemService(android.hardware.usb.UsbManager.class).getDeviceList().values()) {
                if (d.getVendorId() == 0x18D1 && d.getProductId() >= 0x2D00 && d.getProductId() <= 0x2D05) s |= Link.USB;     // an Android phone in accessory mode
                if (d.getVendorId() == 0x05AC && (d.getProductId() & 0xFF00) == 0x1200) s |= Link.USB | 8;                      // an iPhone
            }
        } catch (RuntimeException ignored) { }
        String by = null, own = sp.getString("linkApp", null);
        if (own != null) { if (PhoneLink.sounds(msm, listenerCn, own)) by = own; }
        else for (AppEntry e : all) if (by == null && PhoneLink.sounds(msm, listenerCn, e.pkg)) by = e.pkg;
        linkSound = by;
        return by != null ? s | Link.SOUND : s;
    }

    void askUsage() {
        if (!tryStart(new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))) adbHint("Usage access", "adb shell appops set " + getPackageName() + " GET_USAGE_STATS allow");
    }

    // ---- tyre pressure

    final TyreFeed tyreFeed = new TyreFeed(this);

    /** "Front left tyre is low", or null. */
    String tyreLine() {
        int t = tyreFeed.on() ? tyreFeed.tyres.worst() : -1;
        return t < 0 ? null : Tyres.title(t, tyreFeed.tyres.state(t));
    }

    void renderTyres() {
        if (look == null || tyreBox == null || !shows(Board.TYRES)) return;
        tyreBox.show(tyreFeed.tyres, tyreFeed.unit(), look, !tyreFeed.on() ? "Tyre pressure is off. Tap to turn it on. It needs add-on sensors" : tyreFeed.tyres.any() ? null : "Waiting for the sensors. Most only speak while the wheels turn");
    }

    void tyresChanged() {
        tyreFeed.tyres.expire(SystemClock.elapsedRealtime());
        renderTyres();
        watchCar();
        renderCar();
        pages.tyresChanged();
    }

    // ---- steering wheel buttons

    Keys wheelKeys = new Keys();

    /** @return true if this button was taught, so nobody else should get it */
    boolean wheel(KeyEvent e) {
        String id = Keys.id(e.getKeyCode(), e.getScanCode());
        Keys.Act x = id == null ? null : wheelKeys.map.get(id);
        if (x == null) return false;
        if (e.getAction() != KeyEvent.ACTION_DOWN) return true;
        if (x.what == Keys.LOUDER || x.what == Keys.SOFTER) {           // these go on while the button is held
            am.adjustStreamVolume(AudioManager.STREAM_MUSIC, x.what == Keys.LOUDER ? AudioManager.ADJUST_RAISE : AudioManager.ADJUST_LOWER, resumed ? 0 : AudioManager.FLAG_SHOW_UI);
            return true;
        }
        if (e.getRepeatCount() > 0) return true;
        Diag.log("keys", id + ": " + Keys.ACTIONS[x.what]);
        switch (x.what) {
            case Keys.PLAY: playPause(); break;
            case Keys.NEXT: skip(true); break;
            case Keys.PREVIOUS: skip(false); break;
            case Keys.MUTE: am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_TOGGLE_MUTE, 0); break;
            case Keys.TALK: inFront(this::talk); break;
            case Keys.CALL:
                if (callAnswer != null) fire(callAnswer);
                else if (callDecline != null) { fire(callDecline); island.setCall(null, false, false); }
                break;
            case Keys.READ: if (msgFrom != null) readAloud(msgFrom, msgText); break;
            case Keys.HOME: if (!resumed) comeBack(); else { pages.close(); if (drawerOpen) hideDrawer(); } break;
            case Keys.BOARD: inFront(() -> useBoard((boards.indexOf(board()) + 1) % boards.size())); break;
            case Keys.CAMERA: inFront(this::openCam); break;
            case Keys.SAVER: inFront(() -> showSaver(true)); break;
            case Keys.LINK: openLink(); break;
            default: launch(x.arg); break;
        }
        return true;
    }

    private void inFront(Runnable r) {
        if (resumed) { r.run(); return; }
        comeBack();
        ui.postDelayed(() -> { if (resumed) r.run(); }, 1200);
    }

    void saveKeys() { sp.edit().putString("wheelKeys", wheelKeys.text()).apply(); }

    /** "Engine light is on: 2 faults", or null when the car reports none. */
    String faultLine() {
        Health.Report r = car.report;
        if (r == null || (!r.lamp && r.stored.isEmpty())) return null;
        int n = r.stored.size();
        String f = n == 1 ? "1 fault stored" : n + " faults stored";
        return !r.lamp ? f : n == 0 ? "Engine light is on" : "Engine light on, " + f;
    }

    private void tile(int t, String num, String unit, String name) {
        setT(tileNum[t], num);
        setT(tileUnit[t], unit);
        setT(tileName[t], name);
        tileNum[t].setTextColor(look.text);
        tileUnit[t].setTextColor(look.text2);
        tileName[t].setTextColor(look.text2);
    }

    private boolean carWas;
    private long carSaid;

    /** The car card and the island's door warning. Runs only when a reading changed. */
    void renderCar() {
        if (look == null || carLine == null || car == null) return;
        if (car.live != carWas) {
            carWas = car.live;
            long now = SystemClock.elapsedRealtime();
            if (carWas && (carSaid == 0 || now - carSaid > 5 * 60_000)) { carSaid = now; island.flash(R.drawable.ic_check, "Car connected", IslandView.GREEN); }
        }
        String open = car.live ? openDoors() : null;
        int col = look.text;
        String line, note = null, due = serviceDue();
        TripLog.Trip trip = null;
        int page = Pages.CAR;
        if (!car.live && !car.finding && tripsOn() && !shows(Board.TRIP)) {      // nothing from the car: the card shows the trip
            TripLog l = trips();
            trip = l.cur != null && l.cur.m >= TripLog.MIN_M ? l.cur : l.trips.isEmpty() ? null : l.trips.get(l.trips.size() - 1);
            page = Pages.TRIPS;
            line = trip == null ? "No trips yet" : trip == l.cur ? "This trip" : "Last trip";
            if (trip == null) note = "Drive off and it starts counting by itself";
        } else if (car.source() == CarLink.OFF && !car.finding) {
            line = "Connect to your car";
            note = "Doors, fuel, battery and outside temperature, from a CAN box or an OBD-II plug";
        } else if (!car.live) {
            line = car.finding ? "Looking for your car" : "Waiting for your car";
            note = car.state;
        } else if (open == null) {
            line = "Connected to your car";
        } else if (open.isEmpty()) {
            line = "All doors closed";
        } else {
            line = open;
            col = look.warn;
        }
        if (due != null && col != look.warn && !car.finding && (car.live || trip != null)) {   // an open door comes first
            line = due;
            col = look.warn;
            page = Pages.CARE;
        }
        String fault = watch.now != Health.FINE ? Health.TITLE[watch.now] : faultLine();
        if (fault != null && car.live && (open == null || open.isEmpty())) {
            line = fault;
            col = look.warn;
            page = Pages.HEALTH;
        }
        String tyre = tyreLine();
        if (tyre != null && !tyre.equals(line) && (fault == null || !car.live) && (open == null || open.isEmpty())) {
            line = tyre;
            col = look.warn;
            page = Pages.TYRES;
        }
        cardPage = page;
        int t = 0;
        if (trip != null) {
            String[] f = tripFigures(trip);
            tile(0, f[0], f[1], "Distance");
            tile(1, f[2], f[3], "Time");
            tile(2, f[4], f[5], "Average");
            t = 3;
        }
        if (car.live) for (int i = 0; i < TILE_KEYS.length && t < 3; i++) {
            String v = carValue(TILE_KEYS[i], car.values.get(TILE_KEYS[i]));
            if (v == null || (TILE_KEYS[i] == CarCodec.FUEL_L && car.values.known(CarCodec.FUEL))) continue;
            tile(t++, v, TILE_UNITS[i], CarCodec.NAMES[TILE_KEYS[i]]);
        }
        if (t == 0 && car.live && note == null) note = "Nothing else read yet";
        for (int i = 0; i < 3; i++) ((View) tileName[i].getParent()).setVisibility(i < t ? View.VISIBLE : View.INVISIBLE);
        vis(carTiles, t > 0);
        setT(carLine, line);
        if (carLine.getCurrentTextColor() != col) carLine.setTextColor(col);
        if (note != null) setT(carNote, note);
        vis(carNote, note != null && t == 0);

        int mask = 0;
        if (open != null) for (int d : DOORS) if (door(d) == 1f) mask |= 1 << d;
        boolean moving = lastSpeed >= 1.4f;
        island.setDoor(mask == 0 ? null : open, moving ? "Stop when it's safe and shut it. This stays here until it is shut."
                : "Shut it before you drive off. This stays here until it is shut.", mask);
        pages.carChanged();
    }

    static void vis(View v, boolean on) { int x = on ? View.VISIBLE : View.GONE; if (v.getVisibility() != x) v.setVisibility(x); }

    // ------------------------------------------------------------------ glass

    /** Real blur needs Android 12's render effects; older units simply get a solid background. */
    boolean blurOn() { return Build.VERSION.SDK_INT >= 31 && sp.getBoolean("glass", false); }

    private Glass glass;                                   // null: solid cards

    /** Turns the cards to glass or back; the caller paints them again. */
    private void syncGlass() {
        boolean on = blurOn();
        if (on == (glass != null)) return;
        glass = on ? new Glass(this) : null;
        ((RoadBox) carBox).glass = glass;
        carBox.invalidate();
    }

    /** The ground of a card on the dashboard. */
    Drawable card(float r) { return glass == null ? look.card(r) : glass.pane(r, 0); }

    void blurBehind(boolean on) {
        if (Build.VERSION.SDK_INT < 31) return;
        mainView.setRenderEffect(on && blurOn()
                ? android.graphics.RenderEffect.createBlurEffect(dp(22), dp(22), android.graphics.Shader.TileMode.CLAMP) : null);
    }

    // ------------------------------------------------------------------ theme

    int sunDay = -1;
    int[] sun; // {sunriseMin, sunsetMin} for sunDay

    int themeMode() { return sp.getInt("theme", 0); }

    int carColor() {
        int c = sp.getInt("carColor", 0);
        return c == 0 ? look.carAuto : c;
    }

    static final int[] DIALOGS = {R.style.Dialog, R.style.DialogLight, R.style.Dialog1, R.style.DialogLight1, R.style.Dialog2, R.style.DialogLight2,
            R.style.Dialog3, R.style.DialogLight3, R.style.Dialog4, R.style.DialogLight4, R.style.Dialog5, R.style.DialogLight5};

    int dlg() { return look == null ? R.style.Dialog : DIALOGS[look.theme * 2 + (look.light ? 1 : 0)]; }

    /** Night = 6 pm to 5 am, or real sunset to sunrise when that mode is on and a location is known. */
    boolean isNight() {
        java.util.Calendar cal = java.util.Calendar.getInstance();
        int min = cal.get(java.util.Calendar.HOUR_OF_DAY) * 60 + cal.get(java.util.Calendar.MINUTE);
        int rise = 5 * 60, set = 18 * 60;
        if (themeMode() == 1) {
            float lat = sp.getFloat("lat", 999f), lon = sp.getFloat("lon", 999f);
            if (lat == 999f) {
                Location l = lastKnown();
                if (l != null) { rememberPlace(l); lat = (float) l.getLatitude(); lon = (float) l.getLongitude(); }
            }
            if (lat != 999f) {
                int day = cal.get(java.util.Calendar.YEAR) * 400 + cal.get(java.util.Calendar.DAY_OF_YEAR);
                if (day != sunDay) { sunDay = day; sun = Sun.times(lat, lon, cal); }
                if (sun != null) { rise = sun[0]; set = sun[1]; }
            }
        }
        return min >= set || min < rise;
    }

    Location lastKnown() {
        if (checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED) return null;
        for (String p : new String[]{LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER, LocationManager.PASSIVE_PROVIDER}) {
            try { Location l = lm.getLastKnownLocation(p); if (l != null) return l; } catch (Exception ignored) { }
        }
        return null;
    }

    /** Cheap: called every minute. Only touches views when the theme actually flips. */
    void refreshTheme(boolean force) {
        boolean night = isNight();
        if (wasNight != null && wasNight != night) routineEvent(night ? Routines.DARK : Routines.LIGHT);
        wasNight = night;
        drive.setNight(night);
        int mode = themeMode();
        boolean light = mode == 3 || (mode < 2 && !night);
        Look want = Look.of(sp.getInt("colours", 0), light);
        if (want == look && !force) return;
        // cross-fade only while the dashboard is in use: right after the unit wakes up (or CarDash comes
        // back) the old picture is stale anyway, and a full-screen read-back then is just extra work
        if (!force && look != null && resumed && !saverOn && SystemClock.uptimeMillis() - resumedAt > 2000) crossfadeTheme(want);
        else applyTheme(want);
    }

    boolean themeFading;

    /**
     * 6 pm / 5 am (or a theme change in settings): instead of an instant colour swap, the old screen
     * fades away over the new one. One GPU read-back of the window (PixelCopy), a full-screen image on
     * top for 0.6 s, then it's freed. Falls back to the instant swap if anything is unavailable.
     */
    void crossfadeTheme(final Look want) {
        final ViewGroup decor = (ViewGroup) getWindow().getDecorView();
        final int w = decor.getWidth(), h = decor.getHeight();
        if (themeFading || w == 0 || h == 0) { applyTheme(want); return; }
        final Bitmap shot;
        try { shot = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); }
        catch (Throwable t) { applyTheme(want); return; }
        themeFading = true;
        try {
            android.view.PixelCopy.request(getWindow(), shot, result -> {
                if (result != android.view.PixelCopy.SUCCESS || isDestroyed()) {
                    themeFading = false;
                    shot.recycle();
                    applyTheme(want);
                    return;
                }
                final ImageView cover = new ImageView(this);
                cover.setImageBitmap(shot);
                cover.setScaleType(ImageView.ScaleType.FIT_XY);
                decor.addView(cover, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
                applyTheme(want);
                cover.animate().alpha(0f).setStartDelay(80).setDuration(620).setInterpolator(Anim.OUT).withEndAction(() -> {
                    decor.removeView(cover);
                    cover.setImageDrawable(null);
                    shot.recycle();
                    themeFading = false;
                }).start();
            }, ui);
        } catch (Throwable t) {
            themeFading = false;
            shot.recycle();
            applyTheme(want);
        }
    }

    void applyTheme(Look L) {
        Diag.log("ui", "theme " + (L.light ? "light" : "dark"));
        look = L;
        syncGlass();
        Window w = getWindow();
        w.setBackgroundDrawable(new ColorDrawable(L.bg)); // the only full-screen fill (root has none)
        w.setStatusBarColor(L.bg);
        w.setNavigationBarColor(L.bg);
        if (Build.VERSION.SDK_INT >= 30) {
            WindowInsetsController c = w.getInsetsController();
            if (c != null) {
                int mask = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
                c.setSystemBarsAppearance(L.light ? mask : 0, mask);
            }
        }
        applyImmersive();

        mediaCard.setBackground(card(dk(36)));
        widgetCard.setBackground(card(dk(36)));
        carCard.setBackground(card(dk(36)));
        carCard.setForeground(L.rippleRect(dk(36)));
        tripBox.look(L, k);
        clockBox.look(L, k);
        weatherBox.look(L, k);
        renderWeather();
        tyreBox.setBackground(card(dk(36)));
        tyreBox.setForeground(L.rippleRect(dk(36)));
        renderTyres();
        statusBox.setBackground(card(dp(23)));
        camKey.setBackground(new android.graphics.drawable.RippleDrawable(L.csl(L.ripple), card(dp(23)), null));
        camKey.setImageTintList(L.csl(L.text));
        dock.setBackground(card(dk(46)));
        gauge.track = L.track;
        gauge.on = L.accent;
        gauge.mark = L.warn;
        speedBox.setBackground(gauge);
        speedBox.setForeground(L.rippleRect(dp(20)));
        artIv.setBackground(L.round(L.cardHi, dk(22)));
        boolean glass = blurOn();
        drawer.setBackgroundColor(glass ? (L.drawer & 0xFFFFFF) | 0xB8000000 : L.drawer);
        placeVolume();

        speedTv.setTextColor(L.text);
        titleTv.setTextColor(L.text);
        unitTv.setTextColor(L.text2);
        dateTv.setTextColor(L.text2);
        artistTv.setTextColor(L.text2);
        volTxt.setTextColor(L.text2);
        gpsTv.setTextColor(L.text);
        if (ramTv != null) { ramTv.setTextColor(L.text2); ramTv.setBackground(L.rippleRect(dp(20))); }

        headingTv.setTextColor(L.text2);
        greetName.setTextColor(L.text);
        greetLabel.setTextColor(greetUser().isEmpty() ? L.accent : L.text2);
        posTv.setTextColor(L.text2);
        durTv.setTextColor(L.text2);
        appTv.setTextColor(L.text2);
        carNote.setTextColor(L.text2);
        ((TextView) findViewById(R.id.drawerTitle)).setTextColor(L.text);

        ColorStateList t1 = L.csl(L.text), t2 = L.csl(L.text2);
        for (int id : new int[]{R.id.keyBack, R.id.keyRecents, R.id.keyMoon, R.id.keyMore}) {
            ImageButton b = findViewById(id);
            b.setImageTintList(t1);
            b.setBackground(L.rippleRound());
        }
        wifiIv.setImageTintList(t2);
        ((ImageButton) prevBtn).setImageTintList(t1);
        ((ImageButton) nextBtn).setImageTintList(t1);
        prevBtn.setBackground(L.rippleRound());
        nextBtn.setBackground(L.rippleRound());
        playBtn.setBackground(L.play());
        playBtn.setImageTintList(L.csl(L.card));
        muteBtn.setImageTintList(t2);
        muteBtn.setBackground(L.rippleRound());
        prog.setProgressTintList(L.csl(L.accent));
        prog.setProgressBackgroundTintList(L.csl(L.track));
        volBar.setProgressTintList(L.csl(L.accent));
        volBar.setProgressBackgroundTintList(L.csl(L.track));
        volBar.setThumbTintList(L.csl(L.accent));

        applyCar();
        applyWall();
        if (artBmp == null) setArt(null);
        renderSpeed(lastSpeed);
        applyMediaTint();
        renderCar();
        pages.refresh();
        if (gridAdapter != null) { gridAdapter.notifyDataSetChanged(); buildDock(); }

    }

    void pickTheme() {
        new AlertDialog.Builder(this, dlg())
                .setTitle("Theme")
                .setSingleChoiceItems(THEME_NAMES, themeMode(), (d, w) -> {
                    sp.edit().putInt("theme", w).apply();
                    sunDay = -1;
                    d.dismiss();
                    refreshTheme(false);
                })
                .show();
    }

    // ------------------------------------------------------------------ dash cam
    //
    // One DashCam session is shared by the home-screen tile (Dash cam layout) and the full-screen
    // view: opening/closing full screen just moves the decoder's output surface, no reconnect.
    // Rear = the head unit's own camera input (RearCam), or an app you pick.

    View camTile;
    AspectFrame tileFrame, rearAspect;
    android.view.SurfaceView tileSurface, rearSurface;
    TextView tileStatus;
    boolean fullReady, tileReady, camHalted, closingToTile, camPlayingNow;
    RearCam rear;
    String rearPendingId;
    int rearW, rearH;

    boolean dashLayout() { return sp.getInt("layout", 0) == 1; }

    static final long WAKE_GRACE = 60_000; // after boot / ignition, give wireless Android Auto the Wi-Fi first
    long lastWake;
    boolean camLinkOk;

    /** Why the camera should keep off the Wi-Fi right now (wireless phone link), or null. */
    String linkBusy() {
        if (!sp.getBoolean("camAaGuard", true)) return null;
        String h = PhoneLink.hosted();
        if (h != null) return "wireless link on " + h;
        String p = PhoneLink.playing(msm, listenerCn, booster == null ? null : booster.labels);
        return p == null ? null : labelOf(p) + " is playing";
    }

    /** While the home screen shows the Dash cam layout, re-check every 5 s (cheap: no I/O). */
    final Runnable linkCheck = new LinkCheck();
    class LinkCheck implements Runnable {
        @Override public void run() {
            ui.removeCallbacks(this);
            if (!resumed || !dashLayout()) return;
            updateCamSession();
            ui.postDelayed(this, 5000);
        }
    }

    final BroadcastReceiver wakeRx = new WakeRx();
    class WakeRx extends BroadcastReceiver {
        @Override public void onReceive(Context c, Intent i) {   // ignition on (sleep-mode units)
            lastWake = SystemClock.elapsedRealtime();
            // the unit kept CarDash on screen through its sleep: a new drive starts, so the dashboard
            // comes back instead of the screensaver it went to sleep with
            if (saverOn && saverMayAutoClose()) {
                Diag.log("ui", "screensaver closed: the head unit woke up");
                hideSaver();
            }
        }
    }

    int rearMode() { return sp.getInt("rearMode", 1); } // 0 off, 1 head unit camera, 2 an app

    void setupCam() {
        camView = findViewById(R.id.cam);
        camBar = findViewById(R.id.camBar);
        camFrame = findViewById(R.id.camFrame);
        camSurface = findViewById(R.id.camSurface);
        camStatus = findViewById(R.id.camStatus);
        camInfo = findViewById(R.id.camInfo);
        camFront = findViewById(R.id.camFront);
        camRear = findViewById(R.id.camRear);
        camLive = findViewById(R.id.camLive);
        camTile = findViewById(R.id.camTile);
        tileFrame = findViewById(R.id.tileFrame);
        tileSurface = findViewById(R.id.tileSurface);
        tileStatus = findViewById(R.id.tileStatus);
        rearAspect = findViewById(R.id.rearFrame);
        rearSurface = findViewById(R.id.rearSurface);

        android.graphics.drawable.GradientDrawable screen = new android.graphics.drawable.GradientDrawable();
        screen.setColor(0xFF000000);
        screen.setCornerRadius(dk(36));
        screen.setStroke(Math.max(1, dp(1)), 0xFF23262C);
        camTile.setBackground(screen);

        drive.setOnClickListener(v -> tapCar());
        camTile.setOnClickListener(v -> openCam());
        reg(wakeRx, new IntentFilter(Intent.ACTION_SCREEN_ON));
        camTile.setOnLongClickListener(v -> { showCamSettings(); return true; });
        findViewById(R.id.camClose).setOnClickListener(v -> closeCam());
        camFront.setOnClickListener(v -> chooseCam(FRONT));
        camRear.setOnClickListener(v -> chooseCam(REAR));
        camBothKey = findViewById(R.id.camBothKey);
        rearNote = findViewById(R.id.rearNote);
        camBothKey.setOnClickListener(v -> chooseCam(BOTH));
        camView.setOnClickListener(v -> toggleCamBar());
        camStatus.setOnClickListener(v -> { if (camHasFailed) showCamLog(); else toggleCamBar(); });
        camSurface.getHolder().addCallback(new SurfaceCb(0));
        tileSurface.getHolder().addCallback(new SurfaceCb(1));
        rearSurface.getHolder().addCallback(new SurfaceCb(2));
        applyLayout();
    }

    class SurfaceCb implements android.view.SurfaceHolder.Callback {
        final int which; // 0 full screen, 1 home tile, 2 rear
        SurfaceCb(int w) { which = w; }

        @Override public void surfaceCreated(android.view.SurfaceHolder h) {
            if (which == 0) {
                fullReady = true;
                updateCamSession();                                         // video moves here
                if (camOpen && !camRearOn) mainView.setVisibility(View.INVISIBLE); // now the tile can go
            } else if (which == 1) {
                tileReady = true;
                updateCamSession();
                if (closingToTile) finishClose();
            } else {
                startRear();
            }
        }

        @Override public void surfaceChanged(android.view.SurfaceHolder h, int f, int w, int hh) {
            if (which == 2) rearSurfaceChanged(w, hh);
        }

        @Override public void surfaceDestroyed(android.view.SurfaceHolder h) {
            if (which == 2) { stopRear(); return; }
            if (which == 0) fullReady = false; else tileReady = false;
            updateCamSession(); // synchronously move the decoder off this surface before it dies
        }
    }

    /** Start / stop / retarget the shared camera session to match what is on screen. */
    void updateCamSession() {
        if (camView == null) return;
        boolean want = resumed && !saverOn && !camHalted
                && (camOpen ? (!camRearOn || dashLayout()) : dashLayout());
        if (want && !camOpen) { // home tile: never fight a wireless Android Auto / CarPlay session
            long sinceWake = SystemClock.elapsedRealtime() - Math.max(0, lastWake);
            if (sinceWake < WAKE_GRACE) {
                want = false;
                setTileStatus("Letting your phone connect first…");
                ui.removeCallbacks(linkCheck);
                ui.postDelayed(linkCheck, WAKE_GRACE - sinceWake + 500);
            } else {
                String l = linkBusy();
                if (l != null) { want = false; setTileStatus("Paused while Android Auto / CarPlay is connected · tap to view"); }
            }
        }
        if (!want) { stopCam(); return; }
        android.view.Surface full = fullReady ? camSurface.getHolder().getSurface() : null;
        android.view.Surface tile = tileReady && camTile.getVisibility() == View.VISIBLE ? tileSurface.getHolder().getSurface() : null;
        android.view.Surface target = camOpen ? (camRearOn ? null : (full != null ? full : tile)) : (tile != null ? tile : full);
        if (cam == null) startCam(target); else cam.setSurface(target);
    }

    void startCam(android.view.Surface target) {
        camPlayingNow = false;
        cam = new DashCam(this, sp, ui, new DashCam.Ui() {
            @Override public void camStatus(String s) {
                camPlayingNow = false;
                setTileStatus(s);
                if (camOpen && !camRearOn) { camHasFailed = false; camLive.setVisibility(View.GONE); setCamStatus(s); }
            }
            @Override public void camPlaying() {
                camPlayingNow = true;
                tileStatus.setVisibility(View.GONE);
                if (camOpen && !camRearOn) {
                    camStatus.setVisibility(View.GONE);
                    camLive.setVisibility(View.VISIBLE);
                    ui.removeCallbacks(hideCamBar);
                    ui.postDelayed(hideCamBar, 4000);
                }
            }
            @Override public void camFailed(String s) {
                camPlayingNow = false;
                camHalted = true;              // stop trying until retried (tile: automatically in a minute)
                stopCam();                     // and give the Wi-Fi back meanwhile
                setTileStatus("Dash cam offline\nRetrying in a minute · tap to open");
                ui.removeCallbacks(camRetry);
                ui.postDelayed(camRetry, 60_000);
                if (camOpen && !camRearOn) {
                    camHasFailed = true;
                    camLive.setVisibility(View.GONE);
                    camBar.animate().cancel();
                    camBar.setAlpha(1f);
                    camBar.setVisibility(View.VISIBLE);
                    setCamStatus(s + "\nTap FRONT to retry.");
                }
            }
            @Override public void camSize(int w, int h) {
                camFrame.setAspect(w / (float) h);
                tileFrame.setAspect(w / (float) h);
            }
        });
        cam.start(target, false);
    }

    final Runnable camRetry = new CamRetry();
    class CamRetry implements Runnable {
        @Override public void run() { camHalted = false; updateCamSession(); }
    }

    void stopCam() {
        if (cam != null) { cam.stop(); cam = null; }
        camPlayingNow = false;
    }

    void setTileStatus(String s) {
        tileStatus.setText(s.split("\n")[0]);
        tileStatus.setVisibility(View.VISIBLE);
    }

    void openCam() {
        if (camOpen) return;
        if (!sp.getBoolean("camIntro", false)) { showCamIntro(this::openCam); return; }
        if (!camLinkOk && cam == null) {
            final String l = linkBusy();
            if (l != null) {
                new AlertDialog.Builder(this, dlg())
                        .setTitle("Android Auto / CarPlay is connected")
                        .setMessage("Your phone looks connected wirelessly (" + l + "). The DDPAI needs this head unit's "
                                + "Wi-Fi too, and on many units sharing it makes Android Auto stutter or drop for as long "
                                + "as the camera is on screen. It recovers when you close the camera.")
                        .setPositiveButton("View anyway", (d, w) -> { camLinkOk = true; openCam(); })
                        .setNegativeButton("Cancel", null)
                        .show();
                return;
            }
        }
        camOpen = true;
        camRearOn = false;
        camBoth = rearMode() == 1 && sp.getBoolean("camBoth", false);
        camHalted = false;
        ui.removeCallbacks(camRetry);
        hideDrawer();
        ui.removeCallbacks(idleR);
        drive.setActive(false);
        syncIsland();
        camHasFailed = false;
        camRear.setVisibility(rearMode() != 0 ? View.VISIBLE : View.GONE);
        camBothKey.setVisibility(rearMode() == 1 ? View.VISIBLE : View.GONE);
        camBar.animate().cancel();
        camBar.setAlpha(1f);
        camBar.setVisibility(View.VISIBLE);
        if (camPlayingNow) { ui.removeCallbacks(hideCamBar); ui.postDelayed(hideCamBar, 4000); }
        camView.setVisibility(View.VISIBLE);
        // with a live tile, keep the dashboard until the video has moved to the full-screen surface
        if (!(dashLayout() && tileReady && cam != null)) mainView.setVisibility(View.INVISIBLE);
        updateCamInfo();
        showCams();
    }

    void closeCam() {
        if (!camOpen) return;
        camOpen = false;
        if (guide != null) guide.adjust(false);
        camLinkOk = false; // the override was for this viewing only
        camRearOn = false;
        ui.removeCallbacks(hideCamBar);
        vis(rearAspect, false);
        stopRear();
        mainView.setVisibility(View.VISIBLE);
        syncDriveActive();
        if (resumed && dashLayout() && cam != null && !tileReady) {
            closingToTile = true;           // keep showing video full screen until the tile surface exists
            ui.postDelayed(finishCloseR, 800);
        } else {
            finishClose();
        }
        resetIdle();
    }

    final Runnable finishCloseR = new FinishClose();
    class FinishClose implements Runnable { @Override public void run() { finishClose(); } }

    void finishClose() {
        ui.removeCallbacks(finishCloseR);
        closingToTile = false;
        if (camOpen) return;
        camView.setVisibility(View.GONE);
        updateCamSession();
    }

    static final int FRONT = 0, REAR = 1, BOTH = 2;

    /** Front and rear next to each other. The front counts as the one shown (camRearOn is false), the rear runs beside it. */
    boolean camBoth;
    TextView camBothKey, rearNote;

    private boolean rearWasAlone;

    int camShown() { return camBoth ? BOTH : camRearOn ? REAR : FRONT; }

    boolean rearOn() { return camRearOn || camBoth; }

    /** A tap on the bar: whether both were wanted is remembered for the next time. */
    void chooseCam(int to) {
        if (to != REAR) sp.edit().putBoolean("camBoth", to == BOTH).apply();
        switchCam(to);
    }

    void switchCam(int to) {
        if (to != FRONT && rearMode() == 2) {
            String app = sp.getString("rearApp", null);
            if (app != null) { closeCam(); launch(app); }
            else toast("Choose the rear camera app in Settings → Dash cam");
            return;
        }
        if (camHasFailed && to != REAR) { // retry the dash cam
            camHasFailed = false;
            camHalted = false;
            ui.removeCallbacks(camRetry);
            setCamStatus("Connecting…");
            stopCam();
            if (to == camShown()) { updateCamSession(); return; }
        }
        if (to == camShown()) return;
        camRearOn = to == REAR;
        camBoth = to == BOTH;
        if (camBoth && unit.tier == Unit.LIGHT && !sp.getBoolean("camBothTold", false)) {
            sp.edit().putBoolean("camBothTold", true).apply();
            toast("Two live pictures are a lot for this unit. If they stutter, show one");
        }
        showCams();
    }

    /** Puts the chosen pictures on the screen: one full size, or two side by side (one above the other when upright). */
    private void showCams() {
        paintCamChips();
        camHasFailed = false;
        CharSequence said = rear == null ? null : rearNote.getVisibility() == View.VISIBLE ? rearNote.getText()
                : camBoth && camStatus.getVisibility() == View.VISIBLE && rearWasAlone ? camStatus.getText() : null;      // the rear's trouble moves along
        rearWasAlone = camRearOn;
        vis(rearNote, false);
        placeCams();
        vis(camFrame, !camRearOn);                      // hidden, the dash cam keeps streaming (Dash cam layout) or stops
        if (rearOn()) {
            if (rear == null) rearSay("Opening the rear camera…");
            else if (said != null) rearSay(said.toString());
            else if (camRearOn) camStatus.setVisibility(View.GONE);
            vis(rearAspect, true);                      // surfaceCreated -> startRear()
            showGuide();
        } else {
            stopRear();
            vis(rearAspect, false);
        }
        if (!camRearOn) { if (camPlayingNow) camStatus.setVisibility(View.GONE); else setCamStatus("Connecting…"); }
        camLive.setVisibility(camRearOn ? rear != null ? View.VISIBLE : View.GONE : camPlayingNow ? View.VISIBLE : View.GONE);
        updateCamSession();
    }

    void placeCams() {
        if (camView == null) return;
        android.util.DisplayMetrics m = getResources().getDisplayMetrics();
        boolean up = m.heightPixels > m.widthPixels;
        int half = camBoth ? (up ? m.heightPixels : m.widthPixels) / 2 + dp(2) : 0;
        View[] v = {camFrame, camStatus, rearAspect, rearNote};
        for (int i = 0; i < v.length; i++) {
            FrameLayout.LayoutParams p = (FrameLayout.LayoutParams) v[i].getLayoutParams();
            boolean first = i < 2;
            p.setMargins(first || up ? 0 : half, first || !up ? 0 : half, first && !up ? half : 0, first && up ? half : 0);
            v[i].setLayoutParams(p);
        }
    }

    void rearSay(String s) {
        if (!camBoth) { setCamStatus(s); return; }
        rearNote.setText(s);
        rearNote.setVisibility(View.VISIBLE);
    }

    // ---- rear: head unit camera

    String rearCamId() {
        List<String[]> l = RearCam.list(this);
        if (l.isEmpty()) return null;
        String id = sp.getString("rearCamId", null);
        if (id != null) for (String[] c : l) if (c[0].equals(id)) return id;
        return l.get(0)[0];
    }

    void startRear() {
        if (!camOpen || !rearOn() || rear != null) return;
        if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            rearSay("Allow camera access to see the rear camera.");
            requestPermissions(new String[]{Manifest.permission.CAMERA}, 2);
            return;
        }
        final String id = rearCamId();
        if (id == null) {
            rearSay("This head unit doesn't share its camera with apps.\nPick its camera app instead: Settings → Dash cam → Rear camera.");
            return;
        }
        rear = new RearCam(this, ui, new RearCam.Cb() {
            @Override public void rearStatus(String s) { if (camOpen && rearOn()) rearSay(s); }
            @Override public void rearPlaying() {
                if (!camOpen || !rearOn()) return;
                (camBoth ? rearNote : camStatus).setVisibility(View.GONE);
                if (camBoth) return;                    // the front says when it is live
                camLive.setVisibility(View.VISIBLE);
                ui.removeCallbacks(hideCamBar);
                ui.postDelayed(hideCamBar, 4000);
            }
            @Override public void rearSize(int w, int h) { rearAspect.setAspect(w / (float) h); }
        });
        android.util.Size sz = rear.sizeFor(id);
        android.graphics.Rect cur = rearSurface.getHolder().getSurfaceFrame();
        if (sz == null || (cur.width() == sz.getWidth() && cur.height() == sz.getHeight())) {
            if (sz != null) rearAspect.setAspect(sz.getWidth() / (float) sz.getHeight());
            rear.start(id, rearSurface.getHolder().getSurface());
            return;
        }
        // camera buffers must match the surface size: resize it, then start in surfaceChanged()
        rearAspect.setAspect(sz.getWidth() / (float) sz.getHeight());
        rearW = sz.getWidth();
        rearH = sz.getHeight();
        rearPendingId = id;
        rearSurface.getHolder().setFixedSize(rearW, rearH);
        ui.postDelayed(rearStartFallback, 800);
    }

    void rearSurfaceChanged(int w, int h) {
        if (rear != null && rearPendingId != null && w == rearW && h == rearH) startPendingRear();
    }

    final Runnable rearStartFallback = new RearFallback();
    class RearFallback implements Runnable { @Override public void run() { startPendingRear(); } }

    void startPendingRear() {
        ui.removeCallbacks(rearStartFallback);
        String id = rearPendingId;
        rearPendingId = null;
        if (rear != null && id != null && camOpen && rearOn()) rear.start(id, rearSurface.getHolder().getSurface());
    }

    void stopRear() {
        ui.removeCallbacks(rearStartFallback);
        rearPendingId = null;
        if (rear != null) { rear.stop(); rear = null; }
    }

    // ---- view chrome

    void paintCamChips() {
        chip(camFront, camShown() == FRONT);
        chip(camRear, camShown() == REAR);
        chip(camBothKey, camShown() == BOTH);
    }

    void chip(TextView t, boolean on) {
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
        g.setCornerRadius(dp(20));
        g.setColor(on ? 0xFFF2F3F5 : 0x33FFFFFF);
        t.setBackground(g);
        t.setTextColor(on ? 0xFF07080A : 0xFFF2F3F5);
    }

    void setCamStatus(String s) {
        camStatus.setText(s);
        camStatus.setVisibility(View.VISIBLE);
    }

    final Runnable hideCamBar = new HideCamBar();
    class HideCamBar implements Runnable {
        @Override public void run() { if (camOpen && !camHasFailed) camBar.animate().alpha(0f).setDuration(250).withEndAction(() -> camBar.setVisibility(View.INVISIBLE)).start(); }
    }

    void toggleCamBar() {
        ui.removeCallbacks(hideCamBar);
        if (camBar.getVisibility() != View.VISIBLE) {
            camBar.animate().cancel();
            camBar.setAlpha(1f);
            camBar.setVisibility(View.VISIBLE);
            ui.postDelayed(hideCamBar, 4000);
        } else {
            hideCamBar.run();
        }
    }

    void updateCamInfo() {
        if (!camOpen || camInfo == null) return;
        String spd = lastSpeed < 0 ? "" : Math.round(lastSpeed * (mph() ? 2.23694f : 3.6f)) + " " + unitName() + "   ·   ";
        setT(camInfo, spd + clockTv.getText());
    }

    // ---- layout: Standard (default) / Dash cam

    void applyLayout() {
        boolean dash = dashLayout();
        camTile.setVisibility(dash ? View.VISIBLE : View.GONE);
        LinearLayout.LayoutParams mlp = (LinearLayout.LayoutParams) mediaCard.getLayoutParams();
        mlp.weight = dash ? 46 : 1;
        mediaCard.setLayoutParams(mlp);
        LinearLayout.LayoutParams wlp = (LinearLayout.LayoutParams) widgetCard.getLayoutParams();
        wlp.weight = mlp.weight;
        widgetCard.setLayoutParams(wlp);
        applyOrientation(getResources().getConfiguration());
        updateCamSession();
        if (dash && resumed) { ui.removeCallbacks(linkCheck); ui.postDelayed(linkCheck, 5000); }
    }

    /** The volume row lives in the music card; when an app's widget takes that card's place it gets its own card under it. */
    void placeVolume() {
        ViewGroup want = widgetView != null ? rightCol : (ViewGroup) mediaCard;
        if (volCard.getParent() != want) {
            ((ViewGroup) volCard.getParent()).removeView(volCard);
            want.addView(volCard, want == rightCol ? rightCol.indexOfChild(widgetCard) + 1 : want.getChildCount());
        }
        boolean own = want == rightCol;
        LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) volCard.getLayoutParams();
        lp.height = dk(own ? 68 : 48);
        lp.topMargin = dk(own ? 16 : tight ? 0 : 8);
        volCard.setLayoutParams(lp);
        volCard.setBackground(own && look != null ? card(dk(34)) : null);
        pad(volCard, own ? dk(16) : 0, 0, own ? dk(20) : 0, 0);
    }

    int ctlW = -1;

    /**
     * Big, well-spaced media buttons (pressed while driving), shrunk only if this card is too small to
     * hold them. Re-run when the card changes size.
     */
    void sizeMediaButtons() {
        int h = mediaCard.getHeight();
        if (h > 0 && h == ctlW) return;
        ctlW = h;
        boolean dash = tight;
        float side = dash ? 68 : 80, play = dash ? 74 : 94, gap = dash ? 40 : 28, f = 1f;
        if (h > 0) f = clamp((h - dk(!dash ? 326 : dashLayout() ? 212 : 158)) / (float) dk(play), 0.6f, 1f);
        sizeBtn(prevBtn, dk(side * f), 0, dk(side * f * 0.22f));
        sizeBtn(nextBtn, dk(side * f), 0, dk(side * f * 0.22f));
        sizeBtn(playBtn, dk(play * f), dk(gap), dk(play * f * 0.25f));
    }

    void sizeBtn(View b, int size, int side, int p) {
        LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) b.getLayoutParams();
        lp.width = lp.height = size;
        if (side > 0) { lp.setMarginStart(side); lp.setMarginEnd(side); }
        b.setLayoutParams(lp);
        b.setPadding(p, p, p, p);
    }

    void setLayoutMode(int l) {
        if (l == 1 && !sp.getBoolean("camIntro", false)) { showCamIntro(() -> setLayoutMode(1)); return; }
        sp.edit().putInt("layout", l).apply();
        camHalted = false;
        applyLayout();
    }

    void pickLayout() {
        String[] names = {"Standard  (car · music)", "Dash cam  (car · live front camera · music)"};
        new AlertDialog.Builder(this, dlg())
                .setTitle("Home screen layout")
                .setSingleChoiceItems(names, dashLayout() ? 1 : 0, (d, w) -> { d.dismiss(); setLayoutMode(w); })
                .show();
    }

    void showCamIntro(final Runnable then) {
        boolean both = DashCam.staConcurrency(getSystemService(android.net.wifi.WifiManager.class));
        new AlertDialog.Builder(this, dlg())
                .setTitle("Dash cam live view")
                .setMessage("CarDash joins the DDPAI's own Wi-Fi while its picture is on screen (the full view, or the "
                        + "home screen in Dash cam layout), the same way the DDPAI phone app does. "
                        + (both ? "This head unit can stay on your normal Wi-Fi at the same time."
                                : "On this head unit, other Wi-Fi (like a phone hotspot) pauses meanwhile, and wireless CarPlay may drop.")
                        + " It's released whenever you leave the home screen.\n\nThe first time, Android asks you to allow the "
                        + "connection. Make sure your phone isn't connected to the camera at the same time.")
                .setPositiveButton("Continue", (d, w) -> { sp.edit().putBoolean("camIntro", true).apply(); then.run(); })
                .setNegativeButton("Cancel", null)
                .show();
    }

    // ---- settings

    void showCamLog() {
        final String log = sp.getString("camLog", "No connection attempts yet.");
        new AlertDialog.Builder(this, dlg())
                .setTitle("Dash cam connection log")
                .setMessage(log)
                .setPositiveButton("Close", null)
                .setNeutralButton("Copy", (d, w) -> {
                    android.content.ClipboardManager cbm = getSystemService(android.content.ClipboardManager.class);
                    if (cbm != null) cbm.setPrimaryClip(android.content.ClipData.newPlainText("CarDash dash cam log", log));
                    toast("Log copied");
                })
                .show();
    }

    String rearLabel() {
        int m = rearMode();
        if (m == 0) return "off";
        if (m == 2) { String a = sp.getString("rearApp", null); return a == null ? "an app (not chosen)" : "open " + labelOf(a); }
        String id = rearCamId();
        return id == null ? "head unit camera (none found)" : "head unit camera " + id;
    }

    void pickRearSource() {
        final List<String[]> cams = RearCam.list(this);
        final List<String> labels = new ArrayList<>();
        final List<Runnable> acts = new ArrayList<>();
        String cur = rearMode() == 1 ? rearCamId() : null;
        for (final String[] c : cams) {
            labels.add("Head unit " + c[1] + (c[0].equals(cur) ? "   ✓" : ""));
            acts.add(() -> { sp.edit().putInt("rearMode", 1).putString("rearCamId", c[0]).apply(); showCamSettings(); });
        }
        if (cams.isEmpty()) { labels.add("(this head unit doesn't share a camera with apps)"); acts.add(this::pickRearSource); }
        labels.add("Open the head unit's camera app instead…" + (rearMode() == 2 ? "   ✓" : ""));
        acts.add(() -> pickApp("Rear camera app", sp.getString("rearApp", null), false, p -> {
            if (p != null) sp.edit().putInt("rearMode", 2).putString("rearApp", p).apply();
            showCamSettings();
        }));
        labels.add("Off" + (rearMode() == 0 ? "   ✓" : ""));
        acts.add(() -> { sp.edit().putInt("rearMode", 0).apply(); showCamSettings(); });
        new AlertDialog.Builder(this, dlg())
                .setTitle("Rear camera (wired to the head unit)")
                .setItems(labels.toArray(new String[0]), (d, w) -> acts.get(w).run())
                .setNegativeButton("Close", null)
                .show();
    }

    void showCamSettings() {
        final String ssid = sp.getString("camSsid", ""), seen = sp.getString("camSsidSeen", ""), model = sp.getString("camModel", "");
        final boolean smooth = sp.getBoolean("camSmooth", true);
        final List<String> labels = new ArrayList<>();
        final List<Runnable> acts = new ArrayList<>();
        labels.add("Open live view");
        acts.add(this::openCam);
        labels.add("Home screen layout:  " + (dashLayout() ? "Dash cam" : "Standard"));
        acts.add(this::pickLayout);
        labels.add("Rear camera:  " + rearLabel());
        acts.add(this::pickRearSource);
        labels.add("DDPAI Wi-Fi name:  " + (!ssid.isEmpty() ? ssid : !seen.isEmpty() ? "auto (" + seen + ")" : "auto (any name containing DDPAI)"));
        acts.add(() -> editText("DDPAI Wi-Fi name (leave empty for automatic)", ssid, v -> { sp.edit().putString("camSsid", v.trim()).apply(); showCamSettings(); }));
        labels.add("DDPAI Wi-Fi password:  " + sp.getString("camPass", "1234567890"));
        acts.add(() -> editText("DDPAI Wi-Fi password (default 1234567890)", sp.getString("camPass", "1234567890"),
                v -> { sp.edit().putString("camPass", v.trim()).apply(); showCamSettings(); }));
        labels.add("Quality:  " + (smooth ? "Smooth (camera's preview stream)" : "Full resolution"));
        acts.add(() -> { sp.edit().putBoolean("camSmooth", !smooth).apply(); showCamSettings(); });
        final boolean guard = sp.getBoolean("camAaGuard", true);
        labels.add("Wireless Android Auto / CarPlay:  " + (guard ? "protect it (camera pauses while connected)" : "camera connects anyway"));
        acts.add(() -> { sp.edit().putBoolean("camAaGuard", !guard).apply(); showCamSettings(); });
        final String hostedNow = PhoneLink.hosted();
        labels.add("Phone link right now:  " + (hostedNow != null ? "detected (" + hostedNow + ")" : "not detected"));
        acts.add(() -> new AlertDialog.Builder(this, dlg())
                .setTitle("Phone link detection")
                .setMessage("Wireless Android Auto and CarPlay run over a Wi-Fi network this head unit hosts for your phone. "
                        + "CarDash looks for that network (and for a phone-link app playing audio) and keeps the dash cam off "
                        + "the Wi-Fi while it's there.\n\nRight now: " + (hostedNow != null ? hostedNow : "nothing hosted")
                        + "\nWi-Fi chip: " + PhoneLink.concurrency(getSystemService(android.net.wifi.WifiManager.class))
                        + "\n\nIf this says \"detected\" even with your phone disconnected, your phone-link app keeps its "
                        + "network up all the time. Then set the option above to \"connect anyway\" and test whether Android Auto stays smooth.")
                .setPositiveButton("OK", (d, w) -> showCamSettings())
                .show());
        labels.add("A tap on the car:  " + CAR_TAPS[carTap()]);
        acts.add(() -> pick("A tap on the car", CAR_TAPS, carTap(), "carTap"));
        labels.add("Camera button:  " + CAM_KEYS[camKeyAt()]);
        acts.add(() -> pick("Camera button", CAM_KEYS, camKeyAt(), "camKey"));
        labels.add("Last connection log…" + (model.isEmpty() ? "" : "   (last camera: " + model + ")"));
        acts.add(this::showCamLog);
        new AlertDialog.Builder(this, dlg())
                .setTitle("Dash cam  ·  DDPAI front + head unit rear")
                .setItems(labels.toArray(new String[0]), (d, w) -> acts.get(w).run())
                .setNegativeButton("Close", null)
                .show();
    }

    void editText(String title, String value, java.util.function.Consumer<String> done) {
        final android.widget.EditText e = new android.widget.EditText(this);
        e.setSingleLine(true);
        e.setText(value);
        e.setSelection(e.getText().length());
        android.widget.FrameLayout box = new android.widget.FrameLayout(this);
        box.setPadding(dp(24), dp(8), dp(24), 0);
        box.addView(e);
        new AlertDialog.Builder(this, dlg())
                .setTitle(title)
                .setView(box)
                .setPositiveButton("Save", (d, w) -> done.accept(e.getText().toString()))
                .setNegativeButton("Cancel", null)
                .show();
    }

    // ------------------------------------------------------------------ resume music after start

    /** Opt-in. Once per boot: if nothing is playing ~8 s after start, press "play" for the last player. */
    void maybeResumeMusic() {
        if (!sp.getBoolean("autoPlay", false)) return;
        if (!Boot.isNew(this, sp, "autoPlayBoot")) return; // already done this boot
        ui.postDelayed(() -> {
            // marked only now: if the unit closes CarDash within these 8 s, the next start still does it
            Boot.mark(this, sp, "autoPlayBoot");
            if (am.isMusicActive() || (ctl != null && isPlaying(ctl))) return;
            Diag.log("media", "resume music after start: pressing play");
            if (ctl != null) ctl.getTransportControls().play();
            else sendKey(KeyEvent.KEYCODE_MEDIA_PLAY); // Android routes this to the last music app, even if closed
        }, 8000);
    }

    // ------------------------------------------------------------------ screensaver

    long movedReal;  // the same, counting time asleep
    long movedAt;   // uptime of the last GPS fix with the car moving; 0 = not since CarDash started

    int saverMinutes() { return sp.getInt("saverMin", 2); }

    final Runnable idleR = new IdleR();
    class IdleR implements Runnable {
        @Override public void run() {
            if (!resumed || saverOn || camOpen) return;
            if (drawerOpen || lastSpeed > 2.8f) { // drawer open / driving: wait
                ui.postDelayed(this, 30_000);
                return;
            }
            // a red light isn't parked: the car must have stood still for the whole idle time too
            long left = movedAt == 0 ? 0 : movedAt + saverMinutes() * 60_000L - SystemClock.uptimeMillis();
            if (left > 0) {
                ui.postDelayed(this, left);
                return;
            }
            showSaver(false);
        }
    }

    void resetIdle() {
        ui.removeCallbacks(idleR);
        int min = saverMinutes();
        if (min > 0 && resumed && !saverOn) ui.postDelayed(idleR, min * 60_000L);
    }

    @Override
    public void onUserInteraction() {
        super.onUserInteraction();
        resetIdle();
    }

    int saverMedia = -1;

    void saverMediaPress(int i) {
        if (i == 0) skip(false);
        else if (i == 2) skip(true);
        else playPause();
    }

    /** While the saver is up, a touch only wakes the dashboard; it never presses what is underneath. */
    @Override
    public boolean dispatchTouchEvent(MotionEvent e) {
        int a = e.getActionMasked();
        if (saverMedia >= 0) {                  // a finger on the screensaver's media controls
            if (a == MotionEvent.ACTION_UP) {
                if (saver.mediaHit(e.getX(), e.getY()) == saverMedia) saverMediaPress(saverMedia);
                saver.setMediaPressed(-1);
                saverMedia = -1;
            } else if (a == MotionEvent.ACTION_CANCEL) {
                saver.setMediaPressed(-1);
                saverMedia = -1;
            }
            return true;
        }
        if (saverOn && a == MotionEvent.ACTION_DOWN) {
            int hit = saver.mediaHit(e.getX(), e.getY());
            if (hit >= 0) {                      // media controls: work them, the screensaver stays
                saverMedia = hit;
                saver.setMediaPressed(hit);
                return true;
            }
            // anywhere else: the cat (if it's asleep on the roof) runs off first, then the dashboard comes back
            if (!saver.catTap(this::hideSaver)) hideSaver();
            swallowTouch = true;
        }
        if (swallowTouch) {
            if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) swallowTouch = false;
            return true;
        }
        return super.dispatchTouchEvent(e);
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        if (saverOn && e.getAction() == KeyEvent.ACTION_DOWN) hideSaver();
        if (pages.keyHeard(e) || wheel(e)) return true;
        return super.dispatchKeyEvent(e);
    }

    int saverStyle() { return Math.max(0, Math.min(2, sp.getInt("saverStyle", SaverFace.PARKED))); }

    private void saverTrack() {
        saver.setNowPlaying(nowPlayingLine());
        MediaMetadata m = ctl == null ? null : ctl.getMetadata();
        saver.setTrack(m == null ? null : first(m, MediaMetadata.METADATA_KEY_TITLE, MediaMetadata.METADATA_KEY_DISPLAY_TITLE),
                m == null ? null : first(m, MediaMetadata.METADATA_KEY_ARTIST, MediaMetadata.METADATA_KEY_ALBUM_ARTIST));
    }

    /** What's worth knowing while parked: trouble first, then the weather, the fuel, and how long you've stood here. */
    void saverFacts() {
        List<SaverFace.Fact> l = new ArrayList<>();
        if (sp.getBoolean("saverFacts", true)) {
            String open = car.live ? openDoors() : null, bad = watch.now != Health.FINE ? Health.TITLE[watch.now] : tyreLine();
            if (open != null && !open.isEmpty()) l.add(new SaverFace.Fact(open, "", true));
            if (parkLine() != null) l.add(new SaverFace.Fact(parkLine(), "", TripService.park(this).left(TripService.now()) <= 10));
            if (bad != null) l.add(new SaverFace.Fact(bad, "", true));
            if (weatherOn() && !sky.old(System.currentTimeMillis())) l.add(new SaverFace.Fact(degrees(sky.temp) + "°", weatherLine(), sky.icy()));
            String fuel = car.live ? carValue(CarCodec.FUEL, car.values.get(CarCodec.FUEL)) : null;
            if (fuel != null) l.add(new SaverFace.Fact(fuel + "%", "fuel", false));
            long min = movedReal == 0 ? 0 : (SystemClock.elapsedRealtime() - movedReal) / 60_000;
            if (min > 0) l.add(new SaverFace.Fact(min < 60 ? min + " min" : min / 60 + " h " + min % 60 + " min", "parked", false));
        }
        saver.setFacts(l.size() > 3 ? l.subList(0, 3) : l);
    }

    String nowPlayingLine() {
        MediaMetadata m = ctl == null ? null : ctl.getMetadata();
        if (m == null) return "";
        String t = first(m, MediaMetadata.METADATA_KEY_TITLE, MediaMetadata.METADATA_KEY_DISPLAY_TITLE);
        String a = first(m, MediaMetadata.METADATA_KEY_ARTIST, MediaMetadata.METADATA_KEY_ALBUM_ARTIST);
        if (t == null) return "";
        return "\u266A  " + t + (a == null ? "" : "  \u00B7  " + a);
    }

    boolean saverManual;   // started by hand (moon key, long-press, Start now) rather than by the idle timer
    int saverMoveFixes;

    /**
     * Driving off while the screensaver is up: the dashboard comes back (the cat, if it's asleep on
     * the roof, bolts first). Two GPS fixes above ~8 km/h, so standstill jitter never wakes it. The
     * idle screensaver always closes; one started by hand closes too unless that's switched off.
     */
    void saverSpeedCheck(float ms) {
        if (!saverOn) { saverMoveFixes = 0; return; }
        if (ms < 2.2f) { saverMoveFixes = 0; return; }
        if (++saverMoveFixes < 2) return;
        if (!saverMayAutoClose()) return;
        saverMoveFixes = 0;
        Diag.log("ui", "screensaver closed: the car is moving (" + Math.round(ms * 3.6f) + " km/h)");
        if (!saver.catTap(this::hideSaver)) hideSaver();
    }

    /** The idle screensaver always may; one started by hand only if Settings says so (default yes). */
    boolean saverMayAutoClose() { return !saverManual || sp.getBoolean("saverMoveOff", true); }

    void showSaver(boolean manual) {
        saverManual = manual;
        saverMoveFixes = 0;
        showSaver();
    }

    void showSaver() {
        if (saverOn || saver == null) return;
        Diag.log("ui", "screensaver on (" + (saverManual ? "started by hand" : "idle") + ")");
        saverOn = true;
        saverAt = SystemClock.elapsedRealtime();
        ui.removeCallbacks(idleR);
        ui.removeCallbacks(ticker);
        saverTrack();
        saverFacts();
        int v = lastSpeed < 0 ? 0 : Math.round(lastSpeed * (mph() ? 2.23694f : 3.6f));
        saver.setSpeed(v >= 5 ? v + " " + unitName() : "");
        saver.setAlpha(0f);
        saver.setVisibility(View.VISIBLE);
        saver.holdIntro(true);   // the car rolls in once the fade is done (one still picture while fading)
        saver.start();
        updateCamSession(); // no camera streaming behind the screensaver
        saver.animate().alpha(1f).setStartDelay(0).setDuration(700).setInterpolator(Anim.OUT).withLayer()
                .withEndAction(() -> {
                    if (!saverOn) return;
                    mainView.setVisibility(View.INVISIBLE);   // nothing drawn underneath from now on
                    saver.holdIntro(false);
                })
                .start();
        drive.setActive(false);
        syncIsland();
    }

    void hideSaver() {
        if (!saverOn) return;
        Diag.log("ui", "screensaver off");
        saverOn = false;
        saver.animate().cancel();
        mainView.setVisibility(View.VISIBLE);
        if (resumed) {
            // quick fade back to the dashboard (GPU layer: one texture, no redraws). The dashboard was
            // invisible behind the saver, so its first frame back is a heavy one: start the fade two
            // frames later, while the saver still covers it, and the fade itself never stutters
            saver.animate().alpha(0f).setStartDelay(34).setDuration(220).withLayer().withEndAction(() -> {
                if (!saverOn) { saver.stop(); saver.setVisibility(View.GONE); }
            }).start();
        } else {
            saver.stop();
            saver.setVisibility(View.GONE);
        }
        syncDriveActive();
        if (resumed) renderState(); // restart the progress ticker
        updateCamSession();
        resetIdle();
        if (resumed && SystemClock.elapsedRealtime() - saverAt >= NEW_SESSION_MS) queueGreeting(false, 260);
    }

    /** Frame rate of the long animations (road, screensaver cat, clouds): Auto measures this unit. */
    void setMotion(int mode) {
        sp.edit().putInt("motion", mode).apply();
        Pace.setMode(mode);
        if (mode == Pace.AUTO) Pace.watch(getWindow());
        Diag.log("perf", "motion set to " + Pace.describe());
    }

    void pickSaver() {
        final int[] opts = {0, 1, 2, 5, 10, 15};
        String[] names = new String[opts.length];
        int cur = 0;
        for (int i = 0; i < opts.length; i++) {
            names[i] = opts[i] == 0 ? "Off" : "After " + opts[i] + " min idle (when parked)";
            if (opts[i] == saverMinutes()) cur = i;
        }
        new AlertDialog.Builder(this, dlg())
                .setTitle("Screensaver  ·  tap the clock to start it now")
                .setPositiveButton("Start now", (d, w) -> showSaver(true))
                .setSingleChoiceItems(names, cur, (d, w) -> {
                    sp.edit().putInt("saverMin", opts[w]).apply();
                    d.dismiss();
                    resetIdle();
                })
                .show();
    }

    // ------------------------------------------------------------------ RAM optimiser

    final Runnable ramTick = new RamTick();
    class RamTick implements Runnable {
        @Override public void run() { updateRam(); if (heatTurn = !heatTurn) feelHeat(); ui.postDelayed(this, 15_000); }
        private boolean heatTurn;
    }

    final Runnable homeClean = new HomeClean();
    class HomeClean implements Runnable {
        @Override public void run() { booster.auto(dockSet(), player()); }
    }

    final Runnable periodicClean = new PeriodicClean();
    class PeriodicClean implements Runnable {
        @Override public void run() { booster.auto(dockSet(), player()); ui.postDelayed(this, 3 * 60_000); }
    }

    final Runnable bootClean = new BootClean();
    class BootClean implements Runnable {
        @Override public void run() { booster.lastAuto = 0; booster.auto(dockSet(), player()); }
    }

    Set<String> dockSet() {
        Set<String> d = new HashSet<>();
        for (int i = 0; i < SLOTS; i++) { String p = sp.getString("dock" + i, null); if (p != null) d.add(p); }
        return d;
    }

    void updateRam() {
        int pct = booster.usedPct();
        setT(ramTv, "Memory " + pct + "%");
        int col = pct >= 88 ? look.alert : look.text2;
        if (ramTv.getCurrentTextColor() != col) ramTv.setTextColor(col);
    }

    void manualClean() {
        if (booster.busy) return;
        setT(ramTv, "Cleaning");
        booster.cleanNow(dockSet(), player());
    }

    static String mb(long bytes) { return Math.round(bytes / 1048576f) + " MB"; }

    class BoostL implements Booster.Listener {
        @Override public void onCleaned(Booster.Result r) {
            Diag.log("ram", (r.manual ? "manual" : "auto") + " clean: freed " + mb(r.freed) + ", stopped " + r.stopped
                    + ", available " + mb(r.avail) + " of " + mb(r.total));
            updateRam();
            if (!r.manual) return; // automatic passes are silent
            String used = "RAM " + Math.round(100f * (r.total - r.avail) / r.total) + "% used";
            if (r.freed < 8L << 20 && r.stopped <= 0) toast("Already lean  ·  " + used);
            else toast("Freed " + mb(r.freed) + (r.stopped > 0 ? " from " + r.stopped + " apps" : "") + "  ·  " + used);
        }

        @Override public void onAutoBlocked(String pkg) {
            toast(labelOf(pkg) + " kept restarting itself, so it is now blocked from running in the background. "
                    + "Undo in RAM optimiser.");
        }

        @Override public void onDeepResult(boolean ok) {
            toast(ok ? "Deep mode on (root granted)" : "Root was not granted: staying in normal mode");
            showOptimizer();
        }
    }

    void showOptimizer() {
        ActivityManager.MemoryInfo m = booster.mem();
        final boolean rootPresent = RootShell.present(), deep = booster.deepOn();
        final Set<String> never = booster.set("boostNever"), always = booster.set("boostAlways"),
                blocked = booster.set("boostBlocked");
        long lastAt = sp.getLong("lastAt", 0);
        final List<String> labels = new ArrayList<>();
        final List<Runnable> acts = new ArrayList<>();
        labels.add("Clean now");
        acts.add(this::manualClean);
        labels.add("Automatic:  " + (booster.autoOn() ? "on — acts only when RAM is tight" : "off"));
        acts.add(() -> { sp.edit().putBoolean("boostAuto", !booster.autoOn()).apply(); showOptimizer(); });
        labels.add("Keep dock apps ready:  " + (booster.keepDock() ? "on" : "off"));
        acts.add(() -> { sp.edit().putBoolean("boostDock", !booster.keepDock()).apply(); showOptimizer(); });
        labels.add("Strength:  " + (booster.mode() == Policy.BALANCED
                ? "Balanced — acts below 30% free RAM" : "Gentle — acts below 20% free RAM (recommended)"));
        acts.add(() -> {
            sp.edit().putInt("boostMode", booster.mode() == Policy.BALANCED ? Policy.GENTLE : Policy.BALANCED).apply();
            showOptimizer();
        });
        labels.add("Protected car & phone-link apps…");
        acts.add(this::showCarApps);
        final boolean ua = booster.usageAccess();
        labels.add("Usage access:  " + (ua ? "granted — sees every app you open" : "off — tap to grant (smarter, optional)"));
        acts.add(() -> {
            if (ua || !tryStart(new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)))
                adbHint("Usage access", "adb shell appops set " + getPackageName() + " GET_USAGE_STATS allow");
        });
        labels.add("Never stop…  (" + never.size() + ")");
        acts.add(() -> pickAppSet("Never stop these apps", "boostNever", false));
        labels.add("Always stop in background…  (" + always.size() + ")");
        acts.add(() -> pickAppSet("Always stop when in background", "boostAlways", true));
        labels.add("Deep mode (root):  " + (deep ? "on" : rootPresent ? "off — tap to enable" : "needs a rooted unit"));
        acts.add(() -> {
            if (deep) { booster.disableDeep(); toast("Deep mode off"); showOptimizer(); }
            else if (rootPresent) { toast("Asking for root…"); booster.enableDeep(); }
            else toast("No root found on this head unit. Normal mode is active and safe.");
        });
        if (deep) {
            labels.add("Auto-block apps that keep restarting:  " + (booster.autoBlockOn() ? "on" : "off"));
            acts.add(() -> { sp.edit().putBoolean("boostAutoBlock", !booster.autoBlockOn()).apply(); showOptimizer(); });
            labels.add("Blocked from background…  (" + blocked.size() + ")");
            acts.add(this::showBlocked);
        }
        labels.add(lastAt == 0 ? "Last clean:  not yet"
                : "Last clean:  freed " + mb(sp.getLong("lastFreed", 0)) + ", "
                + android.text.format.DateUtils.getRelativeTimeSpanString(lastAt));
        acts.add(() -> { });
        new AlertDialog.Builder(this, dlg())
                .setTitle("RAM  ·  " + mb(m.availMem) + " free of " + mb(m.totalMem))
                .setItems(labels.toArray(new String[0]), (d, w) -> acts.get(w).run())
                .setNegativeButton("Close", null)
                .show();
    }

    void adbHint(String what, String cmd) {
        new AlertDialog.Builder(this, dlg())
                .setTitle(what)
                .setMessage("If this head unit hides the setting, grant it once from a computer:\n\n" + cmd)
                .setPositiveButton("OK", (d, w) -> showOptimizer())
                .show();
    }

    /** Lists everything the optimiser will never stop because a car or phone-link feature depends on it. */
    void showCarApps() {
        final Map<String, String> visible = new HashMap<>(); // snapshot on the UI thread
        for (AppEntry e : apps) visible.put(e.pkg, e.label);
        booster.ex.execute(() -> {
            Set<String> s = booster.carApps();
            final List<String> first = new ArrayList<>(), rest = new ArrayList<>();
            for (String p : s) {
                String l = visible.get(p);
                if (l != null) { first.add(l); continue; }      // apps you can see in the drawer
                String bgLabel = p;                             // services / system parts
                try { bgLabel = String.valueOf(pm.getApplicationLabel(pm.getApplicationInfo(p, 0))); } catch (Exception ignored) { }
                rest.add(bgLabel + "   (background)");
            }
            Collections.sort(first, String.CASE_INSENSITIVE_ORDER);
            Collections.sort(rest, String.CASE_INSENSITIVE_ORDER);
            first.addAll(rest);
            ui.post(() -> new AlertDialog.Builder(this, dlg())
                    .setTitle("Never stopped (" + first.size() + "): phone links, CarPlay / Android Auto, Bluetooth, cameras, CAN…")
                    .setItems(first.toArray(new String[0]), null)
                    .setPositiveButton("OK", (d, w) -> showOptimizer())
                    .show());
        });
    }

    /** Multi-select over installed apps, saved as a string set. */
    void pickAppSet(final String title, final String key, final boolean warnSystem) {
        if (!appsLoaded) { loadApps(() -> pickAppSet(title, key, warnSystem)); return; }
        final Set<String> cur = booster.set(key);
        final String[] names = new String[apps.size()];
        final boolean[] on = new boolean[apps.size()];
        for (int i = 0; i < apps.size(); i++) {
            AppEntry e = apps.get(i);
            names[i] = e.label + (e.sys ? "   (system)" : "");
            on[i] = cur.contains(e.pkg);
        }
        new AlertDialog.Builder(this, dlg())
                .setTitle(title)
                .setMultiChoiceItems(names, on, (d, w, c) -> on[w] = c)
                .setPositiveButton("Save", (d, w) -> {
                    Set<String> out = new HashSet<>();
                    for (int i = 0; i < on.length; i++) if (on[i]) out.add(apps.get(i).pkg);
                    booster.putSet(key, out);
                    if (warnSystem) for (String p : out) {
                        AppEntry e = byPkg.get(p);
                        if (e != null && e.sys) { toast("Note: system apps in this list are stopped too"); break; }
                    }
                    showOptimizer();
                })
                .setNegativeButton("Cancel", (d, w) -> showOptimizer())
                .show();
    }

    void showBlocked() {
        final List<String> pk = booster.sorted(booster.set("boostBlocked"));
        final Set<String> auto = booster.set("boostAutoBlocked");
        final List<String> labels = new ArrayList<>();
        labels.add("+  Block an app…");
        for (String p : pk) labels.add(labelOf(p) + (auto.contains(p) ? "   (auto: kept restarting)" : "") + "   — tap to unblock");
        new AlertDialog.Builder(this, dlg())
                .setTitle("Blocked from running in the background")
                .setItems(labels.toArray(new String[0]), (d, w) -> {
                    if (w == 0) {
                        pickApp("Block from background", null, false, p -> {
                            if (p == null) return;
                            booster.blockAsync(p);
                            toast(labelOf(p) + " blocked from background");
                        });
                    } else {
                        String p = pk.get(w - 1);
                        booster.unblockAsync(p);
                        toast(labelOf(p) + " unblocked");
                    }
                })
                .setNegativeButton("Back", (d, w) -> showOptimizer())
                .show();
    }

    void pickAlert() {
        final String unit = mph() ? " mph" : " km/h";
        String[] names = new String[ALERTS.length];
        int cur = 0, a = sp.getInt("alert", 0);
        for (int i = 0; i < ALERTS.length; i++) {
            names[i] = ALERTS[i] == 0 ? "Off" : "Above " + ALERTS[i] + unit;
            if (ALERTS[i] == a) cur = i;
        }
        new AlertDialog.Builder(this, dlg())
                .setTitle("Speed alert (number turns red)")
                .setSingleChoiceItems(names, cur, (d, w) -> {
                    sp.edit().putInt("alert", ALERTS[w]).apply();
                    renderSpeed(lastSpeed);
                    d.dismiss();
                })
                .show();
    }

    // ------------------------------------------------------------------ utils

    boolean tryStart(Intent i) {
        try {
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    void startSafe(Intent i) {
        if (!tryStart(i)) toast("Not available on this unit");
    }

    // ------------------------------------------------------------------ music card: app widget (optional)
    //
    // Android can't show another app's screen inside ours, but it can host the app's own home-screen
    // widget: Spotify, YouTube Music, AIMP… draw it, Android hands us the result (RemoteViews), and
    // taps go back to the app. It costs a few MB; the music app itself is running anyway when it plays.

    static final int WIDGET_HOST_ID = 0xCA2D, REQ_WIDGET_BIND = 41, REQ_WIDGET_CONFIG = 42;

    String musicCardLabel() {
        if (widgetView == null) return "CarDash player";
        android.appwidget.AppWidgetProviderInfo i = widgetView.getAppWidgetInfo();
        return i == null ? "app widget" : labelOf(i.provider.getPackageName()) + " widget";
    }

    void showMusicCardMenu() {
        String[] items = {
                "CarDash player" + (widgetView == null ? "   \u2713" : "") + "   (lightest: built in)",
                "A music app's own widget…" + (widgetView != null ? "   \u2713  " + musicCardLabel() : "")};
        new AlertDialog.Builder(this, dlg())
                .setTitle("Music card")
                .setItems(items, (d, w) -> { if (w == 0) forgetWidget(); else pickWidget(); })
                .setNegativeButton("Close", null)
                .show();
    }

    void showWidgetMenu() {
        android.appwidget.AppWidgetProviderInfo i = widgetView == null ? null : widgetView.getAppWidgetInfo();
        final String pkg = i == null ? null : i.provider.getPackageName();
        java.util.List<String> labels = new ArrayList<>();
        java.util.List<Runnable> acts = new ArrayList<>();
        if (pkg != null) { labels.add("Open " + labelOf(pkg)); acts.add(() -> launch(pkg)); }
        labels.add("Change widget…"); acts.add(this::pickWidget);
        labels.add("Back to the CarDash player"); acts.add(this::forgetWidget);
        new AlertDialog.Builder(this, dlg())
                .setTitle("Music card  ·  " + musicCardLabel())
                .setItems(labels.toArray(new String[0]), (d, w) -> acts.get(w).run())
                .setNegativeButton("Close", null)
                .show();
    }

    void pickWidget() {
        if (!appsLoaded) { loadApps(this::pickWidget); return; } // for the app icons
        final java.util.List<android.appwidget.AppWidgetProviderInfo> all = new ArrayList<>();
        try { all.addAll(awm.getInstalledProviders()); } catch (Exception ignored) { }
        if (all.isEmpty()) { toast("No app on this head unit offers a widget"); return; }
        final Set<String> music = musicApps();
        final Collator col = Collator.getInstance();
        final Map<String, String> label = new HashMap<>();
        for (android.appwidget.AppWidgetProviderInfo i : all) {
            String app = labelOf(i.provider.getPackageName());
            String w = String.valueOf(i.loadLabel(pm));
            label.put(i.provider.flattenToString(), w.equalsIgnoreCase(app) ? app : app + "  \u00B7  " + w);
        }
        Collections.sort(all, (a, b) -> {
            boolean ma = music.contains(a.provider.getPackageName()), mb = music.contains(b.provider.getPackageName());
            if (ma != mb) return ma ? -1 : 1;
            return col.compare(label.get(a.provider.flattenToString()), label.get(b.provider.flattenToString()));
        });
        BaseAdapter ad = new BaseAdapter() {
            @Override public int getCount() { return all.size(); }
            @Override public Object getItem(int p) { return all.get(p); }
            @Override public long getItemId(int p) { return p; }
            @Override public View getView(int p, View v, ViewGroup parent) {
                if (v == null) {
                    LinearLayout l = new LinearLayout(MainActivity.this);
                    l.setOrientation(LinearLayout.HORIZONTAL);
                    l.setGravity(Gravity.CENTER_VERTICAL);
                    l.setPadding(dp(20), dp(10), dp(20), dp(10));
                    l.addView(new ImageView(MainActivity.this), new LinearLayout.LayoutParams(dp(36), dp(36)));
                    TextView tv = new TextView(MainActivity.this);
                    tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
                    tv.setSingleLine(true);
                    tv.setEllipsize(TextUtils.TruncateAt.END);
                    tv.setTextColor(look.text);
                    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                    lp.leftMargin = dp(16);
                    l.addView(tv, lp);
                    v = l;
                }
                android.appwidget.AppWidgetProviderInfo i = all.get(p);
                LinearLayout l = (LinearLayout) v;
                AppEntry e = byPkg.get(i.provider.getPackageName());
                ((ImageView) l.getChildAt(0)).setImageBitmap(e != null ? e.icon : null);
                ((TextView) l.getChildAt(1)).setText(label.get(i.provider.flattenToString()));
                return v;
            }
        };
        new AlertDialog.Builder(this, dlg())
                .setTitle("Widget for the music card  ·  music apps first")
                .setAdapter(ad, (d, w) -> bindWidget(all.get(w)))
                .setNegativeButton("Cancel", null)
                .show();
    }

    /** Android asks once ("Allow CarDash to create widgets…? Always allow") unless that was already granted. */
    void bindWidget(android.appwidget.AppWidgetProviderInfo info) {
        cancelPendingWidget();
        int id = widgetHost.allocateAppWidgetId();
        sp.edit().putInt("widgetPending", id).apply();
        boolean ok;
        try { ok = awm.bindAppWidgetIdIfAllowed(id, info.getProfile(), info.provider, null); }
        catch (Exception e) { ok = false; }
        if (ok) { configureWidget(id); return; }
        Intent i = new Intent(android.appwidget.AppWidgetManager.ACTION_APPWIDGET_BIND)
                .putExtra(android.appwidget.AppWidgetManager.EXTRA_APPWIDGET_ID, id)
                .putExtra(android.appwidget.AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, info.provider)
                .putExtra(android.appwidget.AppWidgetManager.EXTRA_APPWIDGET_PROVIDER_PROFILE, info.getProfile());
        try {
            startActivityForResult(i, REQ_WIDGET_BIND);
        } catch (Exception e) {
            cancelPendingWidget();
            new AlertDialog.Builder(this, dlg()).setTitle("Widgets not available")
                    .setMessage("This head unit's Android doesn't let apps host widgets (the permission screen is missing). "
                            + "The CarDash player stays on.")
                    .setPositiveButton("OK", null).show();
        }
    }

    void configureWidget(int id) {
        android.appwidget.AppWidgetProviderInfo info = awm.getAppWidgetInfo(id);
        if (info == null) { cancelPendingWidget(); toast("That widget isn't available any more"); return; }
        boolean optional = Build.VERSION.SDK_INT >= 31
                && (info.widgetFeatures & android.appwidget.AppWidgetProviderInfo.WIDGET_FEATURE_CONFIGURATION_OPTIONAL) != 0;
        if (info.configure != null && !optional) {
            try { widgetHost.startAppWidgetConfigureActivityForResult(this, id, 0, REQ_WIDGET_CONFIG, null); return; }
            catch (Exception ignored) { } // not startable: use the widget as it is
        }
        commitWidget(id);
    }

    void commitWidget(int id) {
        sp.edit().remove("widgetPending").apply();
        android.appwidget.AppWidgetProviderInfo info = awm.getAppWidgetInfo(id);
        if (info == null) { widgetHost.deleteAppWidgetId(id); toast("That widget isn't available any more"); return; }
        int old = sp.getInt("widgetId", -1);
        if (old >= 0 && old != id) try { widgetHost.deleteAppWidgetId(old); } catch (Exception ignored) { }
        sp.edit().putInt("widgetId", id).apply();
        showWidget(id, info);
    }

    void cancelPendingWidget() {
        int p = sp.getInt("widgetPending", -1);
        if (p >= 0) {
            try { widgetHost.deleteAppWidgetId(p); } catch (Exception ignored) { }
            sp.edit().remove("widgetPending").apply();
        }
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == REQ_BADGE) {
            if (res == RESULT_OK && data != null && data.getData() != null) onBadgePicked(data.getData());
            return;
        }
        if (req == REQ_WALL || req == REQ_SAVE || req == REQ_LOAD) {
            Uri u = res == RESULT_OK && data != null ? data.getData() : null;
            if (u == null) return;
            if (req == REQ_WALL) onWallPicked(u); else if (req == REQ_SAVE) backups.save(u); else backups.load(u);
            return;
        }
        if (req != REQ_WIDGET_BIND && req != REQ_WIDGET_CONFIG) return;
        int id = sp.getInt("widgetPending", -1);
        if (id < 0) return;
        if (res != RESULT_OK) { cancelPendingWidget(); return; }
        if (req == REQ_WIDGET_BIND) configureWidget(id); else commitWidget(id);
    }

    /** At start-up: put the chosen widget back, and drop any widget ids an interrupted setup left behind. */
    void restoreWidget() {
        int id = sp.getInt("widgetId", -1);
        sp.edit().remove("widgetPending").apply();
        try {
            for (int x : widgetHost.getAppWidgetIds()) if (x != id) widgetHost.deleteAppWidgetId(x);
        } catch (Exception ignored) { }
        if (id < 0) return;
        android.appwidget.AppWidgetProviderInfo info = null;
        try { info = awm.getAppWidgetInfo(id); } catch (Exception ignored) { }
        if (info == null) { forgetWidget(); return; } // the app was uninstalled
        showWidget(id, info);
    }

    void showWidget(int id, android.appwidget.AppWidgetProviderInfo info) {
        try {
            android.appwidget.AppWidgetHostView v = widgetHost.createView(this, id, info);
            if (widgetView != null) widgetCard.removeView(widgetView);
            widgetView = v;
            widgetW = widgetH = 0;
            widgetCard.addView(v, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        } catch (Exception e) {
            toast("Couldn't show the widget: " + e.getMessage());
            forgetWidget();
            return;
        }
        ui.removeCallbacks(ticker);
        placeVolume();
        placeCards();
        widgetListen(true);
    }

    void forgetWidget() {
        int id = sp.getInt("widgetId", -1);
        sp.edit().remove("widgetId").apply();
        if (id >= 0) try { widgetHost.deleteAppWidgetId(id); } catch (Exception ignored) { }
        boolean was = widgetView != null;
        if (widgetView != null) { widgetCard.removeView(widgetView); widgetView = null; }
        placeVolume();
        placeCards();
        if (was) {
            widgetListen(false);
            trackKey = null;
            renderMeta();
            renderState();
        }
    }

    /** Tell the widget how much room it has, so responsive widgets (Android 12+) pick their best layout. */
    void sizeWidget() {
        if (widgetView == null) return;
        float d = getResources().getDisplayMetrics().density;
        int w = Math.round((widgetCard.getWidth() - widgetCard.getPaddingLeft() - widgetCard.getPaddingRight()) / d);
        int h = Math.round((widgetCard.getHeight() - widgetCard.getPaddingTop() - widgetCard.getPaddingBottom()) / d);
        if (w <= 0 || h <= 0 || (w == widgetW && h == widgetH)) return;
        widgetW = w;
        widgetH = h;
        final android.appwidget.AppWidgetHostView v = widgetView;
        ui.post(() -> {
            if (v != widgetView) return;
            try {
                if (Build.VERSION.SDK_INT >= 31) {
                    v.updateAppWidgetSize(new Bundle(), Collections.singletonList(new android.util.SizeF(widgetW, widgetH)));
                } else {
                    //noinspection deprecation
                    v.updateAppWidgetSize(null, widgetW, widgetH, widgetW, widgetH);
                }
            } catch (Exception ignored) { }
        });
    }

    // ------------------------------------------------------------------ greeting

    static final long NEW_SESSION_MS = 10 * 60_000L;
    String greetPhrase = "";

    boolean greetOn() { return sp.getBoolean("greetOn", true); }

    String greetUser() { return sp.getString("greetName", "").trim(); }

    /** 5:00-11:59 morning, 12:00-16:59 afternoon, 17:00-4:59 evening. */
    static String dayGreeting() {
        int h = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY);
        return h >= 5 && h < 12 ? "Good morning" : h >= 12 && h < 17 ? "Good afternoon" : "Good evening";
    }

    final Runnable greetR = this::runGreeting;

    /** @param welcome first start after install / boot: "Welcome", turning into the time-of-day greeting. */
    void queueGreeting(boolean welcome, long delayMs) {
        if (!greetOn()) return;
        greetPendingWelcome |= welcome;
        ui.removeCallbacks(greetR);
        ui.postDelayed(greetR, delayMs);
    }

    void runGreeting() {
        boolean welcome = greetPendingWelcome;
        greetPendingWelcome = false;
        boolean moving = lastSpeed >= 2f && SystemClock.elapsedRealtime() - lastFix < 5000;
        if (moving || !greetOn()) return; // already driving: no greeting to dismiss
        showGreeting(welcome);
    }

    final Runnable greetToDayR = () -> { if (greetShown && greetWelcome) setGreetingText(false, true); };

    void showGreeting(boolean welcome) {
        greetMoving = 0;
        ui.removeCallbacks(greetToDayR);
        if (welcome) ui.postDelayed(greetToDayR, 4500); // "Welcome, Mahabub" -> "Good evening, Mahabub"
        if (greetShown) { setGreetingText(welcome, true); return; }
        setGreetingText(welcome, false);
        greetShown = true;
        // speed out (it's 0 while parked anyway), greeting in: GPU alpha / translation only
        speedBox.animate().cancel();
        speedBox.animate().alpha(0f).translationY(-dp(6)).setStartDelay(0).setDuration(200)
                .setInterpolator(Anim.OUT).withLayer()
                .withEndAction(() -> { if (greetShown) speedBox.setVisibility(View.INVISIBLE); }).start();
        greetBox.animate().cancel();
        greetBox.setAlpha(1f);
        greetBox.setTranslationY(0f);
        greetBox.setVisibility(View.VISIBLE);
        rise(greetLabel, 140);
        rise(greetName, 230);
    }

    void rise(View v, long delay) {
        v.animate().cancel();
        v.setAlpha(0f);
        v.setTranslationY(dp(10));
        v.animate().alpha(1f).translationY(0f).setStartDelay(delay).setDuration(560).setInterpolator(Anim.OUT).start();
    }

    /** @param morph cross-fade from the text that's showing now */
    void setGreetingText(final boolean welcome, boolean morph) {
        final String user = greetUser();
        final String phrase = welcome ? "Welcome" : dayGreeting();
        if (morph && greetShown) {
            greetWelcome = welcome;
            greetPhrase = phrase;
            greetLabel.animate().cancel();
            greetLabel.animate().alpha(0f).translationY(-dp(6)).setStartDelay(0).setDuration(200).setInterpolator(Anim.OUT).start();
            greetName.animate().cancel();
            greetName.animate().alpha(0f).translationY(-dp(6)).setStartDelay(30).setDuration(200).setInterpolator(Anim.OUT)
                    .withEndAction(() -> {   // both are faded out by now: swap the words, rise back in
                        if (!greetShown) return;
                        applyGreetingText(welcome, phrase, user);
                        rise(greetLabel, 0);
                        rise(greetName, 80);
                    }).start();
            return;
        }
        applyGreetingText(welcome, phrase, user);
    }

    void applyGreetingText(boolean welcome, String phrase, String user) {
        greetWelcome = welcome;
        greetPhrase = phrase;
        if (user.isEmpty()) {   // no name yet: the small line invites you to add one
            greetLabel.setText("Tap to add your name");
            greetLabel.setTextColor(look.accent);
            greetName.setText(phrase);
        } else {
            greetLabel.setText(phrase);
            greetLabel.setTextColor(look.text2);
            greetName.setText(user);
        }
        fitGreetName();
    }

    /** Largest size up to greetNamePx that fits the slot on one line (long names shrink, then ellipsize). */
    void fitGreetName() {
        float px = greetNamePx > 0 ? greetNamePx : dp(40);
        int avail = dk(port ? 560 : cardsLeft() ? railLeft() ? 360 : 270 : railLeft() ? 260 : dashLayout() ? 440 : 520);   // short of the island and the cards
        android.text.TextPaint tp = new android.text.TextPaint(greetName.getPaint());
        tp.setTextSize(px);
        float w = tp.measureText(greetName.getText().toString());
        if (avail > 0 && w > avail) px = Math.max(dk(28), px * avail / w);
        if (Math.abs(greetName.getTextSize() - px) > 0.5f) greetName.setTextSize(TypedValue.COMPLEX_UNIT_PX, px);
    }

    void hideGreeting(boolean animate) {
        if (!greetShown) return;
        greetShown = false;
        ui.removeCallbacks(greetToDayR);
        greetBox.animate().cancel();
        speedBox.animate().cancel();
        speedBox.setVisibility(View.VISIBLE);
        if (!animate) {
            greetBox.setVisibility(View.GONE);
            speedBox.setAlpha(1f);
            speedBox.setTranslationY(0f);
            return;
        }
        greetBox.animate().alpha(0f).translationY(-dp(8)).setStartDelay(0).setDuration(240).setInterpolator(Anim.OUT).withLayer()
                .withEndAction(() -> { if (!greetShown) greetBox.setVisibility(View.GONE); }).start();
        speedBox.setAlpha(0f);
        speedBox.setTranslationY(dp(10));
        speedBox.animate().alpha(1f).translationY(0f).setStartDelay(120).setDuration(420).setInterpolator(Anim.OUT).withLayer().start();
    }

    void editGreetName() {
        editText("Your name  ·  for the greeting", greetUser(), v -> {
            String n = v.trim().replaceAll("\\s+", " ");
            if (n.length() > 20) n = n.substring(0, 20).trim();
            sp.edit().putString("greetName", n).putBoolean("greetOn", true).apply();
            if (greetShown) setGreetingText(greetWelcome, true);
            else queueGreeting(false, 150);
        });
    }

    void showGreetSettings() {
        final boolean on = greetOn();
        final String u = greetUser();
        String[] items = {
                "Your name:  " + (u.isEmpty() ? "not set" : u),
                "Greeting:  " + (on ? "on" : "off"),
                "Show it now"};
        new AlertDialog.Builder(this, dlg())
                .setTitle("Greeting  ·  Welcome after start-up, then good morning / afternoon / evening until you drive off")
                .setNegativeButton("Close", null)
                .setItems(items, (d, w) -> {
                    if (w == 0) editGreetName();
                    else if (w == 1) {
                        sp.edit().putBoolean("greetOn", !on).apply();
                        toast("Greeting: " + (!on ? "on" : "off"));
                        if (on) hideGreeting(true);
                    } else {
                        sp.edit().putBoolean("greetOn", true).apply();
                        ui.removeCallbacks(greetR);
                        showGreeting(false);
                    }
                })
                .show();
    }

    // ------------------------------------------------------------------ updates (GitHub Releases)

    static final String[] UPD_ACTIONS = {
            "Show the yellow update icon (tap it to download & install)",
            "Download in the background, then ask",
            "Install automatically when parked"};
    static final int UPD_YELLOW = 0xFFFFC21A, UPD_INK = 0xFF231A00;
    static final String DEV_NAME = "Mahabub Subhany", DEV_HANDLE = "ox1d3x3";
    static final String REPO_URL = "https://github.com/" + Updater.REPO, DEV_URL = "https://github.com/" + DEV_HANDLE;

    final Runnable updCheckR = new UpdCheck();
    class UpdCheck implements Runnable {
        @Override public void run() {
            if (!resumed) return;
            if (!online()) {                   // no network yet (just woke up, hotspot still joining): wait for it
                ui.postDelayed(this, 60_000);
                return;
            }
            updater.check(updater.action() != Updater.ACT_NOTIFY, () -> {
                if (updater.state == Updater.State.FAILED && updater.release == null) {
                    // a background check that failed (no internet yet, a dropped connection): try again
                    // quietly a few times instead of waiting six hours
                    if (resumed && updRetry < UPD_RETRY.length) {
                        long d = UPD_RETRY[updRetry++];
                        Diag.log("update", "retrying in " + (d / 60_000) + " min");
                        ui.removeCallbacks(updCheckR);
                        ui.postDelayed(updCheckR, d);
                    }
                } else {
                    updRetry = 0;
                }
            });
        }
    }

    static final long[] UPD_RETRY = {60_000, 5 * 60_000, 20 * 60_000};
    int updRetry;

    boolean online() {
        try {
            android.net.ConnectivityManager cm = (android.net.ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
            android.net.NetworkInfo ni = cm == null ? null : cm.getActiveNetworkInfo();
            return ni != null && ni.isConnected();
        } catch (Exception e) {
            return true;                       // can't tell: just try
        }
    }

    /** "Install automatically when parked": installs once the car is parked and nothing is in the way. */
    final Runnable updInstallR = new UpdInstall();
    class UpdInstall implements Runnable {
        @Override public void run() {
            if (!resumed || updater.state != Updater.State.READY || updater.action() != Updater.ACT_AUTO) return;
            Updater.Release r = updater.release;
            if (r == null || r.tag.equals(updAutoTried)) return;
            if (!rootUpdates() && !updater.canInstallWithoutRoot()) return;   // needs the one-time permission: the icon waits for a tap
            boolean parked = lastSpeed < 0.5f && !camOpen && !drawerOpen && !isFinishing();
            if (!parked) { ui.postDelayed(this, 30_000); return; }
            updAutoTried = r.tag;
            toast("Installing CarDash " + r.tag + "…");
            updater.install(rootUpdates());
        }
    }

    boolean rootUpdates() { return booster.deepOn() && RootShell.present(); }

    String updateSummary() {
        String v = "v" + updater.installedName();
        Updater.Release r = updater.release;
        switch (updater.state) {
            case READY: return v + "  ·  " + r.tag + " ready to install";
            case AVAILABLE: return v + "  ·  " + r.tag + " available";
            case DOWNLOADING: return v + "  ·  downloading " + updater.progress + "%";
            default: return v + "  ·  " + (updater.autoCheck() ? "checks automatically" : "automatic check off");
        }
    }

    /** The yellow update icon: amber pill, dark ink, the same in both themes so it always stands out. */
    void styleUpdChip() {
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
        g.setCornerRadius(dp(14));
        g.setColor(UPD_YELLOW);
        updChip.setBackground(new android.graphics.drawable.RippleDrawable(
                android.content.res.ColorStateList.valueOf(0x33000000), g, null));
        updChip.setTextColor(UPD_INK);
        Drawable ic = getDrawable(R.drawable.ic_update).mutate();
        ic.setTint(UPD_INK);
        int sz = dp(14);
        ic.setBounds(0, 0, sz, sz);
        updChip.setCompoundDrawablesRelative(ic, null, null, null);
        updChip.setCompoundDrawablePadding(dp(5));
    }

    void onUpdateState() {
        Diag.log("update", updater.state + (updater.release != null ? " " + updater.release.tag : "")
                + (updater.state == Updater.State.FAILED ? " · " + updater.error : "")
                + (updater.state == Updater.State.DOWNLOADING ? " " + updater.progress + "%" : ""));
        Updater.Release r = updater.release;
        String chip = null;
        switch (updater.state) {
            case AVAILABLE: chip = "UPDATE  " + r.tag; break;
            case DOWNLOADING: chip = r.tag + "  " + updater.progress + "%"; break;
            case READY: chip = "INSTALL  " + r.tag; break;
            case INSTALLING: chip = "INSTALLING…"; break;
            case FAILED: if (r != null) chip = "UPDATE  " + r.tag; break; // a failed download: tap to retry
            default: break;
        }
        if (chip == null) {
            if (updChip.getVisibility() == View.VISIBLE) updChip.animate().alpha(0f).scaleX(0.85f).scaleY(0.85f).setStartDelay(0)
                    .setDuration(200).withLayer().withEndAction(() -> updChip.setVisibility(View.GONE)).start();
        } else {
            setT(updChip, chip);
            if (updChip.getVisibility() != View.VISIBLE) {
                updChip.setAlpha(0f);
                updChip.setScaleX(0.6f);
                updChip.setScaleY(0.6f);
                updChip.setVisibility(View.VISIBLE);
                // pops in, then two soft pulses to catch the eye, then sits still (no endless animation)
                updChip.animate().alpha(1f).scaleX(1f).scaleY(1f).setStartDelay(0).setDuration(380).setInterpolator(Anim.POP).withLayer()
                        .withEndAction(() -> pulse(updChip, 2)).start();
            }
            // tell once per release when it was found in the background
            if (r != null && !updManual && (updater.state == Updater.State.AVAILABLE || updater.state == Updater.State.READY)
                    && !r.tag.equals(sp.getString("updToldTag", ""))) {
                sp.edit().putString("updToldTag", r.tag).apply();
                toast("CarDash " + r.tag + " is available: tap the yellow icon to update");
            }
        }
        if (updater.state == Updater.State.READY) {
            if (updInstallWhenReady) { updInstallWhenReady = false; installUpdate(); }
            else if (updater.action() == Updater.ACT_AUTO) { ui.removeCallbacks(updInstallR); ui.postDelayed(updInstallR, 20_000); }
        }
        if (updManual && checkDlg != null && checkDlg.isShowing() && updater.state != Updater.State.CHECKING) {
            checkDlg.dismiss();
            updManual = false;
            showCheckResult();
        }
        refreshUpdateDialog();
    }

    void pulse(final View v, final int times) {
        if (times <= 0 || v.getVisibility() != View.VISIBLE) return;
        v.animate().scaleX(1.12f).scaleY(1.12f).setStartDelay(260).setDuration(220).setInterpolator(Anim.OUT)
                .withEndAction(() -> v.animate().scaleX(1f).scaleY(1f).setStartDelay(0).setDuration(320).setInterpolator(Anim.SOFT)
                        .withEndAction(() -> pulse(v, times - 1)).start()).start();
    }

    void showCheckResult() {
        switch (updater.state) {
            case UP_TO_DATE: toast("You're on the latest version (v" + updater.installedName() + ")"); break;
            case FAILED:
                if (updater.release == null) {
                    new AlertDialog.Builder(this, dlg()).setTitle("Update check failed").setMessage(updater.error)
                            .setPositiveButton("OK", null).show();
                    break;
                }
                // fall through: a release is known, show it
            default: showUpdateDialog();
        }
    }

    // ---- the update dialog: notes, a progress bar while downloading, one button that does the next step

    AlertDialog checkDlg;
    ProgressBar updBar;
    TextView updStatus;

    void showUpdateDialog() {
        final Updater.Release r = updater.release;
        if (r == null || updater.state == Updater.State.UP_TO_DATE || updater.state == Updater.State.IDLE
                || updater.state == Updater.State.CHECKING) { showUpdates(); return; }
        if (updDlg != null && updDlg.isShowing()) updDlg.dismiss();
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(24), dp(4), dp(24), 0);
        updStatus = new TextView(this);
        updStatus.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        updStatus.setTextColor(look.text2);
        box.addView(updStatus);
        updBar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        updBar.setMax(100);
        updBar.setProgressTintList(android.content.res.ColorStateList.valueOf(UPD_YELLOW));
        LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(8));
        bl.topMargin = dp(10);
        box.addView(updBar, bl);
        if (!r.notes.isEmpty()) {
            TextView notes = new TextView(this);
            notes.setText(r.notes);
            notes.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
            notes.setTextColor(look.text);
            notes.setLineSpacing(0, 1.15f);
            android.widget.ScrollView sv = new android.widget.ScrollView(this);
            sv.addView(notes);
            LinearLayout.LayoutParams nl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    Math.min(dp(300), Math.round(getResources().getDisplayMetrics().heightPixels * 0.42f)));
            nl.topMargin = dp(12);
            box.addView(sv, nl);
        }
        updDlg = new AlertDialog.Builder(this, dlg())
                .setTitle("CarDash " + r.tag + (r.pre ? "  (beta)" : ""))
                .setView(box)
                .setPositiveButton("Download & install", null)   // wired below: the dialog stays open while it downloads
                .setNeutralButton("Later", null)
                .create();
        updDlg.setOnShowListener(d -> {
            updDlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> updatePrimary());
            refreshUpdateDialog();
        });
        final TextView mine = updStatus;
        updDlg.setOnDismissListener(d -> { if (updStatus == mine) { updBar = null; updStatus = null; } });
        updDlg.show();
    }

    /** The dialog's main button: download, then install, or retry. */
    void updatePrimary() {
        switch (updater.state) {
            case READY:
                installUpdate();
                break;
            case AVAILABLE:
            case FAILED:
                updInstallWhenReady = true;   // install as soon as the download is verified
                updater.download();
                break;
            default:
                break;
        }
    }

    void refreshUpdateDialog() {
        if (updDlg == null || !updDlg.isShowing() || updStatus == null) return;
        Updater.Release r = updater.release;
        android.widget.Button b = updDlg.getButton(AlertDialog.BUTTON_POSITIVE);
        String mine = "v" + updater.installedName();
        String status;
        String btn = null;
        boolean bar = false;
        switch (updater.state) {
            case DOWNLOADING: status = "Downloading " + (r != null ? r.tag : "") + "…  " + updater.progress + "%"; bar = true; break;
            case READY: status = mine + " installed  ·  " + (r != null ? r.tag : "update") + " downloaded and verified"; btn = "Install now"; break;
            case INSTALLING: status = "Installing…"; bar = true; break;
            case FAILED: status = updater.error; btn = "Try again"; break;
            case AVAILABLE: status = mine + " installed  ·  " + (r != null ? r.tag : "a new version") + " is available"; btn = "Download & install"; break;
            default: status = mine; break;
        }
        updStatus.setText(status);
        updBar.setVisibility(bar ? View.VISIBLE : View.GONE);
        updBar.setIndeterminate(updater.state == Updater.State.INSTALLING);
        if (bar) updBar.setProgress(updater.progress);
        if (b != null) {
            b.setVisibility(btn == null ? View.GONE : View.VISIBLE);
            if (btn != null) b.setText(btn);
        }
    }

    void installUpdate() {
        if (!rootUpdates() && !updater.canInstallWithoutRoot()) {
            new AlertDialog.Builder(this, dlg())
                    .setTitle("Allow CarDash to install updates")
                    .setMessage("Android asks for this once: switch on \"Allow from this source\" for CarDash, then come back "
                            + "and tap the yellow update icon again.")
                    .setPositiveButton("Open setting", (d, w) -> {
                        if (!tryStart(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + getPackageName()))))
                            startSafe(new Intent(Settings.ACTION_SECURITY_SETTINGS));
                    })
                    .setNegativeButton("Cancel", null)
                    .show();
            return;
        }
        Updater.Release r = updater.release;
        toast("Installing CarDash " + (r != null ? r.tag : "update") + "…");
        updater.install(rootUpdates());
    }

    void checkUpdatesNow() {
        updManual = true;
        checkDlg = new AlertDialog.Builder(this, dlg()).setTitle("Updates").setMessage("Checking GitHub for a newer version…")
                .setNegativeButton("Cancel", (d, w) -> updManual = false).show();
        updater.check(false, () -> {
            if (updManual && checkDlg != null && checkDlg.isShowing() && updater.state != Updater.State.CHECKING) {
                checkDlg.dismiss();
                updManual = false;
                showCheckResult();
            }
        });
    }

    void showUpdates() {
        final boolean auto = updater.autoCheck();
        final int act = updater.action();
        final boolean beta = updater.beta();
        String[] items = {
                "Check for updates now",
                "Check automatically (every 6 hours):  " + (auto ? "on" : "off"),
                "When there's an update:  " + UPD_ACTIONS[act],
                "Beta versions (pre-releases):  " + (beta ? "on" : "off"),
                "All releases on GitHub"};
        new AlertDialog.Builder(this, dlg())
                .setTitle("CarDash v" + updater.installedName() + "  ·  updates from GitHub")
                .setNegativeButton("Close", null)
                .setItems(items, (d, w) -> {
                    switch (w) {
                        case 0: checkUpdatesNow(); break;
                        case 1:
                            sp.edit().putBoolean("updCheck", !auto).apply();
                            toast("Automatic update check: " + (!auto ? "on" : "off"));
                            if (!auto) updater.check(updater.action() != Updater.ACT_NOTIFY, null);
                            break;
                        case 2:
                            new AlertDialog.Builder(this, dlg()).setTitle("When a new version is found")
                                    .setSingleChoiceItems(UPD_ACTIONS, act, (dd, ww) -> {
                                        sp.edit().putInt("updAction", ww).putBoolean("updCheck", true).apply();
                                        dd.dismiss();
                                        if (ww != Updater.ACT_NOTIFY) updater.check(true, null);
                                    }).show();
                            break;
                        case 3:
                            sp.edit().putBoolean("updBeta", !beta).apply();
                            toast("Beta versions: " + (!beta ? "on" : "off"));
                            updater.check(updater.action() != Updater.ACT_NOTIFY, null);
                            break;
                        default:
                            startSafe(new Intent(Intent.ACTION_VIEW, Uri.parse(Updater.PAGE)));
                    }
                })
                .show();
    }

    // ------------------------------------------------------------------ diagnostic logs (off by default)

    boolean diagPending;   // waiting for the owner to come back from the "All files access" screen
    static final int REQ_STORAGE = 44;

    void showDiag() {
        final boolean onNow = sp.getBoolean("diagOn", false);
        final java.io.File dir = Diag.currentDir(this);
        java.util.List<String> labels = new ArrayList<>();
        java.util.List<Runnable> acts = new ArrayList<>();
        labels.add("Logging:  " + (onNow ? "ON  (tap to stop)" : "off  (tap to start recording)"));
        acts.add(() -> setDiag(!onNow));
        if (onNow) {
            labels.add("Mark the problem now  (do this right when it happens)");
            acts.add(() -> {
                Diag.log("USER", "=================== PROBLEM MARKED HERE ===================");
                toast("Marked in the log");
            });
        }
        labels.add("Saved in:  " + dir.getAbsolutePath());
        acts.add(() -> toast(dir.getAbsolutePath()));
        if (!Diag.topLevelAllowed(this)) {
            labels.add("Save in Internal storage/cardash  (allow file access)");
            acts.add(() -> askStorage(onNow));
        }
        labels.add("Delete all logs");
        acts.add(() -> {
            java.io.File[] fs = dir.listFiles((d, n) -> n.endsWith(".txt"));
            int n = 0;
            if (fs != null) for (java.io.File f : fs) if ((Diag.on == null || !f.equals(Diag.on.file)) && f.delete()) n++;
            toast("Deleted " + n + " log file" + (n == 1 ? "" : "s"));
        });
        new AlertDialog.Builder(this, dlg())
                .setTitle("Diagnostic logs  ·  for reporting a problem")
                .setItems(labels.toArray(new String[0]), (d, w) -> acts.get(w).run())
                .setNegativeButton("Close", null)
                .show();
    }

    void setDiag(boolean on) {
        if (on && !Diag.topLevelAllowed(this) && !sp.getBoolean("diagAsked", false)) {
            sp.edit().putBoolean("diagAsked", true).apply();
            new AlertDialog.Builder(this, dlg())
                    .setTitle("Where to save the logs")
                    .setMessage("CarDash can save its logs in a \"cardash\" folder on internal storage. Android only lets an "
                            + "app create its own folder there with \"All files access\" (CarDash only ever writes its own log "
                            + "files). Without it the logs go to:\n\n" + Diag.pickDir(this).getAbsolutePath())
                    .setPositiveButton("Allow, use Internal storage/cardash", (d, w) -> askStorage(true))
                    .setNegativeButton("Use that folder", (d, w) -> setDiag(true))
                    .show();
            return;
        }
        sp.edit().putBoolean("diagOn", on).apply();
        if (on) {
            Diag.start(this, sp, rootUpdates());
            Diag.watchFrames(getWindow());
            Diag.log("diag", "logging switched on by the owner");
            toast("Recording logs to " + Diag.currentDir(this).getAbsolutePath());
        } else {
            Diag.stop();
            toast("Logging off");
        }
    }

    /** "All files access" (Android 11+) or the storage permission (older), then switch logging on. */
    void askStorage(boolean thenStart) {
        diagPending = thenStart;
        if (Build.VERSION.SDK_INT >= 30) {
            Intent i = new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:" + getPackageName()));
            if (!tryStart(i) && !tryStart(new Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))) {
                diagPending = false;
                toast("This unit hides that setting: logs go to " + Diag.pickDir(this).getAbsolutePath());
                if (thenStart && Diag.on == null) setDiag(true);
                return;
            }
            // logging restarts when we come back (onResume), in the new folder if access was granted
            if (Diag.on != null) Diag.stop();
        } else {
            requestPermissions(new String[]{Manifest.permission.WRITE_EXTERNAL_STORAGE}, REQ_STORAGE);
        }
    }


    // ------------------------------------------------------------------ about

    void showAbout() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(24), dp(20), dp(24), dp(4));

        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        ImageView icon = new ImageView(this);
        icon.setImageDrawable(getApplicationInfo().loadIcon(pm));
        head.addView(icon, new LinearLayout.LayoutParams(dp(56), dp(56)));
        LinearLayout names = new LinearLayout(this);
        names.setOrientation(LinearLayout.VERTICAL);
        names.setPadding(dp(16), 0, 0, 0);
        TextView name = new TextView(this);
        name.setText("CarDash");
        name.setTextSize(TypedValue.COMPLEX_UNIT_SP, 24);
        name.setTypeface(android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL));
        name.setTextColor(look.text);
        names.addView(name);
        TextView ver = new TextView(this);
        ver.setText("Version " + updater.installedName());
        ver.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        ver.setTextColor(look.text2);
        names.addView(ver);
        head.addView(names);
        box.addView(head);

        TextView blurb = new TextView(this);
        blurb.setText("A lightweight home screen for Android car head units: fast, smooth and light on memory.");
        blurb.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        blurb.setTextColor(look.text2);
        blurb.setPadding(0, dp(16), 0, dp(8));
        box.addView(blurb);

        box.addView(aboutRow("Dev", DEV_NAME + " (" + DEV_HANDLE + ")", DEV_URL));
        box.addView(aboutRow("Source code", "github.com/" + Updater.REPO, REPO_URL));
        final boolean auto = updater.autoCheck();
        box.addView(aboutRow("Check for updates", auto ? "On  ·  every 6 hours (tap to turn off)" : "Off  (tap to turn on)", null,
                v -> {
                    boolean now = !updater.autoCheck();
                    sp.edit().putBoolean("updCheck", now).apply();
                    ((TextView) ((ViewGroup) v).getChildAt(1)).setText(now ? "On  ·  every 6 hours (tap to turn off)" : "Off  (tap to turn on)");
                    if (now) updater.check(updater.action() != Updater.ACT_NOTIFY, null);
                }));

        android.widget.ScrollView sv = new android.widget.ScrollView(this);
        sv.addView(box);
        new AlertDialog.Builder(this, dlg())
                .setView(sv)
                .setPositiveButton("Check for updates", (d, w) -> checkUpdatesNow())
                .setNeutralButton("What's new", (d, w) -> startSafe(new Intent(Intent.ACTION_VIEW,
                        Uri.parse(REPO_URL + "/releases/tag/v" + updater.installedName()))))
                .setNegativeButton("Close", null)
                .show();
    }

    View aboutRow(String label, String value, String url) {
        return aboutRow(label, value, url, url == null ? null
                : v -> startSafe(new Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)));
    }

    View aboutRow(String label, String value, String url, View.OnClickListener click) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(dp(12), dp(10), dp(12), dp(10));
        TextView l = new TextView(this);
        l.setText(label.toUpperCase(Locale.ROOT));
        l.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        l.setLetterSpacing(0.12f);
        l.setTextColor(look.text3);
        row.addView(l);
        TextView v = new TextView(this);
        v.setText(value);
        v.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        v.setTextColor(url != null ? look.accent : look.text);
        v.setPadding(0, dp(2), 0, 0);
        row.addView(v);
        if (click != null) {
            row.setBackground(look.rippleRect(dp(10)));
            row.setOnClickListener(click);
        }
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.leftMargin = lp.rightMargin = -dp(12);
        row.setLayoutParams(lp);
        return row;
    }

    void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_SHORT).show(); }

    int dp(float v) { return Math.round(v * getResources().getDisplayMetrics().density); }

    /** setText only when it actually changed: avoids needless relayouts every tick. */
    static void setT(TextView tv, CharSequence s) {
        if (!TextUtils.equals(tv.getText(), s)) tv.setText(s);
    }
}
