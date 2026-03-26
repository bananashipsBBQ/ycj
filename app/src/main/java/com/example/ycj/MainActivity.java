package com.example.ycj;

import androidx.appcompat.app.AppCompatActivity;

import android.graphics.PointF;
import android.os.Bundle;
import android.widget.Button;
import android.widget.EditText;
import android.widget.TextView;

import com.example.ycj.databinding.ActivityMainBinding;

import java.util.List;

public class MainActivity extends AppCompatActivity {

    // Removed native library loading to fix build issues on Windows with special characters in username path.
    // static {
    //     System.loadLibrary("ycj");
    // }

    private PointF userLocation = null;
    private int userFloor = 1;
    private BookDbHelper bookDbHelper; // Database Helper

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        NavigationManager.initialize(getApplicationContext());
        bookDbHelper = new BookDbHelper(this); // Initialize DB

        // Debug: Print grid statistics
        NavigationManager.getInstance().debugPrintGridStats();
        // Debug: Save grid image
        NavigationManager.getInstance().saveGridAsImage(this);

        ActivityMainBinding binding = ActivityMainBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        MapView mapView = findViewById(R.id.map_view);
        EditText searchInput = findViewById(R.id.search_input);
        Button searchButton = findViewById(R.id.search_button);
        Button scanButton = findViewById(R.id.btn_scan_location); // New button
        TextView sampleText = findViewById(R.id.sample_text);
        android.widget.RadioGroup floorSelector = findViewById(R.id.floor_selector);

        // Handle floor selection
        floorSelector.setOnCheckedChangeListener((group, checkedId) -> {
            if (checkedId == R.id.rb_floor1) {
                userFloor = 1;
                mapView.setFloor(1);
            } else if (checkedId == R.id.rb_floor2) {
                userFloor = 2;
                mapView.setFloor(2);
            }
        });

        // Allow user to click on map to set location manually (Simulation)
        mapView.setOnMapClickListener((x, y) -> {
            userLocation = new PointF(x, y);
            sampleText.setText(String.format(getString(R.string.manual_location_update), x, y, userFloor));
            // Clear previous path
            mapView.setPath(null);
        });

        // Handle Scan Location (Simulation)
        scanButton.setOnClickListener(v -> {
            // Simulation: User scans a code at a specific location to "Check-in"
            // User requested Start Point: (9300, 4300) mm
            // Map: 41100 x 11950 mm
            float mmX = 9300f;
            float mmY = 4300f;

            userFloor = 2; // Assuming this test point is on Floor 2 where obstacles are
            userLocation = NavigationManager.getInstance().getImageNormalizedPointForFloorCoords(mmX, mmY, userFloor);

            floorSelector.check(R.id.rb_floor2);
            mapView.setFloor(userFloor);
            mapView.setUserLocation(userLocation.x, userLocation.y);

            sampleText.setText(String.format(java.util.Locale.getDefault(), "已定位至测试起点: (%.0f, %.0f) mm", mmX, mmY));

            // Clear path when location updates
            mapView.setPath(null);

            // Force save grid image again just in case
            if (NavigationManager.getInstance() != null) {
                NavigationManager.getInstance().saveGridAsImage(this);
            }
        });

        // Hook up search button to compute and display a path
        searchButton.setOnClickListener(v -> {
            String query = searchInput.getText().toString().trim();
            if (query.isEmpty()) {
                sampleText.setText(R.string.please_input_book_name);
                return;
            }

            if (userLocation == null) {
                // If user hasn't scanned, just warn them or default to entrance
                userFloor = 1;
                userLocation = new PointF(0.5f, 0.95f);
                sampleText.setText(R.string.default_location);
            }

            // Search book in database
            List<Book> books = bookDbHelper.searchBooks(query);

            String targetShelfId;
            int targetFloor;
            PointF targetLocation;
            String foundBookTitle;

            if (!books.isEmpty()) {
                Book book = books.get(0);
                foundBookTitle = book.getTitle();
                targetShelfId = book.getShelfId();
                targetFloor = NavigationManager.getInstance().getFloorFromShelfCode(targetShelfId);
                targetLocation = NavigationManager.getInstance().getShelfLocationByCode(targetShelfId);
            } else {
                sampleText.setText(R.string.location_not_found);
                return;
            }

            // If we found it in DB, we use the shelf ID logic
            if (targetLocation != null) {
                if (targetFloor != userFloor) {
                    String msg = String.format(java.util.Locale.getDefault(), "《%s》在 %d 楼 (书架 %s)。请前往 %d 楼。", foundBookTitle, targetFloor, targetShelfId, targetFloor);
                    sampleText.setText(msg);

                    // Switch to target floor
                    if (targetFloor == 1) floorSelector.check(R.id.rb_floor1);
                    else floorSelector.check(R.id.rb_floor2);
                    mapView.setFloor(targetFloor);

                    // Use default entrance on target floor
                    PointF startOnTargetFloor = (targetFloor == 1) ? new PointF(0.5f, 0.95f) : new PointF(0.1f, 0.1f);

                    List<PointF> path = NavigationManager.getInstance().findPathToShelf(startOnTargetFloor, targetShelfId);
                    if (path != null) {
                        mapView.setPath(path);
                        mapView.setUserLocation(startOnTargetFloor.x, startOnTargetFloor.y);
                        sampleText.setText(getString(R.string.path_found_with_shelf, foundBookTitle, targetShelfId));
                    } else {
                        sampleText.setText("无法计算路径，请检查位置数据。");
                        mapView.setPath(null);
                    }
                } else {
                    // Same floor navigation
                    mapView.setFloor(userFloor);
                    mapView.setUserLocation(userLocation.x, userLocation.y);

                    List<PointF> path = NavigationManager.getInstance().findPathToShelf(userLocation, targetShelfId);

                    if (path == null || path.isEmpty()) {
                        sampleText.setText(R.string.path_planning_failed);
                        mapView.setPath(null);
                    } else {
                        mapView.setPath(path);
                        sampleText.setText(getString(R.string.path_found_with_shelf, foundBookTitle, targetShelfId));

                        // Debug: Print path details
                        NavigationManager.getInstance().debugPrintPath(path, targetShelfId);
                    }
                }
            }
        });
    }

    // Native method removed
    // public native String stringFromJNI();
}
