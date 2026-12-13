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

 static String asset(JSONObject release)throws Exception{
  JSONArray assets=release.getJSONArray("assets");String tag=release.getString("tag_name");if(!tag.matches("v\\d+\\.\\d+\\.\\d+"))throw new IOException("Invalid release");
  String expected="https://github.com/almogmaman12/blink-gpt/releases/download/"+tag+"/Blink-GPT.apk";
  for(int i=0;i<assets.length();i++){JSONObject a=assets.getJSONObject(i);if("Blink-GPT.apk".equals(a.optString("name"))&&expected.equals(a.optString("browser_download_url")))return expected;}throw new IOException("Signed APK not published");
 }
 static File download(android.content.Context c,String link)throws Exception{
  File dir=new File(c.getCacheDir(),"updates");if(!dir.isDirectory()&&!dir.mkdirs())throw new IOException();
  File temp=new File(dir,"update-download.apk"),apk=new File(dir,"Blink-GPT.apk");URL url=new URL(link);
  try{for(int i=0;i<5;i++){String host=url.getHost();if(!"https".equals(url.getProtocol())||!(host.equals("github.com")||host.equals("release-assets.githubusercontent.com")||host.equals("objects.githubusercontent.com")))throw new IOException("Unexpected download host");
   HttpURLConnection conn=(HttpURLConnection)url.openConnection();conn.setInstanceFollowRedirects(false);conn.setConnectTimeout(10000);conn.setReadTimeout(30000);
   try{int status=conn.getResponseCode();if(status>=300&&status<400){String redirect=conn.getHeaderField("Location");if(redirect==null)throw new IOException();url=new URL(url,redirect);continue;}if(status!=200)throw new IOException("Download HTTP "+status);
    try(InputStream in=conn.getInputStream();OutputStream out=new FileOutputStream(temp)){byte[] b=new byte[65536];int n;long size=0;while((n=in.read(b))!=-1){size+=n;if(size>200L*1024*1024)throw new IOException("APK too large");out.write(b,0,n);}}
    if(!verified(c,temp))throw new IOException("APK signature, package or version mismatch");if(apk.exists()&&!apk.delete())throw new IOException();if(!temp.renameTo(apk))throw new IOException();return apk;
   }finally{conn.disconnect();}
  }throw new IOException("Too many redirects");}finally{temp.delete();}
 }
 static boolean verified(android.content.Context c,File apk)throws Exception{
  android.content.pm.PackageManager pm=c.getPackageManager();
  int flags=android.os.Build.VERSION.SDK_INT>=28?android.content.pm.PackageManager.GET_SIGNING_CERTIFICATES:android.content.pm.PackageManager.GET_SIGNATURES;
  android.content.pm.PackageInfo existing=pm.getPackageInfo(c.getPackageName(),flags),incoming=pm.getPackageArchiveInfo(apk.getAbsolutePath(),flags);
  if(incoming==null||!c.getPackageName().equals(incoming.packageName)||incoming.versionCode<=existing.versionCode)return false;
  android.content.pm.Signature[] x=android.os.Build.VERSION.SDK_INT>=28?existing.signingInfo.getApkContentsSigners():existing.signatures;
  android.content.pm.Signature[] y=android.os.Build.VERSION.SDK_INT>=28?incoming.signingInfo.getApkContentsSigners():incoming.signatures;
  return x!=null&&y!=null&&x.length>0&&new java.util.HashSet<>(java.util.Arrays.asList(x)).equals(new java.util.HashSet<>(java.util.Arrays.asList(y)));
 }
}
