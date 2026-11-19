package com.example.colorwash;

import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.Color;
import android.text.Editable;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;

import java.util.Locale;

/**
 * Colour chooser: a hue wheel, saturation and brightness sliders (each with a percentage readout
 * beside it so values can be judged more finely than by the slider position), and a hex box.
 */
final class ColourPickerDialog {

    interface Callback {
        void onColour(int colour);
    }

    private final Activity activity;
    private final float density;
    private final float[] hsv = new float[3];

    private ColourWheelView wheel;
    private TextView hueText;
    private EditText hex;
    private SeekBar satBar;
    private SeekBar valBar;
    private TextView satText;
    private TextView valText;
    private boolean busy;

    private ColourPickerDialog(Activity activity) {
        this.activity = activity;
        this.density = activity.getResources().getDisplayMetrics().density;
    }

    static void show(Activity activity, String title, int initial, Callback callback) {
        new ColourPickerDialog(activity).open(title, initial, callback);
    }

    private int dp(int v) {
        return Math.round(v * density);
    }

    private void open(String title, int initial, final Callback callback) {
        Color.colorToHSV(initial, hsv);

        LinearLayout box = new LinearLayout(activity);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(8), dp(20), dp(8));

        wheel = new ColourWheelView(activity);
        LinearLayout.LayoutParams wheelLp = new LinearLayout.LayoutParams(dp(240), dp(240));
        wheelLp.gravity = Gravity.CENTER_HORIZONTAL;
        box.addView(wheel, wheelLp);

        hueText = new TextView(activity);
        hueText.setGravity(Gravity.CENTER);
        hueText.setPadding(0, dp(4), 0, dp(4));
        box.addView(hueText, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        hex = new EditText(activity);
        hex.setHint(R.string.hex_hint);
        hex.setSingleLine(true);
        hex.setGravity(Gravity.CENTER);
        hex.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        hex.setFilters(new InputFilter[]{new InputFilter.LengthFilter(7)});
        box.addView(hex, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        satText = new TextView(activity);
        valText = new TextView(activity);
        satBar = addSliderRow(box, activity.getString(R.string.saturation), satText);
        valBar = addSliderRow(box, activity.getString(R.string.brightness), valText);

        satBar.setProgress(Math.round(hsv[1] * 100f));
        valBar.setProgress(Math.round(hsv[2] * 100f));

        wheel.setListener(new ColourWheelView.Listener() {
            @Override
            public void onHueChanged(float hue) {
                hsv[0] = hue;
                sync(true);
            }
        });

        SeekBar.OnSeekBarChangeListener sliders = new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (!fromUser) {
                    return;
                }
                hsv[1] = satBar.getProgress() / 100f;
                hsv[2] = valBar.getProgress() / 100f;
                sync(true);
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {
            }
        };
        satBar.setOnSeekBarChangeListener(sliders);
        valBar.setOnSeekBarChangeListener(sliders);

        hex.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable e) {
                if (busy) {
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
                    Color.colorToHSV(Color.parseColor(text), hsv);
                } catch (IllegalArgumentException ignored) {
                    return;   // not a valid colour yet; keep the last good one
                }
                busy = true;
                satBar.setProgress(Math.round(hsv[1] * 100f));
                valBar.setProgress(Math.round(hsv[2] * 100f));
                busy = false;
                sync(false);
            }
        });

        sync(true);

        ScrollView scroll = new ScrollView(activity);
        scroll.addView(box);
        new AlertDialog.Builder(activity)
                .setTitle(title)
                .setView(scroll)
                .setPositiveButton(android.R.string.ok,
                        (d, w) -> callback.onColour(Color.HSVToColor(hsv)))
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    /** Refreshes the wheel, the readouts and (optionally) the hex box from {@link #hsv}. */
    private void sync(boolean updateHex) {
        int colour = Color.HSVToColor(hsv);
        wheel.setHsv(hsv[0], colour);
        hueText.setText(String.format(Locale.US, "Hue: %d°", Math.round(hsv[0])));
        satText.setText(String.format(Locale.US, "%d%%", Math.round(hsv[1] * 100f)));
        valText.setText(String.format(Locale.US, "%d%%", Math.round(hsv[2] * 100f)));
        if (updateHex) {
            busy = true;
            hex.setText(String.format(Locale.US, "#%06X", colour & 0xFFFFFF));
            busy = false;
        }
    }

    /** A label, then a slider with its percentage on the right. */
    private SeekBar addSliderRow(LinearLayout parent, String label, TextView valueText) {
        TextView t = new TextView(activity);
        t.setText(label);
        t.setPadding(0, dp(12), 0, 0);
        parent.addView(t, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        SeekBar bar = new SeekBar(activity);
        bar.setMax(100);
        row.addView(bar, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        valueText.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        valueText.setTextSize(16);
        valueText.setMinWidth(dp(52));
        row.addView(valueText, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        parent.addView(row, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return bar;
    }
}
