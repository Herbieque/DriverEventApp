package com.example.drivereventapp;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Bundle;
import android.os.SystemClock;
import android.util.Log;
import android.view.WindowManager;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.google.android.material.button.MaterialButton;

import java.io.BufferedWriter;
import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
import java.util.Locale;
import java.util.Map;

public class MainActivity extends AppCompatActivity
        implements SensorEventListener, LocationListener {

    private static final String TAG = "MainActivity";
    private static final float MPS_TO_MPH = 2.23694f;
    // A GPS speed older than this is treated as unknown
    private static final long MAX_SPEED_AGE_NS = 3_000_000_000L;
    // A GPS position older than this is not stored with an event
    private static final long MAX_FIX_AGE_NS = 10_000_000_000L;
    // Time constant of the low-pass filter that estimates gravity
    private static final float GRAVITY_TIME_CONSTANT_S = 0.5f;

    private boolean isMonitoring = false;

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
    private ActivityResultLauncher<String[]> locationPermissionLauncher;

    private final RoadEventDetector detector = new RoadEventDetector();
    private int eventCount = 0;

    // Raw data recording, used to choose and justify the thresholds
    private BufferedWriter dataWriter;
    private File dataFile;

    private TextView tvLatitude;
    private TextView tvLongitude;
    private TextView tvSpeed;
    private TextView tvAcceleration;
    private TextView tvEventDetectionStatus;
    private TextView tvEventDetails;
    private TextView tvStatusBadge;

    private MaterialButton btnStartStop;
    private MaterialButton btnEventLog;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_main);

        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main), (v, insets) -> {
            Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom);
            return insets;
        });

        // Initialize UI components
        tvLatitude = findViewById(R.id.tvLatitude);
        tvLongitude = findViewById(R.id.tvLongitude);
        tvSpeed = findViewById(R.id.tvSpeed);
        tvAcceleration = findViewById(R.id.tvAcceleration);
        tvEventDetectionStatus = findViewById(R.id.tvEventDetectionStatus);
        tvEventDetails = findViewById(R.id.tvEventDetails);
        tvStatusBadge = findViewById(R.id.tvStatusBadge);

        btnStartStop = findViewById(R.id.btnStartStop);
        btnEventLog = findViewById(R.id.btnEventLog);

        initSensors();
        locationManager = (LocationManager) getSystemService(LOCATION_SERVICE);

        locationPermissionLauncher = registerForActivityResult(
                new ActivityResultContracts.RequestMultiplePermissions(),
                this::onLocationPermissionResult);

        btnStartStop.setOnClickListener(v -> toggleMonitoring());

        btnEventLog.setOnClickListener(v ->
                startActivity(new Intent(MainActivity.this, EventLogActivity.class)));
    }

    private void initSensors() {
        sensorManager = (SensorManager) getSystemService(SENSOR_SERVICE);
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

    private void startSensors() {
        if (accelerationSensor == null) {
            tvAcceleration.setText("Unavailable");
            return;
        }
        gravityInitialized = false;
        yawRate = 0.0;
        rotationMagnitude = 0.0;
        detector.reset();

        register(accelerationSensor);
        register(gravitySensor);
        register(gyroscopeSensor);
        if (gyroscopeSensor == null) {
            Log.w(TAG, "No gyroscope: turns cannot be rejected");
        }
    }

    private void register(Sensor sensor) {
        // GAME rate (about 50 Hz) is needed because pothole impacts are very brief
        if (sensor != null) {
            sensorManager.registerListener(this, sensor, SensorManager.SENSOR_DELAY_GAME);
        }
    }

    private void stopSensors() {
        if (sensorManager != null) {
            sensorManager.unregisterListener(this);
        }
    }

    private boolean hasFineLocationPermission() {
        return ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)
                == PackageManager.PERMISSION_GRANTED;
    }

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

    private void onLocationPermissionResult(Map<String, Boolean> result) {
        if (!hasFineLocationPermission()) {
            tvSpeed.setText("No permission");
            Toast.makeText(this, "Precise location is required to detect events",
                    Toast.LENGTH_LONG).show();
        } else if (isMonitoring) {
            startLocation();
        }
    }

    @Override
    public void onLocationChanged(@NonNull Location location) {
        lastFix = location;
        tvLatitude.setText(String.format(Locale.US, "%.6f", location.getLatitude()));
        tvLongitude.setText(String.format(Locale.US, "%.6f", location.getLongitude()));
        if (location.hasSpeed()) {
            lastSpeedFix = location;
            tvSpeed.setText(String.format(Locale.US, "%.1f mph",
                    location.getSpeed() * MPS_TO_MPH));
        }
    }

    // These three are overridden to avoid crashes on Android 10 and older
    @Override
    public void onProviderEnabled(@NonNull String provider) {
    }

    @Override
    public void onProviderDisabled(@NonNull String provider) {
        lastSpeedFix = null;
        lastFix = null;
        tvSpeed.setText("GPS off");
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
        tvAcceleration.setText(String.format(Locale.US, "%.2f m/s²", magnitude));

        double speed = currentSpeedMps();
        RoadEventDetector.Result result =
                detector.onAcceleration(timestampNs, magnitude, speed);
        recordSample(magnitude, speed, result);
        if (result != null) {
            showResult(result);
        }
    }

    private void showResult(RoadEventDetector.Result r) {
        String details = String.format(Locale.US,
                "Peak %.1f m/s², %d ms, yaw %.2f rad/s, speed %.1f mph",
                r.peakAcceleration, r.durationMs, r.peakYawRate, r.speedMps * MPS_TO_MPH);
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

        // Rejected bursts only go to the log, so they don't overwrite a real event
        if (r.decision == RoadEventDetector.Decision.ROAD_EVENT) {
            eventCount++;
            tvEventDetectionStatus.setText("Road event #" + eventCount + " detected");
            tvEventDetails.setText(details);
        }
    }

    private void openDataFile() {
        if (dataFile == null) return;
        boolean isNew = !dataFile.exists();
        try {
            dataWriter = new BufferedWriter(new FileWriter(dataFile, true));
            if (isNew) {
                dataWriter.write(
                        "time_ms,accel_mps2,yaw_rad_s,rotation_rad_s,speed_mps,decision\n");
            }
        } catch (IOException e) {
            Log.e(TAG, "Could not open data file", e);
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

    @Override
    public void onAccuracyChanged(Sensor sensor, int accuracy) {
        // Not needed for this app
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (isMonitoring) {
            openDataFile();
            startSensors();
            startLocation();
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        stopSensors();
        stopLocation();
        closeDataFile();
    }

    private void toggleMonitoring() {
        isMonitoring = !isMonitoring;
        if (isMonitoring) {
            btnStartStop.setText(R.string.btn_stop_detection);
            btnStartStop.setIconResource(R.drawable.ic_road_event);
            tvStatusBadge.setText("DETECTION ACTIVE");
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

            eventCount = 0;
            EventStore.startSession();
            dataFile = new File(getExternalFilesDir(null),
                    "drive_" + System.currentTimeMillis() + ".csv");
            openDataFile();
            startSensors();
            if (hasFineLocationPermission()) {
                startLocation();
            } else {
                locationPermissionLauncher.launch(new String[]{
                        Manifest.permission.ACCESS_FINE_LOCATION,
                        Manifest.permission.ACCESS_COARSE_LOCATION});
            }
            Toast.makeText(this, "Road condition detection started", Toast.LENGTH_SHORT).show();
        } else {
            btnStartStop.setText(R.string.btn_start_detection);
            btnStartStop.setIconResource(R.drawable.ic_play);
            tvStatusBadge.setText("SYSTEM IDLE");
            getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            stopSensors();
            stopLocation();
            closeDataFile();
            Toast.makeText(this, "Road condition detection stopped", Toast.LENGTH_SHORT).show();
        }
    }
}
