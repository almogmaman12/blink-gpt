package com.blinkgpt.app;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.net.Uri;
import android.os.*;
import android.widget.*;
import android.view.*;
import org.json.*;
import java.util.*;
import java.time.*;
import java.io.*;
import java.nio.charset.StandardCharsets;

final class ToolsPage {
 final MainActivity a;
 ToolsPage(MainActivity a){this.a=a;}
 static final int FG=MainActivity.FG,MUTED=MainActivity.MUTED,ACCENT=MainActivity.ACCENT;
 android.content.SharedPreferences p(){return a.getPreferences(0);}
 String money(double n){return String.format(Locale.US,"%,.2f",n);}
 JSONArray history(){try{return new JSONArray(p().getString("history","[]"));}catch(Exception e){return new JSONArray();}}
 JSONObject config(){try{return new JSONObject(p().getString("plan","{}"));}catch(Exception e){return new JSONObject();}}
 Set<String> excluded(){return new TreeSet<>(p().getStringSet("excluded",Collections.emptySet()));}
 String signature(){JSONArray rows=a.marketPositions();List<String> parts=new ArrayList<>();for(int i=0;i<rows.length();i++){JSONObject r=rows.optJSONObject(i);if(r!=null)parts.add(r.optString("symbol")+"|"+r.optString("quantity")+"|"+r.optString("currency"));}Collections.sort(parts);return (a.arr("holdings").length()>0?"confirmed:":"estimated:")+String.join(";",parts);}
 Map<String,Double> values(String currency,boolean filtered){Map<String,Double> out=new TreeMap<>();Set<String> skip=excluded();JSONArray arr=a.marketValuations();for(int i=0;i<arr.length();i++){JSONObject r=arr.optJSONObject(i);if(r==null||!currency.equals(r.optString("currency")))continue;String s=r.optString("symbol");double v=r.optDouble("estimatedValue",Double.NaN);if(Double.isFinite(v)&&v>=0&&(!filtered||!skip.contains(s)))out.put(s,out.getOrDefault(s,0d)+v);}return out;}
 boolean complete(String currency,boolean filtered){JSONArray positions=a.marketPositions(),val=a.marketValuations();Set<Integer> seen=new HashSet<>();Set<String> skip=excluded();for(int i=0;i<val.length();i++){JSONObject r=val.optJSONObject(i);if(r!=null&&currency.equals(r.optString("currency"))&&Double.isFinite(r.optDouble("estimatedValue",Double.NaN))&&r.optLong("quoteTime")>0&&System.currentTimeMillis()/1000-r.optLong("quoteTime")<7*86400)seen.add(r.optInt("positionIndex",-1));}int count=0;for(int i=0;i<positions.length();i++){JSONObject r=positions.optJSONObject(i);if(r==null)return false;if(filtered&&skip.contains(r.optString("symbol")))continue;count++;if(!seen.contains(i))return false;}return count>0;}
 void capture(){
  if(!a.marketEnabled()||!complete("USD",false))return;
  JSONArray vals=a.marketValuations();long oldest=Long.MAX_VALUE;for(int i=0;i<vals.length();i++){JSONObject v=vals.optJSONObject(i);if(v!=null)oldest=Math.min(oldest,v.optLong("quoteTime",0));}
  if(oldest<=0||oldest==Long.MAX_VALUE)return;
  try{JSONArray old=history();String day=Instant.ofEpochSecond(oldest).atZone(ZoneId.of("America/New_York")).toLocalDate().toString();double total=values("USD",false).values().stream().mapToDouble(x->x).sum();
   JSONObject row=new JSONObject().put("date",day).put("value",total).put("quoteTime",oldest).put("signature",signature()).put("currency","USD").put("basis",a.arr("holdings").length()>0?"confirmed":"estimated");
   TreeMap<String,JSONObject> sorted=new TreeMap<>();for(int i=0;i<old.length();i++){JSONObject o=old.optJSONObject(i);if(o!=null)sorted.put(o.optString("date"),o);}JSONObject prior=sorted.get(day);if(prior!=null&&prior.optLong("quoteTime")>oldest)return;sorted.put(day,row);while(sorted.size()>1500)sorted.pollFirstEntry();JSONArray next=new JSONArray();for(JSONObject o:sorted.values())next.put(o);p().edit().putString("history",next.toString()).apply();
  }catch(Exception ignored){}
 }
 void dashboard(){
  LinearLayout c=a.card(a.root);a.label(c,"Performance & allocation",21,FG,true);
  if(!a.marketEnabled()){a.label(c,"Enable market prices to calculate allocation and record snapshots.",14,MUTED,false);return;}
  Map<String,Double> values=values("USD",true);double total=values.values().stream().mapToDouble(x->x).sum();
  a.label(c,"Tracked securities (USD): "+money(total),19,ACCENT,true);a.label(c,(complete("USD",true)?"All tracked positions priced.":"Partial or stale valuation.")+" Excludes cash and selected symbols.",12,MUTED,false);
  if(total>0)for(var e:values.entrySet()){a.label(c,e.getKey()+"  "+money(e.getValue())+"  •  "+String.format(Locale.US,"%.1f%%",e.getValue()/total*100),14,FG,false);ProgressBar b=new ProgressBar(a,null,android.R.attr.progressBarStyleHorizontal);b.setMax(1000);b.setProgress((int)Math.round(e.getValue()/total*1000));c.addView(b);}
  fxSummary(c,total);
  a.button(c,"Choose symbols to exclude from analysis",()->exclude());
  JSONArray h=history();a.label(c,"Recorded securities value (USD)",17,FG,true);a.label(c,"Snapshots only, includes excluded symbols, not a total-return chart. Deposits and trades can change its value.",12,MUTED,false);
  if(h.length()>1){Line chart=new Line(a,h);c.addView(chart,new LinearLayout.LayoutParams(-1,a.dp(150)));JSONObject first=h.optJSONObject(0),last=h.optJSONObject(h.length()-1);a.label(c,first.optString("date")+"  →  "+last.optString("date"),12,MUTED,false);if(first.optString("signature").equals(last.optString("signature"))&&first.optDouble("value",0)>0)a.label(c,"Snapshot change (not investment return): "+String.format(Locale.US,"%+.2f%%",(last.optDouble("value")/first.optDouble("value")-1)*100),13,MUTED,false);}
  else a.label(c,"More recorded trading days are needed for a chart.",13,MUTED,false);
  a.button(c,"Record current snapshot",()->{capture();a.screen("Portfolio");});
  cashFlowSummary(c);
  new ReturnsPage(a).draw(c);
 }
 void exclude(){List<String> list=new ArrayList<>(a.quoteSymbols());Set<String> set=excluded();boolean[] checks=new boolean[list.size()];for(int i=0;i<checks.length;i++)checks[i]=set.contains(list.get(i));new AlertDialog.Builder(a).setTitle(a.local("Exclude from analysis (not deletion)")).setMultiChoiceItems(list.toArray(new String[0]),checks,(d,i,b)->checks[i]=b).setNegativeButton(a.local("Cancel"),null).setPositiveButton(a.local("Save"),(d,w)->{for(int i=0;i<checks.length;i++){if(checks[i])set.add(list.get(i));else set.remove(list.get(i));}p().edit().putStringSet("excluded",set).apply();a.screen(a.tab);}).show();}
 void plan(){
  SyncPage shared=new SyncPage(a);shared.showPlan();
  LinearLayout c=a.card(a.root);a.label(c,"Monthly investment plan",21,FG,true);JSONObject plan=config();double budget=plan.optDouble("budget",0);JSONObject targets=plan.optJSONObject("targets");
  if(targets==null)a.label(c,"Set your own budget and target allocation. Nothing is traded automatically.",14,MUTED,false);
  else{a.label(c,"USD "+money(budget)+" / month",25,ACCENT,true);TreeMap<String,Double> weights=new TreeMap<>();for(Iterator<String> i=targets.keys();i.hasNext();){String s=i.next();double w=targets.optDouble(s);weights.put(s,w);a.label(c,s+"  •  "+String.format(Locale.US,"%.1f%%",100*w)+"  •  $"+money(w*budget),15,FG,false);}
   if(a.marketEnabled()&&complete("USD",true)){Map<String,Double> current=values("USD",true);try{Map<String,Double> gaps=FinanceMath.gaps(weights,current,budget);a.label(c,"Illustrative next contribution to reduce target gaps",15,FG,true);for(var e:gaps.entrySet())a.label(c,e.getKey()+"  $"+money(e.getValue()),14,ACCENT,false);}catch(Exception ignored){}}
   else a.label(c,"Allocation-gap calculation requires complete recent USD quotes.",13,MUTED,false);
  }
  a.button(c,"Edit budget and allocation",()->editPlan());
  if(shared.linked()&&targets!=null)a.button(c,"Review plan for sync",()->shared.proposePlan(plan,excluded()));
  a.button(c,"Add monthly reminder to calendar",()->{Intent i=new Intent(Intent.ACTION_INSERT).setData(android.provider.CalendarContract.Events.CONTENT_URI).putExtra(android.provider.CalendarContract.Events.TITLE,"Review monthly investment").putExtra(android.provider.CalendarContract.Events.RRULE,"FREQ=MONTHLY").putExtra(android.provider.CalendarContract.EXTRA_EVENT_BEGIN_TIME,System.currentTimeMillis()+86400000);try{a.startActivity(i);}catch(Exception e){a.toast("No calendar app available");}});
  LinearLayout calc=a.card(a.root);a.label(calc,"Future value calculator",21,FG,true);EditText initial=field(calc,"Starting amount (USD)","0"),monthly=field(calc,"Monthly contribution",budget>0?Double.toString(budget):"100"),rate=field(calc,"Annual assumed return (%)","7"),years=field(calc,"Years","20");TextView result=a.text("",18,ACCENT,true);calc.addView(result);a.button(calc,"Calculate",()->{try{double start=Double.parseDouble(initial.getText().toString()),m=Double.parseDouble(monthly.getText().toString()),r=Double.parseDouble(rate.getText().toString())/100;int y=Integer.parseInt(years.getText().toString());double v=FinanceMath.future(start,m,r,y);if(!Double.isFinite(v))throw new IllegalArgumentException();result.setText("Projected: $"+money(v)+"\nContributed: $"+money(start+m*y*12)+"\nDifference: $"+money(v-start-m*y*12));}catch(Exception e){result.setText("Enter valid finite inputs.");}});a.label(calc,"Illustration only; constant assumed return, monthly end-of-period payments, no taxes, inflation or fees.",12,MUTED,false);
 }
 EditText field(LinearLayout p,String label,String initial){a.label(p,label,13,MUTED,false);EditText e=new EditText(a);e.setSingleLine(true);e.setText(initial);p.addView(e);return e;}
 void editPlan(){JSONObject plan=config(),targets=plan.optJSONObject("targets");StringBuilder lines=new StringBuilder();if(targets!=null)for(Iterator<String> i=targets.keys();i.hasNext();){String s=i.next();lines.append(s).append(" ").append(targets.optDouble(s)*100).append("\n");}
  LinearLayout l=a.column();l.setPadding(a.dp(16),0,a.dp(16),0);EditText budget=field(l,"Monthly USD",Double.toString(plan.optDouble("budget",100)));a.label(l,"One ticker and target percent per line (e.g. VTI 100)",13,MUTED,false);EditText allocations=new EditText(a);allocations.setMinLines(4);allocations.setText(lines.toString());l.addView(allocations);
  AlertDialog dialog=new AlertDialog.Builder(a).setTitle(a.local("Investment plan")).setView(l).setNegativeButton(a.local("Cancel"),null).setPositiveButton(a.local("Save"),null).create();dialog.setOnShowListener(x->dialog.getButton(-1).setOnClickListener(v->{try{double b=Double.parseDouble(budget.getText().toString());if(!Double.isFinite(b)||b<=0)throw new IllegalArgumentException();JSONObject t=new JSONObject();double sum=0;for(String line:allocations.getText().toString().split("\\r?\\n")){if(line.trim().isEmpty())continue;String[] parts=line.trim().split("\\s+");if(parts.length!=2)throw new IllegalArgumentException();String s=Market.symbol(parts[0]);double w=Double.parseDouble(parts[1])/100;if(s.isEmpty()||t.has(s)||!Double.isFinite(w)||w<=0||w>1)throw new IllegalArgumentException();t.put(s,w);sum+=w;}if(Math.abs(sum-1)>1e-5)throw new IllegalArgumentException();p().edit().putString("plan",new JSONObject().put("budget",b).put("targets",t).toString()).apply();dialog.dismiss();a.screen("Plan");}catch(Exception e){allocations.setError(a.local("Use unique tickers, valid budget and percentages totaling 100."));}}));dialog.show();
 }
 void research(){LinearLayout c=a.card(a.root);a.label(c,"Stock & ETF research",21,FG,true);EditText ticker=field(c,"Ticker","");for(String s:a.quoteSymbols())a.button(c,s,()->ticker.setText(s));a.button(c,"Fetch market information",()->{String s=Market.symbol(ticker.getText().toString());if(s.isEmpty()){ticker.setError(a.local("Invalid ticker"));return;}if(!a.marketEnabled()){a.toast("Enable market prices on Portfolio first.");return;}a.toast("Requesting quote and historical closes");a.marketIo.execute(()->{try{JSONObject q=Market.fetchHistory(s);a.runOnUiThread(()->{if(!a.isDestroyed())researchResult(s,q);});}catch(Exception e){a.runOnUiThread(()->a.toast("Research data unavailable: "+e.getMessage()));}});});
  a.button(c,"Latest news in browser",()->{String s=Market.symbol(ticker.getText().toString());if(s.isEmpty()){ticker.setError(a.local("Enter ticker"));return;}open("https://finance.yahoo.com/quote/"+s+"/news/");});
  a.button(c,"Company profile, fundamentals & news",()->{String s=Market.symbol(ticker.getText().toString());if(s.isEmpty()){ticker.setError(a.local("Enter ticker"));return;}companyData(s);});
  a.button(c,"Research with ChatGPT",()->{String s=Market.symbol(ticker.getText().toString());if(s.isEmpty()){ticker.setError(a.local("Enter ticker"));return;}a.shareText("Research "+s+" using up-to-date primary sources. Include business/fund exposure, valuation, fees, dividends, risks, recent filings and fit with my portfolio. Distinguish current facts from estimates. "+reportContext());});
  a.label(c,"Detailed financial statements, news, ETF overlap and holdings are available through external research, not stored as unverified facts.",13,MUTED,false);
 }
 void researchResult(String s,JSONObject q){LinearLayout l=a.column();l.setPadding(a.dp(16),0,a.dp(16),0);a.label(l,s+"  "+q.optString("currency")+" "+money(q.optDouble("price")),23,ACCENT,true);a.label(l,"Quote: "+a.quoteDate(q.optLong("quoteTime"))+" • "+q.optString("source"),13,MUTED,false);if(q.has("instrumentType"))a.label(l,q.optString("instrumentType")+" • "+q.optString("fullExchangeName",q.optString("exchangeName")),13,MUTED,false);JSONObject events=q.optJSONObject("corporateActions");if(events!=null){JSONObject splits=events.optJSONObject("splits"),divs=events.optJSONObject("dividends");if(splits!=null&&splits.length()>0)a.label(l,"Split events reported: "+splits.length()+" — verify quantities before changing records.",13,FG,false);if(divs!=null&&divs.length()>0)a.label(l,"Dividend events reported: "+divs.length()+" — not confirmed account payments.",13,FG,false);}JSONArray h=q.optJSONArray("history");if(h!=null&&h.length()>1)l.addView(new Line(a,h),new LinearLayout.LayoutParams(-1,a.dp(180)));a.label(l,"Daily closing prices, up to 3 months. Not dividend-adjusted total return.",12,MUTED,false);if(h!=null&&h.length()>0){JSONObject first=h.optJSONObject(0),last=h.optJSONObject(h.length()-1);a.label(l,first.optString("date")+" to "+last.optString("date"),12,MUTED,false);}new AlertDialog.Builder(a).setTitle(a.local("Market research")).setView(l).setNegativeButton(a.local("Close"),null).setNeutralButton(a.local("Finance website"),(d,w)->open("https://finance.yahoo.com/quote/"+s+"/")).setPositiveButton(a.local("Share"),(d,w)->a.shareText("Analyze this market data and verify latest fundamentals: "+q.toString()+"\n"+reportContext())).show();}
 void open(String url){try{a.startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(url)));}catch(Exception e){a.toast("No browser available");}}
 String reportContext(){JSONObject context=new JSONObject();try{context.put("plan",config());context.put("excludedFromAnalysis",new JSONArray(excluded()));context.put("snapshots",history());context.put("verifiedReturnLedger",new ReturnsPage(a).records());}catch(Exception ignored){}return a.report()+"\nUser-selected analysis context:\n"+context;}
 void ai(){LinearLayout c=a.card(a.root);a.button(c,"Open ChatGPT workspace",()->a.screen("AI"));a.label(c,"AI portfolio assistant",21,FG,true);a.label(c,"Creates a complete prompt for the Android share menu. No API account required.",13,MUTED,false);
  String[][] prompts={{"Analyze portfolio","Analyze diversification, performance, cash flows, fees and risks."},{"Monthly review","Review my monthly contributions and target allocation. Identify research priorities."},{"Risk review","Analyze concentration, overlap, geography, sectors and currency risk."},{"Compare investments","Compare relevant stocks or ETFs using current primary sources, costs and risks."},{"Data quality check","Check for missing or contradictory transactions, currency and market data."}};
  for(String[] row:prompts)a.button(c,row[0],()->a.shareText(row[1]+" Verify current market data, separate facts from forecasts, and do not assume missing data.\n"+reportContext()));
  a.button(c,"Copy complete context",()->a.copy(reportContext()));a.button(c,"Import structured ChatGPT response",()->a.edit("","Review imported holdings / transactions",false));
 }

 JSONArray alerts(){try{return new JSONArray(p().getString("priceAlerts","[]"));}catch(Exception e){return new JSONArray();}}
 void priceAlerts(LinearLayout c){
  a.label(c,"Price alerts",19,FG,true);a.label(c,"Checked on refresh and optionally in background (approximately every 30 minutes, Android may delay). A triggered alert is disabled until recreated.",12,MUTED,false);
  JSONArray list=alerts();boolean migrated=false;for(int n=0;n<list.length();n++){JSONObject row=list.optJSONObject(n);if(row!=null&&!row.has("id"))try{row.put("id",UUID.randomUUID().toString());migrated=true;}catch(Exception ignored){}}if(migrated)p().edit().putString("priceAlerts",list.toString()).commit();for(int i=0;i<list.length();i++){JSONObject o=list.optJSONObject(i);if(o==null)continue;int idx=i;a.label(c,o.optString("symbol")+" "+o.optString("direction")+" "+o.optString("currency")+" "+money(o.optDouble("target"))+(o.optBoolean("triggered")?" • triggered":""),14,FG,false);a.button(c,"Remove alert "+(i+1),()->{JSONArray next=alerts();next.remove(idx);p().edit().putString("priceAlerts",next.toString()).apply();a.screen("Settings");});}
  a.button(c,"Create price alert",()->{
   LinearLayout l=a.column();EditText symbol=field(l,"Ticker",""),target=field(l,"Target quote price",""),currency=field(l,"Quote currency (USD / ILS etc.)","USD");Spinner direction=new Spinner(a);direction.setAdapter(new ArrayAdapter<>(a,android.R.layout.simple_spinner_dropdown_item,new String[]{"at or above","at or below"}));l.addView(direction);
   AlertDialog d=new AlertDialog.Builder(a).setTitle(a.local("Price alert")).setView(l).setNegativeButton(a.local("Cancel"),null).setPositiveButton(a.local("Save"),null).create();d.setOnShowListener(x->d.getButton(-1).setOnClickListener(v->{try{String s=Market.symbol(symbol.getText().toString()),cc=currency.getText().toString().trim().toUpperCase(Locale.ROOT);double price=Double.parseDouble(target.getText().toString());if(s.isEmpty()||!cc.matches("[A-Z]{3}")||!Double.isFinite(price)||price<=0)throw new IllegalArgumentException();JSONArray next=alerts();next.put(new JSONObject().put("id",UUID.randomUUID().toString()).put("symbol",s).put("currency",cc).put("target",price).put("direction",direction.getSelectedItem().toString()));p().edit().putString("priceAlerts",next.toString()).apply();d.dismiss();if(android.os.Build.VERSION.SDK_INT>=33&&a.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)!=android.content.pm.PackageManager.PERMISSION_GRANTED)a.requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS},91);a.lastAttempt=0;a.screen("Settings");}catch(Exception e){target.setError(a.local("Enter a valid ticker, currency and positive price"));}}));d.show();
  });
 }

 void checkAlerts(){JSONArray rows=alerts();for(int i=0;i<rows.length();i++){JSONObject r=rows.optJSONObject(i);if(r==null)continue;JSONObject q=a.quotes.optJSONObject(r.optString("symbol"));if(q!=null&&AlertWorker.notifyIfHit(a,r.optString("id"),q))a.toast(p().getBoolean("privacyMode",false)||p().getBoolean("deviceLock",false)?"A saved price condition was met.":"Price alert triggered: "+r.optString("symbol"));}}
 void cashFlowSummary(LinearLayout c){
  JSONArray rows=a.arr("transactions");Map<String,Double> deposits=new TreeMap<>(),withdrawals=new TreeMap<>(),fees=new TreeMap<>(),credits=new TreeMap<>(),dividends=new TreeMap<>(),monthBuys=new TreeMap<>();
  String month=LocalDate.now().toString().substring(0,7);
  for(int i=0;i<rows.length();i++){JSONObject r=rows.optJSONObject(i);if(r==null)continue;String cc=r.optString("currency","UNKNOWN"),type=r.optString("type");double amount=r.optDouble("amount",Double.NaN),fee=r.optDouble("fee",Double.NaN);if(Double.isFinite(fee))fees.merge(cc,Math.abs(fee),Double::sum);if(!Double.isFinite(amount))continue;
   if(type.equals("deposit"))deposits.merge(cc,Math.abs(amount),Double::sum);
   if(type.equals("withdrawal"))withdrawals.merge(cc,Math.abs(amount),Double::sum);
   if(type.equals("credit"))credits.merge(cc,amount,Double::sum);
   if(type.equals("dividend"))dividends.merge(cc,amount,Double::sum);
   if(type.equals("buy")&&r.optString("date").startsWith(month)&&cc.equals("USD"))monthBuys.merge(r.optString("symbol"),Math.abs(amount),Double::sum);
  }
  a.label(c,"Imported cash flows",18,FG,true);for(var map:Arrays.asList(deposits,withdrawals,credits,dividends,fees)){String label=map==deposits?"Deposits":map==withdrawals?"Withdrawals":map==credits?"Unclassified credits":map==dividends?"Dividends":"Reported fee column";for(var e:map.entrySet())a.label(c,label+" • "+e.getKey()+" "+money(e.getValue()),14,FG,false);}
  a.label(c,"Purchases this month ("+month+")",15,FG,true);for(var e:monthBuys.entrySet())a.label(c,e.getKey()+"  $"+money(e.getValue()),14,FG,false);
  if(monthBuys.isEmpty())a.label(c,"No USD purchases in imported history for this month.",12,MUTED,false);
  a.label(c,"Imported rows may be incomplete. Credits are not assumed to be dividends; fee totals may not include separate fee transactions.",12,MUTED,false);
 }
 void fxSummary(LinearLayout c,double total){
  JSONObject fx=a.quotes.optJSONObject("USDILS=X");if(fx==null){a.label(c,"USD/ILS quote unavailable",12,MUTED,false);return;}
  double rate=fx.optDouble("price",Double.NaN);if(!Double.isFinite(rate)||rate<=0||!fx.optString("currency").equals("ILS"))return;
  a.label(c,"Approx. ILS "+money(total*rate),17,ACCENT,true);a.label(c,"USD/ILS "+String.format(Locale.US,"%.4f",rate)+" • "+a.quoteDate(fx.optLong("quoteTime"))+" • indicative rate, not broker conversion",12,MUTED,false);
 }


 void checkUpdate(){a.updateController.check();}

 void companyData(String s){
  String token=p().getString("finnhubToken","");
  if(token.isEmpty()){a.toast("Set an optional Finnhub API token in Settings first");return;}
  if(!a.marketEnabled()){a.toast("Enable market data first");return;}
  a.toast("Fetching company research");a.marketIo.execute(()->{try{JSONObject result=CompanyResearch.fetch(s,token);a.runOnUiThread(()->{if(a.isDestroyed()||a.isFinishing())return;ScrollView scroll=new ScrollView(a);LinearLayout l=a.column();l.setPadding(a.dp(16),0,a.dp(16),0);scroll.addView(l);
   a.label(l,s+" • Finnhub",20,FG,true);a.label(l,"Fetched: "+a.quoteDate(result.optLong("fetchedAt")/1000)+"; reporting dates vary by metric.",12,MUTED,false);
   for(String section:new String[]{"profile","metrics"}){JSONObject o=result.optJSONObject(section);if(o!=null){a.label(l,section,17,ACCENT,true);for(Iterator<String> i=o.keys();i.hasNext();){String k=i.next();a.label(l,k+" : "+o.optString(k),13,FG,false);}}}
   JSONArray news=result.optJSONArray("news");if(news!=null){a.label(l,"Recent headlines",17,ACCENT,true);for(int i=0;i<news.length();i++){JSONObject row=news.optJSONObject(i);if(row==null)continue;a.label(l,row.optString("source")+" • "+a.quoteDate(row.optLong("datetime")),12,MUTED,false);a.button(l,row.optString("headline"),()->open(row.optString("url")));}}
   a.label(l,"Provider limitations: "+result.optJSONArray("errors"),12,MUTED,false);
   new AlertDialog.Builder(a).setTitle(a.local("Company research")).setView(scroll).setNegativeButton(a.local("Close"),null).setPositiveButton(a.local("Share"),(d,w)->a.shareText("Verify this company research and its reporting dates: "+result+"\n"+reportContext())).show();
  });}catch(Exception e){a.runOnUiThread(()->a.toast("Research unavailable"));}});
 }
 void editSplits(){
  EditText e=new EditText(a);e.setMinLines(6);StringBuilder old=new StringBuilder();JSONArray rows=a.splitActions();for(int i=0;i<rows.length();i++){JSONObject r=rows.optJSONObject(i);if(r!=null)old.append(r.optString("symbol")).append(",").append(r.optString("date")).append(",").append(r.optString("numerator")).append(",").append(r.optString("denominator")).append("\n");}e.setText(old.toString());LinearLayout l=a.column();a.label(l,"Enter verified splits as TICKER,YYYY-MM-DD,new shares,old shares. Only affects trade-derived positions before the effective date. Never enter a split already reflected in imported quantities. Confirm against your broker.",13,MUTED,false);l.addView(e);CheckBox confirm=new CheckBox(a);confirm.setText("I verified these adjustments against my broker");l.addView(confirm);
  AlertDialog d=new AlertDialog.Builder(a).setTitle(a.local("Verified stock splits")).setView(l).setNegativeButton(a.local("Cancel"),null).setPositiveButton(a.local("Save"),null).create();
  d.setOnShowListener(x->d.getButton(-1).setOnClickListener(v->{try{if(!confirm.isChecked())throw new IllegalArgumentException();JSONArray next=new JSONArray();for(String line:e.getText().toString().split("\\r?\\n")){if(line.trim().isEmpty())continue;String[] q=line.split(",");if(q.length!=4)throw new IllegalArgumentException();next.put(new JSONObject().put("symbol",Market.symbol(q[0])).put("date",q[1].trim()).put("numerator",q[2].trim()).put("denominator",q[3].trim()));}Splits.validate(next);p().edit().putString("splits",next.toString()).commit();d.dismiss();a.screen("Portfolio");}catch(Exception ex){e.setError(a.local("Invalid or unconfirmed split adjustment"));}}));d.show();
 }

 void simpleSettings(){
  HomeUi ui=new HomeUi(a);new CloudDashboard(a).status();
  LinearLayout account=a.card(a.root);ui.section(account,"Account",null,null);ui.tile(account,"settings","Portfolio sync","Manage connection and approvals",()->a.screen("Portfolio sync"));ui.divider(account);ui.tile(account,"import","Import Blink report","Add new records",()->a.screen("Import"));
  LinearLayout privacy=a.card(a.root);ui.section(privacy,"Privacy",null,null);ui.tile(privacy,"settings","Hide portfolio","Hide financial information on screen",()->a.setPrivacyMode(true));ui.divider(privacy);ui.tile(privacy,"settings",p().getBoolean("hebrewUi",false)?"Switch to English":"Switch to Hebrew","App language",()->{p().edit().putBoolean("hebrewUi",!p().getBoolean("hebrewUi",false)).apply();a.screen("Settings");});
  LinearLayout maintenance=a.card(a.root);ui.section(maintenance,"Maintenance",null,null);ui.tile(maintenance,"import","Migration preview","Review local records for cloud migration",()->a.screen("Migration preview"));ui.divider(maintenance);ui.tile(maintenance,"settings","Advanced settings","Encrypted backups, security, notifications and app updates",()->a.screen("Advanced settings"));ui.divider(maintenance);ui.tile(maintenance,"settings","Check for app update","Install the latest signed version",()->checkUpdate());
 }
 void settings(){
  a.button(a.root,"Hide portfolio",()->a.setPrivacyMode(true));
  a.button(a.root,"Portfolio sync",()->a.screen("Portfolio sync"));
  a.button(a.root,"Migration preview",()->a.screen("Migration preview"));
  a.button(a.root,"Legacy local tools",()->a.screen("Tools"));
  a.button(a.root,"Local backup and export",()->a.screen("Export"));
  LinearLayout c=a.card(a.root);a.label(c,"Privacy, backup & updates",21,FG,true);
  a.label(c,"Protect screenshots of this app using Android's secure window flag.",13,MUTED,false);a.button(c,p().getBoolean("secureWindow",false)?"Allow app screenshots":"Block app screenshots",()->{boolean next=!p().getBoolean("secureWindow",false);p().edit().putBoolean("secureWindow",next).apply();if(next)a.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);else a.getWindow().clearFlags(WindowManager.LayoutParams.FLAG_SECURE);a.screen("Settings");});
  a.button(c,p().getBoolean("deviceLock",false)?"Disable launch authentication":"Require device authentication at launch",()->{android.app.KeyguardManager km=(android.app.KeyguardManager)a.getSystemService(Context.KEYGUARD_SERVICE);if(!km.isDeviceSecure()){a.toast("Configure a device screen lock first.");return;}a.authForSetting();});
  a.button(c,"Export encrypted backup",()->password("Encrypt backup",pw->{try{JSONObject backup=new JSONObject().put("portfolio",a.data).put("plan",config()).put("history",history()).put("excluded",new JSONArray(excluded())).put("splits",a.splitActions()).put("returnLedger",new ReturnsPage(a).records()).put("priceAlerts",alerts()).put("workspace",new ChatStudio(a).backup());String raw=Vault.encrypt(backup.toString(),pw);a.exportPending=raw;a.startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).setType("application/json").putExtra(Intent.EXTRA_TITLE,"blink-gpt-encrypted.json").addCategory(Intent.CATEGORY_OPENABLE),MainActivity.SAVE);}catch(Exception e){a.toast("Backup encryption failed");}}));
  a.button(c,"Restore encrypted backup",()->a.pick("application/json",MainActivity.PICK_DOC,false));
  a.button(c,"Clear recorded snapshots",()->new AlertDialog.Builder(a).setTitle(a.local("Clear chart history?")).setNegativeButton(a.local("Cancel"),null).setPositiveButton(a.local("Clear"),(d,w)->{p().edit().remove("history").apply();a.screen("Settings");}).show());
  a.button(c,"Verified stock split adjustments",()->editSplits());
  priceAlerts(c);
  a.button(c,p().getBoolean("backgroundAlerts",false)?"Disable background price checks":"Enable background price checks",()->{boolean on=!p().getBoolean("backgroundAlerts",false);if(on&&!a.marketEnabled()){a.toast("Enable market prices first");return;}p().edit().putBoolean("backgroundAlerts",on).apply();if(on&&android.os.Build.VERSION.SDK_INT>=33&&a.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)!=android.content.pm.PackageManager.PERMISSION_GRANTED)a.requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS},91);AlertWorker.schedule(a,on);a.screen("Settings");});
  a.button(c,"Optional independent US quote fallback",()->{EditText e=new EditText(a);e.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);new AlertDialog.Builder(a).setTitle(a.local("Finnhub API token (optional)")).setMessage(a.local("Yahoo remains the primary source. A personal Finnhub token enables fallback for simple US tickers; verify your provider plan and quotas. Token is stored locally and never included in exports. Leave empty to disable.")).setView(e).setNegativeButton(a.local("Cancel"),null).setPositiveButton(a.local("Save"),(d,w)->{p().edit().putString("finnhubToken",e.getText().toString().trim()).apply();a.toast("Fallback settings saved");}).show();});
  a.button(c,p().getBoolean("widgetDetails",false)?"Hide widget details":"Show widget holding / transaction counts",()->{boolean next=!p().getBoolean("widgetDetails",false);p().edit().putBoolean("widgetDetails",next).apply();PortfolioWidget.update(a);a.screen("Settings");});
  a.label(c,"Add Blink GPT from Android's home-screen widget picker. No account values are shown; counts are hidden when launch authentication is enabled.",12,MUTED,false);
  a.button(c,p().getBoolean("hebrewUi",false)?"Switch to English":"Switch to Hebrew",()->{p().edit().putBoolean("hebrewUi",!p().getBoolean("hebrewUi",false)).apply();a.screen("Settings");});
  a.label(c,"Hebrew navigation and primary controls; some dialogs and technical details remain English.",12,MUTED,false);
  a.button(c,"Check for app update",()->checkUpdate());
  a.button(c,"Check GitHub builds",()->open("https://github.com/almogmaman12/blink-gpt/actions"));
  a.label(c,"Backups use AES-GCM with a password-derived key. Device storage itself is not separately encrypted by this app. Launch authentication is not background-session locking.",12,MUTED,false);
 }
 interface PasswordAction{void run(char[] pw);}
 void password(String title,PasswordAction action){EditText e=new EditText(a);e.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);AlertDialog d=new AlertDialog.Builder(a).setTitle(title).setMessage(a.local("Use a unique password of at least 8 characters. It is not stored.")).setView(e).setNegativeButton(a.local("Cancel"),null).setPositiveButton(a.local("Continue"),null).create();d.setOnShowListener(v->d.getButton(-1).setOnClickListener(x->{char[] pw=e.getText().toString().toCharArray();if(pw.length<8){e.setError(a.local("At least 8 characters"));Arrays.fill(pw,'\0');return;}d.dismiss();try{action.run(pw);}finally{Arrays.fill(pw,'\0');}}));d.show();}
 void restore(String raw){password("Decrypt backup",pw->{try{JSONObject o=new JSONObject(Vault.decrypt(raw,pw));JSONObject portfolio=o.getJSONObject("portfolio");if(portfolio.length()>0)a.validate(portfolio);if(o.optJSONArray("splits")!=null)Splits.validate(o.optJSONArray("splits"));new AlertDialog.Builder(a).setTitle(a.local("Replace local portfolio and plan?")).setMessage(a.local("This restores the encrypted backup and replaces current local data.")).setNegativeButton(a.local("Cancel"),null).setPositiveButton(a.local("Restore"),(d,w)->{a.data=portfolio;a.save();Set<String> ex=new TreeSet<>();JSONArray list=o.optJSONArray("excluded");if(list!=null)for(int i=0;i<list.length();i++)ex.add(list.optString(i));p().edit().putString("plan",o.optJSONObject("plan")==null?"{}":o.optJSONObject("plan").toString()).putString("history",o.optJSONArray("history")==null?"[]":o.optJSONArray("history").toString()).putStringSet("excluded",ex).putString("splits",o.optJSONArray("splits")==null?"[]":o.optJSONArray("splits").toString()).putString("returnLedger",o.optJSONArray("returnLedger")==null?"[]":o.optJSONArray("returnLedger").toString()).putString("priceAlerts",o.optJSONArray("priceAlerts")==null?"[]":o.optJSONArray("priceAlerts").toString()).remove("quotes").apply();new ChatStudio(a).restore(o.optJSONObject("workspace"));a.quotes=new JSONObject();a.lastAttempt=0;a.screen("Portfolio");}).show();}catch(Exception e){a.toast("Incorrect password or invalid backup");}});}
 static final class Line extends View{
  final JSONArray h;final Paint p=new Paint(3);Line(Context c,JSONArray h){super(c);this.h=h;setContentDescription("Historical value line chart");}
  protected void onDraw(Canvas canvas){super.onDraw(canvas);float pad=18;double min=Double.POSITIVE_INFINITY,max=Double.NEGATIVE_INFINITY;List<Double> points=new ArrayList<>();for(int i=0;i<h.length();i++){JSONObject r=h.optJSONObject(i);if(r!=null){double v=r.optDouble("value",Double.NaN);if(Double.isFinite(v)){points.add(v);min=Math.min(min,v);max=Math.max(max,v);}}}if(points.size()<2)return;double span=Math.max(0.01,max-min);Path path=new Path();for(int i=0;i<points.size();i++){float x=pad+(getWidth()-2*pad)*i/(points.size()-1),y=getHeight()-pad-(float)((points.get(i)-min)/span*(getHeight()-2*pad));if(i==0)path.moveTo(x,y);else path.lineTo(x,y);}p.setColor(ACCENT);p.setStrokeWidth(4);p.setStyle(Paint.Style.STROKE);canvas.drawPath(path,p);}
 }
}
