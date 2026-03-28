// Location: app/src/main/java/com/findwave/app/BlockchainActivity.java
//
// Shows:
//  1. Live block number from Polygon Amoy testnet
//  2. All locally saved detection events that have been logged to blockchain
//  3. Clickable tx hash links + instructions to view on PolygonScan

package com.findwave.app;

import android.content.*;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.widget.*;

import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class BlockchainActivity extends AppCompatActivity {

    private TextView     tvBlockNumber, tvNetworkStatus, tvInstructions;
    private Button       btnRefresh, btnOpenExplorer;
    private RecyclerView rvChainLog;
    private ChainLogAdapter chainAdapter;

    private LocationHelper locationHelper;
    private final List<LocationHelper.DetectionEvent> chainEvents = new ArrayList<>();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_blockchain);

        locationHelper = new LocationHelper(this);

        tvBlockNumber   = findViewById(R.id.tvBlockNumber);
        tvNetworkStatus = findViewById(R.id.tvNetworkStatus);
        tvInstructions  = findViewById(R.id.tvInstructions);
        btnRefresh      = findViewById(R.id.btnRefresh);
        btnOpenExplorer = findViewById(R.id.btnOpenExplorer);
        rvChainLog      = findViewById(R.id.rvChainLog);

        chainAdapter = new ChainLogAdapter(chainEvents);
        rvChainLog.setLayoutManager(new LinearLayoutManager(this));
        rvChainLog.setAdapter(chainAdapter);

        btnRefresh.setOnClickListener(v -> {
            fetchBlockNumber();
            loadChainEvents();
        });

        btnOpenExplorer.setOnClickListener(v -> {
            // Open Polygon Amoy explorer in browser
            String url = "https://www.oklink.com/amoy";
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        });

        // Set instructions
        tvInstructions.setText(
                "HOW TO VIEW YOUR DATA ON BLOCKCHAIN:\n\n" +
                        "1. Tap a tx hash below to open it on OKLink Explorer\n" +
                        "2. Or go to: oklink.com/amoy\n" +
                        "3. Paste any tx hash in the search bar\n" +
                        "4. You'll see: block number, timestamp,\n" +
                        "   contract call data (your detection hash)\n\n" +
                        "The SHA-256 hash of your detection JSON\n" +
                        "is permanently stored on Polygon Amoy testnet."
        );

        fetchBlockNumber();
        loadChainEvents();
    }

    private void fetchBlockNumber() {
        tvNetworkStatus.setText("🔄 Connecting...");
        btnRefresh.setEnabled(false);

        BlockchainManager.getLatestBlock(new BlockchainManager.BlockchainCallback() {
            @Override
            public void onSuccess(String network, long blockNumber) {
                String net = "sepolia".equals(network) ? "Ethereum Sepolia" : "Polygon Amoy";
                tvNetworkStatus.setText("🟢 " + net);
                tvBlockNumber.setText("#" + String.format("%,d", blockNumber));
                btnRefresh.setEnabled(true);
            }
            @Override
            public void onFailure(String error) {
                tvNetworkStatus.setText("🔴 Offline");
                tvBlockNumber.setText("N/A");
                btnRefresh.setEnabled(true);
            }
        });
    }

    private void loadChainEvents() {
        chainEvents.clear();
        // Only show events that have a txHash (were logged to blockchain)
        for (LocationHelper.DetectionEvent ev : locationHelper.loadAllEvents()) {
            if (ev.txHash != null && !ev.txHash.isEmpty()) {
                chainEvents.add(ev);
            }
        }
        chainAdapter.notifyDataSetChanged();

        if (chainEvents.isEmpty()) {
            // Show placeholder
            tvInstructions.setVisibility(View.VISIBLE);
        }
    }

    // ── Inner adapter for chain log ───────────────────────────────────────────

    static class ChainLogAdapter extends RecyclerView.Adapter<ChainLogAdapter.VH> {

        private final List<LocationHelper.DetectionEvent> items;

        ChainLogAdapter(List<LocationHelper.DetectionEvent> items) { this.items = items; }

        @Override
        public VH onCreateViewHolder(android.view.ViewGroup p, int t) {
            View v = android.view.LayoutInflater.from(p.getContext())
                    .inflate(android.R.layout.simple_list_item_2, p, false);
            return new VH(v);
        }

        @Override
        public void onBindViewHolder(VH h, int pos) {
            LocationHelper.DetectionEvent ev = items.get(pos);
            String shortHash = ev.txHash != null && ev.txHash.length() > 14
                    ? ev.txHash.substring(0, 14) + "..." : ev.txHash;
            String time = new SimpleDateFormat("dd/MM HH:mm:ss", Locale.getDefault())
                    .format(new Date(ev.timestamp));
            h.text1.setText("⛓ " + (ev.isFindWave ? "FindWave: " : "BLE: ")
                    + ev.deviceId + "  |  " + time);
            h.text1.setTextColor(0xFF00E5FF);
            h.text2.setText(shortHash + "  |  RSSI:" + ev.rssi
                    + "  |  ~" + String.format("%.1f", ev.distanceMetres) + "m");
            h.text2.setTextColor(0xFF7B61FF);

            // Tap to open in browser
            h.itemView.setOnClickListener(v -> {
                String url = "https://www.oklink.com/amoy/tx/" + ev.txHash;
                v.getContext().startActivity(
                        new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
            });
        }

        @Override public int getItemCount() { return items.size(); }

        static class VH extends RecyclerView.ViewHolder {
            TextView text1, text2;
            VH(View v) {
                super(v);
                text1 = v.findViewById(android.R.id.text1);
                text2 = v.findViewById(android.R.id.text2);
                v.setBackgroundColor(0xFF0D1420);
                v.setPadding(20, 16, 20, 16);
            }
        }
    }
}
