package com.example.colorwash;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.os.BatteryManager;
import android.os.PowerManager;

/**
 * Decides whether the wallpaper should save battery right now: when the battery is below the chosen
 * level (and not charging), or when Android's own Battery Saver is on. Reports the result to a listener.
 */
final class PowerWatcher extends BroadcastReceiver {
    /** What to do while saving: the renderer's power mode. */
    static final int NORMAL = 0;
    static final int LOWER_FPS = 1;
    static final int PAUSED = 2;

    interface Listener {
        void onPowerState(int mode, int fpsCap);
    }

    private final Context context;
    private final SharedPreferences prefs;
    private final Listener listener;
    private boolean registered;

    PowerWatcher(Context context, SharedPreferences prefs, Listener listener) {
        this.context = context.getApplicationContext();
        this.prefs = prefs;
        this.listener = listener;
    }

    void start() {
        if (!registered) {
            IntentFilter f = new IntentFilter();
            f.addAction(Intent.ACTION_BATTERY_CHANGED);
            f.addAction(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED);
            context.registerReceiver(this, f);
            registered = true;
        }
        evaluate();
    }

    void stop() {
        if (registered) {
            context.unregisterReceiver(this);
            registered = false;
        }
    }

    @Override
    public void onReceive(Context c, Intent intent) {
        evaluate();
    }

    /** Works out the state again (call this after the settings change, too). */
    void evaluate() {
        int mode = prefs.getInt(Prefs.KEY_BATT_MODE, Prefs.DEF_BATT_MODE);
        int fpsCap = Prefs.clamp(prefs.getInt(Prefs.KEY_BATT_FPS, Prefs.DEF_BATT_FPS), Prefs.MIN_FPS, Prefs.MAX_FPS);
        if (mode == 0) {
            listener.onPowerState(NORMAL, fpsCap);
            return;
        }
        boolean saving = false;
        Intent battery = context.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        if (battery != null) {
            int level = battery.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
            int scale = battery.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
            int status = battery.getIntExtra(BatteryManager.EXTRA_STATUS, -1);
            boolean charging = status == BatteryManager.BATTERY_STATUS_CHARGING
                    || status == BatteryManager.BATTERY_STATUS_FULL;
            if (level >= 0 && scale > 0 && !charging) {
                int percent = Math.round(level * 100f / scale);
                if (percent <= prefs.getInt(Prefs.KEY_BATT_LEVEL, Prefs.DEF_BATT_LEVEL)) {
                    saving = true;
                }
            }
        }
        if (!saving && prefs.getInt(Prefs.KEY_BATT_SAVER, 1) == 1) {
            PowerManager pm = (PowerManager) context.getSystemService(Context.POWER_SERVICE);
            if (pm != null && pm.isPowerSaveMode()) {
                saving = true;
            }
        }
        listener.onPowerState(saving ? (mode == 2 ? PAUSED : LOWER_FPS) : NORMAL, fpsCap);
    }
}
