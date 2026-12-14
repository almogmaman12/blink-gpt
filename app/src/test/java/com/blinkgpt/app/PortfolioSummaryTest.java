package com.blinkgpt.app;
import org.json.*;
import org.junit.Test;
import static org.junit.Assert.*;
import java.math.*;
public class PortfolioSummaryTest {
 @Test public void reconcilesCashAndSeparatesCredits()throws Exception{
  JSONObject state=new JSONObject("{\"transactions\":[{\"date\":\"2025-01-01\",\"currency\":\"USD\",\"type\":\"deposit\",\"amount\":\"80\",\"cashBalance\":\"80\"},{\"date\":\"2025-01-02\",\"currency\":\"USD\",\"type\":\"credit\",\"amount\":\"4\",\"cashBalance\":\"84\"},{\"date\":\"2025-01-03\",\"currency\":\"USD\",\"type\":\"buy\",\"amount\":\"-70\",\"cashBalance\":\"14\"}]}");
  PortfolioSummary.Cash c=PortfolioSummary.cash(state).get("USD");assertTrue(c.complete);assertEquals(new BigDecimal("14"),c.balance);assertEquals(new BigDecimal("80"),c.netDeposits());assertEquals(new BigDecimal("4"),c.credits);assertEquals(new BigDecimal("-3"),PortfolioSummary.difference(new BigDecimal("81"),c,true));assertNull(PortfolioSummary.difference(new BigDecimal("81"),c,false));
 }
 @Test public void doesNotAssumeMissingCash()throws Exception{
  JSONObject state=new JSONObject("{\"transactions\":[{\"date\":\"2025-01-01\",\"currency\":\"USD\",\"type\":\"deposit\",\"amount\":\"80\",\"cashBalance\":\"80\"},{\"date\":\"2025-01-03\",\"currency\":\"USD\",\"type\":\"buy\",\"amount\":\"-70\"}]}");
  PortfolioSummary.Cash c=PortfolioSummary.cash(state).get("USD");assertNull(c.balance);assertFalse(c.complete);assertNull(PortfolioSummary.difference(new BigDecimal("81"),c,true));
 }
 @Test public void prefersConsistentQuoteBasis()throws Exception{
  JSONArray p=new JSONArray("[{\"symbol\":\"DEMO\",\"currency\":\"USD\",\"quantity\":\"2\",\"value\":\"15\"},{\"symbol\":\"TEST\",\"currency\":\"ILS\",\"quantity\":\"1\",\"value\":\"40\"}]");
  JSONObject q=new JSONObject("{\"DEMO\":{\"currency\":\"USD\",\"price\":\"10\",\"quoteTime\":100},\"TEST\":{\"currency\":\"USD\",\"price\":\"10\",\"quoteTime\":100}}");
  PortfolioSummary.Values v=PortfolioSummary.choose(p,q,true);assertFalse(v.market);assertEquals(new BigDecimal("15"),v.totals.get("USD"));assertEquals(new BigDecimal("40"),v.totals.get("ILS"));
  q.getJSONObject("TEST").put("currency","ILS");v=PortfolioSummary.choose(p,q,true);assertTrue(v.market);assertEquals(new BigDecimal("20"),v.totals.get("USD"));assertEquals(new BigDecimal("10"),v.totals.get("ILS"));
 }
 @Test public void rejectsUnreconciledCashAndKeepsCurrenciesSeparate()throws Exception{
  JSONObject state=new JSONObject("{\"transactions\":[{\"date\":\"2025-01-01\",\"currency\":\"USD\",\"type\":\"deposit\",\"amount\":\"80\",\"cashBalance\":\"99\"},{\"date\":\"2025-01-01\",\"currency\":\"ILS\",\"type\":\"deposit\",\"amount\":\"100\",\"cashBalance\":\"100\"}]}");
  assertFalse(PortfolioSummary.cash(state).get("USD").complete);assertTrue(PortfolioSummary.cash(state).get("ILS").complete);
 }
}
