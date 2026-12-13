package com.blinkgpt.app;
import java.math.*;
import java.time.*;
import java.util.*;
import org.json.*;
final class Splits {
 static BigDecimal adjust(BigDecimal q,String ticker,String date,JSONArray actions)throws Exception{
  LocalDate trade=LocalDate.parse(date);Set<String> seen=new HashSet<>();
  for(int i=0;i<actions.length();i++){JSONObject r=actions.getJSONObject(i);if(!ticker.equals(r.getString("symbol")))continue;
   LocalDate effective=LocalDate.parse(r.getString("date"));String key=ticker+"|"+effective;if(!seen.add(key))throw new IllegalArgumentException("Duplicate split");
   BigDecimal n=new BigDecimal(r.getString("numerator")),d=new BigDecimal(r.getString("denominator"));if(n.signum()<=0||d.signum()<=0||effective.isAfter(LocalDate.now()))throw new IllegalArgumentException("Invalid split");
   if(trade.isBefore(effective))q=q.multiply(n).divide(d,MathContext.DECIMAL128);
  }return q;
 }
 static void validate(JSONArray rows)throws Exception{Set<String> seen=new HashSet<>();if(rows.length()>1000)throw new IllegalArgumentException();for(int i=0;i<rows.length();i++){JSONObject r=rows.getJSONObject(i);String ticker=r.getString("symbol");if(Market.symbol(ticker).isEmpty()||!seen.add(ticker+"|"+r.getString("date")))throw new IllegalArgumentException();adjust(BigDecimal.ONE,ticker,"1900-01-01",rows);}}
}
