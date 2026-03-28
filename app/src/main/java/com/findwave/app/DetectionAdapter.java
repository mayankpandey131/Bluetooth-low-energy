// Location: app/src/main/java/com/findwave/app/DetectionAdapter.java

package com.findwave.app;

import android.view.*;
import android.widget.*;
import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class DetectionAdapter extends RecyclerView.Adapter<DetectionAdapter.ViewHolder> {

    public interface OnLogClickListener {
        void onLog(DetectionRecord record);
    }

    private final List<DetectionRecord> records;
    private final OnLogClickListener    logListener;

    public DetectionAdapter(List<DetectionRecord> records, OnLogClickListener listener) {
        this.records     = records;
        this.logListener = listener;
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_detection, parent, false);
        return new ViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder h, int position) {
        DetectionRecord r = records.get(position);

        if (r.isFindWave) {
            // ── FindWave device — bright orange highlight ──────────────────────
            h.tvBadge.setText("📡 FINDWAVE DEVICE");
            h.tvBadge.setTextColor(0xFFFF6B35);
            h.tvBadge.setVisibility(View.VISIBLE);
            h.tvDeviceId.setText("🚨 ID: " + r.lost_phone_id);
            h.tvDeviceId.setTextColor(0xFFFF6B35);
            h.itemView.setBackgroundColor(0xFF1A0D05); // dark orange tint
        } else {
            // ── Generic BLE device — muted appearance ─────────────────────────
            h.tvBadge.setText("OTHER BLE");
            h.tvBadge.setTextColor(0xFF5A7090);
            h.tvBadge.setVisibility(View.VISIBLE);
            h.tvDeviceId.setText("📶 " + r.lost_phone_id);
            h.tvDeviceId.setTextColor(0xFF7090A0);
            h.itemView.setBackgroundColor(0xFF0D1420);
        }

        h.tvRssi.setText("RSSI: " + r.rssi + " dBm");
        h.tvDistance.setText(String.format("%.1f m  %s", r.distance_m, r.getDistanceLabel()));
        h.tvSignal.setText(BleUtils.getSignalLabel(r.rssi));
        h.pbSignal.setProgress(BleUtils.getSignalPercent(r.rssi));

        // Set signal bar colour: orange for FindWave, cyan for others
        h.pbSignal.setProgressTintList(
                android.content.res.ColorStateList.valueOf(
                        r.isFindWave ? 0xFFFF6B35 : 0xFF00E5FF));

        // Direction hint
        String dir = (r.direction == null || r.direction.isEmpty())
                ? "Scanning..." : r.direction;
        h.tvDirection.setText(dir);

        // Timestamp
        String time = new SimpleDateFormat("HH:mm:ss", Locale.getDefault())
                .format(new Date(r.timestamp * 1000L));
        h.tvTime.setText(time);

        // Blockchain status
        if (r.txHash != null && !r.txHash.isEmpty()) {
            String shortHash = r.txHash.substring(0, Math.min(14, r.txHash.length())) + "...";
            h.tvChainStatus.setText("⛓ Block #" + r.blockNumber + "  " + shortHash);
            h.tvChainStatus.setVisibility(View.VISIBLE);
            h.btnLog.setText("✓ Logged");
            h.btnLog.setEnabled(false);
        } else {
            h.tvChainStatus.setVisibility(View.GONE);
            h.btnLog.setText("Log to Chain");
            h.btnLog.setEnabled(r.isFindWave); // only log FindWave devices
        }

        h.btnLog.setOnClickListener(v -> logListener.onLog(r));
    }

    @Override
    public int getItemCount() { return records.size(); }

    static class ViewHolder extends RecyclerView.ViewHolder {
        TextView    tvBadge, tvDeviceId, tvRssi, tvDistance, tvSignal,
                tvTime, tvChainStatus, tvDirection;
        ProgressBar pbSignal;
        Button      btnLog;

        ViewHolder(@NonNull View v) {
            super(v);
            tvBadge       = v.findViewById(R.id.tvBadge);
            tvDeviceId    = v.findViewById(R.id.tvDeviceId);
            tvRssi        = v.findViewById(R.id.tvRssi);
            tvDistance    = v.findViewById(R.id.tvDistance);
            tvSignal      = v.findViewById(R.id.tvSignal);
            tvTime        = v.findViewById(R.id.tvTime);
            tvChainStatus = v.findViewById(R.id.tvChainStatus);
            tvDirection   = v.findViewById(R.id.tvDirection);
            pbSignal      = v.findViewById(R.id.pbSignal);
            btnLog        = v.findViewById(R.id.btnLog);
        }
    }
}
