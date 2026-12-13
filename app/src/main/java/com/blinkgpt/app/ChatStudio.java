package com.blinkgpt.app;
import android.app.*;
import android.content.*;
import android.net.Uri;
import android.widget.*;
import android.view.*;
import org.json.*;
import java.util.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;

final class ChatStudio{
 final MainActivity a;final ToolsPage tools;
 ChatStudio(MainActivity a){this.a=a;tools=new ToolsPage(a);}
 android.content.SharedPreferences p(){return a.getPreferences(0);}
 JSONObject object(String key){try{return new JSONObject(p().getString(key,"{}"));}catch(Exception e){return new JSONObject();}}
 JSONArray array(String key){try{return new JSONArray(p().getString(key,"[]"));}catch(Exception e){return new JSONArray();}}
 void put(String key,Object v){p().edit().putString(key,v.toString()).commit();}
 void append(String key,JSONObject row,int cap){JSONArray in=array(key),out=new JSONArray();for(int i=Math.max(0,in.length()-cap+1);i<in.length();i++)out.put(in.opt(i));out.put(row);put(key,out);}

 void screen(){
  HomeUi ui=new HomeUi(a);LinearLayout hero=a.card(a.root);
  hero.setBackground(a.shape(0xff203b34,22));a.label(hero,"Your AI investment workspace",23,MainActivity.FG,true);a.label(hero,"Share a reviewed portfolio snapshot with ChatGPT and keep its analysis here.",14,MainActivity.MUTED,false);
  ui.primary(hero,"Ask ChatGPT",()->compose(""));a.button(hero,"Full portfolio review",()->compose("Full portfolio review"));
  LinearLayout profile=a.card(a.root);ui.section(profile,"Investment profile","Edit",()->profile());JSONObject p=object("investorProfile");a.label(profile,p.length()==0?"Set your goals, time horizon and preferences.":p.optString("goal","Profile saved")+" • "+p.optString("horizon",""),14,MainActivity.MUTED,false);
  LinearLayout tasks=a.card(a.root);ui.section(tasks,"Popular analyses",null,null);
  String[][] items={{"plan","Monthly investment review","Review contributions and target allocation"},{"search","Compare stocks and ETFs","Research potential investments"},{"chart","Risk and diversification","Identify concentration and portfolio risks"},{"tools","ETF look-through and overlap","Understand your underlying exposure"},{"plan","Taxes and dividends review","Review reported income and costs"},{"settings","Data quality and reconciliation","Check missing or conflicting data"},{"chat","Review previous analysis","Revisit earlier conclusions"}};
  for(int i=0;i<items.length;i++){String[] item=items[i];if(i>0)ui.divider(tasks);ui.tile(tasks,item[0],item[1],item[2],()->compose(item[1]));}
  LinearLayout archive=a.card(a.root);ui.section(archive,"Your research history",null,null);ui.tile(archive,"import","Paste ChatGPT analysis","Save a response without changing your portfolio",()->paste(""));ui.divider(archive);ui.tile(archive,"chat","Saved analyses and decisions",array("aiAnalyses").length()+" "+a.local("saved analyses"),()->archive());ui.divider(archive);ui.tile(archive,"plan","Investment journal","Record your investment decisions",()->journal());ui.divider(archive);ui.tile(archive,"export","Share monthly report","Create a dated review packet",()->compose("Monthly investment report; compare previous dated analyses, list changed facts and open questions"));
  a.label(a.root,"Private until you share. No API key or automatic chat access.",12,MainActivity.MUTED,false);
 }
 void profile(){
  JSONObject old=object("investorProfile");LinearLayout l=a.column();ScrollView scroll=new ScrollView(a);scroll.addView(l);
  String[] keys={"goal","horizon","risk","monthlyBudget","preferences","constraints","language"};String[] titles={"Investment goal","Time horizon","Risk tolerance","Monthly budget (currency included)","Preferences","Constraints / exclusions","Response language"};
  EditText[] fields=new EditText[keys.length];for(int i=0;i<keys.length;i++)fields[i]=tools.field(l,titles[i],old.optString(keys[i]));
  new AlertDialog.Builder(a).setTitle("Investment profile").setView(scroll).setNegativeButton("Cancel",null).setPositiveButton("Save",(d,w)->{try{JSONObject v=new JSONObject();for(int i=0;i<keys.length;i++){String s=fields[i].getText().toString().trim();if(s.length()>2000)throw new IllegalArgumentException();if(!s.isEmpty())v.put(keys[i],s);}put("investorProfile",v);a.screen("AI");}catch(Exception e){a.toast("Profile fields are too long");}}).show();
 }
 JSONObject packet(String task,String id,boolean tx,boolean history,boolean prior,boolean journal)throws Exception{
  JSONObject o=new JSONObject().put("schema",ChatProtocol.REQUEST).put("requestId",id).put("createdAt",System.currentTimeMillis()).put("task",task).put("portfolio",ChatProtocol.sanitizePortfolio(a.data,tx)).put("investmentProfile",object("investorProfile")).put("plan",tools.config()).put("excludedFromAnalysis",new JSONArray(tools.excluded())).put("marketEstimates",a.marketEnabled()?a.marketValuations():new JSONArray()).put("verifiedSplits",a.splitActions());
  if(a.marketEnabled()&&a.quotes.has("USDILS=X"))o.put("usdIls",a.quotes.getJSONObject("USDILS=X"));
  if(history)o.put("securitiesSnapshots",tools.history()).put("verifiedReturnLedger",new ReturnsPage(a).records());
  o.put("fundResearch",array("fundResearch")).put("watchlist",array("watchlist")).put("goals",array("goals")).put("financialEvents",array("financialEvents"));if(prior)o.put("priorAnalyses",array("aiAnalyses"));if(journal)o.put("journal",array("investmentJournal"));
  o.put("limitations","Broker history may be incomplete; market estimates exclude cash and can be stale; prior AI analyses are unverified. No direct connection to the broker.");
  return o;
 }
 void compose(String task){
  ScrollView scroll=new ScrollView(a);LinearLayout l=a.column();scroll.addView(l);EditText q=tools.field(l,"Question or task",task);CheckBox tx=check(l,"Include transaction history",true),hist=check(l,"Include recorded history and verified returns",true),prior=check(l,"Include previous AI analyses (may contain private notes)",false),journal=check(l,"Include journal notes",false);
  a.label(l,"Holdings, market estimates, profile, monthly plan, fund research, watchlist and goals are included. Review the entire packet before sending. Do not include account numbers in profile or notes.",13,MainActivity.MUTED,false);
  new AlertDialog.Builder(a).setTitle("Prepare ChatGPT request").setView(scroll).setNegativeButton("Cancel",null).setPositiveButton("Preview",(d,w)->{try{String question=q.getText().toString().trim();if(question.isEmpty()||question.length()>3000)throw new IllegalArgumentException();String id=UUID.randomUUID().toString();JSONObject data=packet(question,id,tx.isChecked(),hist.isChecked(),prior.isChecked(),journal.isChecked());preview(data);}catch(Exception e){a.toast("Enter a valid question");}}).show();
 }
 CheckBox check(LinearLayout l,String title,boolean on){CheckBox c=new CheckBox(a);c.setText(title);c.setChecked(on);l.addView(c);return c;}
 void preview(JSONObject data)throws Exception{
  String id=data.getString("requestId"),task=data.getString("task"),prompt=ChatProtocol.prompt(task,id);data.put("analysisInstructions",prompt);String raw=data.toString(2);
  EditText view=new EditText(a);view.setText(raw);view.setMinLines(10);view.setMaxLines(18);view.setSelectAllOnFocus(false);view.setKeyListener(null);
  new AlertDialog.Builder(a).setTitle("Review data before sharing").setView(view).setNegativeButton("Cancel",null).setNeutralButton("Copy prompt + JSON",(d,w)->{a.copy(prompt+"\n\n"+raw);record(id,task);}).setPositiveButton("File options",(d,w)->new AlertDialog.Builder(a).setTitle("Export ChatGPT request").setItems(new String[]{"Share JSON to another app","Save JSON to device"},(x,i)->{if(i==0)share(raw,prompt,id,task);else{a.exportPending=raw;a.startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).setType("application/json").putExtra(Intent.EXTRA_TITLE,"Blink-GPT-"+id+".json").addCategory(Intent.CATEGORY_OPENABLE),MainActivity.SAVE);record(id,task);}}).setNegativeButton("Cancel",null).show()).show();
 }
 void record(String id,String task){try{append("aiRequests",new JSONObject().put("requestId",id).put("task",task).put("date",LocalDate.now().toString()),100);}catch(Exception ignored){}}
 void share(String raw,String prompt,String id,String task){
  try{File dir=new File(a.getCacheDir(),"chat-share");if(!dir.isDirectory()&&!dir.mkdirs())throw new IOException();
   File[] old=dir.listFiles();if(old!=null)for(File file:old)if(System.currentTimeMillis()-file.lastModified()>86400000)file.delete();
   File file=new File(dir,"Blink-GPT-"+id+".json");try(OutputStream out=new FileOutputStream(file)){out.write(raw.getBytes(StandardCharsets.UTF_8));}
   Uri uri=androidx.core.content.FileProvider.getUriForFile(a,a.getPackageName()+".updates",file);Intent send=new Intent(Intent.ACTION_SEND).setType("application/json").putExtra(Intent.EXTRA_STREAM,uri).putExtra(Intent.EXTRA_TEXT,prompt).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);send.setClipData(ClipData.newRawUri("Blink GPT context",uri));a.startActivity(Intent.createChooser(send,"Share context to ChatGPT"));record(id,task);
  }catch(Exception e){a.toast("Could not share file; use Copy prompt + JSON");}
 }
 void paste(String initial){
  EditText e=new EditText(a);e.setMinLines(8);e.setMaxLines(18);e.setText(initial);
  AlertDialog d=new AlertDialog.Builder(a).setTitle("Save ChatGPT analysis").setMessage("Paste the structured analysis JSON, not a brokerage data import. It will never change positions, prices, transactions or settings.").setView(e).setNegativeButton("Cancel",null).setPositiveButton("Review",null).create();
  d.setOnShowListener(v->d.getButton(-1).setOnClickListener(x->{try{JSONObject analysis=ChatProtocol.response(e.getText().toString());d.dismiss();review(analysis);}catch(Exception ex){e.setError("Invalid analysis JSON; use the response format included in your request.");}}));d.show();
 }
 void review(JSONObject response){
  String request=response.optString("requestId");boolean matched=false;JSONArray rows=array("aiRequests");for(int i=0;i<rows.length();i++){JSONObject row=rows.optJSONObject(i);if(row!=null&&row.optString("requestId").equals(request)&&!request.isEmpty())matched=true;}
  new AlertDialog.Builder(a).setTitle("Review unverified AI output").setMessage((matched?"Matches a saved request":"Unmatched request ID")+"\n\n"+response.optString("summary")).setNegativeButton("Cancel",null).setPositiveButton("Save analysis",(d,w)->{append("aiAnalyses",response,50);a.screen("AI");}).show();
 }
 void archive(){
  JSONArray rows=array("aiAnalyses");String[] items=new String[rows.length()];for(int i=0;i<items.length;i++){JSONObject r=rows.optJSONObject(items.length-1-i);String s=r==null?"Analysis":r.optString("summary");items[i]=s.substring(0,Math.min(s.length(),80));}
  if(items.length==0){a.toast("No saved analyses");return;}
  new AlertDialog.Builder(a).setTitle("Saved analyses (unverified)").setItems(items,(d,w)->{int index=items.length-1-w;JSONObject r=rows.optJSONObject(index);if(r==null)return;EditText e=new EditText(a);e.setText(r.toString());e.setKeyListener(null);e.setMinLines(8);new AlertDialog.Builder(a).setTitle("Analysis record").setView(e).setNegativeButton("Close",null).setNeutralButton("Delete",(x,y)->{rows.remove(index);put("aiAnalyses",rows);a.screen("AI");}).setPositiveButton("Copy",(x,y)->a.copy(r.toString())).show();}).setNegativeButton("Close",null).show();
 }
 void journal(){
  LinearLayout l=a.card(a.root);a.label(l,"Investment journal",19,MainActivity.FG,true);JSONArray rows=array("investmentJournal");for(int i=Math.max(0,rows.length()-15);i<rows.length();i++){JSONObject r=rows.optJSONObject(i);if(r!=null)a.label(l,r.optString("date")+" • "+r.optString("note"),14,MainActivity.FG,false);}
  a.button(l,"Add decision / note",()->{EditText e=new EditText(a);e.setMinLines(4);new AlertDialog.Builder(a).setTitle("Investment decision").setView(e).setNegativeButton("Cancel",null).setPositiveButton("Save",(d,w)->{try{String s=e.getText().toString().trim();if(s.isEmpty()||s.length()>5000)throw new IllegalArgumentException();append("investmentJournal",new JSONObject().put("date",LocalDate.now().toString()).put("note",s),200);a.screen("AI");journal();}catch(Exception ex){a.toast("Invalid note");}}).show();});
  a.button(l,"Clear journal",()->new AlertDialog.Builder(a).setTitle("Delete all journal notes?").setNegativeButton("Cancel",null).setPositiveButton("Delete",(d,w)->{p().edit().remove("investmentJournal").commit();a.screen("AI");}).show());
 }
 JSONObject backup()throws Exception{JSONObject o=new JSONObject().put("investorProfile",object("investorProfile"));for(String k:new String[]{"aiAnalyses","aiRequests","investmentJournal","watchlist","fundResearch","paperPositions","goals","financialEvents"})o.put(k,array(k));return o;}
 void restore(JSONObject o){if(o==null)return;android.content.SharedPreferences.Editor edit=p().edit();for(String k:new String[]{"investorProfile","aiAnalyses","aiRequests","investmentJournal","watchlist","fundResearch","paperPositions","goals"}){Object value=o.opt(k);if(value instanceof JSONObject||value instanceof JSONArray)edit.putString(k,value.toString());}edit.commit();}
}
