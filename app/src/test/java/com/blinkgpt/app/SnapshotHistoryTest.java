package com.blinkgpt.app;

import java.math.BigDecimal;
import java.time.LocalDate;
import org.json.*;
import org.junit.Test;
import static org.junit.Assert.*;

public class SnapshotHistoryTest {
    @Test public void sortsDeduplicatesAndExcludesPartialAndInvalidRows()throws Exception{
        var history=new SnapshotHistory(new JSONArray("""
        [{"asOf":"2026-03-01","missing":0,"totals":{"USD":"20","ILS":"100"}},
         {"asOf":"2026-01-01","missing":0,"totals":{"USD":"10"}},
         {"asOf":"2026-02-01","missing":1,"totals":{"USD":"1000"}},
         {"asOf":"2026-01-01","missing":0,"totals":{"USD":"12"}},
         {"asOf":"2026-04-31","missing":0,"totals":{"USD":"500"}},
         {"asOf":"2026-04-01","missing":0,"partial":true,"totals":{"USD":"999"}}]
        """));
        assertEquals(3,history.skipped);assertEquals(LocalDate.of(2026,3,1),history.latest);
        var all=history.range(Long.MAX_VALUE);assertEquals(2,all.size());
        var usd=all.stream().filter(x->x.currency.equals("USD")).findFirst().get();
        assertEquals(2,usd.points.size());assertEquals(new BigDecimal("12"),usd.first().value);assertEquals(new BigDecimal("8"),usd.change());
        var ils=all.stream().filter(x->x.currency.equals("ILS")).findFirst().get();assertEquals(1,ils.points.size());assertNull(ils.change());
    }
    @Test public void rangesAreAnchoredToLatestCompleteSnapshotNotToday()throws Exception{
        var history=new SnapshotHistory(new JSONArray("""
        [{"asOf":"2025-11-01","missing":0,"totals":{"ILS":"30"}},
         {"asOf":"2025-11-30","missing":0,"totals":{"USD":"10"}},
         {"asOf":"2025-12-30","missing":0,"totals":{"USD":"0"}}]
        """));
        var month=history.range(30);assertEquals(1,month.size());assertEquals("USD",month.get(0).currency);assertEquals(2,month.get(0).points.size());assertEquals(new BigDecimal("-10"),month.get(0).change());
        assertEquals(1,history.range(7).get(0).points.size());assertNull(history.range(7).get(0).change());
    }
    @Test public void omitsUnknownAndNegativeValuesWithoutInventingZero()throws Exception{
        var history=new SnapshotHistory(new JSONArray("""
        [{"asOf":"2026-01-01","missing":0,"totals":{"USD":"-10","UNKNOWN":"30"}},
         {"asOf":"2026-01-02","missing":0,"totals":{"USD":null,"ILS":"2"}},
         {"asOf":"2026-01-03","totals":{"ILS":"999"}}]
        """));
        assertEquals(2,history.skipped);assertEquals("ILS",history.range(Long.MAX_VALUE).get(0).currency);assertEquals(new BigDecimal("2"),history.range(Long.MAX_VALUE).get(0).last().value);
    }
}
