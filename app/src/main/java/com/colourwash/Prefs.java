package com.colourwash;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** Setting keys, defaults, option tables, saved palettes and the snapshot the renderer reads. */
final class Prefs {
    private Prefs() {}

    static final String FILE = "colour_wash_prefs";

    // ---- Colours --------------------------------------------------------------------------

    /**
     * Colours live in six fixed "slots" round the screen, clockwise from the top-left:
     * 0 top-left, 1 top-middle, 2 top-right, 3 bottom-right, 4 bottom-middle, 5 bottom-left.
     * The number of colours in use (2 to 6) decides which slots are active, and a colour keeps its
     * slot when the number changes. Inactive slots are filled in with blends of their neighbours.
     */
    static final int SLOTS = 6;
    static final int MIN_COLOURS = 2;
    static final int MAX_COLOURS = 6;
    static final int DEF_COLOURS = 4;

    static final String[] COLOR_KEYS = {"col0", "col1", "col2", "col3", "col4", "col5"};
    static final String KEY_COLOUR_COUNT = "ncol";
    static final String[] SLOT_NAMES = {
            "Top left", "Top middle", "Top right", "Bottom right", "Bottom middle", "Bottom left"};
    // The defaults reproduce the four-corner look (the middle slots are blends of their neighbours).
    static final int[] DEFAULT_COLORS = {
            0xFFE2F200, 0xFFDE8D7D, 0xFFD928F9, 0xFF077CEA, 0xFF6AB6DC, 0xFFCDEFCE};

    // Each count's active slots include the previous count's, so adding a colour never moves another one.
    private static final int[][] ACTIVE_SLOTS = {
            null, null,
            {0, 3},                  // 2: opposite corners (top-left, bottom-right)
            {0, 2, 3},               // 3: top-left, top-right, bottom-right
            {0, 2, 3, 5},            // 4: the four corners
            {0, 2, 3, 4, 5},         // 5: plus bottom-middle
            {0, 1, 2, 3, 4, 5},      // 6: plus top-middle
    };

    static boolean isActive(int slot, int count) {
        for (int s : ACTIVE_SLOTS[clampCount(count)]) {
            if (s == slot) {
                return true;
            }
        }
        return false;
    }

    static int clampCount(int n) {
        return Math.max(MIN_COLOURS, Math.min(MAX_COLOURS, n));
    }

    static int mixColours(int a, int b) {
        return Color.rgb((Color.red(a) + Color.red(b) + 1) / 2,
                (Color.green(a) + Color.green(b) + 1) / 2,
                (Color.blue(a) + Color.blue(b) + 1) / 2);
    }

    /**
     * Returns all six slot colours, with the unused slots filled in from the active ones.
     * The rules are chosen so that turning an unused slot into an active one, with the colour it was
     * showing, changes nothing else on screen.
     */
    static int[] expand(int[] six, int count) {
        int[] s = six.clone();
        switch (clampCount(count)) {
            case 2:
                s[2] = mixColours(s[0], s[3]);
                s[5] = s[2];
                s[1] = mixColours(s[0], s[2]);
                s[4] = mixColours(s[5], s[3]);
                break;
            case 3:
                s[5] = mixColours(s[0], s[3]);
                s[1] = mixColours(s[0], s[2]);
                s[4] = mixColours(s[3], s[5]);
                break;
            case 4:
                s[1] = mixColours(s[0], s[2]);
                s[4] = mixColours(s[3], s[5]);
                break;
            case 5:
                s[1] = mixColours(s[0], s[2]);
                break;
            default:
                break;
        }
        return s;
    }

    static int[] readColours(SharedPreferences sp) {
        int[] c = new int[SLOTS];
        for (int i = 0; i < SLOTS; i++) {
            c[i] = sp.getInt(COLOR_KEYS[i], DEFAULT_COLORS[i]);
        }
        return c;
    }

    static int readCount(SharedPreferences sp) {
        return clampCount(sp.getInt(KEY_COLOUR_COUNT, DEF_COLOURS));
    }

    static void putColours(SharedPreferences.Editor e, int[] six, int count) {
        for (int i = 0; i < SLOTS; i++) {
            e.putInt(COLOR_KEYS[i], six[i]);
        }
        e.putInt(KEY_COLOUR_COUNT, clampCount(count));
    }

    // ---- Presets --------------------------------------------------------------------------

    static final String[] PRESET_NAMES = {
            "Choose a preset…", "Classic (yellow, magenta, blue, mint)", "Sunset", "Ocean", "Aurora",
            "Candy", "Forest", "Christmas (6 colours)", "Halloween (6 colours)",
            "Peach and sky (2 colours)", "Tropical (3 colours)",
    };
    // Only the slots that are active for the preset's colour count need a value; the rest are filled in.
    static final int[][] PRESETS = {
            null,
            DEFAULT_COLORS,
            {0xFFFF512F, 0xFFEE3A52, 0xFFDD2476, 0xFF4A1A6B, 0xFFA46E6E, 0xFFFFC371},
            {0xFF00C6FF, 0xFF009CFF, 0xFF0072FF, 0xFF0B1F4B, 0xFF058287, 0xFF00E5C3},
            {0xFF00F5A0, 0xFF00E7CA, 0xFF00D9F5, 0xFF7B2FF7, 0xFF4B1D99, 0xFF1B0B3B},
            {0xFFFF6FB5, 0xFFFFA191, 0xFFFFD36E, 0xFF7AE7FF, 0xFF96B7FF, 0xFFB388FF},
            {0xFF1B5E20, 0xFF408C45, 0xFF66BB6A, 0xFF004D40, 0xFF608B39, 0xFFC0CA33},
            {0xFFC62828, 0xFFF5F5F5, 0xFF2E7D32, 0xFFC62828, 0xFFFFD54F, 0xFF2E7D32},
            {0xFFFF6D00, 0xFFFF9100, 0xFF4A148C, 0xFF120B1E, 0xFF7B1FA2, 0xFFFF6D00},
            {0xFFFF9A9E, 0, 0, 0xFF6A8CFF, 0, 0},
            {0xFFFF5E62, 0, 0xFFFFC371, 0xFF00C9B7, 0, 0},
    };
    static final int[] PRESET_COUNTS = {0, 4, 4, 4, 4, 4, 4, 6, 6, 2, 3};

    // ---- Pattern, speed and so on ---------------------------------------------------------

    static final String KEY_DIRECTION = "direction";
    static final String KEY_SPEED = "speed";
    static final String KEY_BANDS = "bands";
    static final String KEY_WAVE = "wave";
    static final String KEY_FPS = "fps";
    static final String KEY_OVERLAY = "overlay";
    static final String KEY_OALPHA = "overlay_alpha";
    static final String KEY_OZOOM = "overlay_zoom";
    static final String KEY_PALETTES = "palettes";
    static final String KEY_FADE_ON = "fade_on";
    static final String KEY_FADE_AX = "fade_ax";
    static final String KEY_FADE_AY = "fade_ay";
    static final String KEY_FADE_BX = "fade_bx";
    static final String KEY_FADE_BY = "fade_by";
    static final String KEY_FADE_PX = "fade_px";
    static final String KEY_FADE_PY = "fade_py";
    static final String KEY_FADE_SOFT = "fade_soft";
    static final String KEY_FADE_PULL = "fade_pull";
    static final String KEY_FADE_FLIP = "fade_flip";

    static final String KEY_OROT = "overlay_rot";          // degrees 0..359
    static final String KEY_OBLUR = "overlay_blur";        // 0..100
    static final String KEY_RIPPLE = "overlay_ripple";     // 0..100, pattern wobbles like seen through water
    static final String KEY_AMT_SMOKE = "amt_smoke";       // 0..100: how thick the smoke is
    static final String KEY_AMT_WATER = "amt_water";       // 0..100: how many waves the water has
    static final String KEY_AMT_ENERGY = "amt_energy";     // 0..100: how much the energy sparks
    static final int DEF_AMT = 50;
    static final int OVERLAY_WATER = 2, OVERLAY_SMOKE = 12, OVERLAY_ENERGY = 13;
    static final String KEY_TILT = "tilt";                 // 0..100, 0 = off
    static final String KEY_PREVIEW = "ui_preview";        // 0..100, size of the live preview (0 = hidden)
    static final int DEF_PREVIEW = 35;
    static final String KEY_BATT_MODE = "batt_mode";       // 0 off, 1 lower the frame rate, 2 pause
    static final String KEY_BATT_LEVEL = "batt_level";     // percent at or below which to save battery
    static final String KEY_BATT_FPS = "batt_fps";         // frame rate cap while saving
    static final String KEY_BATT_SAVER = "batt_saver";     // 1 = also when Android's Battery Saver is on
    static final int DEF_BATT_MODE = 0;
    static final int DEF_BATT_LEVEL = 20;
    static final int DEF_BATT_FPS = 10;
    static final String KEY_RES = "resolution";            // 25..100 per cent of the screen's pixels that are drawn
    static final int DEF_RES = 100;
    static final String KEY_RES_BLOCKED = "resolution_blocked";   // set when this Android version refuses a fixed wallpaper size
    static final int MIN_RES = 25;
    static final String KEY_CAUSTIC = "overlay_caustic";   // 0..100, water light over any overlay
    static final String KEY_CUSTOM_VER = "custom_ver";     // changes whenever the user's tile image changes
    static final String KEY_CUSTOM_INVERT = "custom_invert";
    static final String KEY_CUSTOM_WHITE = "custom_white";
    static final String KEY_CROSS_X = "cross_x";
    static final String KEY_CROSS_Y = "cross_y";
    static final String KEY_VIG_COLOUR = "vig_colour";
    static final String KEY_VIG_ALPHA = "vig_alpha";       // 0..100, 0 = off
    static final String KEY_VIG_SIZE = "vig_size";         // 0..100

    static final int DEF_OROT = 0;
    static final int DEF_OBLUR = 0;
    static final int DEF_VIG_COLOUR = 0xFF000000;
    static final int DEF_VIG_ALPHA = 0;
    static final int DEF_VIG_SIZE = 50;
    static final float MIN_CROSS = 0.1f, MAX_CROSS = 0.9f;

    static final int DEF_FADE_SOFT = 50;   // 0..100
    static final int DEF_FADE_PULL = 60;   // 0..100
    // Where a newly switched-on fade line starts: across the middle of the screen.
    static final float DEF_FADE_AX = 0.15f, DEF_FADE_AY = 0.5f, DEF_FADE_BX = 0.85f, DEF_FADE_BY = 0.5f;

    static final int DEF_DIRECTION = 0;
    static final int DEF_SPEED = 20;   // 0..100
    static final int DEF_BANDS = 20;   // 0..100 (20 = the blend fits on screen exactly once)
    static final int DEF_WAVE = 40;    // 0..100
    static final int DEF_OVERLAY = 0;
    static final int DEF_OALPHA = 45;  // percent
    static final int DEF_OZOOM = 40;   // 0..100

    static final int MIN_FPS = 5;
    static final int MAX_FPS = 60;
    static final int DEF_FPS = 30;

    /**
     * Each entry maps to a pattern (DIRECTION_MODE) and a travel sign (DIRECTION_SIGN).
     * Modes: 0 horizontal, 1 vertical, 2 diagonal "/", 3 diagonal "\", 4 circular, 5 radial.
     * Sign +1 means the colours travel right, up, towards top-right, towards bottom-right,
     * counter-clockwise, or outwards.
     */
    static final String[] DIRECTION_LABELS = {
            "Horizontal – left to right",
            "Horizontal – right to left",
            "Vertical – bottom to top",
            "Vertical – top to bottom",
            "Diagonal – towards top right",
            "Diagonal – towards bottom left",
            "Diagonal – towards bottom right",
            "Diagonal – towards top left",
            "Circular – clockwise",
            "Circular – counter-clockwise",
            "Radial – inside out",
            "Radial – outside in",
    };
    static final int[] DIRECTION_MODE = {0, 0, 1, 1, 2, 2, 3, 3, 4, 4, 5, 5};
    static final int[] DIRECTION_SIGN = {1, -1, 1, -1, 1, -1, 1, -1, -1, 1, 1, -1};

    /** Index is what the shader's u_overlay expects. */
    static final String[] OVERLAY_LABELS = {
            "None",
            "Frosted glass",
            "Water",
            "Christmas trees",
            "Pumpkins",
            "Snowflakes",
            "Hearts",
            "Stars",
            "Bubbles",
            "Honeycomb",
            "Harlequin diamonds",
            "My own image",
            "Smoke",
            "Energy",
    };
    static final int OVERLAY_CUSTOM = 11;

    /**
     * The order the overlays are listed in the settings: None first, then alphabetical, with the
     * user's own image last. The stored value is still the index into OVERLAY_LABELS (that is what the
     * shader uses), so the list can be reordered without changing anyone's saved settings.
     */
    static final int[] OVERLAY_ORDER = {0, 8, 3, 13, 1, 10, 6, 9, 4, 12, 5, 7, 2, 11};

    static int overlayPosition(int overlayIndex) {
        for (int i = 0; i < OVERLAY_ORDER.length; i++) {
            if (OVERLAY_ORDER[i] == overlayIndex) {
                return i;
            }
        }
        return 0;
    }

    static SharedPreferences get(Context context) {
        return context.getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }

    static int clamp(int v, int lo, int hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    /** Puts every setting back to its default, but keeps the user's saved palettes. */
    static void resetSettings(SharedPreferences sp) {
        SharedPreferences.Editor e = sp.edit();
        for (String key : new ArrayList<>(sp.getAll().keySet())) {
            if (!KEY_PALETTES.equals(key)) {
                e.remove(key);
            }
        }
        e.apply();
    }

    // ---- Saved palettes -------------------------------------------------------------------

    static final int MAX_PALETTES = 100;

    static final class Palette {
        final String name;
        final int count;
        final int[] colors;   // all six slots

        Palette(String name, int count, int[] colors) {
            this.name = name;
            this.count = clampCount(count);
            this.colors = colors.clone();
        }
    }

    static List<Palette> loadPalettes(SharedPreferences sp) {
        List<Palette> list = new ArrayList<>();
        try {
            JSONArray arr = new JSONArray(sp.getString(KEY_PALETTES, "[]"));
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                JSONArray cols = o.getJSONArray("colors");
                if (cols.length() != SLOTS) {
                    continue;
                }
                int[] c = new int[SLOTS];
                for (int k = 0; k < SLOTS; k++) {
                    c[k] = cols.getInt(k);
                }
                list.add(new Palette(o.getString("name"), o.optInt("count", DEF_COLOURS), c));
            }
        } catch (JSONException e) {
            // Corrupt data: start with what we managed to read.
        }
        return list;
    }

    static String palettesToJson(List<Palette> list) {
        JSONArray arr = new JSONArray();
        try {
            for (Palette p : list) {
                JSONObject o = new JSONObject();
                o.put("name", p.name);
                o.put("count", p.count);
                JSONArray cols = new JSONArray();
                for (int c : p.colors) {
                    cols.put(c);
                }
                o.put("colors", cols);
                arr.put(o);
            }
        } catch (JSONException e) {
            return "[]";
        }
        return arr.toString();
    }

    static void savePalettes(SharedPreferences sp, List<Palette> list) {
        sp.edit().putString(KEY_PALETTES, palettesToJson(list)).apply();
    }

    /** Adds the palette, replacing one with the same name (ignoring case). Returns false if the list is full. */
    static boolean upsertPalette(List<Palette> list, Palette p) {
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i).name.equalsIgnoreCase(p.name)) {
                list.set(i, p);
                return true;
            }
        }
        if (list.size() >= MAX_PALETTES) {
            return false;
        }
        list.add(p);
        return true;
    }

    // ---- The fade line --------------------------------------------------------------------

    static float clamp01(float v) {
        return Math.max(0f, Math.min(1f, v));
    }

    static FadeLine loadFade(SharedPreferences sp) {
        float ax = clamp01(sp.getFloat(KEY_FADE_AX, DEF_FADE_AX));
        float ay = clamp01(sp.getFloat(KEY_FADE_AY, DEF_FADE_AY));
        float bx = clamp01(sp.getFloat(KEY_FADE_BX, DEF_FADE_BX));
        float by = clamp01(sp.getFloat(KEY_FADE_BY, DEF_FADE_BY));
        float px = clamp01(sp.getFloat(KEY_FADE_PX, (ax + bx) / 2f));
        float py = clamp01(sp.getFloat(KEY_FADE_PY, (ay + by) / 2f));
        return new FadeLine(
                sp.getInt(KEY_FADE_ON, 0) == 1,
                ax, ay, bx, by, px, py,
                clamp(sp.getInt(KEY_FADE_SOFT, DEF_FADE_SOFT), 0, 100) / 100f,
                clamp(sp.getInt(KEY_FADE_PULL, DEF_FADE_PULL), 0, 100) / 100f,
                sp.getInt(KEY_FADE_FLIP, 0) == 1);
    }

    static float readCrossX(SharedPreferences sp) {
        return Math.max(MIN_CROSS, Math.min(MAX_CROSS, sp.getFloat(KEY_CROSS_X, 0.5f)));
    }

    static float readCrossY(SharedPreferences sp) {
        return Math.max(MIN_CROSS, Math.min(MAX_CROSS, sp.getFloat(KEY_CROSS_Y, 0.5f)));
    }

    /** Fraction (0..1) of the vignette at (x, y), both 0..1 across the screen. Same maths as the shader. */
    static float vignetteWeight(float x, float y, float size) {
        float qx = Math.abs(x - 0.5f) * 2f;
        float qy = Math.abs(y - 0.5f) * 2f;
        float r = (float) Math.pow(qx * qx * qx + qy * qy * qy, 1.0 / 3.0);
        float lo = 1f - size;
        float t = Math.max(0f, Math.min(1f, (r - lo) / Math.max(1e-4f, 1f - lo)));
        return t * t * (3f - 2f * t);
    }

    /** Slider 0..100 to the shader's fade distance (never exactly 0, which would draw nothing). */
    static float vignetteSize(int slider) {
        return 0.05f + 0.95f * clamp(slider, 0, 100) / 100f;
    }

    // ---- What the renderer reads ----------------------------------------------------------

    /** The settings converted into what the shader and frame pacing want. */
    static final class Snapshot {
        final int[] colors = new int[SLOTS];   // all six slots, already filled in
        float kind;            // 0 linear flow, 1 circular, 2 radial
        float dirX;            // linear flow direction (right / up are positive)
        float dirY;
        float sign;
        float cyclesPerSecond;
        float scale;
        float warp;
        int fps;
        float overlay;         // index into OVERLAY_LABELS
        float overlayAlpha;    // 0..1
        float overlayDensity;  // cells per screen height
        FadeLine fade;         // where the overlay fades out
        float overlayRot;      // radians
        float overlayBlur;     // 0..1
        float caustic;        // 0..1
        float resolution = 1f; // fraction of the screen's width and height that is drawn (then stretched)
        float tilt;           // 0..1 how strongly the phone's tilt moves the layers
        float amount = 0.5f;   // the chosen overlay's own amount (smoke / water / energy), 0..1
        float ripple;         // 0..1
        long customVersion;
        float customInvert;    // 0 or 1
        float customWhite;     // 0 or 1
        float crossX = 0.5f;
        float crossY = 0.5f;
        float vigR, vigG, vigB;
        float vigAlpha;        // 0..1
        float vigSize;         // 0..1
    }

    static Snapshot load(SharedPreferences sp) {
        Snapshot s = new Snapshot();
        int[] expanded = expand(readColours(sp), readCount(sp));
        System.arraycopy(expanded, 0, s.colors, 0, SLOTS);

        int d = clamp(sp.getInt(KEY_DIRECTION, DEF_DIRECTION), 0, DIRECTION_LABELS.length - 1);
        float sign = DIRECTION_SIGN[d];
        s.sign = sign;
        switch (DIRECTION_MODE[d]) {
            case 0:
                s.kind = 0;
                s.dirX = sign;
                s.dirY = 0;
                break;
            case 1:
                s.kind = 0;
                s.dirX = 0;
                s.dirY = sign;
                break;
            case 2:
                s.kind = 0;
                s.dirX = sign;
                s.dirY = sign;
                break;
            case 3:
                s.kind = 0;
                s.dirX = sign;
                s.dirY = -sign;
                break;
            case 4:
                s.kind = 1;
                break;
            default:
                s.kind = 2;
                break;
        }
        s.cyclesPerSecond = clamp(sp.getInt(KEY_SPEED, DEF_SPEED), 0, 100) / 100f * 0.2f;   // 0 .. 0.2 cycles/s
        s.scale = 0.5f + clamp(sp.getInt(KEY_BANDS, DEF_BANDS), 0, 100) * 0.025f;            // 0.5 .. 3 repeats
        s.warp = clamp(sp.getInt(KEY_WAVE, DEF_WAVE), 0, 100) / 100f;
        s.fps = clamp(sp.getInt(KEY_FPS, DEF_FPS), MIN_FPS, MAX_FPS);

        s.overlay = clamp(sp.getInt(KEY_OVERLAY, DEF_OVERLAY), 0, OVERLAY_LABELS.length - 1);
        s.overlayAlpha = clamp(sp.getInt(KEY_OALPHA, DEF_OALPHA), 0, 100) / 100f;
        int zoom = clamp(sp.getInt(KEY_OZOOM, DEF_OZOOM), 0, 100);
        // Zoom 0 = 36 pieces down the screen, zoom 100 = about 3.
        s.overlayDensity = (float) (36.0 * Math.pow(0.08, zoom / 100.0));
        s.fade = loadFade(sp);
        s.overlayRot = (float) Math.toRadians(clamp(sp.getInt(KEY_OROT, DEF_OROT), 0, 360));
        s.overlayBlur = clamp(sp.getInt(KEY_OBLUR, DEF_OBLUR), 0, 100) / 100f;
        s.ripple = clamp(sp.getInt(KEY_RIPPLE, 0), 0, 100) / 100f;
        int amtPct = DEF_AMT;
        int ov = (int) s.overlay;
        if (ov == OVERLAY_SMOKE) {
            amtPct = sp.getInt(KEY_AMT_SMOKE, DEF_AMT);
        } else if (ov == OVERLAY_WATER) {
            amtPct = sp.getInt(KEY_AMT_WATER, DEF_AMT);
        } else if (ov == OVERLAY_ENERGY) {
            amtPct = sp.getInt(KEY_AMT_ENERGY, DEF_AMT);
        }
        s.amount = clamp(amtPct, 0, 100) / 100f;
        s.resolution = clamp(sp.getInt(KEY_RES, DEF_RES), MIN_RES, 100) / 100f;
        s.tilt = clamp(sp.getInt(KEY_TILT, 0), 0, 100) / 100f;
        s.caustic = clamp(sp.getInt(KEY_CAUSTIC, 0), 0, 100) / 100f;
        s.customVersion = sp.getLong(KEY_CUSTOM_VER, 0L);
        s.customInvert = sp.getInt(KEY_CUSTOM_INVERT, 0) == 1 ? 1f : 0f;
        s.customWhite = sp.getInt(KEY_CUSTOM_WHITE, 0) == 1 ? 1f : 0f;
        s.crossX = readCrossX(sp);
        s.crossY = readCrossY(sp);
        int vc = sp.getInt(KEY_VIG_COLOUR, DEF_VIG_COLOUR);
        s.vigR = Color.red(vc) / 255f;
        s.vigG = Color.green(vc) / 255f;
        s.vigB = Color.blue(vc) / 255f;
        s.vigAlpha = clamp(sp.getInt(KEY_VIG_ALPHA, DEF_VIG_ALPHA), 0, 100) / 100f;
        s.vigSize = vignetteSize(sp.getInt(KEY_VIG_SIZE, DEF_VIG_SIZE));
        return s;
    }
}
