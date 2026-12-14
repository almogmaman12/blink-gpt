package com.blinkgpt.app;

import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.content.res.ColorStateList;
import android.view.*;
import android.widget.*;
import org.json.*;
import java.util.*;

final class HomeUi {
 final MainActivity a;
 final ToolsPage tools;
 static final int FG=MainActivity.FG,MUTED=MainActivity.MUTED,ACCENT=MainActivity.ACCENT;
 static final int SURFACE=0xff182331,STROKE=0xff2b3a49;
 HomeUi(MainActivity a){this.a=a;tools=new ToolsPage(a);}
 static final String[] DEST={"Home","Portfolio","Insights","Settings"};
 static final String[] ICONS={"home","chart","chat","settings"};
 static int selected(String page){
  if(Arrays.asList("Portfolio","Holdings","Activity","Performance","Plan").contains(page))return 1;
  if(page.startsWith("Tool:")||Arrays.asList("Insights","AI","Research","Tools").contains(page))return 2;
  if(Arrays.asList("Home","Import").contains(page))return 0;
  return 3;
 }
 void shell(String page){
  boolean rtl=a.getPreferences(0).getBoolean("hebrewUi",false);
  LinearLayout outer=a.column();outer.setBackgroundColor(MainActivity.BG);outer.setLayoutDirection(rtl?View.LAYOUT_DIRECTION_RTL:View.LAYOUT_DIRECTION_LTR);
  a.setContentView(outer);
  LinearLayout header=new LinearLayout(a);header.setGravity(Gravity.CENTER_VERTICAL);header.setPadding(a.dp(20),a.dp(12),a.dp(20),a.dp(8));outer.addView(header);
  LinearLayout brand=a.column();header.addView(brand,new LinearLayout.LayoutParams(0,-2,1));
  TextView logo=a.text("BLINK GPT",12,ACCENT,true);logo.setLetterSpacing(.13f);brand.addView(logo);
  TextView title=a.text(page.equals("AI")?"ChatGPT":page.startsWith("Tool:")?page.substring(5):page,26,FG,true);title.setMaxLines(2);brand.addView(title);
  if(!Arrays.asList(DEST).contains(page)){TextView back=a.text(rtl?"›":"‹",30,FG,true);back.setContentDescription(a.local("Back"));back.setGravity(Gravity.CENTER);back.setBackground(a.shape(SURFACE,16));header.addView(back,new LinearLayout.LayoutParams(a.dp(48),a.dp(48)));back.setOnClickListener(v->a.onBackPressed());}
  ScrollView scroll=new ScrollView(a);scroll.setFillViewport(true);scroll.setClipToPadding(false);scroll.setVerticalScrollBarEnabled(false);outer.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
  FrameLayout center=new FrameLayout(a);scroll.addView(center,new ScrollView.LayoutParams(-1,-2));
  a.root=a.column();a.root.setPadding(a.dp(18),a.dp(4),a.dp(18),a.dp(20));int available=a.getResources().getDisplayMetrics().widthPixels;FrameLayout.LayoutParams cp=new FrameLayout.LayoutParams(Math.min(available,a.dp(720)),-2,Gravity.TOP|Gravity.CENTER_HORIZONTAL);center.addView(a.root,cp);a.pageScroll=scroll;
  LinearLayout nav=new LinearLayout(a);nav.setBackgroundColor(0xff101e28);nav.setPadding(a.dp(4),a.dp(8),a.dp(4),a.dp(8));outer.addView(nav,new LinearLayout.LayoutParams(-1,-2));
  int selected=selected(page);
  for(int i=0;i<DEST.length;i++){
   final String target=DEST[i];boolean active=selected==i;
   LinearLayout item=a.column();item.setGravity(Gravity.CENTER);item.setMinimumHeight(a.dp(58));item.setContentDescription(a.local(DEST[i]));item.setSelected(active);item.setFocusable(true);
   Icon icon=new Icon(a,ICONS[i],active?ACCENT:MUTED);if(active)icon.setBackground(a.shape(0xff214037,20));item.addView(icon,new LinearLayout.LayoutParams(a.dp(50),a.dp(30)));
   TextView label=a.text(DEST[i],11,active?ACCENT:MUTED,active);label.setGravity(Gravity.CENTER);label.setPadding(0,a.dp(3),0,0);item.addView(label,new LinearLayout.LayoutParams(-1,-2));
   nav.addView(item,new LinearLayout.LayoutParams(0,-2,1));item.setOnClickListener(v->a.screen(target));
  }
 }
 LinearLayout row(LinearLayout parent){LinearLayout l=new LinearLayout(a);l.setGravity(Gravity.CENTER_VERTICAL);parent.addView(l,new LinearLayout.LayoutParams(-1,-2));return l;}
 void divider(LinearLayout p){View v=new View(a);v.setBackgroundColor(STROKE);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,a.dp(1));lp.setMargins(0,a.dp(8),0,a.dp(8));p.addView(v,lp);}
 void section(LinearLayout p,String title,String action,Runnable r){LinearLayout l=row(p);TextView name=a.text(title,19,FG,true);l.addView(name,new LinearLayout.LayoutParams(0,-2,1));if(action!=null){TextView link=a.text(action,13,ACCENT,true);link.setGravity(Gravity.CENTER);link.setMinHeight(a.dp(48));link.setPadding(a.dp(8),0,a.dp(8),0);l.addView(link);link.setOnClickListener(v->r.run());}}
 void primary(LinearLayout p,String label,Runnable run){com.google.android.material.button.MaterialButton b=new com.google.android.material.button.MaterialButton(a);b.setText(a.local(label));b.setAllCaps(false);b.setTextColor(0xff10251d);b.setTextSize(15);b.setTypeface(Typeface.DEFAULT,Typeface.BOLD);b.setCornerRadius(a.dp(16));b.setBackgroundTintList(ColorStateList.valueOf(ACCENT));b.setMinHeight(a.dp(50));LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.setMargins(0,a.dp(10),0,a.dp(4));p.addView(b,lp);b.setOnClickListener(v->run.run());}
 void tile(LinearLayout parent,String icon,String title,String detail,Runnable run){
  LinearLayout l=row(parent);l.setMinimumHeight(a.dp(62));l.setPadding(a.dp(4),a.dp(7),a.dp(4),a.dp(7));l.setBackgroundResource(android.R.drawable.list_selector_background);l.setFocusable(true);l.setContentDescription(a.local(title)+". "+a.local(detail));
  Icon image=new Icon(a,icon,ACCENT);image.setBackground(a.shape(0xff203a35,14));l.addView(image,new LinearLayout.LayoutParams(a.dp(42),a.dp(42)));
  LinearLayout words=a.column();words.setPaddingRelative(a.dp(12),0,a.dp(8),0);l.addView(words,new LinearLayout.LayoutParams(0,-2,1));words.addView(a.text(title,16,FG,true));TextView sub=a.text(detail,12,MUTED,false);sub.setPadding(0,a.dp(3),0,0);words.addView(sub);
  TextView chevron=a.text(a.getPreferences(0).getBoolean("hebrewUi",false)?"‹":"›",22,MUTED,false);l.addView(chevron);l.setOnClickListener(v->run.run());
 }
 String money(double x){return String.format(Locale.US,"%,.2f",x);}
 void home(){
  if(new SyncPage(a).linked()){new CloudDashboard(a).home();return;}
  new CloudDashboard(a).status();
  JSONArray positions=a.marketPositions(),values=a.marketEnabled()?a.marketValuations():new JSONArray();int warnings=a.positionWarnings;
  TreeMap<String,Double> totals=new TreeMap<>();int priced=0;long oldest=Long.MAX_VALUE;
  for(int i=0;i<values.length();i++){JSONObject v=values.optJSONObject(i);if(v==null)continue;double amount=v.optDouble("estimatedValue",Double.NaN);String cc=v.optString("currency");if(!Double.isFinite(amount)||cc.isEmpty())continue;totals.merge(cc,amount,Double::sum);priced++;oldest=Math.min(oldest,v.optLong("quoteTime",0));}
  boolean market=!totals.isEmpty(),partial=market&&(priced<positions.length()||warnings>0);
  if(!market){JSONArray h=a.arr("holdings");int valid=0;for(int i=0;i<h.length();i++){JSONObject v=h.optJSONObject(i);if(v==null)continue;double amount=v.optDouble("value",Double.NaN);String cc=v.optString("currency");if(Double.isFinite(amount)&&!cc.isEmpty()){totals.merge(cc,amount,Double::sum);valid++;}}partial=valid<h.length();}
  LinearLayout hero=a.card(a.root);GradientDrawable gradient=new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{0xff224338,0xff172a30,0xff17222e});gradient.setCornerRadius(a.dp(24));gradient.setStroke(a.dp(1),0xff3a5a50);hero.setBackground(gradient);hero.setPadding(a.dp(20),a.dp(18),a.dp(20),a.dp(18));
  a.label(hero,market?(partial?"Partial securities value":"Estimated securities value"):(partial?"Partial imported snapshot":"Imported snapshot"),14,0xffc1d7cc,true);
  if(totals.isEmpty()){a.label(hero,"No valuation yet",29,FG,true);a.label(hero,positions.length()==0?"Import your Blink report to get started.":"Enable market prices to value your positions.",14,MUTED,false);}
  else for(var e:totals.entrySet()){TextView amount=a.text((e.getKey().equals("USD")?"$":e.getKey()+" ")+money(e.getValue()),34,FG,true);amount.setTextDirection(View.TEXT_DIRECTION_LTR);hero.addView(amount);}
  if(market){a.label(hero,"Oldest quote: "+a.quoteDate(oldest)+" • "+(a.arr("holdings").length()>0?"confirmed shares":"trade-derived shares"),12,0xffc1d7cc,false);a.label(hero,"Excludes cash • quotes may be delayed",12,MUTED,false);}
  else if(!totals.isEmpty())a.label(hero,"As of: "+a.data.optString("asOf","Not specified")+" • imported, not live",12,MUTED,false);
  if(warnings>0)a.label(hero,"Some inconsistent positions were omitted. Review data quality.",13,0xffffcf94,false);
  JSONArray history=tools.history();if(market&&history.length()>1&&totals.size()==1&&totals.containsKey("USD")){hero.addView(new Sparkline(a,history),new LinearLayout.LayoutParams(-1,a.dp(90)));a.label(hero,"Recorded USD securities snapshots • not investment return",11,0xffc1d7cc,false);}
  if(!a.marketEnabled())primary(hero,positions.length()==0&&a.arr("transactions").length()==0?"Import Blink report":"Enable market prices",()->{if(positions.length()==0&&a.arr("transactions").length()==0){a.screen("Import");return;}new android.app.AlertDialog.Builder(a).setTitle(a.local("Enable market prices")).setMessage(a.local("Only ticker symbols are sent to the quote provider. Prices may be delayed or unavailable.")).setNegativeButton(a.local("Cancel"),null).setPositiveButton(a.local("Enable market prices"),(d,w)->{a.getPreferences(0).edit().putBoolean("marketEnabled",true).apply();AlertWorker.schedule(a,a.getPreferences(0).getBoolean("backgroundAlerts",false));a.requestQuotes(true);a.screen("Home");}).show();});
  else primary(hero,a.quoteBusy?"Refreshing…":"Refresh prices",()->{a.requestQuotes(true);a.screen("Home");});
  LinearLayout holdings=a.card(a.root);section(holdings,"Holdings","See all",()->a.screen("Holdings"));
  if(positions.length()==0)a.label(holdings,"No positions imported yet",14,MUTED,false);
  Map<Integer,JSONObject> by=new HashMap<>();for(int i=0;i<values.length();i++){JSONObject q=values.optJSONObject(i);if(q!=null)by.put(q.optInt("positionIndex",-1),q);}
  for(int i=0;i<Math.min(positions.length(),5);i++){JSONObject p=positions.optJSONObject(i);if(p==null)continue;if(i>0)divider(holdings);position(holdings,p,by.get(i));}
  LinearLayout recent=a.card(a.root);section(recent,"Recent activity","See all",()->a.screen("Activity"));JSONArray tx=a.arr("transactions");
  if(tx.length()==0)a.label(recent,"No transactions imported yet",14,MUTED,false);else for(int index:recentIndices(tx,3)){JSONObject p=tx.optJSONObject(index);if(p!=null){transaction(recent,p);divider(recent);}}
 }
 void migrationPreview(){
  MigrationPreview.Summary preview=MigrationPreview.inspect(a.data);
  LinearLayout overview=a.card(a.root);
  a.label(overview,"Review local records before preparing a cloud update.",14,MUTED,false);
  a.label(overview,a.local("Holdings ready for review")+"  "+preview.readyHoldings()+" / "+preview.holdings(),16,FG,true);
  a.label(overview,a.local("Transactions ready for review")+"  "+preview.readyTransactions()+" / "+preview.transactions(),16,FG,true);
  if(preview.holdings()+preview.transactions()==0&&preview.issueCount()==0){
   a.label(overview,"No portfolio records to preview.",14,MUTED,false);
  }
  if(preview.issueCount()>0){
   LinearLayout review=a.card(a.root);
   section(review,"Needs review",null,null);
   for(MigrationPreview.Issue issue:preview.issues()){
    String row=a.local(issue.section())+(issue.row()==0?"":" "+issue.row());
    a.label(review,row+" · "+a.local(issue.reason()),14,FG,false);
   }
   if(preview.issueCount()>preview.issues().size()){
    a.label(review,a.local("Records needing review")+"  "+preview.issueCount(),13,MUTED,false);
   }
  }
  SyncPage sync=new SyncPage(a);
  if(sync.linked()){
   if(preview.holdings()>0&&preview.readyHoldings()==preview.holdings()) {
    a.button(overview,"Review holdings for sync",()->sync.proposeMigration(true));
   }
   if(preview.transactions()>0&&preview.readyTransactions()==preview.transactions()) {
    a.button(overview,"Review transactions for sync",()->sync.proposeMigration(false));
   }
  } else {
   a.button(overview,"Portfolio sync",()->a.screen("Portfolio sync"));
  }

 }
 void portfolioOverview(){
  if(new SyncPage(a).linked()){new CloudDashboard(a).portfolio();return;}
  LinearLayout card=a.card(a.root);
  tile(card,"chart","Performance & allocation","History, allocation and returns",()->a.screen("Performance"));
  divider(card);
  tile(card,"import","Transaction history","Search your imported transactions",()->a.screen("Activity"));
  divider(card);
  tile(card,"plan","Monthly investment plan","Budget, targets and contribution planning",()->a.screen("Plan"));
  holdings();
 }
 void insights(){
  if(new SyncPage(a).linked()){new CloudDashboard(a).insights();return;}
  new CloudDashboard(a).status();
  LinearLayout card=a.card(a.root);
  tile(card,"chat","ChatGPT","Review your portfolio with ChatGPT",()->a.screen("AI"));
  divider(card);
  tile(card,"search","Research","Market research and saved analyses",()->a.screen("Research"));
  divider(card);
  tile(card,"tools","Tools","Watchlist, financial calendar and analysis",()->a.screen("Tools"));
 }
 static List<Integer> recentIndices(JSONArray tx,int limit){List<Integer> indices=new ArrayList<>();for(int i=0;i<tx.length();i++)if(tx.optJSONObject(i)!=null)indices.add(i);indices.sort((x,y)->{String dx=tx.optJSONObject(x).optString("date"),dy=tx.optJSONObject(y).optString("date");int c=dy.compareTo(dx);return c==0?Integer.compare(y,x):c;});return indices.subList(0,Math.min(indices.size(),limit));}
 void position(LinearLayout parent,JSONObject p,JSONObject q){
  LinearLayout l=row(parent);String ticker=p.optString("symbol","?");
  TextView avatar=a.text(ticker.substring(0,Math.min(2,ticker.length())),14,ACCENT,true);avatar.setGravity(Gravity.CENTER);avatar.setBackground(a.shape(0xff263d3b,13));l.addView(avatar,new LinearLayout.LayoutParams(a.dp(42),a.dp(42)));
  LinearLayout center=a.column();center.setPaddingRelative(a.dp(10),0,a.dp(8),0);l.addView(center,new LinearLayout.LayoutParams(0,-2,1));center.addView(a.text(ticker,16,FG,true));if(!p.isNull("quantity"))center.addView(a.text(p.optString("quantity")+" "+a.local("shares"),12,MUTED,false));else center.addView(a.text("Quantity not recorded",12,MUTED,false));
  double value=q==null?p.optDouble("value",Double.NaN):q.optDouble("estimatedValue",Double.NaN);String cc=q==null?p.optString("currency"):q.optString("currency");LinearLayout end=a.column();end.setGravity(Gravity.END);l.addView(end);
  TextView price=a.text(Double.isFinite(value)?cc+" "+money(value):"—",15,FG,true);price.setTextDirection(View.TEXT_DIRECTION_LTR);end.addView(price);if(Double.isFinite(value))end.addView(a.text(q==null?a.local("Recorded value"):a.local("Market estimate"),11,MUTED,false));
 }
 void transaction(LinearLayout parent,JSONObject t){LinearLayout l=row(parent);String type=t.optString("type","other");Icon icon=new Icon(a,type.equals("buy")||type.equals("deposit")?"import":"chart",MUTED);icon.setBackground(a.shape(SURFACE,12));l.addView(icon,new LinearLayout.LayoutParams(a.dp(38),a.dp(38)));LinearLayout words=a.column();words.setPaddingRelative(a.dp(10),0,a.dp(8),0);l.addView(words,new LinearLayout.LayoutParams(0,-2,1));words.addView(a.text(a.local(type)+" "+(t.isNull("symbol")?"":t.optString("symbol","")),14,FG,true));words.addView(a.text(t.optString("date","—"),12,MUTED,false));String currency=t.optString("currency",""),amount=t.optString("amount","—");TextView v=a.text(currency+" "+amount,14,FG,true);v.setTextDirection(View.TEXT_DIRECTION_LTR);l.addView(v);}

 void holdings(){
  JSONArray positions=a.marketPositions(),values=a.marketEnabled()?a.marketValuations():new JSONArray();
  LinearLayout overview=a.card(a.root);section(overview,"Your positions",null,null);a.label(overview,a.arr("holdings").length()>0?"Confirmed imported quantities":"Estimated quantities from net imported trades",13,MUTED,false);if(a.positionWarnings>0)a.label(overview,"Inconsistent positions omitted; verify your data.",13,0xffffcf94,false);
  if(positions.length()==0){a.label(overview,"No positions imported yet",14,MUTED,false);primary(overview,"Import Blink report",()->a.screen("Import"));}
  Map<Integer,JSONObject> by=new HashMap<>();for(int i=0;i<values.length();i++){JSONObject q=values.optJSONObject(i);if(q!=null)by.put(q.optInt("positionIndex",-1),q);}
  for(int i=0;i<positions.length();i++){JSONObject p=positions.optJSONObject(i);if(p==null)continue;if(i>0)divider(overview);JSONObject q=by.get(i);position(overview,p,q);
   if(q!=null){a.label(overview,"Quote "+q.optString("currency")+" "+money(q.optDouble("price"))+" • "+a.quoteDate(q.optLong("quoteTime")),12,MUTED,false);if(q.has("estimatedUnrealizedPL")){double pl=q.optDouble("estimatedUnrealizedPL");a.label(overview,"Estimated P/L: "+q.optString("currency")+" "+money(pl),13,pl>=0?ACCENT:0xffff9d9d,true);}if(!q.optBoolean("currencyMatches"))a.label(overview,"Currency differs or is unconfirmed; no cost comparison.",12,MUTED,false);}
   else if(p.has("cost"))a.label(overview,"Imported cost: "+p.optString("currency")+" "+p.optString("cost"),12,MUTED,false);
  }
  a.marketCard();
  LinearLayout manage=a.card(a.root);section(manage,"Manage portfolio data",null,null);tile(manage,"import","Import portfolio data","Update your holdings and transactions",()->a.screen("Import"));divider(manage);tile(manage,"plan","Edit or review saved JSON","Advanced portfolio data editor",()->a.edit(a.data.toString(),"Replace saved data",true));divider(manage);tile(manage,"chart","Transaction history","Search your imported transactions",()->a.screen("Activity"));
 }

 void activity(){CloudDashboard dashboard=new CloudDashboard(a);dashboard.status();LinearLayout c=a.card(a.root);section(c,"Transaction history",null,null);JSONArray tx=dashboard.sync.linked()?CloudDashboard.array(dashboard.state,"transactions"):a.arr("transactions");EditText query=new EditText(a);query.setSingleLine(true);query.setHint(a.local("Search symbol, date or type"));c.addView(query);LinearLayout list=a.column();c.addView(list);List<Integer> ordered=recentIndices(tx,tx.length());Runnable render=()->{list.removeAllViews();String search=query.getText().toString().trim().toLowerCase(Locale.ROOT);int shown=0,matched=0;for(int i:ordered){JSONObject t=tx.optJSONObject(i);if(t==null||!t.toString().toLowerCase(Locale.ROOT).contains(search))continue;matched++;if(shown>=100)continue;transaction(list,t);a.label(list,"Shares "+a.show(t,"quantity")+" • Price "+a.show(t,"averagePrice")+" • Fee "+a.show(t,"fee")+" • Cash "+a.show(t,"cashBalance"),12,MUTED,false);divider(list);shown++;}a.label(list,shown+" / "+matched+" matching transactions",12,MUTED,false);};query.addTextChangedListener(new android.text.TextWatcher(){public void beforeTextChanged(CharSequence s,int start,int count,int after){}public void onTextChanged(CharSequence s,int start,int before,int count){render.run();}public void afterTextChanged(android.text.Editable e){}});render.run();if(!dashboard.sync.linked())a.button(c,"Export complete history",()->a.screen("Export"));}
 void more(){LinearLayout c=a.card(a.root);section(c,"Manage",null,null);tile(c,"import","Import","Add reports and screenshots",()->a.screen("Import"));divider(c);tile(c,"export","Export","Share or back up portfolio data",()->a.screen("Export"));divider(c);tile(c,"tools","Tools","Calculators, ETF research and more",()->a.screen("Tools"));divider(c);tile(c,"settings","Settings","Privacy, alerts, language and updates",()->a.screen("Settings"));a.label(a.root,"Read-only • No brokerage login • No automatic trades",12,MUTED,false);}
 static final class Icon extends View {
  final String kind;final Paint p=new Paint(3);final int color;
  Icon(android.content.Context c,String kind,int color){super(c);this.kind=kind;this.color=color;setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);}
  protected void onDraw(Canvas c){super.onDraw(c);float unit=Math.min(getWidth(),getHeight())/32f;c.save();c.translate(getWidth()/2f-12*unit,getHeight()/2f-12*unit);c.scale(unit,unit);p.setColor(color);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(1.8f);p.setStrokeCap(Paint.Cap.ROUND);p.setStrokeJoin(Paint.Join.ROUND);
   switch(kind){
    case "home": path(c,new float[]{3,11,12,3,21,11,19,11,19,21,14,21,14,15,10,15,10,21,5,21,5,11,3,11});break;
    case "chat": c.drawRoundRect(3,4,21,18,4,4,p);path(c,new float[]{8,18,5,22,5,17});c.drawLine(8,10,16,10,p);c.drawLine(8,13,13,13,p);break;
    case "search": c.drawCircle(10,10,6.5f,p);c.drawLine(15,15,21,21,p);break;
    case "plan": c.drawRoundRect(3,5,21,21,3,3,p);c.drawLine(3,10,21,10,p);c.drawLine(8,3,8,7,p);c.drawLine(16,3,16,7,p);path(c,new float[]{8,15,11,18,16,13});break;
    case "more":p.setStyle(Paint.Style.FILL);for(int i=5;i<=19;i+=7)c.drawCircle(i,12,1.6f,p);break;
    case "import":path(c,new float[]{12,3,12,16,7,11,12,16,17,11});path(c,new float[]{4,15,4,21,20,21,20,15});break;
    case "export":path(c,new float[]{12,16,12,3,7,8,12,3,17,8});path(c,new float[]{4,15,4,21,20,21,20,15});break;
    case "chart":path(c,new float[]{3,4,3,21,21,21});path(c,new float[]{6,16,11,11,15,14,21,6});break;
    case "settings": c.drawCircle(12,12,4,p);c.drawCircle(12,12,9,p);for(int i=0;i<8;i++){double r=i*Math.PI/4;c.drawLine(12+(float)Math.cos(r)*9,12+(float)Math.sin(r)*9,12+(float)Math.cos(r)*11,12+(float)Math.sin(r)*11,p);}break;
    default:for(int x=4;x<=14;x+=10)for(int y=4;y<=14;y+=10)c.drawRoundRect(x,y,x+6,y+6,1,1,p);
   }c.restore();}
  void path(Canvas c,float[] coords){Path pth=new Path();pth.moveTo(coords[0],coords[1]);for(int i=2;i<coords.length;i+=2)pth.lineTo(coords[i],coords[i+1]);c.drawPath(pth,p);}
 }
 static final class Sparkline extends View {
  final JSONArray rows;final Paint p=new Paint(3);Sparkline(android.content.Context c,JSONArray rows){super(c);this.rows=rows;setContentDescription("Recorded securities value history");}
  protected void onDraw(Canvas c){List<Double> values=new ArrayList<>();for(int i=0;i<rows.length();i++){JSONObject r=rows.optJSONObject(i);if(r!=null&&Double.isFinite(r.optDouble("value",Double.NaN)))values.add(r.optDouble("value"));}if(values.size()<2)return;double min=Collections.min(values),max=Collections.max(values),span=Math.max(.00001,max-min);float w=getWidth(),h=getHeight(),pad=6;Path line=new Path();for(int i=0;i<values.size();i++){float x=pad+(w-2*pad)*i/(values.size()-1),y=h-pad-(float)((values.get(i)-min)/span)*(h-2*pad);if(max==min)y=h/2;if(i==0)line.moveTo(x,y);else line.lineTo(x,y);}Path fill=new Path(line);fill.lineTo(w-pad,h);fill.lineTo(pad,h);fill.close();p.setStyle(Paint.Style.FILL);p.setShader(new LinearGradient(0,0,0,h,0x4876dfb2,0x0076dfb2,Shader.TileMode.CLAMP));c.drawPath(fill,p);p.setShader(null);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(3);p.setColor(ACCENT);p.setStrokeJoin(Paint.Join.ROUND);c.drawPath(line,p);}
 }
}
