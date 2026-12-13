package com.blinkgpt.app;
import org.junit.Test;
import static org.junit.Assert.*;
public class MarketTest {
 static final long NOW=1760000000000L;
 @Test public void parseQuote() throws Exception {
  String raw="{\"chart\":{\"error\":null,\"result\":[{\"meta\":{\"symbol\":\"TEST\",\"currency\":\"USD\",\"regularMarketPrice\":42.25,\"regularMarketTime\":1759999900,\"chartPreviousClose\":40}}]}}";
  var q=Market.parse(raw,"TEST",NOW);assertEquals(42.25,q.getDouble("price"),0);assertEquals("USD",q.getString("currency"));assertEquals(1759999900L,q.getLong("quoteTime"));assertTrue(Market.fresh(q,NOW));assertFalse(Market.fresh(q,NOW+300000));
 }
 @Test(expected=java.io.IOException.class) public void rejectsWrongTicker() throws Exception {
  Market.parse("{\"chart\":{\"error\":null,\"result\":[{\"meta\":{\"symbol\":\"WRONG\",\"currency\":\"USD\",\"regularMarketPrice\":42,\"regularMarketTime\":1759999900}}]}}","TEST",NOW);
 }
 @Test public void validatesTicker(){assertEquals("VTI",Market.symbol(" vti "));assertEquals("",Market.symbol("../foo"));assertEquals("",Market.symbol("a?x=2"));}
}
