# Changelog

All notable changes to CarDash. Versions follow `MAJOR.MINOR[.PATCH]`; pre-releases are tagged
`vX.Y-betaN`. Each `## vX.Y` section below becomes the notes of the matching GitHub release.

## v4.21 — 2026-12-31

### Added
- **Your car in 3D** (*Settings → Driving*): turn it with a finger, come closer with two, and tap a door, the boot or the
  bonnet to open it. It wears your paint colour, has seats inside and lights that switch on. If the car shares its doors
  through a CAN box, they open and shut here too. Say "show my car in 3D", or let a tap on the car open it (*Your
  dashboard → A tap on the car*). It draws only while something moves, and works while parked.

## v4.20 — 2026-12-31

### Added
- **Front and rear cameras side by side**: tap *BOTH* in the camera view. The dash cam is on the left and the head unit's
  own reversing camera on the right, one above the other on upright screens. CarDash remembers the choice. Needs a rear
  camera that the head unit shares with apps.
- **Frosted glass** (*Settings → Performance*, Android 12 and newer): the cards turn to glass, and the lights and houses
  of the road pass softly behind them; with a wallpaper, its colours do. It replaces *Live glass blur*, which only
  covered the menus. Off until you turn it on, or pick *Use what suits this unit* on a strong unit.

## v4.19 — 2026-12-31

### Added
- **Trip replay**: open a trip and tap *Replay it on the map*. A car drives the route again in under a minute, with your
  speed, the time, and every hard stop, hard start and quick corner marked. Drag along the speed line to jump to any
  moment. Needs *Trips → Keep my routes*, which is off by default. Trips kept by older versions replay without speeds.
- **The next turn, large on the road**: while a maps app guides you, its arrow, the distance and the street stand under
  your speed like a road sign, which turns green from 200 m. Tap it to go to the maps app. Needs *Settings → Island →
  Calls, messages and turns*; *Next turn on the road* below it switches the sign off.

## v4.18 — 2026-12-31

### Added
- **OBD-II plug on a USB cable**: plug it into the head unit and choose *Settings → Driving → Car data → Find it for me*. It
  doesn't use Bluetooth, so it can't get in the way of your phone. Works with CH340, CH9102, FTDI, CP210x and PL2303
  cables; CarDash finds the right speed by itself. Tick "always" when Android asks, and it won't ask again.
- **Sport look** (*Settings → Driving*): engine speed on a ring of lights that turns red, throttle, engine load, engine
  temperature with a warning while it is cold, and a stopwatch from 0 to 100 km/h (or 60 mph) that starts and stops by
  itself and keeps your best time. While it is open the plug is asked many times a second instead of every ten seconds.
  Say "sport mode", or let a tap on the car open it (*Your dashboard → A tap on the car*).

## v4.17 — 2026-12-31

### Added
- **A fluid island**: it stretches, swings and settles like liquid, and fits its width to the words. Music bars dance
  while a song plays, the title rolls over when the track changes, and the music moves aside into a small drop, with
  the song's progress around it, when something else needs the island.
- **Swipe the island**: sideways for the next or previous song, down to open, up to fold, hold for the player. Opened,
  drag the line to move through the song.
- **Movement** (*Settings → Island*): automatic, everything, calm or still. Light units get calm movement, stronger ones get
  everything. *Follow the real sound* makes the bars move with what is playing (off by default).
- **Arrange the home screen** (*Settings → Look → Your dashboard*): cards and apps on the left or right, narrow to wide
  cards, date and GPS line on or off.
- **App rail page**: put the apps in order, add and remove them. **All apps** can be sorted A to Z, by most used or by
  last used, and apps can be hidden.

### Changed
- **Tapping the car no longer opens the camera.** A small camera button stands at the bottom beside the GPS line. You
  choose where it is, and what a tap on the car does.
- **Smoother and lighter**: clouds, stars and music bars move in the road's own frames instead of adding up to ten extra
  ones a second; big pictures are drawn without needless blending; the car card redraws only when a value changes.
- The README shows the new look.

## v4.16 — 2026-12-31

### Changed
- **Crisp on every screen**: CarDash now sizes itself by the screen's real dots, not by the density the unit claims. At
  1280×720 every part falls on whole dots; at 2K and 4K everything grows together, where the island, the volume number
  and some icons used to stay small.
- **The car** is redrawn with clean edges and at a higher resolution. The rear badge stands out more.
- **Clouds** have a clean outline instead of a blur.
- App icons, badge pictures and your own wallpaper keep more detail on 2K and 4K screens.

## v4.15 — 2026-12-31

### Fixed
- **Car data stuck on "Waiting for your car / Off"** (since v4.13). Android can keep two CarDash dashboards: one opened
  by its icon and one that is the home screen. The hidden one held on to the OBD-II plug, so the one on screen never got
  it. A new dashboard now closes the earlier one and takes the plug over. This also ends a cause of dropped connections.
- After an update, and at *First when the car starts*, CarDash comes back as the home screen instead of as a second one.

## v4.14 — 2026-12-31

### Added
- **First when the car starts** (*Settings → Apps and screen*): some units bring their own home screen to the front
  some seconds after the ignition comes on. CarDash now notices and comes straight back. Only another home screen is
  replaced; maps, Android Auto and a reversing camera stay where they are. On once CarDash is the home screen.
- **Diagnostic log**: notes when a phone or the OBD-II plug connects and drops on Bluetooth, and which kinds of USB
  devices are plugged in. This shows whether a unit can keep both connected. No names or addresses are written.

### Changed
- The log no longer contains the dash cam password, your last position, where you parked, or the plug's address.

## v4.13 — 2026-12-31

### Fixed
- **OBD-II plug**: coming back to CarDash several times quickly could start two or three connections at once, and
  they threw each other off the plug. There is now only ever one, and one that was given up on really ends.
- Choosing the same plug again, or another make of car, no longer hangs up a plug that is working.
- **Back to Android Auto**: opening the other phone app by mistake for a few seconds no longer changes which one it
  goes back to.
- **Diagnostic log**: it could stop counting drawn frames after the dashboard was restarted, and showed 0.

## v4.12 — 2026-12-31

### Fixed
- **Back to Android Auto** could open the CarPlay app on units with a separate app for each. It now prefers the
  app that was really open. If CarDash can't tell, the first tap asks which one your phone is on and remembers.
- **OBD-II plug**: it was disconnected each time another app came in front, and again whenever the car didn't
  answer. It now stays connected, and only reads less often while another app shows. A dropped connection is
  tried again at once. Readings show first; the make of car, doors and fault codes follow.
- **Finding the plug** no longer waits for every serial line to be tried first.
- **Sharper app icons**: they were made from small pictures and stretched. They now come from the largest ones.
- **Sharper line icons and text**: icon lines fall on whole dots of the screen, and small text is a little bolder.

## v4.11 — 2026-12-31

### Added
- **Backup and restore** (*Settings → System*): everything you set up in one file, on the unit's storage or a
  USB stick: settings, dashboards, routines, wheel buttons, badge, wallpaper, trips, fuel and services. Each
  backup is read back to check it, and a restore can be undone. The dash cam password, saved routes and where
  you parked are left out. Android's own permissions have to be given again on another unit.
- **Colour themes** (*Settings → Look → Colours and wallpaper*): deep blue, graphite, ocean, forest, violet and
  wine, each by day and by night, and all equally readable.
- **Eight more car paints**, and a mixer for your own.
- **Wallpapers**: dunes, aurora, contours, a city, or a picture of yours, dimmed just enough to read the speed.
  They show after a minute parked and the road returns when you move, or stay all the time if you like.

### Changed
- "Theme" in *Settings → Look* is now called "Light or dark".

## v4.10 — 2026-12-31

### Added
- **Your driving** (*Settings → Driving → Trips → Your driving*): eight weeks of distance, fuel cost and
  smoothness as bars. Tap a week to read it.
- **Smoothness score**, 0 to 100, for each trip, week and the last 30 days, from hard stops, hard starts and
  quick corners. It is an estimate from GPS and stays on your unit.
- **Routes** (off until you turn on *Keep my routes*): each trip drawn on a map, over your streets when speed
  limits are on and the trip is a short one. The last 100 are kept, and you can delete them.

## v4.9 — 2026-12-31

### Added
- **Parking** (*Settings → Driving → Parking*, off until you turn it on): CarDash remembers where you left
  the car and since when, also while Android Auto is in front. With speed limits on, a small street map
  shows the spot without internet. A code brings the place to your phone. Or ask "where did I park?"
- **Parking timer**: set how long you may stay. A second code puts it in your phone's calendar, since the
  unit sleeps with the ignition off. It warns you ten minutes before if the unit is on, and shows the time
  left on the screensaver. Driving off ends it.
- **Distance lines on the reversing camera** at 0.5, 1, 2 and 3 m, when CarDash shows that camera. Line them
  up once in *Settings → Cameras*; until then they show no metres. They are a help, not a sensor.

### Fixed
- "Find a car park" by voice now looks for one.

## v4.8 — 2026-12-31

### Added
- **Heat guard**: when the unit gets very hot (92 °C, twice in a row), CarDash draws less: fewer frames and
  no raindrops. At 100 °C the road stands still. All of it comes back by itself once the unit has cooled
  down. The speed, warnings and camera are never touched. Units that share no temperature work as before.

### Fixed
- Downloading speed limits or the weather over a slow connection no longer holds up "Back to Android Auto"
  and the app icons.
- Speed limits are read straight from storage instead of being kept in memory, up to 4 MB less.
- Trips, fill-ups and services are saved without holding up the screen, and are safely on the storage
  before the old file goes, in case the power cuts out at that moment.
- Closing CarDash while it was still working in the background could crash it.
- Switching the moving road off while driving slowly no longer flashes the brake lights.
- Coming back after a whole night no longer searches the whole night's app history.

## v4.7 — 2026-12-31

### Changed
- **A new screensaver**, in three styles (*Settings → Screensaver → Style*). *Parked*: your car in soft
  light beside a large clock. *Big clock*: the time fills the screen. *Ring clock*: the one you know.
- The new styles show what's worth knowing while you wait: an open door or a low tyre, the weather, fuel,
  and how long you've been parked. The song has its cover and keys, and the light takes its colour.
- The cat still comes to sleep on the car.
- The new styles redraw once a minute instead of once a second.

## v4.6 — 2026-12-31

### Added
- **Back to Android Auto or CarPlay**: while it runs behind the dashboard, the island says so, and one
  tap goes back to it. Music stays beside it as a round bubble. It goes away when the phone disconnects.
- CarDash finds the app that carries it on your unit, also when there is one app for Android Auto and
  another for CarPlay. For apps that start by themselves, allow Usage access there. If it picks the wrong one, or you want it called
  something else, see *Settings → Island*.
- Also by voice, "back to Android Auto", and as a steering wheel button.

### Fixed
- The memory cleaner now also leaves Headunit Reloaded and similar phone link apps alone.

## v4.5 — 2026-12-31

### Added
- **Steering wheel buttons** (*Settings → Driving → Steering wheel buttons*): press a button, choose what
  it does. Music, volume, voice control, calls, reading a message, the next dashboard, the dash cam or
  any app. With *CarDash buttons* on in Accessibility they also work while maps or another app is in front.
- **Tyre pressure** (off until you turn it on in *Settings → Driving → Tyre pressure*): pressure and
  temperature of each wheel from add-on sensors, on a dashboard card and its own page. The island warns
  when a tyre is low, flat, hot or losing air. Shown in psi, bar or kPa.
- Works with the common USB receivers for Android car units and two kinds of Bluetooth valve cap, found
  by themselves. A CAN box file can pass on the car's own readings (`tyre_fl`, `tyre_fr`, `tyre_rl`, `tyre_rr`).
- Ask for it: "check my tyre pressure".

Some units keep the wheel buttons to themselves and don't pass them on to apps. Readings are kept only
while CarDash is on screen, so check with a gauge now and then.

## v4.4 — 2026-12-31

### Added
- **Speed limits** (off until you turn it on in *Settings → Driving → Speed limits*): a sign beside your
  speed with the road's limit. Your speed turns red when you go over, with a beep if you like.
- Each area of about 200 km is downloaded once and then works without internet. Covered so far:
  Australia. `tools/limits.py` adds other countries.
- Ask for it: "what's the speed limit?"

The road signs always count: the limits come from an open map, many side streets have none, and school
zones and roadworks are not in it. © OpenStreetMap contributors, Overture Maps Foundation (ODbL).

## v4.3 — 2026-12-31

### Added
- **Weather** (off until you turn it on in *Settings → Driving → Weather*): a dashboard card with the
  temperature now, today's high and the chance of rain, a heads-up such as "Light rain around 3 PM", and
  a warning when roads may be icy. The page has the next hours.
- **Weather on the road**: rain, snow, fog and a grey sky behind your car when that is what it is like
  outside. On a light unit it starts off, and falls only while you drive.
- Ask for it: "will it rain today?"

The forecast comes from [Open-Meteo.com](https://open-meteo.com/) (CC BY 4.0). It needs internet, such as your
phone's hotspot. CarDash sends your place rounded to about 10 km, and only while weather is on.

## v4.2 — 2026-12-31

### Added
- **Your own dashboard** (*Settings → Look → Your dashboard*, or hold a card or the speed): choose up to
  three cards from music, car, trip and clock, drag them into order, or have no cards and just the road.
- **Speedometer styles**: just the number, a ring round it, or a bar under it. The ring and bar mark
  your speed alert.
- **Saved dashboards**: up to five, such as one for work and one for day trips. Routines can switch
  between them, and so can your voice ("use the work layout").

## v4.1 — 2026-12-31

This release also brings everything listed under v4.0 below: the new look, the island, car data for any
car and the Performance page. v4.0 itself was only out as a beta.

### Added
- **Trips** (off until you turn it on in *Settings → Driving → Trips*): distance, time, average and top
  speed of every drive, with totals for today, 7 and 30 days. It keeps counting while maps or music is
  in front. The route is not kept, and nothing leaves the unit.
- **Where the car stands**: a code to scan with your phone, so you can find your way back to the car.
- **Car care**: fill-ups give you fuel use and cost per trip; service reminders go by distance, by
  months, or both. When something is due, the car card says so.
- The car card shows your trip when no car data is connected.
- **Car health** (needs an OBD-II plug): the engine light and the car's own fault codes in plain words,
  with how soon each needs attention. CarDash reads them and never clears them.
- **Routines**: when you start the car, drive off, park, pass a speed, or it gets dark or light, CarDash
  can open an app, play or pause music, set the volume, start the screensaver, show the dashboard or
  say something. Each can be limited to times and days.
- **Heat and battery warnings** on the island: engine too hot, battery not charging, battery low.
- **Voice control** (off until you turn it on in *Settings → Driving → Voice control*): tap the
  microphone on the app rail and say one sentence in English, for music, volume, directions, opening an
  app, calling a number, or asking about the time, speed, fuel, doors, faults or your trip. It uses the
  unit's own speech service, so it needs one installed. Nothing listens before you tap.

## v4.0 — 2026-12-31 (beta only)

A new dashboard. Your settings, plate, badge and apps carry over.

### Added
- **A new look.** The road fills the left side of the screen with no frame around it, with the music
  and car cards beside it and a slim rail for your apps on the right. New night and day colours, new
  numerals, bigger controls.
- **The island**, at the top of the screen. It holds the clock and changes with what matters right
  now: the song playing, the volume while you turn it, an open door. Tap it to open it for the music
  buttons or details.
- **Calls, messages and turns on the island** (off until you turn it on in *Settings → Island*).
  Answer or decline a call, have a message read aloud, see the next turn. CarDash shows these and
  forgets them: nothing is stored, logged or sent.
- **Car data**: doors, boot, fuel, battery, outside temperature and more, as far as your car shares
  them. *Settings → Car data → Find it for me* looks for a CAN box wired to the head unit, then for a
  paired OBD-II Bluetooth plug, and works out the box type and the make of the car by itself.
  - Unknown box? *Teach it a door*: open a door when asked and CarDash finds its signal.
  - CarDash only listens to a CAN box. It asks an OBD-II plug for standard readings only.
- **Performance page.** CarDash checks the chip and memory and picks settings the unit can hold.
  Turning on something heavy for your unit warns you first and tells you what it costs.

### Changed
- **Settings are full pages** in eight sections instead of one long list.
- The app rail replaces the bottom dock. Hold an app on it to change it.
- The scenery follows the light or dark theme; the car's lamps still follow the time of day.
- The view from behind the car is now the default. If you had picked a view, it stays.

### Good to know
- Door signals come from public tables and have not been tried on every car. If the wrong side shows,
  turn on *Swap left and right*.

## v3.6 — 2026-12-31

Tuned from a week of v3.5 diagnostic logs from the same MT6580 head unit.

### Fixed
- **Runs cooler while driving.** *Smooth motion: Auto* moved this unit up to 60 fps after one good
  3-second stretch, and CPU went from about 35 % to 70 % and the chip from about 80 to 90 °C. Auto
  now keeps 32-bit units at a steady 30. 60 fps can still be picked by hand.
- **Music no longer starts by itself in the middle of a drive.** The unit's clock can start wrong and
  correct itself later, which looked like a new boot. CarDash now uses Android's boot counter; the
  "Welcome" greeting had the same problem. It also won't press play if something is already playing.
- **The screensaver no longer comes on at a red light.** The car has to have stood still for the
  whole idle time, not just gone untouched.
- **Smoother start-up.** The text sizes are set from last time before the first picture, so the car
  scene is built once instead of twice.

### Changed
- Diagnostic logs: the Android log capture starts again if the unit ends it, and each log now says
  whether CarDash was closed and started again without a reboot, and how the previous log ended.

## v3.5 — 2026-11-04

### Added
- **The stop lamps glow softly while you slow down**, brighter the quicker you slow, up to just
  over half strength, and ease back off once you stop slowing (from about 1.6 km/h per second; at
  night on top of the running lamps). The deceleration is smoothed over about a second, so GPS
  jitter at a steady speed doesn't light them, and the glow eases instead of stepping with each GPS
  reading. A faint red reflection shows on the road at night.

### Changed
- **Brake lights are more sensitive**: full brake lights from about 4.7 km/h per second of slowing
  (was 6.5), with the same pop and flare. Once on, they stay on while the car keeps slowing at least
  about 3 km/h per second, so braking right at the threshold (or GPS jitter) can't make them blink
  off and pop again. Tuned on simulated 1 Hz GPS traces: steady cruising, coasting, gentle slowing,
  braking.
- Diagnostic logs note each brake press with its deceleration and speed, for tuning on real drives.

## v3.4.1 — 2026-10-29

### Fixed
- **No more white outline round the tyres in the chase-cam view at night.** The rear car was cut
  out of a drawing on a white background, and the soft pixels along its edges still carried some
  of that white: invisible on the light day road, a thin light line round the tyres and under the
  bumper on the dark night road (on the dark car round its whole outline). Those edge pixels now
  take the colour of the tyre or paint just inside them; the outline's shape and smooth edges are
  unchanged. The art script does the same for any future rebuild (`tools/rearart/defringe.py`).

## v3.4 — 2026-10-29

Tuned from diagnostic logs of a real 2 GB head unit (MT6580, Android 8.1, Mali-400 GPU).

### Fixed
- **The screensaver no longer runs flat out while the cat sleeps.** Every redraw scheduled another
  one and the once-a-second clock tick kept starting new chains, so after a few seconds it was
  redrawing about 58 times a second (80 % CPU, 70 °C after 7 minutes, in the log). Now there is
  only ever one redraw pending: once a second for the clock, 8-10 a second while the cat breathes.
- **Driving is much lighter on Android 8.1 and older.** That renderer rasterises every drawn path
  on the CPU and uploads it as a texture, and the road's buildings, windows and lane dashes are
  ~100 such paths a frame (140 % CPU while driving in the log). They're now drawn as rectangles
  under a perspective matrix: same picture, no rasterising.
- Update check after waking up: a dropped connection (`SSLException` in the log) is retried a few
  seconds later, a check that still fails retries quietly after 1, 5 and 20 minutes instead of six
  hours, and it waits until the unit is online. The error now says what went wrong.

### Added
- **Settings → Smooth motion: Auto / 60 fps / 30 fps.** On a unit that can't finish a frame within
  one refresh, "60 fps" means uneven motion and a hot CPU; a steady 30 looks smoother and costs
  half. Auto starts from a guess (32-bit-only units are the slow ones), measures real frame times
  while the road moves, tries 60 if frames are quick and settles on 30 if 60 can't be held. It
  paces the road, the screensaver's car and cat, the cloud drift and the stars.

### Changed
- The sleeping cat is painted once into a small picture that breathes by scaling, and the z's are
  one small picture too, instead of re-rasterising a dozen shapes and text sizes every frame. The
  screensaver's media icons are built once.
- The screensaver's car rolls in after the fade from the dashboard, so the fade is one still
  picture and nothing draws underneath once it's done.
- Waking up: the dashboard is drawn first, then location, media sessions and memory figures (slow
  system calls while the whole unit wakes); the day / night theme switches instantly on wake instead
  of cross-fading a stale picture.
- The sky's cloud strip is laid out directly: it no longer forces a second layout pass of the
  whole screen at start-up. Slow units step the clouds by half a pixel (10 moves a second) and
  twinkle the stars at 8 fps.
- Start-up cards get their animation layer up front (it was being built, thrown away and built
  again); the small Back / Recents keys fade without one.
- Diagnostic logs: wake-up timing, the frame rate Smooth motion picked and why, and car view
  resizes with the row heights around it.

## v3.3 — 2026-10-29

### Fixed
- **The screensaver now goes away when you drive off.** Before, only a touch closed it. Now the
  dashboard comes back as soon as GPS reads two fixes in a row above about 8 km/h (so standstill
  jitter can't do it), and the sleeping cat bolts off the roof first. It also closes when a head unit
  that kept CarDash on screen through its sleep wakes up on ignition.

### Added
- *Settings → Screensaver started by hand closes when you drive off: yes / no* (default yes). The
  screensaver you start yourself (moon key, *Start now*) can stay up while you drive if you prefer;
  the automatic one always closes.

### Changed
- **Smoother on slow units:**
  - The road scene stays paused behind *any* cover (screensaver, All apps, dash cam) and resumes in one
    place when it's uncovered, so it never runs unseen.
  - The cloud drift wakes the UI thread about 30 times a second instead of on every screen refresh.
  - Coming back from the screensaver, opening All apps and the start-up rise each wait a frame or
    two for the heavy first frame (layout, textures) to finish, so the animation itself doesn't stutter.
  - Returning to the home screen no longer re-reads the app list when nothing was installed or removed.
- Diagnostic logs: if root isn't available after all, the log capture falls back to CarDash's own
  log instead of capturing nothing. Frame tracking is detached when the home screen closes.

## v3.2.1 — 2026-10-28

(First published as v3.2, which by mistake contained the v3.1 build; v3.2.1 is the real one.)

### Added
- **Diagnostic logs** (*Settings → Diagnostic logs*, off by default) into a `cardash` folder on
  internal storage: device / display / settings snapshot, a timestamped event log (lifecycle,
  screensaver, theme, GPS, media, updates, RAM optimiser, dash cam, errors and crashes with stack
  traces), a performance line every 30 s (frames, slow / janky frames, frame-time percentiles, CPU,
  memory, threads, temperature) and Android's own log for CarDash (whole system log with root).
  *Mark the problem now* drops a marker at the exact moment. Rotating files, newest 12 kept.

### Changed
- **Crisper picture.** The car pictures (chase cam, top-down, screensaver) are drawn at whole-pixel
  positions, so the GPU no longer resamples them into a soft image; their lit-lamp layers line up to
  the pixel. The rear car art is decoded at full resolution, scaled down in clean halving steps and
  gently sharpened. Album art is prepared at exactly the size it's shown, and dock icons are drawn
  1:1 instead of being shrunk by a couple of pixels.

## v3.1 — 2026-10-27

### Changed
- **Colours that hold up on head-unit screens.** Dark theme: true black background, cards lifted
  clearly off it, visible outlines, brighter text and a brighter blue. Light theme: a grey
  background with off-white cards instead of pure white (which blooms and washes out), darker text,
  stronger outlines, a deeper blue. The screensaver's dim ticks and date are a touch brighter too.
- **Back and Recent apps moved to All apps.** They're no longer on the dashboard. Open All apps and
  the dock stays on screen underneath it, with Back and Recent apps on its left and the grid key
  turned into a close key. Launching from the dock or starting the screensaver closes All apps.
- Menus that are just lists (Settings, Updates, Greeting, Music card, Rear badge, Dash cam, RAM
  optimiser) have a **Close** button, for head units without a system Back key.

## v3.0 — 2026-10-27

### Added
- **Back and Recent apps on the dock** (left), **Screensaver now** and **Shortcuts** (right).
  Back closes the drawer or returns to the app you were last in; Recent apps opens Android's recent
  apps, or CarDash's own list of apps you opened. Shortcuts: Notifications, Quick settings, Recent
  apps, Screenshot, Screensaver, Volume, Wi-Fi, Bluetooth, Screen off, Power menu, Android settings,
  CarDash settings.
- **CarDash buttons**, an accessibility service you switch on once so those keys can press
  Android's own Back / Recents / Notifications / Quick settings / Screenshot / Lock / Power menu. It
  reads nothing; with root (Deep mode) CarDash turns it on for you.
- **Media controls on the screensaver** (previous / play-pause / next inside the ring). Using them
  keeps the screensaver up; a touch anywhere else wakes the dashboard as before.
- *Settings → Screensaver → Start now*.

### Changed
- **The whole screen is used**: CarDash draws edge to edge and leaves room only for bars that are
  really showing. A hidden status bar no longer leaves an empty strip at the top.
- **Smoother clouds, less work**: the chase-cam sky is now its own layer under the road. Clouds glide
  at 30 updates a second by moving that layer alone (no road, building or car redraw); before they
  stepped at 8-12 fps and redrew the whole scene each time. Stars twinkle in the sky layer only.
- The road scene no longer redraws on every GPS fix while parked (that was 2 redraws a second).
- The screensaver keeps showing the right track when a music app's widget is in the music card.

## v2.9.1 — 2026-10-27

### Fixed
- **Sleepy cat drawn properly from above**: its face was drawn as if it were looking up at the
  camera (eyes on top of its head). Now the ears sit at the front-sides, tabby marks run back over
  the top of the head, the muzzle and nose stick out in front with the eyes just visible on the
  front edge, and when it sleeps it tucks its nose towards its tail.

## v2.9 — 2026-10-27

### Changed
- Wording: CarDash is described simply as a **lightweight** home screen everywhere (app, About,
  README, changelog, tools); references to other car brands' styles are gone. The car styles are
  just *Hatchback* and *Sedan*.
- **Play / pause morphs**: the play triangle turns into the pause bars (and back) instead of
  swapping icons. Animated on the render thread.
- **Background work never competes with animations**: app icons, album art, badge import and car
  rendering run at Android's background priority.
- **Chase-cam sky while idle**: after a minute with nothing else moving, the drifting clouds and
  twinkling stars tick at 8 fps instead of 12 (looks the same, a third less work while parked).
- **Screensaver clock**: reuses one calendar instead of creating one per frame (matters while the
  cat is moving), and still follows time-zone changes.

## v2.8 — 2026-10-27

### Added
- **Sleepy cat on the screensaver.** A moment after the parked car locks, a ginger tabby walks in,
  wiggles, jumps onto the roof, turns round and curls up asleep (breathing, drifting z's). Tap the
  screen: it startles, leaps off and runs away across the clock, then the dashboard returns.
  *Settings → Sleepy cat on the parked car* turns it off. Smooth only while it moves, 10 fps asleep.
- **Rear badge** (*Settings → Rear badge*), on the boot lid in the chase-cam view: chrome lettering
  you type (e.g. your model name), or your own image from the head unit, with its plain background
  cut away automatically and a chrome or original-colour finish. Painted into the car picture once:
  no per-frame cost. CarDash ships no badges or brand logos of its own.

## v2.7 — 2026-10-27

### Added
- **About CarDash** (*Settings → About CarDash*): version, developer **Mahabub Subhany (ox1d3x3)**,
  source code on GitHub (both open in the browser), the automatic update check switch, *What's new*
  and *Check for updates*.
- **Yellow update icon.** Update checks are on by default; when a new release is found a yellow
  *UPDATE vX.Y* icon pops up on the drive panel with a short pulse and a one-time message. Tap it:
  the release notes and one **Download & install** button, with a progress bar, then the install.

### Changed
- *Settings → Updates* is now *Check automatically* (on / off) plus *When there's an update*:
  show the yellow icon (new default), download in the background then ask, or install
  automatically when parked. Earlier choices carry over.
- **Smoother track changes**: album art is scaled and colour-picked on a background thread and only
  re-applied when the picture really changed (players re-send the same art several times per
  track); the art's grow-in animation renders through a hardware layer.
- **Day / night theme switch cross-fades** instead of snapping at 6 pm and 5 am.
- Greeting text fades without allocating offscreen layers.

## v2.6 — 2026-10-27

### Added
- **Music card: a music app's own widget** (*Settings → Music card*). Instead of the built-in
  player, the card can host Spotify's, YouTube Music's, AIMP's or any other app's home-screen
  widget, sized to the card and clipped to its rounded corners. Music apps are listed first.
  Android asks once to allow CarDash to show widgets. Long-press the widget for *Open app*,
  *Change widget* or *Back to the CarDash player*.
  - Light by design: the widget only receives updates while the home screen is visible, and the
    built-in player stops all of its own drawing and its progress timer while a widget is shown.
  - The built-in player stays the default and the lightest option.

## v2.5 — 2026-10-27

### Added
- **Greeting.** The first time after install or after the head unit boots, the speed slot says
  *Welcome, (your name)*, then turns into *Good morning / Good afternoon / Good evening*. After
  the unit has slept or been off for 10+ minutes, you get the time-of-day greeting again. It fades
  away the moment the car moves and the speed takes its place. *Settings → Greeting* sets your name
  or turns it off; tap the greeting to dismiss it, long-press to change the name.
- **Music player choice lists music apps first**: Spotify, YouTube Music, AIMP, Poweramp and
  any other app that can be a car-audio source, then everything else.

### Changed
- Pressing play with nothing playing opens your chosen default player when it isn't the app
  Android would resume (for example, Spotify chosen but AIMP played last).
- CI test builds are versioned below the release they lead up to (`2.5-dev+<commit>`), so the
  updater always moves them on to the real release.
- The updater's background thread is released when the home screen is destroyed.

## v2.4 — 2026-10-27

### Added
- **Automatic updates from GitHub Releases.** CarDash checks this repository every 6 hours,
  downloads a newer release in the background and installs it when the car is parked
  (or asks first, or stays off — your choice).
  - An **update chip** next to the RAM figure shows when an update is available, its download
    progress, and when it's ready. Tap it for the release notes and *Install now*.
  - **Settings → Updates**: check now, automatic mode (*Install when parked* / *Download, then ask*
    / *Off*), opt in to beta pre-releases, open all releases.
  - Every download is checked before installing: same app, newer version, **signed with the same
    key** as the installed copy. Anything else is discarded.
  - With **Deep mode (root)** on, updates install silently. Without root, Android asks once to
    allow CarDash to install apps; from then on Android 12+ installs updates without asking.
  - After an update CarDash reopens itself and shows *Updated to CarDash vX.Y*.
- Release pipeline: pushing a `v*` tag (or publishing a release on GitHub) builds, signs and
  attaches `CarDash-vX.Y.apk` plus its SHA-256 automatically. Every push is also built by CI.

### Changed
- Version codes are now derived from the version: `(major·10000 + minor·100 + patch)·100 + stage`
  (stage 99 for final releases, N for `-betaN`), so every release installs over the one before.
- Removed unused drawables from the old car renderer (smaller source tree, same APK).

## v2.3

### Added
- **Living sky in the chase-cam view**: blue sky, sun and drifting clouds by day; crescent moon,
  twinkling stars, the odd shooting star and lit city windows at night.
- At 6 pm the sun sets with a warm dusk glow while the moon rises (and the reverse at 5 am).

### Changed
- Bigger previous / next buttons (92 dp, play 96 dp; 78 / 82 dp in the Dash cam layout).
- Sky layers are painted once into small bitmaps; while parked the scene ticks at 12 fps instead
  of 60 and stops completely when anything covers it.

## v2.2

### Changed
- New chase-cam car: the owner's own straight-on EV design turned into a glossy render
  (perfectly symmetric, clear-coat reflections on their own layer, rebuilt lamps, badge removed).
- White and black base cars; light paint colours tint the white car, dark ones the black car.

## v2.0 – v2.1

### Added
- **Car view: behind the car** (chase cam): the road runs to the horizon, lane dashes and roadside
  blocks stream past with GPS speed.
- **Your own number plate** (*Settings → Number plate*, up to 10 characters), drawn in perspective.

### Changed
- Brake lights now pop on only for a **sudden** speed drop (measured over ≥ 0.4 s, so 1 Hz and
  10 Hz GPS behave the same); gentle slowing and GPS glitches never light them.
- Smoother animations throughout.

## v1.9.1

### Changed
- Larger media buttons; **swipe the music card** left / right to skip tracks.
- Status bar hidden on the home screen by default to reclaim the empty strip at the top
  (swipe down from the edge to peek; *Settings → System bars* to change).

## v1.9

### Added
- Glossy vector car art: **Hatchback** and **Sedan**.
- Night lighting (6 pm – 5 am): LED headlamps power on, beams light the road, tail lamps glow.
- Brake lights in the daytime when the speed drops.
- Parked car on the screensaver: rolls into a bay, brakes and flashes its indicators as it locks.
- Smoother UI motion: press feedback, track-change slide, drawer and screensaver fades.

## v1.0 – v1.8

- Lightweight home screen: GPS speed, clock, top-down car, now-playing card with album art,
  volume, 6-slot dock and app drawer.
- Auto day / night theme (fixed hours or real sunrise / sunset), speed alert, screensaver,
  Standard and Dash cam layouts.
- DDPAI dash cam live view (front over Wi-Fi, rear via the head unit's camera) with Android Auto /
  CarPlay protection.
- Conservative RAM optimiser with phone-link app protection and optional root Deep mode.
