package com.blinkgpt.app;
import android.app.PendingIntent;
import android.appwidget.*;
import android.content.*;
import android.widget.RemoteViews;
import org.json.*;
public class PortfolioWidget extends AppWidgetProvider {
 @Override public void onUpdate(Context c,AppWidgetManager manager,int[] ids){for(int id:ids)draw(c,manager,id);}
 static void update(Context c){AppWidgetManager m=AppWidgetManager.getInstance(c);for(int id:m.getAppWidgetIds(new ComponentName(c,PortfolioWidget.class)))draw(c,m,id);}
 static void draw(Context c,AppWidgetManager m,int id){
  SharedPreferences p=c.getSharedPreferences("MainActivity",0);
  RemoteViews v=new RemoteViews(c.getPackageName(),R.layout.portfolio_widget);
  String subtitle="Open portfolio";
  if(p.getBoolean("widgetDetails",false)&&!p.getBoolean("deviceLock",false)&&!p.getBoolean("privacyMode",false)){
   try{JSONObject o=new JSONObject(p.getString("portfolio","{}"));JSONArray holdings=o.optJSONArray("holdings"),tx=o.optJSONArray("transactions");subtitle=(holdings==null?0:holdings.length())+" holdings • "+(tx==null?0:tx.length())+" transactions";}catch(Exception ignored){}
  }
  v.setTextViewText(R.id.widget_subtitle,subtitle);
  v.setOnClickPendingIntent(R.id.widget_root,PendingIntent.getActivity(c,0,new Intent(c,MainActivity.class),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT));
  m.updateAppWidget(id,v);
 }
}
