package com.example.colorwash;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.View;

/** A screen-shaped preview of the colours with the vignette on top. */
final class VignetteView extends View {
    private static final int N = 32;
    private static final int MASK_W = 40;

    private final SharedPreferences prefs;
    private final float density;
    private final float aspect;
    private final int maskH;
    private final Bitmap blendBitmap = Bitmap.createBitmap(N, N, Bitmap.Config.ARGB_8888);
    private final int[] blendPixels = new int[N * N];
    private final Bitmap vigBitmap;
    private final int[] vigPixels;
    private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
    private final Path clip = new Path();
    private final RectF rect = new RectF();
    private int[] slots = Prefs.DEFAULT_COLORS.clone();

    VignetteView(Context context, SharedPreferences prefs, float screenAspect) {
        super(context);
        this.prefs = prefs;
        this.density = context.getResources().getDisplayMetrics().density;
        this.aspect = screenAspect;
        this.maskH = Math.max(8, Math.round(MASK_W / screenAspect));
        this.vigBitmap = Bitmap.createBitmap(MASK_W, maskH, Bitmap.Config.ARGB_8888);
        this.vigPixels = new int[MASK_W * maskH];
    }

    /** Re-reads the settings and redraws. */
    void reload() {
        slots = Prefs.expand(Prefs.readColours(prefs), Prefs.readCount(prefs));
        invalidate();
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int available = MeasureSpec.getMode(widthSpec) == MeasureSpec.UNSPECIFIED
                ? Math.round(240 * density) : MeasureSpec.getSize(widthSpec);
        float maxHeight = 360 * density;
        int w = Math.round(Math.min(available, maxHeight * aspect));
        setMeasuredDimension(w, Math.round(w / aspect));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float radius = 12 * density;
        rect.set(0, 0, getWidth(), getHeight());
        clip.reset();
        clip.addRoundRect(rect, radius, radius, Path.Direction.CW);
        canvas.save();
        canvas.clipPath(clip);

        BlendView.fill(slots, blendPixels, N, Prefs.readCrossX(prefs), Prefs.readCrossY(prefs));
        blendBitmap.setPixels(blendPixels, 0, N, 0, 0, N, N);
        canvas.drawBitmap(blendBitmap, null, rect, paint);

        float alpha = Prefs.clamp(prefs.getInt(Prefs.KEY_VIG_ALPHA, Prefs.DEF_VIG_ALPHA), 0, 100) / 100f;
        if (alpha > 0f) {
            float size = Prefs.vignetteSize(prefs.getInt(Prefs.KEY_VIG_SIZE, Prefs.DEF_VIG_SIZE));
            int rgb = prefs.getInt(Prefs.KEY_VIG_COLOUR, Prefs.DEF_VIG_COLOUR) & 0xFFFFFF;
            for (int j = 0; j < maskH; j++) {
                for (int i = 0; i < MASK_W; i++) {
                    float w = Prefs.vignetteWeight((i + 0.5f) / MASK_W, (j + 0.5f) / maskH, size);
                    vigPixels[j * MASK_W + i] = Color.argb(Math.round(w * alpha * 255f), Color.red(rgb), Color.green(rgb), Color.blue(rgb));
                }
            }
            vigBitmap.setPixels(vigPixels, 0, MASK_W, 0, 0, MASK_W, maskH);
            canvas.drawBitmap(vigBitmap, null, rect, paint);
        }
        canvas.restore();
    }
}
