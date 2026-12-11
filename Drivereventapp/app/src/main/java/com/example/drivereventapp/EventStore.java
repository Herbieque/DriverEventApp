package com.example.drivereventapp;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Saves and loads events using the Room database. Room does not allow database access on
 * the main thread, so everything runs on one background thread. Because it is a single
 * thread, a load always sees the inserts that were requested before it.
 */
public final class EventStore {

    public interface Callback<T> {
        void onResult(T result);
    }

    private static final ExecutorService executor = Executors.newSingleThreadExecutor();
    private static final Handler mainHandler = new Handler(Looper.getMainLooper());

    // Start time of the current run, or 0 if no run has begun since the app started
    private static volatile long currentSessionStartMs = 0L;

    private EventStore() {
    }

    /** Begins a new run. */
    public static void startSession() {
        currentSessionStartMs = System.currentTimeMillis();
    }

    /** The current run's start time, or 0 if there is none. */
    public static long peekSessionStartMs() {
        return currentSessionStartMs;
    }

    /** The current run's start time, beginning a run first if there is none. */
    public static long ensureSessionStartMs() {
        if (currentSessionStartMs == 0L) startSession();
        return currentSessionStartMs;
    }

    public static void add(Context context, EventRecord record) {
        AppDatabase db = AppDatabase.get(context);
        executor.execute(() -> db.eventDao().insert(record));
    }

    /** Delivers the start times of all runs that have events, newest first. */
    public static void loadSessions(Context context, Callback<List<Long>> callback) {
        AppDatabase db = AppDatabase.get(context);
        executor.execute(() -> {
            List<Long> result = db.eventDao().getSessionStarts();
            mainHandler.post(() -> callback.onResult(result));
        });
    }

    /** Delivers the events of one run, newest first. */
    public static void loadSession(Context context, long sessionStartMs,
                                   Callback<List<EventRecord>> callback) {
        AppDatabase db = AppDatabase.get(context);
        executor.execute(() -> {
            List<EventRecord> result = db.eventDao().getSession(sessionStartMs);
            mainHandler.post(() -> callback.onResult(result));
        });
    }
}
