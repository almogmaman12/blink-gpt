package com.blinkgpt.app;

import org.json.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;

/** Read-only helpers for filtering imported records, not a brokerage statement or return calculation. */
final class ActivityLedger {
    static final String ALL = "";
    static String field(JSONObject row, String key) {
        return row == null || row.isNull(key) ? "" : row.optString(key, "");
    }
    static String month(JSONObject row) {
        try { String date=field(row,"date"); if(!date.matches("\\d{4}-\\d{2}-\\d{2}"))return ""; return LocalDate.parse(date).toString().substring(0,7); }
        catch (RuntimeException e) { return ""; }
    }
    static List<String> options(JSONArray rows, String key) {
        Set<String> values = new TreeSet<>(key.equals("month") ? Comparator.<String>reverseOrder() : Comparator.<String>naturalOrder());
        for (int i=0;i<rows.length();i++) {
            JSONObject row=rows.optJSONObject(i);
            String value=key.equals("month")?month(row):field(row,key);
            if (!value.isEmpty()) values.add(value);
        }
        List<String> result=new ArrayList<>(); result.add(ALL); result.addAll(values); return result;
    }
    static final class Filter {
        String query=ALL, symbol=ALL, type=ALL, currency=ALL, month=ALL;
        int limit=50;
        boolean matches(JSONObject row) {
            if (row==null) return false;
            if (!symbol.isEmpty() && !symbol.equalsIgnoreCase(field(row,"symbol"))) return false;
            if (!type.isEmpty() && !type.equals(field(row,"type"))) return false;
            if (!currency.isEmpty() && !currency.equals(field(row,"currency"))) return false;
            if (!month.isEmpty() && !month.equals(month(row))) return false;
            for (String token:query.trim().toLowerCase(Locale.ROOT).split("\\s+")) {
                if (token.isEmpty()) continue;
                boolean matched=false;
                for (String key:new String[]{"symbol","date","type","currency","reference","rawType","amount","quantity","averagePrice","fee","cashBalance"}) {
                    if (field(row,key).toLowerCase(Locale.ROOT).contains(token)) { matched=true; break; }
                }
                if (!matched) return false;
            }
            return true;
        }
    }
    static List<JSONObject> matching(JSONArray rows, Filter filter) {
        List<JSONObject> result=new ArrayList<>();
        // Reverse insertion order before stable date sort: preserves existing same-day display order.
        for(int i=rows.length()-1;i>=0;i--) {
            JSONObject row=rows.optJSONObject(i);
            if(filter.matches(row)) result.add(row);
        }
        result.sort((left,right)->field(right,"date").compareTo(field(left,"date")));
        return result;
    }
    static final class Totals {
        final Map<String,BigDecimal> amounts=new TreeMap<>();
        int missing;
        Totals(List<JSONObject> rows) {
            for(JSONObject row:rows) {
                String currency=field(row,"currency");
                BigDecimal value=PortfolioSummary.num(row,"amount");
                if(!PortfolioSummary.known(currency)||value==null) { missing++; continue; }
                amounts.merge(currency,value,BigDecimal::add);
            }
        }
    }
}
