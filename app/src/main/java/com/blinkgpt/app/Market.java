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
  String s=symbol(ticker);if(s.isEmpty())throw new IOException("Invalid ticker");
  URL url=new URL("https://query1.finance.yahoo.com/v8/finance/chart/"+s+"?interval=1d&range=1d");
  HttpURLConnection c=(HttpURLConnection)url.openConnection();
  c.setInstanceFollowRedirects(false);c.setConnectTimeout(7000);c.setReadTimeout(7000);c.setRequestProperty("Accept","application/json");c.setRequestProperty("User-Agent","BlinkGPT/0.3 personal portfolio");
  try{int status=c.getResponseCode();if(status!=200)throw new IOException("HTTP "+status);try(InputStream in=c.getInputStream()){return parse(new String(Statement.read(in,1024*1024),StandardCharsets.UTF_8),s,System.currentTimeMillis());}}finally{c.disconnect();}
 }
 static boolean fresh(JSONObject q,long now){long fetched=q.optLong("fetchedAt",0);return fetched>0&&fetched<=now&&now-fetched<300000;}
}
