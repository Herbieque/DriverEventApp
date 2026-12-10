package com.example.drivereventapp;

/**
 * Threshold-based road event detector.
 *
 * A road event is reported when ALL of these hold:
 *  1. Gravity-compensated acceleration magnitude reaches IMPACT_THRESHOLD
 *  2. The burst lasts between MIN_DURATION_MS and MAX_DURATION_MS
 *  3. The vehicle is moving at MIN_SPEED_MPS or faster
 *  4. Total rotation stays at or below MAX_ROTATION (phone not being handled)
 *  5. Yaw rate stays at or below MAX_YAW_RATE (not a turn or swerve)
 */
public class RoadEventDetector {

    // STARTING VALUES ONLY: tune these using your recorded drive data
    static final double IMPACT_THRESHOLD = 4.0;  // m/s^2
    static final long MIN_DURATION_MS = 15;      // rejects single-sample noise
    static final long MAX_DURATION_MS = 500;     // longer suggests braking or accelerating
    static final double MIN_SPEED_MPS = 2.5;     // about 5.6 mph
    static final double MAX_YAW_RATE = 0.35;     // rad/s, about 20 deg/s
    static final double MAX_ROTATION = 3.0;      // rad/s

    // A burst ends once the signal stays below the threshold this long
    private static final long QUIET_GAP_MS = 60;
    // Ignore new bursts briefly so one pothole is not counted several times
    private static final long COOLDOWN_MS = 1000;
    private static final long NS_PER_MS = 1_000_000L;

    public enum Decision {
        ROAD_EVENT, TOO_SHORT, TOO_LONG, SPEED_UNKNOWN, STATIONARY, TURNING, PHONE_MOVED
    }

    public static class Result {
        public final Decision decision;
        public final double peakAcceleration;
        public final double peakYawRate;
        public final long durationMs;
        public final double speedMps;

        Result(Decision decision, double peakAcceleration, double peakYawRate,
               long durationMs, double speedMps) {
            this.decision = decision;
            this.peakAcceleration = peakAcceleration;
            this.peakYawRate = peakYawRate;
            this.durationMs = durationMs;
            this.speedMps = speedMps;
        }
    }

    private boolean inBurst;
    private long startNs;
    private long lastAboveNs;
    private long cooldownUntilNs;
    private double peakAcceleration;
    private double peakYaw;
    private double peakRotation;
    private double burstSpeed;
    private double latestYaw;
    private double latestRotation;

    public void reset() {
        inBurst = false;
        cooldownUntilNs = 0L;
        latestYaw = 0.0;
        latestRotation = 0.0;
    }

    /** Feed each gyroscope reading. */
    public void onRotation(double yawRate, double rotationMagnitude) {
        latestYaw = Math.abs(yawRate);
        latestRotation = rotationMagnitude;
        if (inBurst) {
            peakYaw = Math.max(peakYaw, latestYaw);
            peakRotation = Math.max(peakRotation, latestRotation);
        }
    }

    /**
     * Feed each acceleration reading. speedMps is NaN when unknown.
     * Returns null unless a burst has just finished.
     */
    public Result onAcceleration(long timeNs, double magnitude, double speedMps) {
        boolean above = magnitude >= IMPACT_THRESHOLD;

        if (!inBurst) {
            if (above && timeNs >= cooldownUntilNs) {
                inBurst = true;
                startNs = timeNs;
                lastAboveNs = timeNs;
                peakAcceleration = magnitude;
                peakYaw = latestYaw;
                peakRotation = latestRotation;
                burstSpeed = speedMps;
            }
            return null;
        }

        if (above) {
            lastAboveNs = timeNs;
            peakAcceleration = Math.max(peakAcceleration, magnitude);
            return null;
        }

        if (timeNs - lastAboveNs < QUIET_GAP_MS * NS_PER_MS) return null;

        inBurst = false;
        cooldownUntilNs = timeNs + COOLDOWN_MS * NS_PER_MS;
        long durationMs = (lastAboveNs - startNs) / NS_PER_MS;
        return new Result(classify(durationMs), peakAcceleration, peakYaw,
                durationMs, burstSpeed);
    }

    private Decision classify(long durationMs) {
        if (durationMs < MIN_DURATION_MS) return Decision.TOO_SHORT;
        if (durationMs > MAX_DURATION_MS) return Decision.TOO_LONG;
        if (Double.isNaN(burstSpeed)) return Decision.SPEED_UNKNOWN;
        if (burstSpeed < MIN_SPEED_MPS) return Decision.STATIONARY;
        if (peakRotation > MAX_ROTATION) return Decision.PHONE_MOVED;
        if (peakYaw > MAX_YAW_RATE) return Decision.TURNING;
        return Decision.ROAD_EVENT;
    }
}
