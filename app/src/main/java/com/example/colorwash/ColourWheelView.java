package com.example.colorwash;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.SweepGradient;
import android.view.MotionEvent;
import android.view.View;

/**
 * A hue ring with a draggable marker. The disc in the middle shows the colour currently chosen
 * (hue from the ring, plus whatever saturation and brightness the sliders give it).
 */
final class ColourWheelView extends View {

    interface Listener {
        void onHueChanged(float hue);
    }

    private static final int[] HUES = new int[7];

    static {
        for (int i = 0; i < HUES.length; i++) {
            HUES[i] = Color.HSVToColor(new float[]{i * 60f, 1f, 1f});
        }
    }

    private final Paint ringPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint discPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint thumbFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint thumbRing = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint outline = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float density;

    private Listener listener;
    private float hue;
    private int centreColour = Color.WHITE;
    private boolean dragging;
    private float cx;
    private float cy;
    private float outer;
    private float thickness;

    ColourWheelView(Context context) {
        super(context);
        density = context.getResources().getDisplayMetrics().density;
        ringPaint.setStyle(Paint.Style.STROKE);
        discPaint.setStyle(Paint.Style.FILL);
        thumbFill.setStyle(Paint.Style.FILL);
        thumbRing.setStyle(Paint.Style.STROKE);
        thumbRing.setColor(Color.WHITE);
        thumbRing.setStrokeWidth(3 * density);
        outline.setStyle(Paint.Style.STROKE);
        outline.setColor(0x44000000);
        outline.setStrokeWidth(1.5f * density);
    }

    void setListener(Listener l) {
        listener = l;
    }

    /** Sets the marker position (hue in degrees) and the colour shown in the centre. */
    void setHsv(float hueDegrees, int centre) {
        hue = hueDegrees;
        centreColour = centre;
        invalidate();
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        cx = w / 2f;
        cy = h / 2f;
        outer = Math.min(w, h) / 2f - 6 * density;
        thickness = outer * 0.27f;
        ringPaint.setStrokeWidth(thickness);
        // A sweep gradient starts at 3 o'clock and runs clockwise, the same direction as an angle
        // measured with atan2 on screen coordinates, so the angle on screen is the hue.
        ringPaint.setShader(new SweepGradient(cx, cy, HUES, null));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float mid = outer - thickness / 2f;
        canvas.drawCircle(cx, cy, mid, ringPaint);
        canvas.drawCircle(cx, cy, outer, outline);
        canvas.drawCircle(cx, cy, outer - thickness, outline);

        float discRadius = outer - thickness - 8 * density;
        discPaint.setColor(centreColour);
        canvas.drawCircle(cx, cy, discRadius, discPaint);
        canvas.drawCircle(cx, cy, discRadius, outline);

        double angle = Math.toRadians(hue);
        float tx = cx + (float) Math.cos(angle) * mid;
        float ty = cy + (float) Math.sin(angle) * mid;
        thumbFill.setColor(Color.HSVToColor(new float[]{hue, 1f, 1f}));
        float r = thickness * 0.42f;
        canvas.drawCircle(tx, ty, r, thumbFill);
        canvas.drawCircle(tx, ty, r + 1.5f * density, outline);
        canvas.drawCircle(tx, ty, r, thumbRing);
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        float dx = e.getX() - cx;
        float dy = e.getY() - cy;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: {
                double dist = Math.hypot(dx, dy);
                float slack = 12 * density;
                if (dist >= outer - thickness - slack && dist <= outer + slack) {
                    dragging = true;
                    if (getParent() != null) {
                        getParent().requestDisallowInterceptTouchEvent(true);
                    }
                    updateHue(dx, dy);
                    return true;
                }
                return false;
            }
            case MotionEvent.ACTION_MOVE:
                if (dragging) {
                    updateHue(dx, dy);
                    return true;
                }
                return false;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL: {
                boolean was = dragging;
                dragging = false;
                return was;
            }
            default:
                return dragging;
        }
    }

    private void updateHue(float dx, float dy) {
        float deg = (float) Math.toDegrees(Math.atan2(dy, dx));
        if (deg < 0) {
            deg += 360f;
        }
        hue = Math.min(359.9f, deg);
        invalidate();
        if (listener != null) {
            listener.onHueChanged(hue);
        }
    }
}
