// Location: app/src/main/java/com/findwave/app/LostPhoneActivity.java
// FIXED: Uses LocalBroadcastManager — broadcast now received reliably

package com.findwave.app;

import android.content.*;
import android.os.*;
import android.widget.*;

import androidx.appcompat.app.AppCompatActivity;
import androidx.localbroadcastmanager.content.LocalBroadcastManager;

public class LostPhoneActivity extends AppCompatActivity {

    private TextView tvStatus, tvDeviceId, tvTimer, tvInstruction;
    private Button   btnToggle;

    private BleService bleService;
    private boolean    isBound       = false;
    private boolean    isAdvertising = false;

    private final Handler timerHandler = new Handler(Looper.getMainLooper());
    private long startTime = 0;

    private String myDeviceId;
    private LocalBroadcastManager lbm;

    // ── Receiver (LocalBroadcast — works on all Android versions) ─────────────
    private final BroadcastReceiver receiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (intent == null || intent.getAction() == null) return;

            if (BleService.ACTION_ADV_STARTED.equals(intent.getAction())) {
                isAdvertising = true;
                tvStatus.setText("🟢 Broadcasting BLE Beacon");
                tvStatus.setTextColor(0xFF00FF88);
                btnToggle.setText("STOP BROADCASTING");
                startTimer();

            } else if (BleService.ACTION_ADV_FAILED.equals(intent.getAction())) {
                tvStatus.setText("❌ Advertising Failed\nCheck Bluetooth is ON");
                tvStatus.setTextColor(0xFFFF6B35);
            }
        }
    };

    // ── ServiceConnection ─────────────────────────────────────────────────────
    private final ServiceConnection serviceConn = new ServiceConnection() {
        @Override
        public void onServiceConnected(ComponentName name, IBinder service) {
            bleService = ((BleService.LocalBinder) service).getService();
            isBound = true;
            // Start advertising now that service is ready
            bleService.startAdvertising(myDeviceId);
        }
        @Override
        public void onServiceDisconnected(ComponentName name) {
            isBound = false;
        }
    };

    // ─────────────────────────────────────────────────────────────────────────

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_lost_phone);

        lbm           = LocalBroadcastManager.getInstance(this);
        myDeviceId    = BleUtils.getOrCreateDeviceId(this);

        tvStatus      = findViewById(R.id.tvStatus);
        tvDeviceId    = findViewById(R.id.tvDeviceId);
        tvTimer       = findViewById(R.id.tvTimer);
        tvInstruction = findViewById(R.id.tvInstruction);
        btnToggle     = findViewById(R.id.btnToggle);

        tvDeviceId.setText("Broadcasting as: " + myDeviceId);
        tvInstruction.setText("Place this phone somewhere visible.\nNearby phones with FindWave will detect your beacon.");
        tvStatus.setText("⏳ Starting BLE beacon...");
        tvStatus.setTextColor(0xFFFFCC00);

        btnToggle.setOnClickListener(v -> {
            if (isAdvertising) {
                stopAdv();
            } else {
                tvStatus.setText("⏳ Starting BLE beacon...");
                tvStatus.setTextColor(0xFFFFCC00);
                if (isBound && bleService != null) {
                    bleService.startAdvertising(myDeviceId);
                }
            }
        });
    }

    @Override
    protected void onStart() {
        super.onStart();

        // Register BEFORE binding — so we don't miss the broadcast
        IntentFilter filter = new IntentFilter();
        filter.addAction(BleService.ACTION_ADV_STARTED);
        filter.addAction(BleService.ACTION_ADV_FAILED);
        lbm.registerReceiver(receiver, filter);

        Intent si = new Intent(this, BleService.class);
        startService(si);
        bindService(si, serviceConn, Context.BIND_AUTO_CREATE);
    }

    @Override
    protected void onStop() {
        super.onStop();
        lbm.unregisterReceiver(receiver);
        if (isBound) {
            unbindService(serviceConn);
            isBound = false;
        }
        stopTimer();
    }

    @Override
    protected void onDestroy() {
        stopAdv();
        super.onDestroy();
    }

    private void stopAdv() {
        if (isBound && bleService != null) bleService.stopAdvertising();
        isAdvertising = false;
        tvStatus.setText("⚫ Broadcasting Stopped");
        tvStatus.setTextColor(0xFF5A7090);
        btnToggle.setText("START BROADCASTING");
        stopTimer();
    }

    // ── Timer ─────────────────────────────────────────────────────────────────

    private void startTimer() {
        startTime = System.currentTimeMillis();
        timerHandler.removeCallbacks(timerRunnable);
        timerHandler.post(timerRunnable);
    }

    private void stopTimer() {
        timerHandler.removeCallbacks(timerRunnable);
        tvTimer.setText("00:00");
    }

    private final Runnable timerRunnable = new Runnable() {
        @Override
        public void run() {
            long elapsed = (System.currentTimeMillis() - startTime) / 1000;
            tvTimer.setText(String.format("%02d:%02d", elapsed / 60, elapsed % 60));
            timerHandler.postDelayed(this, 1000);
        }
    };
}
