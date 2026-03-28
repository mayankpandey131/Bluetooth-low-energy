// Location: app/src/main/java/com/findwave/app/MainActivity.java

package com.findwave.app;

import android.Manifest;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothManager;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.widget.Button;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

import java.util.ArrayList;
import java.util.List;

public class MainActivity extends AppCompatActivity {

    private static final int REQUEST_ENABLE_BT = 1001;
    private TextView tvDeviceId;
    private String   myDeviceId;

    private ActivityResultLauncher<String[]> permissionLauncher;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        myDeviceId = BleUtils.getOrCreateDeviceId(this);
        tvDeviceId = findViewById(R.id.tvDeviceId);
        tvDeviceId.setText("Device ID: " + myDeviceId);

        permissionLauncher = registerForActivityResult(
                new ActivityResultContracts.RequestMultiplePermissions(),
                result -> {
                    boolean allGranted = !result.containsValue(false);
                    if (allGranted) {
                        Toast.makeText(this, "✅ All permissions granted!", Toast.LENGTH_SHORT).show();
                    } else {
                        Toast.makeText(this, "⚠ Some permissions denied — BLE may not work",
                                Toast.LENGTH_LONG).show();
                    }
                }
        );

        Button btnLostPhone  = findViewById(R.id.btnLostPhone);
        Button btnDetect     = findViewById(R.id.btnDetect);
        Button btnMap        = findViewById(R.id.btnMap);
        Button btnBlockchain = findViewById(R.id.btnBlockchain);

        btnLostPhone.setOnClickListener(v -> {
            if (checkPermissionsAndBluetooth())
                startActivity(new Intent(this, LostPhoneActivity.class));
        });

        btnDetect.setOnClickListener(v -> {
            if (checkPermissionsAndBluetooth())
                startActivity(new Intent(this, DetectorActivity.class));
        });

        // Map doesn't need Bluetooth — just location
        btnMap.setOnClickListener(v ->
                startActivity(new Intent(this, MapActivity.class)));

        btnBlockchain.setOnClickListener(v ->
                startActivity(new Intent(this, BlockchainActivity.class)));

        // Request all permissions on launch
        requestAllPermissions();
    }

    private boolean checkPermissionsAndBluetooth() {
        BluetoothManager btManager = (BluetoothManager) getSystemService(BLUETOOTH_SERVICE);
        BluetoothAdapter adapter   = btManager != null ? btManager.getAdapter() : null;

        if (adapter == null) {
            Toast.makeText(this, "Bluetooth not supported", Toast.LENGTH_SHORT).show();
            return false;
        }
        if (!adapter.isEnabled()) {
            startActivityForResult(
                    new Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE), REQUEST_ENABLE_BT);
            return false;
        }
        if (!hasAllPermissions()) {
            requestAllPermissions();
            return false;
        }
        return true;
    }

    private boolean hasAllPermissions() {
        for (String p : getRequiredPermissions()) {
            if (ContextCompat.checkSelfPermission(this, p)
                    != PackageManager.PERMISSION_GRANTED) return false;
        }
        return true;
    }

    private void requestAllPermissions() {
        String[] perms = getRequiredPermissions();
        List<String> needed = new ArrayList<>();
        for (String p : perms) {
            if (ContextCompat.checkSelfPermission(this, p)
                    != PackageManager.PERMISSION_GRANTED) needed.add(p);
        }
        if (!needed.isEmpty())
            permissionLauncher.launch(needed.toArray(new String[0]));
    }

    private String[] getRequiredPermissions() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            return new String[]{
                    Manifest.permission.BLUETOOTH_SCAN,
                    Manifest.permission.BLUETOOTH_ADVERTISE,
                    Manifest.permission.BLUETOOTH_CONNECT,
                    Manifest.permission.ACCESS_FINE_LOCATION   // needed for Maps + BLE on some devices
            };
        } else {
            return new String[]{
                    Manifest.permission.BLUETOOTH,
                    Manifest.permission.ACCESS_FINE_LOCATION
            };
        }
    }
}
