package com.example.vehiclesafetyrecalltracker.db;

import android.content.Context;

import androidx.room.Database;
import androidx.room.Room;
import androidx.room.RoomDatabase;

/**
 * AppDatabase is the central Room Database class managing local persistence.
 *
 * Requirement 4:
 * Holds the SQLite database instance and exposes the RecallDao interface.
 * Implemented using a thread-safe Singleton pattern.
 */
@Database(entities = {RecallEntity.class}, version = 1, exportSchema = false)
public abstract class AppDatabase extends RoomDatabase {

    private static volatile AppDatabase INSTANCE;

    /** Abstract getter method for RecallDao. */
    public abstract RecallDao recallDao();

    /**
     * Retrieves or initializes the thread-safe Singleton instance of AppDatabase.
     *
     * @param context Application context
     * @return AppDatabase instance
     */
    public static AppDatabase getInstance(Context context) {
        if (INSTANCE == null) {
            synchronized (AppDatabase.class) {
                if (INSTANCE == null) {
                    INSTANCE = Room.databaseBuilder(
                            context.getApplicationContext(),
                            AppDatabase.class,
                            "vehicle_recall_db"
                    ).fallbackToDestructiveMigration()
                     .build();
                }
            }
        }
        return INSTANCE;
    }
}
