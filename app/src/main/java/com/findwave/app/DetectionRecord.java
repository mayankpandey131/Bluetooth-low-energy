// Location: app/src/main/java/com/findwave/app/DetectionRecord.java

package com.findwave.app;

import com.google.gson.Gson;

public class DetectionRecord {

    public String  lost_phone_id;
    public String  detector_id;
    public int     rssi;
    public double  distance_m;
    public String  direction;
    public long    timestamp;
    public boolean isFindWave;   // true = confirmed FindWave device, false = generic BLE

    // Blockchain fields (filled after logging)
    public String txHash;
    public long   blockNumber;

    public DetectionRecord() {}

    public DetectionRecord(String lostPhoneId, String detectorId, int rssi) {
        this.lost_phone_id = lostPhoneId;
        this.detector_id   = detectorId;
        this.rssi          = rssi;
        this.distance_m    = BleUtils.calculateDistance(rssi);
        this.direction     = "";
        this.timestamp     = System.currentTimeMillis() / 1000L;
        this.isFindWave    = false;
    }

    public String toJson() {
        return new Gson().toJson(this);
    }

    public String getDistanceLabel() {
        if (distance_m < 2.0)  return "Very Near";
        if (distance_m < 5.0)  return "Near";
        if (distance_m < 10.0) return "Far";
        return "Very Far";
    }
}
