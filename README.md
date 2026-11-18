# Colour Wash – live wallpaper

A live wallpaper where four colours of your choice sit in the corners of the screen and bleed smoothly into each other, then slowly flow.

## Settings

- **Four colours** – one per corner. Tap a corner dot for a hue / saturation / brightness picker (or type a `#RRGGBB` code). There are also presets and a Random button.
- **Pattern and direction**
  - *Horizontal, vertical, diagonal* (8 directions) – the blend slides across the screen and reflects smoothly back, so it never jumps.
  - *Circular* (clockwise or counter-clockwise) – the four colours orbit the centre.
  - *Radial* (inside out or outside in) – soft rings of colour travel out from, or in towards, the centre.
- **Speed** – far left freezes the wash.
- **Detail** – how many repeats of the blend fit on screen (the default shows the blend exactly once).
- **Waviness** – how much the blend bends and swirls.
- **Frame rate, 5 to 60 fps** – with a note under the slider that explains the battery cost as you drag it. Lower is gentler on the battery but steppier; the default is 30 fps.

Changes apply live to the running wallpaper.

## Building the APK

**Option A – GitHub (no tools needed on your computer)**
1. Create a new GitHub repository and upload everything in this folder (keep the hidden `.github` folder).
2. Open the **Actions** tab → **Build APK** → wait for the green tick (about 3 minutes). You can also start it with "Run workflow".
3. Open the finished run and download the **ColourWash-debug-apk** artifact. Unzip it to get `app-debug.apk`.

**Option B – Android Studio**
Open this folder in Android Studio, let it sync, then *Build → Build Bundle(s) / APK(s) → Build APK(s)*.

**Option C – command line** (needs JDK 17 and the Android SDK, with `ANDROID_HOME` set)
```
./gradlew assembleDebug
```
(`gradlew.bat assembleDebug` on Windows.) The APK ends up in `app/build/outputs/apk/debug/app-debug.apk`.

## Installing

Copy the APK to your phone and open it (allow "install unknown apps" for your file manager or browser if asked). Then open **Colour Wash** and tap **Set as live wallpaper**.

This is a debug-signed build, which is fine for personal use. Publishing to Google Play would need a release build signed with your own keystore.

## Where things are

| File | What it does |
| --- | --- |
| `WashRenderer.java` | OpenGL ES shader that draws the wash (all the pattern maths is in the fragment shader) and paces the frame rate. |
| `WashWallpaperService.java` | The live wallpaper service. |
| `SettingsActivity.java` | Settings screen, corner colour picker and frame rate slider. |
| `Prefs.java` | Setting keys, defaults, presets and the direction table. |
