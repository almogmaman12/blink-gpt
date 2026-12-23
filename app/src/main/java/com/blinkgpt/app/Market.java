package com.blinkgpt.app;

import org.json.*;
import java.net.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

final class Market {
 static String symbol(String raw){String s=raw.trim().toUpperCase(Locale.ROOT);return s.matches("[A-Z0-9][A-Z0-9.\\-]{0,19}")?s:"";}
 static JSONObject parse(String raw,String expected,long now)throws Exception{
  JSONObject chart=new JSONObject(raw).getJSONObject("chart");
  if(!chart.isNull("error"))throw new IOException("Quote provider error");
  JSONObject m=chart.getJSONArray("result").getJSONObject(0).getJSONObject("meta");
  String returned=m.getString("symbol"),currency=m.getString("currency");
  double price=m.getDouble("regularMarketPrice");long time=m.getLong("regularMarketTime");
  if(!returned.equalsIgnoreCase(expected)||!currency.matches("[A-Z]{3}")||!Double.isFinite(price)||price<=0||time<=0||time>now/1000+300)throw new IOException("Invalid quote");
  JSONObject q=new JSONObject().put("symbol",expected).put("price",price).put("currency",currency).put("quoteTime",time).put("fetchedAt",now).put("source","Yahoo Finance (unofficial)").put("session","regular").put("delay","Not guaranteed real-time");
  double previous=m.optDouble("chartPreviousClose",m.optDouble("previousClose",Double.NaN));
  if(Double.isFinite(previous)&&previous>0)q.put("previousClose",previous);
  return q;
 }
 static JSONObject fetch(String ticker)throws Exception{
  String s=symbol(ticker);if(s.isEmpty())throw new IOException("Invalid ticker");return parse(chart(s,"1d"),s,System.currentTimeMillis());
 }

 static String download(String host,String path)throws Exception{
  HttpURLConnection c=(HttpURLConnection)new URL("https://"+host+path).openConnection();
  c.setInstanceFollowRedirects(false);c.setConnectTimeout(6000);c.setReadTimeout(6000);c.setRequestProperty("Accept","application/json");c.setRequestProperty("User-Agent","Mozilla/5.0 BlinkGPT personal portfolio");
  try{int status=c.getResponseCode();if(status!=200)throw new IOException("HTTP "+status);try(InputStream in=c.getInputStream()){return new String(Statement.read(in,2*1024*1024),StandardCharsets.UTF_8);}}finally{c.disconnect();}
 }
 static String chart(String s,String range)throws Exception{
  String path="/v8/finance/chart/"+s+"?interval=1d&range="+range+"&events=div%2Csplits";
  try{return download("query1.finance.yahoo.com",path);}catch(Exception first){return download("query2.finance.yahoo.com",path);}
 }
 static JSONObject fetchFx()throws Exception{return parse(chart("USDILS=X","1d"),"USDILS=X",System.currentTimeMillis());}
 static JSONObject fetchHistory(String ticker)throws Exception{
  String s=symbol(ticker);if(s.isEmpty())throw new IOException("Invalid ticker");
  String raw=chart(s,"3mo");JSONObject quote=parse(raw,s,System.currentTimeMillis());JSONObject r=new JSONObject(raw).getJSONObject("chart").getJSONArray("result").getJSONObject(0);JSONArray ts=r.optJSONArray("timestamp"),cl=r.getJSONObject("indicators").getJSONArray("quote").getJSONObject(0).optJSONArray("close"),h=new JSONArray();
  if(ts!=null&&cl!=null)for(int i=0;i<Math.min(ts.length(),cl.length());i++){double v=cl.optDouble(i,Double.NaN);long t=ts.optLong(i,0);if(Double.isFinite(v)&&v>0&&t>0)h.put(new JSONObject().put("date",java.time.Instant.ofEpochSecond(t).atZone(java.time.ZoneId.of("America/New_York")).toLocalDate().toString()).put("value",v));}
  JSONObject events=r.optJSONObject("events");if(events!=null)quote.put("corporateActions",events);JSONObject meta=r.getJSONObject("meta");for(String k:new String[]{"exchangeName","fullExchangeName","instrumentType","longName","shortName","exchangeTimezoneName"})if(meta.has(k)&&!meta.isNull(k))quote.put(k,meta.get(k));return quote.put("history",h);
 }

 static JSONObject parseFinnhub(String raw,String s,long now)throws Exception{
  JSONObject o=new JSONObject(raw);double price=o.getDouble("c");long time=o.getLong("t");
  if(!Double.isFinite(price)||price<=0||time<=0||time>now/1000+300)throw new IOException("Invalid Finnhub quote");
  JSONObject q=new JSONObject().put("symbol",s).put("price",price).put("currency","USD").put("quoteTime",time).put("fetchedAt",now).put("source","Finnhub US quote").put("session","provider quote").put("delay","Not guaranteed real-time");
  double pc=o.optDouble("pc",Double.NaN);if(Double.isFinite(pc)&&pc>0)q.put("previousClose",pc);return q;
 }
 static JSONObject fetchWithFallback(String ticker,String token)throws Exception{
  // The shared ledger uses POLI for Bank Hapoalim on the Tel Aviv exchange.
  if("POLI".equals(symbol(ticker))){
   JSONObject q=fetch("POLI.TA");
   String currency=q.getString("currency");
   if("ILA".equals(currency)){
    q.put("price",new java.math.BigDecimal(q.getString("price")).movePointLeft(2).toPlainString());
    if(q.has("previousClose"))q.put("previousClose",new java.math.BigDecimal(q.getString("previousClose")).movePointLeft(2).toPlainString());
    q.put("currency","ILS");
   }else if(!"ILS".equals(currency))throw new IOException("Unexpected Tel Aviv quote currency");
   return q.put("providerSymbol","POLI.TA").put("symbol","POLI");
  }
  try{return fetch(ticker);}catch(Exception first){
   String s=symbol(ticker);if(token==null||token.isEmpty()||!s.matches("[A-Z]{1,5}"))throw first;
   HttpURLConnection c=(HttpURLConnection)new URL("https://finnhub.io/api/v1/quote?symbol="+s).openConnection();c.setInstanceFollowRedirects(false);c.setConnectTimeout(6000);c.setReadTimeout(6000);c.setRequestProperty("X-Finnhub-Token",token);
   try{if(c.getResponseCode()!=200)throw new IOException("Fallback unavailable");try(InputStream in=c.getInputStream()){return parseFinnhub(new String(Statement.read(in,1024*1024),StandardCharsets.UTF_8),s,System.currentTimeMillis());}}finally{c.disconnect();}
  }
 }

 static boolean fresh(JSONObject q,long now){long fetched=q.optLong("fetchedAt",0);return fetched>0&&fetched<=now&&now-fetched<300000;}
}
