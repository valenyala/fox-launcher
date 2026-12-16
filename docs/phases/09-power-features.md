# Phase 9 — Power features (optional)

Each task is independent and opt-in for the user. Do not start this phase before Phase 8 unless the user asks.

## 9.1 Shizuku boost strategy (ADR-9)
- Add `dev.rikka.shizuku:api` + `provider`; declare the Shizuku provider in manifest; request permission at runtime;
  `ShizukuBoostStrategy` obtains `IActivityManager` via `ShizukuBinderWrapper(SystemServiceHelper.getSystemService("activity"))`
  using the `android.app.IActivityManager` AIDL stub compiled from a copied `.aidl` (hidden-API stubs are acceptable here because
  the call goes through Shizuku's privileged process, not our own; document this exception in ADR-9's spirit). Actions:
  `forceStopPackage(pkg, userId)` for the ADR-5 candidate list, or `killBackgroundProcesses`. Placed first in `CompositeStrategy`
  when Shizuku is running and permitted. UI: separate opt-in card "Deep boost (Shizuku)" with explanation and status.
- As built (ADR-21): no `IActivityManager` stub. A Shizuku user service of Fox's, running as the shell, runs
  `cmd activity kill` (background processes, as `killBackgroundProcesses`), so Fox's process uses no hidden API.

## 9.2 Online wallpaper sources
**Dropped by the user, 2026-10-14: not to be built.**
- `WallpaperSource` type `REMOTE(provider, query)`; providers Wallhaven and/or Unsplash (API keys via `local.properties` →
  `BuildConfig`, never committed); download to cache dir with size cap; attribution shown in settings; respect metered network
  constraint in WorkManager.

## 9.3 Per-app gestures and macros
**Removed by the user, 2026-10-14, after it was built (194040e): not to be rebuilt.**
- Gesture map keyed additionally by "context" (home page N, drawer, folder); actions that run a list of actions with delays.
- As built (2026-10-14): contexts are the home pages only; the drawer and folders have no gesture surface (their
  swipes scroll), so they keep none. Macro steps are the fixed actions and apps, not shortcuts.

## 9.4 External intent API
**Removed by the user, 2026-10-14, after it was built (d18cf18): not to be rebuilt.**
- Exported `BroadcastReceiver` guarded by a signature permission `dev.foxlauncher.permission.CONTROL`: actions
  `dev.foxlauncher.NEXT_WALLPAPER`, `PREV_WALLPAPER`, `BOOST`, so Tasker/automation apps can drive the launcher. Document in README.
- As built (ADR-22): no permission, which would shut Tasker out; the receiver acts only while the user has "Commands
  from other apps" on.

## 9.5 Extra transitions, lock-screen live wallpaper
**Dropped by the user, 2026-10-14: not to be built.**
- Ken Burns (slow zoom/pan between transitions), blur-through crossfade, per-source transition; investigate lock-screen live
  wallpaper on API 34+ (`WallpaperManager.setWallpaperComponentWithFlags` is system-only; the user must pick "Lock screen" in the
  system live-wallpaper preview) and document exact steps per OEM in PLATFORM-NOTES W.

## 9.6 Hide navigation buttons (user request, 2026-10-14, ADR-23)
- A switch, Settings → Shizuku → "Hide navigation buttons", that turns full-screen gestures on or off through Fox's
  Shizuku shell service: MIUI's `force_fsg_nav_bar`, else Android's navigation overlay. It shows the system's state,
  read on every resume; Fox stores nothing. The Deep boost screen becomes the "Shizuku" screen holding both uses.
- Asked by the user: hiding them per app in front. Not possible without relaunching that app on every switch, MIUI
  included (PLATFORM-NOTES G, ADR-23); built instead as 9.7.

## 9.7 Apps with navigation buttons (user request, 2026-10-14, ADR-24)
- Full-screen gestures by default (9.6's switch on) and a list of apps, Settings → Shizuku → "Apps with buttons".
  Opening one from Fox shows the buttons first (waiting for the overlay to apply, so the app starts in the new mode);
  the home's `onStart` hides them again. Apps opened any other way are left alone. Pure `ButtonApps` (matching, when
  to show, when to hide) unit tested. First built the other way round (apps without buttons), reversed by the user.

## 9.8 Fox's own button bar for apps with buttons (user request, 2026-12-10, ADR-29)
- A listed app opened from Fox gets Fox's bar (Back, Home, Recents) over its bottom instead of the system's buttons:
  no wait before the launch, no relaunch. The accessibility service draws it in place of the edge strips; the home's
  `onStart` takes it down. It covers the strip under the keyboard, not the keys. Without the service a listed app
  opens with gestures.
  Pure `NavWindows` unit tested.
- Device: open a listed app from home → bar at once, no relaunch; each button acts; tap a text field → the keyboard's
  bottom row sits above the bar and works; Home → bar gone, strips back in other apps.

## 9.9 Floating dot (user request, 2026-12-11, ADR-30)
- Replaces 9.8's bar. A dot over other apps that opens into Back, Home and Recents in listed apps opened from Fox, and
  volume down and up elsewhere, the home screen included (Settings → Gestures → "Floating dot in apps"). Drag it; it snaps to the nearer side
  and keeps its place. Sliders for its size and its visibility when idle. Pure `NavWindows`, `NavDotPosition`,
  `NavDotCells` unit tested.
- Device: listed app → dot, tap → Back/Home/Recents act; unlisted app with the switch on → volume panel moves; drag
  to the other side → it stays there after Home and back; rotate → same side, same height.

## 9.10 Dot with every button, no app list (user request, 2026-12-14, ADR-31)
- The open dot always has Back, Home, Recents, volume down and up, in every app and on the home, while the switch is
  on. "Apps with buttons" (list, screen, launch hook, `button_bar_by_fox`) removed. At sizes where six cells do not
  fit the screen, the open row's cells narrow. Pure `NavWindows`, `NavDotCells` unit tested.
- Device: switch on → any app, tap the dot → five items, each acts; dot at 72 dp → open row fits the screen; Settings
  → Shizuku has no "Apps with buttons" row.

## 9.11 Edge gestures switch on the dot (user request, 2026-12-16, ADR-32)
- The open dot ends with a switch for Fox's edge gestures (`navigation_gestures`, task 3.8): a phone with the three
  strips while on, crossed out while off. A tap flips the setting; the row stays open; Settings → Gestures follows.
  The system's navigation buttons are never shown from the dot. Pure `NavDotCells` unit tested with seven cells.
- Device: open the dot → six items; tap the switch → mark changes, the strips go or come in another app (swipe in
  from the left edge); Settings → Gestures "Navigation gestures in apps" shows the same state; system buttons stay
  hidden throughout.

## 9.12 Apps without edge gestures (user request, 2026-12-16, ADR-33)
- Settings → Gestures → "Apps without edge gestures": a checklist, one row per package; in a listed app the strips
  stay down however it was opened. While the list has apps, the accessibility service hears window-state events and
  keeps their package only; pure `AppInFront`, `NavWindows` and `EdgeGestureApps` unit tested.
- Device: list an app, open it from Fox, from Recents and from a notification → no edge swipe works, the dot does;
  open an unlisted app → strips back; pull the shade or open the keyboard in a listed app → still none; empty the
  list → `dumpsys accessibility` shows no event types for Fox.
