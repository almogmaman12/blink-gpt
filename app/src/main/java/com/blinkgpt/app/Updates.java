package com.blinkgpt.app;

import java.net.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.json.*;

final class Updates {
    private static final String RELEASES="https://github.com/almogmaman12/blink-gpt/releases";
    static JSONObject latest()throws Exception {
        HttpURLConnection c=(HttpURLConnection)new URL("https://api.github.com/repos/almogmaman12/blink-gpt/releases/latest").openConnection();
        c.setConnectTimeout(10000);c.setReadTimeout(15000);c.setInstanceFollowRedirects(false);c.setRequestProperty("Accept","application/vnd.github+json");c.setRequestProperty("User-Agent","BlinkGPT");
        try{int status=c.getResponseCode();if(status==404)return null;if(status!=200)throw new IOException("GitHub HTTP "+status);try(InputStream in=c.getInputStream()){return new JSONObject(new String(Statement.read(in,1024*1024),StandardCharsets.UTF_8));}}finally{c.disconnect();}
    }
    static int compare(String a,String b){
        if(!a.matches("v?\\d+\\.\\d+\\.\\d+")||!b.matches("v?\\d+\\.\\d+\\.\\d+"))throw new IllegalArgumentException("Invalid release version");
        String[] x=a.replaceFirst("^v","").split("\\."),y=b.replaceFirst("^v","").split("\\.");
        for(int i=0;i<3;i++){int cmp=Integer.compare(Integer.parseInt(x[i]),Integer.parseInt(y[i]));if(cmp!=0)return cmp;}return 0;
    }
    static JSONObject matchingAsset(JSONObject release)throws Exception {
        JSONArray assets=release.getJSONArray("assets");String tag=release.getString("tag_name");
        if(!tag.matches("v\\d+\\.\\d+\\.\\d+")||release.optBoolean("draft")||release.optBoolean("prerelease"))throw new IOException("Invalid release");
        String expected=RELEASES+"/download/"+tag+"/Blink-GPT.apk";
        for(int i=0;i<assets.length();i++){JSONObject a=assets.getJSONObject(i);if("Blink-GPT.apk".equals(a.optString("name"))&&expected.equals(a.optString("browser_download_url")))return a;}
        throw new IOException("Signed APK not published");
    }
    static String asset(JSONObject release)throws Exception{return matchingAsset(release).getString("browser_download_url");}
    static final class ReleaseAsset {
        final String tag, url, digest;final long size;
        ReleaseAsset(JSONObject release)throws Exception {
            JSONObject metadata=matchingAsset(release);tag=release.getString("tag_name");url=metadata.getString("browser_download_url");size=metadata.optLong("size",-1);
            if(size<=0||size>UpdateTransfer.MAX_BYTES)throw new IOException("Invalid APK size");
            String raw=metadata.isNull("digest")?"":metadata.optString("digest","");
            if(!raw.isEmpty()&&!raw.matches("sha256:[0-9a-fA-F]{64}"))throw new IOException("Invalid APK digest");
            digest=raw.isEmpty()?"":raw.substring(7).toLowerCase(Locale.ROOT);
            if(metadata.has("state")&&!"uploaded".equals(metadata.optString("state")))throw new IOException("APK is not published yet");
        }
        String cacheKey(){return tag+"-"+size+"-"+(digest.isEmpty()?"no-digest":digest.substring(0,16));}
        String version(){return tag.substring(1);}
    }
    enum PackageProblem { WRONG_PACKAGE, WRONG_VERSION, WRONG_SIGNATURE, UNREADABLE }
    static final class PackageFailure extends IOException {
        final PackageProblem problem;
        PackageFailure(PackageProblem problem){super(problem.name());this.problem=problem;}
    }
    static synchronized File download(android.content.Context c,ReleaseAsset asset,UpdateTransfer.Cancellation cancel,UpdateTransfer.Progress progress)throws Exception {
        UpdateTransfer.checkCancelled(cancel);
        File dir=new File(c.getCacheDir(),"updates");if(!dir.isDirectory()&&!dir.mkdirs())throw new UpdateTransfer.Failure(UpdateTransfer.Problem.STORAGE,false);
        File part=new File(dir,asset.cacheKey()+".part"),apk=new File(dir,asset.cacheKey()+".apk");
        File[] old=dir.listFiles();if(old!=null)for(File f:old){if(!f.equals(part)&&!f.equals(apk)&&f.isFile()&&(f.getName().endsWith(".part")||f.getName().endsWith(".apk")))f.delete();}
        if(apk.isFile()){
            progress.report(UpdateTransfer.Stage.VERIFYING,apk.length(),asset.size,1);
            if(apk.length()==asset.size&&UpdateTransfer.digestMatches(apk,asset.digest,cancel)){
                try{verifyPackage(c,apk,asset.version());UpdateTransfer.checkCancelled(cancel);return apk;}catch(PackageFailure e){UpdateTransfer.remove(apk);throw e;}
            }
            UpdateTransfer.remove(apk);
        }
        new UpdateTransfer().download(new URL(asset.url),part,asset.size,asset.digest,cancel,progress);
        UpdateTransfer.checkCancelled(cancel);
        // Move to an APK extension before asking Android to parse it. No installation URI is granted until verified.
        if(!part.renameTo(apk))throw new UpdateTransfer.Failure(UpdateTransfer.Problem.STORAGE,false);
        try {verifyPackage(c,apk,asset.version());UpdateTransfer.checkCancelled(cancel);return apk;}
        catch(PackageFailure e){UpdateTransfer.remove(apk);throw e;}
    }
    static void verifyPackage(android.content.Context c,File apk,String expectedVersion)throws Exception {
        android.content.pm.PackageManager pm=c.getPackageManager();boolean modern=android.os.Build.VERSION.SDK_INT>=28;
        int flags=modern?android.content.pm.PackageManager.GET_SIGNING_CERTIFICATES:android.content.pm.PackageManager.GET_SIGNATURES;
        android.content.pm.PackageInfo existing=pm.getPackageInfo(c.getPackageName(),flags),incoming=pm.getPackageArchiveInfo(apk.getAbsolutePath(),flags);
        if(incoming==null)throw new PackageFailure(PackageProblem.UNREADABLE);
        if(!c.getPackageName().equals(incoming.packageName))throw new PackageFailure(PackageProblem.WRONG_PACKAGE);
        long current=modern?existing.getLongVersionCode():existing.versionCode,next=modern?incoming.getLongVersionCode():incoming.versionCode;
        if(next<=current||!expectedVersion.equals(incoming.versionName))throw new PackageFailure(PackageProblem.WRONG_VERSION);
        android.content.pm.Signature[] x=modern?(existing.signingInfo==null?null:existing.signingInfo.getApkContentsSigners()):existing.signatures;
        android.content.pm.Signature[] y=modern?(incoming.signingInfo==null?null:incoming.signingInfo.getApkContentsSigners()):incoming.signatures;
        if(x==null||y==null||x.length==0||!new HashSet<>(Arrays.asList(x)).equals(new HashSet<>(Arrays.asList(y))))throw new PackageFailure(PackageProblem.WRONG_SIGNATURE);
    }
}
