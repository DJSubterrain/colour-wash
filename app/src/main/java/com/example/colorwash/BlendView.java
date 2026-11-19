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

    BlendView(Context context, float cornerDp) {
        super(context);
        cornerPx = cornerDp * context.getResources().getDisplayMetrics().density;
    }

    /** Takes all six slot colours, already filled in (see {@link Prefs#expand}). */
    void setColours(int[] expandedSlots) {
        slots = expandedSlots.clone();
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        for (int y = 0; y < N; y++) {
            float fy = y / (float) (N - 1);
            for (int x = 0; x < N; x++) {
                float fx = x / (float) (N - 1);
                int top = row(slots[0], slots[1], slots[2], fx);
                int bottom = row(slots[5], slots[4], slots[3], fx);
                pixels[y * N + x] = lerp(top, bottom, fy);
            }
        }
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
