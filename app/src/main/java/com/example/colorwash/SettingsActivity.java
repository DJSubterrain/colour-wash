package com.example.colorwash;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.WallpaperManager;
import android.content.ActivityNotFoundException;
import android.content.ComponentName;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.text.InputFilter;
import android.text.InputType;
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
import android.widget.Toast;

import org.json.JSONException;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Iterator;
import java.util.List;
import java.util.Random;

/** Launcher screen and the wallpaper's settings page. Built in code to avoid any layout/AppCompat dependencies. */
public class SettingsActivity extends Activity {

    private static final int REQ_EXPORT = 1;
    private static final int REQ_IMPORT = 2;
    private static final int MAX_IMPORT_BYTES = 1_000_000;

    private SharedPreferences prefs;
    private BlendView blend;
    private final View[] dots = new View[Prefs.SLOTS];
    private final GradientDrawable[] dotBg = new GradientDrawable[Prefs.SLOTS];
    private TextView countHeading;
    private SeekBar countBar;
    private Spinner presetSpinner;
    private Spinner directionSpinner;
    private Spinner overlaySpinner;
    private SeekBar speedBar;
    private SeekBar bandsBar;
    private SeekBar waveBar;
    private SeekBar opacityBar;
    private SeekBar zoomBar;
    private SeekBar fpsBar;
    private TextView opacityHeading;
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

        // --- Colours: a live preview of the blend with a dot at each colour's position
        addHeading(root, getString(R.string.colours_heading));
        FrameLayout corners = new FrameLayout(this);
        blend = new BlendView(this, 16);
        corners.addView(blend, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        // Same order as the stored colours: top-left, top-middle, top-right, bottom-right, bottom-middle, bottom-left.
        int[] gravities = {
                Gravity.TOP | Gravity.START,
                Gravity.TOP | Gravity.CENTER_HORIZONTAL,
                Gravity.TOP | Gravity.END,
                Gravity.BOTTOM | Gravity.END,
                Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL,
                Gravity.BOTTOM | Gravity.START,
        };
        for (int i = 0; i < Prefs.SLOTS; i++) {
            final int slot = i;
            View dot = new View(this);
            GradientDrawable bg = new GradientDrawable();
            bg.setShape(GradientDrawable.OVAL);
            bg.setStroke(dp(3), 0xFFFFFFFF);
            dot.setBackground(bg);
            dot.setOnClickListener(v -> chooseColour(slot));
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(dp(52), dp(52), gravities[i]);
            lp.setMargins(dp(12), dp(12), dp(12), dp(12));
            corners.addView(dot, lp);
            dots[i] = dot;
            dotBg[i] = bg;
        }
        root.addView(corners, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(240)));
        addNote(root, getString(R.string.colours_hint));

        // --- How many colours
        countHeading = addHeading(root, "");
        countBar = new SeekBar(this);
        countBar.setMax(Prefs.MAX_COLOURS - Prefs.MIN_COLOURS);
        countBar.setOnSeekBarChangeListener(new SimpleSeekListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                int n = progress + Prefs.MIN_COLOURS;
                countHeading.setText(getString(R.string.count_heading, n));
                if (fromUser) {
                    changeColourCount(n);
                }
            }
        });
        root.addView(countBar, matchWrap());

        // --- Presets and random
        LinearLayout presetRow = new LinearLayout(this);
        presetRow.setOrientation(LinearLayout.HORIZONTAL);
        presetSpinner = new Spinner(this);
        ArrayAdapter<String> presetAdapter = new ArrayAdapter<>(
                this, android.R.layout.simple_spinner_item, Prefs.PRESET_NAMES);
        presetAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        presetSpinner.setAdapter(presetAdapter);
        presetSpinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                if (position > 0) {
                    applyPreset(position);
                    presetSpinner.setSelection(0);
                }
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {
            }
        });
        presetRow.addView(presetSpinner, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        Button random = new Button(this);
        random.setText(R.string.random_colours);
        random.setOnClickListener(v -> randomiseColours());
        presetRow.addView(random, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(presetRow, matchWrap());

        // --- Saved palettes
        LinearLayout paletteRow = new LinearLayout(this);
        paletteRow.setOrientation(LinearLayout.HORIZONTAL);
        Button savePalette = new Button(this);
        savePalette.setText(R.string.save_palette);
        savePalette.setOnClickListener(v -> showSavePaletteDialog());
        paletteRow.addView(savePalette, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        Button myPalettes = new Button(this);
        myPalettes.setText(R.string.my_palettes);
        myPalettes.setOnClickListener(v -> showPalettesDialog());
        paletteRow.addView(myPalettes, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        root.addView(paletteRow, matchWrap());

        // --- Pattern and direction
        addHeading(root, getString(R.string.direction_heading));
        directionSpinner = addIndexSpinner(root, Prefs.DIRECTION_LABELS, Prefs.KEY_DIRECTION, Prefs.DEF_DIRECTION);

        addHeading(root, getString(R.string.speed_heading));
        speedBar = addSlider(root, Prefs.KEY_SPEED);
        addHeading(root, getString(R.string.bands_heading));
        bandsBar = addSlider(root, Prefs.KEY_BANDS);
        addHeading(root, getString(R.string.wave_heading));
        waveBar = addSlider(root, Prefs.KEY_WAVE);

        // --- Overlay layer
        addHeading(root, getString(R.string.overlay_heading));
        overlaySpinner = addIndexSpinner(root, Prefs.OVERLAY_LABELS, Prefs.KEY_OVERLAY, Prefs.DEF_OVERLAY);
        opacityHeading = addHeading(root, "");
        opacityBar = new SeekBar(this);
        opacityBar.setMax(100);
        opacityBar.setOnSeekBarChangeListener(new SimpleSeekListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                opacityHeading.setText(getString(R.string.overlay_opacity, progress));
                if (fromUser) {
                    prefs.edit().putInt(Prefs.KEY_OALPHA, progress).apply();
                }
            }
        });
        root.addView(opacityBar, matchWrap());
        addHeading(root, getString(R.string.overlay_zoom));
        zoomBar = addSlider(root, Prefs.KEY_OZOOM);

        // --- Frame rate, with a live battery note
        fpsHeading = addHeading(root, "");
        fpsBar = new SeekBar(this);
        fpsBar.setMax(Prefs.MAX_FPS - Prefs.MIN_FPS);
        fpsBar.setOnSeekBarChangeListener(new SimpleSeekListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                int fps = progress + Prefs.MIN_FPS;
                updateFpsText(fps);
                if (fromUser) {
                    prefs.edit().putInt(Prefs.KEY_FPS, fps).apply();
                }
            }
        });
        root.addView(fpsBar, matchWrap());
        fpsNote = addNote(root, "");
        addNote(root, getString(R.string.fps_footer));

        // --- Backup
        addHeading(root, getString(R.string.backup_heading));
        addNote(root, getString(R.string.backup_note));
        LinearLayout backupRow = new LinearLayout(this);
        backupRow.setOrientation(LinearLayout.HORIZONTAL);
        Button export = new Button(this);
        export.setText(R.string.export_settings);
        export.setOnClickListener(v -> startExport());
        backupRow.addView(export, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        Button imp = new Button(this);
        imp.setText(R.string.import_settings);
        imp.setOnClickListener(v -> startImport());
        backupRow.addView(imp, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        root.addView(backupRow, matchWrap());

        // --- Reset
        Button reset = new Button(this);
        reset.setText(R.string.reset_all);
        reset.setOnClickListener(v -> {
            Prefs.resetSettings(prefs);
            refreshUi();
        });
        LinearLayout.LayoutParams resetLp = matchWrap();
        resetLp.setMargins(0, dp(20), 0, 0);
        root.addView(reset, resetLp);

        refreshUi();
    }

    // ---- Keeping the widgets in step with the stored settings ---------------------------------

    /** Pushes the stored settings back into every widget. */
    private void refreshUi() {
        refreshColours();
        directionSpinner.setSelection(prefs.getInt(Prefs.KEY_DIRECTION, Prefs.DEF_DIRECTION));
        speedBar.setProgress(prefs.getInt(Prefs.KEY_SPEED, Prefs.DEF_SPEED));
        bandsBar.setProgress(prefs.getInt(Prefs.KEY_BANDS, Prefs.DEF_BANDS));
        waveBar.setProgress(prefs.getInt(Prefs.KEY_WAVE, Prefs.DEF_WAVE));
        overlaySpinner.setSelection(Prefs.clamp(
                prefs.getInt(Prefs.KEY_OVERLAY, Prefs.DEF_OVERLAY), 0, Prefs.OVERLAY_LABELS.length - 1));
        opacityBar.setProgress(prefs.getInt(Prefs.KEY_OALPHA, Prefs.DEF_OALPHA));
        zoomBar.setProgress(prefs.getInt(Prefs.KEY_OZOOM, Prefs.DEF_OZOOM));
        int fps = Prefs.clamp(prefs.getInt(Prefs.KEY_FPS, Prefs.DEF_FPS), Prefs.MIN_FPS, Prefs.MAX_FPS);
        fpsBar.setProgress(fps - Prefs.MIN_FPS);
        updateFpsText(fps);
        updateOpacityText();
    }

    private void refreshColours() {
        int count = Prefs.readCount(prefs);
        int[] raw = Prefs.readColours(prefs);
        for (int i = 0; i < Prefs.SLOTS; i++) {
            dotBg[i].setColor(raw[i]);
            dots[i].setVisibility(Prefs.isActive(i, count) ? View.VISIBLE : View.GONE);
        }
        blend.setColours(Prefs.expand(raw, count));
        countBar.setProgress(count - Prefs.MIN_COLOURS);
        countHeading.setText(getString(R.string.count_heading, count));
    }

    private void updateOpacityText() {
        opacityHeading.setText(getString(R.string.overlay_opacity, opacityBar.getProgress()));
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

    // ---- Colours ---------------------------------------------------------------------------------

    private void chooseColour(final int slot) {
        int current = prefs.getInt(Prefs.COLOR_KEYS[slot], Prefs.DEFAULT_COLORS[slot]);
        ColourPickerDialog.show(this, getString(R.string.colour_title, Prefs.SLOT_NAMES[slot]), current,
                colour -> {
                    prefs.edit().putInt(Prefs.COLOR_KEYS[slot], colour | 0xFF000000).apply();
                    refreshColours();
                });
    }

    /**
     * Changes how many colours are in use. Slots that become active start with the colour they were
     * already showing, so raising the number does not change how the wallpaper looks.
     */
    private void changeColourCount(int newCount) {
        int oldCount = Prefs.readCount(prefs);
        if (newCount == oldCount) {
            return;
        }
        int[] raw = Prefs.readColours(prefs);
        int[] shown = Prefs.expand(raw, oldCount);
        for (int s = 0; s < Prefs.SLOTS; s++) {
            if (!Prefs.isActive(s, oldCount) && Prefs.isActive(s, newCount)) {
                raw[s] = shown[s];
            }
        }
        SharedPreferences.Editor e = prefs.edit();
        Prefs.putColours(e, raw, newCount);
        e.apply();
        refreshColours();
    }

    private void applyPreset(int index) {
        int count = Prefs.PRESET_COUNTS[index];
        int[] full = Prefs.expand(Prefs.PRESETS[index], count);
        SharedPreferences.Editor e = prefs.edit();
        Prefs.putColours(e, full, count);
        e.apply();
        refreshColours();
    }

    private void randomiseColours() {
        Random random = new Random();
        int count = Prefs.readCount(prefs);
        int[] raw = Prefs.readColours(prefs);
        float baseHue = random.nextFloat() * 360f;
        int k = 0;
        for (int slot = 0; slot < Prefs.SLOTS; slot++) {
            if (!Prefs.isActive(slot, count)) {
                continue;
            }
            float hue = (baseHue + k * (360f / count) + (random.nextFloat() - 0.5f) * 40f + 360f) % 360f;
            float sat = 0.55f + random.nextFloat() * 0.40f;
            float val = 0.85f + random.nextFloat() * 0.15f;
            raw[slot] = Color.HSVToColor(new float[]{hue, sat, val});
            k++;
        }
        SharedPreferences.Editor e = prefs.edit();
        Prefs.putColours(e, raw, count);
        e.apply();
        refreshColours();
    }

    // ---- Saved palettes ----------------------------------------------------------------------------

    private void showSavePaletteDialog() {
        final EditText input = new EditText(this);
        input.setHint(R.string.palette_name_hint);
        input.setSingleLine(true);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(40)});
        FrameLayout wrap = new FrameLayout(this);
        wrap.setPadding(dp(20), dp(8), dp(20), 0);
        wrap.addView(input, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        new AlertDialog.Builder(this)
                .setTitle(R.string.save_palette)
                .setMessage(R.string.palette_replace_note)
                .setView(wrap)
                .setPositiveButton(R.string.save, (d, w) -> {
                    String name = input.getText().toString().trim();
                    if (name.isEmpty()) {
                        Toast.makeText(this, R.string.palette_name_missing, Toast.LENGTH_SHORT).show();
                        return;
                    }
                    int count = Prefs.readCount(prefs);
                    int[] full = Prefs.expand(Prefs.readColours(prefs), count);
                    List<Prefs.Palette> list = Prefs.loadPalettes(prefs);
                    if (Prefs.upsertPalette(list, new Prefs.Palette(name, count, full))) {
                        Prefs.savePalettes(prefs, list);
                        Toast.makeText(this, getString(R.string.palette_saved, name), Toast.LENGTH_SHORT).show();
                    } else {
                        Toast.makeText(this, R.string.palette_full, Toast.LENGTH_LONG).show();
                    }
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void showPalettesDialog() {
        List<Prefs.Palette> list = Prefs.loadPalettes(prefs);
        if (list.isEmpty()) {
            Toast.makeText(this, R.string.palettes_empty, Toast.LENGTH_LONG).show();
            return;
        }
        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setPadding(dp(16), dp(4), dp(16), dp(4));
        addNote(column, getString(R.string.palettes_hint));

        final AlertDialog[] holder = new AlertDialog[1];
        for (final Prefs.Palette p : list) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(0, dp(6), 0, dp(6));
            row.setClickable(true);
            row.setOnClickListener(v -> {
                applyPalette(p);
                holder[0].dismiss();
            });

            BlendView preview = new BlendView(this, 8);
            preview.setColours(Prefs.expand(p.colors, p.count));
            row.addView(preview, new LinearLayout.LayoutParams(dp(64), dp(44)));

            TextView name = new TextView(this);
            name.setText(getString(R.string.palette_row, p.name, p.count));
            name.setTextSize(16);
            name.setPadding(dp(12), 0, dp(8), 0);
            row.addView(name, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            TextView delete = new TextView(this);
            delete.setText("✕");
            delete.setTextSize(18);
            delete.setPadding(dp(14), dp(10), dp(14), dp(10));
            delete.setOnClickListener(v -> confirmDeletePalette(p, holder[0]));
            row.addView(delete, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

            column.addView(row, matchWrap());
        }
        ScrollView sv = new ScrollView(this);
        sv.addView(column);
        holder[0] = new AlertDialog.Builder(this)
                .setTitle(R.string.my_palettes)
                .setView(sv)
                .setNegativeButton(R.string.close, null)
                .show();
    }

    private void applyPalette(Prefs.Palette p) {
        SharedPreferences.Editor e = prefs.edit();
        Prefs.putColours(e, p.colors, p.count);
        e.apply();
        refreshColours();
        Toast.makeText(this, getString(R.string.palette_loaded, p.name), Toast.LENGTH_SHORT).show();
    }

    private void confirmDeletePalette(final Prefs.Palette p, final AlertDialog listDialog) {
        new AlertDialog.Builder(this)
                .setTitle(R.string.palette_delete_title)
                .setMessage(getString(R.string.palette_delete_message, p.name))
                .setPositiveButton(R.string.delete, (d, w) -> {
                    List<Prefs.Palette> list = Prefs.loadPalettes(prefs);
                    for (Iterator<Prefs.Palette> it = list.iterator(); it.hasNext(); ) {
                        if (it.next().name.equalsIgnoreCase(p.name)) {
                            it.remove();
                        }
                    }
                    Prefs.savePalettes(prefs, list);
                    listDialog.dismiss();
                    if (!list.isEmpty()) {
                        showPalettesDialog();
                    }
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    // ---- Export / import -----------------------------------------------------------------------------

    private void startExport() {
        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("application/json");
        intent.putExtra(Intent.EXTRA_TITLE, "colour-wash-settings.json");
        try {
            startActivityForResult(intent, REQ_EXPORT);
        } catch (ActivityNotFoundException e) {
            Toast.makeText(this, getString(R.string.export_failed, "no file picker found"), Toast.LENGTH_LONG).show();
        }
    }

    private void startImport() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");
        try {
            startActivityForResult(intent, REQ_IMPORT);
        } catch (ActivityNotFoundException e) {
            Toast.makeText(this, getString(R.string.import_failed, "no file picker found"), Toast.LENGTH_LONG).show();
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (resultCode != RESULT_OK || data == null || data.getData() == null) {
            return;
        }
        Uri uri = data.getData();
        if (requestCode == REQ_EXPORT) {
            writeExport(uri);
        } else if (requestCode == REQ_IMPORT) {
            readImport(uri);
        }
    }

    private void writeExport(Uri uri) {
        try (OutputStream out = getContentResolver().openOutputStream(uri, "wt")) {
            if (out == null) {
                throw new IOException("could not open the file");
            }
            out.write(SettingsIO.export(prefs).getBytes(StandardCharsets.UTF_8));
            Toast.makeText(this, R.string.export_done, Toast.LENGTH_SHORT).show();
        } catch (IOException | JSONException e) {
            Toast.makeText(this, getString(R.string.export_failed, e.getMessage()), Toast.LENGTH_LONG).show();
        }
    }

    private void readImport(Uri uri) {
        final String text;
        try (InputStream in = getContentResolver().openInputStream(uri)) {
            if (in == null) {
                throw new IOException("could not open the file");
            }
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int n;
            int total = 0;
            while ((n = in.read(buf)) > 0) {
                total += n;
                if (total > MAX_IMPORT_BYTES) {
                    throw new IOException("the file is too large to be a settings file");
                }
                bytes.write(buf, 0, n);
            }
            text = new String(bytes.toByteArray(), StandardCharsets.UTF_8);
            SettingsIO.validate(text);
        } catch (IOException | JSONException e) {
            Toast.makeText(this, getString(R.string.import_failed, e.getMessage()), Toast.LENGTH_LONG).show();
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle(R.string.import_title)
                .setMessage(R.string.import_message)
                .setPositiveButton(R.string.import_button, (d, w) -> {
                    try {
                        SettingsIO.apply(prefs, text);
                        refreshUi();
                        Toast.makeText(this, R.string.import_done, Toast.LENGTH_SHORT).show();
                    } catch (JSONException e) {
                        Toast.makeText(this, getString(R.string.import_failed, e.getMessage()), Toast.LENGTH_LONG).show();
                    }
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    // ---- Small UI helpers ---------------------------------------------------------------------------

    /** Seek bar listener with the two rarely needed callbacks left empty. */
    private abstract static class SimpleSeekListener implements SeekBar.OnSeekBarChangeListener {
        @Override
        public void onStartTrackingTouch(SeekBar seekBar) {
        }

        @Override
        public void onStopTrackingTouch(SeekBar seekBar) {
        }
    }

    private Spinner addIndexSpinner(LinearLayout root, String[] labels, final String key, final int def) {
        Spinner spinner = new Spinner(this);
        ArrayAdapter<String> adapter = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, labels);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spinner.setAdapter(adapter);
        spinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                if (position != prefs.getInt(key, def)) {
                    prefs.edit().putInt(key, position).apply();
                }
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {
            }
        });
        root.addView(spinner, matchWrap());
        return spinner;
    }

    private SeekBar addSlider(LinearLayout root, final String key) {
        SeekBar bar = new SeekBar(this);
        bar.setMax(100);
        bar.setOnSeekBarChangeListener(new SimpleSeekListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (fromUser) {
                    prefs.edit().putInt(key, progress).apply();
                }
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
}
