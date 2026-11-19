package com.example.colorwash;

import android.content.Context;
import android.graphics.Color;
import android.opengl.EGL14;
import android.opengl.EGLConfig;
import android.opengl.EGLContext;
import android.opengl.EGLDisplay;
import android.opengl.EGLSurface;
import android.opengl.GLES20;
import android.os.Handler;
import android.os.HandlerThread;
import android.util.Log;
import android.view.Surface;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * Draws the colour wash with an OpenGL ES 2.0 fragment shader on its own thread.
 * All GL/EGL state is touched only on that thread; public methods just post work to it.
 * The shader itself lives in res/raw/wash_frag.glsl.
 */
final class WashRenderer implements Runnable {
    private static final String TAG = "ColourWash";
    private static final float TWO_PI = 6.2831855f;
    private static final float OVERLAY_RADIANS_PER_SECOND = 0.45f;

    private static final String VERTEX =
            "attribute vec2 a_pos;\n"
            + "void main() { gl_Position = vec4(a_pos, 0.0, 1.0); }\n";

    private static final float[] QUAD = {-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f};

    private final HandlerThread thread = new HandlerThread("ColourWashGL");
    private final Handler handler;
    private final FloatBuffer quad;
    private final String fragmentSource;
    private volatile Prefs.Snapshot settings;

    // Touched only on the GL thread.
    private EGLDisplay display = EGL14.EGL_NO_DISPLAY;
    private EGLContext context = EGL14.EGL_NO_CONTEXT;
    private EGLSurface eglSurface = EGL14.EGL_NO_SURFACE;
    private int program;
    private int aPos;
    private int uRes;
    private final int[] uColor = new int[Prefs.SLOTS];
    private int uKind;
    private int uDir;
    private int uSign;
    private int uScale;
    private int uPhase;
    private int uWarp;
    private int uWTime;
    private int uOverlay;
    private int uOAlpha;
    private int uODens;
    private int uOTime;
    private boolean visible;
    private long lastNanos;
    private float phase;
    private float wtime;
    private float otime;
    private final int[] tmp = new int[1];

    WashRenderer(Context appContext) {
        fragmentSource = readRaw(appContext, R.raw.wash_frag);
        thread.start();
        handler = new Handler(thread.getLooper());
        quad = ByteBuffer.allocateDirect(QUAD.length * 4).order(ByteOrder.nativeOrder()).asFloatBuffer();
        quad.put(QUAD).position(0);
    }

    private static String readRaw(Context context, int id) {
        try (InputStream in = context.getResources().openRawResource(id)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int n;
            while ((n = in.read(buf)) > 0) {
                out.write(buf, 0, n);
            }
            return out.toString("UTF-8");
        } catch (IOException e) {
            Log.e(TAG, "Could not read shader", e);
            return "";
        }
    }

    // ---- Called from the main thread -------------------------------------------------------

    void setSettings(Prefs.Snapshot s) {
        settings = s;
    }

    void surfaceCreated(final Surface surface) {
        handler.post(() -> {
            if (!initEgl(surface)) {
                Log.e(TAG, "EGL/GL setup failed");
                releaseEgl();
                return;
            }
            schedule();
        });
    }

    void surfaceDestroyed() {
        runAndWait(this::releaseEgl);
    }

    void setVisible(final boolean v) {
        handler.post(() -> {
            visible = v;
            if (v) {
                schedule();
            } else {
                handler.removeCallbacks(this);
            }
        });
    }

    void destroy() {
        runAndWait(this::releaseEgl);
        thread.quitSafely();
        try {
            thread.join(1000);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private void runAndWait(final Runnable r) {
        final CountDownLatch latch = new CountDownLatch(1);
        boolean posted = handler.post(() -> {
            try {
                r.run();
            } finally {
                latch.countDown();
            }
        });
        if (!posted) {
            return;
        }
        try {
            latch.await(2, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    // ---- GL thread -------------------------------------------------------------------------

    private void schedule() {
        handler.removeCallbacks(this);
        if (visible && eglSurface != EGL14.EGL_NO_SURFACE) {
            lastNanos = 0;
            handler.post(this);
        }
    }

    @Override
    public void run() {
        if (!visible || eglSurface == EGL14.EGL_NO_SURFACE) {
            return;
        }
        long start = System.nanoTime();
        if (!drawFrame()) {
            Log.w(TAG, "Swap failed, releasing surface");
            releaseEgl();
            return;
        }
        // Frame pacing: wait out whatever is left of this frame's time slot. Swapping already
        // waits for the display's vsync, so at 60 fps on a 60 Hz screen there is nothing left
        // to wait for, and on a 90/120 Hz screen this stops us drawing faster than asked.
        long interval = 1_000_000_000L / settings.fps;
        long delayMs = (interval - (System.nanoTime() - start)) / 1_000_000L;
        handler.postDelayed(this, Math.max(0L, delayMs));
    }

    private boolean drawFrame() {
        long now = System.nanoTime();
        float dt = lastNanos == 0 ? 0f : (now - lastNanos) / 1_000_000_000f;
        lastNanos = now;
        if (dt > 0.5f) {
            dt = 0.5f;   // after a long pause, don't jump
        }

        Prefs.Snapshot s = settings;
        // All the loops are periodic (1.0 and 2*pi), so wrapping keeps float precision without a visible jump.
        phase = (phase + dt * s.cyclesPerSecond) % 1f;
        wtime = (wtime + dt * s.cyclesPerSecond * 6f) % TWO_PI;
        otime = (otime + dt * OVERLAY_RADIANS_PER_SECOND) % TWO_PI;

        EGL14.eglQuerySurface(display, eglSurface, EGL14.EGL_WIDTH, tmp, 0);
        int w = tmp[0];
        EGL14.eglQuerySurface(display, eglSurface, EGL14.EGL_HEIGHT, tmp, 0);
        int h = tmp[0];
        if (w <= 0 || h <= 0) {
            return true;
        }

        GLES20.glViewport(0, 0, w, h);
        GLES20.glUseProgram(program);
        GLES20.glUniform2f(uRes, w, h);
        for (int i = 0; i < Prefs.SLOTS; i++) {
            int c = s.colors[i];
            GLES20.glUniform3f(uColor[i], Color.red(c) / 255f, Color.green(c) / 255f, Color.blue(c) / 255f);
        }
        GLES20.glUniform1f(uKind, s.kind);
        GLES20.glUniform2f(uDir, s.dirX, s.dirY);
        GLES20.glUniform1f(uSign, s.sign);
        GLES20.glUniform1f(uScale, s.scale);
        GLES20.glUniform1f(uPhase, phase);
        GLES20.glUniform1f(uWarp, s.warp);
        GLES20.glUniform1f(uWTime, wtime);
        GLES20.glUniform1f(uOverlay, s.overlay);
        GLES20.glUniform1f(uOAlpha, s.overlayAlpha);
        GLES20.glUniform1f(uODens, s.overlayDensity);
        GLES20.glUniform1f(uOTime, otime);

        quad.position(0);
        GLES20.glEnableVertexAttribArray(aPos);
        GLES20.glVertexAttribPointer(aPos, 2, GLES20.GL_FLOAT, false, 0, quad);
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4);
        return EGL14.eglSwapBuffers(display, eglSurface);
    }

    private boolean initEgl(Surface surface) {
        releaseEgl();
        display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY);
        if (display == EGL14.EGL_NO_DISPLAY) {
            return false;
        }
        int[] version = new int[2];
        if (!EGL14.eglInitialize(display, version, 0, version, 1)) {
            return false;
        }
        int[] configAttribs = {
                EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
                EGL14.EGL_SURFACE_TYPE, EGL14.EGL_WINDOW_BIT,
                EGL14.EGL_RED_SIZE, 8,
                EGL14.EGL_GREEN_SIZE, 8,
                EGL14.EGL_BLUE_SIZE, 8,
                EGL14.EGL_NONE
        };
        EGLConfig[] configs = new EGLConfig[1];
        int[] numConfigs = new int[1];
        if (!EGL14.eglChooseConfig(display, configAttribs, 0, configs, 0, 1, numConfigs, 0)
                || numConfigs[0] < 1) {
            return false;
        }
        int[] contextAttribs = {EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE};
        context = EGL14.eglCreateContext(display, configs[0], EGL14.EGL_NO_CONTEXT, contextAttribs, 0);
        if (context == EGL14.EGL_NO_CONTEXT) {
            return false;
        }
        int[] surfaceAttribs = {EGL14.EGL_NONE};
        eglSurface = EGL14.eglCreateWindowSurface(display, configs[0], surface, surfaceAttribs, 0);
        if (eglSurface == EGL14.EGL_NO_SURFACE) {
            return false;
        }
        if (!EGL14.eglMakeCurrent(display, eglSurface, eglSurface, context)) {
            return false;
        }
        EGL14.eglSwapInterval(display, 1);
        return buildProgram();
    }

    private void releaseEgl() {
        handler.removeCallbacks(this);
        if (display != EGL14.EGL_NO_DISPLAY) {
            EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT);
            if (eglSurface != EGL14.EGL_NO_SURFACE) {
                EGL14.eglDestroySurface(display, eglSurface);
            }
            if (context != EGL14.EGL_NO_CONTEXT) {
                EGL14.eglDestroyContext(display, context);
            }
            EGL14.eglTerminate(display);
        }
        display = EGL14.EGL_NO_DISPLAY;
        context = EGL14.EGL_NO_CONTEXT;
        eglSurface = EGL14.EGL_NO_SURFACE;
        program = 0;
    }

    private boolean buildProgram() {
        int vs = compile(GLES20.GL_VERTEX_SHADER, VERTEX);
        int fs = compile(GLES20.GL_FRAGMENT_SHADER, fragmentSource);
        if (vs == 0 || fs == 0) {
            return false;
        }
        int p = GLES20.glCreateProgram();
        GLES20.glAttachShader(p, vs);
        GLES20.glAttachShader(p, fs);
        GLES20.glLinkProgram(p);
        int[] ok = new int[1];
        GLES20.glGetProgramiv(p, GLES20.GL_LINK_STATUS, ok, 0);
        if (ok[0] == 0) {
            Log.e(TAG, "Program link failed: " + GLES20.glGetProgramInfoLog(p));
            return false;
        }
        GLES20.glDeleteShader(vs);
        GLES20.glDeleteShader(fs);
        program = p;
        aPos = GLES20.glGetAttribLocation(p, "a_pos");
        uRes = GLES20.glGetUniformLocation(p, "u_res");
        for (int i = 0; i < Prefs.SLOTS; i++) {
            uColor[i] = GLES20.glGetUniformLocation(p, "u_c" + i);
        }
        uKind = GLES20.glGetUniformLocation(p, "u_kind");
        uDir = GLES20.glGetUniformLocation(p, "u_dir");
        uSign = GLES20.glGetUniformLocation(p, "u_sign");
        uScale = GLES20.glGetUniformLocation(p, "u_scale");
        uPhase = GLES20.glGetUniformLocation(p, "u_phase");
        uWarp = GLES20.glGetUniformLocation(p, "u_warp");
        uWTime = GLES20.glGetUniformLocation(p, "u_wtime");
        uOverlay = GLES20.glGetUniformLocation(p, "u_overlay");
        uOAlpha = GLES20.glGetUniformLocation(p, "u_oalpha");
        uODens = GLES20.glGetUniformLocation(p, "u_odens");
        uOTime = GLES20.glGetUniformLocation(p, "u_otime");
        return true;
    }

    private static int compile(int type, String source) {
        int shader = GLES20.glCreateShader(type);
        GLES20.glShaderSource(shader, source);
        GLES20.glCompileShader(shader);
        int[] ok = new int[1];
        GLES20.glGetShaderiv(shader, GLES20.GL_COMPILE_STATUS, ok, 0);
        if (ok[0] == 0) {
            Log.e(TAG, "Shader compile failed: " + GLES20.glGetShaderInfoLog(shader));
            GLES20.glDeleteShader(shader);
            return 0;
        }
        return shader;
    }
}
