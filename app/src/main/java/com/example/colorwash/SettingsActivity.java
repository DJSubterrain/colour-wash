package com.example.colorwash;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.WallpaperManager;
import android.content.ActivityNotFoundException;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Spinner;
import android.widget.TextView;

import java.util.Random;

/** Launcher screen and the wallpaper's settings page. Built in code to avoid any layout/AppCompat dependencies. */
public class SettingsActivity extends Activity {

    private SharedPreferences prefs;
    private final GradientDrawable[] swatchBg = new GradientDrawable[4];
    private BlendView blend;
    private Spinner directionSpinner;
    private Spinner presetSpinner;
    private SeekBar speedBar;
    private SeekBar bandsBar;
    private SeekBar waveBar;
    private SeekBar fpsBar;
    private TextView fpsHeading;
    private TextView fpsNote;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = Prefs.get(this);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), dp(16), dp(16), dp(32));
        ScrollView scroll = new ScrollView(this);
        scroll.addView(root, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        setContentView(scroll);

        // --- Set wallpaper
        Button apply = new Button(this);
        apply.setText(R.string.set_wallpaper);
        apply.setOnClickListener(v -> openWallpaperPreview());
        root.addView(apply, matchWrap());
        addNote(root, getString(R.string.set_wallpaper_hint));

        // --- Colours: a live preview of the blend with a colour dot in each corner
        addHeading(root, getString(R.string.colours_heading));
        FrameLayout corners = new FrameLayout(this);
        blend = new BlendView(this, prefs);
        corners.addView(blend, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        // Top-left, top-right, bottom-right, bottom-left (same order as the stored colours).
        int[] gravities = {
                Gravity.TOP | Gravity.START,
                Gravity.TOP | Gravity.END,
                Gravity.BOTTOM | Gravity.END,
                Gravity.BOTTOM | Gravity.START,
        };
        for (int i = 0; i < 4; i++) {
            final int index = i;
            View swatch = new View(this);
            GradientDrawable bg = new GradientDrawable();
            bg.setShape(GradientDrawable.OVAL);
            bg.setStroke(dp(3), 0xFFFFFFFF);
            swatch.setBackground(bg);
            swatch.setOnClickListener(v -> showColorDialog(index));
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(dp(52), dp(52), gravities[i]);
            lp.setMargins(dp(12), dp(12), dp(12), dp(12));
            corners.addView(swatch, lp);
            swatchBg[i] = bg;
        }
        root.addView(corners, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(220)));
        addNote(root, getString(R.string.colours_hint));

        LinearLayout buttons = new LinearLayout(this);
        buttons.setOrientation(LinearLayout.HORIZONTAL);
        presetSpinner = new Spinner(this);
        ArrayAdapter<String> presetAdapter = new ArrayAdapter<>(
                this, android.R.layout.simple_spinner_item, Prefs.PRESET_NAMES);
        presetAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        presetSpinner.setAdapter(presetAdapter);
        presetSpinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                if (position > 0) {
                    SharedPreferences.Editor e = prefs.edit();
                    for (int i = 0; i < 4; i++) {
                        e.putInt(Prefs.COLOR_KEYS[i], Prefs.PRESETS[position][i]);
                    }
                    e.apply();
                    refreshUi();
                    presetSpinner.setSelection(0);
                }
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {
            }
        });
        buttons.addView(presetSpinner, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        Button random = new Button(this);
        random.setText(R.string.random_colours);
        random.setOnClickListener(v -> randomiseColours());
        buttons.addView(random, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(buttons, matchWrap());

        // --- Pattern and direction
        addHeading(root, getString(R.string.direction_heading));
        directionSpinner = new Spinner(this);
        ArrayAdapter<String> dirAdapter = new ArrayAdapter<>(
                this, android.R.layout.simple_spinner_item, Prefs.DIRECTION_LABELS);
        dirAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        directionSpinner.setAdapter(dirAdapter);
        directionSpinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                if (position != prefs.getInt(Prefs.KEY_DIRECTION, Prefs.DEF_DIRECTION)) {
                    prefs.edit().putInt(Prefs.KEY_DIRECTION, position).apply();
                }
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {
            }
        });
        root.addView(directionSpinner, matchWrap());

        // --- Sliders
        addHeading(root, getString(R.string.speed_heading));
        speedBar = addSlider(root, Prefs.KEY_SPEED);
        addHeading(root, getString(R.string.bands_heading));
        bandsBar = addSlider(root, Prefs.KEY_BANDS);
        addHeading(root, getString(R.string.wave_heading));
        waveBar = addSlider(root, Prefs.KEY_WAVE);

        // --- Frame rate, with a live battery note
        fpsHeading = addHeading(root, "");
        fpsBar = new SeekBar(this);
        fpsBar.setMax(Prefs.MAX_FPS - Prefs.MIN_FPS);
        fpsBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                int fps = progress + Prefs.MIN_FPS;
                updateFpsText(fps);
                if (fromUser) {
                    prefs.edit().putInt(Prefs.KEY_FPS, fps).apply();
                }
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {
            }
        });
        root.addView(fpsBar, matchWrap());
        fpsNote = addNote(root, "");
        addNote(root, getString(R.string.fps_footer));

        // --- Reset
        Button reset = new Button(this);
        reset.setText(R.string.reset_all);
        reset.setOnClickListener(v -> {
            prefs.edit().clear().apply();
            refreshUi();
        });
        LinearLayout.LayoutParams resetLp = matchWrap();
        resetLp.setMargins(0, dp(20), 0, 0);
        root.addView(reset, resetLp);

        refreshUi();
    }

    /** Pushes the stored settings back into every widget. */
    private void refreshUi() {
        for (int i = 0; i < 4; i++) {
            swatchBg[i].setColor(prefs.getInt(Prefs.COLOR_KEYS[i], Prefs.DEFAULT_COLORS[i]));
        }
        blend.invalidate();
        directionSpinner.setSelection(prefs.getInt(Prefs.KEY_DIRECTION, Prefs.DEF_DIRECTION));
        speedBar.setProgress(prefs.getInt(Prefs.KEY_SPEED, Prefs.DEF_SPEED));
        bandsBar.setProgress(prefs.getInt(Prefs.KEY_BANDS, Prefs.DEF_BANDS));
        waveBar.setProgress(prefs.getInt(Prefs.KEY_WAVE, Prefs.DEF_WAVE));
        int fps = Math.max(Prefs.MIN_FPS, Math.min(Prefs.MAX_FPS, prefs.getInt(Prefs.KEY_FPS, Prefs.DEF_FPS)));
        fpsBar.setProgress(fps - Prefs.MIN_FPS);
        updateFpsText(fps);
    }

    private void updateFpsText(int fps) {
        int percent = Math.round(fps * 100f / Prefs.MAX_FPS);
        int note;
        if (fps <= 10) {
            note = R.string.fps_note_lowest;
        } else if (fps <= 20) {
            note = R.string.fps_note_low;
        } else if (fps <= 30) {
            note = R.string.fps_note_balanced;
        } else if (fps <= 45) {
            note = R.string.fps_note_high;
        } else {
            note = R.string.fps_note_max;
        }
        fpsHeading.setText(getString(R.string.fps_heading, fps));
        fpsNote.setText(getString(note, percent));
    }

    private void openWallpaperPreview() {
        Intent intent = new Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER);
        intent.putExtra(WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT,
                new ComponentName(this, WashWallpaperService.class));
        try {
            startActivity(intent);
        } catch (ActivityNotFoundException e) {
            try {
                startActivity(new Intent(WallpaperManager.ACTION_LIVE_WALLPAPER_CHOOSER));
            } catch (ActivityNotFoundException ignored) {
                // Nothing on this device can show live wallpapers.
            }
        }
    }

    private void randomiseColours() {
        Random random = new Random();
        float baseHue = random.nextFloat() * 360f;
        SharedPreferences.Editor e = prefs.edit();
        for (int i = 0; i < 4; i++) {
            float hue = (baseHue + i * 90f + (random.nextFloat() - 0.5f) * 50f + 360f) % 360f;
            float sat = 0.55f + random.nextFloat() * 0.40f;
            float val = 0.85f + random.nextFloat() * 0.15f;
            e.putInt(Prefs.COLOR_KEYS[i], Color.HSVToColor(new float[]{hue, sat, val}));
        }
        e.apply();
        refreshUi();
    }

    // ---- Colour picker dialog ---------------------------------------------------------------

    private void showColorDialog(final int index) {
        final String key = Prefs.COLOR_KEYS[index];
        final float[] hsv = new float[3];
        Color.colorToHSV(prefs.getInt(key, Prefs.DEFAULT_COLORS[index]), hsv);

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(12), dp(20), 0);

        final View preview = new View(this);
        box.addView(preview, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(56)));

        final EditText hex = new EditText(this);
        hex.setHint(R.string.hex_hint);
        hex.setSingleLine(true);
        hex.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        hex.setFilters(new InputFilter[]{new InputFilter.LengthFilter(7)});
        box.addView(hex, matchWrap());

        final SeekBar hue = addDialogSlider(box, getString(R.string.hue), 360, Math.round(hsv[0]));
        final SeekBar sat = addDialogSlider(box, getString(R.string.saturation), 100, Math.round(hsv[1] * 100f));
        final SeekBar val = addDialogSlider(box, getString(R.string.brightness), 100, Math.round(hsv[2] * 100f));

        final boolean[] busy = {false};

        // Initial values.
        preview.setBackgroundColor(Color.HSVToColor(hsv));
        busy[0] = true;
        hex.setText(String.format("#%06X", Color.HSVToColor(hsv) & 0xFFFFFF));
        busy[0] = false;

        SeekBar.OnSeekBarChangeListener sliders = new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (!fromUser) {
                    return;
                }
                hsv[0] = Math.min(359.9f, hue.getProgress());
                hsv[1] = sat.getProgress() / 100f;
                hsv[2] = val.getProgress() / 100f;
                int c = Color.HSVToColor(hsv);
                preview.setBackgroundColor(c);
                busy[0] = true;
                hex.setText(String.format("#%06X", c & 0xFFFFFF));
                busy[0] = false;
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {
            }
        };
        hue.setOnSeekBarChangeListener(sliders);
        sat.setOnSeekBarChangeListener(sliders);
        val.setOnSeekBarChangeListener(sliders);

        hex.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable e) {
                if (busy[0]) {
                    return;
                }
                String text = e.toString().trim();
                if (!text.startsWith("#")) {
                    text = "#" + text;
                }
                if (text.length() != 7) {
                    return;
                }
                try {
                    int c = Color.parseColor(text);
                    Color.colorToHSV(c, hsv);
                    preview.setBackgroundColor(Color.HSVToColor(hsv));
                    // Slider updates come from code (fromUser == false), so they don't loop back.
                    hue.setProgress(Math.round(hsv[0]));
                    sat.setProgress(Math.round(hsv[1] * 100f));
                    val.setProgress(Math.round(hsv[2] * 100f));
                } catch (IllegalArgumentException ignored) {
                    // Not a valid colour yet; keep the last good one.
                }
            }
        });

        new AlertDialog.Builder(this)
                .setTitle(getString(R.string.colour_n, index + 1))
                .setView(box)
                .setPositiveButton(android.R.string.ok, (d, w) -> {
                    prefs.edit().putInt(key, Color.HSVToColor(hsv)).apply();
                    refreshUi();
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private SeekBar addDialogSlider(LinearLayout parent, String label, int max, int progress) {
        TextView t = new TextView(this);
        t.setText(label);
        t.setPadding(0, dp(12), 0, 0);
        parent.addView(t, matchWrap());
        SeekBar bar = new SeekBar(this);
        bar.setMax(max);
        bar.setProgress(progress);
        parent.addView(bar, matchWrap());
        return bar;
    }

    // ---- Small UI helpers --------------------------------------------------------------------

    private SeekBar addSlider(LinearLayout root, final String key) {
        SeekBar bar = new SeekBar(this);
        bar.setMax(100);
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (fromUser) {
                    prefs.edit().putInt(key, progress).apply();
                }
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {
            }
        });
        root.addView(bar, matchWrap());
        return bar;
    }

    private TextView addHeading(LinearLayout root, String text) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(16);
        t.setTypeface(null, Typeface.BOLD);
        t.setPadding(0, dp(20), 0, dp(6));
        root.addView(t, matchWrap());
        return t;
    }

    private TextView addNote(LinearLayout root, String text) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(13);
        t.setAlpha(0.7f);
        t.setPadding(0, dp(6), 0, dp(6));
        root.addView(t, matchWrap());
        return t;
    }

    private LinearLayout.LayoutParams matchWrap() {
        return new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    /** Shows the four-corner blend: top-left, top-right, bottom-right, bottom-left. */
    private static final class BlendView extends View {
        private static final int N = 32;
        private final SharedPreferences prefs;
        private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
        private final Path clip = new Path();
        private final RectF rect = new RectF();
        private final Bitmap bitmap = Bitmap.createBitmap(N, N, Bitmap.Config.ARGB_8888);
        private final int[] pixels = new int[N * N];

        BlendView(Context context, SharedPreferences prefs) {
            super(context);
            this.prefs = prefs;
        }

        @Override
        protected void onDraw(Canvas canvas) {
            int tl = prefs.getInt(Prefs.COLOR_KEYS[0], Prefs.DEFAULT_COLORS[0]);
            int tr = prefs.getInt(Prefs.COLOR_KEYS[1], Prefs.DEFAULT_COLORS[1]);
            int br = prefs.getInt(Prefs.COLOR_KEYS[2], Prefs.DEFAULT_COLORS[2]);
            int bl = prefs.getInt(Prefs.COLOR_KEYS[3], Prefs.DEFAULT_COLORS[3]);
            for (int y = 0; y < N; y++) {
                float fy = y / (float) (N - 1);
                for (int x = 0; x < N; x++) {
                    float fx = x / (float) (N - 1);
                    pixels[y * N + x] = lerp(lerp(tl, tr, fx), lerp(bl, br, fx), fy);
                }
            }
            bitmap.setPixels(pixels, 0, N, 0, 0, N, N);

            float radius = 16 * getResources().getDisplayMetrics().density;
            rect.set(0, 0, getWidth(), getHeight());
            clip.reset();
            clip.addRoundRect(rect, radius, radius, Path.Direction.CW);
            canvas.save();
            canvas.clipPath(clip);
            canvas.drawBitmap(bitmap, null, rect, paint);
            canvas.restore();
        }

        private static int lerp(int a, int b, float t) {
            int r = Math.round(Color.red(a) + (Color.red(b) - Color.red(a)) * t);
            int g = Math.round(Color.green(a) + (Color.green(b) - Color.green(a)) * t);
            int bl = Math.round(Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t);
            return Color.rgb(r, g, bl);
        }
    }
}
