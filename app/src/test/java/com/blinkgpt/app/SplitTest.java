package com.blinkgpt.app;
import org.junit.Test;
import static org.junit.Assert.*;
import org.json.*;
import java.math.*;
public class SplitTest {
 @Test public void splitBeforeEffectiveDate()throws Exception{JSONArray rows=new JSONArray("[{\"symbol\":\"TEST\",\"date\":\"2025-06-01\",\"numerator\":\"4\",\"denominator\":\"1\"}]");Splits.validate(rows);assertEquals(0,new BigDecimal("2").compareTo(Splits.adjust(new BigDecimal("0.5"),"TEST","2025-05-01",rows)));assertEquals(0,new BigDecimal("0.5").compareTo(Splits.adjust(new BigDecimal("0.5"),"TEST","2025-06-01",rows)));}
 @Test public void approvedRelease()throws Exception{JSONObject r=new JSONObject("{\"tag_name\":\"v0.7.0\",\"assets\":[{\"name\":\"Blink-GPT.apk\",\"browser_download_url\":\"https://github.com/almogmaman12/blink-gpt/releases/download/v0.7.0/Blink-GPT.apk\"}]}");assertTrue(Updates.asset(r).endsWith("Blink-GPT.apk"));}
 @Test(expected=java.io.IOException.class) public void rejectsUntrustedDownload()throws Exception{Updates.asset(new JSONObject("{\"tag_name\":\"v0.7.0\",\"assets\":[{\"name\":\"Blink-GPT.apk\",\"browser_download_url\":\"https://example.com/file.apk\"}]}"));}
}
