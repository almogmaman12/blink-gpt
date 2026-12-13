package com.blinkgpt.app;
import java.util.*;
final class FinanceMath {
 static double future(double initial,double monthly,double annual,int years){
  if(!Double.isFinite(initial)||!Double.isFinite(monthly)||!Double.isFinite(annual)||initial<0||monthly<0||annual<=-1||years<1||years>100)throw new IllegalArgumentException("Invalid inputs");
  double r=Math.expm1(Math.log1p(annual)/12),growth=Math.pow(1+r,years*12);
  return initial*growth+monthly*(Math.abs(r)<1e-12?years*12:(growth-1)/r);
 }
 static double xirr(long[] days,double[] flows){
  if(days.length!=flows.length||days.length<2)return Double.NaN;
  boolean positive=false,negative=false;long first=days[0];for(int i=0;i<flows.length;i++){if(!Double.isFinite(flows[i])||days[i]<first)return Double.NaN;positive|=flows[i]>0;negative|=flows[i]<0;}
  if(!positive||!negative||days[days.length-1]==first)return Double.NaN;
  // Only solve conventional investor cash flows (outflows followed by a single terminal inflow).
  for(int i=0;i<flows.length-1;i++)if(flows[i]>0)return Double.NaN;
  if(flows[flows.length-1]<=0)return Double.NaN;
  double lo=-0.999999,hi=1000;double a=npv(days,flows,lo),b=npv(days,flows,hi);
  if(!Double.isFinite(a)||!Double.isFinite(b)||Math.signum(a)==Math.signum(b))return Double.NaN;
  for(int i=0;i<120;i++){double mid=(lo+hi)/2,v=npv(days,flows,mid);if(Math.signum(v)==Math.signum(a))lo=mid;else hi=mid;}
  return (lo+hi)/2;
 }
 static double npv(long[] days,double[] flows,double rate){double s=0;for(int i=0;i<flows.length;i++)s+=flows[i]/Math.pow(1+rate,(days[i]-days[0])/365.0);return s;}
 static Map<String,Double> gaps(Map<String,Double> targets,Map<String,Double> current,double budget){
  if(!Double.isFinite(budget)||budget<0)throw new IllegalArgumentException("Invalid budget");
  double sum=0,total=0;for(double v:targets.values()){if(!Double.isFinite(v)||v<0)throw new IllegalArgumentException("Invalid target");sum+=v;}
  if(Math.abs(sum-1)>0.00001)throw new IllegalArgumentException("Targets must total 100%");
  for(double v:current.values()){if(!Double.isFinite(v)||v<0)throw new IllegalArgumentException("Invalid current value");total+=v;}
  Map<String,Double> out=new TreeMap<>();double need=0;for(var e:targets.entrySet()){double gap=Math.max(0,(total+budget)*e.getValue()-current.getOrDefault(e.getKey(),0d));out.put(e.getKey(),gap);need+=gap;}
  if(need>0){for(var e:out.entrySet())e.setValue(budget*e.getValue()/need);}else for(var e:out.entrySet())e.setValue(budget*targets.get(e.getKey()));return out;
 }
}
