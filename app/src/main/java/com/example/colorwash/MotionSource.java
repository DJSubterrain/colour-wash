package com.example.colorwash;

import android.content.Context;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;

/**
 * Reports how far the phone is tilted from the way you usually hold it, as two numbers from -1 to 1
 * (x: tilted to the right is positive; y: top edge tipped away from you is positive). Gravity is read
 * from the accelerometer, smoothed, and measured against a slowly moving "usual" angle, so it does not
 * matter whether you hold the phone upright or lying back.
 */
final class MotionSource implements SensorEventListener {
    interface Listener {
        void onTilt(float x, float y);
    }

    private static final float FAST_SECONDS = 0.18f;   // smoothing of the reading
    private static final float BASE_SECONDS = 6.0f;    // how quickly "usual" follows where you hold it
    private static final float FULL_TILT = 0.30f;      // in g; this much tilt counts as 1.0

    private final SensorManager manager;
    private final Sensor accelerometer;
    private final Listener listener;
    private boolean running;
    private boolean primed;
    private long lastNanos;
    private float curX, curY, baseX, baseY;

    MotionSource(Context context, Listener listener) {
        this.manager = (SensorManager) context.getSystemService(Context.SENSOR_SERVICE);
        this.accelerometer = manager == null ? null : manager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
        this.listener = listener;
    }

    boolean available() {
        return accelerometer != null;
    }

    void start() {
        if (running || accelerometer == null) {
            return;
        }
        primed = false;
        running = manager.registerListener(this, accelerometer, SensorManager.SENSOR_DELAY_GAME);
    }

    void stop() {
        if (!running) {
            return;
        }
        manager.unregisterListener(this);
        running = false;
        listener.onTilt(0f, 0f);
    }

    @Override
    public void onSensorChanged(SensorEvent e) {
        float g = SensorManager.GRAVITY_EARTH;
        float roll = e.values[0] / g;      // tilting right: positive
        float pitch = e.values[2] / g;     // top edge tipping away (phone lying back): positive
        long now = e.timestamp;
        if (!primed) {
            curX = baseX = roll;
            curY = baseY = pitch;
            lastNanos = now;
            primed = true;
            listener.onTilt(0f, 0f);
            return;
        }
        float dt = Math.min(0.2f, (now - lastNanos) / 1_000_000_000f);
        lastNanos = now;
        float aFast = 1f - (float) Math.exp(-dt / FAST_SECONDS);
        float aBase = 1f - (float) Math.exp(-dt / BASE_SECONDS);
        curX += (roll - curX) * aFast;
        curY += (pitch - curY) * aFast;
        baseX += (curX - baseX) * aBase;
        baseY += (curY - baseY) * aBase;
        listener.onTilt(clamp((curX - baseX) / FULL_TILT), clamp((curY - baseY) / FULL_TILT));
    }

    @Override
    public void onAccuracyChanged(Sensor sensor, int accuracy) {
    }

    private static float clamp(float v) {
        return Math.max(-1f, Math.min(1f, v));
    }
}
