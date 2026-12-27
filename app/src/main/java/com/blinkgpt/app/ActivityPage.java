package com.blinkgpt.app;

import android.text.*;
import android.view.*;
import android.widget.*;
import org.json.*;
import java.util.*;

final class ActivityPage {
    final MainActivity a;
    final HomeUi ui;
    final ActivityLedger.Filter filter;
    final JSONArray rows;
    final boolean linked;
    LinearLayout results, summary;
    List<JSONObject> matches;
    ActivityPage(MainActivity a) {
        this.a=a; ui=new HomeUi(a); filter=a.activityFilter;
        CloudDashboard cloud=new CloudDashboard(a); cloud.status(); linked=cloud.sync.linked();
        rows=linked?CloudDashboard.array(cloud.state,"transactions"):a.arr("transactions");
    }
    interface Choice { void select(String value); }
    void picker(LinearLayout parent,String label,String key,String current,Choice choice) {
        a.label(parent,label,12,MainActivity.MUTED,false);
        List<String> options=ActivityLedger.options(rows,key);
        if (!options.contains(current)) options.add(current);
        Spinner spinner=new Spinner(a); spinner.setContentDescription(a.local(label));
        List<String> labels=new ArrayList<>();
        for(String value:options) labels.add(value.isEmpty()?a.local("All"):a.local(value));
        ArrayAdapter<String> adapter=new ArrayAdapter<>(a,android.R.layout.simple_spinner_item,labels);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spinner.setAdapter(adapter); spinner.setSelection(options.indexOf(current));
        spinner.setMinimumHeight(a.dp(48)); parent.addView(spinner,new LinearLayout.LayoutParams(-1,-2));
        spinner.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener(){
            @Override public void onItemSelected(AdapterView<?> v,View child,int pos,long id) {
                choice.select(options.get(pos)); update();
            }
            @Override public void onNothingSelected(AdapterView<?> v) {}
        });
    }
    void show() {
        LinearLayout controls=a.card(a.root);ui.section(controls,"Transaction history","Reset",()->{
            a.activityFilter=new ActivityLedger.Filter(); a.screen("Activity");
        });
        if (!filter.symbol.isEmpty()) a.label(controls,a.local("Holding")+" · "+filter.symbol,14,MainActivity.ACCENT,true);
        EditText query=new EditText(a);query.setSingleLine(true);query.setHint(a.local("Search symbol, date or type"));
        query.setText(filter.query);controls.addView(query,new LinearLayout.LayoutParams(-1,-2));
        LinearLayout grid=ui.row(controls);LinearLayout col1=a.column(),col2=a.column();
        col1.setPaddingRelative(0,0,a.dp(8),0); grid.addView(col1,new LinearLayout.LayoutParams(0,-2,1));grid.addView(col2,new LinearLayout.LayoutParams(0,-2,1));
        picker(col1,"Transaction type","type",filter.type,x->{if(!x.equals(filter.type)){filter.type=x;filter.limit=50;}});
        picker(col2,"Currency","currency",filter.currency,x->{if(!x.equals(filter.currency)){filter.currency=x;filter.limit=50;}});
        picker(controls,"Month","month",filter.month,x->{if(!x.equals(filter.month)){filter.month=x;filter.limit=50;}});
        summary=a.card(a.root);results=a.card(a.root);
        query.addTextChangedListener(new TextWatcher(){
            public void beforeTextChanged(CharSequence s,int start,int count,int after){}
            public void onTextChanged(CharSequence s,int start,int before,int count){filter.query=s.toString();filter.limit=50;update();}
            public void afterTextChanged(Editable e){}
        });
        update();
        if(!linked)a.button(a.root,"Export complete history",()->a.screen("Export"));
    }
    void update() {
        if(summary==null||results==null)return;
        matches=ActivityLedger.matching(rows,filter);
        summary.removeAllViews();results.removeAllViews();
        ActivityLedger.Totals totals=new ActivityLedger.Totals(matches);
        ui.section(summary,"Filtered amount totals",null,null);
        if(totals.amounts.isEmpty())a.label(summary,"No known amounts",14,MainActivity.MUTED,false);
        for(var entry:totals.amounts.entrySet())a.label(summary,CloudDashboard.money(entry.getValue(),entry.getKey()),22,MainActivity.FG,true);
        a.label(summary,"Sum of saved signed amounts, not balance or return.",12,MainActivity.MUTED,false);
        if(totals.missing>0)a.label(summary,a.local("Rows with unknown amount or currency")+": "+totals.missing,12,0xffffce94,false);
        renderRows();
    }
    void renderRows() {
        results.removeAllViews();
        int shown=Math.min(filter.limit,matches.size());
        ui.section(results,"Transactions",null,null);
        a.label(results,shown+" / "+matches.size()+" · "+a.local("matching transactions"),12,MainActivity.MUTED,false);
        if(matches.isEmpty())a.label(results,"No matching transactions",15,MainActivity.MUTED,false);
        String lastMonth=null;
        for(int i=0;i<shown;i++) {
            JSONObject row=matches.get(i);String month=ActivityLedger.month(row);
            if(!month.equals(lastMonth)){a.label(results,month.isEmpty()?"Date not recorded":month,12,MainActivity.ACCENT,true);lastMonth=month;}
            LinearLayout item=a.column();item.setPadding(0,a.dp(6),0,a.dp(6));results.addView(item);
            ui.transaction(item,row);
            a.label(item,a.local("Shares")+" "+a.show(row,"quantity")+" · "+a.local("Price")+" "+a.show(row,"averagePrice"),12,MainActivity.MUTED,false);
            a.label(item,a.local("Fee")+" "+a.show(row,"fee")+" · "+a.local("Cash")+" "+a.show(row,"cashBalance"),12,MainActivity.MUTED,false);
            ui.divider(results);
        }
        if(shown<matches.size())a.button(results,"Show more",()->{filter.limit+=50;renderRows();});
    }
}
