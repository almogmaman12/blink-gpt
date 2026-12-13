package com.blinkgpt.app;
import org.junit.Test;
import static org.junit.Assert.*;
public class StatementTest {
 @Test public void quotedCsv(){var rows=Statement.csv("Symbol,Amount\r\nVTI,\"1,200.00\"\r\n\"A\"\"B\",2");assertEquals("1,200.00",rows.get(1).get(1));assertEquals("A\"B",rows.get(2).get(0));}
 @Test public void hebrew(){assertEquals("סכום",Statement.csv("תאריך;סכום\n2026-12-01;100").get(0).get(1));}
 @Test public void column(){assertEquals(26,Statement.col("AA22"));}
}
