package com.example.colorwash;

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
    static final int VERSION = 2;

    static String export(SharedPreferences sp) throws JSONException {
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
    static int apply(SharedPreferences sp, String json) throws JSONException {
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
