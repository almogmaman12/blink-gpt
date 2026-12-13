package com.blinkgpt.app;
import org.junit.Test;
import org.json.*;
import java.util.*;
import static org.junit.Assert.*;
public class PortfolioMetricsTest{
 @Test public void concentration(){assertEquals(.5,PortfolioMetrics.concentration(Map.of("AAA",50d,"BBB",50d)),1e-9);}
 @Test public void overlap()throws Exception{JSONObject a=PortfolioMetrics.fund("AAA","https://example.com","2025-01-01",.1,Map.of("TEST",10d)),b=PortfolioMetrics.fund("BBB","https://example.com","2025-01-01",.2,Map.of("TEST",8d));assertEquals(8,PortfolioMetrics.overlap(a,b),1e-9);}
 @Test public void deterministicZeroVolatility(){double[] r=PortfolioMetrics.monte(100,10,0,0,1,42);assertEquals(220,r[0],1e-6);assertEquals(220,r[2],1e-6);}
}
