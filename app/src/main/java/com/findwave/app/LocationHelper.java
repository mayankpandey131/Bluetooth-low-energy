// Location: app/src/main/java/com/findwave/app/LocationHelper.java

package com.findwave.app;

import android.Manifest;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.location.Location;
import android.os.Looper;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.core.app.ActivityCompat;

// ── IMPORTANT: Import GMS classes with FULL explicit names to avoid conflict ──
import com.google.android.gms.location.FusedLocationProviderClient;
import com.google.android.gms.location.LocationRequest;
import com.google.android.gms.location.LocationResult;
import com.google.android.gms.location.LocationServices;
import com.google.android.gms.location.Priority;

// ── DO NOT import com.google.android.gms.location.LocationCallback ────────────
// We use the full class name below to avoid conflict with our own interface

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;

import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.List;

public class LocationHelper {

    private static final String TAG        = "LocationHelper";
    private static final String PREFS_NAME = "findwave_locations";
    private static final String KEY_EVENTS = "detection_events";
    private static final int    MAX_EVENTS = 50;

    // ─────────────────────────────────────────────────────────────────────────
    // DetectionEvent — one GPS-stamped BLE detection, saved to SharedPreferences
    // ─────────────────────────────────────────────────────────────────────────

    public static class DetectionEvent {
        public String  deviceId;
        public double  latitude;
        public double  longitude;
        public int     rssi;
        public double  distanceMetres;
        public long    timestamp;
        public String  txHash;
        public boolean isFindWave;

        public DetectionEvent() {}

        public DetectionEvent(String deviceId, double lat, double lng,
                              int rssi, double dist, boolean isFindWave) {
            this.deviceId       = deviceId;
            this.latitude       = lat;
            this.longitude      = lng;
            this.rssi           = rssi;
            this.distanceMetres = dist;
            this.timestamp      = System.currentTimeMillis();
            this.isFindWave     = isFindWave;
        }

        public String getMarkerTitle() {
            return (isFindWave ? "📡 FindWave: " : "BLE: ") + deviceId;
        }

        public String getMarkerSnippet() {
            return String.format("RSSI: %d dBm  |  ~%.1f m  |  %s",
                    rssi, distanceMetres, BleUtils.getDistanceLabel(distanceMetres));
        }
    }

    // ─────────────────────────────────────────────────────────────────────────
    // LocationResultCallback — OUR interface (renamed from LocationCallback
    // to avoid conflict with com.google.android.gms.location.LocationCallback)
    // ─────────────────────────────────────────────────────────────────────────

    public interface LocationResultCallback {
        void onLocationReceived(double latitude, double longitude);
        void onLocationFailed(String reason);
    }

    // ─────────────────────────────────────────────────────────────────────────

    private final Context                   context;
    private final FusedLocationProviderClient fusedClient;

    // Store GMS callback so we can remove it later — use full class name
    private com.google.android.gms.location.LocationCallback gmsLocationCallback;

    public LocationHelper(Context context) {
        this.context     = context.getApplicationContext();
        this.fusedClient = LocationServices.getFusedLocationProviderClient(context);
    }

    // ── Get current GPS location (one-shot) ──────────────────────────────────

    public void getCurrentLocation(LocationResultCallback cb) {
        if (!hasLocationPermission()) {
            cb.onLocationFailed("Location permission not granted");
            return;
        }
        try {
            fusedClient.getLastLocation()
                    .addOnSuccessListener(location -> {
                        if (location != null && isLocationFresh(location)) {
                            cb.onLocationReceived(location.getLatitude(), location.getLongitude());
                        } else {
                            requestFreshLocation(cb);
                        }
                    })
                    .addOnFailureListener(e -> requestFreshLocation(cb));
        } catch (SecurityException e) {
            cb.onLocationFailed("Permission denied: " + e.getMessage());
        }
    }

    private void requestFreshLocation(LocationResultCallback cb) {
        LocationRequest request = new LocationRequest.Builder(
                Priority.PRIORITY_HIGH_ACCURACY, 5000L)
                .setMaxUpdates(1)
                .setWaitForAccurateLocation(false)
                .build();

        // Use full GMS class name to avoid name clash
        gmsLocationCallback = new com.google.android.gms.location.LocationCallback() {
            @Override
            public void onLocationResult(@NonNull LocationResult result) {
                if (gmsLocationCallback != null) {
                    fusedClient.removeLocationUpdates(gmsLocationCallback);
                }
                Location loc = result.getLastLocation();
                if (loc != null) {
                    cb.onLocationReceived(loc.getLatitude(), loc.getLongitude());
                } else {
                    cb.onLocationFailed("No location fix obtained");
                }
            }
        };

        try {
            fusedClient.requestLocationUpdates(request, gmsLocationCallback,
                    Looper.getMainLooper());
        } catch (SecurityException e) {
            cb.onLocationFailed("Permission denied");
        }
    }

    // ── Save / Load detection events ─────────────────────────────────────────

    public void saveDetectionEvent(DetectionEvent event) {
        List<DetectionEvent> events = loadAllEvents();
        events.add(0, event);
        if (events.size() > MAX_EVENTS) {
            events = events.subList(0, MAX_EVENTS);
        }
        SharedPreferences prefs =
                context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        prefs.edit().putString(KEY_EVENTS, new Gson().toJson(events)).apply();
        Log.d(TAG, "Saved: " + event.deviceId + " @ " + event.latitude
                + "," + event.longitude);
    }

    public List<DetectionEvent> loadAllEvents() {
        SharedPreferences prefs =
                context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        String json = prefs.getString(KEY_EVENTS, null);
        if (json == null) return new ArrayList<>();
        try {
            Type type = new TypeToken<List<DetectionEvent>>() {}.getType();
            List<DetectionEvent> list = new Gson().fromJson(json, type);
            return list != null ? list : new ArrayList<>();
        } catch (Exception e) {
            return new ArrayList<>();
        }
    }

    public List<DetectionEvent> loadFindWaveEvents() {
        List<DetectionEvent> result = new ArrayList<>();
        for (DetectionEvent e : loadAllEvents()) {
            if (e.isFindWave) result.add(e);
        }
        return result;
    }

    public void clearAllEvents() {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit().remove(KEY_EVENTS).apply();
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    public boolean hasLocationPermission() {
        return ActivityCompat.checkSelfPermission(context,
                Manifest.permission.ACCESS_FINE_LOCATION)
                == PackageManager.PERMISSION_GRANTED;
    }

    private boolean isLocationFresh(Location loc) {
        // Fresh = less than 2 minutes old
        return (System.currentTimeMillis() - loc.getTime()) < 120_000L;
    }
}
