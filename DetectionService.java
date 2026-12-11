package com.example.drivereventapp;

import android.Manifest;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Binder;
import android.os.Build;
import android.os.Bundle;
import android.os.IBinder;
import android.os.PowerManager;
import android.os.SystemClock;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.app.NotificationCompat;
import androidx.core.content.ContextCompat;

import java.io.BufferedWriter;
import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
import java.util.Locale;

/**
 * Foreground service that runs road event detection. It owns the sensors, the GPS, the
 * detector, the raw data recording and the saving of events, so detection keeps working
 * when the app is in the background or the screen is off. MainActivity only displays what
 * the service reports.
 */
public class DetectionService extends Service implements SensorEventListener, LocationListener {

    public static final String ACTION_START = "com.example.drivereventapp.action.START";
    public static final String ACTION_STOP = "com.example.drivereventapp.action.STOP";

    /** Callbacks for the screen. They are always called on the main thread. */
    public interface Listener {
        void onMonitoringChanged(boolean monitoring);

        void onAcceleration(double magnitude);

        void onLocation(Location location);

        void onGpsDisabled();

        void onDetection(RoadEventDetector.Result result, int roadEventCount, String details);

        void onError(String message);
    }

    public class LocalBinder extends Binder {
        public DetectionService getService() {
            return DetectionService.this;
        }
    }

    private static final String TAG = "DetectionService";
    private static final String CHANNEL_ID = "detection";
    private static final int NOTIFICATION_ID = 1;
    private static final float MPS_TO_MPH = 2.23694f;
    // A GPS speed older than this is treated as unknown
    private static final long MAX_SPEED_AGE_NS = 3_000_000_000L;
    // A GPS position older than this is not stored with an event
    private static final long MAX_FIX_AGE_NS = 10_000_000_000L;
    // Time constant of the low-pass filter that estimates gravity
    private static final float GRAVITY_TIME_CONSTANT_S = 0.5f;
    // Safety limit so the wake lock can never be held forever
    private static final long WAKE_LOCK_TIMEOUT_MS = 12L * 60 * 60 * 1000;

    private final IBinder binder = new LocalBinder();
    private Listener listener;
    private boolean monitoring = false;

    private SensorManager sensorManager;
    private Sensor accelerationSensor;
    private Sensor gravitySensor;
    private Sensor gyroscopeSensor;
    private final float[] gravity = new float[3];
    private boolean gravityInitialized = false;
    private long lastGravityTimestampNs = 0L;
    private double yawRate = 0.0;
    private double rotationMagnitude = 0.0;

    private LocationManager locationManager;
    private Location lastSpeedFix;
    private Location lastFix;

    private final RoadEventDetector detector = new RoadEventDetector();
    private int eventCount = 0;
    private String lastEventDetails;

    private PowerManager.WakeLock wakeLock;

    // Raw data recording, used to choose and justify the thresholds
    private BufferedWriter dataWriter;

    @Override
    public void onCreate() {
        super.onCreate();
        sensorManager = (SensorManager) getSystemService(SENSOR_SERVICE);
        locationManager = (LocationManager) getSystemService(LOCATION_SERVICE);
        initSensors();
        createNotificationChannel();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return binder;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && ACTION_STOP.equals(intent.getAction())) {
            stopMonitoring();
        } else {
            startMonitoring();
        }
        // If the system ends the service, do not restart it without the user
        return START_NOT_STICKY;
    }

    @Override
    public void onDestroy() {
        if (monitoring) {
            monitoring = false;
            shutDown();
        }
        super.onDestroy();
    }

    // ---- Used by MainActivity ----

    public void setListener(@Nullable Listener listener) {
        this.listener = listener;
    }

    public boolean isMonitoring() {
        return monitoring;
    }

    public int getEventCount() {
        return eventCount;
    }

    @Nullable
    public String getLastEventDetails() {
        return lastEventDetails;
    }

    @Nullable
    public Location getLastFix() {
        return lastFix;
    }

    public void stopMonitoring() {
        if (monitoring) {
            monitoring = false;
            shutDown();
        }
        stopForeground(STOP_FOREGROUND_REMOVE);
        stopSelf();
        if (listener != null) listener.onMonitoringChanged(false);
    }

    /** TEST ONLY: feeds a fake impact through the same path as a real one. */
    public void simulateImpact() {
        RoadEventDetector test = new RoadEventDetector();
        test.onRotation(0.05, 0.1);   // yaw rate, total rotation
        long start = SystemClock.elapsedRealtimeNanos();
        for (int i = 0; i < 10; i++) {
            double magnitude = i < 4 ? 8.0 : 0.2;   // 4 strong samples, then calm
            RoadEventDetector.Result result =
                    test.onAcceleration(start + i * 20_000_000L, magnitude, 10.0); // 10 m/s
            if (result != null) handleResult(result);
        }
    }

    // ---- Starting and stopping ----

    private void startMonitoring() {
        // startForegroundService() requires this call within a few seconds, so do it first
        try {
            Notification notification = buildNotification();
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(NOTIFICATION_ID, notification,
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION);
            } else {
                startForeground(NOTIFICATION_ID, notification);
            }
        } catch (SecurityException | IllegalStateException e) {
            Log.e(TAG, "Could not start as a foreground service", e);
            if (listener != null) listener.onError("Could not start detection");
            stopSelf();
            return;
        }

        if (monitoring) return;

        if (accelerationSensor == null) {
            if (listener != null) listener.onError("This device has no acceleration sensor");
            stopForeground(STOP_FOREGROUND_REMOVE);
            stopSelf();
            return;
        }

        monitoring = true;
        eventCount = 0;
        lastEventDetails = null;
        gravityInitialized = false;
        yawRate = 0.0;
        rotationMagnitude = 0.0;
        detector.reset();
        EventStore.startSession();
        openDataFile();
        acquireWakeLock();

        register(accelerationSensor);
        register(gravitySensor);
        register(gyroscopeSensor);
        if (gyroscopeSensor == null) {
            Log.w(TAG, "No gyroscope: turns cannot be rejected");
        }
        startLocation();

        if (listener != null) listener.onMonitoringChanged(true);
    }

    private void shutDown() {
        if (sensorManager != null) sensorManager.unregisterListener(this);
        stopLocation();
        closeDataFile();
        releaseWakeLock();
    }

    private void acquireWakeLock() {
        // Keeps the CPU running so sensor readings continue with the screen off
        PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
        if (pm == null) return;
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "DriveEventApp:detection");
        wakeLock.acquire(WAKE_LOCK_TIMEOUT_MS);
    }

    private void releaseWakeLock() {
        if (wakeLock != null && wakeLock.isHeld()) wakeLock.release();
        wakeLock = null;
    }

    // ---- Notification ----

    private void createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel channel = new NotificationChannel(CHANNEL_ID,
                    "Road detection", NotificationManager.IMPORTANCE_LOW);
            NotificationManager manager = getSystemService(NotificationManager.class);
            if (manager != null) manager.createNotificationChannel(channel);
        }
    }

    private Notification buildNotification() {
        Intent openIntent = new Intent(this, MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent open = PendingIntent.getActivity(this, 0, openIntent,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        PendingIntent stop = PendingIntent.getService(this, 1,
                new Intent(this, DetectionService.class).setAction(ACTION_STOP),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);

        return new NotificationCompat.Builder(this, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_road_event)
                .setContentTitle("Road condition detection active")
                .setContentText(eventCount == 0
                        ? "Monitoring the road"
                        : eventCount + " road events detected")
                .setContentIntent(open)
                .addAction(0, "Stop", stop)
                .setCategory(NotificationCompat.CATEGORY_SERVICE)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .build();
    }

    private void updateNotification() {
        NotificationManager manager =
                (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (manager != null) manager.notify(NOTIFICATION_ID, buildNotification());
    }

    // ---- Sensors ----

    private void initSensors() {
        if (sensorManager == null) return;

        // Prefer the sensor that already excludes gravity
        accelerationSensor = sensorManager.getDefaultSensor(Sensor.TYPE_LINEAR_ACCELERATION);
        if (accelerationSensor == null) {
            accelerationSensor = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
        } else {
            // The gravity direction is needed to isolate yaw from the gyroscope
            gravitySensor = sensorManager.getDefaultSensor(Sensor.TYPE_GRAVITY);
            if (gravitySensor == null) {
                gravitySensor = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
            }
        }
        gyroscopeSensor = sensorManager.getDefaultSensor(Sensor.TYPE_GYROSCOPE);
    }

    private void register(Sensor sensor) {
        // GAME rate (about 50 Hz) is needed because pothole impacts are very brief
        if (sensor != null) {
            sensorManager.registerListener(this, sensor, SensorManager.SENSOR_DELAY_GAME);
        }
    }

    @Override
    public void onSensorChanged(SensorEvent event) {
        int type = event.sensor.getType();
        if (type == Sensor.TYPE_GYROSCOPE) {
            handleGyroscope(event);
        } else if (type == Sensor.TYPE_GRAVITY) {
            System.arraycopy(event.values, 0, gravity, 0, 3);
            gravityInitialized = true;
        } else if (type == Sensor.TYPE_LINEAR_ACCELERATION) {
            handleLinearAcceleration(event.timestamp,
                    event.values[0], event.values[1], event.values[2]);
        } else if (type == Sensor.TYPE_ACCELEROMETER) {
            updateGravity(event);
            // Only compute linear acceleration here if there is no dedicated sensor
            if (accelerationSensor.getType() == Sensor.TYPE_ACCELEROMETER) {
                handleLinearAcceleration(event.timestamp, event.values[0] - gravity[0],
                        event.values[1] - gravity[1], event.values[2] - gravity[2]);
            }
        }
    }

    @Override
    public void onAccuracyChanged(Sensor sensor, int accuracy) {
        // Not needed for this app
    }

    private void updateGravity(SensorEvent event) {
        if (!gravityInitialized) {
            System.arraycopy(event.values, 0, gravity, 0, 3);
            gravityInitialized = true;
        } else {
            float dt = (event.timestamp - lastGravityTimestampNs) / 1e9f;
            float alpha = GRAVITY_TIME_CONSTANT_S / (GRAVITY_TIME_CONSTANT_S + dt);
            for (int i = 0; i < 3; i++) {
                gravity[i] = alpha * gravity[i] + (1 - alpha) * event.values[i];
            }
        }
        lastGravityTimestampNs = event.timestamp;
    }

    private void handleGyroscope(SensorEvent event) {
        float x = event.values[0];
        float y = event.values[1];
        float z = event.values[2];
        rotationMagnitude = Math.sqrt(x * x + y * y + z * z);

        // Yaw is the rotation around the vertical axis, however the phone is mounted
        double g = Math.sqrt(gravity[0] * gravity[0] + gravity[1] * gravity[1]
                + gravity[2] * gravity[2]);
        yawRate = (gravityInitialized && g > 0)
                ? Math.abs(x * gravity[0] + y * gravity[1] + z * gravity[2]) / g
                : 0.0;

        detector.onRotation(yawRate, rotationMagnitude);
    }

    private void handleLinearAcceleration(long timestampNs, float x, float y, float z) {
        double magnitude = Math.sqrt(x * x + y * y + z * z);
        if (listener != null) listener.onAcceleration(magnitude);

        double speed = currentSpeedMps();
        RoadEventDetector.Result result =
                detector.onAcceleration(timestampNs, magnitude, speed);
        recordSample(magnitude, speed, result);
        if (result != null) {
            handleResult(result);
        }
    }

    // ---- Detection results ----

    private void handleResult(RoadEventDetector.Result r) {
        String speedText = Double.isNaN(r.speedMps)
                ? "speed unknown"
                : String.format(Locale.US, "%.1f mph", r.speedMps * MPS_TO_MPH);
        String details = String.format(Locale.US,
                "Peak %.1f m/s², %d ms, yaw %.2f rad/s, %s",
                r.peakAcceleration, r.durationMs, r.peakYawRate, speedText);
        Log.d(TAG, r.decision + ": " + details);

        // Every detected burst is stored with its classification, so rejected ones
        // can be reviewed when choosing thresholds
        boolean hasFix = lastFix != null && SystemClock.elapsedRealtimeNanos()
                - lastFix.getElapsedRealtimeNanos() <= MAX_FIX_AGE_NS;
        EventStore.add(this, new EventRecord(EventStore.ensureSessionStartMs(),
                System.currentTimeMillis(),
                hasFix ? Double.valueOf(lastFix.getLatitude()) : null,
                hasFix ? Double.valueOf(lastFix.getLongitude()) : null,
                r.peakAcceleration, r.durationMs, r.peakYawRate,
                Double.isNaN(r.speedMps) ? null : Double.valueOf(r.speedMps),
                r.decision.name()));

        // Rejected bursts only go to the log, so they don't count as road events
        if (r.decision == RoadEventDetector.Decision.ROAD_EVENT) {
            eventCount++;
            lastEventDetails = details;
            if (monitoring) updateNotification();
        }
        if (listener != null) listener.onDetection(r, eventCount, details);
    }

    // ---- Location ----

    private void startLocation() {
        // Checked directly here so Android Studio can verify it before the request below
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)
                != PackageManager.PERMISSION_GRANTED) {
            return;
        }
        if (locationManager == null
                || !locationManager.getAllProviders().contains(LocationManager.GPS_PROVIDER)) {
            return;
        }
        locationManager.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000L, 0f, this);
    }

    private void stopLocation() {
        if (locationManager != null) {
            locationManager.removeUpdates(this);
        }
        lastSpeedFix = null;
        lastFix = null;
    }

    @Override
    public void onLocationChanged(@NonNull Location location) {
        lastFix = location;
        if (location.hasSpeed()) {
            lastSpeedFix = location;
        }
        if (listener != null) listener.onLocation(location);
    }

    // These three are overridden to avoid crashes on Android 10 and older
    @Override
    public void onProviderEnabled(@NonNull String provider) {
    }

    @Override
    public void onProviderDisabled(@NonNull String provider) {
        lastSpeedFix = null;
        lastFix = null;
        if (listener != null) listener.onGpsDisabled();
    }

    @Override
    public void onStatusChanged(String provider, int status, Bundle extras) {
    }

    private double currentSpeedMps() {
        if (lastSpeedFix == null || SystemClock.elapsedRealtimeNanos()
                - lastSpeedFix.getElapsedRealtimeNanos() > MAX_SPEED_AGE_NS) {
            return Double.NaN;
        }
        return lastSpeedFix.getSpeed();
    }

    // ---- Raw data recording ----

    private void openDataFile() {
        File file = new File(getExternalFilesDir(null),
                "drive_" + System.currentTimeMillis() + ".csv");
        try {
            dataWriter = new BufferedWriter(new FileWriter(file, true));
            dataWriter.write("time_ms,accel_mps2,yaw_rad_s,rotation_rad_s,speed_mps,decision\n");
        } catch (IOException e) {
            Log.e(TAG, "Could not open data file", e);
            dataWriter = null;
        }
    }

    private void recordSample(double magnitude, double speed, RoadEventDetector.Result result) {
        if (dataWriter == null) return;
        try {
            dataWriter.write(String.format(Locale.US, "%d,%.3f,%.3f,%.3f,%.2f,%s\n",
                    System.currentTimeMillis(), magnitude, yawRate, rotationMagnitude,
                    speed, result == null ? "" : result.decision.name()));
        } catch (IOException e) {
            Log.e(TAG, "Could not write sample", e);
        }
    }

    private void closeDataFile() {
        if (dataWriter == null) return;
        try {
            dataWriter.close();
        } catch (IOException e) {
            Log.e(TAG, "Could not close data file", e);
        }
        dataWriter = null;
    }
}
