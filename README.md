# Colour Wash – live wallpaper

A live wallpaper where two to six colours of your choice bleed smoothly into each other and slowly flow, with an optional semi-transparent layer on top (frosted glass, water, or a mosaic of shapes).

## New in 1.2

Settings are grouped into collapsible sections (tap a bar to open or close it): **Colours, Pattern, Overlay, Fade, Vignette, More**. A switch on the More page changes them to tabs along the top instead.

- **Blend centre** – drag the crosshair on the colour box to move where the middle of the blend sits.
- **Fade line** (Fade tab) – draw a line on a screen-shaped box; the overlay fades out across it. Drag the white end dots to adjust, drag the amber dot to bend the line toward it, and use *Gravity* for how strongly. *Swap sides* flips which side keeps the pattern.
- **My own image** (Overlay tab) – choose a picture (PNG recommended). It is cut to a square and repeated as the pattern. Dark = pattern, light = see-through; a picture with a transparent background uses its shape. Options to swap dark/light and to draw in white.
- **Rotation**, **blur / bokeh** and **water light** (the water overlay’s shimmer, usable over any overlay) for every overlay.
- **Vignette** – edge colour, opacity (0 = off) and fade distance.
- **Water ripple** – makes the pattern itself wobble like it is seen through moving water (works with every overlay).
- **Energy** overlay – crackling blue-white filaments that glow.
- **Smoke** overlay – soft billowing smoke that rolls and swirls like water.
- **Live preview** at the top of the settings (resizable with its slider; 0 hides it).
- **Tilt** (Motion section) – the colours and overlay shift a little as you tilt the phone, the overlay more, for a floating feel.
- **Save battery** (More section) – lower the frame rate or pause when the battery is low or Android's Battery Saver is on.
- **Share a look** (More section) – copy or send a short look code; the other person pastes it under *Use a look code*.
- **Number boxes** beside every slider, to type an exact value.
- **Picture resolution** (More section) – draw fewer pixels and stretch them, to save battery.
- **Performance test** (More section) – times every overlay and effect on your phone and lets you share the results.
- Export/import now includes all of the above, including your image.

## Settings

- **Number of colours (2 to 6)** – each colour has its own position, shown as a dot on the preview:
  2 = top-left and bottom-right; 3 = top-left, top-right and bottom-right; 4 = the four corners;
  5 = plus bottom-middle; 6 = plus top-middle. Raising the number never changes how the wallpaper looks;
  the new colour starts as whatever was already showing at that spot.
- **Colour picker** – tap a dot. A hue wheel, saturation and brightness sliders (each with a percentage beside it) and a `#RRGGBB` box.
- **Presets**, **Random colours**, and **saved palettes**: *Save palette…* asks you for a name; *My palettes…* lists them (tap to load, ✕ to delete). A palette remembers its colour count.
- **Pattern and direction** – horizontal, vertical, diagonal (8 directions), circular (clockwise / counter-clockwise), radial (inside out / outside in).
- **Speed**, **Detail** (how many repeats of the blend fit on screen), **Waviness**.
- **Overlay layer** – None, Frosted glass, Water, Christmas trees, Pumpkins, Snowflakes, Hearts, Stars, Bubbles, Honeycomb, Harlequin diamonds. **Opacity** and **zoom** sliders (zoom sets the size of the pieces; for frosted glass and water it sets the grain).
- **Frame rate, 5 to 60 fps** – with a note under the slider about battery use. Default is 30 fps.
- **Export / import settings** – saves or loads every setting and all saved palettes as a small `.json` file you can read in any text editor. Android's own file picker is used, so no storage permission is needed.

Changes apply live to the running wallpaper.

## Building the APK

**Option A – GitHub (no tools needed on your computer)**
1. Create a new GitHub repository and upload everything in this folder (keep the hidden `.github` folder, or add `.github/workflows/build-apk.yml` by hand).
2. Open the **Actions** tab → **Build APK** → wait for the green tick. You can also start it with "Run workflow".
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

Every GitHub build is signed with a fresh debug key, so a newer APK can't be installed over an older one: uninstall the old version first. Export your settings beforehand and import them afterwards to keep them.

## Where things are

| File | What it does |
| --- | --- |
| `res/raw/wash_frag.glsl` | The OpenGL ES shader: the colour blend, flow patterns and every overlay. |
| `WashRenderer.java` | Runs the shader and paces the frame rate. |
| `WashWallpaperService.java` | The live wallpaper service. |
| `SettingsActivity.java` | The settings screen, palettes and export/import buttons. |
| `ColourPickerDialog.java`, `ColourWheelView.java` | The colour wheel and picker. |
| `BlendView.java` | The blend preview and palette thumbnails. |
| `Prefs.java` | Setting keys, defaults, presets, the colour-count rules and saved palettes. |
| `SettingsIO.java` | Export and import of the settings file. |

## 1.6.5

Fixed a crash on Android 17, which does not let a wallpaper change its picture size. The wallpaper now draws at full size there and the Picture resolution setting says so.
