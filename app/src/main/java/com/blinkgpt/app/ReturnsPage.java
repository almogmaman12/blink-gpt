package com.blinkgpt.app;
import android.app.*;
import android.widget.*;
import org.json.*;
import java.util.*;
import java.time.*;
final class ReturnsPage {
 final MainActivity a;final ToolsPage tools;
 ReturnsPage(MainActivity a){this.a=a;tools=new ToolsPage(a);}
 JSONArray records(){try{return new JSONArray(a.getPreferences(0).getString("returnLedger","[]"));}catch(Exception e){return new JSONArray();}}
 void draw(LinearLayout c){
  a.label(c,"Investment returns (XIRR / TWR)",19,MainActivity.FG,true);
  a.label(c,"Use verified USD account values including cash, before and after each external contribution or withdrawal. This separate ledger does not infer missing valuations from securities snapshots.",13,MainActivity.MUTED,false);
  JSONArray rows=records();for(int i=0;i<rows.length();i++){JSONObject r=rows.optJSONObject(i);if(r!=null)a.label(c,r.optString("date")+" • $"+tools.money(r.optDouble("before"))+" before / $"+tools.money(r.optDouble("after"))+" after",12,MainActivity.FG,false);}
  if(rows.length()>=2){try{double[] result=calculate(rows);a.label(c,"XIRR (annualized): "+pct(result[0]),16,MainActivity.ACCENT,true);a.label(c,"TWR (period): "+pct(result[1]),16,MainActivity.ACCENT,true);}catch(Exception e){a.label(c,"Ledger is incomplete or inconsistent.",13,MainActivity.MUTED,false);}}
  a.button(c,"Edit verified return ledger",()->edit());
 }
 String pct(double d){return Double.isFinite(d)?String.format(Locale.US,"%+.2f%%",d*100):"Unavailable";}
 static double[] calculate(JSONArray rows)throws Exception{
  int n=rows.length();if(n<2)throw new IllegalArgumentException();
  long[] dates=new long[n+1];double[] flows=new double[n+1];double prev=0,tw=1;
  for(int i=0;i<n;i++){JSONObject r=rows.getJSONObject(i);long day=LocalDate.parse(r.getString("date")).toEpochDay();double before=r.getDouble("before"),after=r.getDouble("after");
   if(!Double.isFinite(before)||!Double.isFinite(after)||before<0||after<0||(i>0&&day<=dates[i-1]))throw new IllegalArgumentException();
   dates[i]=day;
   if(i==0){if(before!=0||after<=0)throw new IllegalArgumentException();flows[i]=-after;}
   else{if(prev<=0)throw new IllegalArgumentException();tw*=before/prev;flows[i]=before-after;}
   if(i==n-1&&Math.abs(after-before)>1e-8)throw new IllegalArgumentException();
   prev=after;
  }
  dates[n]=dates[n-1];flows[n]=prev;
  return new double[]{FinanceMath.xirr(dates,flows),tw-1};
 }
 void edit(){LinearLayout l=a.column();a.label(l,"One row per date: YYYY-MM-DD, value before flow, value after flow. Start with 0 before first contribution; final row must have equal before/after values. Include every external flow; no same-day multiple flows.",13,MainActivity.MUTED,false);
  EditText e=new EditText(a);e.setMinLines(5);StringBuilder s=new StringBuilder();JSONArray old=records();for(int i=0;i<old.length();i++){JSONObject r=old.optJSONObject(i);if(r!=null)s.append(r.optString("date")).append(",").append(r.optString("before")).append(",").append(r.optString("after")).append("\n");}e.setText(s.toString());l.addView(e);
  CheckBox confirm=new CheckBox(a);confirm.setText("I verified complete USD cash flows and account valuations");l.addView(confirm);
  AlertDialog d=new AlertDialog.Builder(a).setTitle(a.local("Verified return ledger")).setView(l).setNegativeButton(a.local("Cancel"),null).setPositiveButton(a.local("Save"),null).setNeutralButton(a.local("Clear"),(x,y)->{a.getPreferences(0).edit().remove("returnLedger").apply();a.screen("Portfolio");}).create();
  d.setOnShowListener(x->d.getButton(-1).setOnClickListener(v->{try{if(!confirm.isChecked())throw new IllegalArgumentException();JSONArray rows=new JSONArray();for(String line:e.getText().toString().split("\\r?\\n")){if(line.trim().isEmpty())continue;String[] p=line.split(",");if(p.length!=3)throw new IllegalArgumentException();rows.put(new JSONObject().put("date",p[0].trim()).put("before",Double.parseDouble(p[1].trim())).put("after",Double.parseDouble(p[2].trim())));}calculate(rows);a.getPreferences(0).edit().putString("returnLedger",rows.toString()).apply();d.dismiss();a.screen("Portfolio");}catch(Exception ex){e.setError(a.local("Check complete, ordered rows and start/end requirements."));}}));d.show();
 }
}
