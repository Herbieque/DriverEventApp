package com.example.drivereventapp;

import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.os.Bundle;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.google.android.material.button.MaterialButton;

import java.util.Locale;

public class MainActivity extends AppCompatActivity implements SensorEventListener {

    private boolean isMonitoring = false;

    private SensorManager sensorManager;
    private Sensor accelerationSensor;
    private final float[] gravity = new float[3];
    private boolean gravityInitialized = false;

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

        initAccelerometer();

        btnStartStop.setOnClickListener(v -> toggleMonitoring());

        btnEventLog.setOnClickListener(v -> {
            Toast.makeText(MainActivity.this, "Opening Event Log...", Toast.LENGTH_SHORT).show();
        });
    }

    private void initAccelerometer() {
        sensorManager = (SensorManager) getSystemService(SENSOR_SERVICE);
        if (sensorManager == null) return;

        // Prefer the sensor that already excludes gravity
        accelerationSensor = sensorManager.getDefaultSensor(Sensor.TYPE_LINEAR_ACCELERATION);
        if (accelerationSensor == null) {
            accelerationSensor = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
        }
    }

    private void startAccelerometer() {
        if (accelerationSensor == null) {
            tvAcceleration.setText("Unavailable");
            return;
        }
        gravityInitialized = false;
        sensorManager.registerListener(this, accelerationSensor, SensorManager.SENSOR_DELAY_UI);
    }

    private void stopAccelerometer() {
        if (sensorManager != null) {
            sensorManager.unregisterListener(this);
        }
    }

    @Override
    public void onSensorChanged(SensorEvent event) {
        float x = event.values[0];
        float y = event.values[1];
        float z = event.values[2];

        // The raw accelerometer includes gravity, so filter it out
        if (event.sensor.getType() == Sensor.TYPE_ACCELEROMETER) {
            if (!gravityInitialized) {
                System.arraycopy(event.values, 0, gravity, 0, 3);
                gravityInitialized = true;
            }
            final float alpha = 0.8f;
            gravity[0] = alpha * gravity[0] + (1 - alpha) * x;
            gravity[1] = alpha * gravity[1] + (1 - alpha) * y;
            gravity[2] = alpha * gravity[2] + (1 - alpha) * z;
            x -= gravity[0];
            y -= gravity[1];
            z -= gravity[2];
        }

        double magnitude = Math.sqrt(x * x + y * y + z * z);
        tvAcceleration.setText(String.format(Locale.US, "%.2f m/s²", magnitude));
    }

    @Override
    public void onAccuracyChanged(Sensor sensor, int accuracy) {
        // Not needed for this app
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (isMonitoring) {
            startAccelerometer();
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        stopAccelerometer();
    }

    private void toggleMonitoring() {
        isMonitoring = !isMonitoring;
        if (isMonitoring) {
            btnStartStop.setText(R.string.btn_stop_detection);
            btnStartStop.setIconResource(R.drawable.ic_road_event);
            tvStatusBadge.setText("DETECTION ACTIVE");
            startAccelerometer();
            Toast.makeText(this, "Road condition detection started", Toast.LENGTH_SHORT).show();
        } else {
            btnStartStop.setText(R.string.btn_start_detection);
            btnStartStop.setIconResource(R.drawable.ic_play);
            tvStatusBadge.setText("SYSTEM IDLE");
            stopAccelerometer();
            Toast.makeText(this, "Road condition detection stopped", Toast.LENGTH_SHORT).show();
        }
    }
}
