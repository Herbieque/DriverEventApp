package com.example.vehiclesafetyrecalltracker.db;

import androidx.room.Dao;
import androidx.room.Delete;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;

import java.util.List;

/**
 * Data Access Object (DAO) interface for Room database operations on RecallEntity.
 *
 * Requirement 4:
 * Provides methods to insert, query, check existence, and delete saved recalls locally.
 */
@Dao
public interface RecallDao {

    /** Inserts or replaces a recall in the SQLite database. */
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    long insertRecall(RecallEntity recall);

    /** Retrieves all saved recalls ordered by newest first. */
    @Query("SELECT * FROM recalls ORDER BY id DESC")
    List<RecallEntity> getAllRecalls();

    /** Retrieves a specific saved recall by campaign number and vehicle parameters. */
    @Query("SELECT * FROM recalls WHERE campaignNumber = :campaignNumber AND LOWER(make) = LOWER(:make) AND LOWER(model) = LOWER(:model) AND modelYear = :modelYear LIMIT 1")
    RecallEntity getRecall(String campaignNumber, String make, String model, String modelYear);

    /** Checks whether a recall is already saved in the database to prevent duplicate entries. */
    @Query("SELECT EXISTS(SELECT 1 FROM recalls WHERE campaignNumber = :campaignNumber AND LOWER(make) = LOWER(:make) AND LOWER(model) = LOWER(:model) AND modelYear = :modelYear)")
    boolean isRecallSaved(String campaignNumber, String make, String model, String modelYear);

    /** Deletes a specified recall entity from the database. */
    @Delete
    void deleteRecall(RecallEntity recall);

    /** Deletes a recall matching specific campaign number and vehicle details. */
    @Query("DELETE FROM recalls WHERE campaignNumber = :campaignNumber AND LOWER(make) = LOWER(:make) AND LOWER(model) = LOWER(:model) AND modelYear = :modelYear")
    void deleteRecallByDetails(String campaignNumber, String make, String model, String modelYear);

    /** Deletes a recall entity by its primary key ID. */
    @Query("DELETE FROM recalls WHERE id = :id")
    void deleteById(int id);
}
