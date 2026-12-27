package com.blinkgpt.app;

import android.app.*;
import android.os.*;
import android.content.*;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.provider.OpenableColumns;
import android.view.*;
import android.widget.*;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.latin.TextRecognizerOptions;
import org.json.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;

public class MainActivity extends Activity {
 static final int BG=0xff0d151f,CARD=0xff172330,FG=0xffeef5fb,MUTED=0xffa9b9c9,ACCENT=0xff76dfb2;
 static final int PICK_IMAGE=11,PICK_DOC=12,SAVE=13;
 static final String PROMPT="Extract only visible financial data from these Blink screenshots or statements. Return ONLY a JSON object with holdings (array of {symbol, quantity, value, cost, currency}), transactions (array of {date,type,symbol,quantity,amount,currency,reference}), and asOf (ISO date if visible). Use null for unknown fields; do not estimate or invent. Types: buy, sell, deposit, withdrawal, dividend, fee, tax, other. Do not infer missing transactions. Distinguish current value from cost, and USD from ILS. Omit account numbers and identifying information. Return empty arrays if not shown.";
 LinearLayout root; ScrollView pageScroll; String tab="Home", exportPending=""; JSONObject data; ArrayList<Uri> images=new ArrayList<>();
 final ExecutorService io=Executors.newSingleThreadExecutor();
 final UpdateController updateController=new UpdateController(this);
 boolean busy=false;
 ActivityLedger.Filter activityFilter=new ActivityLedger.Filter();
 String holdingSymbol="", holdingCurrency="";
 long historyRange=Long.MAX_VALUE;
 void openActivity(String symbol,String currency){activityFilter=new ActivityLedger.Filter();activityFilter.symbol=symbol;activityFilter.currency=currency;screen("Activity");}
 void openHolding(String symbol,String currency){holdingSymbol=symbol;holdingCurrency=currency;screen("Holding details");}
 boolean portfolioSyncBusy=false;
 String portfolioSyncMessage="";
 TextView portfolioSyncStatus;
 final ExecutorService portfolioSyncIo=Executors.newSingleThreadExecutor();
 void showPortfolioSyncStatus(String message){
  portfolioSyncMessage=message;
  if(tab.equals("Portfolio sync")&&portfolioSyncStatus!=null)portfolioSyncStatus.setText(local(message));
 }
 private final android.os.Handler portfolioSyncHandler=new android.os.Handler(android.os.Looper.getMainLooper());
 private final Runnable pollPortfolio=new Runnable(){
  @Override public void run(){
   if(root!=null)new SyncPage(MainActivity.this).refreshOnResume();
   portfolioSyncHandler.postDelayed(this,45000);
  }
 };
 @Override protected void onResume(){
  super.onResume();
  portfolioSyncHandler.post(pollPortfolio);
 }
 @Override protected void onDestroy(){updateController.close();super.onDestroy();}
 @Override protected void onPause(){
  portfolioSyncHandler.removeCallbacks(pollPortfolio);
  super.onPause();
 }
 @Override public void onCreate(Bundle b){super.onCreate(b);getWindow().setStatusBarColor(BG);getWindow().setNavigationBarColor(BG);data=load();loadQuotes();if(getPreferences(0).getBoolean("secureWindow",false)||getPreferences(0).getBoolean("privacyMode",false))getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);if(getPreferences(0).getBoolean("deviceLock",false)){authenticateLaunch();}else{screen("Home");handle(getIntent());}}
 @Override protected void onNewIntent(Intent i){super.onNewIntent(i);setIntent(i);if(root!=null)handle(i);}
 JSONObject load(){try{return new JSONObject(getPreferences(0).getString("portfolio","{}"));}catch(Exception e){return new JSONObject();}}
 JSONArray arr(String name){JSONArray a=data.optJSONArray(name);return a==null?new JSONArray():a;}
 void save(){if(!getPreferences(0).edit().putString("portfolio",data.toString()).commit())toast("Storage write failed");PortfolioWidget.update(this);}
 void toast(String s){Toast.makeText(this,local(s),Toast.LENGTH_LONG).show();}
 int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
 GradientDrawable shape(int color,int radius){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));return d;}
 LinearLayout column(){LinearLayout l=new LinearLayout(this);l.setOrientation(1);return l;}
 TextView text(String s,int size,int color,boolean bold){TextView v=new TextView(this);v.setText(local(s));v.setTextSize(size);v.setTextColor(color);if(bold)v.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));v.setLineSpacing(dp(1),1f);return v;}
 void label(LinearLayout p,String s,int size,int color,boolean bold){TextView t=text(s,size,color,bold);t.setPadding(0,dp(5),0,dp(5));p.addView(t);}
 LinearLayout card(LinearLayout p){LinearLayout c=column();c.setPadding(dp(16),dp(14),dp(16),dp(14));GradientDrawable bg=shape(CARD,22);bg.setStroke(dp(1),0xff263747);c.setBackground(bg);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.setMargins(0,dp(7),0,dp(7));p.addView(c,lp);return c;}
 void button(LinearLayout p,String s,Runnable r){Button b=new com.google.android.material.button.MaterialButton(this);b.setText(local(s));b.setAllCaps(false);b.setTextColor(FG);b.setTextSize(15);((com.google.android.material.button.MaterialButton)b).setCornerRadius(dp(14));b.setBackgroundTintList(ColorStateList.valueOf(0xff263b4e));b.setPadding(dp(12),0,dp(12),0);b.setOnClickListener(v->r.run());LinearLayout.LayoutParams bp=new LinearLayout.LayoutParams(-1,-2);b.setMinHeight(dp(48));bp.setMargins(0,dp(4),0,dp(4));p.addView(b,bp);}
 String local(String s){return getPreferences(0).getBoolean("hebrewUi",false)?Hebrew.text(s):s;}

 void screen(String name){
  int priorScroll=name.equals(tab)&&pageScroll!=null?pageScroll.getScrollY():0;tab=name;HomeUi ui=new HomeUi(this);ui.shell(name);
  if(getPreferences(0).getBoolean("privacyMode",false)){
   LinearLayout privacy=card(root);
   label(privacy,"Portfolio hidden",22,FG,true);
   label(privacy,"Privacy mode is on",14,MUTED,false);
   button(privacy,"Show portfolio",()->setPrivacyMode(false));
   return;
  }
  if(name.equals("Home")){requestQuotes(false);ui.home();}
  else if(name.equals("Portfolio")){requestQuotes(false);ui.portfolioOverview();}
  else if(name.equals("Insights"))ui.insights();
  else if(name.equals("Migration preview"))ui.migrationPreview();
  else if(name.equals("Portfolio sync"))new SyncPage(this).settings();
  else if(name.equals("Holdings")){requestQuotes(false);ui.holdings();}
  else if(name.equals("Activity"))new ActivityPage(this).show();
  else if(name.equals("Holding details"))new CloudDashboard(this).holdingDetails(holdingSymbol,holdingCurrency);
  else if(name.equals("Data quality"))new CloudDashboard(this).dataQuality();
  else if(name.equals("Portfolio history"))new CloudDashboard(this).historyPage();
  else if(name.equals("Performance"))new ToolsPage(this).dashboard();
  else if(name.equals("AI"))new ChatStudio(this).screen();
  else if(name.equals("Tools"))new AdvancedPage(this).screen();
  else if(name.startsWith("Tool:"))new AdvancedPage(this).detail(name.substring(5));
  else if(name.equals("Import"))imports();
  else if(name.equals("Export")){exports();if(!new SyncPage(this).linked())new ToolsPage(this).ai();}
  else if(name.equals("Plan")){if(new SyncPage(this).linked()){CloudDashboard dashboard=new CloudDashboard(this);dashboard.status();dashboard.plan(false);}else new ToolsPage(this).plan();}
  else if(name.equals("Advanced settings"))new ToolsPage(this).settings();
  else if(name.equals("Research"))new ToolsPage(this).research();
  else if(name.equals("More"))ui.more();else{
   new ToolsPage(this).simpleSettings();
  }
  if(priorScroll>0){ScrollView current=pageScroll;current.post(()->current.scrollTo(0,priorScroll));}
 }
 void setPrivacyMode(boolean enabled){
  getPreferences(0).edit().putBoolean("privacyMode",enabled).apply();
  if(enabled||getPreferences(0).getBoolean("secureWindow",false)){
   getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
  }else{
   getWindow().clearFlags(WindowManager.LayoutParams.FLAG_SECURE);
  }
  PortfolioWidget.update(this);
  screen(tab);
 }
 @Override public void onBackPressed(){
  if(tab.startsWith("Tool:"))screen("Tools");
  else if(Arrays.asList("Holdings","Activity","Performance","Plan","Holding details","Data quality","Portfolio history").contains(tab))screen("Portfolio");
  else if(Arrays.asList("AI","Research","Tools").contains(tab))screen("Insights");
  else if(tab.equals("Export")||tab.equals("Migration preview")||tab.equals("Portfolio sync")||tab.equals("Advanced settings"))screen("Settings");
  else if(!tab.equals("Home"))screen("Home");
  else super.onBackPressed();
 }
 String val(JSONObject o,String k){return o.isNull(k)?"":o.optString(k,"");}
 String show(JSONObject o,String k){String s=val(o,k);return s.isEmpty()?"—":s;}
 void portfolio(){
  JSONArray h=arr("holdings"),t=arr("transactions");LinearLayout c=card(root);label(c,"Portfolio snapshot",20,FG,true);label(c,"As of: "+data.optString("asOf","Not specified"),13,MUTED,false);
  TreeMap<String,Double> totals=new TreeMap<>();int unknown=0;
  for(int i=0;i<h.length();i++){JSONObject o=h.optJSONObject(i);if(o==null)continue;String cc=val(o,"currency");double v=o.optDouble("value",Double.NaN);if(cc.isEmpty()||!Double.isFinite(v)){unknown++;continue;}totals.put(cc,totals.getOrDefault(cc,0d)+v);}
  if(totals.isEmpty())label(c,"No confirmed valuation yet",19,FG,true);
  for(var e:totals.entrySet())label(c,e.getKey()+" "+String.format(Locale.US,"%,.2f",e.getValue()),29,ACCENT,true);
  if(unknown>0)label(c,unknown+" holding(s) missing value or currency; totals are partial.",13,MUTED,false);
  label(c,"Snapshot values only • not live market prices",12,MUTED,false);
  marketCard();
  label(root,"Holdings ("+h.length()+")",20,FG,true);
  for(int i=0;i<h.length();i++){JSONObject o=h.optJSONObject(i);if(o==null)continue;LinearLayout item=card(root);label(item,show(o,"symbol")+"    "+show(o,"currency")+" "+show(o,"value"),19,FG,true);label(item,"Shares "+show(o,"quantity")+"  •  Cost "+show(o,"cost"),14,MUTED,false);}
  label(root,"Transactions ("+t.length()+")",20,FG,true);
  for(int i=Math.max(0,t.length()-30);i<t.length();i++){JSONObject o=t.optJSONObject(i);if(o==null)continue;LinearLayout item=card(root);label(item,show(o,"type")+"  "+val(o,"symbol"),17,FG,true);label(item,show(o,"date")+"  •  "+show(o,"currency")+" "+show(o,"amount"),14,MUTED,false);if(o.has("averagePrice"))label(item,"Shares "+show(o,"quantity")+" • Average price "+show(o,"averagePrice"),13,MUTED,false);if(o.has("cashBalance"))label(item,"Fee "+show(o,"fee")+" • Cash balance "+show(o,"cashBalance"),13,MUTED,false);if(o.has("rawType"))label(item,show(o,"rawType"),12,MUTED,false);}
  if(t.length()>30)label(root,"Showing last 30 imported rows; export includes all.",12,MUTED,false);
  button(root,"Import portfolio data",()->screen("Import"));button(root,"Edit or review saved JSON",()->edit(data.toString(),"Replace saved data",true));
 }

 final ExecutorService marketIo=Executors.newSingleThreadExecutor();
 JSONObject quotes=new JSONObject();
 Map<String,String> quoteErrors=new TreeMap<>();
 boolean quoteBusy=false;
 long lastAttempt=0;
 long quoteAttemptSequence=0;
 final Map<String,Long> quoteAttemptOrder=new HashMap<>();
 boolean marketEnabled(){return getPreferences(0).getBoolean("marketEnabled",false);}
 void loadQuotes(){try{quotes=new JSONObject(getPreferences(0).getString("quotes","{}"));}catch(Exception ignored){quotes=new JSONObject();}}
 Set<String> quoteSymbols(){
  Set<String> out=new TreeSet<>();
  PortfolioSync sync=new PortfolioSync(this);
  if(sync.linked()){
   JSONObject shared=sync.cachedPortfolio();if(shared!=null){JSONArray rows=new CloudDashboard.Snapshot(shared).positions;for(int i=0;i<rows.length();i++){JSONObject row=rows.optJSONObject(i);if(row!=null){String symbol=Market.symbol(row.optString("symbol"));if(!symbol.isEmpty())out.add(symbol);}}}
  }else{
   for(String section:new String[]{"holdings","transactions"}){JSONArray rows=arr(section);for(int i=0;i<rows.length();i++){JSONObject row=rows.optJSONObject(i);if(row==null)continue;if(section.equals("transactions")&&!Arrays.asList("buy","sell").contains(val(row,"type")))continue;String symbol=Market.symbol(val(row,"symbol"));if(!symbol.isEmpty())out.add(symbol);}}
   out.addAll(new AdvancedPage(this).watchSymbols());JSONArray paper=new ChatStudio(this).array("paperPositions");for(int i=0;i<paper.length();i++){JSONObject row=paper.optJSONObject(i);if(row!=null){String symbol=Market.symbol(row.optString("symbol"));if(!symbol.isEmpty())out.add(symbol);}}
  }
  // Locally configured price alerts apply regardless of whether the portfolio is linked.
  JSONArray alerts=new ToolsPage(this).alerts();for(int i=0;i<alerts.length();i++){JSONObject r=alerts.optJSONObject(i);if(r!=null&&!r.optBoolean("triggered")){String symbol=Market.symbol(r.optString("symbol"));if(!symbol.isEmpty())out.add(symbol);}}
  return out;
 }
 void requestQuotes(boolean force){
  if(!marketEnabled()||quoteBusy||isFinishing()||isDestroyed())return;
  Set<String> symbols=quoteSymbols();if(symbols.isEmpty())return;
  long now=System.currentTimeMillis();if(!force&&now-lastAttempt<300000)return;
  List<String> todo=new ArrayList<>();for(String s:symbols){JSONObject q=quotes.optJSONObject(s);if(force||q==null||!Market.fresh(q,now))todo.add(s);}
  if(todo.isEmpty())return;
  quoteAttemptOrder.keySet().retainAll(symbols);
  final List<String> batch=QuoteBatch.take(todo,quoteAttemptOrder,25);
  for(String symbol:batch)quoteAttemptOrder.put(symbol,++quoteAttemptSequence);quoteBusy=true;lastAttempt=now;quoteErrors.clear();
  marketIo.execute(()->{Map<String,JSONObject> fetched=new TreeMap<>();Map<String,String> errors=new TreeMap<>();for(String s:batch){try{fetched.put(s,Market.fetchWithFallback(s,getPreferences(0).getString("finnhubToken","")));}catch(Exception e){errors.put(s,e.getMessage()==null?"Unavailable":e.getMessage());}}try{fetched.put("USDILS=X",Market.fetchFx());}catch(Exception e){errors.put("USDILS=X","Exchange rate unavailable");}
   runOnUiThread(()->{if(isFinishing()||isDestroyed())return;quoteBusy=false;if(!marketEnabled())return;quoteErrors=errors;try{for(var e:fetched.entrySet())quotes.put(e.getKey(),e.getValue());getPreferences(0).edit().putString("quotes",quotes.toString()).apply();if(!new PortfolioSync(this).linked())new ToolsPage(this).capture();new ToolsPage(this).checkAlerts();}catch(Exception ignored){}if(tab.equals("Home")||tab.equals("Portfolio")||tab.equals("Holdings")||tab.equals("Holding details")||tab.equals("Data quality")||tab.equals("Plan")||tab.equals("Tool:Watchlist")||tab.equals("Tool:Paper portfolio"))screen(tab);});
  });
 }
 String quoteDate(long seconds){if(seconds<=0)return "Unknown";return new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm z",Locale.US).format(new Date(seconds*1000));}
 JSONArray splitActions(){try{return new JSONArray(getPreferences(0).getString("splits","[]"));}catch(Exception e){return new JSONArray();}}
 int positionWarnings=0;
 JSONArray marketPositions(){
  positionWarnings=0;
  JSONArray confirmed=arr("holdings");if(confirmed.length()>0)return confirmed;
  Map<String,java.math.BigDecimal> qty=new TreeMap<>();Map<String,String> currencies=new TreeMap<>();Set<String> conflicting=new HashSet<>();JSONArray adjustments=splitActions();
  JSONArray rows=arr("transactions");for(int i=0;i<rows.length();i++){JSONObject o=rows.optJSONObject(i);if(o==null)continue;String s=Market.symbol(val(o,"symbol")),type=val(o,"type"),cc=val(o,"currency");if(s.isEmpty()||!Arrays.asList("buy","sell").contains(type))continue;
   try{java.math.BigDecimal q=new java.math.BigDecimal(val(o,"quantity")).abs();if(type.equals("sell"))q=q.negate();if(adjustments.length()>0)q=Splits.adjust(q,s,val(o,"date"),adjustments);qty.put(s,qty.getOrDefault(s,java.math.BigDecimal.ZERO).add(q));String old=currencies.putIfAbsent(s,cc);if(old!=null&&!old.equals(cc))conflicting.add(s);}catch(Exception e){conflicting.add(s);}
  }
  positionWarnings=conflicting.size();JSONArray result=new JSONArray();for(var e:qty.entrySet()){try{if(e.getValue().signum()!=0&&!conflicting.contains(e.getKey()))result.put(new JSONObject().put("symbol",e.getKey()).put("quantity",e.getValue().stripTrailingZeros().toPlainString()).put("currency",conflicting.contains(e.getKey())?"UNKNOWN":currencies.get(e.getKey())));}catch(Exception ignored){}}
  return result;
 }
 JSONArray marketValuations(){
  JSONArray rows=marketPositions(),out=new JSONArray();
  for(int i=0;i<rows.length();i++){JSONObject row=rows.optJSONObject(i);if(row==null)continue;String s=Market.symbol(val(row,"symbol"));JSONObject q=quotes.optJSONObject(s);if(q==null)continue;
   try{JSONObject v=new JSONObject(q.toString());v.put("positionIndex",i);v.put("quantity",row.opt("quantity"));v.put("positionBasis",arr("holdings").length()>0?"confirmed snapshot":"net imported trades; incomplete history possible");
    double qty=row.optDouble("quantity",Double.NaN),price=q.getDouble("price"),cost=row.optDouble("cost",Double.NaN);boolean same=val(row,"currency").equals(q.getString("currency"));
    if(Double.isFinite(qty)&&qty>0&&Double.isFinite(qty*price)){v.put("estimatedValue",qty*price);if(same&&arr("holdings").length()>0&&Double.isFinite(cost)&&cost>=0)v.put("estimatedUnrealizedPL",qty*price-cost);}
    v.put("holdingCurrency",val(row,"currency"));v.put("currencyMatches",same);out.put(v);
   }catch(Exception ignored){}
  }return out;
 }
 void marketCard(){
  LinearLayout c=card(root);label(c,"Market prices",21,FG,true);
  if(!marketEnabled()){label(c,"Free, unofficial Yahoo Finance quotes. May be delayed or unavailable. Only ticker symbols are sent to the provider; portfolio quantities and transactions remain on device.",14,MUTED,false);button(c,"Enable market prices",()->{getPreferences(0).edit().putBoolean("marketEnabled",true).apply();AlertWorker.schedule(this,getPreferences(0).getBoolean("backgroundAlerts",false));requestQuotes(true);screen(tab);});return;}
  label(c,"Yahoo Finance • unofficial • regular session • delay not guaranteed",12,MUTED,false);
  button(c,quoteBusy?"Refreshing…":"Refresh prices",()->{requestQuotes(true);screen(tab);});
  boolean provisional=arr("holdings").length()==0;label(c,provisional?"Estimated from net imported trades; verify complete history and corporate actions.":"Estimated using confirmed snapshot share quantities.",13,MUTED,false);
  JSONArray positions=marketPositions(),values=marketValuations();Map<Integer,JSONObject> byIndex=new HashMap<>();for(int i=0;i<values.length();i++){JSONObject v=values.optJSONObject(i);if(v!=null)byIndex.put(v.optInt("positionIndex"),v);}
  TreeMap<String,Double> sums=new TreeMap<>();int missing=0;long oldest=Long.MAX_VALUE;
  for(int i=0;i<positions.length();i++){JSONObject p=positions.optJSONObject(i);if(p==null)continue;String s=Market.symbol(val(p,"symbol"));JSONObject v=byIndex.get(i);if(v==null){missing++;label(c,show(p,"symbol")+": quote unavailable",14,MUTED,false);continue;}
   String cc=v.optString("currency");double price=v.optDouble("price"),value=v.optDouble("estimatedValue",Double.NaN);oldest=Math.min(oldest,v.optLong("quoteTime"));
   label(c,s+"  "+cc+" "+String.format(Locale.US,"%,.2f",price),17,FG,true);
   label(c,"Quote: "+quoteDate(v.optLong("quoteTime"))+(Market.fresh(v,System.currentTimeMillis())?"":" • cached"),12,MUTED,false);
   if(Double.isFinite(value)){sums.put(cc,sums.getOrDefault(cc,0d)+value);label(c,"Estimated position: "+cc+" "+String.format(Locale.US,"%,.2f",value),14,ACCENT,false);}else missing++;
   if(v.has("estimatedUnrealizedPL"))label(c,"Estimated P/L: "+cc+" "+String.format(Locale.US,"%,.2f",v.optDouble("estimatedUnrealizedPL")),13,FG,false);
   if(!v.optBoolean("currencyMatches"))label(c,"Quote currency differs from or is unknown in your records; no cost comparison.",12,MUTED,false);
   if(quoteErrors.containsKey(s))label(c,"Refresh failed; retained previous quote.",12,MUTED,false);
  }
  for(var e:sums.entrySet())label(c,(missing>0?"Partial securities value: ":"Estimated securities value: ")+e.getKey()+" "+String.format(Locale.US,"%,.2f",e.getValue()),19,ACCENT,true);
  if(oldest!=Long.MAX_VALUE)label(c,"Oldest quote: "+quoteDate(oldest)+" • excludes cash",12,MUTED,false);
  if(!quoteErrors.isEmpty())label(c,quoteErrors.size()+" quote request(s) failed. Retry later; no invented prices.",12,MUTED,false);
  if(positionWarnings>0)label(c,positionWarnings+" symbol(s) omitted because transaction quantity, date or currency was inconsistent. Verify imports.",13,MUTED,false);if(positions.length()==0)label(c,"Import holdings or trade history first.",14,MUTED,false);
  button(c,"Disable market prices",()->{getPreferences(0).edit().putBoolean("marketEnabled",false).remove("quotes").apply();AlertWorker.schedule(this,false);quotes=new JSONObject();screen(tab);});
 }


 void authenticateLaunch(){android.app.KeyguardManager km=(android.app.KeyguardManager)getSystemService(KEYGUARD_SERVICE);Intent i=km.createConfirmDeviceCredentialIntent("Blink GPT","Unlock portfolio");if(i!=null)startActivityForResult(i,88);else finish();}
 void authForSetting(){android.app.KeyguardManager km=(android.app.KeyguardManager)getSystemService(KEYGUARD_SERVICE);Intent i=km.createConfirmDeviceCredentialIntent("Blink GPT","Confirm security change");if(i!=null)startActivityForResult(i,89);else toast("Device credentials unavailable");}


 void localOcr(Uri pdf){
  Runnable run=()->{if(busy){toast("An import is already running");return;}busy=true;toast("Reading locally; this may take a while");ArrayList<Uri> selected=new ArrayList<>(images);io.execute(()->{try{HebrewOcr.prepare(this);String result=pdf==null?HebrewOcr.images(this,selected):HebrewOcr.pdf(this,pdf);runOnUiThread(()->{busy=false;if(isDestroyed())return;EditText e=new EditText(this);e.setText(result);e.setMinLines(8);e.setMaxLines(16);new AlertDialog.Builder(this).setTitle(local("Review recognized text")).setMessage(local("OCR can confuse numbers and Hebrew layout. Correct errors and remove identifiers. No data is saved automatically.")).setView(e).setNegativeButton(local("Close"),null).setPositiveButton(local("Copy prompt + text"),(d,w)->copy(PROMPT+"\n\n"+e.getText())).show();});}catch(Exception|LinkageError e){runOnUiThread(()->{busy=false;if(!isDestroyed())toast("Local OCR failed. Try again or use ChatGPT-assisted extraction.");});}});};
  if(HebrewOcr.ready(this))run.run();else new AlertDialog.Builder(this).setTitle(local("Download OCR languages?")).setMessage(local("The first use downloads Hebrew and English language files from the official Tesseract repository. Images and PDF contents are never sent. Later recognition is offline.")).setNegativeButton(local("Cancel"),null).setPositiveButton(local("Download and read"),(d,w)->run.run()).show();
 }
 void pdfReview(Uri uri,String extracted){if(extracted.trim().isEmpty()){new AlertDialog.Builder(this).setTitle(local("Scanned PDF")).setMessage(local("No embedded text found. Run on-device Hebrew + English OCR or share the original for assisted extraction.")).setNegativeButton(local("Cancel"),null).setNeutralButton(local("Share original"),(d,w)->pdfShare(uri)).setPositiveButton(local("Local OCR"),(d,w)->localOcr(uri)).show();return;}EditText view=new EditText(this);view.setText(extracted);view.setMinLines(8);view.setMaxLines(16);new AlertDialog.Builder(this).setTitle(local("PDF text extracted locally")).setMessage(local("Review text and remove personal details before copying to ChatGPT. Scanned images and PDF layouts may be incomplete. No transactions are saved automatically.")).setView(view).setNegativeButton(local("Close"),null).setNeutralButton(local("Share original"),(d,w)->pdfShare(uri)).setPositiveButton(local("Copy prompt + text"),(d,w)->copy(PROMPT+"\n\n"+view.getText())).show();}
 void pdfShare(Uri uri){new AlertDialog.Builder(this).setTitle(local("PDF statement")).setMessage(local("PDF extraction is assisted by ChatGPT. Sharing sends the original file to the selected app; review it for personal information first. CSV is preferred for automatic local parsing.")).setNegativeButton(local("Cancel"),null).setPositiveButton(local("Share PDF"),(d,w)->{copy(PROMPT);Intent intent=new Intent(Intent.ACTION_SEND).setType("application/pdf").putExtra(Intent.EXTRA_STREAM,uri).putExtra(Intent.EXTRA_TEXT,PROMPT).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);intent.setClipData(ClipData.newRawUri("PDF",uri));startActivity(Intent.createChooser(intent,"Share PDF for extraction"));}).show();}

 void chooseReportFolder(){try{startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION),92);}catch(Exception e){toast("Folder picker unavailable");}}
 void scanReportFolder(Uri tree){
  if(tree==null){chooseReportFolder();return;}
  io.execute(()->{try{
   Uri children=android.provider.DocumentsContract.buildChildDocumentsUriUsingTree(tree,android.provider.DocumentsContract.getTreeDocumentId(tree));ArrayList<String> names=new ArrayList<>();ArrayList<Uri> files=new ArrayList<>();
   String[] cols={android.provider.DocumentsContract.Document.COLUMN_DOCUMENT_ID,android.provider.DocumentsContract.Document.COLUMN_DISPLAY_NAME};
   try(android.database.Cursor cursor=getContentResolver().query(children,cols,null,null,null)){if(cursor!=null)while(cursor.moveToNext()&&files.size()<100){String name=cursor.getString(1);if(name==null||!name.toLowerCase(Locale.ROOT).endsWith(".csv"))continue;Uri file=android.provider.DocumentsContract.buildDocumentUriUsingTree(tree,cursor.getString(0));
    try(InputStream in=getContentResolver().openInputStream(file)){if(in==null)continue;byte[] header=new byte[1024];int n=in.read(header);if(n<=0)continue;String first=new String(header,0,n,StandardCharsets.UTF_8).split("\\r?\\n",2)[0];if(Statement.isBlink(Statement.csv(first))){names.add(name);files.add(file);}}catch(Exception ignored){}
   }}
   runOnUiThread(()->{if(isDestroyed())return;if(files.isEmpty()){toast("No Blink CSV headers detected in this folder");return;}new AlertDialog.Builder(this).setTitle("Blink reports found — select to review").setItems(names.toArray(new String[0]),(d,w)->readDoc(files.get(w))).setNegativeButton("Cancel",null).show();});
  }catch(Exception e){runOnUiThread(()->toast("Folder access unavailable. Choose the folder again."));}});
 }


 void imports(){
  HomeUi ui=new HomeUi(this);LinearLayout recommended=card(root);recommended.setBackground(shape(0xff203b34,22));
  label(recommended,"Recommended",12,ACCENT,true);label(recommended,"Import a Blink CSV",23,FG,true);label(recommended,"Export your transaction report from Blink as CSV. The app recognizes its columns automatically and lets you review the results before saving.",14,MUTED,false);ui.primary(recommended,"Choose Blink report",()->pick("*/*",PICK_DOC,false));
  LinearLayout c=card(root);ui.section(c,"Other ways to import",null,null);
  ui.tile(c,"import","Select screenshots","Choose one or more screenshots of your account",()->pick("image/*",PICK_IMAGE,true));
  if(!images.isEmpty()){
   label(c,images.size()+" screenshot(s) selected",14,ACCENT,true);button(c,"Read Hebrew + English locally",()->localOcr(null));button(c,"Share screenshots to ChatGPT",()->shareImages());button(c,"Read text on device",()->ocr(0,new StringBuilder()));
  }
  ui.divider(c);ui.tile(c,"import","PDF statement","Read embedded text or scan locally",()->pick("application/pdf",PICK_DOC,false));
  if(!new SyncPage(this).linked()){ui.divider(c);ui.tile(c,"chat","Paste ChatGPT JSON","Review extracted holdings and transactions",()->edit("","Review imported data",false));button(c,"Copy ChatGPT extraction prompt",()->copy(PROMPT));}
  LinearLayout d=card(root);ui.section(d,"Import tools",null,null);
  ui.tile(d,"import","Select report folder","Grant access to a folder containing reports",()->chooseReportFolder());ui.divider(d);
  ui.tile(d,"search","Scan selected folder for Blink CSV","Find matching reports and review them",()->{String path=getPreferences(0).getString("reportFolder","");scanReportFolder(path.isEmpty()?null:Uri.parse(path));});ui.divider(d);
  ui.tile(d,"tools","Enter holdings manually","Advanced: edit structured portfolio data",()->edit("{\"holdings\":[{\"symbol\":\"\",\"quantity\":null,\"value\":null,\"cost\":null,\"currency\":\"\"}]}","Review imported data",false));
  label(d,"Excel and generic CSV column mapping remain available in the report picker. Original files are not uploaded automatically.",12,MUTED,false);
 }
 void exports(){
  LinearLayout c=card(root);label(c,"Local backup and export",21,FG,true);label(c,"Preserved local data only",14,MUTED,false);
  if(!new SyncPage(this).linked()){button(c,"Copy report",()->copy(report()));button(c,"Share report",()->shareText(report()));}button(c,"Save JSON backup",()->{exportPending=data.toString();Intent i=new Intent(Intent.ACTION_CREATE_DOCUMENT).setType("application/json").putExtra(Intent.EXTRA_TITLE,"blink-gpt-portfolio.json").addCategory(Intent.CATEGORY_OPENABLE);startActivityForResult(i,SAVE);});
  button(c,"Import JSON backup",()->pick("application/json",PICK_DOC,false));
  button(root,"Clear all local portfolio data",()->new AlertDialog.Builder(this).setTitle(local("Delete local data?")).setMessage(local("This removes confirmed holdings and transactions from this device.")).setNegativeButton(local("Cancel"),null).setPositiveButton(local("Delete"),(d,w)->{data=new JSONObject();save();getPreferences(0).edit().remove("history").remove("plan").remove("excluded").remove("quotes").remove("returnLedger").remove("splits").remove("priceAlerts").remove("backgroundAlerts").apply();quotes=new JSONObject();AlertWorker.schedule(this,false);screen("Portfolio");}).show());
 }
 String report(){JSONObject export;try{export=new JSONObject(data.toString());if(marketEnabled()){export.put("marketEstimates",marketValuations());export.put("verifiedSplits",splitActions());if(quotes.has("USDILS=X"))export.put("usdIls",quotes.getJSONObject("USDILS=X"));}}catch(Exception e){export=data;}return "Analyze my confirmed Blink portfolio and separately labeled market estimates. Check quote timestamps and currency; regular-session prices may be delayed or cached. Net imported trades are not necessarily complete holdings. Do not infer missing cash, cost basis, or dividends from credits. Do not combine currencies without FX. Numeric strings represent imported decimals.\n\n"+export.toString();}
 void copy(String s){((android.content.ClipboardManager)getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("Blink GPT",s));toast("Copied. Paste into ChatGPT.");}
 void shareText(String s){startActivity(Intent.createChooser(new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT,s),"Share to ChatGPT"));}
 void shareImages(){if(images.isEmpty())return;copy(PROMPT);Intent i=new Intent(images.size()==1?Intent.ACTION_SEND:Intent.ACTION_SEND_MULTIPLE).setType("image/*").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION).putExtra(Intent.EXTRA_TEXT,PROMPT);if(images.size()==1)i.putExtra(Intent.EXTRA_STREAM,images.get(0));else i.putParcelableArrayListExtra(Intent.EXTRA_STREAM,images);ClipData clip=ClipData.newRawUri("Screenshot",images.get(0));for(int n=1;n<images.size();n++)clip.addItem(new ClipData.Item(images.get(n)));i.setClipData(clip);startActivity(Intent.createChooser(i,"Share screenshots to ChatGPT"));}
 void pick(String mime,int code,boolean multiple){Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT).setType(mime).addCategory(Intent.CATEGORY_OPENABLE).putExtra(Intent.EXTRA_ALLOW_MULTIPLE,multiple);startActivityForResult(i,code);}
 void handle(Intent i){String action=i.getAction();if(!Intent.ACTION_SEND.equals(action)&&!Intent.ACTION_SEND_MULTIPLE.equals(action))return;String type=i.getType();if("text/plain".equals(type)){CharSequence shared=i.getCharSequenceExtra(Intent.EXTRA_TEXT);if(shared!=null){screen("AI");new ChatStudio(this).paste(shared.toString());}i.setAction(null);return;}if(type!=null&&type.startsWith("image/")){images.clear();if(Intent.ACTION_SEND_MULTIPLE.equals(action)){ArrayList<Uri> list=i.getParcelableArrayListExtra(Intent.EXTRA_STREAM);if(list!=null)images.addAll(list);}else{Uri u=i.getParcelableExtra(Intent.EXTRA_STREAM);if(u!=null)images.add(u);}screen("Import");}else{Uri u=i.getParcelableExtra(Intent.EXTRA_STREAM);if(u!=null)readDoc(u);}i.setAction(null);}
 @Override protected void onActivityResult(int req,int result,Intent i){super.onActivityResult(req,result,i);if(req==88){if(result==RESULT_OK){screen("Home");handle(getIntent());}else finish();return;}if(req==89){if(result==RESULT_OK){getPreferences(0).edit().putBoolean("deviceLock",!getPreferences(0).getBoolean("deviceLock",false)).apply();PortfolioWidget.update(this);screen("Settings");}return;}if(result!=RESULT_OK||i==null)return;if(req==92&&i.getData()!=null){Uri tree=i.getData();try{getContentResolver().takePersistableUriPermission(tree,Intent.FLAG_GRANT_READ_URI_PERMISSION);getPreferences(0).edit().putString("reportFolder",tree.toString()).apply();}catch(Exception ignored){}scanReportFolder(tree);return;}if(req==PICK_IMAGE){images.clear();ClipData cl=i.getClipData();if(cl!=null){for(int n=0;n<cl.getItemCount();n++)images.add(cl.getItemAt(n).getUri());}else if(i.getData()!=null)images.add(i.getData());screen("Import");}else if(req==PICK_DOC&&i.getData()!=null)readDoc(i.getData());else if(req==SAVE&&i.getData()!=null){try(OutputStream out=getContentResolver().openOutputStream(i.getData())){out.write(exportPending.getBytes(StandardCharsets.UTF_8));toast("Backup saved");}catch(Exception e){toast("Could not save backup");}}}
 void ocr(int idx,StringBuilder out){if(idx>=images.size()){new AlertDialog.Builder(this).setTitle(local("Recognized text (review before using)")).setMessage(out.length()==0?"No text recognized":out.toString()).setNegativeButton(local("Close"),null).setPositiveButton(local("Copy prompt + text"),(d,w)->copy(PROMPT+"\n\n"+out)).show();return;}
  try{var recognizer=TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS);recognizer.process(InputImage.fromFilePath(this,images.get(idx))).addOnSuccessListener(t->{out.append("\nScreenshot ").append(idx+1).append("\n").append(t.getText());recognizer.close();ocr(idx+1,out);}).addOnFailureListener(e->{recognizer.close();out.append("\nScreenshot ").append(idx+1).append(": recognition failed\n");ocr(idx+1,out);});}catch(Exception e){out.append("\nUnreadable screenshot\n");ocr(idx+1,out);}
 }
 void readDoc(Uri u){if(busy){toast("An import is already running");return;}busy=true;toast("Reading file locally");io.execute(()->{try(InputStream in=getContentResolver().openInputStream(u)){byte[] bytes=Statement.read(in,Statement.LIMIT);String s=new String(bytes,StandardCharsets.UTF_8).trim();if(s.startsWith("{")){JSONObject parsed=new JSONObject(s);runOnUiThread(()->{busy=false;if("BlinkGPT-vault-1".equals(parsed.optString("format")))new ToolsPage(this).restore(s);else if(ChatProtocol.RESPONSE.equals(parsed.optString("schema"))){screen("AI");new ChatStudio(this).paste(s);}else if(ChatProtocol.REQUEST.equals(parsed.optString("schema")))toast("This is a ChatGPT request, not a broker import");else edit(s,"Review imported data",false);});}else if(s.startsWith("%PDF-")){String extracted;try{extracted=PdfText.extract(this,bytes);}catch(Exception e){extracted="";}final String txt=extracted;runOnUiThread(()->{busy=false;pdfReview(u,txt);});}else{var sheets=Statement.parse(bytes);runOnUiThread(()->{busy=false;chooseSheet(sheets);});}}catch(Exception e){runOnUiThread(()->{busy=false;toast("Import failed: "+e.getClass().getSimpleName()+". Use a UTF-8 CSV or standard XLSX.");});}});}
 void chooseSheet(Map<String,List<List<String>>> sheets){if(sheets.size()==1&&sheets.containsKey("CSV")&&Statement.isBlink(sheets.get("CSV"))){blinkImport(sheets.get("CSV"));return;}String[] keys=sheets.keySet().toArray(new String[0]);new AlertDialog.Builder(this).setTitle(local("Select worksheet")).setItems(keys,(d,w)->chooseHeader(sheets.get(keys[w]))).setNegativeButton(local("Cancel"),null).show();}

 void blinkImport(List<List<String>> rows){
  new AlertDialog.Builder(this).setTitle(local("Blink CSV detected\nConfirm report currency (not specified in CSV)")).setItems(new String[]{"USD — US dollars","ILS — Israeli shekels","Unknown — keep unclassified"},(d,w)->{
   try{
    String cc=new String[]{"USD","ILS","UNKNOWN"}[w];List<Map<String,Object>> parsed=Statement.blinkRows(rows,cc);
    JSONArray list=new JSONArray();StringBuilder preview=new StringBuilder();Map<String,java.math.BigDecimal> quantities=new TreeMap<>();
    java.math.BigDecimal deposits=java.math.BigDecimal.ZERO,credits=java.math.BigDecimal.ZERO,fees=java.math.BigDecimal.ZERO;
    for(Map<String,Object> r:parsed){
     JSONObject obj=new JSONObject(r);list.put(obj);String type=obj.optString("type");java.math.BigDecimal amount=new java.math.BigDecimal(obj.getString("amount"));
     if(type.equals("deposit"))deposits=deposits.add(amount);if(type.equals("credit"))credits=credits.add(amount);
     if(obj.has("fee"))fees=fees.add(new java.math.BigDecimal(obj.getString("fee")));
     if(type.equals("buy")||type.equals("sell")){String symbol=obj.getString("symbol");java.math.BigDecimal q=new java.math.BigDecimal(obj.getString("quantity")).abs();if(type.equals("sell"))q=q.negate();quantities.put(symbol,quantities.getOrDefault(symbol,java.math.BigDecimal.ZERO).add(q));}
    }
    preview.append(parsed.size()).append(" transactions • ").append(cc).append("\nDeposits: ").append(deposits.toPlainString()).append("\nCash credits: ").append(credits.toPlainString()).append("\nFees reported: ").append(fees.toPlainString());
    preview.append("\n\nNet shares in this report (not confirmed holdings):");for(var q:quantities.entrySet())preview.append("\n").append(q.getKey()).append(": ").append(q.getValue().stripTrailingZeros().toPlainString());
    if(!parsed.isEmpty()){JSONObject last=list.getJSONObject(list.length()-1);preview.append("\n\nCash balance on final CSV row: ").append(last.optString("cashBalance","Unknown")).append(" (").append(last.optString("date")).append(")");}
    preview.append("\n\nUnknown transaction types are retained. Cash credits are not classified as deposits or dividends. Reimported matching rows are skipped for the same currency; overlapping reports with indistinguishable rows may require review.");
    JSONObject draft=new JSONObject().put("transactions",list);
    new AlertDialog.Builder(this).setTitle(local("Review Blink report")).setMessage(preview.toString()).setNegativeButton(local("Cancel"),null).setNeutralButton(local("Inspect rows"),(a,b)->edit(draft.toString(),"Review Blink transactions",false)).setPositiveButton(local("Save transactions"),(a,b)->{try{validate(draft);merge(draft,false);if(new SyncPage(this).linked()){screen("Migration preview");toast("Saved locally. Review to sync.");}else{screen("Portfolio");toast("Blink report saved");}}catch(Exception e){toast("Unable to save report");}}).show();
   }catch(Exception e){toast("Blink CSV error: "+e.getMessage());}
  }).setNegativeButton(local("Cancel"),null).show();
 }
 void chooseHeader(List<List<String>> rows){if(rows.isEmpty()){toast("Empty worksheet");return;}int n=Math.min(rows.size(),25);String[] items=new String[n];for(int i=0;i<n;i++)items[i]=(i+1)+": "+String.join(" | ",rows.get(i));new AlertDialog.Builder(this).setTitle(local("Choose the column header row")).setItems(items,(d,w)->new AlertDialog.Builder(this).setTitle(local("What does this sheet contain?")).setItems(new String[]{"Transactions / activity","Current holdings"},(x,y)->map(rows,w,y==0)).show()).setNegativeButton(local("Cancel"),null).show();}
 static String norm(String s){return s.toLowerCase(Locale.ROOT).replaceAll("[\\s_\\-()/]+","");}
 static int detect(List<String> headers,String aliases){for(String a:aliases.split("\\|"))for(int i=0;i<headers.size();i++)if(norm(headers.get(i)).equals(norm(a)))return i+1;return 0;}
 void map(List<List<String>> rows,int header,boolean transactions){
  List<String> heads=rows.get(header);String[] keys=transactions?new String[]{"date","type","symbol","quantity","amount","currency","reference"}:new String[]{"symbol","quantity","value","cost","currency"};
  Map<String,String> aliases=new HashMap<>();aliases.put("date","date|trade date|transaction date|תאריך|תאריך פעולה");aliases.put("type","type|action|activity|transaction type|סוג פעולה|פעולה|סוג");aliases.put("symbol","symbol|ticker|security|סימול|נייר ערך|טיקר");aliases.put("quantity","quantity|qty|shares|כמות|יחידות");aliases.put("amount","amount|net amount|total|סכום|תמורה");aliases.put("value","value|market value|current value|שווי|שווי שוק|שווי נוכחי");aliases.put("cost","cost|cost basis|עלות|עלות כוללת");aliases.put("currency","currency|ccy|מטבע");aliases.put("reference","reference|id|transaction id|אסמכתא|מספר פעולה");
  ScrollView scroll=new ScrollView(this);LinearLayout content=column();content.setPadding(dp(18),dp(8),dp(18),dp(8));scroll.addView(content);Spinner[] selectors=new Spinner[keys.length];String[] options=new String[heads.size()+1];options[0]="Not present";for(int i=0;i<heads.size();i++)options[i+1]=(i+1)+". "+heads.get(i);
  label(content,"Verify each field. Missing data stays unknown. Dates from Excel may be raw serial numbers; correct them in review.",14,MUTED,false);
  for(int i=0;i<keys.length;i++){label(content,keys[i],15,FG,true);Spinner s=new Spinner(this);s.setAdapter(new ArrayAdapter<>(this,android.R.layout.simple_spinner_dropdown_item,options));s.setSelection(detect(heads,aliases.get(keys[i])));content.addView(s);selectors[i]=s;}
  new AlertDialog.Builder(this).setTitle(local("Map statement columns")).setView(scroll).setNegativeButton(local("Cancel"),null).setPositiveButton(local("Review"),(d,w)->{try{JSONArray list=new JSONArray();for(int r=header+1;r<rows.size();r++){JSONObject o=new JSONObject();boolean any=false;for(int j=0;j<keys.length;j++){int idx=selectors[j].getSelectedItemPosition()-1;if(idx<0||idx>=rows.get(r).size())continue;String v=rows.get(r).get(idx).trim();if(v.isEmpty())continue;any=true;if(keys[j].matches("quantity|amount|value|cost")){try{double num=Double.parseDouble(v.replace(",",""));if(!Double.isFinite(num))throw new NumberFormatException();o.put(keys[j],num);}catch(Exception e){o.put(keys[j],v);}}else o.put(keys[j],v);}if(any)list.put(o);}JSONObject draft=new JSONObject().put(transactions?"transactions":"holdings",list);edit(draft.toString(2),"Review "+list.length()+" imported rows",false);}catch(Exception e){toast("Could not map sheet");}}).show();
 }
 void edit(String initial,String title,boolean replaceAll){EditText input=new EditText(this);input.setGravity(Gravity.TOP);input.setTypeface(Typeface.MONOSPACE);input.setTextSize(13);input.setText(initial);input.setMinLines(9);input.setMaxLines(18);input.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE|android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);AlertDialog dialog=new AlertDialog.Builder(this).setTitle(title).setMessage(replaceAll?"Review and replace all saved data.":"Verify values, currencies and dates. Holdings replace the existing snapshot; transactions append. Empty arrays do not overwrite data.").setView(input).setNegativeButton(local("Cancel"),null).setPositiveButton(local("Review and save"),null).create();dialog.setOnShowListener(x->dialog.getButton(-1).setOnClickListener(v->{try{String raw=input.getText().toString().trim();if(raw.startsWith("\u0060\u0060\u0060"))raw=raw.replaceFirst("^\\x60{3}(json)?\\s*","").replaceFirst("\\s*\\x60{3}$","");JSONObject draft=new JSONObject(raw);validate(draft);new AlertDialog.Builder(this).setTitle(local("Confirm portfolio update")).setMessage(local("Holdings in import: ")+draft.optJSONArray("holdings")+"\n\nTransaction rows: "+(draft.optJSONArray("transactions")==null?0:draft.optJSONArray("transactions").length())).setNegativeButton(local("Back"),null).setPositiveButton(local("Save"),(a,b)->{try{merge(draft,replaceAll);dialog.dismiss();screen(new SyncPage(this).linked()?"Migration preview":"Portfolio");}catch(Exception e){toast("Could not save data");}}).show();}catch(Exception e){input.setError(e.getMessage());}}));dialog.show();}
 void validate(JSONObject o)throws Exception{
  if(!o.has("holdings")&&!o.has("transactions"))throw new IllegalArgumentException("Expected holdings or transactions array");
  for(String k:new String[]{"holdings","transactions"}){if(!o.has(k))continue;JSONArray a=o.getJSONArray(k);if(a.length()>50000)throw new IllegalArgumentException("Too many records");for(int i=0;i<a.length();i++){JSONObject row=a.getJSONObject(i);String[] nums=k.equals("holdings")?new String[]{"quantity","value","cost"}:new String[]{"quantity","amount","averagePrice","fee","cashBalance"};for(String n:nums)if(row.has(n)&&!row.isNull(n)&&!Double.isFinite(row.optDouble(n,Double.NaN)))throw new IllegalArgumentException("Row "+(i+1)+": fix "+n+" or set it to null");if(k.equals("holdings")&&val(row,"symbol").trim().isEmpty())throw new IllegalArgumentException("Holding "+(i+1)+": symbol required");}}
 }
 void merge(JSONObject draft,boolean replace)throws Exception{if(replace){data=draft;save();return;}JSONArray h=draft.optJSONArray("holdings");if(h!=null&&h.length()>0){data.put("holdings",h);data.remove("asOf");if(draft.has("asOf")&&!draft.isNull("asOf"))data.put("asOf",draft.get("asOf"));}
  JSONArray tx=draft.optJSONArray("transactions");if(tx!=null&&tx.length()>0){JSONArray all=arr("transactions");Set<String> ids=new HashSet<>();for(int i=0;i<all.length();i++){JSONObject row=all.getJSONObject(i);String id=val(row,"reference");if(!id.isEmpty())ids.add(id+"|"+val(row,"currency"));}for(int i=0;i<tx.length();i++){JSONObject row=tx.getJSONObject(i);String id=val(row,"reference");if(id.isEmpty()||ids.add(id+"|"+val(row,"currency")))all.put(row);}data.put("transactions",all);}
  save();
 }
}
