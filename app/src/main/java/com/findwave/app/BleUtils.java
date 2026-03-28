// Location: app/src/main/java/com/findwave/app/BleUtils.java

package com.findwave.app;

import android.content.Context;
import android.content.SharedPreferences;

import java.security.MessageDigest;
import java.util.UUID;

/**
 * Utility class for BLE maths, device ID generation, and hashing.
 */
public class BleUtils {

    // ─── Constants ────────────────────────────────────────────────────────────

    /**
     * TX Power reference value (dBm at 1 metre).
     * Typical BLE devices broadcast at -59 dBm at 1m.
     * Calibrate this for your specific device if needed.
     */
    public static final int TX_POWER = -59;

    /**
     * Path-loss exponent (n).
     * 2.0 = free space. Use 2.0–3.0 indoors.
     */
    public static final double PATH_LOSS_N = 2.0;

    /**
     * FindWave BLE Service UUID — the app listens for THIS UUID.
     * Both phones must use the same UUID.
     */
    public static final UUID FINDWAVE_SERVICE_UUID =
            UUID.fromString("0000ABCD-0000-1000-8000-00805F9B34FB");

    /**
     * BLE Characteristic UUID for device identifier data.
     */
    public static final UUID FINDWAVE_CHAR_UUID =
            UUID.fromString("0000EF01-0000-1000-8000-00805F9B34FB");

    private static final String PREFS_NAME = "findwave_prefs";
    private static final String KEY_DEVICE_ID = "device_uuid";

    // ─── Distance Calculation ─────────────────────────────────────────────────

    /**
     * Convert RSSI to estimated distance in metres.
     *
     * Formula: d = 10 ^ ((TxPower - RSSI) / (10 * n))
     *
     * @param rssi The measured RSSI value in dBm (e.g. -48)
     * @return Estimated distance in metres
     */
    public static double calculateDistance(int rssi) {
        if (rssi == 0) return -1.0; // Can't determine distance

        double ratio = (TX_POWER - rssi) / (10.0 * PATH_LOSS_N);
        double distance = Math.pow(10, ratio);

        // Round to 1 decimal place
        return Math.round(distance * 10.0) / 10.0;
    }

    /**
     * Returns a human-readable proximity zone.
     */
    public static String getProximityZone(int rssi) {
        double dist = calculateDistance(rssi);
        if (dist < 0)   return "Unknown";
        if (dist < 2.0) return "Very Near";
        if (dist < 5.0) return "Near";
        if (dist < 10.0)return "Far";
        return "Very Far";
    }

    /**
     * Returns a signal strength description.
     */
    public static String getSignalLabel(int rssi) {
        if (rssi > -50) return "Excellent";
        if (rssi > -65) return "Good";
        if (rssi > -75) return "Fair";
        if (rssi > -85) return "Weak";
        return "Very Weak";
    }

    /**
     * Returns 0–100 signal percentage for UI progress bars.
     */
    public static int getSignalPercent(int rssi) {
        // Map -30 (100%) to -100 (0%)
        int clamped = Math.max(-100, Math.min(-30, rssi));
        return (int) (((clamped + 100) / 70.0) * 100);
    }

    // ─── Device Identity ──────────────────────────────────────────────────────

    /**
     * Get or create a persistent unique device ID for this phone.
     * Stored in SharedPreferences so it survives app restarts.
     */
    public static String getOrCreateDeviceId(Context context) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        String id = prefs.getString(KEY_DEVICE_ID, null);
        if (id == null) {
            // Generate 6-char uppercase ID
            id = UUID.randomUUID().toString().substring(0, 6).toUpperCase();
            prefs.edit().putString(KEY_DEVICE_ID, id).apply();
        }
        return id;
    }

    // ─── Hashing for Blockchain ───────────────────────────────────────────────

    /**
     * SHA-256 hash a string (used before submitting to blockchain).
     * Returns hex string like "3f8a2b..."
     */
    public static String sha256(String input) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(input.getBytes("UTF-8"));
            StringBuilder hexString = new StringBuilder();
            for (byte b : hash) {
                String hex = Integer.toHexString(0xff & b);
                if (hex.length() == 1) hexString.append('0');
                hexString.append(hex);
            }
            return hexString.toString();
        } catch (Exception e) {
            return "hash_error";
        }
    }

    // ─── Direction Hint ───────────────────────────────────────────────────────

    /**
     * Estimates direction based on RSSI changes over time.
     * In a real app you'd use multiple antennas or device movement.
     * For demo: returns a rotating compass hint.
     *
     * @param prevRssi   Previous scan RSSI
     * @param currentRssi Current scan RSSI
     * @param heading    Device compass heading (0–360 degrees)
     * @return Direction string like "Move LEFT", "Move RIGHT", "Getting Closer"
     */
    public static String getDirectionHint(int prevRssi, int currentRssi, float heading) {
        int diff = currentRssi - prevRssi;
        if (diff > 3)  return "📶 Getting Closer — keep moving!";
        if (diff < -3) return "📉 Moving Away — turn around!";
        return "↔ Signal steady — sweep left/right";
    }

    /**
     * Convert a heading angle to compass label.
     */
    public static String headingToCompass(float degrees) {
        String[] dirs = {"N", "NE", "E", "SE", "S", "SW", "W", "NW"};
        int index = (int) ((degrees + 22.5) / 45.0) % 8;
        return dirs[index];
    }

    /**
     * Distance label from metres value (used by LocationHelper / MapActivity)
     */
    public static String getDistanceLabel(double distanceMetres) {
        if (distanceMetres < 2.0)  return "Very Near";
        if (distanceMetres < 5.0)  return "Near";
        if (distanceMetres < 10.0) return "Far";
        return "Very Far";
    }
}
