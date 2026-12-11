package com.example.drivereventapp;

import android.Manifest;
import android.content.ComponentName;
import android.content.Intent;
import android.content.ServiceConnection;
import android.content.pm.PackageManager;
import android.location.Location;
import android.os.Build;
import android.os.Bundle;
import android.os.IBinder;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.google.android.material.button.MaterialButton;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The screen. Detection itself runs in DetectionService; this class starts and stops it,
 * and shows what it reports while the screen is open.
 */
public class MainActivity extends AppCompatActivity implements DetectionService.Listener {

    private static final float MPS_TO_MPH = 2.23694f;

    private DetectionService service;   // null while not connected
    private boolean bound = false;
    private ActivityResultLauncher<String[]> permissionLauncher;

    private TextView tvLatitude;
    private TextView tvLongitude;
    private TextView tvSpeed;
    private TextView tvAcceleration;
    private TextView tvEventDetectionStatus;
    private TextView tvEventDetails;
    private TextView tvStatusBadge;

    private MaterialButton btnStartStop;
    private MaterialButton btnEventLog;

    private final ServiceConnection connection = new ServiceConnection() {
        @Override
        public void onServiceConnected(ComponentName name, IBinder binder) {
            service = ((DetectionService.LocalBinder) binder).getService();
            service.setListener(MainActivity.this);

            // Catch the screen up with a service that kept running while it was closed
            showMonitoring(service.isMonitoring());
            Location fix = service.getLastFix();
            if (fix != null) onLocation(fix);
            if (service.getEventCount() > 0) {
                showEvent(service.getEventCount(), service.getLastEventDetails());
            }
        }

        @Override
        public void onServiceDisconnected(ComponentName name) {
            service = null;
        }
    };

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

        permissionLauncher = registerForActivityResult(
                new ActivityResultContracts.RequestMultiplePermissions(),
                this::onPermissionResult);

        btnStartStop.setOnClickListener(v -> toggleMonitoring());
        btnEventLog.setOnClickListener(v ->
                startActivity(new Intent(MainActivity.this, EventLogActivity.class)));

        // TEST ONLY: long-press the Event Log button to fake an impact
        btnEventLog.setOnLongClickListener(v -> {
            if (service != null) service.simulateImpact();
            return true;
        });
    }

    @Override
    protected void onStart() {
        super.onStart();
        // Creates the service if needed. It only keeps running on its own once started.
        bound = bindService(new Intent(this, DetectionService.class), connection, BIND_AUTO_CREATE);
    }

    @Override
    protected void onStop() {
        super.onStop();
        if (service != null) service.setListener(null);
        if (bound) {
            unbindService(connection);
            bound = false;
        }
        service = null;
    }

    // ---- Starting and stopping ----

    private void toggleMonitoring() {
        if (service != null && service.isMonitoring()) {
            service.stopMonitoring();
        } else {
            startDetection();
        }
    }

    private void startDetection() {
        if (hasFineLocationPermission()) {
            launchService();
            return;
        }
        List<String> permissions = new ArrayList<>();
        permissions.add(Manifest.permission.ACCESS_FINE_LOCATION);
        permissions.add(Manifest.permission.ACCESS_COARSE_LOCATION);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            // Needed to show the "detection active" notification; detection works without it
            permissions.add(Manifest.permission.POST_NOTIFICATIONS);
        }
        permissionLauncher.launch(permissions.toArray(new String[0]));
    }

    private void launchService() {
        ContextCompat.startForegroundService(this,
                new Intent(this, DetectionService.class).setAction(DetectionService.ACTION_START));
    }

    private boolean hasFineLocationPermission() {
        return ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)
                == PackageManager.PERMISSION_GRANTED;
    }

    private void onPermissionResult(Map<String, Boolean> result) {
        if (hasFineLocationPermission()) {
            launchService();
        } else {
            tvSpeed.setText("No permission");
            Toast.makeText(this, "Precise location is required to detect events",
                    Toast.LENGTH_LONG).show();
        }
    }

    // ---- Display ----

    private void showMonitoring(boolean monitoring) {
        if (monitoring) {
            btnStartStop.setText(R.string.btn_stop_detection);
            btnStartStop.setIconResource(R.drawable.ic_road_event);
            tvStatusBadge.setText("DETECTION ACTIVE");
        } else {
            btnStartStop.setText(R.string.btn_start_detection);
            btnStartStop.setIconResource(R.drawable.ic_play);
            tvStatusBadge.setText("SYSTEM IDLE");
        }
    }

    private void showEvent(int roadEventCount, String details) {
        tvEventDetectionStatus.setText("Road event #" + roadEventCount + " detected");
        tvEventDetails.setText(details);
    }

    // ---- DetectionService.Listener ----

    @Override
    public void onMonitoringChanged(boolean monitoring) {
        showMonitoring(monitoring);
        Toast.makeText(this, monitoring
                ? "Road condition detection started"
                : "Road condition detection stopped", Toast.LENGTH_SHORT).show();
    }

    @Override
    public void onAcceleration(double magnitude) {
        tvAcceleration.setText(String.format(Locale.US, "%.2f m/s²", magnitude));
    }

    @Override
    public void onLocation(Location location) {
        tvLatitude.setText(String.format(Locale.US, "%.6f", location.getLatitude()));
        tvLongitude.setText(String.format(Locale.US, "%.6f", location.getLongitude()));
        if (location.hasSpeed()) {
            tvSpeed.setText(String.format(Locale.US, "%.1f mph",
                    location.getSpeed() * MPS_TO_MPH));
        }
    }

    @Override
    public void onGpsDisabled() {
        tvSpeed.setText("GPS off");
    }

    @Override
    public void onDetection(RoadEventDetector.Result result, int roadEventCount, String details) {
        // Rejected bursts only go to the log, so they don't overwrite a real event
        if (result.decision == RoadEventDetector.Decision.ROAD_EVENT) {
            showEvent(roadEventCount, details);
        }
    }

    @Override
    public void onError(String message) {
        Toast.makeText(this, message, Toast.LENGTH_LONG).show();
    }
}
