package com.example.drivereventapp;

import android.os.Bundle;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.google.android.material.button.MaterialButton;

public class MainActivity extends AppCompatActivity {

    private boolean isMonitoring = false;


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

        btnStartStop.setOnClickListener(v -> toggleMonitoring());

        btnEventLog.setOnClickListener(v -> {
            Toast.makeText(MainActivity.this, "Opening Event Log...", Toast.LENGTH_SHORT).show();
        });
    }

    private void toggleMonitoring() {
        isMonitoring = !isMonitoring;
        if (isMonitoring) {
            btnStartStop.setText(R.string.btn_stop_detection);
            btnStartStop.setIconResource(R.drawable.ic_road_event);
            tvStatusBadge.setText("DETECTION ACTIVE");
            Toast.makeText(this, "Road condition detection started", Toast.LENGTH_SHORT).show();
        } else {
            btnStartStop.setText(R.string.btn_start_detection);
            btnStartStop.setIconResource(R.drawable.ic_play);
            tvStatusBadge.setText("SYSTEM IDLE");
            Toast.makeText(this, "Road condition detection stopped", Toast.LENGTH_SHORT).show();
        }
    }
}