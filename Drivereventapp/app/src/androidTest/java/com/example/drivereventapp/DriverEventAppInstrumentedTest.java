package com.example.drivereventapp;

import static androidx.test.espresso.Espresso.onData;
import static androidx.test.espresso.Espresso.onView;
import static androidx.test.espresso.action.ViewActions.click;
import static androidx.test.espresso.action.ViewActions.longClick;
import static androidx.test.espresso.assertion.ViewAssertions.matches;
import static androidx.test.espresso.matcher.ViewMatchers.isDisplayed;
import static androidx.test.espresso.matcher.ViewMatchers.isEnabled;
import static androidx.test.espresso.matcher.ViewMatchers.withId;
import static androidx.test.espresso.matcher.ViewMatchers.withText;
import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.anything;
import static org.hamcrest.Matchers.containsString;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.Intent;
import android.view.View;

import androidx.lifecycle.Lifecycle;
import androidx.test.core.app.ActivityScenario;
import androidx.test.espresso.NoMatchingViewException;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.hamcrest.Matcher;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Instrumented tests for the Road Condition Detector (DriverEventApp).
 *
 * Three independent tests, one per requirement:
 *  1. The main interface initializes correctly.
 *  2. A detected road-condition event is displayed correctly.
 *  3. Event information is recorded and retrieved correctly using the app's selected
 *     storage mechanism (Room database, accessed through EventStore).
 *
 * Run on an emulator or device. For reliable Espresso runs, turn off the animation
 * scales (Developer options: window, transition and animator scale = off).
 */
@RunWith(AndroidJUnit4.class)
public class DriverEventAppInstrumentedTest {

    private static final long UI_TIMEOUT_MS = 5000;
    private static final long DB_TIMEOUT_S = 5;

    private Context context;

    @Before
    public void setUp() {
        context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        // Make sure no detection run is left over from a previous launch of the app
        context.stopService(new Intent(context, DetectionService.class));
        // Start each test with an empty events table (not allowed on the main thread,
        // and the instrumentation test thread is not the main thread)
        AppDatabase.get(context).clearAllTables();
    }

    @After
    public void tearDown() throws Exception {
        // EventStore uses a single background thread, so once this load returns every
        // insert requested by the test has finished and the table can be cleared safely
        loadSessionStartsBlocking();
        AppDatabase.get(context).clearAllTables();
    }

    // ------------------------------------------------------------------------------
    // 1. Correct initialization of the application's main interface
    // ------------------------------------------------------------------------------

    @Test
    public void mainInterface_initializesCorrectly() throws Exception {
        try (ActivityScenario<MainActivity> scenario = ActivityScenario.launch(MainActivity.class)) {

            // The activity reached the resumed (visible, interactive) state
            assertEquals(Lifecycle.State.RESUMED, scenario.getState());

            // Every information view of the main screen is present and visible
            int[] views = {
                    R.id.tvLatitude, R.id.tvLongitude, R.id.tvSpeed, R.id.tvAcceleration,
                    R.id.tvStatusBadge, R.id.tvEventDetectionStatus, R.id.tvEventDetails,
                    R.id.btnStartStop, R.id.btnEventLog
            };
            for (int id : views) {
                onView(withId(id)).check(matches(isDisplayed()));
            }

            // Nothing has been measured yet, so the views show their initial content
            onView(withId(R.id.tvLatitude)).check(matches(withText(R.string.placeholder_latitude)));
            onView(withId(R.id.tvLongitude)).check(matches(withText(R.string.placeholder_longitude)));
            onView(withId(R.id.tvSpeed)).check(matches(withText(R.string.placeholder_speed)));
            onView(withId(R.id.tvAcceleration)).check(matches(withText(R.string.placeholder_acceleration)));
            onView(withId(R.id.tvEventDetectionStatus)).check(matches(withText(R.string.placeholder_event_title)));

            // Detection is not running: the buttons offer to start it and to open the log
            onView(withId(R.id.btnStartStop)).check(matches(allOf(
                    isEnabled(), withText(R.string.btn_start_detection))));
            onView(withId(R.id.btnEventLog)).check(matches(allOf(
                    isEnabled(), withText(R.string.btn_open_event_log))));

            // Once the activity has connected to DetectionService it syncs the screen with
            // the service, which is idle, so the badge must read SYSTEM IDLE
            waitForView(R.id.tvStatusBadge, withText("SYSTEM IDLE"));
        }
    }

    // ------------------------------------------------------------------------------
    // 2. Correct display of detected road-condition events
    // ------------------------------------------------------------------------------

    @Test
    public void detectedRoadEvent_isDisplayedOnMainScreenAndInEventLog() throws Exception {
        try (ActivityScenario<MainActivity> scenario = ActivityScenario.launch(MainActivity.class)) {

            // Wait until the service is connected (the screen then shows SYSTEM IDLE)
            waitForView(R.id.tvStatusBadge, withText("SYSTEM IDLE"));

            // No event yet
            onView(withId(R.id.tvEventDetectionStatus))
                    .check(matches(withText(R.string.placeholder_event_title)));

            // A long press on the Event Log button makes the service run the app's own
            // test impact (8 m/s², 60 ms, 10 m/s) through the normal detection path
            onView(withId(R.id.btnEventLog)).perform(longClick());

            // The main screen shows the detected road event and its details
            waitForView(R.id.tvEventDetectionStatus, withText("Road event #1 detected"));
            onView(withId(R.id.tvEventDetails)).check(matches(allOf(
                    withText(containsString("Peak 8.0 m/s²")),
                    withText(containsString("60 ms")),
                    withText(containsString("22.4 mph")))));

            // A rejected detection (too short to be a road event) must not replace the
            // road event that is on screen
            RoadEventDetector detector = new RoadEventDetector();
            detector.onAcceleration(0L, 8.0, 10.0);
            RoadEventDetector.Result rejected = detector.onAcceleration(100_000_000L, 0.1, 10.0);
            assertNotNull(rejected);
            assertEquals(RoadEventDetector.Decision.TOO_SHORT, rejected.decision);
            scenario.onActivity(activity ->
                    activity.onDetection(rejected, 1, "Rejected burst details"));
            onView(withId(R.id.tvEventDetectionStatus))
                    .check(matches(withText("Road event #1 detected")));
            onView(withId(R.id.tvEventDetails))
                    .check(matches(withText(containsString("Peak 8.0 m/s²"))));

            // The event is also listed in the Event Log screen
            onView(withId(R.id.btnEventLog)).perform(click());
            waitForView(R.id.tvSummary, withText("1 road events, 0 rejected detections"));
            onData(anything()).inAdapterView(withId(R.id.listEvents)).atPosition(0)
                    .check(matches(allOf(
                            withText(containsString("ROAD_EVENT")),
                            withText(containsString("Peak 8.0 m/s²")),
                            withText(containsString("60 ms")),
                            withText(containsString("22.4 mph")),
                            withText(containsString("No GPS fix")))));
        }
    }

    // ------------------------------------------------------------------------------
    // 3. Correct recording and retrieval of event information (Room via EventStore)
    // ------------------------------------------------------------------------------

    @Test
    public void eventInformation_isRecordedAndRetrievedFromDatabase() throws Exception {
        final long session1 = 1_700_000_000_000L;
        final long session2 = session1 + 3_600_000L;   // one hour later

        EventRecord roadEvent = new EventRecord(session1, session1 + 1_000L,
                40.735700, -74.072400, 6.5, 80, 0.12, 12.5,
                RoadEventDetector.Decision.ROAD_EVENT.name());
        // A rejected detection with no GPS fix and unknown speed (stored as null)
        EventRecord rejectedEvent = new EventRecord(session1, session1 + 5_000L,
                null, null, 4.8, 30, 0.10, null,
                RoadEventDetector.Decision.SPEED_UNKNOWN.name());
        EventRecord laterSessionEvent = new EventRecord(session2, session2 + 2_000L,
                40.740000, -74.080000, 7.2, 120, 0.20, 15.0,
                RoadEventDetector.Decision.ROAD_EVENT.name());

        // Record
        EventStore.add(context, roadEvent);
        EventStore.add(context, rejectedEvent);
        EventStore.add(context, laterSessionEvent);

        // Retrieve one run: both of its events, newest first, and none from the other run
        List<EventRecord> loaded = loadSessionBlocking(session1);
        assertEquals(2, loaded.size());
        EventRecord newest = loaded.get(0);
        EventRecord oldest = loaded.get(1);
        assertEquals(session1 + 5_000L, newest.timestampMs);
        assertEquals(session1 + 1_000L, oldest.timestampMs);

        // The complete road event came back unchanged
        assertEquals(session1, oldest.sessionStartMs);
        assertNotNull(oldest.latitude);
        assertNotNull(oldest.longitude);
        assertNotNull(oldest.speedMps);
        assertEquals(40.735700, oldest.latitude, 1e-9);
        assertEquals(-74.072400, oldest.longitude, 1e-9);
        assertEquals(6.5, oldest.peakAcceleration, 1e-9);
        assertEquals(80, oldest.durationMs);
        assertEquals(0.12, oldest.peakYawRate, 1e-9);
        assertEquals(12.5, oldest.speedMps, 1e-9);
        assertEquals("ROAD_EVENT", oldest.classification);
        assertTrue(oldest.isRoadEvent());

        // The rejected detection kept its null location and speed and is not a road event
        assertNull(newest.latitude);
        assertNull(newest.longitude);
        assertNull(newest.speedMps);
        assertEquals("SPEED_UNKNOWN", newest.classification);
        assertFalse(newest.isRoadEvent());
        assertTrue(newest.toDisplayText().contains("No GPS fix"));
        assertTrue(newest.toDisplayText().contains("speed unknown"));

        // The database assigned each record its own id
        assertTrue(oldest.id > 0);
        assertTrue(newest.id > 0);
        assertNotEquals(oldest.id, newest.id);

        // Retrieve the list of runs: both, newest first
        assertEquals(Arrays.asList(session2, session1), loadSessionStartsBlocking());

        // The second run has exactly its own event, and an unknown run has none
        List<EventRecord> second = loadSessionBlocking(session2);
        assertEquals(1, second.size());
        assertEquals(7.2, second.get(0).peakAcceleration, 1e-9);
        assertTrue(loadSessionBlocking(session1 - 1).isEmpty());
    }

    // ------------------------------------------------------------------------------
    // Helpers
    // ------------------------------------------------------------------------------

    /** Retries an Espresso check until it passes, because the service and database
     *  report back asynchronously and Espresso does not wait for them. */
    private static void waitForView(int viewId, Matcher<View> matcher) throws InterruptedException {
        long deadline = System.currentTimeMillis() + UI_TIMEOUT_MS;
        while (true) {
            try {
                onView(withId(viewId)).check(matches(matcher));
                return;
            } catch (AssertionError | NoMatchingViewException e) {
                if (System.currentTimeMillis() > deadline) throw e;
                Thread.sleep(100);
            }
        }
    }

    private List<EventRecord> loadSessionBlocking(long sessionStartMs) throws InterruptedException {
        CountDownLatch latch = new CountDownLatch(1);
        AtomicReference<List<EventRecord>> result = new AtomicReference<>();
        EventStore.loadSession(context, sessionStartMs, events -> {
            result.set(events);
            latch.countDown();
        });
        assertTrue("Timed out loading a session", latch.await(DB_TIMEOUT_S, TimeUnit.SECONDS));
        return result.get();
    }

    private List<Long> loadSessionStartsBlocking() throws InterruptedException {
        CountDownLatch latch = new CountDownLatch(1);
        AtomicReference<List<Long>> result = new AtomicReference<>();
        EventStore.loadSessions(context, starts -> {
            result.set(starts);
            latch.countDown();
        });
        assertTrue("Timed out loading sessions", latch.await(DB_TIMEOUT_S, TimeUnit.SECONDS));
        return result.get();
    }
}
