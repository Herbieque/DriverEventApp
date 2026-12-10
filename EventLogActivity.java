package com.example.drivereventapp;

import android.os.Bundle;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.CheckBox;
import android.widget.ListView;
import android.widget.Spinner;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.button.MaterialButton;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** Shows the events of the current run, or of a saved session, newest first. */
public class EventLogActivity extends AppCompatActivity {

    private Spinner spinnerSession;
    private CheckBox cbShowRejected;
    private TextView tvSummary;

    private List<Long> sessionStarts = new ArrayList<>();
    private List<EventRecord> loaded = new ArrayList<>();
    private final List<String> rows = new ArrayList<>();
    private ArrayAdapter<String> rowsAdapter;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_event_log);

        spinnerSession = findViewById(R.id.spinnerSession);
        cbShowRejected = findViewById(R.id.cbShowRejected);
        tvSummary = findViewById(R.id.tvSummary);
        ListView listEvents = findViewById(R.id.listEvents);
        MaterialButton btnBack = findViewById(R.id.btnBack);

        rowsAdapter = new ArrayAdapter<>(this, android.R.layout.simple_list_item_1, rows);
        listEvents.setAdapter(rowsAdapter);
        listEvents.setEmptyView(findViewById(R.id.tvEmpty));

        spinnerSession.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                loadSession(sessionStarts.get(position));
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {
            }
        });
        cbShowRejected.setOnCheckedChangeListener((button, checked) -> refresh());
        btnBack.setOnClickListener(v -> finish());

        EventStore.loadSessions(this, this::showSessions);
    }

    private void showSessions(List<Long> starts) {
        if (isDestroyed()) return;
        sessionStarts = new ArrayList<>(starts);

        // A run with no events yet is not in the database, but should still be selectable
        long current = EventStore.peekSessionStartMs();
        if (current != 0L && !sessionStarts.contains(current)) {
            sessionStarts.add(0, current);
        }

        List<String> labels = new ArrayList<>();
        SimpleDateFormat format = new SimpleDateFormat("MMM d, yyyy h:mm a", Locale.US);
        for (long start : sessionStarts) {
            String when = format.format(new Date(start));
            labels.add(start == current ? "Current run (" + when + ")" : "Saved: " + when);
        }
        spinnerSession.setAdapter(new ArrayAdapter<>(this,
                android.R.layout.simple_spinner_dropdown_item, labels));

        // The spinner loads the first entry itself; with no sessions it needs a manual refresh
        if (sessionStarts.isEmpty()) refresh();
    }

    private void loadSession(long sessionStartMs) {
        EventStore.loadSession(this, sessionStartMs, events -> {
            if (isDestroyed()) return;
            loaded = events;
            refresh();
        });
    }

    private void refresh() {
        boolean showRejected = cbShowRejected.isChecked();
        rows.clear();
        int roadEvents = 0;
        for (EventRecord r : loaded) {
            if (r.isRoadEvent()) roadEvents++;
            if (showRejected || r.isRoadEvent()) rows.add(r.toDisplayText());
        }
        int rejected = loaded.size() - roadEvents;
        tvSummary.setText(String.format(Locale.US, "%d road events, %d rejected detections",
                roadEvents, rejected));
        rowsAdapter.notifyDataSetChanged();
    }
}
