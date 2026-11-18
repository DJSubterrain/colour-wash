package com.example.colorwash;

import android.content.Context;
import android.content.SharedPreferences;

/** Setting keys, defaults, option tables and the snapshot the renderer reads. */
final class Prefs {
    private Prefs() {}

    static final String FILE = "colour_wash_prefs";

    /**
     * Colour order is top-left, top-right, bottom-right, bottom-left, i.e. clockwise round the
     * screen, so colours that are neighbours in this list are neighbours on screen.
     */
    static final String[] COLOR_KEYS = {"color0", "color1", "color2", "color3"};
    static final int[] DEFAULT_COLORS = {0xFFE2F200, 0xFFD928F9, 0xFF077CEA, 0xFFCDEFCE};

    static final String KEY_DIRECTION = "direction";
    static final String KEY_SPEED = "speed";
    static final String KEY_BANDS = "bands";
    static final String KEY_WAVE = "wave";
    static final String KEY_FPS = "fps";

    static final int DEF_DIRECTION = 0;
    static final int DEF_SPEED = 20;   // 0..100
    static final int DEF_BANDS = 20;   // 0..100 (20 = the blend fits on screen exactly once)
    static final int DEF_WAVE = 40;    // 0..100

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

    static final String[] PRESET_NAMES = {
            "Choose a preset…", "Classic (yellow, magenta, blue, mint)", "Sunset", "Ocean", "Aurora", "Candy", "Forest",
    };
    static final int[][] PRESETS = {
            null,
            DEFAULT_COLORS,
            {0xFFFF512F, 0xFFDD2476, 0xFF4A1A6B, 0xFFFFC371},
            {0xFF00C6FF, 0xFF0072FF, 0xFF0B1F4B, 0xFF00E5C3},
            {0xFF00F5A0, 0xFF00D9F5, 0xFF7B2FF7, 0xFF1B0B3B},
            {0xFFFF6FB5, 0xFFFFD36E, 0xFF7AE7FF, 0xFFB388FF},
            {0xFF1B5E20, 0xFF66BB6A, 0xFF004D40, 0xFFC0CA33},
    };

    static SharedPreferences get(Context context) {
        return context.getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }

    /** The settings converted into what the shader and frame pacing want. */
    static final class Snapshot {
        final int[] colors = new int[4];
        float kind;            // 0 linear flow, 1 circular, 2 radial
        float dirX;            // linear flow direction (right / up are positive)
        float dirY;
        float sign;
        float cyclesPerSecond;
        float scale;
        float warp;
        int fps;
    }

    static Snapshot load(SharedPreferences sp) {
        Snapshot s = new Snapshot();
        for (int i = 0; i < 4; i++) {
            s.colors[i] = sp.getInt(COLOR_KEYS[i], DEFAULT_COLORS[i]);
        }
        int d = sp.getInt(KEY_DIRECTION, DEF_DIRECTION);
        d = Math.max(0, Math.min(DIRECTION_LABELS.length - 1, d));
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
        s.cyclesPerSecond = sp.getInt(KEY_SPEED, DEF_SPEED) / 100f * 0.2f;   // 0 .. 0.2 cycles/s
        s.scale = 0.5f + sp.getInt(KEY_BANDS, DEF_BANDS) * 0.025f;           // 0.5 .. 3 repeats on screen
        s.warp = sp.getInt(KEY_WAVE, DEF_WAVE) / 100f;
        s.fps = Math.max(MIN_FPS, Math.min(MAX_FPS, sp.getInt(KEY_FPS, DEF_FPS)));
        return s;
    }
}
