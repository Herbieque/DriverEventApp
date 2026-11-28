package com.example.vehiclesafetyrecalltracker.util;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * PreferenceManager handles SharedPreferences operations for storing and retrieving
 * the user's most recent vehicle search inputs (Make, Model, Model Year).
 *
 * Requirement 3:
 * Saves vehicle preferences, restores them upon app relaunch, and provides a clear mechanism.
 */
public class PreferenceManager {

    private static final String PREF_NAME = "VehicleRecallPrefs";
    private static final String KEY_MAKE = "make";
    private static final String KEY_MODEL = "model";
    private static final String KEY_YEAR = "model_year";

    /** Saves vehicle make, model, and year to SharedPreferences. */
    public static void saveVehiclePreferences(Context context, String make, String model, String year) {
        SharedPreferences prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
        prefs.edit()
                .putString(KEY_MAKE, make)
                .putString(KEY_MODEL, model)
                .putString(KEY_YEAR, year)
                .apply();
    }

    /** Retrieves the saved vehicle make from SharedPreferences. */
    public static String getSavedMake(Context context) {
        SharedPreferences prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
        return prefs.getString(KEY_MAKE, "");
    }

    /** Retrieves the saved vehicle model from SharedPreferences. */
    public static String getSavedModel(Context context) {
        SharedPreferences prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
        return prefs.getString(KEY_MODEL, "");
    }

    /** Retrieves the saved vehicle model year from SharedPreferences. */
    public static String getSavedYear(Context context) {
        SharedPreferences prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
        return prefs.getString(KEY_YEAR, "");
    }

    /** Clears all stored vehicle preferences from SharedPreferences. */
    public static void clearVehiclePreferences(Context context) {
        SharedPreferences prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
        prefs.edit().clear().apply();
    }
}
