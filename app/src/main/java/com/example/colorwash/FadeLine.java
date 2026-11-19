package com.example.colorwash;

/**
 * The "fade line": a straight line across the screen. The overlay is shown in full on one side of it
 * and fades out across it, leaving only the colours on the other side. The line can be bent toward a
 * pull point, with a strength ("gravity") setting how far toward that point it bends.
 *
 * Positions are stored in screen-shaped coordinates: x runs right and y runs DOWN, both 0 to 1.
 * The same maths is in the shader (fadeMask in wash_frag.glsl); this copy draws the settings preview.
 */
final class FadeLine {
    final boolean on;
    final float ax, ay;        // one end of the line
    final float bx, by;        // the other end
    final float px, py;        // the pull point
    final float softness;      // 0 (hard edge) .. 1 (very long fade)
    final float pull;          // 0 (straight) .. 1 (the line reaches the pull point)
    final boolean flip;        // false: overlay on the left of A->B (as drawn on screen); true: on the right

    FadeLine(boolean on, float ax, float ay, float bx, float by, float px, float py,
             float softness, float pull, boolean flip) {
        this.on = on;
        this.ax = ax;
        this.ay = ay;
        this.bx = bx;
        this.by = by;
        this.px = px;
        this.py = py;
        this.softness = softness;
        this.pull = pull;
        this.flip = flip;
    }

    /** Number of floats {@link #uniforms} fills in. */
    static final int UNIFORM_COUNT = 10;

    // Working values, in a space where x is scaled by the aspect ratio and y points up.
    private static final class Frame {
        float ax, ay, tx, ty, nx, ny, width, shift, tp, sigma;
        boolean valid;
    }

    private Frame frame(float aspect) {
        Frame f = new Frame();
        float aX = ax * aspect;
        float aY = 1f - ay;
        float dx = bx * aspect - aX;
        float dy = (1f - by) - aY;
        float len = (float) Math.sqrt(dx * dx + dy * dy);
        if (!on || len < 0.02f) {
            return f;   // not valid: no fade
        }
        f.valid = true;
        f.ax = aX;
        f.ay = aY;
        f.tx = dx / len;
        f.ty = dy / len;
        float s = flip ? -1f : 1f;
        f.nx = -f.ty * s;
        f.ny = f.tx * s;
        float rx = px * aspect - aX;
        float ry = (1f - py) - aY;
        float h = rx * f.nx + ry * f.ny;       // how far the pull point is from the line, toward the overlay side
        f.tp = rx * f.tx + ry * f.ty;           // where along the line the pull point is
        f.shift = pull * h;
        f.sigma = 0.2f + 0.6f * Math.abs(h);
        f.width = 0.004f + 0.6f * softness * softness;
        return f;
    }

    /**
     * Fills out[] with: Ax, Ay, Tx, Ty, Nx, Ny, width, shift, tp, sigma (see the shader's u_f* uniforms).
     * Returns false when there is no fade to apply.
     */
    boolean uniforms(float aspect, float[] out) {
        Frame f = frame(aspect);
        if (!f.valid) {
            return false;
        }
        out[0] = f.ax;
        out[1] = f.ay;
        out[2] = f.tx;
        out[3] = f.ty;
        out[4] = f.nx;
        out[5] = f.ny;
        out[6] = f.width;
        out[7] = f.shift;
        out[8] = f.tp;
        out[9] = f.sigma;
        return true;
    }

    /** 1 where the overlay shows, 0 where only the colours show. x, y are in screen coordinates (y down). */
    float mask(float x, float y, float aspect) {
        return maskAt(frame(aspect), x, y, aspect);
    }

    /** Fills out[] (w * h values, row by row from the top) with the mask at each cell's centre. */
    void fillMask(int w, int h, float aspect, float[] out) {
        Frame f = frame(aspect);
        for (int j = 0; j < h; j++) {
            for (int i = 0; i < w; i++) {
                out[j * w + i] = maskAt(f, (i + 0.5f) / w, (j + 0.5f) / h, aspect);
            }
        }
    }

    private static float maskAt(Frame f, float x, float y, float aspect) {
        if (!f.valid) {
            return 1f;
        }
        float rx = x * aspect - f.ax;
        float ry = (1f - y) - f.ay;
        float d = rx * f.nx + ry * f.ny;
        float k = (rx * f.tx + ry * f.ty - f.tp) / f.sigma;
        float shift = f.shift * (float) Math.exp(-k * k);
        float v = d - shift;
        float t = (v + f.width) / (2f * f.width);
        t = Math.max(0f, Math.min(1f, t));
        return t * t * (3f - 2f * t);
    }

    /**
     * A point on the (possibly bent) fade edge, t units along the line from end A, as screen
     * coordinates (y down) in out[0], out[1]. Used to draw the line in the settings preview.
     */
    void edgePoint(float t, float aspect, float[] out) {
        Frame f = frame(aspect);
        if (!f.valid) {
            out[0] = ax;
            out[1] = ay;
            return;
        }
        float k = (t - f.tp) / f.sigma;
        float shift = f.shift * (float) Math.exp(-k * k);
        float X = f.ax + f.tx * t + f.nx * shift;
        float Y = f.ay + f.ty * t + f.ny * shift;
        out[0] = X / aspect;
        out[1] = 1f - Y;
    }

    /** Length of the straight line in the aspect-scaled space (what edgePoint's t is measured in). */
    float length(float aspect) {
        float dx = (bx - ax) * aspect;
        float dy = by - ay;
        return (float) Math.sqrt(dx * dx + dy * dy);
    }
}
