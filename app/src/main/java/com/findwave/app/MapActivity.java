// Location: app/src/main/java/com/findwave/app/MapActivity.java

package com.findwave.app;

import android.Manifest;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

import com.google.android.gms.maps.CameraUpdateFactory;
import com.google.android.gms.maps.GoogleMap;
import com.google.android.gms.maps.OnMapReadyCallback;
import com.google.android.gms.maps.SupportMapFragment;
import com.google.android.gms.maps.model.BitmapDescriptorFactory;
import com.google.android.gms.maps.model.CircleOptions;
import com.google.android.gms.maps.model.LatLng;
import com.google.android.gms.maps.model.LatLngBounds;
import com.google.android.gms.maps.model.MapStyleOptions;
import com.google.android.gms.maps.model.MarkerOptions;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class MapActivity extends AppCompatActivity implements OnMapReadyCallback {

    private GoogleMap      gMap;
    private LocationHelper locationHelper;
    private TextView       tvSummary;
    private TextView       tvStatus;
    private Button         btnClear;
    private Button         btnRefresh;
    private Button         btnMyLocation;
    private ProgressBar    pbLoading;

    private ActivityResultLauncher<String> locationPermLauncher;

    // ─────────────────────────────────────────────────────────────────────────

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_map);

        locationHelper = new LocationHelper(this);

        tvSummary     = findViewById(R.id.tvSummary);
        tvStatus      = findViewById(R.id.tvStatus);
        pbLoading     = findViewById(R.id.pbLoading);
        btnClear      = findViewById(R.id.btnClear);
        btnRefresh    = findViewById(R.id.btnRefresh);
        btnMyLocation = findViewById(R.id.btnMyLocation);

        // Permission launcher for location
        locationPermLauncher = registerForActivityResult(
                new ActivityResultContracts.RequestPermission(),
                granted -> {
                    if (granted) {
                        initMap();
                    } else {
                        tvStatus.setText("⚠ Location permission needed to show map");
                    }
                }
        );

        btnClear.setOnClickListener(v -> clearMap());
        btnRefresh.setOnClickListener(v -> {
            if (gMap != null) plotAllDetections();
        });
        btnMyLocation.setOnClickListener(v -> goToMyLocation());

        // Start the map fragment
        SupportMapFragment mapFragment = (SupportMapFragment)
                getSupportFragmentManager().findFragmentById(R.id.mapFragment);
        if (mapFragment != null) {
            mapFragment.getMapAsync(this);
        }
    }

    // ── OnMapReadyCallback ────────────────────────────────────────────────────

    @Override
    public void onMapReady(@NonNull GoogleMap googleMap) {
        gMap = googleMap;

        // Apply dark style — safe try/catch so it never crashes
        try {
            MapStyleOptions style = MapStyleOptions.loadRawResourceStyle(
                    this, R.raw.map_style_dark);
            gMap.setMapStyle(style);
        } catch (Exception e) {
            // map_style_dark.json not found or parse error — use default style
        }

        gMap.getUiSettings().setZoomControlsEnabled(true);
        gMap.getUiSettings().setCompassEnabled(true);
        gMap.getUiSettings().setMapToolbarEnabled(true);

        // Enable blue "my location" dot if permission granted
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)
                == PackageManager.PERMISSION_GRANTED) {
            try {
                gMap.setMyLocationEnabled(true);
            } catch (SecurityException ignored) {}
        }

        initMap();
    }

    // ─────────────────────────────────────────────────────────────────────────

    private void initMap() {
        boolean hasPermission = ContextCompat.checkSelfPermission(
                this, Manifest.permission.ACCESS_FINE_LOCATION)
                == PackageManager.PERMISSION_GRANTED;

        if (!hasPermission) {
            locationPermLauncher.launch(Manifest.permission.ACCESS_FINE_LOCATION);
            return;
        }

        pbLoading.setVisibility(View.VISIBLE);
        plotAllDetections();
        goToMyLocation();
    }

    // ── Plot markers ──────────────────────────────────────────────────────────

    private void plotAllDetections() {
        if (gMap == null) return;
        gMap.clear();

        List<LocationHelper.DetectionEvent> events = locationHelper.loadAllEvents();
        int findwaveCount = 0;
        int otherCount    = 0;

        LatLngBounds.Builder boundsBuilder = new LatLngBounds.Builder();
        boolean hasPoints = false;

        for (LocationHelper.DetectionEvent ev : events) {

            // Skip events with invalid coordinates
            if (ev.latitude == 0.0 && ev.longitude == 0.0) continue;

            LatLng pos = new LatLng(ev.latitude, ev.longitude);
            boundsBuilder.include(pos);
            hasPoints = true;

            String time = new SimpleDateFormat("HH:mm  dd/MM", Locale.getDefault())
                    .format(new Date(ev.timestamp));

            if (ev.isFindWave) {
                // ── Orange marker for FindWave device ─────────────────────────
                MarkerOptions mo = new MarkerOptions()
                        .position(pos)
                        .title("🚨 FindWave: " + ev.deviceId)
                        .snippet("RSSI: " + ev.rssi + " dBm  |  ~"
                                + String.format("%.1f", ev.distanceMetres) + "m  |  " + time)
                        .icon(BitmapDescriptorFactory.defaultMarker(
                                BitmapDescriptorFactory.HUE_ORANGE));
                gMap.addMarker(mo);

                // Orange circle = estimated BLE range
                gMap.addCircle(new CircleOptions()
                        .center(pos)
                        .radius(Math.max(ev.distanceMetres, 2.0)) // min 2m radius
                        .strokeColor(Color.parseColor("#FFFF6B35"))
                        .strokeWidth(3f)
                        .fillColor(Color.parseColor("#33FF6B35")));

                findwaveCount++;

            } else {
                // ── Cyan marker for generic BLE device ────────────────────────
                MarkerOptions mo = new MarkerOptions()
                        .position(pos)
                        .title("📶 BLE: " + ev.deviceId)
                        .snippet("RSSI: " + ev.rssi + " dBm  |  " + time)
                        .icon(BitmapDescriptorFactory.defaultMarker(
                                BitmapDescriptorFactory.HUE_CYAN));
                gMap.addMarker(mo);
                otherCount++;
            }
        }

        pbLoading.setVisibility(View.GONE);

        // Update summary text
        if (findwaveCount > 0) {
            tvSummary.setText("🚨 " + findwaveCount + " FindWave  |  "
                    + otherCount + " other BLE");
            tvStatus.setText("Tap an orange marker for RSSI + distance details");
        } else if (events.isEmpty()) {
            tvSummary.setText("No detections saved yet");
            tvStatus.setText("Go to Detector Mode → scan → come back here");
        } else {
            tvSummary.setText(otherCount + " BLE devices detected");
            tvStatus.setText("No FindWave lost phones detected yet");
        }

        // Auto-zoom to fit all markers
        if (hasPoints) {
            try {
                gMap.animateCamera(
                        CameraUpdateFactory.newLatLngBounds(boundsBuilder.build(), 120));
            } catch (Exception e) {
                // All points identical — just zoom to first
                if (!events.isEmpty()
                        && !(events.get(0).latitude == 0 && events.get(0).longitude == 0)) {
                    gMap.animateCamera(CameraUpdateFactory.newLatLngZoom(
                            new LatLng(events.get(0).latitude, events.get(0).longitude), 16f));
                }
            }
        }
    }

    // ── Go to current GPS location ────────────────────────────────────────────

    private void goToMyLocation() {
        locationHelper.getCurrentLocation(new LocationHelper.LocationResultCallback() {
            @Override
            public void onLocationReceived(double lat, double lng) {
                if (gMap != null) {
                    gMap.animateCamera(CameraUpdateFactory.newLatLngZoom(
                            new LatLng(lat, lng), 16f));
                    tvStatus.setText("📍 " + String.format("%.5f,  %.5f", lat, lng));
                }
            }

            @Override
            public void onLocationFailed(String reason) {
                tvStatus.setText("⚠ GPS: " + reason);
            }
        });
    }

    // ── Clear all saved detections ────────────────────────────────────────────

    private void clearMap() {
        locationHelper.clearAllEvents();
        if (gMap != null) gMap.clear();
        tvSummary.setText("Map cleared");
        tvStatus.setText("All saved detection events removed");
        Toast.makeText(this, "Detection history cleared", Toast.LENGTH_SHORT).show();
    }
}
