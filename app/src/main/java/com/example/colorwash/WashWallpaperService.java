package com.example.colorwash;

import android.content.SharedPreferences;
import android.service.wallpaper.WallpaperService;
import android.view.SurfaceHolder;

public class WashWallpaperService extends WallpaperService {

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
        }

        @Override
        public void onSharedPreferenceChanged(SharedPreferences sp, String key) {
            if (renderer == null) {
                return;
            }
            renderer.setSettings(Prefs.load(sp));
            if (visible) {
                power.evaluate();
                updateMotion();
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
