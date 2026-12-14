package com.blinkgpt.app;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.json.*;
import static org.junit.Assert.*;
@RunWith(AndroidJUnit4.class)
public class AppSmokeTest{
 @Test public void launchNavigateAndImport() throws Exception {
  try(ActivityScenario<MainActivity> scenario=ActivityScenario.launch(MainActivity.class)){
   scenario.onActivity(a->{
    try{
     assertNotNull(a.root);a.data=new JSONObject("{\"holdings\":[{\"symbol\":\"TEST\",\"quantity\":\"0.5\",\"value\":20,\"cost\":15,\"currency\":\"USD\"}]}");
     a.validate(a.data);a.save();assertEquals("TEST",a.load().getJSONArray("holdings").getJSONObject(0).getString("symbol"));
     for(String s:new String[]{"Home","Portfolio","Insights","Holdings","Activity","Performance","AI","Tools","Tool:Watchlist","Tool:Monte Carlo","Import","Export","Plan","Research","More","Settings","Migration preview"}){a.screen(s);assertNotNull(a.root);assertTrue(a.root.getChildCount()>0);}
     a.setPrivacyMode(true);
     a.screen("Portfolio");
     android.widget.LinearLayout privacy=(android.widget.LinearLayout)a.root.getChildAt(0);
     assertEquals("Portfolio hidden",((android.widget.TextView)privacy.getChildAt(0)).getText().toString());
     assertTrue((a.getWindow().getAttributes().flags & android.view.WindowManager.LayoutParams.FLAG_SECURE)!=0);
     a.setPrivacyMode(false);
     assertArrayEquals(new String[]{"Home","Portfolio","Insights","Settings"},HomeUi.DEST);assertEquals(1,HomeUi.selected("Holdings"));assertEquals(2,HomeUi.selected("Research"));assertEquals(3,HomeUi.selected("Settings"));a.getPreferences(0).edit().putBoolean("hebrewUi",true).apply();a.screen("Portfolio");assertEquals("תיק",a.local("Portfolio"));
     a.getPreferences(0).edit().clear().commit();a.data=new JSONObject();
    }catch(Exception e){throw new AssertionError(e);}
   });
  }
 }

 @Test public void cloudSnapshotDoesNotInventValuation() throws Exception{
  JSONObject state=new JSONObject("{\"holdings\":null,\"transactions\":[{\"type\":\"buy\",\"symbol\":\"DEMO\",\"currency\":\"USD\",\"quantity\":\"2.5\"},{\"type\":\"buy\",\"symbol\":\"DEMO\",\"currency\":\"USD\",\"quantity\":\"1.5\"},{\"type\":\"sell\",\"symbol\":\"DEMO\",\"currency\":\"USD\",\"quantity\":\"1\"}]}");
  CloudDashboard.Snapshot snapshot=new CloudDashboard.Snapshot(state);assertTrue(snapshot.derived);assertEquals("3",snapshot.positions.getJSONObject(0).getString("quantity"));assertTrue(snapshot.totals.isEmpty());
  state.put("holdings",new JSONObject("{\"asOf\":\"2026-01-01\",\"holdings\":[{\"symbol\":\"DEMO\",\"currency\":\"USD\",\"value\":\"125.25\"},{\"symbol\":\"TEST\",\"currency\":\"ILS\",\"value\":\"400\"},{\"symbol\":\"MISS\",\"currency\":\"USD\"}]}"));
  snapshot=new CloudDashboard.Snapshot(state);assertFalse(snapshot.derived);assertEquals("125.25",snapshot.totals.get("USD").toPlainString());assertEquals("400",snapshot.totals.get("ILS").toPlainString());assertEquals(1,snapshot.missing);
 }
 @Test public void captureRedesignedScreens() throws Exception{
  try(ActivityScenario<MainActivity> scenario=ActivityScenario.launch(MainActivity.class)){
   scenario.onActivity(a->{try{a.getPreferences(0).edit().clear().commit();a.data=new JSONObject("{\"asOf\":\"2025-01-01\",\"holdings\":[{\"symbol\":\"DEMO\",\"quantity\":\"2\",\"value\":125,\"cost\":100,\"currency\":\"USD\"}],\"transactions\":[{\"date\":\"2025-01-01\",\"type\":\"buy\",\"symbol\":\"DEMO\",\"amount\":\"-100\",\"currency\":\"USD\"}]}");a.screen("Home");}catch(Exception e){throw new AssertionError(e);}});
   capture("home");
   scenario.onActivity(a->a.screen("Portfolio"));capture("portfolio");
   scenario.onActivity(a->a.screen("Insights"));capture("insights");
   scenario.onActivity(a->a.screen("AI"));capture("chatgpt");
   scenario.onActivity(a->a.screen("Import"));capture("import");
   scenario.onActivity(a->a.screen("Tools"));capture("tools");
   scenario.onActivity(a->{a.data=new JSONObject();a.getPreferences(0).edit().clear().commit();});
  }
 }
 void capture(String name)throws Exception{
  android.app.Instrumentation i=androidx.test.platform.app.InstrumentationRegistry.getInstrumentation();i.waitForIdleSync();android.graphics.Bitmap bitmap=i.getUiAutomation().takeScreenshot();assertNotNull(bitmap);
  java.io.File dir=new java.io.File(i.getTargetContext().getCacheDir(),"ui-screens");assertTrue(dir.isDirectory()||dir.mkdirs());try(java.io.FileOutputStream out=new java.io.FileOutputStream(new java.io.File(dir,name+".png"))){assertTrue(bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG,100,out));}finally{bitmap.recycle();}
 }
}
