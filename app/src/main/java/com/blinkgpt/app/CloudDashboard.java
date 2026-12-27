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
 CloudDashboard(MainActivity a){this(a,new PortfolioSync(a),null);}
 CloudDashboard(MainActivity a,PortfolioSync sync,JSONObject suppliedState){this.a=a;ui=new HomeUi(a);this.sync=sync;JSONObject cached=suppliedState!=null?suppliedState:sync.linked()?sync.cachedPortfolio():null;state=cached==null?new JSONObject():cached;}
 static JSONArray array(JSONObject o,String key){JSONArray r=o==null?null:o.optJSONArray(key);return r==null?new JSONArray():r;}
 static BigDecimal number(JSONObject o,String key){try{return o==null||o.isNull(key)?null:new BigDecimal(o.optString(key));}catch(Exception e){return null;}}
 static boolean known(String c){return "USD".equals(c)||"ILS".equals(c);}
 static String money(BigDecimal n,String c){return (c.equals("USD")?"$":c.equals("ILS")?"₪":c+" ")+String.format(Locale.US,"%,.2f",n);}
 static final class Snapshot{
  final JSONArray positions;final boolean derived,partial,mixedValuations;final String date;int invalidPositions;final TreeMap<String,BigDecimal> totals=new TreeMap<>();int missing;
  Snapshot(JSONObject state){
   JSONObject h=state.optJSONObject("holdings");derived=h==null;partial=h!=null&&h.optBoolean("partial");mixedValuations=h!=null&&h.optBoolean("mixedValuations");date=h==null?"":h.optString("asOf");JSONArray rows=array(h,"holdings");
   if(derived){Map<String,BigDecimal> shares=new TreeMap<>();Map<String,String> currencies=new HashMap<>();Set<String> invalid=new HashSet<>();JSONArray tx=array(state,"transactions");
    for(int i=0;i<tx.length();i++){JSONObject r=tx.optJSONObject(i);if(r==null)continue;String type=r.optString("type"),symbol=r.optString("symbol"),cc=r.optString("currency");if(!type.equals("buy")&&!type.equals("sell")||symbol.isEmpty()||symbol.equals("null"))continue;BigDecimal q=number(r,"quantity");if(q==null||q.signum()<=0||!known(cc)){invalid.add(symbol);continue;}String previous=currencies.putIfAbsent(symbol,cc);if(previous!=null&&!previous.equals(cc))invalid.add(symbol);shares.merge(symbol,type.equals("sell")?q.negate():q,BigDecimal::add);}
    rows=new JSONArray();for(var e:shares.entrySet()){if(invalid.contains(e.getKey())||e.getValue().signum()<=0)continue;try{rows.put(new JSONObject().put("symbol",e.getKey()).put("quantity",e.getValue().stripTrailingZeros().toPlainString()).put("currency",currencies.get(e.getKey())));}catch(Exception ignored){}}
    missing=invalid.size();for(var e:shares.entrySet())if(e.getValue().signum()<0&&!invalid.contains(e.getKey()))missing++;
   }
   invalidPositions=missing;positions=rows;for(int i=0;i<rows.length();i++){JSONObject r=rows.optJSONObject(i);BigDecimal v=number(r,"value");String c=r==null?"":r.optString("currency");if(v==null||v.signum()<0||!known(c)){missing++;continue;}totals.merge(c,v,BigDecimal::add);}
  }
 }
 void status(){
  LinearLayout row=ui.row(a.root);TextView badge=a.text(sync.linked()?(state.length()==0?"Waiting for first sync":"Connected · cached view"):"Local portfolio",12,ACCENT,true);badge.setBackground(a.shape(0xff203a35,20));badge.setPadding(a.dp(12),a.dp(8),a.dp(12),a.dp(8));row.addView(badge,new LinearLayout.LayoutParams(0,-2,1));
  TextView action=a.text(sync.linked()?"Sync":"Link account",13,ACCENT,true);action.setMinHeight(a.dp(48));action.setGravity(Gravity.CENTER);action.setPadding(a.dp(14),0,a.dp(4),0);row.addView(action);action.setOnClickListener(v->{if(sync.linked())new SyncPage(a).refreshNow();else a.screen("Portfolio sync");});
  if(sync.linked()){long last=sync.lastSyncMillis();a.label(a.root,last>0?a.local("Last sync")+" · "+DateFormat.getDateTimeInstance(DateFormat.SHORT,DateFormat.SHORT).format(new Date(last)):a.local("Waiting for first sync"),11,MUTED,false);if(!a.portfolioSyncMessage.isEmpty())a.label(a.root,a.portfolioSyncMessage,12,0xffffce94,false);}
 }
 PortfolioSummary.Values values(Snapshot s){return PortfolioSummary.choose(s.positions,a.quotes,a.marketEnabled());}
 void quoteConsent(LinearLayout card){ui.primary(card,"Enable market prices",()->new android.app.AlertDialog.Builder(a).setTitle(a.local("Enable market prices")).setMessage(a.local("Only ticker symbols are sent to the quote provider. Prices may be delayed or unavailable.")).setNegativeButton(a.local("Cancel"),null).setPositiveButton(a.local("Enable market prices"),(dialog,which)->{a.getPreferences(0).edit().putBoolean("marketEnabled",true).apply();a.requestQuotes(true);a.screen(a.tab);}).show());}
 void amount(LinearLayout p,String label,BigDecimal value,String cc,int color){LinearLayout l=a.column();l.setPadding(a.dp(4),a.dp(8),a.dp(4),a.dp(8));p.addView(l,new LinearLayout.LayoutParams(0,-2,1));l.addView(a.text(label,12,MUTED,false));TextView n=a.text(value==null?"—":money(value,cc),20,color,true);n.setTextDirection(View.TEXT_DIRECTION_LTR);l.addView(n);}
 void home(){
  status();Snapshot s=new Snapshot(state);PortfolioSummary.Values v=values(s);Map<String,PortfolioSummary.Cash> cash=PortfolioSummary.cash(state);
  LinearLayout hero=a.card(a.root);GradientDrawable bg=new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{0xff224b40,0xff172c35,0xff16232e});bg.setCornerRadius(a.dp(28));bg.setStroke(a.dp(1),0xff41645a);hero.setBackground(bg);hero.setPadding(a.dp(18),a.dp(14),a.dp(18),a.dp(14));
  boolean full=v.missing==0&&s.invalidPositions==0&&!s.partial&&(v.market||!s.mixedValuations);Set<String> currencies=new TreeSet<>(v.totals.keySet());currencies.addAll(cash.keySet());
  if(currencies.isEmpty()){a.label(hero,"Portfolio value",14,MUTED,true);a.label(hero,state.length()==0?"Waiting for first sync":"No valuation available",23,FG,true);if(state.length()==0)ui.primary(hero,"Sync now",()->new SyncPage(a).refreshNow());}
  for(String cc:currencies){BigDecimal stocks=v.totals.get(cc);PortfolioSummary.Cash c=cash.get(cc);BigDecimal balance=c==null?null:c.balance;
   // Only combine dated recorded holdings and cash if the dates match; market estimates use the latest reported cash.
   boolean canCombine=stocks!=null&&balance!=null&&(v.market||(!s.partial&&!s.mixedValuations&&s.date.equals(c.date)));BigDecimal account=canCombine?stocks.add(balance):null;
   boolean cashOnly=s.positions.length()==0&&s.invalidPositions==0&&c!=null&&balance!=null&&array(state,"transactions").length()>0;
   // Empty confirmed holdings may be old; don't assume a cash-only account unless the dated snapshot agrees.
   if(cashOnly&&!s.derived&&!s.partial&&s.date.equals(c.date))account=balance;
   String label=account!=null?(full?"Estimated portfolio value":"Partial portfolio estimate"):stocks!=null?(full?"Securities value":"Partial securities value"):"Latest reported cash";
   a.label(hero,label,13,0xffbed9cf,true);
   BigDecimal shown=account!=null?account:stocks!=null?stocks:balance;
   if(shown!=null){TextView n=a.text(money(shown,cc),38,FG,true);n.setTextDirection(View.TEXT_DIRECTION_LTR);hero.addView(n);}else a.label(hero,"No valuation available",23,FG,true);
   if(account!=null)a.label(hero,a.local("Includes latest reported cash")+" · "+c.date,12,MUTED,false);else if(stocks!=null)a.label(hero,"Cash not included",12,MUTED,false);
   if(c!=null){LinearLayout first=ui.row(hero);amount(first,"Personal net deposits",c.netDeposits(),cc,FG);amount(first,"Latest cash",balance,cc,FG);
    LinearLayout second=ui.row(hero);amount(second,"Credits received",c.credits,cc,FG);
    BigDecimal difference=PortfolioSummary.difference(account,c,full&&v.market);
    if(difference!=null)amount(second,"Estimated gain / loss",difference,cc,difference.signum()>=0?ACCENT:0xffffa6a0);
    if(difference!=null)a.label(hero,"After deposits and credits · not a rate of return",11,MUTED,false);
   }
  }
  if(v.market&&v.oldest!=Long.MAX_VALUE)a.label(hero,a.local("Prices as of")+" · "+a.quoteDate(v.oldest),11,MUTED,false);
  else if(!s.partial&&!s.mixedValuations&&!s.date.isEmpty()&&!v.rows.isEmpty())a.label(hero,a.local("As of")+" · "+s.date,11,MUTED,false);
  if(s.derived&&s.positions.length()>0)a.label(hero,"Based on saved trades and available prices",11,MUTED,false);
  if(s.partial||s.mixedValuations)a.label(hero,"Based on incomplete or differently dated holdings",12,MUTED,false);
  if((v.missing>0||s.invalidPositions>0)&&s.positions.length()>0)a.label(hero,"Some positions have no matching valuation",12,0xffffce94,false);
  brokerageChanges(hero);
  if(a.marketEnabled()&&s.positions.length()>0&&!v.market)a.label(hero,a.local("Market prices unavailable or incomplete. Showing recorded values."),12,0xffffce94,false);
  if(a.marketEnabled()&&!a.quoteErrors.isEmpty())a.label(hero,a.local("Some prices could not be refreshed."),12,0xffffce94,false);
  if(!a.marketEnabled()&&s.positions.length()>0)quoteConsent(hero);
  else if(a.marketEnabled()&&s.positions.length()>0){TextView refresh=a.text(a.quoteBusy?"Refreshing…":"Refresh prices",13,ACCENT,true);refresh.setMinHeight(a.dp(48));refresh.setGravity(Gravity.CENTER);hero.addView(refresh);refresh.setOnClickListener(x->{a.requestQuotes(true);a.screen(a.tab);});}
  history(hero,array(state,"holdingsHistory"));
  LinearLayout positions=a.card(a.root);ui.section(positions,"Holdings","See all",()->a.screen("Portfolio"));positions(positions,s,4);
  if(state.optJSONObject("plan")!=null)plan(true);
  JSONArray tx=array(state,"transactions");
  if(tx.length()>0){LinearLayout recent=a.card(a.root);ui.section(recent,"Recent activity","See all",()->a.openActivity("",""));for(int index:HomeUi.recentIndices(tx,3)){JSONObject row=tx.optJSONObject(index);if(row!=null){ui.transaction(recent,row);ui.divider(recent);}}}
  if(s.positions.length()>0){LinearLayout review=a.card(a.root);ui.tile(review,"search","Data quality","Review valuation and quote coverage",()->a.screen("Data quality"));}
  JSONArray analyses=array(state,"analyses");JSONObject last=analyses.optJSONObject(analyses.length()-1);
  if(last!=null){LinearLayout insight=a.card(a.root);ui.section(insight,"Latest insight","See all",()->a.screen("Insights"));a.label(insight,last.optString("asOf")+" · "+a.local("Unverified analysis"),12,MUTED,false);String summary=last.optString("summary");a.label(insight,summary.length()>240?summary.substring(0,240)+"…":summary,15,FG,false);}
 }
 void brokerageChanges(LinearLayout card){
  JSONObject recorded=state.optJSONObject("holdingsMetrics");
  if(recorded==null||!known(recorded.optString("currency")))return;
  String currency=recorded.optString("currency");
  BigDecimal daily=number(recorded,"dailyChange"), dailyPercent=number(recorded,"dailyChangePercent");
  BigDecimal since=number(recorded,"sincePurchaseChange"), sincePercent=number(recorded,"sincePurchasePercent");
  if(daily==null&&dailyPercent==null&&since==null&&sincePercent==null)return;
  ui.divider(card);
  a.label(card,a.local("Reported by broker")+" · "+recorded.optString("asOf"),12,MUTED,true);
  reportedChange(card,"Daily change",daily,dailyPercent,currency);
  reportedChange(card,"Change since purchase",since,sincePercent,currency);
 }
 void reportedChange(LinearLayout card,String title,BigDecimal value,BigDecimal percent,String currency){
  if(value==null&&percent==null)return;
  String amount=value==null?"":money(value,currency);
  String pct=percent==null?"":percent.stripTrailingZeros().toPlainString()+"%";
  String detail=amount.isEmpty()?pct:pct.isEmpty()?amount:amount+" ("+pct+")";
  LinearLayout line=ui.row(card);
  line.addView(a.text(title,13,MUTED,false),new LinearLayout.LayoutParams(0,-2,1));
  BigDecimal sign=value!=null?value:percent;
  TextView figure=a.text(detail,13,sign.signum()<0?0xffffa6a0:ACCENT,true);
  figure.setTextDirection(View.TEXT_DIRECTION_LTR);line.addView(figure);
 }
 void stat(LinearLayout row,String title,int value){LinearLayout c=a.column();c.setPadding(a.dp(4),a.dp(6),a.dp(4),a.dp(6));row.addView(c,new LinearLayout.LayoutParams(0,-2,1));c.addView(a.text(title,12,MUTED,false));c.addView(a.text(Integer.toString(value),23,FG,true));}
 void history(LinearLayout card,JSONArray history){if(history.length()<2)return;LinearLayout ranges=ui.row(card),chart=a.column();card.addView(chart);String[] names={"1W","1M","1Y","All"};long[] days={7,30,365,Long.MAX_VALUE};for(int i=0;i<names.length;i++){long range=days[i];TextView b=a.text(names[i],12,ACCENT,true);b.setGravity(Gravity.CENTER);b.setMinHeight(a.dp(48));ranges.addView(b,new LinearLayout.LayoutParams(0,-2,1));b.setOnClickListener(v->{for(int j=0;j<ranges.getChildCount();j++)ranges.getChildAt(j).setBackground(null);b.setBackground(a.shape(0xff29463f,12));chart.removeAllViews();String cutoff="";try{if(range!=Long.MAX_VALUE)cutoff=LocalDate.parse(history.getJSONObject(history.length()-1).optString("asOf")).minusDays(range).toString();}catch(Exception ignored){}for(String c:new String[]{"USD","ILS"}){JSONArray points=new JSONArray();for(int j=0;j<history.length();j++){JSONObject r=history.optJSONObject(j);if(r==null||r.optInt("missing",1)!=0||r.optString("asOf").compareTo(cutoff)<0)continue;BigDecimal n=number(r.optJSONObject("totals"),c);if(n!=null)points.put(new JSONObject(Collections.singletonMap("value",n.toPlainString())));}if(points.length()>1){chart.addView(new HomeUi.Sparkline(a,points),new LinearLayout.LayoutParams(-1,a.dp(105)));a.label(chart,c+" · "+a.local("Recorded snapshots, not investment return"),11,MUTED,false);}}if(chart.getChildCount()==0)a.label(chart,"Not enough complete snapshots",12,MUTED,false);});}ranges.getChildAt(names.length-1).performClick();}
 void positions(LinearLayout card,Snapshot s,int max){
  PortfolioSummary.Values v=values(s);
  if(s.positions.length()==0){a.label(card,"No positions imported yet",14,MUTED,false);return;}
  for(int i=0;i<Math.min(max,s.positions.length());i++){
   JSONObject r=s.positions.optJSONObject(i);if(r==null)continue;if(i>0)ui.divider(card);
   LinearLayout item=a.column();item.setMinimumHeight(a.dp(56));item.setPadding(0,a.dp(5),0,a.dp(5));card.addView(item);
   JSONObject q=null;BigDecimal value=v.rows.get(i);
   if(v.market||value==null)try{q=new JSONObject().put("estimatedValue",value==null?JSONObject.NULL:value.toPlainString()).put("currency",r.optString("currency"));}catch(Exception ignored){}
   ui.position(item,r,q);String asOf=r.optString("valueAsOf",s.date);
   if(!v.market&&value!=null&&!asOf.isEmpty()){String source=r.optString("valueSource","");a.label(item,a.local("Recorded value")+" · "+asOf+(source.isEmpty()?"":" · "+source),11,MUTED,false);}
   BigDecimal cost=number(r,"cost");String c=r.optString("currency"),symbol=r.optString("symbol");
   if(value!=null&&cost!=null&&known(c)){BigDecimal gain=value.subtract(cost);a.label(item,a.local("Estimated holding gain / loss")+" · "+money(gain,c),12,gain.signum()>=0?ACCENT:0xffffa6a0,false);}
   if(!symbol.isEmpty()){
    item.setBackgroundResource(android.R.drawable.list_selector_background);item.setFocusable(true);
    item.setContentDescription(symbol+" · "+displayAmount(value,c)+" · "+a.local("Holding details"));item.setOnClickListener(view->a.openHolding(symbol,c));
    a.label(item,"View details",11,ACCENT,true);
   }
  }
 }
 void detailLine(LinearLayout card,String label,String value){
  LinearLayout line=ui.row(card);line.setPadding(0,a.dp(5),0,a.dp(5));
  line.addView(a.text(label,13,MUTED,false),new LinearLayout.LayoutParams(0,-2,1));
  TextView text=a.text(value,14,FG,true);text.setTextDirection(View.TEXT_DIRECTION_LTR);text.setGravity(Gravity.END);
  line.addView(text,new LinearLayout.LayoutParams(0,-2,1));
 }
 String displayAmount(BigDecimal value,String cc){return value==null?"—":money(value,cc);}
 String sourceDate(JSONObject row,String field,Snapshot s){
  String date=row.optString(field+"AsOf",s.date);String source=row.optString(field+"Source","");
  return (date.isEmpty()?a.local("Date not recorded"):date)+(source.isEmpty()?"":" · "+source);
 }
 String quoteStatus(JSONObject row,JSONObject quote){
  if(!a.marketEnabled())return "Market prices disabled";
  if(quote==null||number(quote,"price")==null||number(quote,"price").signum()<=0||quote.optLong("quoteTime",0)<=0)return "No matching quote";
  if(!known(row.optString("currency"))||!row.optString("currency").equals(quote.optString("currency")))return "Quote currency differs";
  BigDecimal qty=number(row,"quantity");if(qty==null||qty.signum()<=0)return "Quantity unavailable for valuation";
  if(a.quoteErrors.containsKey(row.optString("symbol")))return "Refresh failed; retained previous quote.";
  return Market.fresh(quote,System.currentTimeMillis())?"Recently fetched quote":"Cached quote";
 }
 void holdingDetails(String symbol,String cc){
  status();Snapshot s=new Snapshot(state);PortfolioSummary.Values basis=values(s);int index=-1;
  for(int i=0;i<s.positions.length();i++){
   JSONObject r=s.positions.optJSONObject(i);
   if(r!=null&&symbol.equals(r.optString("symbol"))&&cc.equals(r.optString("currency"))){index=i;break;}
  }
  if(index<0){LinearLayout empty=a.card(a.root);a.label(empty,"Position no longer available",20,FG,true);a.button(empty,"Portfolio",()->a.screen("Portfolio"));return;}
  JSONObject row=s.positions.optJSONObject(index),quote=a.quotes.optJSONObject(symbol);BigDecimal value=basis.rows.get(index),cost=number(row,"cost"),qty=number(row,"quantity");
  LinearLayout headline=a.card(a.root);a.label(headline,symbol,30,FG,true);a.label(headline,cc+" · "+a.local(basis.market?"Market estimate":"Recorded value"),13,MUTED,false);
  a.label(headline,displayAmount(value,cc),32,ACCENT,true);
  if(s.derived)a.label(headline,"Quantity estimated from imported trades",12,0xffffce94,false);
  if(s.partial||s.mixedValuations)a.label(headline,"Based on incomplete or differently dated holdings",12,0xffffce94,false);
  if(value!=null&&!basis.market)a.label(headline,sourceDate(row,"value",s),12,MUTED,false);
  if(value!=null&&basis.market&&quote!=null)a.label(headline,a.local("Prices as of")+" · "+a.quoteDate(quote.optLong("quoteTime",0)),12,MUTED,false);
  LinearLayout details=a.card(a.root);ui.section(details,"Position breakdown",null,null);
  detailLine(details,"Shares",qty==null?"—":qty.stripTrailingZeros().toPlainString());if(qty!=null&&!s.derived)a.label(details,sourceDate(row,"quantity",s),11,MUTED,false);
  detailLine(details,"Recorded cost",displayAmount(cost,cc));if(cost!=null)a.label(details,sourceDate(row,"cost",s),11,MUTED,false);
  if(value!=null&&cost!=null&&known(cc)){
   BigDecimal gain=value.subtract(cost);detailLine(details,"Estimated holding gain / loss",money(gain,cc));
   if(cost.signum()>0)detailLine(details,"Compared with recorded cost",PlanComparison.percent(gain,cost).toPlainString()+"%");
   a.label(details,"Cost comparison only; excludes fees or dividends not reflected in recorded cost.",12,MUTED,false);
  }
  BigDecimal total=basis.totals.get(cc);
  if(value!=null&&total!=null&&total.signum()>0){
   BigDecimal weight=PlanComparison.percent(value,total);detailLine(details,"Share of valued securities",weight.toPlainString()+"%");bar(details,weight.movePointRight(2).intValue());
   a.label(details,cc+" · "+a.local("Excludes cash and other currencies"),12,MUTED,false);
   if(basis.missing>0||s.invalidPositions>0||s.partial||s.mixedValuations||s.derived)a.label(details,"Partial coverage",12,0xffffce94,false);
  }
  LinearLayout prices=a.card(a.root);ui.section(prices,"Market price",null,null);a.label(prices,quoteStatus(row,quote),14,MUTED,true);
  if(a.marketEnabled()&&quote!=null&&known(cc)&&cc.equals(quote.optString("currency"))&&quote.optLong("quoteTime",0)>0&&number(quote,"price")!=null&&number(quote,"price").signum()>0){
   detailLine(prices,"Price per share",money(number(quote,"price"),cc));
   a.label(prices,a.local("Prices as of")+" · "+a.quoteDate(quote.optLong("quoteTime",0)),12,MUTED,false);
   long fetched=quote.optLong("fetchedAt",0);if(fetched>0)a.label(prices,a.local("Fetched at")+" · "+DateFormat.getDateTimeInstance().format(new Date(fetched)),12,MUTED,false);
   a.label(prices,quote.optString("source")+" · "+a.local("Not guaranteed real-time"),12,MUTED,false);
   if(!basis.market)a.label(prices,"Quote is separate from the displayed recorded valuation.",12,MUTED,false);
  }
  if(a.marketEnabled())a.button(prices,a.quoteBusy?"Refreshing…":"Refresh prices",()->{a.requestQuotes(true);a.screen(a.tab);});else quoteConsent(prices);
  LinearLayout activity=a.card(a.root);ui.tile(activity,"chart","Transaction history","Filter saved transactions for this holding",()->a.openActivity(symbol,cc));
 }
 void dataQuality(){
  status();Snapshot s=new Snapshot(state);PortfolioSummary.Values v=values(s);
  LinearLayout card=a.card(a.root);ui.section(card,"Data quality",null,null);
  if(state.length()==0){a.label(card,"Waiting for first sync",14,MUTED,false);return;}
  detailLine(card,"Shared revision",state.optString("revision","—"));
  detailLine(card,"Positions",Integer.toString(s.positions.length()));
  detailLine(card,"Valued positions",v.rows.size()+" / "+s.positions.length());
  detailLine(card,"Valuation basis",a.local(v.market?"Market estimate":"Recorded values"));
  detailLine(card,"Missing valuations",Integer.toString(v.missing+s.invalidPositions));
  if(!s.date.isEmpty())detailLine(card,"Recorded snapshot date",s.date);
  if(s.derived)a.label(card,"Quantity estimated from imported trades",13,0xffffce94,false);
  if(s.partial||s.mixedValuations)a.label(card,"Based on incomplete or differently dated holdings",13,0xffffce94,false);
  if(s.invalidPositions>0)a.label(card,"Some inconsistent positions were omitted. Review data quality.",13,0xffffce94,false);
  LinearLayout prices=a.card(a.root);ui.section(prices,"Quote coverage",null,null);
  if(s.positions.length()==0)a.label(prices,"No positions imported yet",14,MUTED,false);
  else if(!a.marketEnabled())quoteConsent(prices);
  for(int i=0;i<s.positions.length();i++){
   JSONObject r=s.positions.optJSONObject(i);if(r==null)continue;String symbol=r.optString("symbol"),cc=r.optString("currency");
   JSONObject quote=a.quotes.optJSONObject(symbol);if(i>0)ui.divider(prices);
   a.label(prices,symbol+" · "+cc,15,FG,true);a.label(prices,quoteStatus(r,quote),13,MUTED,false);
   if(a.marketEnabled()&&quote!=null&&cc.equals(quote.optString("currency"))&&quote.optLong("quoteTime",0)>0)a.label(prices,a.local("Prices as of")+" · "+a.quoteDate(quote.optLong("quoteTime",0)),11,MUTED,false);
   if(v.rows.get(i)==null)a.label(prices,"No valuation available",12,0xffffce94,false);
  }
  if(a.marketEnabled()&&s.positions.length()>0)a.button(prices,a.quoteBusy?"Refreshing…":"Refresh prices",()->{a.requestQuotes(true);a.screen(a.tab);});
 }
 void bar(LinearLayout p,int bp){ProgressBar b=new ProgressBar(a,null,android.R.attr.progressBarStyleHorizontal);b.setMax(10000);b.setProgress(Math.max(0,Math.min(bp,10000)));b.setProgressTintList(ColorStateList.valueOf(ACCENT));p.addView(b,new LinearLayout.LayoutParams(-1,a.dp(8)));}
 void portfolio(){status();Snapshot s=new Snapshot(state);PortfolioSummary.Values v=values(s);
  LinearLayout holdings=a.card(a.root);ui.section(holdings,"Your positions",null,null);positions(holdings,s,500);
  if(!v.totals.isEmpty()){LinearLayout allocation=a.card(a.root);ui.section(allocation,"Allocation",null,null);for(var total:v.totals.entrySet()){if(total.getValue().signum()<=0)continue;a.label(allocation,total.getKey()+" · "+a.local(v.market?"Market estimate":"Recorded values"),12,MUTED,false);for(int i=0;i<s.positions.length();i++){JSONObject r=s.positions.optJSONObject(i);BigDecimal n=v.rows.get(i);if(r==null||n==null||!total.getKey().equals(r.optString("currency")))continue;int bp=n.multiply(BigDecimal.valueOf(10000)).divide(total.getValue(),0,RoundingMode.HALF_EVEN).intValue();a.label(allocation,r.optString("symbol")+"  "+String.format(Locale.US,"%.1f%%",bp/100d),14,FG,true);bar(allocation,bp);}}if(v.missing>0||s.invalidPositions>0)a.label(allocation,"Partial coverage",12,0xffffce94,false);}
  LinearLayout actions=a.card(a.root);ui.tile(actions,"chart","Transaction history","Search your saved transactions",()->a.openActivity("",""));ui.divider(actions);ui.tile(actions,"search","Data quality","Review valuation and quote coverage",()->a.screen("Data quality"));ui.divider(actions);ui.tile(actions,"plan","Monthly investment plan","View your saved contribution plan",()->a.screen("Plan"));ui.divider(actions);ui.tile(actions,"import","Import Blink report","Review new records before syncing",()->a.screen("Import"));
 }
 void plan(boolean compact){
  JSONObject plan=state.optJSONObject("plan");LinearLayout c=a.card(a.root);ui.section(c,"Monthly investment plan",compact?"See all":null,()->a.screen("Plan"));
  if(plan==null){a.label(c,"No shared plan saved yet. Set a plan in ChatGPT.",14,MUTED,false);return;}
  BigDecimal budget=number(plan,"monthlyBudget");String cc=plan.optString("currency");
  a.label(c,budget==null?"—":money(budget,cc)+" / "+a.local("month"),25,FG,true);
  JSONArray targets=array(plan,"targets");
  for(int i=0;i<targets.length();i++){
   JSONObject r=targets.optJSONObject(i);if(r==null)continue;int bp=r.optInt("basisPoints");String amount=budget==null?"":money(budget.multiply(BigDecimal.valueOf(bp,4)),cc);
   a.label(c,r.optString("symbol")+"   "+String.format(Locale.US,"%.2f%%",bp/100d)+"   "+amount,14,FG,false);bar(c,bp);
  }
  if(compact)return;
  a.label(c,"Change the plan in ChatGPT. No trades are executed.",12,MUTED,false);
  JSONArray excluded=array(plan,"excluded");if(excluded.length()>0){List<String> symbols=new ArrayList<>();for(int i=0;i<excluded.length();i++)symbols.add(excluded.optString(i));a.label(c,a.local("Excluded from plan")+" · "+String.join(", ",symbols),12,MUTED,false);}
  Snapshot s=new Snapshot(state);PortfolioSummary.Values v=values(s);
  boolean complete=!s.derived&&!s.partial&&s.invalidPositions==0&&(v.market||!s.mixedValuations);
  PlanComparison comparison=PlanComparison.calculate(plan,s.positions,v,complete);
  LinearLayout compare=a.card(a.root);ui.section(compare,"Current vs target allocation",null,null);
  if(comparison==null){a.label(compare,"A complete matching securities valuation is needed for this comparison.",14,MUTED,false);return;}
  a.label(compare,cc+" · "+a.local(v.market?"Market estimate":"Recorded values"),12,MUTED,false);
  a.label(compare,a.local("Eligible securities")+" · "+money(comparison.total,cc),15,FG,true);
  if(v.market&&v.oldest!=Long.MAX_VALUE)a.label(compare,a.local("Prices as of")+" · "+a.quoteDate(v.oldest),12,MUTED,false);
  else if(!s.date.isEmpty())a.label(compare,a.local("As of")+" · "+s.date,12,MUTED,false);
  for(int i=0;i<targets.length();i++){
   JSONObject r=targets.optJSONObject(i);if(r==null)continue;String symbol=r.optString("symbol");BigDecimal current=comparison.weights.get(symbol),target=BigDecimal.valueOf(r.optInt("basisPoints"),2);
   ui.divider(compare);a.label(compare,symbol,16,FG,true);detailLine(compare,"Current allocation",current.toPlainString()+"%");bar(compare,current.movePointRight(2).intValue());
   detailLine(compare,"Target allocation",target.toPlainString()+"%");bar(compare,target.movePointRight(2).intValue());
  }
  if(comparison.otherWeight.signum()>0)detailLine(compare,"Other eligible securities",comparison.otherWeight.toPlainString()+"%");
  a.label(compare,"Excludes cash, other currencies and plan exclusions. Comparison only, not a trade recommendation.",12,MUTED,false);
 }
 void insights(){status();if(array(state,"analyses").length()==0){LinearLayout c=a.card(a.root);a.label(c,"No saved insights yet",22,FG,true);a.label(c,"Your saved ChatGPT research will appear here.",14,MUTED,false);}new SyncPage(a).showAnalyses();}
}
