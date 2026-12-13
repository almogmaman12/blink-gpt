package com.blinkgpt.app;
import java.net.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import org.json.*;
final class CompanyResearch {
 static String request(String path,String token)throws Exception{
  if(token==null||token.trim().isEmpty())throw new IOException("Configure a Finnhub token in Settings");
  HttpURLConnection c=(HttpURLConnection)new URL("https://finnhub.io/api/v1/"+path).openConnection();
  c.setInstanceFollowRedirects(false);c.setConnectTimeout(6000);c.setReadTimeout(6000);c.setRequestProperty("X-Finnhub-Token",token);c.setRequestProperty("Accept","application/json");
  try{if(c.getResponseCode()!=200)throw new IOException("Provider unavailable or plan limit reached");try(InputStream in=c.getInputStream()){return new String(Statement.read(in,2*1024*1024),StandardCharsets.UTF_8);}}finally{c.disconnect();}
 }
 static JSONObject fetch(String ticker,String token)throws Exception{
  String s=Market.symbol(ticker);if(s.isEmpty()||!s.matches("[A-Z]{1,5}"))throw new IOException("Only simple US tickers supported");
  JSONObject result=new JSONObject().put("symbol",s).put("source","Finnhub").put("fetchedAt",System.currentTimeMillis());
  JSONArray errors=new JSONArray();
  try{JSONObject p=new JSONObject(request("stock/profile2?symbol="+s,token));if(!s.equalsIgnoreCase(p.optString("ticker")))throw new IOException();JSONObject summary=new JSONObject();for(String k:new String[]{"name","country","exchange","currency","finnhubIndustry","ipo","marketCapitalization","shareOutstanding"})if(p.has(k)&&!p.isNull(k))summary.put(k,p.get(k));result.put("profile",summary);}catch(Exception e){errors.put("Profile unavailable");}
  try{JSONObject r=new JSONObject(request("stock/metric?symbol="+s+"&metric=all",token));JSONObject all=r.getJSONObject("metric"),selected=new JSONObject();for(String k:new String[]{"peTTM","pbAnnual","52WeekHigh","52WeekLow","beta","dividendYieldIndicatedAnnual","roeTTM","epsTTM","revenueGrowthTTMYoy"})if(all.has(k)&&!all.isNull(k))selected.put(k,all.get(k));result.put("metrics",selected);}catch(Exception e){errors.put("Metrics unavailable");}
  try{LocalDate now=LocalDate.now();JSONArray raw=new JSONArray(request("company-news?symbol="+s+"&from="+now.minusDays(7)+"&to="+now,token)),news=new JSONArray();for(int i=0;i<Math.min(raw.length(),100)&&news.length()<12;i++){JSONObject row=raw.optJSONObject(i);if(row==null||row.optString("headline").isEmpty()||row.optLong("datetime")<=0)continue;String link=row.optString("url");if(!link.startsWith("https://"))continue;news.put(new JSONObject().put("headline",row.optString("headline")).put("source",row.optString("source")).put("datetime",row.optLong("datetime")).put("url",link));}result.put("news",news);}catch(Exception e){errors.put("News unavailable");}
  return result.put("errors",errors);
 }
}
