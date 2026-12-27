package com.blinkgpt.app;

import java.math.BigDecimal;
import org.json.*;
import org.junit.Test;
import static org.junit.Assert.*;

public class PlanComparisonTest {
    @Test public void weightsExcludeOtherCurrenciesAndExplicitExclusions() throws Exception {
        JSONArray rows=new JSONArray("""
            [{"symbol":"VTI","currency":"USD","value":"60"},
             {"symbol":"VXUS","currency":"USD","value":"20"},
             {"symbol":"OTHER","currency":"USD","value":"20"},
             {"symbol":"NVDA","currency":"USD","value":"900"},
             {"symbol":"VTI","currency":"ILS","value":"700"}]
            """);
        JSONObject plan=new JSONObject("""
            {"currency":"USD","targets":[{"symbol":"VTI","basisPoints":6000},{"symbol":"VXUS","basisPoints":4000}],"excluded":["NVDA"]}
            """);
        var result=PlanComparison.calculate(plan,rows,PortfolioSummary.choose(rows,null,false),true);
        assertNotNull(result);assertEquals(new BigDecimal("100"),result.total);
        assertEquals(new BigDecimal("60.00"),result.weights.get("VTI"));
        assertEquals(new BigDecimal("20.00"),result.weights.get("VXUS"));
        assertEquals(new BigDecimal("20.00"),result.otherWeight);
    }
    @Test public void missingTargetIsZeroOnlyWhenValuationIsComplete() throws Exception {
        JSONArray rows=new JSONArray("[{\"symbol\":\"VTI\",\"currency\":\"USD\",\"value\":\"20\"}]");
        JSONObject plan=new JSONObject("{\"currency\":\"USD\",\"targets\":[{\"symbol\":\"VXUS\",\"basisPoints\":10000}]}");
        var values=PortfolioSummary.choose(rows,null,false);
        assertNull(PlanComparison.calculate(plan,rows,values,false));
        var result=PlanComparison.calculate(plan,rows,values,true);
        assertEquals(new BigDecimal("0.00"),result.weights.get("VXUS"));
        rows.put(new JSONObject().put("symbol","VXUS").put("currency","USD"));
        assertNull(PlanComparison.calculate(plan,rows,PortfolioSummary.choose(rows,null,false),true));
        plan.put("excluded",new JSONArray().put("VXUS"));assertNull(PlanComparison.calculate(plan,rows,values,true));
    }
    @Test public void rejectsUnknownCurrencyAndEmptyPlanDenominator() throws Exception {
        JSONArray rows=new JSONArray("[{\"symbol\":\"VTI\",\"currency\":\"ILS\",\"value\":\"10\"}]");
        JSONObject plan=new JSONObject("{\"currency\":\"USD\",\"targets\":[{\"symbol\":\"VTI\",\"basisPoints\":10000}]}");
        assertNull(PlanComparison.calculate(plan,rows,PortfolioSummary.choose(rows,null,false),true));
        rows.put(new JSONObject().put("symbol","TEST").put("currency","UNKNOWN").put("value","10"));
        assertNull(PlanComparison.calculate(plan,rows,PortfolioSummary.choose(rows,null,false),true));
    }
}
