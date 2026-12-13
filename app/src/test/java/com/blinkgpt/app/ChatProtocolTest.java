package com.blinkgpt.app;
import org.junit.Test;
import org.json.*;
import static org.junit.Assert.*;
public class ChatProtocolTest{
 @Test public void removesPrivateFields()throws Exception{JSONObject in=new JSONObject("{\"account\":\"private\",\"holdings\":[{\"symbol\":\"TEST\",\"quantity\":\"0.2\",\"accountNumber\":\"secret\"}],\"transactions\":[{\"type\":\"buy\",\"reference\":\"private-id\"}]}");JSONObject out=ChatProtocol.sanitizePortfolio(in,true);assertFalse(out.has("account"));assertFalse(out.getJSONArray("holdings").getJSONObject(0).has("accountNumber"));assertFalse(out.getJSONArray("transactions").getJSONObject(0).has("reference"));assertFalse(ChatProtocol.sanitizePortfolio(in,false).has("transactions"));}
 @Test public void analysisCannotModifyPortfolio()throws Exception{JSONObject r=ChatProtocol.response("{\"schema\":\"blink-gpt.analysis.v1\",\"summary\":\"Research note\",\"holdings\":[{\"symbol\":\"TEST\"}],\"actions\":[\"review\"]}");assertFalse(r.has("holdings"));assertEquals("unverified AI output",r.getString("reviewStatus"));}
 @Test(expected=IllegalArgumentException.class) public void rejectsBrokerImport()throws Exception{ChatProtocol.response("{\"holdings\":[]}");}
}
