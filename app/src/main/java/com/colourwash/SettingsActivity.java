package com.colourwash;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.WallpaperManager;
import android.content.ActivityNotFoundException;
import android.content.ComponentName;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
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
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.ViewOutlineProvider;
import android.graphics.Outline;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.CheckBox;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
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
    private static final String KEY_TAB = "settings_tab";
    private final LinearLayout[] pages = new LinearLayout[7];
    private final Button[] tabButtons = new Button[7];
    private int selectedTab;
    private static final String KEY_TABS = "ui_tabs";      // 1 = tabs along the top, 0 = collapsible sections
    private static final String KEY_OPEN = "ui_open";      // which sections are expanded (one bit each)
    private final TextView[] headers = new TextView[7];
    private String[] tabNames;
    private HorizontalScrollView stripScroll;
    private boolean useTabs;
    private int openMask;

    // Live preview (the real wallpaper drawing, inside the settings) and the sensors that drive it.
    private WashRenderer previewRenderer;
    private SurfaceView previewSurface;
    private FrameLayout previewBox;
    private MotionSource previewMotion;
    private SeekBar previewSizeBar;
    private TextView previewSizeLabel;
    private SeekBar resBar;
    private TextView resHeading;
    private SeekBar tiltBar;
    private TextView tiltHeading;
    private LinearLayout battDetails;
    private LinearLayout battFpsGroup;
    private Spinner battModeSpinner;
    private SeekBar battLevelBar;
    private SeekBar battFpsBar;
    private TextView battLevelHeading;
    private TextView battFpsHeading;
    private CheckBox battSaverBox;
    private final SharedPreferences.OnSharedPreferenceChangeListener prefsListener = (sp, key) -> {
        pushPreviewSettings();
        if (Prefs.KEY_TILT.equals(key)) {
            updatePreviewMotion();
        }
        if (Prefs.KEY_RES.equals(key)) {
            applyPreviewResolution();
        }
        if (Prefs.KEY_BATT_MODE.equals(key)) {
            updateBatteryControls();
        }
    };
    private FadeLineView fadeView;
    private SeekBar fadeSoftBar;
    private SeekBar fadePullBar;
    private static final int REQ_IMAGE = 3;
    private CrossView crossView;
    private SeekBar rotBar;
    private SeekBar blurBar;
    private SeekBar causBar;
    // Extra controls that only show for one overlay: smoke thickness, water waves, energy sparking.
    private final LinearLayout[] amtGroups = new LinearLayout[3];
    private final SeekBar[] amtBars = new SeekBar[3];
    private final TextView[] amtHeadings = new TextView[3];
    private static final int[] AMT_OVERLAY = {Prefs.OVERLAY_SMOKE, Prefs.OVERLAY_WATER, Prefs.OVERLAY_ENERGY};
    private static final String[] AMT_KEY = {Prefs.KEY_AMT_SMOKE, Prefs.KEY_AMT_WATER, Prefs.KEY_AMT_ENERGY};
    private static final int[] AMT_LABEL = {R.string.amt_smoke, R.string.amt_water, R.string.amt_energy};
    private TextView causHeading;
    private SeekBar rippleBar;
    private TextView rippleHeading;
    private TextView rotHeading;
    private TextView blurHeading;
    private ImageView tilePreview;
    private CheckBox invertBox;
    private CheckBox whiteBox;
    private VignetteView vigView;
    private SeekBar vigAlphaBar;
    private SeekBar vigSizeBar;
    private TextView vigAlphaHeading;
    private TextView vigSizeHeading;
    private GradientDrawable vigSwatch;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        CrashLog.install(this);
        prefs = Prefs.get(this);

        LinearLayout outer = new LinearLayout(this);
        outer.setOrientation(LinearLayout.VERTICAL);
        outer.setPadding(dp(16), dp(12), dp(16), 0);
        outer.setFocusableInTouchMode(true);   // so no number box grabs focus (and the keyboard) on start
        setContentView(outer);
        outer.requestFocus();

        // --- Set wallpaper (stays above the tabs)
        Button apply = new Button(this);
        apply.setText(R.string.set_wallpaper);
        apply.setOnClickListener(v -> openWallpaperPreview());
        outer.addView(apply, matchWrap());
        TextView hint = addNote(outer, getString(R.string.set_wallpaper_hint));
        hint.setPadding(0, dp(2), 0, dp(2));

        // --- Live preview: the real wallpaper, drawn here. Its size is adjustable; the settings below
        // take whatever space is left.
        previewRenderer = new WashRenderer(getApplicationContext());
        previewRenderer.setSettings(previewSnapshot());
        previewSurface = new SurfaceView(this);
        previewSurface.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), dp(12));
            }
        });
        previewSurface.setClipToOutline(true);
        previewSurface.getHolder().addCallback(new SurfaceHolder.Callback() {
            @Override
            public void surfaceCreated(SurfaceHolder holder) {
                previewRenderer.surfaceCreated(holder.getSurface());
            }

            @Override
            public void surfaceChanged(SurfaceHolder holder, int format, int width, int height) {
            }

            @Override
            public void surfaceDestroyed(SurfaceHolder holder) {
                previewRenderer.surfaceDestroyed();
            }
        });
        previewBox = new FrameLayout(this);
        previewBox.addView(previewSurface, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        outer.addView(previewBox, new LinearLayout.LayoutParams(dp(100), dp(100)));
        LinearLayout previewRow = new LinearLayout(this);
        previewRow.setOrientation(LinearLayout.HORIZONTAL);
        previewRow.setGravity(Gravity.CENTER_VERTICAL);
        previewSizeLabel = new TextView(this);
        previewSizeLabel.setTextSize(13);
        previewRow.addView(previewSizeLabel, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        previewSizeBar = new NumSeekBar(this);
        previewSizeBar.setMax(100);
        previewSizeBar.setOnSeekBarChangeListener(new SimpleSeekListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                applyPreviewSize(progress);
                if (fromUser) {
                    prefs.edit().putInt(Prefs.KEY_PREVIEW, progress).apply();
                }
            }
        });
        previewRow.addView(previewSizeBar, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        outer.addView(previewRow, matchWrap());
        previewSizeBar.setProgress(prefs.getInt(Prefs.KEY_PREVIEW, Prefs.DEF_PREVIEW));
        applyPreviewSize(previewSizeBar.getProgress());
        previewMotion = new MotionSource(this, (x, y) -> previewRenderer.setTilt(x, y));

        // --- Tab strip
        tabNames = new String[]{
                getString(R.string.tab_colours), getString(R.string.tab_pattern), getString(R.string.tab_overlay),
                getString(R.string.tab_fade), getString(R.string.tab_vignette), getString(R.string.tab_motion), getString(R.string.tab_more)};
        LinearLayout strip = new LinearLayout(this);
        strip.setOrientation(LinearLayout.HORIZONTAL);
        for (int i = 0; i < tabNames.length; i++) {
            final int index = i;
            Button b = new Button(this);
            b.setText(tabNames[i]);
            b.setAllCaps(false);
            b.setOnClickListener(v -> selectTab(index));
            strip.addView(b, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            tabButtons[i] = b;
        }
        stripScroll = new HorizontalScrollView(this);
        stripScroll.setHorizontalScrollBarEnabled(false);
        stripScroll.addView(strip);
        outer.addView(stripScroll, matchWrap());

        // --- One page per tab, all inside one scrolling area; only the selected page is visible
        ScrollView scroll = new ScrollView(this);
        LinearLayout stack = new LinearLayout(this);
        stack.setOrientation(LinearLayout.VERTICAL);
        for (int i = 0; i < pages.length; i++) {
            LinearLayout page = new LinearLayout(this);
            page.setOrientation(LinearLayout.VERTICAL);
            page.setPadding(0, 0, 0, dp(32));
            // In collapsible-sections mode each page has a bar above it; tapping the bar opens or closes it.
            final int index = i;
            TextView header = new TextView(this);
            header.setTextSize(17);
            header.setTypeface(null, Typeface.BOLD);
            header.setPadding(dp(14), dp(14), dp(14), dp(14));
            GradientDrawable bar = new GradientDrawable();
            bar.setCornerRadius(dp(10));
            bar.setColor(0x24808080);
            header.setBackground(bar);
            header.setClickable(true);
            header.setOnClickListener(v -> {
                openMask ^= 1 << index;
                prefs.edit().putInt(KEY_OPEN, openMask).apply();
                applyLayout();
            });
            LinearLayout.LayoutParams barLp = matchWrap();
            barLp.setMargins(0, dp(8), 0, 0);
            stack.addView(header, barLp);
            headers[i] = header;
            stack.addView(page, matchWrap());
            pages[i] = page;
        }
        scroll.addView(stack, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        outer.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        final LinearLayout colourPage = pages[0];
        final LinearLayout patternPage = pages[1];
        final LinearLayout overlayPage = pages[2];
        final LinearLayout fadePage = pages[3];
        final LinearLayout vignettePage = pages[4];
        final LinearLayout motionPage = pages[5];
        final LinearLayout morePage = pages[6];

        // --- Colours: a live preview of the blend with a dot at each colour's position
        addHeading(colourPage, getString(R.string.colours_heading));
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
        crossView = new CrossView(this, prefs, (x, y) -> blend.setCross(x, y));
        corners.addView(crossView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        colourPage.addView(corners, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(240)));
        addNote(colourPage, getString(R.string.colours_hint));
        addNote(colourPage, getString(R.string.cross_hint));
        Button centreBlend = new Button(this);
        centreBlend.setText(R.string.cross_reset);
        centreBlend.setOnClickListener(v -> {
            prefs.edit().remove(Prefs.KEY_CROSS_X).remove(Prefs.KEY_CROSS_Y).apply();
            refreshColours();
        });
        colourPage.addView(centreBlend, matchWrap());

        // --- How many colours
        countHeading = addHeading(colourPage, "");
        countBar = new NumSeekBar(this);
        ((NumSeekBar) countBar).entry = false;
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
        colourPage.addView(countBar, matchWrap());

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
        colourPage.addView(presetRow, matchWrap());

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
        colourPage.addView(paletteRow, matchWrap());

        // --- Pattern and direction
        addHeading(patternPage, getString(R.string.direction_heading));
        directionSpinner = addIndexSpinner(patternPage, Prefs.DIRECTION_LABELS, Prefs.KEY_DIRECTION, Prefs.DEF_DIRECTION);

        addHeading(patternPage, getString(R.string.speed_heading));
        speedBar = addSlider(patternPage, Prefs.KEY_SPEED);
        addHeading(patternPage, getString(R.string.bands_heading));
        bandsBar = addSlider(patternPage, Prefs.KEY_BANDS);
        addHeading(patternPage, getString(R.string.wave_heading));
        waveBar = addSlider(patternPage, Prefs.KEY_WAVE);

        // --- Overlay layer
        addHeading(overlayPage, getString(R.string.overlay_heading));
        overlaySpinner = addOverlaySpinner(overlayPage);

        // --- Controls for just one overlay (shown only while that overlay is chosen)
        for (int i = 0; i < 3; i++) {
            final int n = i;
            LinearLayout group = new LinearLayout(this);
            group.setOrientation(LinearLayout.VERTICAL);
            amtHeadings[i] = addHeading(group, "");
            amtBars[i] = new NumSeekBar(this);
            amtBars[i].setMax(100);
            amtBars[i].setOnSeekBarChangeListener(new SimpleSeekListener() {
                @Override
                public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                    amtHeadings[n].setText(getString(AMT_LABEL[n], progress));
                    if (fromUser) {
                        prefs.edit().putInt(AMT_KEY[n], progress).apply();
                    }
                }
            });
            group.addView(amtBars[i], matchWrap());
            overlayPage.addView(group, matchWrap());
            amtGroups[i] = group;
        }
        updateOverlayControls();

        // --- My own image (used when the overlay is "My own image")
        addHeading(overlayPage, getString(R.string.custom_heading));
        addNote(overlayPage, getString(R.string.custom_note));
        LinearLayout customRow = new LinearLayout(this);
        customRow.setOrientation(LinearLayout.HORIZONTAL);
        customRow.setGravity(Gravity.CENTER_VERTICAL);
        tilePreview = new ImageView(this);
        tilePreview.setBackgroundColor(0xFFFFFFFF);
        tilePreview.setScaleType(ImageView.ScaleType.FIT_CENTER);
        LinearLayout.LayoutParams tileLp = new LinearLayout.LayoutParams(dp(88), dp(88));
        tileLp.setMargins(0, 0, dp(12), 0);
        customRow.addView(tilePreview, tileLp);
        Button pick = new Button(this);
        pick.setText(R.string.custom_choose);
        pick.setOnClickListener(v -> startImagePick());
        customRow.addView(pick, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        Button removeTile = new Button(this);
        removeTile.setText(R.string.custom_remove);
        removeTile.setOnClickListener(v -> {
            CustomTile.remove(this, prefs);
            refreshTilePreview();
        });
        customRow.addView(removeTile, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        overlayPage.addView(customRow, matchWrap());
        invertBox = addCheck(overlayPage, R.string.custom_invert, Prefs.KEY_CUSTOM_INVERT);
        whiteBox = addCheck(overlayPage, R.string.custom_white, Prefs.KEY_CUSTOM_WHITE);
        opacityHeading = addHeading(overlayPage, "");
        opacityBar = new NumSeekBar(this);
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
        overlayPage.addView(opacityBar, matchWrap());
        addHeading(overlayPage, getString(R.string.overlay_zoom));
        zoomBar = addSlider(overlayPage, Prefs.KEY_OZOOM);
        rotHeading = addHeading(overlayPage, "");
        rotBar = new NumSeekBar(this);
        rotBar.setMax(359);
        rotBar.setOnSeekBarChangeListener(new SimpleSeekListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                rotHeading.setText(getString(R.string.overlay_rotation, progress));
                if (fromUser) {
                    prefs.edit().putInt(Prefs.KEY_OROT, progress).apply();
                }
            }
        });
        overlayPage.addView(rotBar, matchWrap());
        blurHeading = addHeading(overlayPage, "");
        blurBar = new NumSeekBar(this);
        blurBar.setMax(100);
        blurBar.setOnSeekBarChangeListener(new SimpleSeekListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                blurHeading.setText(getString(R.string.overlay_blur, progress));
                if (fromUser) {
                    prefs.edit().putInt(Prefs.KEY_OBLUR, progress).apply();
                }
            }
        });
        overlayPage.addView(blurBar, matchWrap());
        addNote(overlayPage, getString(R.string.overlay_blur_note));
        rippleHeading = addHeading(overlayPage, "");
        rippleBar = new NumSeekBar(this);
        rippleBar.setMax(100);
        rippleBar.setOnSeekBarChangeListener(new SimpleSeekListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                rippleHeading.setText(getString(R.string.overlay_ripple, progress));
                if (fromUser) {
                    prefs.edit().putInt(Prefs.KEY_RIPPLE, progress).apply();
                }
            }
        });
        overlayPage.addView(rippleBar, matchWrap());
        addNote(overlayPage, getString(R.string.overlay_ripple_note));
        causHeading = addHeading(overlayPage, "");
        causBar = new NumSeekBar(this);
        causBar.setMax(100);
        causBar.setOnSeekBarChangeListener(new SimpleSeekListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                causHeading.setText(getString(R.string.overlay_caustic, progress));
                if (fromUser) {
                    prefs.edit().putInt(Prefs.KEY_CAUSTIC, progress).apply();
                }
            }
        });
        overlayPage.addView(causBar, matchWrap());
        addNote(overlayPage, getString(R.string.overlay_caustic_note));

        // --- Frame rate, with a live battery note
        // --- Picture resolution
        addHeading(morePage, getString(R.string.res_heading));
        addNote(morePage, getString(R.string.res_note));
        if (prefs.getBoolean(Prefs.KEY_RES_BLOCKED, false)) {
            addNote(morePage, getString(R.string.res_blocked));
        }
        resHeading = addHeading(morePage, "");
        resBar = new NumSeekBar(this);
        ((NumSeekBar) resBar).offset = Prefs.MIN_RES;
        resBar.setMax(100 - Prefs.MIN_RES);
        resBar.setOnSeekBarChangeListener(new SimpleSeekListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                resHeading.setText(getString(R.string.res_value, progress + Prefs.MIN_RES));
                if (fromUser) {
                    prefs.edit().putInt(Prefs.KEY_RES, progress + Prefs.MIN_RES).apply();
                }
            }
        });
        morePage.addView(resBar, matchWrap());

        // --- Save battery
        addHeading(morePage, getString(R.string.batt_heading));
        addNote(morePage, getString(R.string.batt_note));
        battModeSpinner = addIndexSpinner(morePage, new String[]{
                getString(R.string.batt_mode_off), getString(R.string.batt_mode_lower), getString(R.string.batt_mode_pause)},
                Prefs.KEY_BATT_MODE, Prefs.DEF_BATT_MODE);
        battDetails = new LinearLayout(this);
        battDetails.setOrientation(LinearLayout.VERTICAL);
        battLevelHeading = addHeading(battDetails, "");
        battLevelBar = new NumSeekBar(this);
        ((NumSeekBar) battLevelBar).offset = 5;
        battLevelBar.setMax(45);   // 5..50 per cent
        battLevelBar.setOnSeekBarChangeListener(new SimpleSeekListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                battLevelHeading.setText(getString(R.string.batt_level, progress + 5));
                if (fromUser) {
                    prefs.edit().putInt(Prefs.KEY_BATT_LEVEL, progress + 5).apply();
                }
            }
        });
        battDetails.addView(battLevelBar, matchWrap());
        battSaverBox = new CheckBox(this);
        battSaverBox.setText(R.string.batt_saver_too);
        battSaverBox.setOnCheckedChangeListener((b, checked) -> {
            if (b.isPressed()) {
                prefs.edit().putInt(Prefs.KEY_BATT_SAVER, checked ? 1 : 0).apply();
            }
        });
        battDetails.addView(battSaverBox, matchWrap());
        battFpsGroup = new LinearLayout(this);
        battFpsGroup.setOrientation(LinearLayout.VERTICAL);
        battFpsHeading = addHeading(battFpsGroup, "");
        battFpsBar = new NumSeekBar(this);
        ((NumSeekBar) battFpsBar).offset = Prefs.MIN_FPS;
        battFpsBar.setMax(Prefs.MAX_FPS - Prefs.MIN_FPS);
        battFpsBar.setOnSeekBarChangeListener(new SimpleSeekListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                battFpsHeading.setText(getString(R.string.batt_fps, progress + Prefs.MIN_FPS));
                if (fromUser) {
                    prefs.edit().putInt(Prefs.KEY_BATT_FPS, progress + Prefs.MIN_FPS).apply();
                }
            }
        });
        battFpsGroup.addView(battFpsBar, matchWrap());
        battDetails.addView(battFpsGroup, matchWrap());
        morePage.addView(battDetails, matchWrap());

        // --- Share a look
        addHeading(morePage, getString(R.string.share_heading));
        addNote(morePage, getString(R.string.share_note));
        LinearLayout shareRow = new LinearLayout(this);
        shareRow.setOrientation(LinearLayout.HORIZONTAL);
        Button shareBtn = new Button(this);
        shareBtn.setText(R.string.share_send);
        shareBtn.setOnClickListener(v -> shareLook());
        shareRow.addView(shareBtn, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        Button copyBtn = new Button(this);
        copyBtn.setText(R.string.share_copy);
        copyBtn.setOnClickListener(v -> copyLook());
        shareRow.addView(copyBtn, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        morePage.addView(shareRow, matchWrap());
        Button useCode = new Button(this);
        useCode.setText(R.string.share_use);
        useCode.setOnClickListener(v -> showUseCodeDialog());
        morePage.addView(useCode, matchWrap());

        // --- Performance test
        addHeading(morePage, getString(R.string.perf_heading));
        addNote(morePage, getString(R.string.perf_note));
        Button perfBtn = new Button(this);
        perfBtn.setText(R.string.perf_run);
        perfBtn.setOnClickListener(v -> startPerformanceTest());
        morePage.addView(perfBtn, matchWrap());

        addHeading(morePage, getString(R.string.crash_heading));
        addNote(morePage, getString(R.string.crash_note));
        Button crashBtn = new Button(this);
        crashBtn.setText(R.string.crash_share);
        crashBtn.setOnClickListener(v -> shareCrash());
        morePage.addView(crashBtn, matchWrap());

        addHeading(morePage, getString(R.string.about_heading));
        String versionName = "?";
        try {
            versionName = getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (android.content.pm.PackageManager.NameNotFoundException ignored) {
            // shown as ?
        }
        addNote(morePage, getString(R.string.about_version, versionName));

        addHeading(morePage, getString(R.string.layout_heading));
        CheckBox tabsBox = new CheckBox(this);
        tabsBox.setText(R.string.layout_tabs);
        tabsBox.setChecked(prefs.getInt(KEY_TABS, 0) == 1);
        tabsBox.setOnCheckedChangeListener((b, checked) -> {
            if (b.isPressed()) {
                useTabs = checked;
                prefs.edit().putInt(KEY_TABS, checked ? 1 : 0).apply();
                applyLayout();
            }
        });
        morePage.addView(tabsBox, matchWrap());

        fpsHeading = addHeading(morePage, "");
        fpsBar = new NumSeekBar(this);
        ((NumSeekBar) fpsBar).offset = Prefs.MIN_FPS;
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
        morePage.addView(fpsBar, matchWrap());
        fpsNote = addNote(morePage, "");
        addNote(morePage, getString(R.string.fps_footer));

        // --- Backup
        addHeading(morePage, getString(R.string.backup_heading));
        addNote(morePage, getString(R.string.backup_note));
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
        morePage.addView(backupRow, matchWrap());

        // --- Reset
        Button reset = new Button(this);
        reset.setText(R.string.reset_all);
        reset.setOnClickListener(v -> {
            Prefs.resetSettings(prefs);
            refreshUi();
        });
        LinearLayout.LayoutParams resetLp = matchWrap();
        resetLp.setMargins(0, dp(20), 0, 0);
        morePage.addView(reset, resetLp);

        // --- Fade line page
        addNote(fadePage, getString(R.string.fade_intro));
        fadeView = new FadeLineView(this, prefs, screenAspect());
        LinearLayout.LayoutParams boxLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        boxLp.gravity = Gravity.CENTER_HORIZONTAL;
        boxLp.setMargins(0, dp(8), 0, dp(8));
        fadePage.addView(fadeView, boxLp);
        addNote(fadePage, getString(R.string.fade_box_help));

        addHeading(fadePage, getString(R.string.fade_soft_heading));
        fadeSoftBar = addFadeSlider(fadePage, Prefs.KEY_FADE_SOFT);
        addHeading(fadePage, getString(R.string.fade_pull_heading));
        fadePullBar = addFadeSlider(fadePage, Prefs.KEY_FADE_PULL);

        LinearLayout fadeRow = new LinearLayout(this);
        fadeRow.setOrientation(LinearLayout.HORIZONTAL);
        Button swap = new Button(this);
        swap.setText(R.string.fade_swap);
        swap.setOnClickListener(v -> {
            prefs.edit().putInt(Prefs.KEY_FADE_FLIP, prefs.getInt(Prefs.KEY_FADE_FLIP, 0) == 1 ? 0 : 1).apply();
            fadeView.invalidate();
        });
        fadeRow.addView(swap, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        Button clear = new Button(this);
        clear.setText(R.string.fade_clear);
        clear.setOnClickListener(v -> {
            prefs.edit().putInt(Prefs.KEY_FADE_ON, 0).apply();
            fadeView.reload();
        });
        fadeRow.addView(clear, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        fadePage.addView(fadeRow, matchWrap());

        // --- Vignette page
        addNote(vignettePage, getString(R.string.vig_intro));
        vigView = new VignetteView(this, prefs, screenAspect());
        LinearLayout.LayoutParams vigLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        vigLp.gravity = Gravity.CENTER_HORIZONTAL;
        vigLp.setMargins(0, dp(8), 0, dp(8));
        vignettePage.addView(vigView, vigLp);

        LinearLayout colourRow = new LinearLayout(this);
        colourRow.setOrientation(LinearLayout.HORIZONTAL);
        colourRow.setGravity(Gravity.CENTER_VERTICAL);
        View swatch = new View(this);
        vigSwatch = new GradientDrawable();
        vigSwatch.setShape(GradientDrawable.OVAL);
        vigSwatch.setStroke(dp(2), 0xFF888888);
        swatch.setBackground(vigSwatch);
        colourRow.addView(swatch, new LinearLayout.LayoutParams(dp(40), dp(40)));
        Button vigColour = new Button(this);
        vigColour.setText(R.string.vig_colour);
        vigColour.setOnClickListener(v -> chooseVignetteColour());
        colourRow.addView(vigColour, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        vignettePage.addView(colourRow, matchWrap());

        vigAlphaHeading = addHeading(vignettePage, "");
        vigAlphaBar = new NumSeekBar(this);
        vigAlphaBar.setMax(100);
        vigAlphaBar.setOnSeekBarChangeListener(new SimpleSeekListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                vigAlphaHeading.setText(getString(R.string.vig_opacity, progress));
                if (fromUser) {
                    prefs.edit().putInt(Prefs.KEY_VIG_ALPHA, progress).apply();
                    vigView.invalidate();
                }
            }
        });
        vignettePage.addView(vigAlphaBar, matchWrap());
        vigSizeHeading = addHeading(vignettePage, "");
        vigSizeBar = new NumSeekBar(this);
        vigSizeBar.setMax(100);
        vigSizeBar.setOnSeekBarChangeListener(new SimpleSeekListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                vigSizeHeading.setText(getString(R.string.vig_size, progress));
                if (fromUser) {
                    prefs.edit().putInt(Prefs.KEY_VIG_SIZE, progress).apply();
                    vigView.invalidate();
                }
            }
        });
        vignettePage.addView(vigSizeBar, matchWrap());

        selectedTab = Prefs.clamp(prefs.getInt(KEY_TAB, 0), 0, pages.length - 1);
        if (savedInstanceState != null) {
            selectedTab = Prefs.clamp(savedInstanceState.getInt(KEY_TAB, selectedTab), 0, pages.length - 1);
        }
        // --- Motion page
        addNote(motionPage, getString(R.string.motion_intro));
        tiltHeading = addHeading(motionPage, "");
        tiltBar = new NumSeekBar(this);
        tiltBar.setMax(100);
        tiltBar.setOnSeekBarChangeListener(new SimpleSeekListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                tiltHeading.setText(getString(R.string.tilt_heading, progress));
                if (fromUser) {
                    prefs.edit().putInt(Prefs.KEY_TILT, progress).apply();
                }
            }
        });
        motionPage.addView(tiltBar, matchWrap());
        addNote(motionPage, getString(previewMotion.available() ? R.string.tilt_note : R.string.tilt_no_sensor));

        addNumberBoxes(outer);
        useTabs = prefs.getInt(KEY_TABS, 0) == 1;
        openMask = prefs.getInt(KEY_OPEN, 1);   // the first section starts open
        applyLayout();
        refreshUi();
    }

    // ---- Performance test -----------------------------------------------------------------------------

    private SharedPreferences.Editor benchBase(SharedPreferences scratch) {
        SharedPreferences.Editor e = scratch.edit().clear();
        Prefs.putColours(e, Prefs.readColours(prefs), Prefs.readCount(prefs));
        e.putInt(Prefs.KEY_DIRECTION, prefs.getInt(Prefs.KEY_DIRECTION, Prefs.DEF_DIRECTION));
        e.putInt(Prefs.KEY_SPEED, prefs.getInt(Prefs.KEY_SPEED, Prefs.DEF_SPEED));
        e.putInt(Prefs.KEY_BANDS, prefs.getInt(Prefs.KEY_BANDS, Prefs.DEF_BANDS));
        e.putInt(Prefs.KEY_WAVE, prefs.getInt(Prefs.KEY_WAVE, Prefs.DEF_WAVE));
        e.putInt(Prefs.KEY_OALPHA, 60);
        e.putInt(Prefs.KEY_OZOOM, 50);
        e.putLong(Prefs.KEY_CUSTOM_VER, prefs.getLong(Prefs.KEY_CUSTOM_VER, 0L));
        return e;
    }

    private java.util.List<WashRenderer.BenchCase> buildBenchCases() {
        SharedPreferences scratch = getSharedPreferences("bench_tmp", MODE_PRIVATE);
        java.util.List<WashRenderer.BenchCase> cases = new java.util.ArrayList<>();
        cases.add(new WashRenderer.BenchCase("Your current settings", Prefs.load(prefs)));
        SharedPreferences.Editor e = benchBase(scratch);
        e.putInt(Prefs.KEY_OVERLAY, 0).commit();
        cases.add(new WashRenderer.BenchCase("No overlay (colours only)", Prefs.load(scratch)));
        for (int pos = 1; pos < Prefs.OVERLAY_ORDER.length; pos++) {
            int overlay = Prefs.OVERLAY_ORDER[pos];
            if (overlay == Prefs.OVERLAY_CUSTOM && !CustomTile.exists(this)) {
                continue;
            }
            benchBase(scratch).putInt(Prefs.KEY_OVERLAY, overlay).commit();
            cases.add(new WashRenderer.BenchCase(Prefs.OVERLAY_LABELS[overlay], Prefs.load(scratch)));
        }
        String[] extraLabels = {
                "Pumpkins + water ripple 100%", "Pumpkins + blur 100%", "Pumpkins + water light 100%",
                "Pumpkins + fade line", "Pumpkins + vignette", "Water, waves 100%", "Smoke, thickness 100%",
                "Energy, sparking 100%"};
        for (int i = 0; i < extraLabels.length; i++) {
            SharedPreferences.Editor x = benchBase(scratch);
            switch (i) {
                case 0:
                    x.putInt(Prefs.KEY_OVERLAY, 4).putInt(Prefs.KEY_RIPPLE, 100);
                    break;
                case 1:
                    x.putInt(Prefs.KEY_OVERLAY, 4).putInt(Prefs.KEY_OBLUR, 100);
                    break;
                case 2:
                    x.putInt(Prefs.KEY_OVERLAY, 4).putInt(Prefs.KEY_CAUSTIC, 100);
                    break;
                case 3:
                    x.putInt(Prefs.KEY_OVERLAY, 4).putInt(Prefs.KEY_FADE_ON, 1)
                            .putFloat(Prefs.KEY_FADE_AX, 0.2f).putFloat(Prefs.KEY_FADE_AY, 0.5f)
                            .putFloat(Prefs.KEY_FADE_BX, 0.8f).putFloat(Prefs.KEY_FADE_BY, 0.5f)
                            .putFloat(Prefs.KEY_FADE_PX, 0.5f).putFloat(Prefs.KEY_FADE_PY, 0.3f);
                    break;
                case 4:
                    x.putInt(Prefs.KEY_OVERLAY, 4).putInt(Prefs.KEY_VIG_ALPHA, 60);
                    break;
                case 5:
                    x.putInt(Prefs.KEY_OVERLAY, Prefs.OVERLAY_WATER).putInt(Prefs.KEY_AMT_WATER, 100);
                    break;
                case 6:
                    x.putInt(Prefs.KEY_OVERLAY, Prefs.OVERLAY_SMOKE).putInt(Prefs.KEY_AMT_SMOKE, 100);
                    break;
                default:
                    x.putInt(Prefs.KEY_OVERLAY, Prefs.OVERLAY_ENERGY).putInt(Prefs.KEY_AMT_ENERGY, 100);
                    break;
            }
            x.commit();
            cases.add(new WashRenderer.BenchCase(extraLabels[i], Prefs.load(scratch)));
        }
        return cases;
    }

    private String benchHeader() {
        String version = "?";
        try {
            version = getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (android.content.pm.PackageManager.NameNotFoundException ignored) {
            // leave it as ?
        }
        android.util.DisplayMetrics m = getResources().getDisplayMetrics();
        float hz = getWindowManager().getDefaultDisplay().getRefreshRate();
        android.os.PowerManager pm = (android.os.PowerManager) getSystemService(Context.POWER_SERVICE);
        StringBuilder sb = new StringBuilder();
        sb.append("Colour Wash performance test\n");
        sb.append("App version: ").append(version).append("\n");
        sb.append("Phone: ").append(android.os.Build.MANUFACTURER).append(' ').append(android.os.Build.MODEL)
                .append(", Android ").append(android.os.Build.VERSION.RELEASE)
                .append(" (API ").append(android.os.Build.VERSION.SDK_INT).append(")\n");
        sb.append("Screen: ").append(m.widthPixels).append(" x ").append(m.heightPixels)
                .append(" at ").append(Math.round(hz)).append(" Hz\n");
        sb.append("Battery Saver on: ").append(pm != null && pm.isPowerSaveMode()).append("\n");
        sb.append("Picture resolution: ").append(prefs.getInt(Prefs.KEY_RES, Prefs.DEF_RES)).append("% (the test is drawn at this size)\n");
        sb.append("Chosen frame rate: ").append(prefs.getInt(Prefs.KEY_FPS, Prefs.DEF_FPS)).append(" fps\n");
        return sb.toString();
    }

    private void startPerformanceTest() {
        final java.util.List<WashRenderer.BenchCase> cases = buildBenchCases();
        final android.util.DisplayMetrics m = getResources().getDisplayMetrics();
        float res = Prefs.clamp(prefs.getInt(Prefs.KEY_RES, Prefs.DEF_RES), Prefs.MIN_RES, 100) / 100f;
        final int w = Math.round(Math.min(m.widthPixels, m.heightPixels) * res);
        final int h = Math.round(Math.max(m.widthPixels, m.heightPixels) * res);
        final TextView status = new TextView(this);
        status.setPadding(dp(24), dp(16), dp(24), dp(8));
        status.setText(getString(R.string.perf_running, 0, cases.size()));
        final AlertDialog progress = new AlertDialog.Builder(this)
                .setTitle(R.string.perf_title)
                .setView(status)
                .setCancelable(false)
                .create();
        progress.show();
        getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        previewRenderer.setVisible(false);   // so the preview does not compete for the graphics chip
        final WashRenderer bench = new WashRenderer(getApplicationContext());
        bench.runBenchmark(w, h, cases, new WashRenderer.BenchListener() {
            @Override
            public void onProgress(final int done, final int total) {
                runOnUiThread(() -> status.setText(getString(R.string.perf_running, done, total)));
            }

            @Override
            public void onDone(final String body) {
                runOnUiThread(() -> {
                    progress.dismiss();
                    getWindow().clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
                    bench.destroy();
                    previewRenderer.setVisible(true);
                    showBenchReport(benchHeader() + "\n" + body);
                });
            }
        });
    }

    private void showBenchReport(final String report) {
        TextView text = new TextView(this);
        text.setTypeface(Typeface.MONOSPACE);
        text.setTextSize(11);
        text.setText(report);
        text.setTextIsSelectable(true);
        text.setPadding(dp(16), dp(8), dp(16), dp(8));
        ScrollView sv = new ScrollView(this);
        sv.addView(text);
        new AlertDialog.Builder(this)
                .setTitle(R.string.perf_title)
                .setView(sv)
                .setPositiveButton(R.string.perf_share, (d, w) -> {
                    Intent send = new Intent(Intent.ACTION_SEND);
                    send.setType("text/plain");
                    send.putExtra(Intent.EXTRA_TEXT, report);
                    try {
                        startActivity(Intent.createChooser(send, getString(R.string.perf_share)));
                    } catch (ActivityNotFoundException e) {
                        Toast.makeText(this, e.getMessage(), Toast.LENGTH_LONG).show();
                    }
                })
                .setNegativeButton(R.string.perf_close, null)
                .show();
    }

    /** Puts a number box beside every slider (see NumSeekBar) so exact values can be typed. */
    private void addNumberBoxes(ViewGroup parent) {
        for (int i = 0; i < parent.getChildCount(); i++) {
            View child = parent.getChildAt(i);
            if (child instanceof NumSeekBar) {
                NumSeekBar bar = (NumSeekBar) child;
                if (!bar.entry) {
                    continue;
                }
                EditText box = bar.attachEntry(getResources().getDisplayMetrics().density);
                if (parent instanceof LinearLayout && ((LinearLayout) parent).getOrientation() == LinearLayout.HORIZONTAL) {
                    parent.addView(box, i + 1, new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
                    i++;
                } else {
                    ViewGroup.LayoutParams lp = bar.getLayoutParams();
                    parent.removeViewAt(i);
                    LinearLayout row = new LinearLayout(this);
                    row.setOrientation(LinearLayout.HORIZONTAL);
                    row.setGravity(Gravity.CENTER_VERTICAL);
                    row.addView(bar, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                    row.addView(box, new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
                    parent.addView(row, i, lp != null ? lp : matchWrap());
                }
            } else if (child instanceof ViewGroup && !(child instanceof NumSeekBar)) {
                addNumberBoxes((ViewGroup) child);
            }
        }
    }

    // ---- Live preview and sensors ------------------------------------------------------------

    private Prefs.Snapshot previewSnapshot() {
        Prefs.Snapshot s = Prefs.load(prefs);
        s.fps = Math.min(s.fps, 30);   // the preview does not need more than 30 fps
        return s;
    }

    private void pushPreviewSettings() {
        if (previewRenderer != null) {
            previewRenderer.setSettings(previewSnapshot());
        }
    }

    /** Sizes the preview box (screen-shaped) from the slider: 0 hides it, 100 is about half the screen height. */
    private void applyPreviewSize(int percent) {
        previewSizeLabel.setText(getString(R.string.preview_size, percent));
        if (percent <= 0) {
            previewBox.setVisibility(View.GONE);
            return;
        }
        android.util.DisplayMetrics m = getResources().getDisplayMetrics();
        int shortSide = Math.min(m.widthPixels, m.heightPixels);
        int longSide = Math.max(m.widthPixels, m.heightPixels);
        float aspect = shortSide / (float) longSide;
        int h = Math.round(longSide * 0.5f * percent / 100f);
        int w = Math.round(h * aspect);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(w, h);
        lp.gravity = Gravity.CENTER_HORIZONTAL;
        lp.setMargins(0, dp(6), 0, 0);
        previewBox.setLayoutParams(lp);
        previewW = w;
        previewH = h;
        applyPreviewResolution();
        previewBox.setVisibility(View.VISIBLE);
    }

    private int previewW, previewH;

    /** The preview is drawn at the same fraction of its pixels as the wallpaper, so it looks the same. */
    private void applyPreviewResolution() {
        if (previewSurface == null || previewW <= 0) {
            return;
        }
        float f = Prefs.clamp(prefs.getInt(Prefs.KEY_RES, Prefs.DEF_RES), Prefs.MIN_RES, 100) / 100f;
        if (f >= 0.999f) {
            previewSurface.getHolder().setSizeFromLayout();
        } else {
            previewSurface.getHolder().setFixedSize(Math.max(16, Math.round(previewW * f)), Math.max(16, Math.round(previewH * f)));
        }
    }

    private void updatePreviewMotion() {
        if (previewMotion == null) {
            return;
        }
        if (prefs.getInt(Prefs.KEY_TILT, 0) > 0) {
            previewMotion.start();
        } else {
            previewMotion.stop();
        }
    }

    private void updateBatteryControls() {
        int mode = prefs.getInt(Prefs.KEY_BATT_MODE, Prefs.DEF_BATT_MODE);
        battDetails.setVisibility(mode > 0 ? View.VISIBLE : View.GONE);
        battFpsGroup.setVisibility(mode == 1 ? View.VISIBLE : View.GONE);
    }

    @Override
    protected void onResume() {
        super.onResume();
        prefs.registerOnSharedPreferenceChangeListener(prefsListener);
        pushPreviewSettings();
        previewRenderer.setVisible(true);
        updatePreviewMotion();
    }

    @Override
    protected void onPause() {
        prefs.unregisterOnSharedPreferenceChangeListener(prefsListener);
        previewRenderer.setVisible(false);
        previewMotion.stop();
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        previewRenderer.destroy();
        super.onDestroy();
    }

    // ---- Share a look ---------------------------------------------------------------------------------

    private String lookText() throws JSONException {
        return getString(R.string.share_message, LookCode.make(this, prefs));
    }

    private void shareCrash() {
        String report = CrashLog.read(this);
        if (report == null) {
            Toast.makeText(this, R.string.crash_none, Toast.LENGTH_LONG).show();
            return;
        }
        try {
            Intent send = new Intent(Intent.ACTION_SEND);
            send.setType("text/plain");
            send.putExtra(Intent.EXTRA_TEXT, report);
            startActivity(Intent.createChooser(send, getString(R.string.crash_share)));
        } catch (ActivityNotFoundException e) {
            Toast.makeText(this, getString(R.string.export_failed, e.getMessage()), Toast.LENGTH_LONG).show();
        }
    }

    private void shareLook() {
        try {
            Intent send = new Intent(Intent.ACTION_SEND);
            send.setType("text/plain");
            send.putExtra(Intent.EXTRA_TEXT, lookText());
            startActivity(Intent.createChooser(send, getString(R.string.share_send)));
        } catch (JSONException | ActivityNotFoundException e) {
            Toast.makeText(this, getString(R.string.export_failed, e.getMessage()), Toast.LENGTH_LONG).show();
        }
    }

    private void copyLook() {
        try {
            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            cm.setPrimaryClip(ClipData.newPlainText("Colour Wash look", lookText()));
            Toast.makeText(this, R.string.share_copied, Toast.LENGTH_SHORT).show();
        } catch (JSONException e) {
            Toast.makeText(this, getString(R.string.export_failed, e.getMessage()), Toast.LENGTH_LONG).show();
        }
    }

    private void showUseCodeDialog() {
        final EditText input = new EditText(this);
        input.setHint(R.string.share_hint);
        input.setMinLines(3);
        input.setGravity(Gravity.TOP | Gravity.START);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        // If a look code is already on the clipboard, start with it.
        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm != null && cm.hasPrimaryClip() && cm.getPrimaryClip() != null
                && cm.getPrimaryClip().getItemCount() > 0) {
            CharSequence clip = cm.getPrimaryClip().getItemAt(0).coerceToText(this);
            if (clip != null && clip.toString().contains(LookCode.PREFIX)) {
                input.setText(clip);
            }
        }
        FrameLayout wrap = new FrameLayout(this);
        wrap.setPadding(dp(20), dp(8), dp(20), 0);
        wrap.addView(input, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        new AlertDialog.Builder(this)
                .setTitle(R.string.share_use)
                .setMessage(R.string.share_use_message)
                .setView(wrap)
                .setPositiveButton(R.string.import_button, (d, w) -> {
                    try {
                        String json = LookCode.decode(input.getText().toString());
                        SettingsIO.apply(this, prefs, json);
                        refreshUi();
                        Toast.makeText(this, R.string.share_applied, Toast.LENGTH_SHORT).show();
                    } catch (JSONException e) {
                        Toast.makeText(this, getString(R.string.import_failed, e.getMessage()), Toast.LENGTH_LONG).show();
                    }
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void selectTab(int index) {
        selectedTab = index;
        prefs.edit().putInt(KEY_TAB, index).apply();
        applyLayout();
    }

    /** Shows either the tab strip with one page, or a list of collapsible sections. */
    private void applyLayout() {
        stripScroll.setVisibility(useTabs ? View.VISIBLE : View.GONE);
        for (int i = 0; i < pages.length; i++) {
            boolean show = useTabs ? i == selectedTab : ((openMask >> i) & 1) == 1;
            pages[i].setVisibility(show ? View.VISIBLE : View.GONE);
            tabButtons[i].setEnabled(i != selectedTab);
            headers[i].setVisibility(useTabs ? View.GONE : View.VISIBLE);
            headers[i].setText((show ? "▾   " : "▸   ") + tabNames[i]);
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putInt(KEY_TAB, selectedTab);
    }

    private float screenAspect() {
        android.util.DisplayMetrics m = getResources().getDisplayMetrics();
        int w = Math.min(m.widthPixels, m.heightPixels);
        int h = Math.max(m.widthPixels, m.heightPixels);
        return w / (float) h;
    }

    // ---- Keeping the widgets in step with the stored settings ---------------------------------

    /** Pushes the stored settings back into every widget. */
    private void refreshUi() {
        refreshColours();
        directionSpinner.setSelection(prefs.getInt(Prefs.KEY_DIRECTION, Prefs.DEF_DIRECTION));
        speedBar.setProgress(prefs.getInt(Prefs.KEY_SPEED, Prefs.DEF_SPEED));
        bandsBar.setProgress(prefs.getInt(Prefs.KEY_BANDS, Prefs.DEF_BANDS));
        waveBar.setProgress(prefs.getInt(Prefs.KEY_WAVE, Prefs.DEF_WAVE));
        overlaySpinner.setSelection(Prefs.overlayPosition(Prefs.clamp(
                prefs.getInt(Prefs.KEY_OVERLAY, Prefs.DEF_OVERLAY), 0, Prefs.OVERLAY_LABELS.length - 1)));
        opacityBar.setProgress(prefs.getInt(Prefs.KEY_OALPHA, Prefs.DEF_OALPHA));
        zoomBar.setProgress(prefs.getInt(Prefs.KEY_OZOOM, Prefs.DEF_OZOOM));
        int fps = Prefs.clamp(prefs.getInt(Prefs.KEY_FPS, Prefs.DEF_FPS), Prefs.MIN_FPS, Prefs.MAX_FPS);
        fpsBar.setProgress(fps - Prefs.MIN_FPS);
        updateFpsText(fps);
        updateOpacityText();
        fadeSoftBar.setProgress(prefs.getInt(Prefs.KEY_FADE_SOFT, Prefs.DEF_FADE_SOFT));
        fadePullBar.setProgress(prefs.getInt(Prefs.KEY_FADE_PULL, Prefs.DEF_FADE_PULL));
        fadeView.reload();
        rotBar.setProgress(prefs.getInt(Prefs.KEY_OROT, Prefs.DEF_OROT));
        blurBar.setProgress(prefs.getInt(Prefs.KEY_OBLUR, Prefs.DEF_OBLUR));
        rotHeading.setText(getString(R.string.overlay_rotation, rotBar.getProgress()));
        blurHeading.setText(getString(R.string.overlay_blur, blurBar.getProgress()));
        rippleBar.setProgress(prefs.getInt(Prefs.KEY_RIPPLE, 0));
        rippleHeading.setText(getString(R.string.overlay_ripple, rippleBar.getProgress()));
        for (int i = 0; i < amtBars.length; i++) {
            amtBars[i].setProgress(prefs.getInt(AMT_KEY[i], Prefs.DEF_AMT));
            amtHeadings[i].setText(getString(AMT_LABEL[i], amtBars[i].getProgress()));
        }
        int res = Prefs.clamp(prefs.getInt(Prefs.KEY_RES, Prefs.DEF_RES), Prefs.MIN_RES, 100);
        resBar.setProgress(res - Prefs.MIN_RES);
        resHeading.setText(getString(R.string.res_value, res));
        tiltBar.setProgress(prefs.getInt(Prefs.KEY_TILT, 0));
        tiltHeading.setText(getString(R.string.tilt_heading, tiltBar.getProgress()));
        int battLevel = Prefs.clamp(prefs.getInt(Prefs.KEY_BATT_LEVEL, Prefs.DEF_BATT_LEVEL), 5, 50);
        battLevelBar.setProgress(battLevel - 5);
        battLevelHeading.setText(getString(R.string.batt_level, battLevel));
        int battFps = Prefs.clamp(prefs.getInt(Prefs.KEY_BATT_FPS, Prefs.DEF_BATT_FPS), Prefs.MIN_FPS, Prefs.MAX_FPS);
        battFpsBar.setProgress(battFps - Prefs.MIN_FPS);
        battFpsHeading.setText(getString(R.string.batt_fps, battFps));
        battSaverBox.setChecked(prefs.getInt(Prefs.KEY_BATT_SAVER, 1) == 1);
        battModeSpinner.setSelection(Prefs.clamp(prefs.getInt(Prefs.KEY_BATT_MODE, Prefs.DEF_BATT_MODE), 0, 2));
        updateBatteryControls();
        updateOverlayControls();
        causBar.setProgress(prefs.getInt(Prefs.KEY_CAUSTIC, 0));
        causHeading.setText(getString(R.string.overlay_caustic, causBar.getProgress()));
        invertBox.setChecked(prefs.getInt(Prefs.KEY_CUSTOM_INVERT, 0) == 1);
        whiteBox.setChecked(prefs.getInt(Prefs.KEY_CUSTOM_WHITE, 0) == 1);
        refreshTilePreview();
        vigAlphaBar.setProgress(prefs.getInt(Prefs.KEY_VIG_ALPHA, Prefs.DEF_VIG_ALPHA));
        vigSizeBar.setProgress(prefs.getInt(Prefs.KEY_VIG_SIZE, Prefs.DEF_VIG_SIZE));
        vigAlphaHeading.setText(getString(R.string.vig_opacity, vigAlphaBar.getProgress()));
        vigSizeHeading.setText(getString(R.string.vig_size, vigSizeBar.getProgress()));
        vigSwatch.setColor(prefs.getInt(Prefs.KEY_VIG_COLOUR, Prefs.DEF_VIG_COLOUR) | 0xFF000000);
        vigView.reload();
    }

    private void refreshTilePreview() {
        Bitmap b = CustomTile.loadGrey(this);
        if (b == null) {
            tilePreview.setImageDrawable(null);
        } else {
            tilePreview.setImageBitmap(b);
        }
    }

    private void chooseVignetteColour() {
        int current = prefs.getInt(Prefs.KEY_VIG_COLOUR, Prefs.DEF_VIG_COLOUR);
        ColourPickerDialog.show(this, getString(R.string.vig_colour), current, colour -> {
            prefs.edit().putInt(Prefs.KEY_VIG_COLOUR, colour | 0xFF000000).apply();
            vigSwatch.setColor(colour | 0xFF000000);
            vigView.reload();
        });
    }

    private void startImagePick() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("image/*");
        try {
            startActivityForResult(intent, REQ_IMAGE);
        } catch (ActivityNotFoundException e) {
            Toast.makeText(this, getString(R.string.custom_failed, "no file picker found"), Toast.LENGTH_LONG).show();
        }
    }

    private CheckBox addCheck(LinearLayout page, int label, final String key) {
        CheckBox box = new CheckBox(this);
        box.setText(label);
        box.setOnCheckedChangeListener((b, checked) -> {
            if (b.isPressed()) {
                prefs.edit().putInt(key, checked ? 1 : 0).apply();
            }
        });
        page.addView(box, matchWrap());
        return box;
    }

    private void refreshColours() {
        int count = Prefs.readCount(prefs);
        int[] raw = Prefs.readColours(prefs);
        for (int i = 0; i < Prefs.SLOTS; i++) {
            dotBg[i].setColor(raw[i]);
            dots[i].setVisibility(Prefs.isActive(i, count) ? View.VISIBLE : View.GONE);
        }
        blend.setColours(Prefs.expand(raw, count));
        blend.setCross(Prefs.readCrossX(prefs), Prefs.readCrossY(prefs));
        if (crossView != null) {
            crossView.reload();
        }
        if (vigView != null) {
            vigView.reload();
        }
        countBar.setProgress(count - Prefs.MIN_COLOURS);
        countHeading.setText(getString(R.string.count_heading, count));
        if (fadeView != null) {
            fadeView.reload();
        }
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
        if (requestCode == REQ_IMAGE) {
            try {
                CustomTile.importPicture(this, uri, prefs);
                refreshTilePreview();
                if (prefs.getInt(Prefs.KEY_OVERLAY, Prefs.DEF_OVERLAY) != Prefs.OVERLAY_CUSTOM) {
                    prefs.edit().putInt(Prefs.KEY_OVERLAY, Prefs.OVERLAY_CUSTOM).apply();
                    overlaySpinner.setSelection(Prefs.overlayPosition(Prefs.OVERLAY_CUSTOM));
                    updateOverlayControls();
                }
            } catch (IOException | RuntimeException e) {
                Toast.makeText(this, getString(R.string.custom_failed, e.getMessage()), Toast.LENGTH_LONG).show();
            }
            return;
        }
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
            out.write(SettingsIO.export(this, prefs).getBytes(StandardCharsets.UTF_8));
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
                        SettingsIO.apply(this, prefs, text);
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

    /** Shows the extra slider (if any) that belongs to the overlay that is currently chosen. */
    private void updateOverlayControls() {
        int overlay = prefs.getInt(Prefs.KEY_OVERLAY, Prefs.DEF_OVERLAY);
        for (int i = 0; i < amtGroups.length; i++) {
            if (amtGroups[i] != null) {
                amtGroups[i].setVisibility(AMT_OVERLAY[i] == overlay ? View.VISIBLE : View.GONE);
            }
        }
    }

    /** The overlay list, shown in Prefs.OVERLAY_ORDER; what is stored is the overlay's own index. */
    private Spinner addOverlaySpinner(LinearLayout page) {
        String[] labels = new String[Prefs.OVERLAY_ORDER.length];
        for (int i = 0; i < labels.length; i++) {
            labels[i] = Prefs.OVERLAY_LABELS[Prefs.OVERLAY_ORDER[i]];
        }
        Spinner spinner = new Spinner(this);
        ArrayAdapter<String> adapter = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, labels);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spinner.setAdapter(adapter);
        spinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                int overlay = Prefs.OVERLAY_ORDER[position];
                if (overlay != prefs.getInt(Prefs.KEY_OVERLAY, Prefs.DEF_OVERLAY)) {
                    prefs.edit().putInt(Prefs.KEY_OVERLAY, overlay).apply();
                }
                updateOverlayControls();
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {
            }
        });
        page.addView(spinner, matchWrap());
        return spinner;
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
        SeekBar bar = new NumSeekBar(this);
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

    private SeekBar addFadeSlider(LinearLayout page, final String key) {
        SeekBar bar = new NumSeekBar(this);
        bar.setMax(100);
        bar.setOnSeekBarChangeListener(new SimpleSeekListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (fromUser) {
                    prefs.edit().putInt(key, progress).apply();
                    fadeView.invalidate();
                }
            }
        });
        page.addView(bar, matchWrap());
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
