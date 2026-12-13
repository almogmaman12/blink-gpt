package com.blinkgpt.app;
import org.junit.Test;
import static org.junit.Assert.*;
import java.util.*;
public class FinanceMathTest{
 @Test public void noGrowth(){assertEquals(2500,FinanceMath.future(100,100,0,2),.00001);}
 @Test public void annualGrowth(){assertEquals(107,FinanceMath.future(100,0,.07,1),.00001);}
 @Test public void allocation(){var result=FinanceMath.gaps(Map.of("AAA",.6,"BBB",.4),Map.of("AAA",100d),100);assertEquals(20,result.get("AAA"),.00001);assertEquals(80,result.get("BBB"),.00001);}
 @Test public void irr(){assertEquals(.1,FinanceMath.xirr(new long[]{0,365},new double[]{-100,110}),.00001);}
 @Test public void ambiguousIrr(){assertTrue(Double.isNaN(FinanceMath.xirr(new long[]{0,180,365},new double[]{-100,20,110})));}
 @Test public void encryptedBackup()throws Exception{char[] pw="test-password".toCharArray();String raw=Vault.encrypt("synthetic",pw);assertEquals("synthetic",Vault.decrypt(raw,pw));try{Vault.decrypt(raw,"incorrect-password".toCharArray());fail();}catch(Exception expected){}}
}
