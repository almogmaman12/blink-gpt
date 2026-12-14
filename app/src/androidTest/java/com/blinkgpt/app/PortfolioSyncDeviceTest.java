package com.blinkgpt.app;

import android.content.Context;
import android.net.Uri;
import androidx.test.core.app.ApplicationProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import org.json.JSONObject;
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
}
