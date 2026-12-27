package com.blinkgpt.app;

import java.math.BigDecimal;
import java.util.*;
import org.json.*;
import org.junit.Test;
import static org.junit.Assert.*;

public class ActivityLedgerTest {
    private JSONArray records() throws Exception {
        return new JSONArray("""
            [{"date":"2026-01-01","type":"deposit","currency":"USD","amount":"100"},
             {"date":"2026-02-10","type":"buy","symbol":"VTI","currency":"USD","amount":"-20.25"},
             {"date":"2026-02-10","type":"buy","symbol":"VXUS","currency":"USD","amount":"-10"},
             {"date":"2026-02-01","type":"buy","symbol":"VTI","currency":"ILS","amount":"-70"},
             {"date":"2026-02-12","type":"credit","currency":"USD","amount":null},
             {"date":"2026-02-20","type":"other","currency":"UNKNOWN","amount":"10"},
             {"date":"2026-02-30","type":"other","currency":"USD","amount":null}]
            """);
    }
    @Test public void combinesFiltersAndPreservesExactHoldingIdentity() throws Exception {
        var f=new ActivityLedger.Filter();f.month="2026-02";f.type="buy";f.currency="USD";f.query="vti 02-10";
        assertEquals(1,ActivityLedger.matching(records(),f).size());
        f.query="";assertEquals(2,ActivityLedger.matching(records(),f).size());
        assertEquals("VXUS",ActivityLedger.matching(records(),f).get(0).getString("symbol"));
        f.symbol="VTI";assertEquals(1,ActivityLedger.matching(records(),f).size());
        f.currency="ILS";assertEquals(1,ActivityLedger.matching(records(),f).size());
        assertEquals(List.of("","2026-02","2026-01"),ActivityLedger.options(records(),"month"));
    }
    @Test public void signedSumsKeepCurrenciesSeparateAndDiscloseMissingValues() throws Exception {
        var totals=new ActivityLedger.Totals(ActivityLedger.matching(records(),new ActivityLedger.Filter()));
        assertEquals(new BigDecimal("69.75"),totals.amounts.get("USD"));
        assertEquals(new BigDecimal("-70"),totals.amounts.get("ILS"));
        assertEquals(3,totals.missing);assertFalse(totals.amounts.containsKey("UNKNOWN"));
    }
    @Test public void leavesOriginalRecordsUnchanged() throws Exception {
        JSONArray source=records();String before=source.toString();
        var f=new ActivityLedger.Filter();f.query="does not exist";
        assertTrue(ActivityLedger.matching(source,f).isEmpty());assertEquals(before,source.toString());
    }
}
