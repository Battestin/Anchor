# CLAUDE.md: Anchor

Handoff for Claude Code. Owner: Bruno. Talk to him in Brazilian Portuguese; everything inside the project is English.

## What Anchor is
Android app (Kotlin, no AndroidX) for Bruno's Samsung Galaxy Tab S10 FE: small, quiet accessibility controls.
One AccessibilityService plus a settings UI. Every effect uses invisible overlay windows
(`TYPE_ACCESSIBILITY_OVERLAY`), so no special permission is needed. No INTERNET permission, ever.
Bruno draws on the tablet: a reference image stays on screen, or paper sits over the display.

## My rules (non-negotiable)
1. Code, identifiers, UI strings, comments and docs in English. Chat with Bruno in pt-BR.
2. Accessibility first, never soft-lock the user. Every feature needs an exit that does not depend on
   itself. Think through lockout cases before writing any new feature.
3. Anchor sits below Android. It never changes system settings (no WRITE_SETTINGS), only acts on what
   Bruno switched on, and with a feature off Android behaves as if Anchor were not installed.
4. Bruno is a GitHub beginner: give browser click-by-click steps (which file, which field, where to click)
   and always ready-to-paste text: a commit message per upload/removal; release tag, title, description.

## Features per version
- **v1.0 (released)**
  - Orientation per app: chosen apps always landscape or portrait, all others follow auto-rotate.
  - Keep screen on: switch; off = system timeout applies; on = never sleeps. Resets to off on restart.
  - Touch lock: full-screen overlay swallows touches. Unlock with volume keys and/or triple tap.
  - Quick access: draggable floating button with a panel, an ongoing notification, both, or off.
  - iOS-style UI (grouped lists, light/dark, 640dp max width), adaptive anchor icon with monochrome layer.
- **v1.1 (proposed by me, not yet requested)**: Quick Settings tiles; optional auto-off timer for keep-awake.
- Nothing else is planned. Ask Bruno before adding scope.

## Decisions made
- Package/applicationId `app.anchor`, separate from the older `app.orientation` prototype (uninstall that one).
- Foreground app = top `TYPE_APPLICATION` window from `getWindows()`; the home screen counts as an app.
  The first prototype only reacted to launchable apps and stayed stuck in landscape after leaving.
- Orientation uses `SENSOR_LANDSCAPE` / `SENSOR_PORTRAIT` (allows flipping between the two landscapes).
- Keep screen on = 1px overlay with `FLAG_KEEP_SCREEN_ON`. Touch lock never touches the screen timeout.
- No notification unlock (touch is off while locked). Floating button is hidden while locked.
- At least one unlock method (volume or triple tap) is always enabled; the UI refuses to turn off the last.
- Touch lock auto-releases on `ACTION_SCREEN_OFF` and when the service stops (PIN entry must always work).
- Triple tap counts only short, single-finger taps, so palms and strokes do not unlock.
- Single source of truth is SharedPreferences: `settings` (Config) and `orientation` (Prefs, pkg to mode).
  The service listens to `settings` and calls `refresh()`; the app, bubble and notification only write prefs.
- Programmatic views, no XML layouts. Helpers in `Ui.kt`. Colors/themes in `res/values` and `values-night`.
- Build: Gradle Kotlin DSL, AGP 8.7.3, Kotlin 2.0.21, compileSdk/targetSdk 35, minSdk 30.
- `app/debug.keystore` is committed on purpose (password `android`) so each build installs over the last.
  Debug APK only, never for Play Store. Distributed through GitHub Releases as `Anchor-<version>.apk`.
- CI: `.github/workflows/build.yml`, `workflow_dispatch` only, Gradle 8.9, artifact `anchor-apk`.
  Do not add `android-actions/setup-android`: it failed on `sdkmanager tools`; the runner already has the SDK.

## Layout (`app/src/main/java/app/anchor`)
`AnchorService` engine (orientation, awake, lock, bubble, notification) | `Config` settings keys |
`Prefs` per-app orientation | `MainActivity` settings | `AppsActivity` app list | `ActionReceiver` notification
buttons | `Ui` view helpers.

## Current status
- v1.0.0 compiled on the first Actions build and is published as a Release (2026-11-03). Nobody has
  reported testing it on the tablet yet.
- 1.0.1 (not released): touch lock now also covers the navigation bar (it left the 3-button bar
  tappable), holding a volume key to unlock no longer changes the volume, and the settings screen
  follows changes made from the floating button or notification.
- The earlier standalone orientation prototype was tested by Bruno on the tablet (that is how the
  stuck-landscape bug was found); the fix is untested. Keep-awake, lock, bubble and notification: untested.
- Bruno has a GitHub repo for Anchor and knows how to run the workflow and publish a release.
- Known limits: system edge gestures and the power button are not blocked by touch lock; Android 14+
  lets users swipe away the ongoing notification; One UI may kill the service unless battery is
  "Unrestricted"; the service may be greyed out until "Allow restricted settings" is granted.

## Next steps
1. Run the Build APK workflow on `main` after merging changes.
2. Bruno tests on the tablet. Checklist: configured app locks and leaving it restores auto-rotate; keep-awake
   on/off; lock covers the 3-button bar, and is released by volume, by triple tap and by screen off; bubble drag, edge snap, panel,
   outside-tap close; notification actions and permission prompt; light and dark mode.
3. Fix what the test finds, bump `versionCode`/`versionName`, publish the next Release.
4. Consider adding a Gradle wrapper so `./gradlew assembleDebug` works locally, then discuss v1.1 with Bruno.
