package com.blinkgpt.app;

import org.json.JSONObject;
import org.junit.Test;
import static org.junit.Assert.*;

public class MigrationPreviewTest {
    @Test public void identifiesReadyRowsAndReviewItemsWithoutChangingPortfolio() throws Exception {
        JSONObject portfolio = new JSONObject("""
            {"asOf":"2026-12-14","holdings":[
              {"symbol":"VTI","currency":"USD","quantity":"0.125","value":42.2},
              {"symbol":"VXUS","currency":"UNKNOWN","quantity":1}
            ],"transactions":[
              {"reference":"one","type":"buy","date":"2026-12-14","symbol":"VTI","currency":"USD","quantity":"0.125","amount":"-42.2"},
              {"reference":"two","type":"deposit","date":"2026-12-14","currency":"ILS"},
              {"reference":"two","type":"deposit","date":"2026-12-14","currency":"ILS"},
              {"type":"deposit","date":"2026-02-30","currency":"ILS"}
            ]}""");
        String original = portfolio.toString();
        MigrationPreview.Summary preview = MigrationPreview.inspect(portfolio);
        assertEquals(1, preview.readyHoldings());
        assertEquals(1, preview.readyTransactions());
        assertEquals(4, preview.issueCount());
        assertEquals("Currency needs review.", preview.issues().get(0).reason());
        assertEquals("Duplicate transaction reference.", preview.issues().get(1).reason());
        assertEquals(original, portfolio.toString());
    }

    @Test public void reportsMalformedSectionsAndUndatedHoldings() throws Exception {
        MigrationPreview.Summary preview = MigrationPreview.inspect(new JSONObject(
            "{\"holdings\":[{\"symbol\":\"VTI\",\"currency\":\"USD\",\"quantity\":1}],\"transactions\":{}}"));
        assertEquals(0, preview.readyHoldings());
        assertEquals(2, preview.issueCount());
        assertEquals("Snapshot date needs review.", preview.issues().get(0).reason());
        assertEquals(0, MigrationPreview.inspect(new JSONObject()).issueCount());
    }
}
