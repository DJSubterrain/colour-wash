package com.colourwash;

import android.content.SharedPreferences;
import android.service.wallpaper.WallpaperService;
import android.view.SurfaceHolder;

public class WashWallpaperService extends WallpaperService {

    @Override
    public void onCreate() {
        super.onCreate();
        CrashLog.install(this);
    }

    @Override
    public Engine onCreateEngine() {
        return new WashEngine();
    }

    private final class WashEngine extends Engine
            implements SharedPreferences.OnSharedPreferenceChangeListener {

        private WashRenderer renderer;
        private SharedPreferences prefs;
        private PowerWatcher power;
        private MotionSource motion;
        private boolean visible;

        @Override
        public void onCreate(SurfaceHolder holder) {
            super.onCreate(holder);
            prefs = Prefs.get(WashWallpaperService.this);
            renderer = new WashRenderer(getApplicationContext());
            renderer.setSettings(Prefs.load(prefs));
            power = new PowerWatcher(getApplicationContext(), prefs, (mode, cap) -> {
                if (renderer != null) {
                    renderer.setPowerState(mode, cap);
                }
            });
            motion = new MotionSource(getApplicationContext(), (x, y) -> {
                if (renderer != null) {
                    renderer.setTilt(x, y);
                }
            });
            // The preferences object keeps only a weak reference, so this engine (a field-held
            // listener) must stay alive for as long as we want updates. It does: it is the engine.
            prefs.registerOnSharedPreferenceChangeListener(this);
            applyResolution();
        }

        @Override
        public void onSharedPreferenceChanged(SharedPreferences sp, String key) {
            if (renderer == null) {
                return;
            }
            renderer.setSettings(Prefs.load(sp));
            if (Prefs.KEY_RES.equals(key)) {
                applyResolution();
            }
            if (visible) {
                power.evaluate();
                updateMotion();
            }
        }

        /** Draws at a fraction of the screen's pixels (stretched up), which saves a lot of work. */
        private void applyResolution() {
            int pct = Prefs.clamp(prefs.getInt(Prefs.KEY_RES, Prefs.DEF_RES), Prefs.MIN_RES, 100);
            SurfaceHolder holder = getSurfaceHolder();
            if (pct >= 100 || prefs.getBoolean(Prefs.KEY_RES_BLOCKED, false)) {
                holder.setSizeFromLayout();
                return;
            }
            android.util.DisplayMetrics dm = new android.util.DisplayMetrics();
            android.view.WindowManager wm = (android.view.WindowManager) getSystemService(WINDOW_SERVICE);
            wm.getDefaultDisplay().getRealMetrics(dm);
            int w = Math.max(64, Math.round(dm.widthPixels * pct / 100f));
            int h = Math.max(64, Math.round(dm.heightPixels * pct / 100f));
            try {
                holder.setFixedSize(w, h);
            } catch (UnsupportedOperationException e) {
                // Newer Android versions (17 and up) only let a wallpaper size itself from its layout.
                // Remember that, draw at full size, and let the settings page say so.
                prefs.edit().putBoolean(Prefs.KEY_RES_BLOCKED, true).apply();
                holder.setSizeFromLayout();
            }
        }

        /** The motion sensor only runs while the wallpaper is visible and tilt is switched on. */
        private void updateMotion() {
            if (visible && prefs.getInt(Prefs.KEY_TILT, 0) > 0) {
                motion.start();
            } else {
                motion.stop();
            }
        }

        @Override
        public void onSurfaceCreated(SurfaceHolder holder) {
            super.onSurfaceCreated(holder);
            renderer.surfaceCreated(holder.getSurface());
        }

        @Override
        public void onSurfaceDestroyed(SurfaceHolder holder) {
            renderer.surfaceDestroyed();
            super.onSurfaceDestroyed(holder);
        }

        @Override
        public void onVisibilityChanged(boolean isVisible) {
            visible = isVisible;
            if (isVisible) {
                applyResolution();   // also picks up a rotated screen
            }
            if (isVisible) {
                power.start();
            } else {
                power.stop();
            }
            updateMotion();
            renderer.setVisible(isVisible);
        }

        @Override
        public void onDestroy() {
            prefs.unregisterOnSharedPreferenceChangeListener(this);
            power.stop();
            motion.stop();
            renderer.destroy();
            renderer = null;
            super.onDestroy();
        }
    }
}
