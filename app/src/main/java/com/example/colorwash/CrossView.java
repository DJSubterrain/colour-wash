package com.example.colorwash;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;

/**
 * A crosshair laid over the colour preview. Drag its centre to choose where the middle of the blend
 * sits. Touches away from the centre are left alone so the colour dots underneath still work.
 */
final class CrossView extends View {
    interface Listener {
        void onCrossChanged(float x, float y);
    }

    private final SharedPreferences prefs;
    private final Listener listener;
    private final float density;
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
    private float cx = 0.5f;
    private float cy = 0.5f;
    private boolean dragging;
    private long lastSave;

    CrossView(Context context, SharedPreferences prefs, Listener listener) {
        super(context);
        this.prefs = prefs;
        this.listener = listener;
        this.density = context.getResources().getDisplayMetrics().density;
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeWidth(1.5f * density);
        ring.setStyle(Paint.Style.STROKE);
        reload();
    }

    void reload() {
        cx = Prefs.readCrossX(prefs);
        cy = Prefs.readCrossY(prefs);
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float w = getWidth();
        float h = getHeight();
        float x = cx * w;
        float y = cy * h;
        float gap = 14 * density;
        for (int pass = 0; pass < 2; pass++) {
            line.setColor(pass == 0 ? 0x66000000 : 0xE6FFFFFF);
            line.setStrokeWidth((pass == 0 ? 3.5f : 1.5f) * density);
            ring.setColor(line.getColor());
            ring.setStrokeWidth(line.getStrokeWidth());
            canvas.drawLine(0, y, x - gap, y, line);
            canvas.drawLine(x + gap, y, w, y, line);
            canvas.drawLine(x, 0, x, y - gap, line);
            canvas.drawLine(x, y + gap, x, h, line);
            canvas.drawCircle(x, y, gap, ring);
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        float w = getWidth();
        float h = getHeight();
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: {
                float dx = e.getX() - cx * w;
                float dy = e.getY() - cy * h;
                float reach = 32 * density;
                if (dx * dx + dy * dy > reach * reach) {
                    return false;   // not on the crosshair: let the dots underneath have it
                }
                dragging = true;
                if (getParent() != null) {
                    getParent().requestDisallowInterceptTouchEvent(true);
                }
                return true;
            }
            case MotionEvent.ACTION_MOVE:
                if (dragging) {
                    move(e.getX() / w, e.getY() / h, false);
                }
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                if (dragging) {
                    move(e.getX() / w, e.getY() / h, true);
                }
                dragging = false;
                return true;
            default:
                return true;
        }
    }

    private void move(float x, float y, boolean force) {
        cx = Math.max(Prefs.MIN_CROSS, Math.min(Prefs.MAX_CROSS, x));
        cy = Math.max(Prefs.MIN_CROSS, Math.min(Prefs.MAX_CROSS, y));
        listener.onCrossChanged(cx, cy);
        invalidate();
        if (force || SystemClock.uptimeMillis() - lastSave > 80) {
            prefs.edit().putFloat(Prefs.KEY_CROSS_X, cx).putFloat(Prefs.KEY_CROSS_Y, cy).apply();
            lastSave = SystemClock.uptimeMillis();
        }
    }
}
