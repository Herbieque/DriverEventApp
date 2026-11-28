package com.example.vehiclesafetyrecalltracker;

import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;

import androidx.activity.ComponentActivity;
import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.example.vehiclesafetyrecalltracker.adapter.RecallAdapter;
import com.example.vehiclesafetyrecalltracker.db.AppDatabase;
import com.example.vehiclesafetyrecalltracker.db.RecallDao;
import com.example.vehiclesafetyrecalltracker.db.RecallEntity;
import com.example.vehiclesafetyrecalltracker.model.RecallItem;
import com.example.vehiclesafetyrecalltracker.util.NetworkUtils;
import com.example.vehiclesafetyrecalltracker.util.PreferenceManager;
import com.google.android.material.button.MaterialButtonToggleGroup;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * MainActivity serves as the primary user interface for the Vehicle Safety Recall Tracker application.
 *
 * Requirements Handled:
 * 1. REST API Integration: Queries official NHTSA REST API (api.nhtsa.gov) for vehicle recalls off the UI thread.
 * 2. Display Recall Information: Renders recalls in a RecyclerView with details in a modal dialog.
 * 3. SharedPreferences: Automatically saves & restores recent vehicle search preferences, with a Clear option.
 * 4. Room / SQLite Persistence: Allows saving, viewing, and deleting recalls locally for offline access.
 * 5. Background Execution: Uses ExecutorService for network/DB tasks and Handler to post UI updates.
 */
public class MainActivity extends AppCompatActivity implements RecallAdapter.OnRecallClickListener {

    // UI Input & View References
    private EditText etMake;
    private EditText etModel;
    private EditText etYear;
    private MaterialButtonToggleGroup toggleGroupMode;
    private ProgressBar progressBar;
    private TextView tvStatusMessage;

    // RecyclerView Adapter
    private RecallAdapter recallAdapter;

    // Background Executor & Main Thread Handler for Off-Thread Execution
    private final ExecutorService executorService = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    // Room Database DAO Instance
    private RecallDao recallDao;

    // View Modes: 0 = Search Results (NHTSA API), 1 = Saved Recalls (Room SQLite DB)
    private int currentMode = 0;
    private List<RecallItem> searchResultsList = new ArrayList<>();
    private List<RecallItem> savedRecallsList = new ArrayList<>();

    private lateinit var sensorManager: SensorManager

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        
        // Enable edge-to-edge UI layout support
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_main);

        // Adjust layout padding based on system bars (status bar, navigation bar)
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main), (v, insets) -> {
            Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom);
            return insets;
        });

        // Initialize Room Local Database Singleton instance and DAO
        AppDatabase appDatabase = AppDatabase.getInstance(this);
        recallDao = appDatabase.recallDao();

        // Bind layout views to member variables
        etMake = findViewById(R.id.etMake);
        etModel = findViewById(R.id.etModel);
        etYear = findViewById(R.id.etYear);
        Button btnSearch = findViewById(R.id.btnSearch);
        Button btnClearPrefs = findViewById(R.id.btnClearPrefs);
        toggleGroupMode = findViewById(R.id.toggleGroupMode);
        progressBar = findViewById(R.id.progressBar);
        tvStatusMessage = findViewById(R.id.tvStatusMessage);
        RecyclerView rvRecalls = findViewById(R.id.rvRecalls);

        // Configure RecyclerView layout manager and set adapter
        recallAdapter = new RecallAdapter(this);
        rvRecalls.setLayoutManager(new LinearLayoutManager(this));
        rvRecalls.setAdapter(recallAdapter);

        // Requirement 3: Restore vehicle search input preferences from SharedPreferences
        restoreVehiclePreferences();

        // Setup click listeners for Search and Clear Preferences buttons
        btnSearch.setOnClickListener(v -> performSearch());
        btnClearPrefs.setOnClickListener(v -> clearVehiclePreferences());

        // Setup mode switch listener (Toggle between Search Results & Offline Saved Recalls)
        toggleGroupMode.addOnButtonCheckedListener((group, checkedId, isChecked) -> {
            if (isChecked) {
                if (checkedId == R.id.btnTabSearch) {
                    currentMode = 0;
                    displaySearchResults();
                } else if (checkedId == R.id.btnTabSaved) {
                    currentMode = 1;
                    loadSavedRecallsFromDb();
                }
            }
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        // If returning to the app while on the "Saved Recalls" tab, refresh the list from Room DB
        if (currentMode == 1) {
            loadSavedRecallsFromDb();
        }
    }

    /**
     * Requirement 3: Restores saved vehicle Make, Model, and Model Year from SharedPreferences
     * into the input fields when the application reopens.
     */
    private void restoreVehiclePreferences() {
        String savedMake = PreferenceManager.getSavedMake(this);
        String savedModel = PreferenceManager.getSavedModel(this);
        String savedYear = PreferenceManager.getSavedYear(this);

        if (!TextUtils.isEmpty(savedMake)) etMake.setText(savedMake);
        if (!TextUtils.isEmpty(savedModel)) etModel.setText(savedModel);
        if (!TextUtils.isEmpty(savedYear)) etYear.setText(savedYear);
    }

    /**
     * Requirement 3: Clears saved vehicle preferences in SharedPreferences, resets input fields,
     * and clears the active search list.
     */
    private void clearVehiclePreferences() {
        PreferenceManager.clearVehiclePreferences(this);
        etMake.setText("");
        etModel.setText("");
        etYear.setText("");
        searchResultsList.clear();
        recallAdapter.setItems(new ArrayList<>());
        tvStatusMessage.setVisibility(View.VISIBLE);
        tvStatusMessage.setText(R.string.status_default);
        Toast.makeText(this, "Preferences cleared", Toast.LENGTH_SHORT).show();
    }

    /**
     * Requirement 1 & 5: Constructs the NHTSA REST API request dynamically, saves vehicle preferences,
     * executes HTTP GET request off the main thread using ExecutorService, parses JSON results,
     * and posts UI updates to the main thread via Handler.
     */
    private void performSearch() {
        String make = etMake.getText() != null ? etMake.getText().toString().trim() : "";
        String model = etModel.getText() != null ? etModel.getText().toString().trim() : "";
        String year = etYear.getText() != null ? etYear.getText().toString().trim() : "";

        // Validate user input
        if (TextUtils.isEmpty(make) || TextUtils.isEmpty(model) || TextUtils.isEmpty(year)) {
            Toast.makeText(this, "Please enter make, model, and year.", Toast.LENGTH_SHORT).show();
            return;
        }

        // Requirement 3: Save latest search parameters to SharedPreferences
        PreferenceManager.saveVehiclePreferences(this, make, model, year);

        // Automatically switch view tab to "Search Results"
        toggleGroupMode.check(R.id.btnTabSearch);
        currentMode = 0;

        // Show loading progress bar and status message
        progressBar.setVisibility(View.VISIBLE);
        tvStatusMessage.setVisibility(View.VISIBLE);
        tvStatusMessage.setText("Searching NHTSA recall database...");
        searchResultsList.clear();
        recallAdapter.setItems(new ArrayList<>());

        // Requirement 5: Execute network call off the main UI thread
        executorService.execute(() -> {
            // Check internet connectivity prior to making HTTP request
            if (!NetworkUtils.isNetworkAvailable(MainActivity.this)) {
                mainHandler.post(() -> {
                    progressBar.setVisibility(View.GONE);
                    tvStatusMessage.setVisibility(View.VISIBLE);
                    tvStatusMessage.setText("Network Error: No internet connection available.\nSaved recalls remain accessible under 'Saved Recalls'.");
                });
                return;
            }

            HttpURLConnection connection = null;
            BufferedReader reader = null;
            List<RecallItem> fetchedItems = new ArrayList<>();
            String errorMessage = null;

            try {
                // Dynamically encode request parameters for standard URL safety
                String encodedMake = URLEncoder.encode(make, StandardCharsets.UTF_8.name());
                String encodedModel = URLEncoder.encode(model, StandardCharsets.UTF_8.name());
                String encodedYear = URLEncoder.encode(year, StandardCharsets.UTF_8.name());

                // Construct official NHTSA Recalls REST endpoint URL
                String urlString = "https://api.nhtsa.gov/recalls/recallsByVehicle?make="
                        + encodedMake + "&model=" + encodedModel + "&modelYear=" + encodedYear;

                URL url = new URL(urlString);
                connection = (HttpURLConnection) url.openConnection();
                connection.setRequestMethod("GET");
                connection.setConnectTimeout(10000);
                connection.setReadTimeout(10000);
                connection.connect();

                int responseCode = connection.getResponseCode();
                if (responseCode == HttpURLConnection.HTTP_OK) {
                    InputStream inputStream = connection.getInputStream();
                    reader = new BufferedReader(new InputStreamReader(inputStream, StandardCharsets.UTF_8));
                    StringBuilder builder = new StringBuilder();
                    String line;
                    while ((line = reader.readLine()) != null) {
                        builder.append(line);
                    }

                    // Requirement 1: Parse JSON response using JSONObject and JSONArray
                    JSONObject jsonResponse = new JSONObject(builder.toString());
                    JSONArray resultsArray = jsonResponse.optJSONArray("results");

                    if (resultsArray != null) {
                        for (int i = 0; i < resultsArray.length(); i++) {
                            JSONObject itemObj = resultsArray.getJSONObject(i);
                            String campaignNum = itemObj.optString("NHTSACampaignNumber", "N/A");
                            String comp = itemObj.optString("Component", "N/A");
                            String sum = itemObj.optString("Summary", "No summary available.");
                            String cons = itemObj.optString("Consequence", "No consequence details available.");
                            String rem = itemObj.optString("Remedy", "No remedy details available.");
                            String resMake = itemObj.optString("Make", make);
                            String resModel = itemObj.optString("Model", model);
                            String resYear = itemObj.optString("ModelYear", year);

                            // Query Room DB to determine if this recall is already saved locally
                            boolean isSavedLocally = recallDao.isRecallSaved(campaignNum, resMake, resModel, resYear);

                            RecallItem recallItem = new RecallItem(
                                    resMake, resModel, resYear, campaignNum, comp, sum, cons, rem, isSavedLocally
                            );
                            fetchedItems.add(recallItem);
                        }
                    }
                } else {
                    errorMessage = "Server returned error code: " + responseCode;
                }

            } catch (Exception e) {
                errorMessage = "Error connecting to NHTSA API: " + e.getLocalizedMessage();
            } finally {
                // Ensure connection and streams are closed cleanly
                if (connection != null) connection.disconnect();
                if (reader != null) {
                    try { reader.close(); } catch (Exception ignored) {}
                }
            }

            final String finalError = errorMessage;
            final List<RecallItem> finalResults = fetchedItems;

            // Requirement 5: Post UI updates back to the main thread
            mainHandler.post(() -> {
                progressBar.setVisibility(View.GONE);
                if (finalError != null) {
                    tvStatusMessage.setVisibility(View.VISIBLE);
                    tvStatusMessage.setText("Network Request Failed:\n" + finalError);
                } else if (finalResults.isEmpty()) {
                    // Requirement 2: Clearly distinguish an empty result set from network errors
                    tvStatusMessage.setVisibility(View.VISIBLE);
                    tvStatusMessage.setText("No safety recalls found for " + year + " " + make + " " + model + ".");
                } else {
                    tvStatusMessage.setVisibility(View.GONE);
                    searchResultsList = finalResults;
                    displaySearchResults();
                }
            });
        });
    }

    /**
     * Displays fetched API search results in the RecyclerView.
     */
    private void displaySearchResults() {
        recallAdapter.setItems(searchResultsList);
        if (searchResultsList.isEmpty()) {
            tvStatusMessage.setVisibility(View.VISIBLE);
            tvStatusMessage.setText("No search results available. Tap 'Search Recalls' to search.");
        } else {
            tvStatusMessage.setVisibility(View.GONE);
        }
    }

    /**
     * Requirement 4 & 5: Loads all saved recalls from the local Room SQLite Database on a background thread.
     * Keeps saved recalls accessible even without an active internet connection.
     */
    private void loadSavedRecallsFromDb() {
        progressBar.setVisibility(View.VISIBLE);
        tvStatusMessage.setVisibility(View.GONE);

        executorService.execute(() -> {
            List<RecallEntity> entities = recallDao.getAllRecalls();
            List<RecallItem> items = new ArrayList<>();
            for (RecallEntity entity : entities) {
                items.add(RecallItem.fromEntity(entity));
            }

            // Update UI with retrieved database items on the main thread
            mainHandler.post(() -> {
                progressBar.setVisibility(View.GONE);
                savedRecallsList = items;
                recallAdapter.setItems(savedRecallsList);
                if (savedRecallsList.isEmpty()) {
                    tvStatusMessage.setVisibility(View.VISIBLE);
                    tvStatusMessage.setText("No saved recalls found in database.\nSearch and save recalls to view them offline.");
                } else {
                    tvStatusMessage.setVisibility(View.GONE);
                }
            });
        });
    }

    /**
     * Callback triggered when a user taps an item in the RecyclerView.
     */
    @Override
    public void onRecallClick(RecallItem item) {
        showRecallDetailDialog(item);
    }

    /**
     * Requirement 2 & 4: Shows a modal AlertDialog detailing full summary, safety consequence,
     * manufacturer remedy, and provides Save and Delete buttons for Room persistence.
     */
    private void showRecallDetailDialog(RecallItem item) {
        AlertDialog.Builder builder = new AlertDialog.Builder(this);
        View dialogView = LayoutInflater.from(this).inflate(R.layout.dialog_recall_detail, null);

        // Bind dialog views
        TextView tvDetailTitle = dialogView.findViewById(R.id.tvDetailTitle);
        TextView tvDetailVehicle = dialogView.findViewById(R.id.tvDetailVehicle);
        TextView tvDetailComponent = dialogView.findViewById(R.id.tvDetailComponent);
        TextView tvDetailSummary = dialogView.findViewById(R.id.tvDetailSummary);
        TextView tvDetailConsequence = dialogView.findViewById(R.id.tvDetailConsequence);
        TextView tvDetailRemedy = dialogView.findViewById(R.id.tvDetailRemedy);
        Button btnSaveRecall = dialogView.findViewById(R.id.btnSaveRecall);
        Button btnDeleteRecall = dialogView.findViewById(R.id.btnDeleteRecall);
        Button btnCloseDetail = dialogView.findViewById(R.id.btnCloseDetail);

        // Populate detail fields
        tvDetailTitle.setText("Campaign #" + item.getCampaignNumber());
        tvDetailVehicle.setText("Vehicle: " + item.getModelYear() + " " + item.getMake() + " " + item.getModel());
        tvDetailComponent.setText(item.getComponent());
        tvDetailSummary.setText(item.getSummary());
        tvDetailConsequence.setText(item.getConsequence());
        tvDetailRemedy.setText(item.getRemedy());

        builder.setView(dialogView);
        AlertDialog dialog = builder.create();

        // Configure Save/Delete buttons based on whether item is already saved
        if (item.isSaved()) {
            btnSaveRecall.setText("Already Saved");
            btnSaveRecall.setEnabled(false);
            btnDeleteRecall.setVisibility(View.VISIBLE);
        } else {
            btnSaveRecall.setText("Save Recall");
            btnSaveRecall.setEnabled(true);
            btnDeleteRecall.setVisibility(View.GONE);
        }

        // Handle Save button click: Inserts recall into Room DB off main thread
        btnSaveRecall.setOnClickListener(v -> executorService.execute(() -> {
            // Requirement 4: Check & prevent duplicate saved entries
            boolean exists = recallDao.isRecallSaved(
                    item.getCampaignNumber(), item.getMake(), item.getModel(), item.getModelYear()
            );

            if (!exists) {
                RecallEntity entity = item.toEntity();
                long newId = recallDao.insertRecall(entity);
                item.setId((int) newId);
                item.setSaved(true);

                mainHandler.post(() -> {
                    Toast.makeText(MainActivity.this, "Recall saved to local database!", Toast.LENGTH_SHORT).show();
                    btnSaveRecall.setText("Already Saved");
                    btnSaveRecall.setEnabled(false);
                    btnDeleteRecall.setVisibility(View.VISIBLE);
                    recallAdapter.notifyDataSetChanged();
                    if (currentMode == 1) {
                        loadSavedRecallsFromDb();
                    }
                });
            } else {
                mainHandler.post(() -> Toast.makeText(MainActivity.this, "Recall is already saved in database.", Toast.LENGTH_SHORT).show());
            }
        }));

        // Handle Delete button click: Deletes recall from Room DB off main thread
        btnDeleteRecall.setOnClickListener(v -> executorService.execute(() -> {
            recallDao.deleteRecallByDetails(
                    item.getCampaignNumber(), item.getMake(), item.getModel(), item.getModelYear()
            );
            item.setSaved(false);

            mainHandler.post(() -> {
                Toast.makeText(MainActivity.this, "Recall deleted from database.", Toast.LENGTH_SHORT).show();
                dialog.dismiss();
                if (currentMode == 1) {
                    loadSavedRecallsFromDb();
                } else {
                    recallAdapter.notifyDataSetChanged();
                }
            });
        }));

        btnCloseDetail.setOnClickListener(v -> dialog.dismiss());

        dialog.show();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        // Shutdown ExecutorService thread pool when activity is destroyed
        executorService.shutdown();
    }
}
