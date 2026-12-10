package com.example.drivereventapp;

import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.Query;

import java.util.List;

@Dao
public interface EventDao {

    @Insert
    long insert(EventRecord record);

    /** Events of one run, newest first. */
    @Query("SELECT * FROM road_events WHERE sessionStartMs = :sessionStartMs "
            + "ORDER BY timestampMs DESC")
    List<EventRecord> getSession(long sessionStartMs);

    /** Start times of all runs that have at least one event, newest first. */
    @Query("SELECT DISTINCT sessionStartMs FROM road_events ORDER BY sessionStartMs DESC")
    List<Long> getSessionStarts();
}
