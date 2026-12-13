package com.blinkgpt.app;
import org.junit.Test;
import static org.junit.Assert.*;
public class StatementTest {
 @Test public void quotedCsv(){var rows=Statement.csv("Symbol,Amount\r\nVTI,\"1,200.00\"\r\n\"A\"\"B\",2");assertEquals("1,200.00",rows.get(1).get(1));assertEquals("A\"B",rows.get(2).get(0));}
 @Test public void hebrew(){assertEquals("סכום",Statement.csv("תאריך;סכום\n2026-12-01;100").get(0).get(1));}
 @Test public void column(){assertEquals(26,Statement.col("AA22"));}

 @Test public void blinkFormat(){
  String sample="\uFEFFDate,Transaction Type,Symbol,Quantity,Average Price,Amount,Fee,Cash Balance\r\n2025-01-01,הפקדה ,,,,50.00,0.00,50.00\r\n2025-01-02,קנייה,TEST,0.125,80.00,-10.00,0.25,39.75\r\n2025-01-03,זיכוי כספי,,,,2.00,0.00,41.75\r\n";
  var rows=Statement.csv(sample);assertTrue(Statement.isBlink(rows));var tx=Statement.blinkRows(rows,"USD");assertEquals(3,tx.size());assertEquals("deposit",tx.get(0).get("type"));assertEquals("buy",tx.get(1).get("type"));assertEquals("-10.00",tx.get(1).get("amount"));assertEquals("0.25",tx.get(1).get("fee"));assertEquals("39.75",tx.get(1).get("cashBalance"));assertEquals("credit",tx.get(2).get("type"));assertEquals("USD",tx.get(0).get("currency"));assertEquals(tx,Statement.blinkRows(rows,"USD"));
 }
 @Test public void identicalRowsRetainOccurrences(){
  var rows=Statement.csv("Date,Transaction Type,Symbol,Quantity,Average Price,Amount,Fee,Cash Balance\n2025-01-01,זיכוי כספי,,,,1,0,2\n2025-01-01,זיכוי כספי,,,,1,0,2\n");
  var tx=Statement.blinkRows(rows,"UNKNOWN");assertEquals(2,tx.size());assertNotEquals(tx.get(0).get("reference"),tx.get(1).get("reference"));
 }
 @Test(expected=IllegalArgumentException.class) public void rejectMissingAmount(){Statement.blinkRows(Statement.csv("Date,Transaction Type,Symbol,Quantity,Average Price,Amount,Fee,Cash Balance\n2025-01-01,הפקדה,,,,,,50"),"USD");}
}
