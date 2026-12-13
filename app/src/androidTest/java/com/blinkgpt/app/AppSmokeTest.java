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
     for(String s:new String[]{"Portfolio","Holdings","Activity","Performance","AI","Tools","Tool:Watchlist","Tool:Monte Carlo","Import","Export","Plan","Research","More","Settings"}){a.screen(s);assertNotNull(a.root);assertTrue(a.root.getChildCount()>0);}
     assertEquals(0,HomeUi.selected("Holdings"));assertEquals(4,HomeUi.selected("Tool:Watchlist"));a.getPreferences(0).edit().putBoolean("hebrewUi",true).apply();a.screen("Portfolio");assertEquals("תיק",a.local("Portfolio"));
     a.getPreferences(0).edit().clear().commit();a.data=new JSONObject();
    }catch(Exception e){throw new AssertionError(e);}
   });
  }
 }
}
