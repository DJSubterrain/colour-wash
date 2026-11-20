package com.example.colorwash;

import android.content.Context;
import android.text.InputType;
import android.view.Gravity;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.SeekBar;

/**
 * A slider that can also be typed into. {@link #attachEntry} gives it a small number box; typing a
 * value (then pressing Done, or tapping elsewhere) moves the slider and saves it exactly as if the
 * slider had been dragged.
 */
final class NumSeekBar extends SeekBar {
    private OnSeekBarChangeListener inner;
    private EditText edit;
    /** The number shown is progress + offset (for sliders whose range does not start at 0). */
    int offset;
    /** False for the few sliders that should not get a number box. */
    boolean entry = true;

    NumSeekBar(Context context) {
        super(context);
        super.setOnSeekBarChangeListener(new OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                if (inner != null) {
                    inner.onProgressChanged(bar, progress, fromUser);
                }
                showValue();
            }

            @Override
            public void onStartTrackingTouch(SeekBar bar) {
                if (inner != null) {
                    inner.onStartTrackingTouch(bar);
                }
            }

            @Override
            public void onStopTrackingTouch(SeekBar bar) {
                if (inner != null) {
                    inner.onStopTrackingTouch(bar);
                }
            }
        });
    }

    @Override
    public void setOnSeekBarChangeListener(OnSeekBarChangeListener l) {
        inner = l;
    }

    EditText attachEntry(float density) {
        edit = new EditText(getContext());
        edit.setInputType(InputType.TYPE_CLASS_NUMBER);
        edit.setSelectAllOnFocus(true);
        edit.setSingleLine(true);
        edit.setGravity(Gravity.CENTER);
        edit.setTextSize(14);
        edit.setImeOptions(EditorInfo.IME_ACTION_DONE);
        edit.setMinWidth(Math.round(64 * density));
        edit.setOnEditorActionListener((v, action, event) -> {
            if (action == EditorInfo.IME_ACTION_DONE) {
                commit();
                InputMethodManager imm = (InputMethodManager) getContext().getSystemService(Context.INPUT_METHOD_SERVICE);
                if (imm != null) {
                    imm.hideSoftInputFromWindow(v.getWindowToken(), 0);
                }
                v.clearFocus();
                return true;
            }
            return false;
        });
        edit.setOnFocusChangeListener((v, hasFocus) -> {
            if (!hasFocus) {
                commit();
            }
        });
        showValue();
        return edit;
    }

    private void showValue() {
        if (edit != null && !edit.hasFocus()) {
            edit.setText(String.valueOf(getProgress() + offset));
        }
    }

    /** Applies what was typed (clamped to the slider's range) and tidies the box. */
    private void commit() {
        String typed = edit.getText().toString().trim();
        if (!typed.isEmpty()) {
            try {
                int value = Integer.parseInt(typed);
                int progress = Math.max(0, Math.min(getMax(), value - offset));
                setProgress(progress);
                // Setting the progress by code is not a "user" change, so run the listener as one
                // (this is what saves the value).
                if (inner != null) {
                    inner.onProgressChanged(this, progress, true);
                }
            } catch (NumberFormatException ignored) {
                // leave the slider as it is
            }
        }
        edit.setText(String.valueOf(getProgress() + offset));
    }
}
