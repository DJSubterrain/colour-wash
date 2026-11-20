package com.example.colorwash;

import android.content.Context;
import android.graphics.Color;
import android.opengl.EGL14;
import android.opengl.EGLConfig;
import android.opengl.EGLContext;
import android.opengl.EGLDisplay;
import android.opengl.EGLSurface;
import android.opengl.GLES20;
import android.opengl.GLUtils;
import android.graphics.Bitmap;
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
    private final Context appContext;
    private final String fragmentSource;
    private volatile Prefs.Snapshot settings;
    private volatile float tiltX;
    private volatile float tiltY;
    private volatile int powerMode = PowerWatcher.NORMAL;
    private volatile int powerFpsCap = 30;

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
    private int uFadeOn;
    private int uFA;
    private int uFT;
    private int uFN;
    private int uFW;
    private int uFShift;
    private int uFTP;
    private int uFSig;
    private int uORot;
    private int uOBlur;
    private int uCaus;
    private int uTilt;
    private int uAmt;
    private int uRipple;
    private int uTex;
    private int uCInvert;
    private int uCWhite;
    private int uCross;
    private int uVigC;
    private int uVigA;
    private int uVigS;
    private int texId;
    private long tileVersion;
    private final float[] fadeU = new float[FadeLine.UNIFORM_COUNT];
    private Prefs.Snapshot fadeFor;
    private float fadeAspect;
    private boolean fadeValid;
    private boolean visible;
    private long lastNanos;
    private float phase;
    private float wtime;
    private float otime;
    private final int[] tmp = new int[1];

    WashRenderer(Context appContext) {
        this.appContext = appContext;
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

    /** The phone's tilt, each -1..1 (see MotionSource). */
    void setTilt(float x, float y) {
        tiltX = x;
        tiltY = y;
    }

    /** Battery saving: PowerWatcher.NORMAL, LOWER_FPS (capped at fpsCap) or PAUSED (stops drawing). */
    void setPowerState(int mode, int fpsCap) {
        final boolean resume = powerMode == PowerWatcher.PAUSED && mode != PowerWatcher.PAUSED;
        powerMode = mode;
        powerFpsCap = fpsCap;
        if (resume) {
            handler.post(this::schedule);
        }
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

    /** One thing to time in the performance test. */
    static final class BenchCase {
        final String label;
        final Prefs.Snapshot snapshot;

        BenchCase(String label, Prefs.Snapshot snapshot) {
            this.label = label;
            this.snapshot = snapshot;
        }
    }

    interface BenchListener {
        /** Called from the GL thread after each case. */
        void onProgress(int done, int total);

        /** Called from the GL thread with the finished report text. */
        void onDone(String report);
    }

    /**
     * Times how long each case takes to draw at w x h pixels (using an off-screen surface, so it
     * measures the graphics chip and not the screen's refresh rate). Use a renderer made just for this.
     */
    void runBenchmark(final int w, final int h, final java.util.List<BenchCase> cases, final BenchListener listener) {
        handler.post(() -> {
            StringBuilder out = new StringBuilder();
            int width = w;
            int height = h;
            boolean ok = initEglOffscreen(width, height);
            if (!ok) {
                width = Math.max(64, w / 2);
                height = Math.max(64, h / 2);
                ok = initEglOffscreen(width, height);
            }
            if (!ok) {
                releaseEgl();
                listener.onDone("The performance test could not start (no off-screen graphics surface).");
                return;
            }
            String gpu = GLES20.glGetString(GLES20.GL_RENDERER);
            out.append("Graphics: ").append(gpu).append(" (").append(GLES20.glGetString(GLES20.GL_VENDOR)).append(")\n");
            out.append("Test size: ").append(width).append(" x ").append(height).append(" pixels")
                    .append(width != w ? " (half size: full size was not available)" : "").append("\n\n");
            out.append(String.format(java.util.Locale.US, "%-34s %8s %8s %8s%n", "Effect", "avg ms", "worst ms", "max fps"));
            for (int c = 0; c < cases.size(); c++) {
                BenchCase bc = cases.get(c);
                settings = bc.snapshot;
                lastNanos = 0;
                for (int i = 0; i < 4; i++) {   // warm up (compiles, uploads, caches)
                    drawFrame();
                    GLES20.glFinish();
                }
                long[] times = new long[120];
                int n = 0;
                long begin = System.nanoTime();
                while (n < times.length && (n < 10 || System.nanoTime() - begin < 1_200_000_000L)) {
                    long t0 = System.nanoTime();
                    drawFrame();
                    GLES20.glFinish();
                    times[n++] = System.nanoTime() - t0;
                }
                java.util.Arrays.sort(times, 0, n);
                double sum = 0;
                for (int i = 0; i < n; i++) {
                    sum += times[i];
                }
                double avg = sum / n / 1e6;
                double worst = times[Math.max(0, (int) Math.ceil(n * 0.95) - 1)] / 1e6;   // 95th percentile
                out.append(String.format(java.util.Locale.US, "%-34s %8.2f %8.2f %8.0f%n",
                        bc.label, avg, worst, Math.min(999.0, 1000.0 / avg)));
                listener.onProgress(c + 1, cases.size());
            }
            releaseEgl();
            listener.onDone(out.toString());
        });
    }

    private boolean initEglOffscreen(int w, int h) {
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
                EGL14.EGL_SURFACE_TYPE, EGL14.EGL_PBUFFER_BIT,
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
        int[] surfaceAttribs = {EGL14.EGL_WIDTH, w, EGL14.EGL_HEIGHT, h, EGL14.EGL_NONE};
        eglSurface = EGL14.eglCreatePbufferSurface(display, configs[0], surfaceAttribs, 0);
        if (eglSurface == EGL14.EGL_NO_SURFACE) {
            return false;
        }
        if (!EGL14.eglMakeCurrent(display, eglSurface, eglSurface, context)) {
            return false;
        }
        return buildProgram();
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
        if (powerMode == PowerWatcher.PAUSED) {
            return;   // one frame is already on screen; nothing more is drawn until power state changes
        }
        int fps = powerMode == PowerWatcher.LOWER_FPS ? Math.min(settings.fps, powerFpsCap) : settings.fps;
        long interval = 1_000_000_000L / fps;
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
        GLES20.glUniform1f(uORot, s.overlayRot);
        GLES20.glUniform1f(uOBlur, s.overlayBlur);
        GLES20.glUniform1f(uCaus, s.caustic);
        GLES20.glUniform2f(uTilt, tiltX * s.tilt * 0.12f, tiltY * s.tilt * 0.12f);
        GLES20.glUniform1f(uAmt, s.amount);
        GLES20.glUniform1f(uRipple, s.ripple);
        GLES20.glUniform1f(uCInvert, s.customInvert);
        GLES20.glUniform1f(uCWhite, s.customWhite);
        GLES20.glUniform2f(uCross, s.crossX, s.crossY);
        GLES20.glUniform3f(uVigC, s.vigR, s.vigG, s.vigB);
        GLES20.glUniform1f(uVigA, s.vigAlpha);
        GLES20.glUniform1f(uVigS, s.vigSize);
        if (s.overlay > Prefs.OVERLAY_CUSTOM - 0.5f && tileVersion != s.customVersion) {
            uploadTile(s.customVersion);
        }
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texId);
        GLES20.glUniform1i(uTex, 0);

        // The fade line's values depend on the screen's shape, so work them out again only when
        // the settings or the shape change.
        float aspect = w / (float) h;
        if (fadeFor != s || fadeAspect != aspect) {
            fadeValid = s.fade.uniforms(aspect, fadeU);
            fadeFor = s;
            fadeAspect = aspect;
        }
        GLES20.glUniform1f(uFadeOn, fadeValid ? 1f : 0f);
        if (fadeValid) {
            GLES20.glUniform2f(uFA, fadeU[0], fadeU[1]);
            GLES20.glUniform2f(uFT, fadeU[2], fadeU[3]);
            GLES20.glUniform2f(uFN, fadeU[4], fadeU[5]);
            GLES20.glUniform1f(uFW, fadeU[6]);
            GLES20.glUniform1f(uFShift, fadeU[7]);
            GLES20.glUniform1f(uFTP, fadeU[8]);
            GLES20.glUniform1f(uFSig, fadeU[9]);
        }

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
        uFadeOn = GLES20.glGetUniformLocation(p, "u_fadeOn");
        uFA = GLES20.glGetUniformLocation(p, "u_fA");
        uFT = GLES20.glGetUniformLocation(p, "u_fT");
        uFN = GLES20.glGetUniformLocation(p, "u_fN");
        uFW = GLES20.glGetUniformLocation(p, "u_fW");
        uFShift = GLES20.glGetUniformLocation(p, "u_fShift");
        uFTP = GLES20.glGetUniformLocation(p, "u_fTP");
        uFSig = GLES20.glGetUniformLocation(p, "u_fSig");
        uORot = GLES20.glGetUniformLocation(p, "u_orot");
        uOBlur = GLES20.glGetUniformLocation(p, "u_oblur");
        uCaus = GLES20.glGetUniformLocation(p, "u_caus");
        uTilt = GLES20.glGetUniformLocation(p, "u_tilt");
        uAmt = GLES20.glGetUniformLocation(p, "u_amt");
        uRipple = GLES20.glGetUniformLocation(p, "u_ripple");
        uTex = GLES20.glGetUniformLocation(p, "u_tex");
        uCInvert = GLES20.glGetUniformLocation(p, "u_cinvert");
        uCWhite = GLES20.glGetUniformLocation(p, "u_cwhite");
        uCross = GLES20.glGetUniformLocation(p, "u_cross");
        uVigC = GLES20.glGetUniformLocation(p, "u_vigC");
        uVigA = GLES20.glGetUniformLocation(p, "u_vigA");
        uVigS = GLES20.glGetUniformLocation(p, "u_vigS");
        // The user's tile texture: starts empty (no pattern); the real one is loaded when needed.
        GLES20.glGenTextures(1, tmp, 0);
        texId = tmp[0];
        tileVersion = Long.MIN_VALUE;
        uploadTile(Long.MIN_VALUE + 1);
        tileVersion = Long.MIN_VALUE;   // so the first frame that needs the picture loads it
        return true;
    }

    /** Puts the user's tile (or an empty one) into the texture. GL thread only. */
    private void uploadTile(long version) {
        Bitmap ink = version == Long.MIN_VALUE + 1 ? null : CustomTile.loadInk(appContext);
        if (ink == null) {
            ink = Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888);   // all transparent: no pattern
        }
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texId);
        GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, ink, 0);
        GLES20.glGenerateMipmap(GLES20.GL_TEXTURE_2D);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR_MIPMAP_LINEAR);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_REPEAT);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_REPEAT);
        ink.recycle();
        tileVersion = version;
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
