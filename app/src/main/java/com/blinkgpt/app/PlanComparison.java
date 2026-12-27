package com.blinkgpt.app;

import java.math.*;
import java.util.*;
import org.json.*;

/** Compares saved targets to observed securities weights; does not suggest orders. */
final class PlanComparison {
    final BigDecimal total;
    final Map<String,BigDecimal> weights;
    final BigDecimal otherWeight;
    private PlanComparison(BigDecimal total,Map<String,BigDecimal> weights,BigDecimal otherWeight) {
        this.total=total;this.weights=weights;this.otherWeight=otherWeight;
    }
    static PlanComparison calculate(JSONObject plan, JSONArray positions, PortfolioSummary.Values values, boolean complete) {
        if(plan==null||!complete)return null;
        String currency=plan.optString("currency");
        if(!PortfolioSummary.known(currency))return null;
        Set<String> excluded=new HashSet<>();
        JSONArray exclusions=PortfolioSummary.array(plan,"excluded"),targets=PortfolioSummary.array(plan,"targets");
        for(int i=0;i<exclusions.length();i++)excluded.add(exclusions.optString(i));
        Map<String,BigDecimal> holdings=new HashMap<>();
        Set<String> symbols=new LinkedHashSet<>();int targetTotal=0;
        for(int i=0;i<targets.length();i++){
            JSONObject row=targets.optJSONObject(i);if(row==null)return null;
            String symbol=row.optString("symbol");int bp=row.optInt("basisPoints",-1);
            if(symbol.isEmpty()||excluded.contains(symbol)||!symbols.add(symbol)||bp<0||bp>10000)return null;
            targetTotal+=bp;
        }
        if(symbols.isEmpty()||targetTotal!=10000)return null;
        BigDecimal total=BigDecimal.ZERO;
        for(int i=0;i<positions.length();i++){
            JSONObject position=positions.optJSONObject(i);if(position==null)return null;
            String c=position.optString("currency"),symbol=position.optString("symbol");
            if(excluded.contains(symbol))continue;
            if(!PortfolioSummary.known(c))return null;
            if(!currency.equals(c))continue;
            BigDecimal value=values.rows.get(i);
            if(symbol.isEmpty()||value==null||value.signum()<0)return null;
            holdings.merge(symbol,value,BigDecimal::add);total=total.add(value);
        }
        if(total.signum()<=0)return null;
        Map<String,BigDecimal> weights=new LinkedHashMap<>();BigDecimal other=total;
        for(String symbol:symbols){
            BigDecimal value=holdings.getOrDefault(symbol,BigDecimal.ZERO);
            weights.put(symbol,percent(value,total));other=other.subtract(value);
        }
        return new PlanComparison(total,weights,percent(other,total));
    }
    static BigDecimal percent(BigDecimal value,BigDecimal total) {
        return value.multiply(BigDecimal.valueOf(100)).divide(total,2,RoundingMode.HALF_UP);
    }
}
