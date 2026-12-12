package com.example.drivereventapp;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Before;
import org.junit.Test;

/**
 * Local unit tests for the detection rule. They run on the computer, with no phone or
 * emulator, by feeding the detector simulated sensor readings 20 ms apart (about 50 Hz).
 *
 * The tests use the threshold constants from RoadEventDetector, so changing a threshold
 * while tuning does not break them.
 */
public class RoadEventDetectorTest {

    private static final long SAMPLE_NS = 20_000_000L;       // 20 ms between readings
    private static final long START_NS = 1_000_000_000L;
    private static final double STRONG = RoadEventDetector.IMPACT_THRESHOLD + 2.0;
    private static final double CALM = 0.2;
    private static final double DRIVING_SPEED = RoadEventDetector.MIN_SPEED_MPS + 5.0;

    private RoadEventDetector detector;

    @Before
    public void setUp() {
        detector = new RoadEventDetector();
        detector.reset();
        detector.onRotation(0.05, 0.5);   // steady driving: little turning, little rotation
    }

    /**
     * Feeds some strong readings followed by calm ones, until the burst is finished.
     * Returns the result, or null if the detector never reported one.
     */
    private RoadEventDetector.Result burst(long startNs, int strongSamples,
                                           double magnitude, double speed) {
        long t = startNs;
        RoadEventDetector.Result result = null;
        for (int i = 0; i < strongSamples; i++, t += SAMPLE_NS) {
            result = first(result, detector.onAcceleration(t, magnitude, speed));
        }
        for (int i = 0; i < 20; i++, t += SAMPLE_NS) {
            result = first(result, detector.onAcceleration(t, CALM, speed));
        }
        return result;
    }

    private static RoadEventDetector.Result first(RoadEventDetector.Result a,
                                                  RoadEventDetector.Result b) {
        return a != null ? a : b;
    }

    // ---- A real road event ----

    @Test
    public void shortStrongImpactWhileDriving_isRoadEvent() {
        RoadEventDetector.Result r = burst(START_NS, 4, STRONG, DRIVING_SPEED);
        assertNotNull(r);
        assertEquals(RoadEventDetector.Decision.ROAD_EVENT, r.decision);
        assertEquals(60, r.durationMs);   // 4 readings, 20 ms apart
        assertEquals(STRONG, r.peakAcceleration, 1e-9);
        assertEquals(DRIVING_SPEED, r.speedMps, 1e-9);
    }

    @Test
    public void readingExactlyAtThreshold_counts() {
        RoadEventDetector.Result r =
                burst(START_NS, 4, RoadEventDetector.IMPACT_THRESHOLD, DRIVING_SPEED);
        assertNotNull(r);
        assertEquals(RoadEventDetector.Decision.ROAD_EVENT, r.decision);
    }

    @Test
    public void peakIsTheLargestReadingInTheBurst() {
        long t = START_NS;
        double[] readings = {STRONG, STRONG + 3.0, STRONG + 1.0, STRONG};
        for (double m : readings) {
            detector.onAcceleration(t, m, DRIVING_SPEED);
            t += SAMPLE_NS;
        }
        RoadEventDetector.Result r = null;
        for (int i = 0; i < 20 && r == null; i++, t += SAMPLE_NS) {
            r = detector.onAcceleration(t, CALM, DRIVING_SPEED);
        }
        assertNotNull(r);
        assertEquals(STRONG + 3.0, r.peakAcceleration, 1e-9);
    }

    // ---- Threshold and duration ----

    @Test
    public void belowThreshold_neverStartsABurst() {
        RoadEventDetector.Result r = burst(START_NS, 10,
                RoadEventDetector.IMPACT_THRESHOLD - 0.1, DRIVING_SPEED);
        assertNull(r);
    }

    @Test
    public void singleReadingSpike_isTooShort() {
        RoadEventDetector.Result r = burst(START_NS, 1, STRONG, DRIVING_SPEED);
        assertNotNull(r);
        assertEquals(RoadEventDetector.Decision.TOO_SHORT, r.decision);
    }

    @Test
    public void sustainedForce_isTooLong() {
        // Like hard braking: strong for longer than the maximum duration
        int samples = (int) (RoadEventDetector.MAX_DURATION_MS / 20) + 3;
        RoadEventDetector.Result r = burst(START_NS, samples, STRONG, DRIVING_SPEED);
        assertNotNull(r);
        assertEquals(RoadEventDetector.Decision.TOO_LONG, r.decision);
        assertTrue(r.durationMs > RoadEventDetector.MAX_DURATION_MS);
    }

    @Test
    public void briefDipInsideAnImpact_staysOneBurst() {
        // strong, calm, strong: the 20 ms dip is shorter than the quiet gap
        long t = START_NS;
        detector.onAcceleration(t, STRONG, DRIVING_SPEED);
        detector.onAcceleration(t + SAMPLE_NS, CALM, DRIVING_SPEED);
        detector.onAcceleration(t + 2 * SAMPLE_NS, STRONG, DRIVING_SPEED);
        RoadEventDetector.Result r = null;
        for (int i = 3; i < 20 && r == null; i++) {
            r = detector.onAcceleration(t + i * SAMPLE_NS, CALM, DRIVING_SPEED);
        }
        assertNotNull(r);
        assertEquals(RoadEventDetector.Decision.ROAD_EVENT, r.decision);
        assertEquals(40, r.durationMs);
    }

    // ---- Speed ----

    @Test
    public void whileStationary_isRejected() {
        RoadEventDetector.Result r =
                burst(START_NS, 4, STRONG, RoadEventDetector.MIN_SPEED_MPS - 0.1);
        assertNotNull(r);
        assertEquals(RoadEventDetector.Decision.STATIONARY, r.decision);
    }

    @Test
    public void exactlyAtMinimumSpeed_isAccepted() {
        RoadEventDetector.Result r =
                burst(START_NS, 4, STRONG, RoadEventDetector.MIN_SPEED_MPS);
        assertNotNull(r);
        assertEquals(RoadEventDetector.Decision.ROAD_EVENT, r.decision);
    }

    @Test
    public void withoutGpsSpeed_isRejectedAsUnknown() {
        RoadEventDetector.Result r = burst(START_NS, 4, STRONG, Double.NaN);
        assertNotNull(r);
        assertEquals(RoadEventDetector.Decision.SPEED_UNKNOWN, r.decision);
    }

    // ---- Gyroscope ----

    @Test
    public void impactWhileTurning_isRejected() {
        detector.onRotation(RoadEventDetector.MAX_YAW_RATE + 0.2, 0.7);
        RoadEventDetector.Result r = burst(START_NS, 4, STRONG, DRIVING_SPEED);
        assertNotNull(r);
        assertEquals(RoadEventDetector.Decision.TURNING, r.decision);
    }

    @Test
    public void turnInTheOtherDirection_isAlsoRejected() {
        detector.onRotation(-(RoadEventDetector.MAX_YAW_RATE + 0.2), 0.7);
        RoadEventDetector.Result r = burst(START_NS, 4, STRONG, DRIVING_SPEED);
        assertNotNull(r);
        assertEquals(RoadEventDetector.Decision.TURNING, r.decision);
    }

    @Test
    public void turnThatStartsMidImpact_isRejected() {
        long t = START_NS;
        detector.onAcceleration(t, STRONG, DRIVING_SPEED);
        detector.onRotation(RoadEventDetector.MAX_YAW_RATE + 0.2, 0.7);   // during the burst
        detector.onAcceleration(t + SAMPLE_NS, STRONG, DRIVING_SPEED);
        RoadEventDetector.Result r = null;
        for (int i = 2; i < 20 && r == null; i++) {
            r = detector.onAcceleration(t + i * SAMPLE_NS, CALM, DRIVING_SPEED);
        }
        assertNotNull(r);
        assertEquals(RoadEventDetector.Decision.TURNING, r.decision);
    }

    @Test
    public void phoneBeingHandled_isRejected() {
        detector.onRotation(0.05, RoadEventDetector.MAX_ROTATION + 1.0);
        RoadEventDetector.Result r = burst(START_NS, 4, STRONG, DRIVING_SPEED);
        assertNotNull(r);
        assertEquals(RoadEventDetector.Decision.PHONE_MOVED, r.decision);
    }

    @Test
    public void handlingIsReportedBeforeTurning_whenBothApply() {
        detector.onRotation(RoadEventDetector.MAX_YAW_RATE + 0.2,
                RoadEventDetector.MAX_ROTATION + 1.0);
        RoadEventDetector.Result r = burst(START_NS, 4, STRONG, DRIVING_SPEED);
        assertNotNull(r);
        assertEquals(RoadEventDetector.Decision.PHONE_MOVED, r.decision);
    }

    // ---- Repeats and reset ----

    @Test
    public void secondImpactDuringCooldown_isIgnored() {
        assertNotNull(burst(START_NS, 4, STRONG, DRIVING_SPEED));
        // About 0.5 s later: still inside the 1 s cooldown after the first result
        assertNull(burst(START_NS + 500_000_000L, 4, STRONG, DRIVING_SPEED));
    }

    @Test
    public void impactAfterCooldown_isDetectedAgain() {
        assertNotNull(burst(START_NS, 4, STRONG, DRIVING_SPEED));
        RoadEventDetector.Result r =
                burst(START_NS + 5_000_000_000L, 4, STRONG, DRIVING_SPEED);
        assertNotNull(r);
        assertEquals(RoadEventDetector.Decision.ROAD_EVENT, r.decision);
    }

    @Test
    public void reset_clearsTheCooldown() {
        assertNotNull(burst(START_NS, 4, STRONG, DRIVING_SPEED));
        detector.reset();
        detector.onRotation(0.05, 0.5);
        RoadEventDetector.Result r =
                burst(START_NS + 500_000_000L, 4, STRONG, DRIVING_SPEED);
        assertNotNull(r);
        assertEquals(RoadEventDetector.Decision.ROAD_EVENT, r.decision);
    }

    @Test
    public void ordinaryBumpiness_producesNothing() {
        long t = START_NS;
        for (int i = 0; i < 500; i++, t += SAMPLE_NS) {
            double magnitude = 0.5 + (i % 7) * 0.3;   // stays well under the threshold
            assertNull(detector.onAcceleration(t, magnitude, DRIVING_SPEED));
        }
    }
}
