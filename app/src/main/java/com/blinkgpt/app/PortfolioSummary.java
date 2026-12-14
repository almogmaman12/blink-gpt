package com.blinkgpt.app;
import java.math.*;
import java.util.*;
import org.json.*;

final class PortfolioSummary {
 static final BigDecimal ZERO=BigDecimal.ZERO;
 static BigDecimal num(JSONObject o,String key){try{return o==null||o.isNull(key)?null:new BigDecimal(o.optString(key));}catch(Exception e){return null;}}
 static boolean known(String c){return "USD".equals(c)||"ILS".equals(c);}
 static JSONArray array(JSONObject o,String key){JSONArray a=o==null?null:o.optJSONArray(key);return a==null?new JSONArray():a;}
 static final class Cash {
  BigDecimal deposits=ZERO,withdrawals=ZERO,credits=ZERO,flow=ZERO,balance;
  String date=""; boolean complete=true,hasRows;
  BigDecimal netDeposits(){return deposits.subtract(withdrawals);}
 }
 static Map<String,Cash> cash(JSONObject state){
  Map<String,Cash> out=new TreeMap<>();JSONArray rows=array(state,"transactions");boolean unknown=false;
  for(int i=0;i<rows.length();i++){JSONObject row=rows.optJSONObject(i);if(row==null){unknown=true;continue;}String c=row.optString("currency");if(!known(c)){unknown=true;continue;}Cash a=out.computeIfAbsent(c,k->new Cash());a.hasRows=true;
   String date=row.optString("date");BigDecimal amount=num(row,"amount");String type=row.optString("type");
   if(date.matches("\\d{4}-\\d{2}-\\d{2}")){if(date.compareTo(a.date)>=0){a.date=date;a.balance=num(row,"cashBalance");}}else a.complete=false;
   if(amount==null){a.complete=false;continue;}
   a.flow=a.flow.add(amount);switch(type){
    case "deposit":if(amount.signum()<0)a.complete=false;else a.deposits=a.deposits.add(amount);break;
    case "withdrawal":if(amount.signum()>0)a.complete=false;else a.withdrawals=a.withdrawals.add(amount.abs());break;
    case "credit":if(amount.signum()<0)a.complete=false;else a.credits=a.credits.add(amount);break;
    case "buy":case "sell":case "dividend":case "fee":case "tax":break;
    default:a.complete=false;
   }
  }
  for(Cash c:out.values()){if(unknown||c.balance==null||c.flow.subtract(c.balance).abs().compareTo(new BigDecimal("0.02"))>0)c.complete=false;}
  return out;
 }
 static final class Values {
  final TreeMap<String,BigDecimal> totals=new TreeMap<>();final Map<Integer,BigDecimal> rows=new HashMap<>();
  final boolean market;int missing;long oldest=Long.MAX_VALUE;
  Values(JSONArray positions,JSONObject quotes,boolean market){this.market=market;
   for(int i=0;i<positions.length();i++){JSONObject p=positions.optJSONObject(i);if(p==null){missing++;continue;}String c=p.optString("currency");BigDecimal v=null;
    if(known(c)){if(market){JSONObject q=quotes==null?null:quotes.optJSONObject(p.optString("symbol"));BigDecimal qty=num(p,"quantity"),price=num(q,"price");long time=q==null?0:q.optLong("quoteTime",0);if(q!=null&&c.equals(q.optString("currency"))&&qty!=null&&qty.signum()>0&&price!=null&&price.signum()>0&&time>0){v=qty.multiply(price);oldest=Math.min(oldest,time);}}else{v=num(p,"value");if(v!=null&&v.signum()<0)v=null;}}
    if(v==null){missing++;continue;}rows.put(i,v);totals.merge(c,v,BigDecimal::add);
   }
  }
 }
 static Values choose(JSONArray positions,JSONObject quotes,boolean enabled){Values saved=new Values(positions,quotes,false);if(!enabled)return saved;Values market=new Values(positions,quotes,true);if(market.missing==0&&!market.rows.isEmpty())return market;if(saved.missing==0&&!saved.rows.isEmpty())return saved;return market.rows.isEmpty()?saved:market;}
 static BigDecimal difference(BigDecimal account,Cash cash,boolean full){return account==null||cash==null||!full||!cash.complete?null:account.subtract(cash.netDeposits()).subtract(cash.credits);}
}
