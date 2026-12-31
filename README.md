# Literal Camera

Shoot. Nothing to configure.

A minimalist camera app for Android.

<p>
  <img src="https://img.shields.io/badge/android-10%2B-blue">&nbsp;<img src="https://img.shields.io/badge/license-mit-lightgrey">
</p>

## Features

- Full-screen 4:3 preview, shoots at the highest resolution the device offers by default
- Resolution selectable in settings (Max / 8MP / 5MP / 2MP)
- JPEG quality fixed at 95; saved to `DCIM/` as `lc_yyyymmddhhmmss.jpg`
- Tap to focus, exposure compensation slider
- Monochrome (preview and saved image), grid, flash (off / auto / on), shutter sound on/off
- Shutter feedback animation, so it is visible even with the sound off
- Icons turn with the phone, showing how the shot will be oriented
- No video, no timer, no HDR, no filters, no cloud, no tracking.

## Works with Literal Gallery

If [Literal Gallery](https://github.com/256x/gallery) is installed, a gallery button appears next to the shutter and opens it, newest shot first. Without it the button is hidden; the camera works on its own.

## More Literal apps

Small, single-purpose Android apps, all by the same author:

- [Gallery](https://github.com/256x/gallery) — photo and video gallery
- [Film](https://github.com/256x/film) — share-first photo look editor
- [Memo](https://github.com/256x/memo) — Markdown memos with Git sync
- [Agenda](https://github.com/256x/agenda) — text-based agenda with Git sync
- [Launcher](https://github.com/256x/launcher) — text-based launcher
- [Radio](https://github.com/256x/radio) — internet radio player
- [Player](https://github.com/256x/player) — local music player

## Development

- Kotlin / Jetpack Compose / CameraX
- Build: `JAVA_HOME=/opt/android-studio/jbr ./gradlew assembleDebug`
