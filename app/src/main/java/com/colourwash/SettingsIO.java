package com.colourwash;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.List;
import java.util.Locale;

/** Reads and writes all settings (and saved palettes) as a small, human-readable JSON file. */
final class SettingsIO {
    private SettingsIO() {}

    static final String APP_ID = "ColourWash";
    static final int VERSION = 3;

    static String export(Context context, SharedPreferences sp) throws JSONException {
        JSONObject o = new JSONObject();
        o.put("app", APP_ID);
        o.put("version", VERSION);
        o.put("colourCount", Prefs.readCount(sp));
        o.put("colours", hexArray(Prefs.readColours(sp)));
        o.put("direction", sp.getInt(Prefs.KEY_DIRECTION, Prefs.DEF_DIRECTION));
        o.put("speed", sp.getInt(Prefs.KEY_SPEED, Prefs.DEF_SPEED));
        o.put("detail", sp.getInt(Prefs.KEY_BANDS, Prefs.DEF_BANDS));
        o.put("waviness", sp.getInt(Prefs.KEY_WAVE, Prefs.DEF_WAVE));
        o.put("frameRate", sp.getInt(Prefs.KEY_FPS, Prefs.DEF_FPS));
        o.put("overlay", sp.getInt(Prefs.KEY_OVERLAY, Prefs.DEF_OVERLAY));
        o.put("overlayName", Prefs.OVERLAY_LABELS[
                Prefs.clamp(sp.getInt(Prefs.KEY_OVERLAY, Prefs.DEF_OVERLAY), 0, Prefs.OVERLAY_LABELS.length - 1)]);
        o.put("overlayOpacity", sp.getInt(Prefs.KEY_OALPHA, Prefs.DEF_OALPHA));
        o.put("overlayZoom", sp.getInt(Prefs.KEY_OZOOM, Prefs.DEF_OZOOM));
        o.put("overlayRotation", sp.getInt(Prefs.KEY_OROT, Prefs.DEF_OROT));
        o.put("overlayBlur", sp.getInt(Prefs.KEY_OBLUR, Prefs.DEF_OBLUR));
        o.put("smokeThickness", sp.getInt(Prefs.KEY_AMT_SMOKE, Prefs.DEF_AMT));
        o.put("waterWaves", sp.getInt(Prefs.KEY_AMT_WATER, Prefs.DEF_AMT));
        o.put("energySparking", sp.getInt(Prefs.KEY_AMT_ENERGY, Prefs.DEF_AMT));
        o.put("tilt", sp.getInt(Prefs.KEY_TILT, 0));
        o.put("pictureResolution", sp.getInt(Prefs.KEY_RES, Prefs.DEF_RES));
        JSONObject battery = new JSONObject();
        battery.put("mode", sp.getInt(Prefs.KEY_BATT_MODE, Prefs.DEF_BATT_MODE));
        battery.put("level", sp.getInt(Prefs.KEY_BATT_LEVEL, Prefs.DEF_BATT_LEVEL));
        battery.put("frameRate", sp.getInt(Prefs.KEY_BATT_FPS, Prefs.DEF_BATT_FPS));
        battery.put("alsoBatterySaver", sp.getInt(Prefs.KEY_BATT_SAVER, 1) == 1);
        o.put("battery", battery);
        o.put("overlayWaterLight", sp.getInt(Prefs.KEY_CAUSTIC, 0));
        o.put("overlayRipple", sp.getInt(Prefs.KEY_RIPPLE, 0));
        o.put("customImageSwapDarkLight", sp.getInt(Prefs.KEY_CUSTOM_INVERT, 0) == 1);
        o.put("customImageWhite", sp.getInt(Prefs.KEY_CUSTOM_WHITE, 0) == 1);
        String tile = CustomTile.toBase64(context);
        if (tile != null) {
            o.put("customImagePng", tile);
        }
        o.put("blendCentreX", round(Prefs.readCrossX(sp)));
        o.put("blendCentreY", round(Prefs.readCrossY(sp)));
        JSONObject vig = new JSONObject();
        vig.put("colour", String.format(Locale.US, "#%06X", sp.getInt(Prefs.KEY_VIG_COLOUR, Prefs.DEF_VIG_COLOUR) & 0xFFFFFF));
        vig.put("opacity", sp.getInt(Prefs.KEY_VIG_ALPHA, Prefs.DEF_VIG_ALPHA));
        vig.put("fadeDistance", sp.getInt(Prefs.KEY_VIG_SIZE, Prefs.DEF_VIG_SIZE));
        o.put("vignette", vig);

        FadeLine f = Prefs.loadFade(sp);
        JSONObject fade = new JSONObject();
        fade.put("on", f.on);
        fade.put("lineStartX", round(f.ax));
        fade.put("lineStartY", round(f.ay));
        fade.put("lineEndX", round(f.bx));
        fade.put("lineEndY", round(f.by));
        fade.put("pullPointX", round(f.px));
        fade.put("pullPointY", round(f.py));
        fade.put("softness", sp.getInt(Prefs.KEY_FADE_SOFT, Prefs.DEF_FADE_SOFT));
        fade.put("gravity", sp.getInt(Prefs.KEY_FADE_PULL, Prefs.DEF_FADE_PULL));
        fade.put("swapSides", f.flip);
        o.put("fade", fade);

        JSONArray palettes = new JSONArray();
        for (Prefs.Palette p : Prefs.loadPalettes(sp)) {
            JSONObject po = new JSONObject();
            po.put("name", p.name);
            po.put("colourCount", p.count);
            po.put("colours", hexArray(p.colors));
            palettes.put(po);
        }
        o.put("palettes", palettes);
        return o.toString(2);
    }

    /** Parses the text and checks it is a Colour Wash settings file this version can read. */
    static JSONObject validate(String json) throws JSONException {
        JSONObject o = new JSONObject(json);
        if (!APP_ID.equals(o.optString("app"))) {
            throw new JSONException("This does not look like a Colour Wash settings file.");
        }
        if (o.optInt("version", 1) > VERSION) {
            throw new JSONException("This file was made by a newer version of Colour Wash.");
        }
        if (o.has("colours")) {
            parseColours(o.getJSONArray("colours"));
        }
        return o;
    }

    /**
     * Checks the file and, if it is fine, applies it. Saved palettes in the file are added to the
     * existing ones (a palette with the same name is replaced). Returns the number of palettes read.
     * Nothing is changed if the file is not valid.
     */
    static int apply(Context context, SharedPreferences sp, String json) throws JSONException {
        JSONObject o = validate(json);

        SharedPreferences.Editor e = sp.edit();
        if (o.has("colours")) {
            int[] colours = parseColours(o.getJSONArray("colours"));
            Prefs.putColours(e, colours, o.optInt("colourCount", Prefs.DEF_COLOURS));
        }
        putInt(e, o, "direction", Prefs.KEY_DIRECTION, 0, Prefs.DIRECTION_LABELS.length - 1);
        putInt(e, o, "speed", Prefs.KEY_SPEED, 0, 100);
        putInt(e, o, "detail", Prefs.KEY_BANDS, 0, 100);
        putInt(e, o, "waviness", Prefs.KEY_WAVE, 0, 100);
        putInt(e, o, "frameRate", Prefs.KEY_FPS, Prefs.MIN_FPS, Prefs.MAX_FPS);
        putInt(e, o, "overlay", Prefs.KEY_OVERLAY, 0, Prefs.OVERLAY_LABELS.length - 1);
        putInt(e, o, "overlayOpacity", Prefs.KEY_OALPHA, 0, 100);
        putInt(e, o, "overlayZoom", Prefs.KEY_OZOOM, 0, 100);

        putInt(e, o, "overlayRotation", Prefs.KEY_OROT, 0, 360);
        putInt(e, o, "overlayBlur", Prefs.KEY_OBLUR, 0, 100);
        putInt(e, o, "smokeThickness", Prefs.KEY_AMT_SMOKE, 0, 100);
        putInt(e, o, "waterWaves", Prefs.KEY_AMT_WATER, 0, 100);
        putInt(e, o, "energySparking", Prefs.KEY_AMT_ENERGY, 0, 100);
        putInt(e, o, "tilt", Prefs.KEY_TILT, 0, 100);
        putInt(e, o, "pictureResolution", Prefs.KEY_RES, Prefs.MIN_RES, 100);
        JSONObject battery = o.optJSONObject("battery");
        if (battery != null) {
            putInt(e, battery, "mode", Prefs.KEY_BATT_MODE, 0, 2);
            putInt(e, battery, "level", Prefs.KEY_BATT_LEVEL, 5, 50);
            putInt(e, battery, "frameRate", Prefs.KEY_BATT_FPS, Prefs.MIN_FPS, Prefs.MAX_FPS);
            if (battery.has("alsoBatterySaver")) {
                e.putInt(Prefs.KEY_BATT_SAVER, battery.optBoolean("alsoBatterySaver", true) ? 1 : 0);
            }
        }
        putInt(e, o, "overlayWaterLight", Prefs.KEY_CAUSTIC, 0, 100);
        putInt(e, o, "overlayRipple", Prefs.KEY_RIPPLE, 0, 100);
        if (o.has("customImageSwapDarkLight")) {
            e.putInt(Prefs.KEY_CUSTOM_INVERT, o.optBoolean("customImageSwapDarkLight") ? 1 : 0);
        }
        if (o.has("customImageWhite")) {
            e.putInt(Prefs.KEY_CUSTOM_WHITE, o.optBoolean("customImageWhite") ? 1 : 0);
        }
        String tile = o.optString("customImagePng", "");
        if (!tile.isEmpty()) {
            CustomTile.fromBase64(context, e, tile);
        }
        if (o.has("blendCentreX")) {
            e.putFloat(Prefs.KEY_CROSS_X, Math.max(Prefs.MIN_CROSS, Math.min(Prefs.MAX_CROSS, (float) o.optDouble("blendCentreX", 0.5))));
        }
        if (o.has("blendCentreY")) {
            e.putFloat(Prefs.KEY_CROSS_Y, Math.max(Prefs.MIN_CROSS, Math.min(Prefs.MAX_CROSS, (float) o.optDouble("blendCentreY", 0.5))));
        }
        JSONObject vig = o.optJSONObject("vignette");
        if (vig != null) {
            String vc = vig.optString("colour", "");
            if (!vc.isEmpty()) {
                try {
                    e.putInt(Prefs.KEY_VIG_COLOUR, Color.parseColor(vc) | 0xFF000000);
                } catch (IllegalArgumentException ignored) {
                    // keep the current colour
                }
            }
            putInt(e, vig, "opacity", Prefs.KEY_VIG_ALPHA, 0, 100);
            putInt(e, vig, "fadeDistance", Prefs.KEY_VIG_SIZE, 0, 100);
        }

        JSONObject fade = o.optJSONObject("fade");
        if (fade != null) {
            e.putInt(Prefs.KEY_FADE_ON, fade.optBoolean("on", false) ? 1 : 0);
            putFloat01(e, fade, "lineStartX", Prefs.KEY_FADE_AX);
            putFloat01(e, fade, "lineStartY", Prefs.KEY_FADE_AY);
            putFloat01(e, fade, "lineEndX", Prefs.KEY_FADE_BX);
            putFloat01(e, fade, "lineEndY", Prefs.KEY_FADE_BY);
            putFloat01(e, fade, "pullPointX", Prefs.KEY_FADE_PX);
            putFloat01(e, fade, "pullPointY", Prefs.KEY_FADE_PY);
            putInt(e, fade, "softness", Prefs.KEY_FADE_SOFT, 0, 100);
            putInt(e, fade, "gravity", Prefs.KEY_FADE_PULL, 0, 100);
            e.putInt(Prefs.KEY_FADE_FLIP, fade.optBoolean("swapSides", false) ? 1 : 0);
        }

        int read = 0;
        JSONArray arr = o.optJSONArray("palettes");
        if (arr != null) {
            List<Prefs.Palette> list = Prefs.loadPalettes(sp);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject po = arr.optJSONObject(i);
                if (po == null) {
                    continue;
                }
                String name = po.optString("name", "").trim();
                JSONArray cols = po.optJSONArray("colours");
                if (name.isEmpty() || cols == null) {
                    continue;
                }
                int[] c;
                try {
                    c = parseColours(cols);
                } catch (JSONException bad) {
                    continue;   // skip a damaged palette, keep the rest
                }
                if (Prefs.upsertPalette(list, new Prefs.Palette(name, po.optInt("colourCount", Prefs.DEF_COLOURS), c))) {
                    read++;
                }
            }
            // Stored through the same editor so everything lands at once.
            e.putString(Prefs.KEY_PALETTES, Prefs.palettesToJson(list));
        }
        e.apply();
        return read;
    }

    private static void putInt(SharedPreferences.Editor e, JSONObject o, String jsonKey, String prefKey,
                               int lo, int hi) {
        if (o.has(jsonKey)) {
            e.putInt(prefKey, Prefs.clamp(o.optInt(jsonKey), lo, hi));
        }
    }

    private static void putFloat01(SharedPreferences.Editor e, JSONObject o, String jsonKey, String prefKey) {
        if (o.has(jsonKey)) {
            e.putFloat(prefKey, Prefs.clamp01((float) o.optDouble(jsonKey, 0.5)));
        }
    }

    private static double round(float v) {
        return Math.round(v * 10000.0) / 10000.0;
    }

    private static JSONArray hexArray(int[] colours) {
        JSONArray a = new JSONArray();
        for (int c : colours) {
            a.put(String.format(Locale.US, "#%06X", c & 0xFFFFFF));
        }
        return a;
    }

    private static int[] parseColours(JSONArray a) throws JSONException {
        if (a.length() != Prefs.SLOTS) {
            throw new JSONException("Expected " + Prefs.SLOTS + " colours in the file.");
        }
        int[] c = new int[Prefs.SLOTS];
        for (int i = 0; i < Prefs.SLOTS; i++) {
            try {
                c[i] = Color.parseColor(a.getString(i)) | 0xFF000000;
            } catch (IllegalArgumentException bad) {
                throw new JSONException("Unreadable colour: " + a.getString(i));
            }
        }
        return c;
    }
}
