package com.blinkgpt.app;

import android.app.AlertDialog;
import android.content.Intent;
import android.net.Uri;
import android.os.SystemClock;
import android.view.View;
import android.widget.*;
import java.io.File;
import java.util.Locale;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import org.json.JSONObject;

/** UI lifecycle is separate from quote loading; stopping an Activity never discards valid partial bytes. */
final class UpdateController {
    final MainActivity a;
    private final ExecutorService executor=Executors.newSingleThreadExecutor();
    private final AtomicBoolean cancelled=new AtomicBoolean();
    private boolean busy,closed;
    private AlertDialog dialog;
    private TextView status,amount;
    private ProgressBar progress;
    private long lastUpdate;
    private UpdateTransfer.Stage lastStage;
    private int lastAttempt;
    static final String RELEASES="https://github.com/almogmaman12/blink-gpt/releases";
    UpdateController(MainActivity activity){a=activity;}
    private boolean alive(){return !closed&&!a.isFinishing()&&!a.isDestroyed();}
    void check(){
        if(!alive())return;
        if(busy){a.toast("An update check or download is already running");return;}
        busy=true;a.toast("Checking GitHub releases");
        executor.execute(()->{
            try {
                JSONObject latest=Updates.latest();String current=a.getPackageManager().getPackageInfo(a.getPackageName(),0).versionName;
                boolean available=latest!=null&&Updates.compare(latest.getString("tag_name"),current)>0;
                Updates.ReleaseAsset asset=available?new Updates.ReleaseAsset(latest):null;
                a.runOnUiThread(()->{
                    busy=false;if(!alive())return;
                    String message=a.local("Installed version")+": "+current;
                    if(asset!=null)message+="\n"+a.local("Available version")+": "+asset.version()+"\n"+a.local("Download size")+": "+mb(asset.size)+"\n\n"+a.local("Interrupted downloads can be resumed. Android will confirm installation.");
                    else message+="\n\n"+a.local("No newer published release was found.");
                    new AlertDialog.Builder(a).setTitle(a.local(available?"New release available":"Release check")).setMessage(message).setNegativeButton(a.local("Close"),null)
                        .setPositiveButton(a.local(available?"Download verified update":"Open releases"),(d,w)->{if(asset!=null)download(asset);else openReleases();}).show();
                });
            }catch(Exception e){a.runOnUiThread(()->{busy=false;if(alive())new AlertDialog.Builder(a).setTitle(a.local("Release check unavailable")).setMessage(a.local("Could not read a valid published release. Check your connection and try again.")).setNegativeButton(a.local("Close"),null).setPositiveButton(a.local("Retry"),(d,w)->check()).show();});}
        });
    }
    private void openReleases(){try{a.startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(RELEASES)));}catch(Exception e){a.toast("No browser available");}}
    void download(Updates.ReleaseAsset asset){
        if(!alive()||busy)return;
        if(!a.getPackageManager().canRequestPackageInstalls()){
            new AlertDialog.Builder(a).setTitle(a.local("Allow app updates")).setMessage(a.local("Android requires permission to install apps from this source. Enable it only if you trust Blink GPT, then check the update again.")).setNegativeButton(a.local("Cancel"),null).setPositiveButton(a.local("Open settings"),(d,w)->{try{a.startActivity(new Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,Uri.parse("package:"+a.getPackageName())));}catch(Exception e){a.toast("Open Android install settings manually");}}).show();return;
        }
        busy=true;cancelled.set(false);lastUpdate=0;lastStage=null;lastAttempt=0;
        LinearLayout layout=a.column();layout.setPaddingRelative(a.dp(24),a.dp(8),a.dp(24),a.dp(16));
        status=a.text("Preparing update…",16,MainActivity.FG,true);layout.addView(status);
        progress=new ProgressBar(a,null,android.R.attr.progressBarStyleHorizontal);progress.setMax(1000);progress.setIndeterminate(true);layout.addView(progress,new LinearLayout.LayoutParams(-1,a.dp(18)));
        amount=a.text(mb(0)+" / "+mb(asset.size),13,MainActivity.MUTED,false);amount.setTextDirection(View.TEXT_DIRECTION_LTR);layout.addView(amount);
        a.label(layout,asset.digest.isEmpty()?"This release has no checksum; an interrupted download restarts. The APK certificate is still checked.":"You can pause and resume by checking for the same update again.",12,MainActivity.MUTED,false);
        dialog=new AlertDialog.Builder(a).setTitle(a.local("Downloading update")+" · "+asset.version()).setView(layout).setNegativeButton(a.local("Pause download"),null).setCancelable(false).create();
        dialog.show();dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setOnClickListener(v->{cancelled.set(true);status.setText(a.local("Pausing download…"));v.setEnabled(false);});
        executor.execute(()->{
            try{
                File apk=Updates.download(a.getApplicationContext(),asset,cancelled::get,this::report);
                a.runOnUiThread(()->{
                    finishDialog();if(!alive())return;if(cancelled.get()){a.toast("Update paused. Your downloaded bytes were kept.");return;}
                    install(apk,asset);
                });
            }catch(Exception e){a.runOnUiThread(()->{finishDialog();if(!alive())return;if(cancelled.get()||e instanceof UpdateTransfer.Failure&&((UpdateTransfer.Failure)e).problem==UpdateTransfer.Problem.CANCELLED){a.toast("Update paused. Your downloaded bytes were kept.");return;}
                new AlertDialog.Builder(a).setTitle(a.local("Update could not be completed")).setMessage(a.local(errorMessage(e))).setNegativeButton(a.local("Close"),null).setPositiveButton(a.local("Retry"),(d,w)->check()).show();
            });}
        });
    }
    private void finishDialog(){busy=false;if(dialog!=null){dialog.dismiss();dialog=null;}status=null;amount=null;progress=null;}
    private void report(UpdateTransfer.Stage stage,long bytes,long total,int attempt){
        long now=SystemClock.elapsedRealtime();if(lastStage==stage&&lastAttempt==attempt&&now-lastUpdate<125&&bytes!=total)return;
        lastUpdate=now;lastStage=stage;lastAttempt=attempt;
        a.runOnUiThread(()->{
            if(!alive()||dialog==null||cancelled.get())return;
            String title=stage==UpdateTransfer.Stage.VERIFYING?"Verifying downloaded update":stage==UpdateTransfer.Stage.RETRYING?"Connection interrupted. Retrying…":"Downloading update";
            status.setText(a.local(title)+(stage==UpdateTransfer.Stage.RETRYING?" ("+attempt+"/"+UpdateTransfer.MAX_ATTEMPTS+")":""));
            progress.setIndeterminate(stage==UpdateTransfer.Stage.VERIFYING);if(stage!=UpdateTransfer.Stage.VERIFYING)progress.setProgress((int)Math.min(1000,bytes*1000/total));
            amount.setText(mb(bytes)+" / "+mb(total)+" · "+Math.min(100,bytes*100/total)+"%");
        });
    }
    private void install(File apk,Updates.ReleaseAsset asset){
        // Preserve Android's normal installer and user consent. No silent or forced package updates.
        try{
            Uri uri=androidx.core.content.FileProvider.getUriForFile(a,a.getPackageName()+".updates",apk);
            a.startActivity(new Intent(Intent.ACTION_VIEW).setDataAndType(uri,"application/vnd.android.package-archive").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));
        }catch(Exception e){new AlertDialog.Builder(a).setTitle(a.local("Android installer unavailable")).setMessage(a.local("The APK was verified and kept. Retry installation when Android allows it.")).setNegativeButton(a.local("Close"),null).setPositiveButton(a.local("Retry"),(d,w)->download(asset)).show();}
    }
    static String mb(long bytes){return String.format(Locale.US,"%.1f MB",bytes/1_000_000d);}
    static String errorMessage(Exception e){
        if(e instanceof UpdateTransfer.Failure){switch(((UpdateTransfer.Failure)e).problem){
            case NETWORK:return "Download interrupted. Any valid partial download was kept. Check your connection and retry.";
            case STORAGE:return "Could not save the APK. Check available device storage and retry.";
            case INVALID:return "GitHub returned an unexpected download response. No unverified APK was opened.";
            case INTEGRITY:return "The downloaded APK did not match the published checksum. It was rejected. Retry to download again.";
            case TLS:return "A secure connection to GitHub could not be established. No security checks were bypassed.";
            case CANCELLED:return "Update paused. Your downloaded bytes were kept.";
        }}
        if(e instanceof Updates.PackageFailure){switch(((Updates.PackageFailure)e).problem){
            case WRONG_PACKAGE:return "The APK does not belong to Blink GPT. It was rejected.";
            case WRONG_VERSION:return "The APK version does not match the release or is not newer than your installed version.";
            case WRONG_SIGNATURE:return "The APK signing certificate does not match your installed app. It was rejected.";
            case UNREADABLE:return "Android could not read the downloaded APK. It was rejected.";
        }}
        return "Could not verify or prepare the update. Your current app and data were not changed.";
    }
    void close(){closed=true;cancelled.set(true);if(dialog!=null){dialog.dismiss();dialog=null;}executor.shutdownNow();}
}
