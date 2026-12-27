package com.blinkgpt.app;

import android.content.Context;
import android.graphics.*;
import android.view.*;
import android.widget.*;
import org.json.*;
import java.math.BigDecimal;
import java.time.temporal.ChronoUnit;
import java.util.*;

final class HistoryPage {
    static final int FG=MainActivity.FG,MUTED=MainActivity.MUTED,ACCENT=MainActivity.ACCENT;
    static final String[] RANGES={"1W","1M","3M","1Y","All"};
    static final long[] DAYS={7,30,90,365,Long.MAX_VALUE};
    final MainActivity a;final HomeUi ui;final SnapshotHistory data;
    HistoryPage(MainActivity a,JSONArray rows){this.a=a;ui=new HomeUi(a);data=new SnapshotHistory(rows);}
    void show(){
        LinearLayout header=a.card(a.root);ui.section(header,"Recorded portfolio history",null,null);
        a.label(header,"Based on complete saved securities snapshots. Excludes cash; changes are not investment returns.",13,MUTED,false);
        if(data.latest!=null)a.label(header,a.local("Range ends at latest saved snapshot")+" · "+data.latest,12,MUTED,false);
        if(data.skipped>0)a.label(header,a.local("Incomplete or invalid snapshots omitted")+": "+data.skipped,12,0xffffce94,false);
        LinearLayout charts=a.column();a.root.addView(charts);
        ranges(header,a.historyRange,range->{a.historyRange=range;charts.removeAllViews();renderFull(charts,range);});
    }
    interface RangeAction{void selected(long range);}
    void ranges(LinearLayout card,long initial,RangeAction action){
        LinearLayout row=ui.row(card);int selected=DAYS.length-1;
        for(int i=0;i<RANGES.length;i++){
            long days=DAYS[i];TextView b=a.text(RANGES[i],12,ACCENT,true);b.setGravity(Gravity.CENTER);b.setMinHeight(a.dp(48));b.setFocusable(true);row.addView(b,new LinearLayout.LayoutParams(0,-2,1));
            if(days==initial)selected=i;
            b.setOnClickListener(v->{for(int j=0;j<row.getChildCount();j++){row.getChildAt(j).setBackground(null);row.getChildAt(j).setSelected(false);}b.setSelected(true);b.setBackground(a.shape(0xff29463f,12));action.selected(days);});
        }
        row.getChildAt(selected).performClick();
    }
    void compact(LinearLayout card){
        if(data.latest==null)return;
        ui.divider(card);ui.section(card,"Recorded portfolio history","See all",()->a.screen("Portfolio history"));
        LinearLayout charts=a.column();
        ranges(card,Long.MAX_VALUE,range->{charts.removeAllViews();List<SnapshotHistory.Series> series=data.range(range);
            if(series.isEmpty())a.label(charts,"Not enough complete snapshots",12,MUTED,false);
            for(SnapshotHistory.Series s:series){
                a.label(charts,s.currency+" · "+CloudDashboard.money(s.last().value,s.currency),15,FG,true);
                if(s.points.size()>1)charts.addView(new HistoryChart(a,s),new LinearLayout.LayoutParams(-1,a.dp(98)));
                a.label(charts,s.first().date+" — "+s.last().date+" · "+a.local("Recorded snapshots, not investment return"),11,MUTED,false);
            }
        });
        card.addView(charts);
    }
    void renderFull(LinearLayout parent,long range){
        List<SnapshotHistory.Series> series=data.range(range);
        if(series.isEmpty()){LinearLayout card=a.card(parent);a.label(card,"Not enough complete snapshots",16,MUTED,false);return;}
        for(SnapshotHistory.Series s:series){
            LinearLayout card=a.card(parent);ui.section(card,s.currency,null,null);
            a.label(card,CloudDashboard.money(s.last().value,s.currency),30,FG,true);
            a.label(card,a.local("Latest recorded value")+" · "+s.last().date,12,MUTED,false);
            if(s.points.size()>1){
                BigDecimal change=s.change();a.label(card,a.local("Snapshot value change")+" · "+(change.signum()>0?"+":"")+CloudDashboard.money(change,s.currency),15,change.signum()>=0?ACCENT:0xffffa6a0,true);
                card.addView(new HistoryChart(a,s),new LinearLayout.LayoutParams(-1,a.dp(168)));
                LinearLayout dates=ui.row(card);dates.addView(a.text(s.first().date.toString(),12,MUTED,false),new LinearLayout.LayoutParams(0,-2,1));TextView last=a.text(s.last().date.toString(),12,MUTED,false);last.setGravity(Gravity.END);dates.addView(last,new LinearLayout.LayoutParams(0,-2,1));
            }else a.label(card,"Only one complete snapshot in this range",12,MUTED,false);
            a.label(card,a.local("Recorded snapshots")+": "+s.points.size(),12,MUTED,true);
            LinearLayout list=a.column();card.addView(list);showRows(list,s,12);
        }
    }
    void showRows(LinearLayout list,SnapshotHistory.Series s,int limit){
        list.removeAllViews();int shown=Math.min(limit,s.points.size());
        for(int i=0;i<shown;i++){
            SnapshotHistory.Point point=s.points.get(s.points.size()-1-i);ui.divider(list);LinearLayout row=ui.row(list);
            row.addView(a.text(point.date.toString(),13,MUTED,false),new LinearLayout.LayoutParams(0,-2,1));TextView amount=a.text(CloudDashboard.money(point.value,s.currency),14,FG,true);amount.setTextDirection(View.TEXT_DIRECTION_LTR);row.addView(amount);
        }
        if(shown<s.points.size())a.button(list,"Show older snapshots",()->showRows(list,s,limit+12));
    }
    /** X offsets represent elapsed days, not ordinal snapshot indexes. */
    static final class HistoryChart extends View {
        final SnapshotHistory.Series series;final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
        HistoryChart(Context context,SnapshotHistory.Series series){super(context);this.series=series;setContentDescription(series.currency+" · "+series.first().date+" — "+series.last().date);}
        @Override protected void onDraw(Canvas canvas){
            super.onDraw(canvas);if(series.points.size()<2)return;
            double min=Double.POSITIVE_INFINITY,max=Double.NEGATIVE_INFINITY;
            for(var p:series.points){double v=p.value.doubleValue();if(!Double.isFinite(v))return;min=Math.min(min,v);max=Math.max(max,v);}
            long span=ChronoUnit.DAYS.between(series.first().date,series.last().date);if(span<=0)return;
            float pad=8*getResources().getDisplayMetrics().density,w=getWidth(),h=getHeight();if(w<=2*pad||h<=2*pad)return;
            float left=pad,right=w-pad,top=pad,bottom=h-pad;
            paint.setStyle(Paint.Style.STROKE);paint.setColor(0xff374958);paint.setStrokeWidth(1f);for(int i=0;i<3;i++){float y=top+(bottom-top)*i/2f;canvas.drawLine(left,y,right,y,paint);}
            Path path=new Path();int index=0;float lastX=0,lastY=0;
            for(var p:series.points){double fraction=max==min?.5:(p.value.doubleValue()-min)/(max-min);float x=left+(right-left)*((float)ChronoUnit.DAYS.between(series.first().date,p.date)/span),y=bottom-(bottom-top)*(float)fraction;
                if(index++==0)path.moveTo(x,y);else path.lineTo(x,y);lastX=x;lastY=y;
            }
            Path fill=new Path(path);fill.lineTo(lastX,bottom);fill.lineTo(left,bottom);fill.close();paint.setStyle(Paint.Style.FILL);paint.setShader(new LinearGradient(0,top,0,bottom,0x4876dfb2,0x0076dfb2,Shader.TileMode.CLAMP));canvas.drawPath(fill,paint);paint.setShader(null);
            paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(3*getResources().getDisplayMetrics().density);paint.setStrokeJoin(Paint.Join.ROUND);paint.setStrokeCap(Paint.Cap.ROUND);paint.setColor(ACCENT);canvas.drawPath(path,paint);paint.setStyle(Paint.Style.FILL);canvas.drawCircle(lastX,lastY,4*getResources().getDisplayMetrics().density,paint);
        }
    }
}
