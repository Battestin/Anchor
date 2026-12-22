# Anchor

Small, quiet controls for Android tablets: pin an app's screen orientation, keep the
screen awake, and lock touch input so you can draw over the display.

Built with the Samsung Galaxy Tab S10 FE in mind. Requires Android 11 or newer.

## Features

- **Orientation per app.** Choose apps that always open in landscape (or portrait).
  Every other app keeps following the system auto-rotate setting.
- **Keep screen on.** A switch you turn on and off. While it is off, the tablet follows
  your system screen timeout as usual. While it is on, the display never dims or sleeps,
  handy when a reference image has to stay visible. It always starts off after a restart.
- **Touch lock.** Ignores all touches so you can rest your hand or trace a drawing on
  paper placed over the screen. Unlock with the volume buttons or a triple tap (at least
  one always stays enabled). It also releases itself if the screen turns off, so you are
  never locked out of the lock screen.
- **Quick access.** A small draggable floating button, a notification with shortcuts,
  both, or neither. Your choice, in the app.
- Light and dark appearance, designed to feel at home on a tablet.

## How it works

Anchor is an accessibility service. It uses invisible overlay windows, which need no
special permission:

- an overlay that requests a screen orientation while a configured app is in front,
- a 1px overlay with the "keep screen on" flag,
- a full-screen overlay that absorbs touches while locked.

It only reads the package name of the app in front. It does not read screen content and
the app has no internet permission.

## Install

1. Download `Anchor-<version>.apk` from the latest [Release](../../releases).
2. Allow installing from unknown sources and install it.
3. Open Anchor and turn it on under Settings > Accessibility > Installed apps.
   If it is greyed out: App info > menu > Allow restricted settings.
4. Set the options you want. Done.

## Design principles

Anchor sits below the system, not above it. It never changes system settings, and it only
acts on what you chose in the app. Turn a feature off and Android behaves exactly as it
would without Anchor. Every feature has a way out that does not depend on the feature
itself, so it cannot leave you stuck.

## Notes and limits

- System edge gestures and the power button are not blocked by touch lock.
- Behavior can vary slightly between Android and One UI versions.
- Set the app's battery usage to "Unrestricted" so the service is never stopped.
- Android 14+ lets you swipe away the ongoing notification; changing a setting brings it back.

## Build from source

Run the **Build APK** workflow (Actions tab), or open the project in Android Studio and
run `gradle assembleDebug`. The debug key in `app/debug.keystore` is public on purpose,
so every build is signed the same way and updates install over the previous version.
Do not use it for the Play Store.
