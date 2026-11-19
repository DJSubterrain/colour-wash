package com.example.colorwash;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.View;

/** Shows the six-point blend (top row left to right, then bottom row) with rounded corners. */
final class BlendView extends View {
    private static final int N = 32;

    private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
    private final Path clip = new Path();
    private final RectF rect = new RectF();
    private final Bitmap bitmap = Bitmap.createBitmap(N, N, Bitmap.Config.ARGB_8888);
    private final int[] pixels = new int[N * N];
    private final float cornerPx;
    private int[] slots = Prefs.DEFAULT_COLORS.clone();
    private float crossX = 0.5f;
    private float crossY = 0.5f;

    BlendView(Context context, float cornerDp) {
        super(context);
        cornerPx = cornerDp * context.getResources().getDisplayMetrics().density;
    }

    /** Takes all six slot colours, already filled in (see {@link Prefs#expand}). */
    void setColours(int[] expandedSlots) {
        slots = expandedSlots.clone();
        invalidate();
    }

    /** Where the middle of the blend sits (each 0..1, 0.5 = the centre). */
    void setCross(float x, float y) {
        crossX = x;
        crossY = y;
        invalidate();
    }

    /** Moves the blend's midpoint (0.5) to position c; same maths as the shader's bias(). */
    static float bias(float f, float c) {
        float p = (2f * c - 1f) / (1f - c);
        return f / (p * (1f - f) + 1f);
    }

    /** Fills pixels (n * n, row by row from the top) with the blend of the six slot colours. */
    static void fill(int[] slots, int[] pixels, int n, float crossX, float crossY) {
        for (int y = 0; y < n; y++) {
            float fy = bias(y / (float) (n - 1), crossY);
            for (int x = 0; x < n; x++) {
                float fx = bias(x / (float) (n - 1), crossX);
                int top = row(slots[0], slots[1], slots[2], fx);
                int bottom = row(slots[5], slots[4], slots[3], fx);
                pixels[y * n + x] = lerp(top, bottom, fy);
            }
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        fill(slots, pixels, N, crossX, crossY);
        bitmap.setPixels(pixels, 0, N, 0, 0, N, N);

        rect.set(0, 0, getWidth(), getHeight());
        clip.reset();
        clip.addRoundRect(rect, cornerPx, cornerPx, Path.Direction.CW);
        canvas.save();
        canvas.clipPath(clip);
        canvas.drawBitmap(bitmap, null, rect, paint);
        canvas.restore();
    }

    // Same maths as the shader: smooth steps between neighbouring points along a row.
    private static int row(int a, int b, int c, float fx) {
        return fx < 0.5f
                ? lerp(a, b, smooth(fx / 0.5f))
                : lerp(b, c, smooth((fx - 0.5f) / 0.5f));
    }

    private static float smooth(float t) {
        return t * t * (3f - 2f * t);
    }

    private static int lerp(int a, int b, float t) {
        int r = Math.round(Color.red(a) + (Color.red(b) - Color.red(a)) * t);
        int g = Math.round(Color.green(a) + (Color.green(b) - Color.green(a)) * t);
        int bl = Math.round(Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t);
        return Color.rgb(r, g, bl);
    }
}
