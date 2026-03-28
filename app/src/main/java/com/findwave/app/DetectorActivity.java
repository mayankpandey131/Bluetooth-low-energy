// Location: app/src/main/java/com/findwave/app/DetectorActivity.java

package com.findwave.app;

import android.Manifest;
import android.content.*;
import android.content.pm.PackageManager;
import android.os.*;
import android.widget.*;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.localbroadcastmanager.content.LocalBroadcastManager;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import java.util.*;

public class DetectorActivity extends AppCompatActivity {

    private TextView     tvStatus, tvRssi, tvDistance, tvDistanceLabel, tvSignalLabel, tvDirection;
    private ProgressBar  pbSignal;
    private Button       btnScan, btnStopScan, btnMap;
    private RecyclerView rvDetections;
    private DetectionAdapter adapter;

    private BleService     bleService;
    private LocationHelper locationHelper;
    private boolean        isBound    = false;
    private String         myDeviceId;

    private LocalBroadcastManager lbm;

    private final Map<String, DetectionRecord> findwaveMap   = new LinkedHashMap<>();
    private final Map<String, DetectionRecord> otherBleMap   = new LinkedHashMap<>();
    private final List<DetectionRecord>        detectionList = new ArrayList<>();

    // Cached GPS coords — updated on each scan start
    private double  currentLat = 0, currentLng = 0;
    private boolean hasLocation = false;

    // ── BroadcastReceiver ─────────────────────────────────────────────────────
    private final BroadcastReceiver receiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (intent == null || intent.getAction() == null) return;
            switch (intent.getAction()) {
                case BleService.ACTION_SCAN_STARTED:
                    tvStatus.setText("🔵 Scanning for BLE devices...");
                    tvStatus.setTextColor(0xFF00E5FF);
                    btnScan.setEnabled(false);
                    btnStopScan.setEnabled(true);
                    refreshLocation();
                    break;
                case BleService.ACTION_SCAN_STOPPED:
                    tvStatus.setText("⚫ Stopped — " + findwaveMap.size()
                            + " FindWave, " + otherBleMap.size() + " other BLE");
                    tvStatus.setTextColor(0xFF5A7090);
                    btnScan.setEnabled(true);
                    btnStopScan.setEnabled(false);
                    break;
                case BleService.ACTION_DEVICE_FOUND:
                    handleFound(intent);
                    break;
            }
        }
    };

    // ── ServiceConnection ─────────────────────────────────────────────────────
    private final ServiceConnection serviceConn = new ServiceConnection() {
        @Override
        public void onServiceConnected(ComponentName name, IBinder service) {
            bleService = ((BleService.LocalBinder) service).getService();
            isBound = true;
        }
        @Override public void onServiceDisconnected(ComponentName name) { isBound = false; }
    };

    // ─────────────────────────────────────────────────────────────────────────

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_detector);

        lbm            = LocalBroadcastManager.getInstance(this);
        myDeviceId     = BleUtils.getOrCreateDeviceId(this);
        locationHelper = new LocationHelper(this);

        tvStatus        = findViewById(R.id.tvStatus);
        tvRssi          = findViewById(R.id.tvRssi);
        tvDistance      = findViewById(R.id.tvDistance);
        tvDistanceLabel = findViewById(R.id.tvDistanceLabel);
        tvSignalLabel   = findViewById(R.id.tvSignalLabel);
        tvDirection     = findViewById(R.id.tvDirection);
        pbSignal        = findViewById(R.id.pbSignal);
        btnScan         = findViewById(R.id.btnScan);
        btnStopScan     = findViewById(R.id.btnStopScan);
        btnMap          = findViewById(R.id.btnMap);
        rvDetections    = findViewById(R.id.rvDetections);

        adapter = new DetectionAdapter(detectionList, this::onLogToBlockchain);
        rvDetections.setLayoutManager(new LinearLayoutManager(this));
        rvDetections.setAdapter(adapter);

        btnScan.setOnClickListener(v -> startScan());
        btnStopScan.setOnClickListener(v -> stopScan());
        btnMap.setOnClickListener(v ->
                startActivity(new Intent(this, MapActivity.class)));
        btnStopScan.setEnabled(false);

        refreshLocation();
    }

    @Override
    protected void onStart() {
        super.onStart();
        IntentFilter f = new IntentFilter();
        f.addAction(BleService.ACTION_DEVICE_FOUND);
        f.addAction(BleService.ACTION_SCAN_STARTED);
        f.addAction(BleService.ACTION_SCAN_STOPPED);
        lbm.registerReceiver(receiver, f);

        Intent si = new Intent(this, BleService.class);
        startService(si);
        bindService(si, serviceConn, Context.BIND_AUTO_CREATE);
    }

    @Override
    protected void onStop() {
        super.onStop();
        lbm.unregisterReceiver(receiver);
        if (isBound) { unbindService(serviceConn); isBound = false; }
    }

    // ─────────────────────────────────────────────────────────────────────────

    // FIX: renamed from LocationCallback → LocationResultCallback
    private void refreshLocation() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)
                == PackageManager.PERMISSION_GRANTED) {
            locationHelper.getCurrentLocation(new LocationHelper.LocationResultCallback() {
                @Override
                public void onLocationReceived(double lat, double lng) {
                    currentLat  = lat;
                    currentLng  = lng;
                    hasLocation = true;
                }
                @Override
                public void onLocationFailed(String reason) {
                    hasLocation = false;
                    android.util.Log.w("DetectorActivity", "Location failed: " + reason);
                }
            });
        }
    }

    private void startScan() {
        findwaveMap.clear();
        otherBleMap.clear();
        detectionList.clear();
        adapter.notifyDataSetChanged();
        resetCard();
        tvStatus.setText("⏳ Starting scan...");
        refreshLocation();
        if (isBound && bleService != null) bleService.startScanning();
    }

    private void stopScan() {
        if (isBound && bleService != null) bleService.stopScanning();
    }

    private void handleFound(Intent intent) {
        String  deviceId   = intent.getStringExtra(BleService.EXTRA_DEVICE_ID);
        int     rssi       = intent.getIntExtra(BleService.EXTRA_RSSI, -100);
        float   distance   = intent.getFloatExtra(BleService.EXTRA_DISTANCE, 0f);
        boolean isFindWave = intent.getBooleanExtra(BleService.EXTRA_IS_FINDWAVE, false);

        if (deviceId == null) return;

        Map<String, DetectionRecord> targetMap = isFindWave ? findwaveMap : otherBleMap;
        DetectionRecord existing = targetMap.get(deviceId);

        if (existing == null) {
            DetectionRecord r = new DetectionRecord(deviceId, myDeviceId, rssi);
            r.distance_m = distance;
            r.direction  = "";
            r.isFindWave = isFindWave;
            targetMap.put(deviceId, r);

            if (isFindWave) {
                detectionList.add(0, r);
                adapter.notifyItemInserted(0);
                rvDetections.scrollToPosition(0);
                saveDetectionWithLocation(deviceId, rssi, distance, true);
            } else {
                detectionList.add(r);
                adapter.notifyItemInserted(detectionList.size() - 1);
                saveDetectionWithLocation(deviceId, rssi, distance, false);
            }

            String status = findwaveMap.isEmpty()
                    ? "🔵 Scanning... " + otherBleMap.size() + " BLE found"
                    : "🚨 " + findwaveMap.size() + " FindWave device(s) found!";
            tvStatus.setText(status);
            tvStatus.setTextColor(isFindWave ? 0xFFFF6B35 : 0xFF00E5FF);

        } else {
            String hint = BleUtils.getDirectionHint(existing.rssi, rssi, 0f);
            int idx = detectionList.indexOf(existing);
            existing.rssi       = rssi;
            existing.distance_m = distance;
            existing.timestamp  = System.currentTimeMillis() / 1000L;
            if (!hint.isEmpty()) existing.direction = hint;
            if (idx >= 0) adapter.notifyItemChanged(idx);
        }

        DetectionRecord best = getBestFindWave();
        if (best == null) best = getBestOverall();
        if (best != null) updateCard(best);
    }

    private void saveDetectionWithLocation(String deviceId, int rssi,
                                           float distance, boolean isFindWave) {
        if (hasLocation) {
            LocationHelper.DetectionEvent ev = new LocationHelper.DetectionEvent(
                    deviceId, currentLat, currentLng, rssi, distance, isFindWave);
            locationHelper.saveDetectionEvent(ev);
        } else {
            // Wait for GPS then save
            new Handler(Looper.getMainLooper()).postDelayed(() -> {
                if (hasLocation) {
                    LocationHelper.DetectionEvent ev = new LocationHelper.DetectionEvent(
                            deviceId, currentLat, currentLng, rssi, distance, isFindWave);
                    locationHelper.saveDetectionEvent(ev);
                }
            }, 3000);
        }
    }

    private DetectionRecord getBestFindWave() {
        DetectionRecord best = null;
        for (DetectionRecord r : detectionList)
            if (r.isFindWave && (best == null || r.rssi > best.rssi)) best = r;
        return best;
    }

    private DetectionRecord getBestOverall() {
        DetectionRecord best = null;
        for (DetectionRecord r : detectionList)
            if (best == null || r.rssi > best.rssi) best = r;
        return best;
    }

    private void updateCard(DetectionRecord r) {
        tvRssi.setText(r.rssi + " dBm");
        tvDistance.setText(String.format("%.1f m", r.distance_m));
        tvDistanceLabel.setText(r.getDistanceLabel());
        tvSignalLabel.setText(BleUtils.getSignalLabel(r.rssi)
                + (r.isFindWave ? "  📡 FindWave" : ""));
        tvDirection.setText(r.direction == null || r.direction.isEmpty()
                ? "Sweep device to detect direction" : r.direction);
        pbSignal.setProgress(BleUtils.getSignalPercent(r.rssi));
    }

    private void resetCard() {
        tvRssi.setText("-- dBm");
        tvDistance.setText("-- m");
        tvDistanceLabel.setText("Waiting...");
        tvSignalLabel.setText("Waiting...");
        tvDirection.setText("Sweep device to detect direction");
        pbSignal.setProgress(0);
    }

    private void onLogToBlockchain(DetectionRecord record) {
        Toast.makeText(this, "⏳ Submitting...", Toast.LENGTH_SHORT).show();
        BlockchainManager.logDetection(record, new BlockchainManager.BlockchainCallback() {
            @Override
            public void onSuccess(String txHash, long blockNumber) {
                record.txHash      = txHash;
                record.blockNumber = blockNumber;
                int idx = detectionList.indexOf(record);
                if (idx >= 0) adapter.notifyItemChanged(idx);
                updateSavedEventTxHash(record.lost_phone_id, txHash);
                Toast.makeText(DetectorActivity.this,
                        "✅ Block #" + blockNumber, Toast.LENGTH_LONG).show();
            }
            @Override
            public void onFailure(String error) {
                Toast.makeText(DetectorActivity.this, "⚠ " + error, Toast.LENGTH_SHORT).show();
            }
        });
    }

    private void updateSavedEventTxHash(String deviceId, String txHash) {
        List<LocationHelper.DetectionEvent> events = locationHelper.loadAllEvents();
        for (LocationHelper.DetectionEvent ev : events) {
            if (deviceId.equals(ev.deviceId) && (ev.txHash == null || ev.txHash.isEmpty())) {
                ev.txHash = txHash;
                break;
            }
        }
        locationHelper.clearAllEvents();
        for (int i = events.size() - 1; i >= 0; i--) {
            locationHelper.saveDetectionEvent(events.get(i));
        }
    }
}
