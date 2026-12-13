package com.blinkgpt.app;
import android.app.*;
import android.content.*;
import androidx.work.*;
import org.json.*;
import java.util.*;
import java.util.concurrent.TimeUnit;

public class AlertWorker extends Worker {
 public AlertWorker(Context c,WorkerParameters p){super(c,p);}
 static final String PREF="MainActivity",WORK="blink-price-alerts";
 static void schedule(Context c,boolean on){
  WorkManager w=WorkManager.getInstance(c);
  if(!on){w.cancelUniqueWork(WORK);return;}
  Constraints constraints=new Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build();
  w.enqueueUniquePeriodicWork(WORK,ExistingPeriodicWorkPolicy.KEEP,new PeriodicWorkRequest.Builder(AlertWorker.class,30,TimeUnit.MINUTES).setConstraints(constraints).build());
 }
 static synchronized boolean notifyIfHit(Context c,String id,JSONObject q){
  SharedPreferences p=c.getSharedPreferences(PREF,0);
  if(!p.getBoolean("marketEnabled",false))return false;
  try{JSONArray rows=new JSONArray(p.getString("priceAlerts","[]"));for(int i=0;i<rows.length();i++){
   JSONObject r=rows.getJSONObject(i);
   if(!id.equals(r.optString("id"))||r.optBoolean("triggered"))continue;
   if(!r.optString("currency").equals(q.optString("currency"))||!Market.fresh(q,System.currentTimeMillis())||System.currentTimeMillis()/1000-q.optLong("quoteTime")>3*86400||q.optLong("quoteTime")<=0)continue;
   double price=q.optDouble("price",Double.NaN),target=r.optDouble("target",Double.NaN);
   if(!Double.isFinite(price)||!Double.isFinite(target)||!(r.optString("direction").equals("at or above")?price>=target:price<=target))continue;
   if(android.os.Build.VERSION.SDK_INT>=33&&c.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)!=android.content.pm.PackageManager.PERMISSION_GRANTED)return false;
   NotificationManager nm=(NotificationManager)c.getSystemService(Context.NOTIFICATION_SERVICE);
   if(!nm.areNotificationsEnabled())return false;
   nm.createNotificationChannel(new NotificationChannel("market_alerts","Market alerts",NotificationManager.IMPORTANCE_DEFAULT));
   PendingIntent open=PendingIntent.getActivity(c,0,new Intent(c,MainActivity.class),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
   nm.notify(id.hashCode(),new Notification.Builder(c,"market_alerts").setSmallIcon(android.R.drawable.ic_dialog_info).setContentTitle("Blink GPT price alert").setContentText("A saved price condition was met. Open the app to review.").setVisibility(Notification.VISIBILITY_PRIVATE).setContentIntent(open).setAutoCancel(true).build());
   r.put("triggered",true);r.put("triggerQuote",q);p.edit().putString("priceAlerts",rows.toString()).commit();return true;
  }}catch(Exception ignored){}return false;
 }
 @Override public Result doWork(){
  Context c=getApplicationContext();SharedPreferences p=c.getSharedPreferences(PREF,0);
  if(!p.getBoolean("backgroundAlerts",false)||!p.getBoolean("marketEnabled",false))return Result.success();
  try{JSONArray rows=new JSONArray(p.getString("priceAlerts","[]"));Map<String,JSONObject> quotes=new HashMap<>();
   for(int i=0;i<Math.min(rows.length(),25)&&!isStopped();i++){if(!p.getBoolean("backgroundAlerts",false)||!p.getBoolean("marketEnabled",false))break;JSONObject r=rows.getJSONObject(i);if(r.optBoolean("triggered"))continue;String s=Market.symbol(r.optString("symbol")),id=r.optString("id");if(s.isEmpty()||id.isEmpty())continue;
    try{if(!quotes.containsKey(s))quotes.put(s,Market.fetchWithFallback(s,p.getString("finnhubToken","")));notifyIfHit(c,id,quotes.get(s));}catch(Exception ignored){}
   }return Result.success();
  }catch(Exception e){return Result.failure();}
 }
}
