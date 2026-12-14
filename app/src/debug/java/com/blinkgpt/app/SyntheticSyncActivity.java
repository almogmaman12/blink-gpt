package com.blinkgpt.app;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.json.JSONArray;
import org.json.JSONObject;

public final class SyntheticSyncActivity extends Activity {
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private SyntheticSyncClient client;
    private TextView status;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        int padding = (int) (24 * getResources().getDisplayMetrics().density);
        layout.setPadding(padding, padding, padding, padding);
        TextView title = new TextView(this);
        title.setTextSize(24);
        title.setText("Blink GPT synthetic sync");
        layout.addView(title);
        status = new TextView(this);
        status.setText("Synthetic records only");
        layout.addView(status);
        add(layout, "Open private approval page", () -> {
            try {
                client = new SyntheticSyncClient();
                startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(client.approvalUri().toString())));
            } catch (Exception error) {
                status.setText("Could not open device approval.");
            }
        });
        add(layout, "Finish linking", () -> submit(device -> {
            device.exchange();
            return describe(device.read());
        }));
        add(layout, "Read from relay", () -> submit(device -> describe(device.read())));
        add(layout, "Write a synthetic transaction", () -> submit(device -> describe(device.writeFixture())));
        add(layout, "Revoke this test session", () -> submit(device -> {
            device.revoke();
            return "Session revoked.";
        }));
        setContentView(layout);
    }

    private void add(LinearLayout layout, String label, Runnable action) {
        Button button = new Button(this);
        button.setText(label);
        button.setOnClickListener(view -> action.run());
        layout.addView(button);
    }

    private void submit(DeviceAction action) {
        SyntheticSyncClient device = client;
        if (device == null) {
            status.setText("Start by opening the private approval page.");
            return;
        }
        status.setText("Contacting the synthetic relay…");
        executor.submit(() -> {
            String result;
            try {
                result = action.run(device);
            } catch (IllegalStateException error) {
                result = error.getMessage();
            } catch (Exception error) {
                result = "Could not complete the sync test.";
            }
            String message = result;
            runOnUiThread(() -> {
                if (!isFinishing() && device == client) status.setText(message);
            });
        });
    }

    private static String describe(JSONObject state) throws Exception {
        StringBuilder result = new StringBuilder("Revision ").append(state.getInt("revision"));
        JSONArray transactions = state.getJSONArray("transactions");
        for (int i = 0; i < transactions.length(); i++) {
            result.append('\n').append(transactions.getJSONObject(i).getString("reference"));
        }
        return result.toString();
    }

    @Override
    protected void onDestroy() {
        executor.shutdownNow();
        super.onDestroy();
    }

    private interface DeviceAction {
        String run(SyntheticSyncClient device) throws Exception;
    }
}
