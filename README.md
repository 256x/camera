# Literal Camera

Shoot. Nothing to configure.

A minimalist camera app for Android.

<p>
  <img src="https://img.shields.io/badge/Android-10%2B-blue">&nbsp;<img src="https://img.shields.io/badge/license-MIT-lightgrey">
</p>

## Features

- Full-screen 4:3 preview, shoots at the highest resolution the device offers by default
- Resolution selectable in settings (Max / 8MP / 5MP / 2MP)
- JPEG quality fixed at 95; saved to `DCIM/` as `lc_yyyymmddhhmmss.jpg`
- Tap to focus, exposure compensation slider
- Monochrome (preview and saved image), grid, flash (off / auto / on), shutter sound on/off
- Front / rear camera switch
- Shutter feedback animation, so it is visible even with the sound off
- No video, no timer, no HDR, no filters, no cloud, no tracking.

## Development

- Kotlin / Jetpack Compose / CameraX
- Build: `JAVA_HOME=/opt/android-studio/jbr ./gradlew assembleDebug`
