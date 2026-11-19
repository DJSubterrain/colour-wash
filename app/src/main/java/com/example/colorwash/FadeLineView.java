package com.example.colorwash;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;

/**
 * A box shaped like the phone's screen, showing the colours. Drag across it to draw the fade line;
 * drag the dots at its ends to adjust it, and drag the middle dot sideways to bend the line toward it.
 * The light haze shows where the overlay will appear.
 */
final class FadeLineView extends View {
    private static final int N = 32;
    private static final int MASK_W = 40;
    private static final int NONE = 0;
    private static final int DRAG_A = 1;
    private static final int DRAG_B = 2;
    private static final int DRAG_P = 3;
    private static final int DRAW = 4;
    private static final long SAVE_INTERVAL_MS = 80;

    private final SharedPreferences prefs;
    private final float density;
    private final float aspect;          // screen width / height
    private final int maskH;
    private final Bitmap blendBitmap = Bitmap.createBitmap(N, N, Bitmap.Config.ARGB_8888);
    private final int[] blendPixels = new int[N * N];
    private final Bitmap maskBitmap;
    private final int[] maskPixels;
    private final float[] maskValues;
    private final Paint bitmapPaint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
    private final Paint linePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dotFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dotRing = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path clip = new Path();
    private final Path edge = new Path();
    private final RectF rect = new RectF();
    private final float[] pt = new float[2];

    private int[] slots = Prefs.DEFAULT_COLORS.clone();
    private float crossX = 0.5f;
    private float crossY = 0.5f;
    private boolean on;
    private float ax, ay, bx, by, px, py;
    private int mode = NONE;
    private float startX, startY;
    private long lastSave;

    FadeLineView(Context context, SharedPreferences prefs, float screenAspect) {
        super(context);
        this.prefs = prefs;
        this.density = context.getResources().getDisplayMetrics().density;
        this.aspect = screenAspect;
        this.maskH = Math.max(8, Math.round(MASK_W / screenAspect));
        this.maskBitmap = Bitmap.createBitmap(MASK_W, maskH, Bitmap.Config.ARGB_8888);
        this.maskPixels = new int[MASK_W * maskH];
        this.maskValues = new float[MASK_W * maskH];

        linePaint.setStyle(Paint.Style.STROKE);
        linePaint.setStrokeCap(Paint.Cap.ROUND);
        linePaint.setStrokeJoin(Paint.Join.ROUND);
        dotFill.setStyle(Paint.Style.FILL);
        dotRing.setStyle(Paint.Style.STROKE);
        textPaint.setColor(Color.WHITE);
        textPaint.setTextAlign(Paint.Align.CENTER);
        textPaint.setTextSize(14 * density);
        textPaint.setShadowLayer(3 * density, 0, 0, 0xCC000000);
        reload();
    }

    /** Re-reads everything from the stored settings. */
    void reload() {
        FadeLine f = Prefs.loadFade(prefs);
        on = f.on;
        ax = f.ax;
        ay = f.ay;
        bx = f.bx;
        by = f.by;
        px = f.px;
        py = f.py;
        slots = Prefs.expand(Prefs.readColours(prefs), Prefs.readCount(prefs));
        crossX = Prefs.readCrossX(prefs);
        crossY = Prefs.readCrossY(prefs);
        invalidate();
    }

    private FadeLine current() {
        return new FadeLine(on, ax, ay, bx, by, px, py,
                Prefs.clamp(prefs.getInt(Prefs.KEY_FADE_SOFT, Prefs.DEF_FADE_SOFT), 0, 100) / 100f,
                Prefs.clamp(prefs.getInt(Prefs.KEY_FADE_PULL, Prefs.DEF_FADE_PULL), 0, 100) / 100f,
                prefs.getInt(Prefs.KEY_FADE_FLIP, 0) == 1);
    }

    private void save() {
        prefs.edit()
                .putInt(Prefs.KEY_FADE_ON, on ? 1 : 0)
                .putFloat(Prefs.KEY_FADE_AX, ax).putFloat(Prefs.KEY_FADE_AY, ay)
                .putFloat(Prefs.KEY_FADE_BX, bx).putFloat(Prefs.KEY_FADE_BY, by)
                .putFloat(Prefs.KEY_FADE_PX, px).putFloat(Prefs.KEY_FADE_PY, py)
                .apply();
        lastSave = SystemClock.uptimeMillis();
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int available = MeasureSpec.getMode(widthSpec) == MeasureSpec.UNSPECIFIED
                ? Math.round(240 * density) : MeasureSpec.getSize(widthSpec);
        float maxHeight = 400 * density;
        int w = Math.round(Math.min(available, maxHeight * aspect));
        setMeasuredDimension(w, Math.round(w / aspect));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float w = getWidth();
        float h = getHeight();
        float radius = 12 * density;
        rect.set(0, 0, w, h);
        clip.reset();
        clip.addRoundRect(rect, radius, radius, Path.Direction.CW);
        canvas.save();
        canvas.clipPath(clip);

        BlendView.fill(slots, blendPixels, N, crossX, crossY);
        blendBitmap.setPixels(blendPixels, 0, N, 0, 0, N, N);
        canvas.drawBitmap(blendBitmap, null, rect, bitmapPaint);

        FadeLine f = current();
        if (on) {
            // Light haze where the overlay will show.
            f.fillMask(MASK_W, maskH, aspect, maskValues);
            for (int i = 0; i < maskValues.length; i++) {
                int a = Math.round(maskValues[i] * 150f);
                maskPixels[i] = Color.argb(a, 255, 255, 255);
            }
            maskBitmap.setPixels(maskPixels, 0, MASK_W, 0, 0, MASK_W, maskH);
            canvas.drawBitmap(maskBitmap, null, rect, bitmapPaint);

            // The line itself (bent if it is being pulled).
            float len = f.length(aspect);
            edge.reset();
            int steps = 90;
            float t0 = -1.5f;
            float t1 = len + 1.5f;
            for (int i = 0; i <= steps; i++) {
                f.edgePoint(t0 + (t1 - t0) * i / steps, aspect, pt);
                if (i == 0) {
                    edge.moveTo(pt[0] * w, pt[1] * h);
                } else {
                    edge.lineTo(pt[0] * w, pt[1] * h);
                }
            }
            linePaint.setColor(0x99000000);
            linePaint.setStrokeWidth(5 * density);
            canvas.drawPath(edge, linePaint);
            linePaint.setColor(Color.WHITE);
            linePaint.setStrokeWidth(2.5f * density);
            canvas.drawPath(edge, linePaint);

            drawDot(canvas, ax * w, ay * h, 9 * density, Color.WHITE);
            drawDot(canvas, bx * w, by * h, 9 * density, Color.WHITE);
            drawDot(canvas, px * w, py * h, 11 * density, 0xFFFFC107);
        } else {
            canvas.drawText(getContext().getString(R.string.fade_box_hint), w / 2f, h / 2f, textPaint);
        }
        canvas.restore();
    }

    private void drawDot(Canvas canvas, float x, float y, float r, int colour) {
        dotFill.setColor(colour);
        canvas.drawCircle(x, y, r, dotFill);
        dotRing.setColor(0xCC000000);
        dotRing.setStrokeWidth(2 * density);
        canvas.drawCircle(x, y, r, dotRing);
    }

    private static float clamp01(float v) {
        return Math.max(0f, Math.min(1f, v));
    }

    private boolean near(float tx, float ty, float x, float y) {
        float dx = tx * getWidth() - x;
        float dy = ty * getHeight() - y;
        float reach = 30 * density;
        return dx * dx + dy * dy <= reach * reach;
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        float x = e.getX();
        float y = e.getY();
        float nx = clamp01(x / getWidth());
        float ny = clamp01(y / getHeight());
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                if (getParent() != null) {
                    getParent().requestDisallowInterceptTouchEvent(true);
                }
                if (on && near(px, py, x, y)) {
                    mode = DRAG_P;
                } else if (on && near(ax, ay, x, y)) {
                    mode = DRAG_A;
                } else if (on && near(bx, by, x, y)) {
                    mode = DRAG_B;
                } else {
                    mode = DRAW;
                    startX = nx;
                    startY = ny;
                }
                return true;
            case MotionEvent.ACTION_MOVE:
                switch (mode) {
                    case DRAG_A:
                        ax = nx;
                        ay = ny;
                        break;
                    case DRAG_B:
                        bx = nx;
                        by = ny;
                        break;
                    case DRAG_P:
                        px = nx;
                        py = ny;
                        break;
                    case DRAW: {
                        float dx = (nx - startX) * aspect;
                        float dy = ny - startY;
                        if (dx * dx + dy * dy > 0.04f * 0.04f) {
                            on = true;
                            ax = startX;
                            ay = startY;
                            bx = nx;
                            by = ny;
                            px = (ax + bx) / 2f;     // the pull dot starts in the middle of the line
                            py = (ay + by) / 2f;
                        }
                        break;
                    }
                    default:
                        return false;
                }
                invalidate();
                if (SystemClock.uptimeMillis() - lastSave > SAVE_INTERVAL_MS && (mode != DRAW || on)) {
                    save();
                }
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                if (mode != NONE && (mode != DRAW || on)) {
                    save();
                }
                mode = NONE;
                return true;
            default:
                return true;
        }
    }
}
