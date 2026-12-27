package com.blinkgpt.app;
import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;
public class QuoteBatchTest {
    @Test public void rotatesEvenIfAllPreviouslyAttemptedQuotesFailed(){
        List<String> all=new ArrayList<>();for(int i=0;i<55;i++)all.add(String.format(Locale.ROOT,"T%02d",i));
        Map<String,Long> attempts=new HashMap<>();Set<String> seen=new HashSet<>();long seq=0;
        for(int i=0;i<3;i++){List<String> batch=QuoteBatch.take(all,attempts,25);assertEquals(25,batch.size());for(String symbol:batch){seen.add(symbol);attempts.put(symbol,++seq);}}
        assertEquals(55,seen.size());
    }
    @Test public void prefersNeverAttemptedAndDeduplicates(){assertEquals(Arrays.asList("B","C"),QuoteBatch.take(Arrays.asList("B","A","C","B"),Collections.singletonMap("A",1L),2));}
}
