package com.blinkgpt.app;
import org.json.*;
import java.util.*;
final class PortfolioMetrics{
 static double concentration(Map<String,Double> values){double total=values.values().stream().mapToDouble(x->x).sum();if(total<=0)return Double.NaN;double sum=0;for(double v:values.values()){if(!Double.isFinite(v)||v<0)return Double.NaN;sum+=Math.pow(v/total,2);}return sum;}
 static JSONObject fund(String ticker,String source,String date,double fee,Map<String,Double> weights)throws Exception{
  if(Market.symbol(ticker).isEmpty()||!source.startsWith("https://")||!Double.isFinite(fee)||fee<0||fee>100)throw new IllegalArgumentException();java.time.LocalDate.parse(date);
  JSONObject w=new JSONObject();double sum=0;for(var e:weights.entrySet()){String s=Market.symbol(e.getKey());double v=e.getValue();if(s.isEmpty()||w.has(s)||!Double.isFinite(v)||v<=0)throw new IllegalArgumentException();w.put(s,v);sum+=v;}if(sum>100.00001||sum<=0)throw new IllegalArgumentException("Weight total must be at most 100");
  return new JSONObject().put("symbol",ticker).put("source",source).put("date",date).put("expenseRatioPct",fee).put("weightsPct",w).put("coveragePct",sum);
 }
 static double overlap(JSONObject a,JSONObject b){JSONObject x=a.optJSONObject("weightsPct"),y=b.optJSONObject("weightsPct");if(x==null||y==null)return Double.NaN;double sum=0;for(Iterator<String> i=x.keys();i.hasNext();){String k=i.next();sum+=Math.min(x.optDouble(k,0),y.optDouble(k,0));}return sum;}
 static double[] monte(double initial,double monthly,double mean,double volatility,int years,long seed){
  if(!Double.isFinite(initial)||!Double.isFinite(monthly)||!Double.isFinite(mean)||!Double.isFinite(volatility)||initial<0||monthly<0||mean<=-1||mean>1||volatility<0||volatility>1||years<1||years>60)throw new IllegalArgumentException();
  Random rng=new Random(seed);double[] paths=new double[2000];double sigma=volatility/Math.sqrt(12),mu=Math.log1p(mean)/12-sigma*sigma/2;
  for(int i=0;i<paths.length;i++){double value=initial;for(int j=0;j<years*12;j++)value=value*Math.exp(mu+sigma*rng.nextGaussian())+monthly;paths[i]=value;}Arrays.sort(paths);return new double[]{paths[199],paths[999],paths[1799]};
 }
 static double priceReturn(JSONArray history)throws Exception{if(history.length()<2)return Double.NaN;double first=history.getJSONObject(0).getDouble("value"),last=history.getJSONObject(history.length()-1).getDouble("value");return first>0&&last>0?last/first-1:Double.NaN;}
}
