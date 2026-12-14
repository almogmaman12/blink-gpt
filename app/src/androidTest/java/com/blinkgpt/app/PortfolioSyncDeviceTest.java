package com.blinkgpt.app;

import android.content.Context;
import android.net.Uri;
import androidx.test.core.app.ApplicationProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public class PortfolioSyncDeviceTest {
    @Test public void generatesPrivateLinkProofAndPreservesLocalRecords() throws Exception {
        Context context = ApplicationProvider.getApplicationContext();
        var preferences = context.getSharedPreferences("portfolio-sync", Context.MODE_PRIVATE);
        preferences.edit().clear().commit();
        try {
            PortfolioSync sync = new PortfolioSync(context);
            Uri approval = sync.beginLink();
            assertEquals("https", approval.getScheme());
            assertEquals("blink-gpt-2.finenova7.chatgpt.site", approval.getHost());
            assertEquals("/link", approval.getPath());
            assertEquals(approval, sync.beginLink());
            assertNotEquals(approval, sync.restartLink());
            String challenge = approval.getQueryParameter("challenge");
            assertNotNull(challenge);
            assertEquals(43, challenge.length());
            String stored = preferences.getString("pairing", "");
            assertTrue(stored.contains("."));
            assertFalse(stored.contains(challenge));
            assertFalse(sync.linked());
            assertTrue(new PortfolioSync(context).pendingLink());
            assertNull(sync.cachedPortfolio());

            JSONObject original = new JSONObject("""
                {"transactions":[{"reference":"demo-account-reference","date":"2026-01-01",
                 "type":"deposit","amount":12.5,"currency":"USD","rawType":"private metadata"}]}""");
            JSONObject normalized = MigrationPreview.payload(original, false)
                .getJSONArray("transactions").getJSONObject(0);
            assertEquals("12.5", normalized.getString("amount"));
            assertTrue(normalized.getString("reference").startsWith("blink-v1-"));
            assertFalse(normalized.toString().contains("demo-account-reference"));
            assertFalse(normalized.has("rawType"));
            assertTrue(original.getJSONArray("transactions").getJSONObject(0).has("rawType"));
        } finally {
            preferences.edit().clear().commit();
        }
    }

    @Test public void syncsBothWaysThroughSitesAndRelayFromTheEmulator() throws Exception {
        Context context = ApplicationProvider.getApplicationContext();
        var preferences = context.getSharedPreferences("portfolio-sync", Context.MODE_PRIVATE);
        preferences.edit().clear().commit();
        try {
            PortfolioSync client = new PortfolioSync(context, "http://127.0.0.1:8787");
            String challenge = client.beginLink().getQueryParameter("challenge");
            fixture("/fixture/link", new JSONObject().put("challenge", challenge));
            client.finishLink();
            assertEquals(0, client.refreshPortfolio().getInt("revision"));

            JSONObject args = new JSONObject("""
                {"expectedRevision":0,"operation":"plan.replace","payload":
                 {"currency":"USD","monthlyBudget":"100","targets":[{"symbol":"VTI","basisPoints":10000}]}}""");
            JSONObject proposal = fixture("/fixture/tool", new JSONObject()
                .put("name", "propose_portfolio_update").put("args", args));
            assertTrue(client.refreshPortfolio().isNull("plan"));
            assertEquals(1, client.pendingProposals().getJSONArray("proposals").length());
            String planId = proposal.getString("id");
            assertEquals("plan.replace", client.proposal(planId).getJSONObject("request").getString("operation"));
            client.approveProposal(planId);
            assertEquals(0, client.pendingProposals().getJSONArray("proposals").length());
            assertEquals("100", client.refreshPortfolio().getJSONObject("plan").getString("monthlyBudget"));

            JSONObject payload = new JSONObject("""
                {"transactions":[{"reference":"emulator-roundtrip","date":"2026-01-01",
                 "type":"deposit","amount":"5","currency":"USD"}]}""");
            String importId = client.propose("transactions.import", payload, 1);
            assertEquals("transactions.import", client.proposal(importId).getJSONObject("request").getString("operation"));
            client.approveProposal(importId);
            JSONObject result = fixture("/fixture/tool", new JSONObject()
                .put("name", "get_portfolio_transactions").put("args", new JSONObject()));
            assertEquals("emulator-roundtrip", result.getJSONArray("items").getJSONObject(0).getString("reference"));
            assertEquals(2, client.refreshPortfolio().getInt("revision"));
            assertEquals(2, new PortfolioSync(context).cachedPortfolio().getInt("revision"));
            JSONObject importArgs = new JSONObject("""
                {"expectedRevision":2,"operation":"holdings.replace","payload":
                 {"asOf":"2026-01-01","source":"Emulator brokerage snapshot","holdings":
                  [{"symbol":"DEMO","currency":"USD","quantity":null,"value":"12.34"}],
                  "metrics":{"currency":"USD","dailyChange":"-0.20","dailyChangePercent":"-1.59"}}}""");
            JSONObject saved = fixture("/fixture/tool", new JSONObject()
                .put("name", "save_reviewed_portfolio_additions").put("args", importArgs));
            assertTrue(saved.getBoolean("saved"));
            assertEquals(3, saved.getInt("revision"));
            JSONObject cloud = client.refreshPortfolio();
            JSONObject position = cloud.getJSONObject("holdings").getJSONArray("holdings").getJSONObject(0);
            assertTrue(position.isNull("quantity"));
            assertEquals("12.34", position.getString("value"));
            assertEquals("-0.20", cloud.getJSONObject("holdingsMetrics").getString("dailyChange"));
            assertEquals(1, cloud.getJSONArray("transactions").length());
            assertEquals("100", cloud.getJSONObject("plan").getString("monthlyBudget"));
            assertEquals(3, new PortfolioSync(context).cachedPortfolio().getInt("revision"));
            client.revoke();
            assertFalse(client.linked());
            assertNull(client.cachedPortfolio());
        } finally {
            preferences.edit().clear().commit();
        }
    }

    private static JSONObject fixture(String path, JSONObject body) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL("http://127.0.0.1:8787" + path).openConnection();
        try {
            conn.setRequestMethod("POST");
            conn.setDoOutput(true);
            conn.setConnectTimeout(5000);
            conn.setReadTimeout(5000);
            conn.setRequestProperty("Content-Type", "application/json");
            try (var stream = conn.getOutputStream()) {
                stream.write(body.toString().getBytes(StandardCharsets.UTF_8));
            }
            assertEquals(200, conn.getResponseCode());
            if (!path.equals("/fixture/tool")) return new JSONObject();
            try (var stream = conn.getInputStream()) {
                ByteArrayOutputStream buffer = new ByteArrayOutputStream();
                byte[] data = new byte[1024];
                int size;
                while ((size = stream.read(data)) != -1) buffer.write(data, 0, size);
                return new JSONObject(new String(buffer.toByteArray(), StandardCharsets.UTF_8));
            }
        } finally {
            conn.disconnect();
        }
    }
}
