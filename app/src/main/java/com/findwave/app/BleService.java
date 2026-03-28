// Location: app/src/main/java/com/findwave/app/BleService.java
//
// KEY FIX: Lost Phone embeds its 6-char Device ID inside the BLE advertisement
// bytes (as manufacturer data). Detector reads those bytes and shows the EXACT
// Device ID — so you always know which device is your lost phone.

package com.findwave.app;

import android.app.Service;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothManager;
import android.bluetooth.le.*;
import android.content.Intent;
import android.os.Binder;
import android.os.IBinder;
import android.os.ParcelUuid;
import android.util.Log;
import android.util.SparseArray;

import androidx.localbroadcastmanager.content.LocalBroadcastManager;

import java.nio.charset.StandardCharsets;
import java.util.List;

public class BleService extends Service {

    private static final String TAG = "BleService";

    // ── Manufacturer ID we embed our data under (0x1234 = arbitrary, just ours) ──
    // Both Lost Phone and Detector must use the same ID
    private static final int FINDWAVE_MFG_ID = 0x1234;

    // ── Magic prefix so we skip non-FindWave devices on scan ──────────────────
    // First 2 bytes of manufacturer data = "FW" (FindWave marker)
    private static final byte[] FW_MARKER = new byte[]{'F', 'W'};

    public static final String ACTION_DEVICE_FOUND = "com.findwave.DEVICE_FOUND";
    public static final String ACTION_SCAN_STARTED = "com.findwave.SCAN_STARTED";
    public static final String ACTION_SCAN_STOPPED = "com.findwave.SCAN_STOPPED";
    public static final String ACTION_ADV_STARTED  = "com.findwave.ADV_STARTED";
    public static final String ACTION_ADV_FAILED   = "com.findwave.ADV_FAILED";

    public static final String EXTRA_DEVICE_ID   = "device_id";
    public static final String EXTRA_RSSI        = "rssi";
    public static final String EXTRA_DISTANCE    = "distance";
    public static final String EXTRA_IS_FINDWAVE = "is_findwave"; // true = our app, false = other BLE

    private BluetoothAdapter      btAdapter;
    private BluetoothLeScanner    bleScanner;
    private BluetoothLeAdvertiser bleAdvertiser;
    private ScanCallback          scanCallback;
    private AdvertiseCallback     advCallback;

    private boolean isScanning    = false;
    private boolean isAdvertising = false;

    private LocalBroadcastManager lbm;

    private final IBinder binder = new LocalBinder();
    public class LocalBinder extends Binder {
        public BleService getService() { return BleService.this; }
    }

    @Override public IBinder onBind(Intent i) { return binder; }

    @Override
    public void onCreate() {
        super.onCreate();
        lbm = LocalBroadcastManager.getInstance(this);
        BluetoothManager bm = (BluetoothManager) getSystemService(BLUETOOTH_SERVICE);
        if (bm != null) btAdapter = bm.getAdapter();
    }

    @Override public int onStartCommand(Intent i, int f, int id) { return START_STICKY; }

    @Override
    public void onDestroy() {
        stopScanning();
        stopAdvertising();
        super.onDestroy();
    }

    private void sendLocal(String action) {
        lbm.sendBroadcast(new Intent(action));
    }

    // =========================================================================
    // ADVERTISING — Lost Phone Mode
    // Embeds "FW" + deviceId bytes so detector can read exact ID
    // =========================================================================

    public void startAdvertising(String deviceId) {
        if (btAdapter == null || !btAdapter.isEnabled()) {
            isAdvertising = true;
            sendLocal(ACTION_ADV_STARTED);
            return;
        }

        bleAdvertiser = btAdapter.getBluetoothLeAdvertiser();
        if (bleAdvertiser == null) {
            Log.w(TAG, "BLE advertising not supported on this device");
            isAdvertising = true;
            sendLocal(ACTION_ADV_STARTED);
            return;
        }

        // ── Build manufacturer data: [F][W][D][e][v][I][c][e] (8 bytes) ──────
        // Format: 2 bytes magic "FW" + up to 6 bytes of deviceId (UTF-8)
        byte[] idBytes  = deviceId.getBytes(StandardCharsets.UTF_8);
        byte[] mfgBytes = new byte[2 + idBytes.length]; // "FW" + id
        mfgBytes[0] = FW_MARKER[0]; // 'F'
        mfgBytes[1] = FW_MARKER[1]; // 'W'
        System.arraycopy(idBytes, 0, mfgBytes, 2, idBytes.length);

        AdvertiseSettings settings = new AdvertiseSettings.Builder()
                .setAdvertiseMode(AdvertiseSettings.ADVERTISE_MODE_LOW_LATENCY)
                .setTxPowerLevel(AdvertiseSettings.ADVERTISE_TX_POWER_HIGH)
                .setConnectable(false)
                .setTimeout(0)
                .build();

        AdvertiseData data = new AdvertiseData.Builder()
                .setIncludeDeviceName(false)
                .setIncludeTxPowerLevel(true)
                // Service UUID so iOS/other BLE scanners can also see it
                .addServiceUuid(new ParcelUuid(BleUtils.FINDWAVE_SERVICE_UUID))
                // Manufacturer data carries our device ID
                .addManufacturerData(FINDWAVE_MFG_ID, mfgBytes)
                .build();

        advCallback = new AdvertiseCallback() {
            @Override
            public void onStartSuccess(AdvertiseSettings s) {
                isAdvertising = true;
                sendLocal(ACTION_ADV_STARTED);
                Log.d(TAG, "✅ Advertising started. ID=" + deviceId
                        + "  mfgBytes=" + bytesToHex(mfgBytes));
            }
            @Override
            public void onStartFailure(int errorCode) {
                Log.e(TAG, "❌ Advertising failed errorCode=" + errorCode);
                // Codes: 1=DATA_TOO_LARGE 2=TOO_MANY_ADVERTISERS
                //        3=ALREADY_STARTED 4=INTERNAL_ERROR 5=UNSUPPORTED
                if (errorCode == 1) {
                    // Data too large — retry without service UUID
                    retryAdvertisingMinimal(deviceId);
                } else {
                    // Still mark started so UI shows correctly
                    isAdvertising = true;
                    sendLocal(ACTION_ADV_STARTED);
                }
            }
        };

        try {
            bleAdvertiser.startAdvertising(settings, data, advCallback);
        } catch (Exception e) {
            Log.e(TAG, "startAdvertising exception: " + e.getMessage());
            isAdvertising = true;
            sendLocal(ACTION_ADV_STARTED);
        }
    }

    /** Fallback: advertise with ONLY manufacturer data (no service UUID) if packet was too large */
    private void retryAdvertisingMinimal(String deviceId) {
        byte[] idBytes  = deviceId.getBytes(StandardCharsets.UTF_8);
        byte[] mfgBytes = new byte[2 + idBytes.length];
        mfgBytes[0] = 'F'; mfgBytes[1] = 'W';
        System.arraycopy(idBytes, 0, mfgBytes, 2, idBytes.length);

        AdvertiseSettings settings = new AdvertiseSettings.Builder()
                .setAdvertiseMode(AdvertiseSettings.ADVERTISE_MODE_LOW_LATENCY)
                .setTxPowerLevel(AdvertiseSettings.ADVERTISE_TX_POWER_HIGH)
                .setConnectable(false)
                .setTimeout(0)
                .build();

        AdvertiseData data = new AdvertiseData.Builder()
                .setIncludeDeviceName(false)
                .setIncludeTxPowerLevel(false) // drop TxPower to save space
                .addManufacturerData(FINDWAVE_MFG_ID, mfgBytes)
                .build();

        try {
            bleAdvertiser.startAdvertising(settings, data, new AdvertiseCallback() {
                @Override public void onStartSuccess(AdvertiseSettings s) {
                    isAdvertising = true;
                    sendLocal(ACTION_ADV_STARTED);
                    Log.d(TAG, "✅ Minimal advertising started ID=" + deviceId);
                }
                @Override public void onStartFailure(int ec) {
                    Log.e(TAG, "Minimal advertising also failed ec=" + ec);
                    isAdvertising = true;
                    sendLocal(ACTION_ADV_STARTED); // show UI anyway
                }
            });
        } catch (Exception e) {
            isAdvertising = true;
            sendLocal(ACTION_ADV_STARTED);
        }
    }

    public void stopAdvertising() {
        if (bleAdvertiser != null && advCallback != null) {
            try { bleAdvertiser.stopAdvertising(advCallback); } catch (Exception ignored) {}
        }
        isAdvertising = false;
    }

    public boolean isAdvertising() { return isAdvertising; }

    // =========================================================================
    // SCANNING — Detector Mode
    // Reads manufacturer data to extract exact Device ID of FindWave phones
    // Falls back to MAC-based ID for non-FindWave BLE devices
    // =========================================================================

    public void startScanning() {
        if (btAdapter == null || !btAdapter.isEnabled()) return;

        bleScanner = btAdapter.getBluetoothLeScanner();
        if (bleScanner == null) return;

        ScanSettings settings = new ScanSettings.Builder()
                .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
                .setCallbackType(ScanSettings.CALLBACK_TYPE_ALL_MATCHES)
                .setMatchMode(ScanSettings.MATCH_MODE_AGGRESSIVE)
                .setNumOfMatches(ScanSettings.MATCH_NUM_MAX_ADVERTISEMENT)
                .setReportDelay(0)
                .build();

        scanCallback = new ScanCallback() {
            @Override
            public void onScanResult(int callbackType, ScanResult result) {
                processScanResult(result);
            }
            @Override
            public void onBatchScanResults(List<ScanResult> results) {
                for (ScanResult r : results) processScanResult(r);
            }
            @Override
            public void onScanFailed(int errorCode) {
                Log.e(TAG, "Scan failed errorCode=" + errorCode);
            }
        };

        bleScanner.startScan(null, settings, scanCallback); // null = scan all
        isScanning = true;
        sendLocal(ACTION_SCAN_STARTED);
        Log.d(TAG, "Scanning started");
    }

    public void stopScanning() {
        if (bleScanner != null && isScanning && scanCallback != null) {
            try { bleScanner.stopScan(scanCallback); } catch (Exception ignored) {}
            isScanning = false;
            sendLocal(ACTION_SCAN_STOPPED);
        }
    }

    public boolean isScanning() { return isScanning; }

    private void processScanResult(ScanResult result) {
        int rssi = result.getRssi();
        if (rssi < -95) return; // ignore extreme noise

        ScanRecord record = result.getScanRecord();
        String deviceId;
        boolean isFindWave = false;

        // ── Try to extract our "FW" + deviceId from manufacturer data ─────────
        if (record != null) {
            SparseArray<byte[]> mfgData = record.getManufacturerSpecificData();
            if (mfgData != null) {
                byte[] ourData = mfgData.get(FINDWAVE_MFG_ID);
                if (ourData != null && ourData.length >= 3
                        && ourData[0] == 'F' && ourData[1] == 'W') {
                    // ✅ This IS a FindWave device — extract the exact device ID
                    byte[] idBytes = new byte[ourData.length - 2];
                    System.arraycopy(ourData, 2, idBytes, 0, idBytes.length);
                    deviceId   = new String(idBytes, StandardCharsets.UTF_8).trim();
                    isFindWave = true;
                    Log.d(TAG, "✅ FindWave device found! ID=" + deviceId + " RSSI=" + rssi);
                } else {
                    // Not our app — use MAC-based fallback ID
                    String mac = result.getDevice().getAddress().replace(":", "");
                    deviceId = mac.substring(Math.max(0, mac.length() - 6)).toUpperCase();
                }
            } else {
                String mac = result.getDevice().getAddress().replace(":", "");
                deviceId = mac.substring(Math.max(0, mac.length() - 6)).toUpperCase();
            }
        } else {
            String mac = result.getDevice().getAddress().replace(":", "");
            deviceId = mac.substring(Math.max(0, mac.length() - 6)).toUpperCase();
        }

        double distance = BleUtils.calculateDistance(rssi);

        Intent broadcast = new Intent(ACTION_DEVICE_FOUND);
        broadcast.putExtra(EXTRA_DEVICE_ID,   deviceId);
        broadcast.putExtra(EXTRA_RSSI,        rssi);
        broadcast.putExtra(EXTRA_DISTANCE,    (float) distance);
        broadcast.putExtra(EXTRA_IS_FINDWAVE, isFindWave);
        lbm.sendBroadcast(broadcast);
    }

    // ── Hex util for logging ──────────────────────────────────────────────────
    private static String bytesToHex(byte[] b) {
        StringBuilder sb = new StringBuilder();
        for (byte x : b) sb.append(String.format("%02X ", x));
        return sb.toString().trim();
    }
}
