package com.blinkgpt.app;

import java.io.*;
import java.net.*;
import java.security.MessageDigest;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.regex.*;
import javax.net.ssl.SSLHandshakeException;
import javax.net.ssl.SSLPeerUnverifiedException;

/** Bounded, cancellable and resumable transfer. Android package verification is separate. */
final class UpdateTransfer {
    static final long MAX_BYTES=200L*1024*1024;
    static final int MAX_ATTEMPTS=4;
    private static final Set<String> HOSTS=new java.util.HashSet<>(java.util.Arrays.asList("github.com","release-assets.githubusercontent.com","objects.githubusercontent.com"));
    enum Stage { DOWNLOADING, RETRYING, VERIFYING }
    enum Problem { NETWORK, STORAGE, INVALID, INTEGRITY, CANCELLED, TLS }
    static final class Failure extends IOException {
        final Problem problem; final boolean retryable;
        Failure(Problem problem,boolean retryable){super(problem.name());this.problem=problem;this.retryable=retryable;}
    }
    interface Cancellation { boolean cancelled(); }
    interface Progress { void report(Stage stage,long bytes,long total,int attempt); }
    interface Opener { HttpURLConnection open(URL url)throws IOException; }
    interface Waiter { void pause(long millis)throws InterruptedException; }
    private final Opener opener;
    private final Waiter waiter;
    UpdateTransfer(){this(url->(HttpURLConnection)url.openConnection(),Thread::sleep);}
    UpdateTransfer(Opener opener,Waiter waiter){this.opener=opener;this.waiter=waiter;}

    static URL trusted(URL url)throws Failure {
        if(!"https".equals(url.getProtocol())||!HOSTS.contains(url.getHost().toLowerCase(Locale.ROOT))||url.getUserInfo()!=null||(url.getPort()!=-1&&url.getPort()!=443))throw new Failure(Problem.INVALID,false);
        return url;
    }
    static void checkCancelled(Cancellation cancel)throws Failure {
        if(cancel.cancelled()||Thread.currentThread().isInterrupted())throw new Failure(Problem.CANCELLED,false);
    }
    static void remove(File file)throws Failure {if(file.exists()&&!file.delete())throw new Failure(Problem.STORAGE,false);}
    private void pause(Cancellation cancel,long millis)throws Failure {
        try {while(millis>0){checkCancelled(cancel);long interval=Math.min(100,millis);waiter.pause(interval);millis-=interval;}}
        catch(InterruptedException e){Thread.currentThread().interrupt();throw new Failure(Problem.CANCELLED,false);}
        checkCancelled(cancel);
    }
    static String hex(byte[] bytes){StringBuilder out=new StringBuilder(bytes.length*2);for(byte b:bytes)out.append(String.format(Locale.ROOT,"%02x",b&255));return out.toString();}
    static boolean digestMatches(File file,String expected,Cancellation cancel)throws Failure {
        if(expected.isEmpty()){checkCancelled(cancel);return true;}
        try(InputStream in=new FileInputStream(file)){
            MessageDigest digest=MessageDigest.getInstance("SHA-256");byte[] buf=new byte[65536];int n;
            while((n=in.read(buf))!=-1){checkCancelled(cancel);digest.update(buf,0,n);}
            checkCancelled(cancel);return expected.equals(hex(digest.digest()));
        }catch(Failure e){throw e;}catch(Exception e){throw new Failure(Problem.STORAGE,false);}
    }
    /** Checks exact content range, including the expected total, not only the starting offset. */
    static long rangeEnd(String value,long offset,long total)throws Failure {
        Matcher m=Pattern.compile("bytes (\\d+)-(\\d+)/(\\d+)").matcher(value==null?"":value);
        try {if(m.matches()){
            long first=Long.parseLong(m.group(1)),end=Long.parseLong(m.group(2)),size=Long.parseLong(m.group(3));
            if(first==offset&&size==total&&first<=end&&end<total)return end;
        }}catch(NumberFormatException ignored){}
        throw new Failure(Problem.INVALID,false);
    }
    static boolean transientStatus(int code){return code==408||code==429||code>=500&&code<=599;}
    File download(URL origin,File partial,long total,String digest,Cancellation cancel,Progress progress)throws Failure {
        trusted(origin);
        if(total<=0||total>MAX_BYTES||!digest.isEmpty()&&!digest.matches("[0-9a-f]{64}"))throw new Failure(Problem.INVALID,false);
        // Only resume bytes tied to an immutable published digest. Never concatenate different assets.
        if(partial.length()>total||digest.isEmpty())remove(partial);
        boolean cleanRetryUsed=false;
        for(int attempt=1;attempt<=MAX_ATTEMPTS;attempt++){
            checkCancelled(cancel);
            try {
                if(partial.length()<total)transfer(origin,partial,total,attempt,cancel,progress);
                checkCancelled(cancel);
                if(partial.length()!=total)throw new Failure(Problem.NETWORK,true);
                progress.report(Stage.VERIFYING,total,total,attempt);
                if(!digestMatches(partial,digest,cancel)){
                    remove(partial);
                    if(cleanRetryUsed)throw new Failure(Problem.INTEGRITY,false);
                    cleanRetryUsed=true;throw new Failure(Problem.INTEGRITY,true);
                }
                return partial;
            }catch(Failure e){
                if(!e.retryable||attempt==MAX_ATTEMPTS)throw e;
                if(digest.isEmpty())remove(partial);
                progress.report(Stage.RETRYING,partial.length(),total,attempt+1);
                pause(cancel,TimeUnit.SECONDS.toMillis(1L<<(attempt-1)));
            }
        }
        throw new Failure(Problem.NETWORK,true);
    }
    private void transfer(URL origin,File partial,long total,int attempt,Cancellation cancel,Progress progress)throws Failure {
        long offset=partial.length(); URL url=origin;
        for(int redirects=0;redirects<=5;redirects++){
            checkCancelled(cancel);trusted(url);HttpURLConnection conn=null;
            try {
                conn=opener.open(url);conn.setInstanceFollowRedirects(false);conn.setConnectTimeout(15000);conn.setReadTimeout(15000);
                conn.setRequestProperty("Accept-Encoding","identity");conn.setRequestProperty("User-Agent","BlinkGPT");
                if(offset>0)conn.setRequestProperty("Range","bytes="+offset+"-");
                int status=conn.getResponseCode();
                if(status>=300&&status<400){String next=conn.getHeaderField("Location");if(next==null||redirects==5)throw new Failure(Problem.INVALID,false);url=trusted(new URL(url,next));continue;}
                if(status==416&&offset>0){remove(partial);throw new Failure(Problem.NETWORK,true);}
                if(status!=200&&status!=206)throw new Failure(Problem.NETWORK,transientStatus(status));
                String encoding=conn.getHeaderField("Content-Encoding");if(encoding!=null&&!encoding.equalsIgnoreCase("identity"))throw new Failure(Problem.INVALID,false);
                long end;
                if(status==206){if(offset==0)throw new Failure(Problem.INVALID,false);try{end=rangeEnd(conn.getHeaderField("Content-Range"),offset,total);}catch(Failure invalid){remove(partial);throw new Failure(Problem.NETWORK,true);}}
                else {offset=0;end=total-1;}
                long length=conn.getContentLengthLong();if(length>=0&&length!=end-offset+1)throw new Failure(Problem.INVALID,false);
                // A server ignoring Range returns 200; start the file over, never append a full body.
                progress.report(Stage.DOWNLOADING,offset,total,attempt);
                copy(conn,partial,offset,end,total,attempt,cancel,progress);
                if(partial.length()!=total)throw new Failure(Problem.NETWORK,true);
                return;
            }catch(Failure e){throw e;}catch(SSLHandshakeException|SSLPeerUnverifiedException e){throw new Failure(Problem.TLS,false);}catch(IOException e){throw new Failure(Problem.NETWORK,true);}finally{if(conn!=null)conn.disconnect();}
        }
        throw new Failure(Problem.INVALID,false);
    }
    private void copy(HttpURLConnection conn,File partial,long offset,long end,long total,int attempt,Cancellation cancel,Progress progress)throws IOException {
        try(InputStream in=conn.getInputStream()){
            FileOutputStream file;
            try{file=new FileOutputStream(partial,offset>0);}catch(IOException e){throw new Failure(Problem.STORAGE,false);}
            try(OutputStream out=file){
                byte[] buf=new byte[65536];long count=offset;
                while(true){checkCancelled(cancel);int n;try{n=in.read(buf);}catch(SSLHandshakeException|SSLPeerUnverifiedException e){throw new Failure(Problem.TLS,false);}catch(IOException e){throw new Failure(Problem.NETWORK,true);}if(n<0)break;if(n==0)continue;
                    if(n>end+1-count)throw new Failure(Problem.INVALID,false);
                    try{out.write(buf,0,n);}catch(IOException e){throw new Failure(Problem.STORAGE,false);}
                    count+=n;progress.report(Stage.DOWNLOADING,count,total,attempt);
                }
                if(count!=end+1)throw new Failure(Problem.NETWORK,true);
            }catch(Failure e){if(e.problem==Problem.INVALID)remove(partial);throw e;}catch(IOException e){throw new Failure(Problem.STORAGE,false);}
        }
    }
}
