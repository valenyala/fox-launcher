# Architecture Decision Records

Short, numbered, append-only. To change a decision, add a new ADR that says "Supersedes ADR-N".
Smaller models: do not re-open these in a session; they were made with the trade-offs already weighed.

## ADR-1 Kotlin + Jetpack Compose, single `:app` module
Compose is the only UI toolkit; XML views appear only where the platform forces them
(`AppWidgetHostView` inside `AndroidView`, accessibility/wallpaper service config XML).
A single module with strict package-by-feature layout keeps Gradle simple for automated sessions.
Modularization is allowed only if a phase task introduces it explicitly. Task 8.1 does: the test module
`:baselineprofile` (baseline profile generator and macrobenchmarks), which ships nothing.

## ADR-2 minSdk 29, targetSdk/compileSdk = latest stable
API 29 gives `RoleManager` (default launcher prompt), system gesture navigation insets and
exclusion APIs, `ImageDecoder`, and lock-screen global action, so no compatibility branches exist
below it. `compileSdk`/`targetSdk` track the newest stable platform (36 at time of writing; bump
when Google requires it for Play).

## ADR-3 Wallpaper rotation is a live wallpaper, not `WallpaperManager.setBitmap`
`setBitmap` re-sets the system wallpaper and produces a visible flash/jump; it cannot animate.
A `WallpaperService` owned by the launcher draws the current image and crossfades to the next one
in-process, which is seamless on home, on app switch and across launcher restarts. The launcher window
uses `windowShowWallpaper` so there is one drawing path. `setBitmap/setStream` remains as a fallback
when the user has not applied our live wallpaper, and for the lock screen where live wallpaper support
varies by OEM.

## ADR-4 System actions use an AccessibilityService; no hidden APIs, no root
Expanding the notification shade, quick settings, locking, recents, screenshot and the power menu are
only reachable by third-party apps via `AccessibilityService.performGlobalAction`. Reflection on
`StatusBarManager`/`IActivityManager` is blocklisted and rejected by Play. The service declares no
event types, so it costs nothing while idle. The user enables it from our settings with a disclosure.

## ADR-5 Memory boost capability matrix (be honest in the UI)
- Stats: `ActivityManager.getMemoryInfo()` + `/proc/meminfo` — all API levels, no permission.
- API 29–33: `killBackgroundProcesses(pkg)` on launchable third-party packages not in the foreground
  and not on the allowlist (self, IME, dialer/SMS defaults, accessibility services, active media session,
  live wallpaper). It kills cached processes only; the OS may recreate them.
- API 34+: `killBackgroundProcesses` only affects our own package. The widget shows stats, trims our own
  caches, and explains the limitation. Real background killing on 34+ requires Shizuku (ADR-9, Phase 9).
- Never display a computed/fake "freed" number; display the measured `availMem` delta.

## ADR-6 Libraries
Hilt (KSP) for DI, Room for structured persistence, Preferences DataStore for settings (structured
settings serialized with kotlinx.serialization JSON under a single key), WorkManager for deferred/
periodic work, Coil for image loading in UI (not for the wallpaper engine, which decodes directly),
kotlinx-coroutines everywhere. No LiveData, RxJava, Koin, Moshi, Gson, Glide.

## ADR-7 Tests are JVM-first
All decision logic (gesture classification, grid math, playlist order, meminfo parsing, search ranking)
lives in pure-Kotlin classes with no Android imports and gets JUnit4 tests run by `testDebugUnitTest`.
Compose UI tests and instrumented tests exist for a few critical flows only, because they need a device
and automated sessions often have none. Robolectric is not used.

## ADR-8 Two widget kinds
"Native widgets" are Compose composables registered in the launcher (memory widgets live here); they
are cheap, themeable and gesture-friendly. "App widgets" are third-party `AppWidgetProvider`s hosted
through `AppWidgetHost`. Both are `HomeItem` rows with different `type`; the grid engine does not care.

## ADR-9 Shizuku is the only privileged path, and it is optional
Phase 9 may add a `BoostStrategy` that uses Shizuku to force-stop packages on API 34+. It must be a
separate opt-in with its own explanation, must degrade to ADR-5 behaviour when Shizuku is absent, and
must never be required for any other feature.

## ADR-10 Gesture classification is separate from Compose
`GestureClassifier` is a pure state machine fed with `(pointerId, x, y, timeMs, phase)` samples and a
`GestureConfig` of thresholds. The Compose `GestureArena` only adapts pointer events to samples and
consumes events when the classifier reports a recognized non-pager gesture. This keeps the pager's
native horizontal paging and makes the classifier exhaustively testable.

## ADR-11 AGP 9 built-in Kotlin; Kotlin 2.3.21 pinned by KSP
AGP 9 ships Kotlin support itself and **refuses** `org.jetbrains.kotlin.android`
("no longer required for Kotlin support since AGP 9.0"), so the app module applies only
`com.android.application` plus the separate `plugin.compose`, `plugin.serialization`, `ksp` and `hilt`
plugins. AGP 9.4.0 bundles KGP 2.2.10; applying the Compose/serialization plugins at 2.3.21 upgrades
the buildscript classpath, which is the documented upgrade path. Kotlin is **2.3.21, not the newest
2.4.20**, because KSP's newest release (2.3.12) is built against Kotlin 2.3.20 and no 2.4.x KSP exists
yet. Revisit when KSP publishes a 2.4 line. `kotlinOptions` is gone; the `kotlin { }` extension that
AGP registers (`KotlinAndroidProjectExtension`) is still there and carries `jvmToolchain(17)`.

## ADR-12 compileSdk/targetSdk 37 (supersedes the "36" figure in ADR-2)
AndroidX as of 2026-09 (`core-ktx` 1.19.0 and friends) declares an AAR-metadata minimum
`compileSdk` of 37, so 36 fails `checkDebugAarMetadata`. The dev shell therefore pins Android
platform 37 and build-tools 37.0.0. minSdk stays 29 per ADR-2.

## ADR-13 CI runs locally as a pre-commit hook, not on GitHub Actions
Phase 0.6 originally called for `.github/workflows/ci.yml`. The workflow was written, verified and then
removed: the checks now run on this machine before every commit instead. `scripts/ci.sh` runs
`check assembleDebug :app:compileDebugAndroidTestKotlin` (unit tests, lint, APK, instrumented sources),
re-entering `nix develop` when the caller is not already in the dev shell, and `.githooks/pre-commit`
execs it. The hooks directory is tracked, and the dev shell's `shellHook` sets `core.hooksPath` on entry,
so the gate installs itself. It checks the working tree, not the staged snapshot; `git commit --no-verify`
is the escape hatch for docs-only or WIP commits. The hosted runner bought little here — one developer,
one machine, no attached device, and every run would re-provision SDK 37 — while the local gate is the
same commands the session protocol already requires. Restoring the workflow means reverting this file and
`git show 75192eb -- .github`.

## ADR-14 The home screen is portrait-only
The user asked for no landscape home (2026-10-11), as Pixel's launcher does on phones by default. `HomeActivity` sets
`android:screenOrientation="portrait"` (PLATFORM-NOTES H). It keeps the full `configChanges` set and the
rotation-safe code (a size change cancels a drag; Remove never reaches into the pages), because coming home from a
landscape app still changes the configuration, and Android ignores the lock on large screens for targetSdk 36+.
This retires the phone rotation checks in the device checklists: 0.3 "rotating does not flash", Phase 1 item 4,
2.4 "rotation mid-drag", and Phase 2 item 6 "rotate with folder open". Instrumented tests still run in whatever
orientation the test activity gets, so they must not assume one.

## ADR-15 Emulators live in a second dev shell, `.#emulator`
The user asked for virtual devices next to the POCO F3 (2026-10-12). `flake.nix` builds two SDKs from one
`composeSdk` helper: the default shell is unchanged (same derivation), and `.#emulator` adds the emulator,
platforms 29/33 and the x86_64 Google APIs images for API 29 (minSdk), 33 (the phone's level, and the last one
where boost can kill other apps, ADR-5) and 37 (compile/target). The images are about 5 GB, and `scripts/ci.sh`
enters the default shell on every commit, so they stay out of it. Google APIs images rather than Play Store or
bare AOSP: Play services without the Play-signed lock-down, so `adb root` works. `scripts/emulator.sh` owns the
AVDs (`fox-api<N>`, Pixel 7 profile, 4 GB RAM) and gives each a fixed console port, so serials are stable:
emulator-5554/5556/5558. Another API level means adding it to `androidEmu` and to the script's tables.
Amended the same day, at the user's request: testing covers only the phone's API 33 and above, so API 29 (image,
platform, `fox-api29`) is gone. The other two keep their ports, emulator-5556 and emulator-5558.

## ADR-16 No search bar on the home screen; search lives in the drawer
The user asked for it (2026-10-12). Phase 1.4 put a "Search apps" pill under the dock that opened the drawer with its
search field focused. It is gone: the home shows pages and the dock only, swiping up opens the drawer, and the
drawer's own search field is the one search UI. Nothing asks the drawer to focus its search any more, so that path
went too (`DrawerContent(autoFocusSearch)`, the home's `openedBySearch`). Phase 3's `GestureAction.OpenSearch` brings
it back with a real trigger; the removed code is in the commit that introduced this ADR. Supersedes the pill in
phase 1.4 and the "drawer pill in the middle dock slot" of 2.7, whose free middle slot stays.

## ADR-17 Settings screens stack over the home instead of a NavHost
Task 3.5 brought the second settings screen (gestures) and a root ("Home settings"). A `NavHost` composes only its
current destination, so the home, its kept drawer and their state would leave composition whenever settings open and
be rebuilt on return, the costliest work in the app (see the perf notes). `HomeActivity` instead keeps a saved list of
`SettingsRoute`s and draws the top one over the home, which stays composed and covered (Material surfaces block
touches). Each screen's back pops one route; the Home key clears them all. The navigation-compose dependency stays
unused until a destination needs real navigation (deep links, arguments).

## ADR-18 An adb-granted WRITE_SECURE_SETTINGS restarts Fox's own stopped accessibility service
**Widened by ADR-25** (2026-10-14): it also writes MIUI's `force_fsg_nav_bar` for the navigation buttons.
Narrows ADR-9 ("Shizuku is the only privileged path"), at the user's request (2026-10-12). MIUI's "clear recent apps"
kills Fox and leaves its accessibility service enabled but crashed; the system never restarts it until it is turned
off and on (PLATFORM-NOTES G), and it happened several times a day on the POCO. Fox declares WRITE_SECURE_SETTINGS,
which no install receives: the user opts in by running `adb shell pm grant dev.foxlauncher
android.permission.WRITE_SECURE_SETTINGS` once (on MIUI, "USB debugging (Security settings)" must be on). With it,
`AccessibilityRepair` turns Fox's own entry in `ENABLED_ACCESSIBILITY_SERVICES` off and on, two seconds after any
process start and when a gesture finds the service stopped. Limits, all binding: it touches only Fox's own entry; it
acts only when the service is already listed as enabled (`STOPPED`), never turning it on for the user (the disclosure
of PLATFORM-NOTES G stays the only way in); nothing else may use the permission without a new ADR; without the grant
Fox behaves exactly as before, telling the user to turn the service off and on. It is public API
(`Settings.Secure.putString`), not hidden-API reflection.

## ADR-19 The live wallpaper's settings button opens an alias of HomeActivity
Task 4.7 makes the wallpaper settings the `settingsActivity` of `wallpaper.xml`, which the system preview starts by
component name. A second activity would break "HomeActivity is the one activity" and draw the settings away from the
home they belong to. Instead the manifest has an exported `activity-alias` `.WallpaperSettings` targeting
`HomeActivity`: the running home instance receives it in `onNewIntent` and opens `SettingsRoute.WALLPAPER` (ADR-17).
With no home instance running (Fox not the default launcher, or not started yet) the alias creates an instance in an
ordinary task (seen on API 37); that instance hands the request to the home instance with a HOME intent carrying
`EXTRA_OPEN_SETTINGS` and finishes before composing anything, so a launcher never runs twice. The hand-over is not
counted as a Home press. Back from these settings goes home, not back to the preview.

## ADR-20 Navigation gestures in other apps are accessibility-overlay strips
The user asked for full-screen navigation in other apps (2026-10-13): swipe in from the left or right edge = Back,
up from the bottom = Home, up and hold = Recents. The POCO F3 runs three-button navigation, so Android's own gesture
navigation is not there to do it. A third-party app
sees touches in other apps only through windows of its own, and the only such window that needs no further
permission is `TYPE_ACCESSIBILITY_OVERLAY`, added by an accessibility service. So Fox's existing service (ADR-4)
puts three invisible strips on the screen edges (12 dp sides from 96 dp down, 14 dp bottom, over the navigation bar),
classifies their touches with a pure `NavGestureClassifier`, and performs `GLOBAL_ACTION_BACK/HOME/RECENTS`.
Consequences, all accepted: a touch that starts on a strip never reaches the app below (edge taps, the outer few dp
of the keyboard's edge keys and of the navigation buttons); the strips are up only while the switch is on (default off), another app (or, since 2026-10-14 at the user's request, one of Fox's settings screens or the open drawer) is in front and the screen is unlocked. With Android's
gesture navigation the system takes the same swipes first and Fox performs nothing (fox-api33: one Back, no Fox
action). Rejected: touch exploration and gesture detection (`FLAG_REQUEST_TOUCH_EXPLORATION_MODE`) change how
every touch works; `SYSTEM_ALERT_WINDOW` overlays are another permission for the same windows; reading the window
list to step aside for the keyboard needs `canRetrieveWindowContent`, which the disclosure rules out. The service
still asks for no events and reads no content; its description and the disclosure now name the strips. Visual
feedback (asked for the same day) is a fourth overlay window, full-screen and `FLAG_NOT_TOUCHABLE`, hidden between
gestures: a bubble slides in from the edge with the action's glyph, takes the accent colour once lifting would act,
fills a ring during the Recents hold, and swells away when the action fires. Recents fires on the lift that ends the hold, not when the
hold completes (user, 2026-10-14): the hold buzzes and shows the square, and the user can still drag back to cancel.
The four windows run on a `HandlerThread` of their own (same day, after "make Home quicker"): their touches and the
feedback's frames never wait for the home's main thread, and taking them down as the home returns no longer delays
the home's first frame (PLATFORM-NOTES P).

## ADR-21 The deep boost runs shell commands in Fox's own Shizuku user service
Task 9.1 (user asked for phase 9 before 7 and 8, 2026-10-14) puts ADR-9's Shizuku boost into practice without any
hidden API in Fox's process: the plan's `IActivityManager` stub would link hidden methods that Android 14+ may block
for an app targeting API 37. Instead Fox binds a Shizuku *user service*, `FoxShellService` (AIDL `IFoxShell`), which
Shizuku starts in a process of its own running as the shell, and that service runs `cmd activity kill --user current
<pkg>` (= `am kill`) per package, each name a separate argument and checked against a package-name pattern. The
shell holds `FORCE_STOP_PACKAGES`, so this closes other apps' background processes on Android 14+ and on MIUI, both of
which ignore an app's `killBackgroundProcesses` (PLATFORM-NOTES M). It is the same call as the Android 13 boost and the
same candidates (`BoostCandidates`, Shizuku itself added to the protected apps), never a force stop: alarms, jobs and
notifications of the closed apps survive. The service lives only for one boost (unbound with `remove = true`).
`ShizukuProvider.disableAutomaticSuiInitialization()` is called from `FoxApp.attachBaseContext`, because the provider
would otherwise probe for Sui through a hidden `ServiceManager` method in Fox's process. Opt-in as ADR-9 requires: a
"Deep boost" settings screen, off by default; while off or while Shizuku is not ready, the ADR-5 strategies run.

## ADR-22 Commands from other apps need the user's opt-in, not a permission
**Withdrawn 2026-10-14:** the user removed task 9.4; Fox has no `AutomationReceiver`. Kept for the record.
Task 9.4 asked for an exported receiver "guarded by a signature permission `dev.foxlauncher.permission.CONTROL`, so
Tasker/automation apps can drive the launcher". The two halves contradict each other: a signature permission is held
only by apps signed with Fox's key, which Tasker is not, and Tasker cannot hold a custom permission of any level
without declaring it in its own manifest. So `AutomationReceiver` is exported without a permission and acts only while
"Commands from other apps" is on (DataStore `automation`, off by default); otherwise it ignores the broadcast and
answers `RESULT_CANCELED` "off". The commands are harmless to the phone (next / previous wallpaper, a boost that never
force-stops), so the cost of any app sending them while the user has the switch on is low. Explicit broadcasts only
(Android 8+ drops implicit ones for manifest receivers): senders set the package `dev.foxlauncher`. The action strings
are public API (README) and never change.

## ADR-23 Shizuku may also hide the navigation buttons (widens ADR-9)
The user asked (2026-10-14, task 9.6) for a switch to hide the system's navigation buttons, after
`settings put global force_fsg_nav_bar 1` over adb had done it on the POCO F3. ADR-9 kept Shizuku to the boost; this
widens it to one more opt-in use, still never required for anything else. Fox's shell service (ADR-21) gets one more
call, `setNavigationButtonsHidden`, which runs a fixed command from the pure `ShellCommands`: on MIUI (manufacturer
Xiaomi) `settings put global force_fsg_nav_bar 1|0`, MIUI's own "Full screen gestures" setting, since MIUI ignores
Android's navigation overlays; elsewhere `cmd overlay enable-exclusive --category` with Android's gestural or
three-button navigation overlay, what the system's navigation setting does. No hidden API in Fox's process: the state
is read with `Settings.Global.getInt` / `Settings.Secure.getInt("navigation_mode")` (readable to an app targeting 37,
fox-api37), shown as it is in the system each time the screen resumes. Fox keeps no setting of its own: the phone
keeps the mode across restarts and the system's own navigation setting changes it back. Settings → "Shizuku" holds
both uses (Deep boost and this switch) under one status card. Accepted cost, on MIUI too: the change swaps a system
overlay, which relaunches every other open activity (the explainer says so). The home itself declares `assetsPaths`
in `configChanges`, so it takes the new resources in place instead of relaunching (it had taken 2.1–2.5 s on the POCO
F3); its colours follow the system palette the same way, through `FoxTheme` re-reading them on the new configuration.

## ADR-24 Apps with navigation buttons switch the mode around Fox's own launches
**Superseded in part by ADR-29** (2026-12-10): listed apps get Fox's own button bar; the system's mode is no longer switched for them.
The user asked (2026-10-14, task 9.7) for full-screen gestures by default and a list of apps that keep the buttons
(first built the other way round, a list of apps without them; the user reversed it the same day). Any change of
navigation mode swaps an overlay and relaunches the activities that do not declare `assetsPaths` (ADR-23), so the mode
must change while the app is not on screen. Fox therefore switches only around its own launches: before opening a
listed app (home, dock, folders, drawer, a gesture's "open app" or shortcut) while the buttons are hidden,
`ButtonAppLaunches` shows them through Shizuku and waits until the change has reached Fox's own configuration (an
application `ComponentCallbacks`, 1.5 s at most) before calling `LauncherApps`, so the app starts with the buttons;
it records `buttons_shown_by_fox`, and the home's `onStart` hides them again and clears it (retrying on the next start
while Shizuku is down). Listed apps are `AppEntry.key`s (`button_apps`), matched by package and profile, so shortcuts
count. The user's switch clears the record (their choice wins); with the buttons showing everywhere the list changes
nothing. While the record stands, Fox's own navigation gestures in other apps (ADR-20) stay down: the user asked for
buttons, not gestures, in those apps. Rejected: following the app in front through the accessibility service's window events, which the
disclosure rules out (ADR-20) and which could only switch after the app is shown, relaunching it in front of the user.
Accepted: an app opened another way gets the mode as it is; an app still in the background from a launch made in the
other mode relaunches as it is shown again; a listed app opens later, by the time Shizuku takes to start Fox's shell
service plus the switch (fox-api37 ≈ 0.6 s; POCO F3 ≈ 2.0 s, of which 1.6 s starting the service process).

## ADR-25 The adb-granted WRITE_SECURE_SETTINGS also switches MIUI's full-screen gestures
Widens ADR-18 at the user's request (2026-10-14). Through Shizuku, every navigation switch of tasks 9.6 and 9.7 took
about 2 s on the POCO F3, 1.6 s of it Shizuku starting Fox's shell service process, so a listed app opened 2 s late.
MIUI's switch is a Global setting, `force_fsg_nav_bar`, which WRITE_SECURE_SETTINGS lets an app write: when the user
has granted it over adb (the same opt-in as ADR-18) and the phone is MIUI, `NavigationButtons` writes it with
`Settings.Global.putInt` itself, and the switch and the list work without Shizuku, after restarts too. It writes that
one key, only for the switch (the user's tap) and for the launches of the apps the user listed (ADR-24); elsewhere
(Android's navigation overlays need the shell) and without the grant, Shizuku remains the way. POCO F3: the write
takes milliseconds and the overlay change follows in about 0.3 s, which Fox waits for. MIUI's second change, the app
area's new size, comes only once the app starts, so it is not waited for (PLATFORM-NOTES G).

## ADR-26 Each wallpaper picture has a framing; the page parallax is gone
The user asked (2026-10-14) to drop "Move with the pages" (task 4.7) and instead choose, per picture, which part of
it the wallpaper shows. Each `wallpaper_entries` row keeps a `WallpaperFraming`: the image point at the screen's
centre (fractions of the image, so any screen size works) and a zoom from 1 (the image just covers the screen) to
3; Room v4, an auto-migration with defaults that centre it. `WallpaperGeometry` (pure, tested) turns it into the
decode: scaled down to exactly the screen when the image has the detail, otherwise the region cut at the image's
own size and stretched when drawn, so a zoom never decodes a photo huge. The same geometry draws the editor (a
full-screen overlay of the wallpaper settings, opened by touching and holding a picture: drag, pinch, Reset,
Cancel, Save), the thumbnails and the lock-screen still. The engine no longer asks for page offsets
(`setOffsetNotificationsEnabled(false)`); the launcher still reports them for other wallpapers. Rejected: framing
per screen size (the fractions already adapt), and keeping parallax beside framing (the user asked for it gone).

## ADR-27 Each wallpaper picture says where it shows; the lock-screen switch is gone

Supersedes the "Also change the lock screen" switch of task 4.6. Every entry has a target (home, lock, both). The home
screen and the lock screen rotate independently over their own pictures; with no picture aimed at the lock screen Fox leaves
it alone, with none aimed at the home screen the home screen uses them all. Both triggers advance both rotations. The lock
screen stays a still image set at screen off (PLATFORM-NOTES W) unless the static fallback is on and both screens show the
same picture, which goes in one write. Room v6 adds the column (existing pictures: home only).

## ADR-28 The live wallpaper draws the lock screen's picture while locked

Extends ADR-27. When Fox's live wallpaper is on the lock screen too, the engine shows the lock rotation's picture while the
keyguard is up (`KeyguardState`) and crossfades to the home rotation's at the unlock; the lock picture contributes no
colours. Fox writes no `FLAG_LOCK` still then. The settings suggest "Home screen and lock screen" while a picture targets
the lock screen and Fox is not on it. A still lock image (another lock wallpaper, or no live wallpaper) still jumps.

## ADR-29 Apps with buttons get Fox's own button bar, not the system's buttons
**Superseded in part by ADR-30** (2026-12-11): the bar became the floating dot's Back, Home and Recents.

Supersedes ADR-24's switch of the system's navigation for listed apps (user, 2026-12-10, after asking for a smoother
change between apps with and without buttons). Switching the system's mode delayed every listed launch (169–361 ms on
the POCO F3) and relaunched apps that do not handle `screenSize` (PLATFORM-NOTES G), and neither can be removed. Now
`ButtonAppLaunches` opens a listed app at once and records `button_bar_by_fox`; while that stands, the accessibility
service puts up `NavButtonBar` (Back, Home, Recents, `performGlobalAction`) in place of the edge strips, a fifth
`TYPE_ACCESSIBILITY_OVERLAY` window on the strips' thread, 48 dp high at the bottom; the home's `onStart` clears it.
`NavWindows` (pure, tested) picks strips, bar or nothing. The system's mode stays as the user set it with 9.6's switch.
Accepted, all binding: the bar covers the bottom 48 dp of the app (an overlay cannot shrink another app's window);
it stays over any app reached from the listed one until the home shows, as ADR-24's buttons did; it sits above the
keyboard and gets no keyboard insets (fox-api37), but in gesture navigation the system keeps a strip under the keys
for the keyboard's own Back, and the bar covers that strip, not the keys (its Back closes the keyboard); without the
accessibility service a listed app opens with gestures (the user chose this over keeping the system switch as a
fallback). Rejected: a `SYSTEM_ALERT_WINDOW` window, which would sit under the keyboard but needs another permission
(ADR-20). A `buttons_shown_by_fox` record left by an older version is still finished by the home.

## ADR-30 A floating dot over other apps: volume, or Back, Home and Recents in apps with buttons
**Superseded in part by ADR-31** (2026-12-14): the dot has all five items everywhere, and the app list is gone.

The user asked (2026-12-11) for a dot like a phone's floating assistive button instead of the 48 dp bar of ADR-29, in
every app: in apps on the "Apps with buttons" list it opens into Back, Home and Recents; elsewhere into volume down
and up (the user chose volume only there, the system's gestures doing navigation). `NavDot` is one more
`TYPE_ACCESSIBILITY_OVERLAY` window on the strips' thread, the size of the dot (52 dp) until tapped, then a row the
dot's cell wide per item, growing away from the edge it rests on. Dragged, it follows the finger and glides to the
nearer side; side and share of the usable height are kept (`nav_dot_position`), so rotation keeps its place. Idle it
fades to 45%; open it closes after 4 s, on a touch outside it (`FLAG_WATCH_OUTSIDE_TOUCH`), or after a navigation item.
Volume uses `AudioManager.adjustSuggestedStreamVolume(…, USE_DEFAULT_STREAM_TYPE, FLAG_SHOW_UI)`: public, no
permission, the system's own panel, and, as with the keys, a first press while that panel is hidden only shows it.
A switch in Settings → Gestures ("Floating dot in apps", off by default) puts the volume dot up; listed apps opened
from Fox get the navigation dot either way, as they got the bar. Fox still cannot tell which app is in front
(ADR-20, ADR-24), so "listed" means opened from Fox and the navigation dot stays until the home shows.
`NavWindows` and `NavDotPosition`/`NavDotCells` are pure and tested. The service description names the dot.
The volume dot shows on Fox's home too (user, 2026-12-11), where the strips never do; only the strips wait out the
home's pause and resume around a Home press. Size (36–72 dp, default 52, `nav_dot_size_dp`) and idle visibility
(10–100 %, default 45, `nav_dot_idle_percent`) are sliders under the switch (user, same day); the glyphs scale with
the size, and a dot on screen follows each step at once.

## ADR-31 The floating dot always has Back, Home, Recents and volume; no app list

The user asked (2026-12-14) for the three navigation buttons on the dot always, so the "Apps with buttons" list could
go. The open dot is one row: the dot's cell, then Back, Home, Recents, volume down, volume up (`DotItem` order),
growing away from its edge, in every app and on the home, while the switch is on. Six cells at the largest size
(72 dp) are wider than a narrow phone, so `NavDotCells.width` narrows the open row's cells, and their marks, to fit
the screen less the margins; the closed dot keeps the user's size. Removed: `button_apps`, `button_bar_by_fox`,
`ButtonAppsScreen`, the Shizuku screen's row, `ButtonAppLaunches.open` (every launch goes straight to
`AppRepository`), and the rule that a listed app got the dot with the switch off and no strips. The old keys stay in
DataStore, unread. Kept: the home still finishes a `buttons_shown_by_fox` record an older version (task 9.7) left,
and that record still keeps the strips down until then.

## ADR-32 The floating dot switches Fox's edge gestures

The user asked (2026-12-16) for the white dot to toggle "the fullscreen gestures". First built the same day as a
switch for the system's full-screen gestures (MIUI's `force_fsg_nav_bar`, ADR-23, ADR-25); turning them off brings
the system's three buttons back, which the user did not want, and MIUI and Android have no third state. So the switch
turns Fox's own edge gestures (task 3.8, ADR-20, the `navigation_gestures` setting, "Navigation gestures in apps")
on and off. It is the last item of the open row, `DotItem.EDGE_GESTURES`, after volume up, always there: the dot
shows only while the accessibility service runs, which is all the strips need. Seven cells at 72 dp are wider than a
narrow phone, so `NavDotCells.width` narrows them as in ADR-31. Its mark is a phone with the three strips along its
sides and foot while on, crossed out while off. A tap writes the setting and leaves the row open so the mark is seen
to change; the settings switch and the dot follow the same key. The system's navigation is never touched from the dot.

## ADR-33 Apps without edge gestures, told by the accessibility service's window events

The user asked (2026-12-16) for "a list of apps whose full-screen gestures are off by default": Fox's edge strips
(ADR-20) stay down in the apps listed in Settings → Gestures → "Apps without edge gestures"
(`apps_without_edge_gestures`, package names, one row per package, the personal entry first). Asked, the user chose
to follow the app in front however it was opened over Fox's own launches only (ADR-24's way), and that the dot's
switch (ADR-32) stays the global setting: a listed app keeps the strips down whichever way it is set.
Fox cannot tell the app in front without help, so the accessibility service now asks for
`TYPE_WINDOW_STATE_CHANGED`, with `notificationTimeout` 0 so the strips are down before the first swipe, but only
while the list has an app (whatever the edge gestures' switch, so the app is known when it turns on); otherwise it
still asks for nothing (8.4's battery audit holds for users without a list). It reads the event's package name only;
`canRetrieveWindowContent` stays false. `AppInFront` (pure) takes a window's package as the app in front only if it
has a launcher icon or is Fox; SystemUI's shade and volume panel, keyboards and permission dialogs come up over an
app without replacing it, and nothing says when they go. `NavWindows` keeps the strips down for a listed app; the dot
stays. ADR-24's rejection of window events no longer holds for the strips: they need no relaunch, unlike a change of
the system's navigation mode. The service description and the disclosure name it. Accepted: after the service
(re)connects, or when the first app is listed, the app in front is unknown until a window comes up, so a listed app
already open keeps the strips until then; an app with no launcher icon (opened by another app) leaves the one under
it in front.

## Dependency log
(append `- <lib> <version> — reason` when adding a dependency)
- AGP (com.android.application) 9.4.0 — build system; built-in Kotlin, see ADR-11.
- Kotlin (compose + serialization plugins) 2.3.21 — see ADR-11.
- KSP 2.3.12 — annotation processing for Hilt and Room; newest release, built against Kotlin 2.3.20.
- Gradle wrapper 9.7.1 — required by AGP 9; distribution SHA-256 pinned in gradle-wrapper.properties.
- androidx.compose:compose-bom 2026.09.00 — single source of truth for Compose artifact versions.
- androidx.activity:activity-compose 1.13.0 — ComponentActivity + setContent, role-request launcher.
- androidx.core:core-ktx 1.19.0 — platform ktx extensions.
- androidx.lifecycle 2.11.0 (runtime-ktx, runtime-compose, viewmodel-compose) — collectAsStateWithLifecycle, VMs.
- androidx.navigation:navigation-compose 2.10.1 — in-activity navigation (settings, drawer routes).
- com.google.dagger:hilt-android 2.60.1 (+ hilt-android-compiler) — DI, per ADR-6.
- androidx.hilt 1.4.0 (hilt-navigation-compose, hilt-work, hilt-compiler) — Hilt bridges for Compose nav and WorkManager.
- androidx.room 2.8.5 (runtime, ktx, compiler) — structured persistence, per ADR-6.
- androidx.datastore:datastore-preferences 1.2.1 — settings store, per ADR-6.
- androidx.work:work-runtime-ktx 2.11.2 — wallpaper rotation scheduling, per ADR-6.
- io.coil-kt.coil3:coil-compose 3.6.2 — UI image loading only (not the wallpaper engine), per ADR-6.
- org.jetbrains.kotlinx:kotlinx-coroutines 1.11.0 (android, test) — concurrency everywhere.
- org.jetbrains.kotlinx:kotlinx-serialization-json 1.11.0 — JSON for structured DataStore values.
- org.jetbrains.kotlinx:kotlinx-collections-immutable 0.5.2 — stable Compose parameters.
- junit 4.13.2, kotlin-test 2.3.21, turbine 1.2.1 — JVM unit tests, per ADR-7.
- androidx.test runner/rules 1.7.0, androidx.test.ext:junit 1.3.0, compose ui-test-junit4/manifest (BOM) — instrumented tests.
- dev.rikka.shizuku:api and :provider 13.1.5 (newest on Maven Central, 2023-09) — deep boost through Shizuku, task 9.1, ADR-9, ADR-21.
- androidx.baselineprofile plugin 1.5.0, androidx.benchmark:benchmark-macro-junit4 1.5.0, androidx.test.uiautomator 2.4.0 (newest stable on Google Maven, 2026-10-14) — `:baselineprofile` generator and macrobenchmarks, task 8.1.
- androidx.profileinstaller 1.4.1 (newest stable, 2026-10-14) — installs the baseline profile on sideloaded builds, task 8.1.
- androidx.compose.runtime:runtime-tracing (Compose BOM 2026.09.00 → 1.12.1), androidx.tracing:tracing-perfetto and -binary 1.0.1 (newest stable, 2026-10-14), profiling build only — composable names in system traces for the jank pass, task 8.2.
