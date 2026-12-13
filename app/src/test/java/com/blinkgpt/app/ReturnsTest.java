package com.blinkgpt.app;
import org.junit.Test;
import static org.junit.Assert.*;
import org.json.*;
public class ReturnsTest{
 @Test public void returnsWithContribution()throws Exception{
  JSONArray rows=new JSONArray("[{\"date\":\"2025-01-01\",\"before\":0,\"after\":100},{\"date\":\"2025-07-01\",\"before\":110,\"after\":210},{\"date\":\"2026-01-01\",\"before\":231,\"after\":231}]");
  double[] r=ReturnsPage.calculate(rows);assertEquals(.21,r[1],1e-9);assertTrue(Double.isFinite(r[0]));
 }
 @Test public void fallbackQuote()throws Exception{JSONObject q=Market.parseFinnhub("{\"c\":42.25,\"t\":1759999900,\"pc\":40}","TEST",1760000000000L);assertEquals("USD",q.getString("currency"));assertEquals(42.25,q.getDouble("price"),0);}
}
