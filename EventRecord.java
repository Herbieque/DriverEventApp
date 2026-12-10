package com.example.drivereventapp;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.room.Entity;
import androidx.room.Index;
import androidx.room.PrimaryKey;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * One detected burst: when and where it happened, how strong it was, and how it was
 * classified. Each row belongs to a run, identified by the time that run started.
 */
@Entity(tableName = "road_events", indices = {@Index("sessionStartMs")})
public class EventRecord {

    public static final String ROAD_EVENT = "ROAD_EVENT";
    private static final double MPS_TO_MPH = 2.23694;

    @PrimaryKey(autoGenerate = true)
    public long id;

    public final long sessionStartMs;
    public final long timestampMs;
    // Null means unknown (no GPS fix). A database cannot store NaN, so null is used.
    @Nullable public final Double latitude;
    @Nullable public final Double longitude;
    public final double peakAcceleration;
    public final long durationMs;
    public final double peakYawRate;
    @Nullable public final Double speedMps;
    @NonNull public final String classification;

    public EventRecord(long sessionStartMs, long timestampMs,
                       @Nullable Double latitude, @Nullable Double longitude,
                       double peakAcceleration, long durationMs, double peakYawRate,
                       @Nullable Double speedMps, @NonNull String classification) {
        this.sessionStartMs = sessionStartMs;
        this.timestampMs = timestampMs;
        this.latitude = latitude;
        this.longitude = longitude;
        this.peakAcceleration = peakAcceleration;
        this.durationMs = durationMs;
        this.peakYawRate = peakYawRate;
        this.speedMps = speedMps;
        this.classification = classification;
    }

    public boolean isRoadEvent() {
        return ROAD_EVENT.equals(classification);
    }

    /** Text shown in the event log list. */
    public String toDisplayText() {
        String where = (latitude == null || longitude == null)
                ? "No GPS fix"
                : String.format(Locale.US, "%.6f, %.6f", latitude, longitude);
        String speed = speedMps == null
                ? "speed unknown"
                : String.format(Locale.US, "%.1f mph", speedMps * MPS_TO_MPH);
        String time = new SimpleDateFormat("HH:mm:ss", Locale.US).format(new Date(timestampMs));
        return String.format(Locale.US, "%s   %s\nPeak %.1f m/s², %d ms, %s\n%s",
                time, classification, peakAcceleration, durationMs, speed, where);
    }
}
