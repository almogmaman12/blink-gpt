package com.blinkgpt.app;

import org.json.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;

/** Only complete, valid, dated broker snapshots. No prices or returns are fabricated. */
final class SnapshotHistory {
    static final class Point {
        final LocalDate date;final BigDecimal value;
        Point(LocalDate date,BigDecimal value){this.date=date;this.value=value;}
    }
    static final class Series {
        final String currency;final List<Point> points;
        Series(String currency,List<Point> points){this.currency=currency;this.points=points;}
        Point first(){return points.get(0);}
        Point last(){return points.get(points.size()-1);}
        BigDecimal change(){return points.size()<2?null:last().value.subtract(first().value);}
    }
    private final Map<String,TreeMap<LocalDate,BigDecimal>> byCurrency=new TreeMap<>();
    final LocalDate latest;
    final int skipped;
    SnapshotHistory(JSONArray rows) {
        int ignored=0;LocalDate end=null;
        for(int i=0;i<rows.length();i++){
            JSONObject row=rows.optJSONObject(i);
            if(row==null||row.optInt("missing",-1)!=0||row.optBoolean("partial")||row.optBoolean("mixedValuations")){ignored++;continue;}
            LocalDate date;
            try{String raw=row.optString("asOf");if(!raw.matches("\\d{4}-\\d{2}-\\d{2}"))throw new IllegalArgumentException();date=LocalDate.parse(raw);}catch(RuntimeException e){ignored++;continue;}
            JSONObject totals=row.optJSONObject("totals");boolean hasValue=false;
            for(String cc:new String[]{"USD","ILS"}){
                BigDecimal value=PortfolioSummary.num(totals,cc);if(value==null||value.signum()<0)continue;
                byCurrency.computeIfAbsent(cc,k->new TreeMap<>()).put(date,value);hasValue=true;
            }
            if(!hasValue){ignored++;continue;}
            if(end==null||date.isAfter(end))end=date;
        }
        latest=end;skipped=ignored;
    }
    List<Series> range(long days){
        List<Series> result=new ArrayList<>();if(latest==null)return result;
        LocalDate cutoff=days==Long.MAX_VALUE?LocalDate.MIN:latest.minusDays(days);
        for(var entry:byCurrency.entrySet()){
            List<Point> points=new ArrayList<>();for(var point:entry.getValue().tailMap(cutoff,true).entrySet())points.add(new Point(point.getKey(),point.getValue()));
            if(!points.isEmpty())result.add(new Series(entry.getKey(),points));
        }
        return result;
    }
}
