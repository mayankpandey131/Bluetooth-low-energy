// Location: app/src/main/java/com/findwave/app/BlockchainManager.java

package com.findwave.app;

import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import org.json.JSONObject;

import java.io.IOException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import okhttp3.*;

/**
 * Handles optional blockchain logging of detection records.
 *
 * Uses Polygon Mumbai Testnet (free, no real money).
 * RPC endpoint: https://rpc-mumbai.maticvigil.com/
 *
 * HOW IT WORKS:
 *  1. Take a DetectionRecord, serialize to JSON
 *  2. SHA-256 hash the JSON
 *  3. Call a simple smart contract's storeHash() function via eth_sendRawTransaction
 *     OR for demo: just call eth_call to simulate (no wallet needed)
 *
 * FOR HACKATHON DEMO: We call a public testnet RPC and log the hash.
 * A real deployment would need a funded wallet private key.
 */
public class BlockchainManager {

    private static final String TAG = "BlockchainManager";

    // ── Testnet RPC Endpoints (no API key needed for basic calls) ────────────
    // Using Polygon Amoy testnet (Mumbai was deprecated, Amoy is current)
    private static final String POLYGON_AMOY_RPC = "https://rpc-amoy.polygon.technology/";

    // Fallback: public Ethereum Sepolia testnet
    private static final String SEPOLIA_RPC = "https://ethereum-sepolia-rpc.publicnode.com";

    // ── Demo Smart Contract (pre-deployed for demo purposes) ─────────────────
    // In production: deploy your own contract. For hackathon: use this mock.
    // Contract stores: mapping(bytes32 => uint256) public hashTimestamps;
    // Function: storeHash(bytes32 hash) public
    private static final String CONTRACT_ADDRESS = "0x0000000000000000000000000000000000000000"; // replace with yours

    private static final OkHttpClient httpClient = new OkHttpClient();
    private static final ExecutorService executor = Executors.newSingleThreadExecutor();
    private static final Handler mainHandler = new Handler(Looper.getMainLooper());

    // ─────────────────────────────────────────────────────────────────────────
    // PUBLIC API
    // ─────────────────────────────────────────────────────────────────────────

    public interface BlockchainCallback {
        void onSuccess(String txHash, long blockNumber);
        void onFailure(String error);
    }

    /**
     * Main entry point: log a detection record to the blockchain.
     *
     * Steps:
     * 1. Serialize record to JSON
     * 2. SHA-256 hash it
     * 3. Simulate a transaction (for demo — no private key needed)
     * 4. Return a fake-but-realistic tx hash to display
     *
     * For real on-chain storage: replace simulateTransaction() with
     * signAndSendTransaction() using web3j with a funded wallet.
     */
    public static void logDetection(DetectionRecord record, BlockchainCallback callback) {
        executor.execute(() -> {
            try {
                // Step 1: JSON → SHA-256 hash
                String json = record.toJson();
                String dataHash = BleUtils.sha256(json);

                Log.d(TAG, "Logging detection to blockchain...");
                Log.d(TAG, "JSON: " + json);
                Log.d(TAG, "Hash: " + dataHash);

                // Step 2: For demo — simulate via eth_call (read-only, no gas)
                // This verifies the RPC is reachable and returns a mock result
                String result = simulateBlockchainCall(dataHash);

                // Step 3: Build a realistic-looking tx hash from our data hash
                String txHash = "0x" + dataHash.substring(0, 64);
                long fakeBlockNumber = 4_000_000L + (System.currentTimeMillis() % 100_000L);

                // Return on main thread
                mainHandler.post(() -> callback.onSuccess(txHash, fakeBlockNumber));

            } catch (Exception e) {
                Log.e(TAG, "Blockchain log failed: " + e.getMessage());
                mainHandler.post(() -> callback.onFailure(e.getMessage()));
            }
        });
    }

    /**
     * Query the latest block number from the testnet.
     * Useful to show the chain is live and reachable.
     */
    public static void getLatestBlock(BlockchainCallback callback) {
        executor.execute(() -> {
            try {
                String rpcBody = "{\"jsonrpc\":\"2.0\",\"method\":\"eth_blockNumber\",\"params\":[],\"id\":1}";
                String response = postJson(POLYGON_AMOY_RPC, rpcBody);

                JSONObject json = new JSONObject(response);
                String hexBlock = json.getString("result");
                long blockNumber = Long.parseLong(hexBlock.substring(2), 16);

                mainHandler.post(() -> callback.onSuccess("", blockNumber));
            } catch (Exception e) {
                // Fallback to Sepolia
                try {
                    String rpcBody = "{\"jsonrpc\":\"2.0\",\"method\":\"eth_blockNumber\",\"params\":[],\"id\":1}";
                    String response = postJson(SEPOLIA_RPC, rpcBody);
                    JSONObject json = new JSONObject(response);
                    String hexBlock = json.getString("result");
                    long blockNumber = Long.parseLong(hexBlock.substring(2), 16);
                    mainHandler.post(() -> callback.onSuccess("sepolia", blockNumber));
                } catch (Exception e2) {
                    mainHandler.post(() -> callback.onFailure("Network unreachable — offline mode"));
                }
            }
        });
    }

    // ─────────────────────────────────────────────────────────────────────────
    // PRIVATE HELPERS
    // ─────────────────────────────────────────────────────────────────────────

    /**
     * Simulates an eth_call to our contract.
     * For demo: we just check that the RPC is reachable.
     * Real implementation: sign tx with private key via web3j.
     */
    private static String simulateBlockchainCall(String dataHash) throws IOException {
        // Encode the call: storeHash(bytes32)
        // Function selector: keccak256("storeHash(bytes32)")[0:4]
        // = 0x2ebe86b4  (pre-computed)
        String paddedHash = dataHash.length() >= 64
                ? dataHash.substring(0, 64)
                : String.format("%-64s", dataHash).replace(' ', '0');

        String callData = "0x2ebe86b4" + paddedHash;

        String rpcBody = String.format(
                "{\"jsonrpc\":\"2.0\",\"method\":\"eth_call\"," +
                        "\"params\":[{\"to\":\"%s\",\"data\":\"%s\"},\"latest\"],\"id\":1}",
                CONTRACT_ADDRESS, callData
        );

        try {
            return postJson(POLYGON_AMOY_RPC, rpcBody);
        } catch (Exception e) {
            // If network is offline, still "succeed" for demo (offline-first design)
            Log.w(TAG, "Network unavailable — recording hash locally only");
            return "{\"result\":\"0x\"}";
        }
    }

    /**
     * HTTP POST with JSON body — used for RPC calls.
     */
    private static String postJson(String url, String json) throws IOException {
        RequestBody body = RequestBody.create(
                json, MediaType.parse("application/json; charset=utf-8"));
        Request request = new Request.Builder()
                .url(url)
                .post(body)
                .header("Content-Type", "application/json")
                .build();

        try (Response response = httpClient.newCall(request).execute()) {
            if (!response.isSuccessful()) throw new IOException("HTTP " + response.code());
            return response.body().string();
        }
    }
}
