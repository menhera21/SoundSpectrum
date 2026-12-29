package com.rois.spectroid;

import android.content.Context;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;

/**
 * Drives the compass strip ({@link CompassView}) from the device's rotation vector sensor,
 * falling back to accelerometer + magnetic field when there is no rotation vector.
 */
final class CompassController implements SensorEventListener {
    private final Context context;
    private final CompassView compassView;

    private SensorManager sensorManager;
    private Sensor rotSensor;
    private boolean compassAvailable = false;
    private boolean lowAccuracy = false;
    private final float[] rotMat = new float[9];
    private final float[] orient = new float[3];
    private final float[] accelVals = new float[3];
    private final float[] magVals = new float[3];
    private boolean hasAccel = false;
    private boolean hasMag = false;
    private float lastAzimuth = 0f;

    CompassController(Context context, CompassView compassView) {
        this.context = context;
        this.compassView = compassView;
    }

    /** Registers the sensors; call from onResume. */
    @SuppressWarnings("deprecation")
    void start() {
        sensorManager = (SensorManager) context.getSystemService(Context.SENSOR_SERVICE);
        compassAvailable = false;
        lowAccuracy = false;
        hasAccel = false;
        hasMag = false;
        rotSensor = sensorManager != null ? sensorManager.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR) : null;
        if (rotSensor != null) {
            sensorManager.registerListener(this, rotSensor, SensorManager.SENSOR_DELAY_UI);
            compassAvailable = true;
        } else if (sensorManager != null) {
            Sensor a = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
            Sensor m = sensorManager.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD);
            if (a != null && m != null) {
                sensorManager.registerListener(this, a, SensorManager.SENSOR_DELAY_UI);
                sensorManager.registerListener(this, m, SensorManager.SENSOR_DELAY_UI);
                compassAvailable = true;
            }
        }
        if (!compassAvailable) {
            compassView.setMessage(Str.s("无方位传感器"));
        } else {
            compassView.setMessage(null);
            compassView.setLowAccuracy(false);
        }
    }

    /** Unregisters the sensors; call from onPause. */
    void stop() {
        if (sensorManager != null) {
            sensorManager.unregisterListener(this);
        }
    }

    @Override
    public void onSensorChanged(SensorEvent event) {
        int type = event.sensor.getType();
        if (type == Sensor.TYPE_ROTATION_VECTOR) {
            SensorManager.getRotationMatrixFromVector(rotMat, event.values);
            SensorManager.getOrientation(rotMat, orient);
            updateAzimuth((float) Math.toDegrees(orient[0]));
        } else if (type == Sensor.TYPE_ACCELEROMETER) {
            System.arraycopy(event.values, 0, accelVals, 0, 3);
            hasAccel = true;
        } else if (type == Sensor.TYPE_MAGNETIC_FIELD) {
            System.arraycopy(event.values, 0, magVals, 0, 3);
            hasMag = true;
        }
        if (rotSensor == null && hasAccel && hasMag) {
            if (SensorManager.getRotationMatrix(rotMat, null, accelVals, magVals)) {
                SensorManager.getOrientation(rotMat, orient);
                updateAzimuth((float) Math.toDegrees(orient[0]));
            }
        }
    }

    @Override
    public void onAccuracyChanged(Sensor sensor, int accuracy) {
        if (sensor.getType() == Sensor.TYPE_ROTATION_VECTOR
                || (rotSensor == null && sensor.getType() == Sensor.TYPE_MAGNETIC_FIELD)) {
            lowAccuracy = accuracy == SensorManager.SENSOR_STATUS_UNRELIABLE
                    || accuracy == SensorManager.SENSOR_STATUS_ACCURACY_LOW;
            if (compassAvailable) compassView.setLowAccuracy(lowAccuracy);
        }
    }

    private void updateAzimuth(float az) {
        lastAzimuth = ((az % 360f) + 360f) % 360f;
        compassView.setAzimuth(lastAzimuth);
    }
}
