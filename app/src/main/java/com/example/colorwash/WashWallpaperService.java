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

        @Override
        public void onCreate(SurfaceHolder holder) {
            super.onCreate(holder);
            prefs = Prefs.get(WashWallpaperService.this);
            renderer = new WashRenderer(getApplicationContext());
            renderer.setSettings(Prefs.load(prefs));
            // The preferences object keeps only a weak reference, so this engine (a field-held
            // listener) must stay alive for as long as we want updates. It does: it is the engine.
            prefs.registerOnSharedPreferenceChangeListener(this);
        }

        @Override
        public void onSharedPreferenceChanged(SharedPreferences sp, String key) {
            if (renderer != null) {
                renderer.setSettings(Prefs.load(sp));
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
        public void onVisibilityChanged(boolean visible) {
            renderer.setVisible(visible);
        }

        @Override
        public void onDestroy() {
            prefs.unregisterOnSharedPreferenceChangeListener(this);
            renderer.destroy();
            renderer = null;
            super.onDestroy();
        }
    }
}
