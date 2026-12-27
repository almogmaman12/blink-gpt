package com.blinkgpt.app;

import java.util.*;

/** Round-robin priority by oldest attempt, including failed quotes; never starve the tail of a large list. */
final class QuoteBatch {
    static List<String> take(Collection<String> candidates,Map<String,Long> lastAttempt,int max){
        if(max<=0)return new ArrayList<>();
        List<String> sorted=new ArrayList<>(new TreeSet<>(candidates));
        sorted.sort(Comparator.comparingLong((String symbol)->lastAttempt.getOrDefault(symbol,0L)).thenComparing(Comparator.naturalOrder()));
        return new ArrayList<>(sorted.subList(0,Math.min(max,sorted.size())));
    }
}
