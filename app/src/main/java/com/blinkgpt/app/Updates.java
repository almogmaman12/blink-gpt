package com.blinkgpt.app;
import java.net.*;
import java.io.*;
import org.json.*;
import java.nio.charset.StandardCharsets;
final class Updates{
 static JSONObject latest()throws Exception{
  HttpURLConnection c=(HttpURLConnection)new URL("https://api.github.com/repos/almogmaman12/blink-gpt/releases/latest").openConnection();
  c.setConnectTimeout(7000);c.setReadTimeout(7000);c.setInstanceFollowRedirects(false);c.setRequestProperty("Accept","application/vnd.github+json");c.setRequestProperty("User-Agent","BlinkGPT");
  try{int status=c.getResponseCode();if(status==404)return null;if(status!=200)throw new IOException("GitHub HTTP "+status);try(InputStream in=c.getInputStream()){return new JSONObject(new String(Statement.read(in,1024*1024),StandardCharsets.UTF_8));}}finally{c.disconnect();}
 }
 static int compare(String a,String b){
  String[] x=a.replaceFirst("^v","").split("\\."),y=b.replaceFirst("^v","").split("\\.");
  if(!a.matches("v?\\d+\\.\\d+\\.\\d+")||!b.matches("v?\\d+\\.\\d+\\.\\d+"))throw new IllegalArgumentException("Invalid release version");
  for(int i=0;i<3;i++){int cmp=Integer.compare(Integer.parseInt(x[i]),Integer.parseInt(y[i]));if(cmp!=0)return cmp;}return 0;
 }
}
