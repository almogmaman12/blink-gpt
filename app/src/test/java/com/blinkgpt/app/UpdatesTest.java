package com.blinkgpt.app;
import org.junit.Test;
import static org.junit.Assert.*;
public class UpdatesTest {
 @Test public void versions(){assertTrue(Updates.compare("v0.10.0","0.6.0")>0);assertEquals(0,Updates.compare("v1.0.0","1.0.0"));assertTrue(Updates.compare("v0.5.1","0.6.0")<0);}
 @Test(expected=IllegalArgumentException.class) public void rejectsInvalidVersion(){Updates.compare("v1.0.0-beta","0.6.0");}
 @Test public void translations(){assertEquals("תיק",Hebrew.text("Portfolio"));assertEquals("VTI",Hebrew.text("VTI"));}
}
