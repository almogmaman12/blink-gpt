package com.blinkgpt.app;
import android.graphics.drawable.GradientDrawable;
import android.content.res.ColorStateList;
import android.view.*;
import android.widget.*;
import org.json.*;
import java.util.*;
import java.math.*;
import java.text.DateFormat;
import java.time.LocalDate;

final class CloudDashboard {
 final MainActivity a; final HomeUi ui; final PortfolioSync sync; final JSONObject state;
 static final int FG=MainActivity.FG,MUTED=MainActivity.MUTED,ACCENT=MainActivity.ACCENT;
 CloudDashboard(MainActivity a){this.a=a;ui=new HomeUi(a);sync=new PortfolioSync(a);JSONObject cached=sync.linked()?sync.cachedPortfolio():null;state=cached==null?new JSONObject():cached;}
 static JSONArray array(JSONObject o,String key){JSONArray r=o==null?null:o.optJSONArray(key);return r==null?new JSONArray():r;}
 static BigDecimal number(JSONObject o,String key){try{return o==null||o.isNull(key)?null:new BigDecimal(o.optString(key));}catch(Exception e){return null;}}
 static boolean known(String c){return "USD".equals(c)||"ILS".equals(c);}
 static String money(BigDecimal n,String c){return (c.equals("USD")?"$":c.equals("ILS")?"₪":c+" ")+String.format(Locale.US,"%,.2f",n);}
 static final class Snapshot{
  final JSONArray positions;final boolean derived;final String date;final TreeMap<String,BigDecimal> totals=new TreeMap<>();int missing;
  Snapshot(JSONObject state){
   JSONObject h=state.optJSONObject("holdings");derived=h==null;date=h==null?"":h.optString("asOf");JSONArray rows=array(h,"holdings");
   if(derived){Map<String,BigDecimal> shares=new TreeMap<>();Map<String,String> currencies=new HashMap<>();Set<String> invalid=new HashSet<>();JSONArray tx=array(state,"transactions");
    for(int i=0;i<tx.length();i++){JSONObject r=tx.optJSONObject(i);if(r==null)continue;String type=r.optString("type"),symbol=r.optString("symbol"),cc=r.optString("currency");if(!type.equals("buy")&&!type.equals("sell")||symbol.isEmpty()||symbol.equals("null"))continue;BigDecimal q=number(r,"quantity");if(q==null||q.signum()<=0||!known(cc)){invalid.add(symbol);continue;}String previous=currencies.putIfAbsent(symbol,cc);if(previous!=null&&!previous.equals(cc))invalid.add(symbol);shares.merge(symbol,type.equals("sell")?q.negate():q,BigDecimal::add);}
    rows=new JSONArray();for(var e:shares.entrySet()){if(invalid.contains(e.getKey())||e.getValue().signum()<=0)continue;try{rows.put(new JSONObject().put("symbol",e.getKey()).put("quantity",e.getValue().stripTrailingZeros().toPlainString()).put("currency",currencies.get(e.getKey())));}catch(Exception ignored){}}
    missing=invalid.size();
   }
   positions=rows;for(int i=0;i<rows.length();i++){JSONObject r=rows.optJSONObject(i);BigDecimal v=number(r,"value");String c=r==null?"":r.optString("currency");if(v==null||v.signum()<0||!known(c)){missing++;continue;}totals.merge(c,v,BigDecimal::add);}
  }
 }
 void status(){
  LinearLayout row=ui.row(a.root);TextView badge=a.text(sync.linked()?"Connected · cached view":"Local portfolio",12,ACCENT,true);badge.setBackground(a.shape(0xff203a35,20));badge.setPadding(a.dp(12),a.dp(8),a.dp(12),a.dp(8));row.addView(badge,new LinearLayout.LayoutParams(0,-2,1));
  TextView action=a.text(sync.linked()?"Sync":"Link account",13,ACCENT,true);action.setMinHeight(a.dp(48));action.setGravity(Gravity.CENTER);action.setPadding(a.dp(14),0,a.dp(4),0);row.addView(action);action.setOnClickListener(v->{if(sync.linked())new SyncPage(a).refreshNow();else a.screen("Portfolio sync");});
  if(sync.linked()){long last=sync.lastSyncMillis();a.label(a.root,last>0?a.local("Last sync")+" · "+DateFormat.getDateTimeInstance(DateFormat.SHORT,DateFormat.SHORT).format(new Date(last)):a.local("Waiting for first sync"),11,MUTED,false);if(!a.portfolioSyncMessage.isEmpty())a.label(a.root,a.portfolioSyncMessage,12,0xffffce94,false);}
 }
 static BigDecimal estimate(JSONObject position,JSONObject quote){if(position==null||quote==null||!known(position.optString("currency"))||!position.optString("currency").equals(quote.optString("currency")))return null;BigDecimal qty=number(position,"quantity"),price=number(quote,"price");long t=quote.optLong("quoteTime",0);if(qty==null||price==null||qty.signum()<=0||price.signum()<=0||t<=0)return null;return qty.multiply(price);}
 void estimates(LinearLayout card,Snapshot s){
  if(s.positions.length()==0)return;
  if(!a.marketEnabled()){a.label(card,"Show indicative market prices for synced positions.",13,MUTED,false);ui.primary(card,"Enable market prices",()->new android.app.AlertDialog.Builder(a).setTitle(a.local("Enable market prices")).setMessage(a.local("Only ticker symbols are sent to the quote provider. Prices may be delayed or unavailable.")).setNegativeButton(a.local("Cancel"),null).setPositiveButton(a.local("Enable market prices"),(dialog,which)->{a.getPreferences(0).edit().putBoolean("marketEnabled",true).apply();a.requestQuotes(true);a.screen(a.tab);}).show());return;}
  TreeMap<String,BigDecimal> totals=new TreeMap<>();int count=0;long oldest=Long.MAX_VALUE;
  for(int i=0;i<s.positions.length();i++){JSONObject p=s.positions.optJSONObject(i);if(p==null)continue;JSONObject q=a.quotes.optJSONObject(Market.symbol(p.optString("symbol")));BigDecimal value=estimate(p,q);if(value==null)continue;totals.merge(p.optString("currency"),value,BigDecimal::add);oldest=Math.min(oldest,q.optLong("quoteTime"));count++;}
  ui.divider(card);a.label(card,count<s.positions.length()?"Partial market estimate":"Market estimate",14,ACCENT,true);
  if(totals.isEmpty())a.label(card,a.quoteBusy?"Refreshing…":"Market prices unavailable",15,MUTED,false);else{for(var e:totals.entrySet())a.label(card,money(e.getValue(),e.getKey()),27,FG,true);a.label(card,"Oldest quote: "+a.quoteDate(oldest),12,MUTED,false);}
  a.label(card,"Estimate only · excludes cash · quotes may be delayed",12,MUTED,false);
  a.button(card,a.quoteBusy?"Refreshing…":"Refresh prices",()->{a.requestQuotes(true);a.screen(a.tab);});
 }
 void home(){status();Snapshot s=new Snapshot(state);LinearLayout hero=a.card(a.root);GradientDrawable bg=new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{0xff224b40,0xff172c35,0xff16232e});bg.setCornerRadius(a.dp(28));bg.setStroke(a.dp(1),0xff41645a);hero.setBackground(bg);hero.setPadding(a.dp(20),a.dp(20),a.dp(20),a.dp(16));
  a.label(hero,s.missing>0?"Partial recorded value":"Recorded securities value",13,0xffbed9cf,true);
  if(s.totals.isEmpty()){a.label(hero,"—",42,FG,true);a.label(hero,s.positions.length()>0?"Positions are available. No confirmed market valuation yet.":"No holdings snapshot available",14,MUTED,false);}else for(var e:s.totals.entrySet()){TextView v=a.text(money(e.getValue(),e.getKey()),37,FG,true);v.setTextDirection(View.TEXT_DIRECTION_LTR);hero.addView(v);}
  if(!s.date.isEmpty())a.label(hero,a.local("As of")+" "+s.date,12,MUTED,false);a.label(hero,"Excludes cash · not a live quote",12,MUTED,false);
  history(hero,array(state,"holdingsHistory"));estimates(hero,s);
  LinearLayout facts=ui.row(hero);stat(facts,"Positions",s.positions.length());stat(facts,"Transactions",array(state,"transactions").length());
  if(s.derived&&s.positions.length()>0)a.label(hero,"Quantities estimated from recorded trades; verify against Blink.",12,0xffffce94,false);
  if(state.length()==0)ui.primary(hero,"Sync now",()->new SyncPage(a).refreshNow());
  LinearLayout positions=a.card(a.root);ui.section(positions,"Holdings","See all",()->a.screen("Portfolio"));positions(positions,s,4);
  plan(true);
  LinearLayout insight=a.card(a.root);ui.section(insight,"Latest insight","See all",()->a.screen("Insights"));JSONArray analyses=array(state,"analyses");JSONObject last=analyses.optJSONObject(analyses.length()-1);
  if(last==null)a.label(insight,"Your saved ChatGPT research will appear here.",14,MUTED,false);else{a.label(insight,last.optString("asOf")+" · "+a.local("Unverified analysis"),12,MUTED,false);String summary=last.optString("summary");a.label(insight,summary.length()>240?summary.substring(0,240)+"…":summary,15,FG,false);}
  LinearLayout recent=a.card(a.root);ui.section(recent,"Recent activity","See all",()->a.screen("Activity"));JSONArray tx=array(state,"transactions");if(tx.length()==0)a.label(recent,"No transactions imported yet",14,MUTED,false);for(int i:HomeUi.recentIndices(tx,3)){ui.transaction(recent,tx.optJSONObject(i));ui.divider(recent);}
 }
 void stat(LinearLayout row,String title,int value){LinearLayout c=a.column();c.setPadding(a.dp(4),a.dp(6),a.dp(4),a.dp(6));row.addView(c,new LinearLayout.LayoutParams(0,-2,1));c.addView(a.text(title,12,MUTED,false));c.addView(a.text(Integer.toString(value),23,FG,true));}
 void history(LinearLayout card,JSONArray history){if(history.length()<2)return;LinearLayout ranges=ui.row(card),chart=a.column();card.addView(chart);String[] names={"1W","1M","1Y","All"};long[] days={7,30,365,Long.MAX_VALUE};for(int i=0;i<names.length;i++){long range=days[i];TextView b=a.text(names[i],12,ACCENT,true);b.setGravity(Gravity.CENTER);b.setMinHeight(a.dp(48));ranges.addView(b,new LinearLayout.LayoutParams(0,-2,1));b.setOnClickListener(v->{for(int j=0;j<ranges.getChildCount();j++)ranges.getChildAt(j).setBackground(null);b.setBackground(a.shape(0xff29463f,12));chart.removeAllViews();String cutoff="";try{if(range!=Long.MAX_VALUE)cutoff=LocalDate.parse(history.getJSONObject(history.length()-1).optString("asOf")).minusDays(range).toString();}catch(Exception ignored){}for(String c:new String[]{"USD","ILS"}){JSONArray points=new JSONArray();for(int j=0;j<history.length();j++){JSONObject r=history.optJSONObject(j);if(r==null||r.optInt("missing",1)!=0||r.optString("asOf").compareTo(cutoff)<0)continue;BigDecimal n=number(r.optJSONObject("totals"),c);if(n!=null)points.put(new JSONObject(Collections.singletonMap("value",n.toPlainString())));}if(points.length()>1){chart.addView(new HomeUi.Sparkline(a,points),new LinearLayout.LayoutParams(-1,a.dp(105)));a.label(chart,c+" · "+a.local("Recorded snapshots, not investment return"),11,MUTED,false);}}if(chart.getChildCount()==0)a.label(chart,"Not enough complete snapshots",12,MUTED,false);});}ranges.getChildAt(names.length-1).performClick();}
 void positions(LinearLayout card,Snapshot s,int max){if(s.positions.length()==0){a.label(card,"No positions imported yet",14,MUTED,false);return;}for(int i=0;i<Math.min(max,s.positions.length());i++){JSONObject r=s.positions.optJSONObject(i);if(r==null)continue;if(i>0)ui.divider(card);ui.position(card,r,null);if(a.marketEnabled()){JSONObject q=a.quotes.optJSONObject(Market.symbol(r.optString("symbol")));BigDecimal estimated=estimate(r,q);if(estimated!=null)a.label(card,a.local("Market estimate")+" · "+money(estimated,r.optString("currency"))+" · "+a.quoteDate(q.optLong("quoteTime")),12,ACCENT,false);}BigDecimal value=number(r,"value"),cost=number(r,"cost");String c=r.optString("currency");if(value!=null&&cost!=null&&known(c)){BigDecimal gain=value.subtract(cost);a.label(card,a.local("Snapshot gain / loss")+" · "+money(gain,c),12,gain.signum()>=0?ACCENT:0xffffa6a0,false);}}if(s.derived)a.label(card,"Trade-derived quantities only",12,MUTED,false);}
 void bar(LinearLayout p,int bp){ProgressBar b=new ProgressBar(a,null,android.R.attr.progressBarStyleHorizontal);b.setMax(10000);b.setProgress(Math.max(0,Math.min(bp,10000)));b.setProgressTintList(ColorStateList.valueOf(ACCENT));p.addView(b,new LinearLayout.LayoutParams(-1,a.dp(8)));}
 void portfolio(){status();Snapshot s=new Snapshot(state);LinearLayout holdings=a.card(a.root);ui.section(holdings,"Your positions",null,null);positions(holdings,s,500);if(!s.date.isEmpty())a.label(holdings,a.local("As of")+" "+s.date,12,MUTED,false);
  LinearLayout allocation=a.card(a.root);ui.section(allocation,"Allocation",null,null);boolean shown=false;for(var total:s.totals.entrySet()){if(total.getValue().signum()<=0)continue;shown=true;a.label(allocation,total.getKey()+" · "+a.local("Recorded values"),12,MUTED,false);for(int i=0;i<s.positions.length();i++){JSONObject r=s.positions.optJSONObject(i);BigDecimal v=number(r,"value");if(r==null||v==null||v.signum()<0||!total.getKey().equals(r.optString("currency")))continue;int bp=v.multiply(BigDecimal.valueOf(10000)).divide(total.getValue(),0,RoundingMode.HALF_EVEN).intValue();a.label(allocation,r.optString("symbol")+"  "+String.format(Locale.US,"%.1f%%",bp/100d),14,FG,true);bar(allocation,bp);}}if(!shown)a.label(allocation,"Allocation requires recorded holding values.",14,MUTED,false);else if(s.missing>0)a.label(allocation,"Partial coverage",12,0xffffce94,false);
  plan(false);LinearLayout c=a.card(a.root);ui.tile(c,"chart","Transaction history","Search your saved transactions",()->a.screen("Activity"));ui.divider(c);ui.tile(c,"import","Import Blink report","Review new records before syncing",()->a.screen("Import"));
 }
 void plan(boolean compact){JSONObject plan=state.optJSONObject("plan");LinearLayout c=a.card(a.root);ui.section(c,"Monthly investment plan",compact?"See all":null,()->a.screen("Plan"));if(plan==null){a.label(c,"No shared plan saved yet. Set a plan in ChatGPT.",14,MUTED,false);return;}BigDecimal budget=number(plan,"monthlyBudget");String cc=plan.optString("currency");a.label(c,budget==null?"—":money(budget,cc)+" / "+a.local("month"),25,FG,true);JSONArray targets=array(plan,"targets");for(int i=0;i<targets.length();i++){JSONObject r=targets.optJSONObject(i);if(r==null)continue;int bp=r.optInt("basisPoints");String amount=budget==null?"":money(budget.multiply(BigDecimal.valueOf(bp,4)),cc);a.label(c,r.optString("symbol")+"   "+String.format(Locale.US,"%.2f%%",bp/100d)+"   "+amount,14,FG,false);bar(c,bp);}if(!compact)a.label(c,"Change the plan in ChatGPT. No trades are executed.",12,MUTED,false);}
 void insights(){status();if(array(state,"analyses").length()==0){LinearLayout c=a.card(a.root);a.label(c,"No saved insights yet",22,FG,true);a.label(c,"Your saved ChatGPT research will appear here.",14,MUTED,false);}new SyncPage(a).showAnalyses();}
}
