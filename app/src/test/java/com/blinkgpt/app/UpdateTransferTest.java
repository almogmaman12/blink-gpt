package com.blinkgpt.app;

import java.io.*;
import java.net.*;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.Test;
import static org.junit.Assert.*;

public class UpdateTransferTest {
    private static final URL ORIGIN;
    static {try{ORIGIN=new URL("https://github.com/almogmaman12/blink-gpt/releases/download/v2.3.0/Blink-GPT.apk");}catch(Exception e){throw new AssertionError(e);}}
    private static final byte[] FULL={1,2,3,4,5,6};
    private static final UpdateTransfer.Progress NONE=(stage,bytes,total,attempt)->{};
    private static String hash(byte[] bytes)throws Exception{return UpdateTransfer.hex(MessageDigest.getInstance("SHA-256").digest(bytes));}
    private static File part()throws Exception{File f=File.createTempFile("blink-update",".part");f.deleteOnExit();return f;}
    private static class Response extends HttpURLConnection {
        final int code;final byte[] body;final long length;final Map<String,String> headers=new HashMap<>();boolean interrupted;boolean tlsReadInterrupted;
        Response(int code,byte[] body,long length){super(ORIGIN);this.code=code;this.body=body;this.length=length;}
        Response range(String value){headers.put("Content-Range",value);return this;}
        Response redirect(String value){headers.put("Location",value);return this;}
        @Override public int getResponseCode(){return code;}
        @Override public long getContentLengthLong(){return length;}
        @Override public String getHeaderField(String key){return headers.get(key);}
        @Override public InputStream getInputStream(){
            if(!interrupted&&!tlsReadInterrupted)return new ByteArrayInputStream(body);
            return new InputStream(){boolean sent;@Override public int read()throws IOException{throw new IOException("Use buffered read");}
                @Override public int read(byte[] b,int off,int len)throws IOException{if(sent){if(tlsReadInterrupted)throw new javax.net.ssl.SSLException("Connection closed while reading");throw new SocketException("Software caused connection abort");}sent=true;System.arraycopy(body,0,b,off,body.length);return body.length;}};
        }
        @Override public void disconnect(){}@Override public boolean usingProxy(){return false;}@Override public void connect(){}
    }
    private static class Script {
        final ArrayDeque<Response> remaining=new ArrayDeque<>();final List<Response> opened=new ArrayList<>();
        Script(Response... responses){remaining.addAll(Arrays.asList(responses));}
        UpdateTransfer transfer(){return new UpdateTransfer(url->{if(remaining.isEmpty())throw new AssertionError("Unexpected retry "+url);Response r=remaining.removeFirst();opened.add(r);return r;},ms->{});}
    }
    @Test public void resumesAfterConnectionAbortAndVerifiesWholeDigest()throws Exception{
        File file=part();Response first=new Response(200,new byte[]{1,2,3},6);first.interrupted=true;
        Response second=new Response(206,new byte[]{4,5,6},3).range("bytes 3-5/6");Script script=new Script(first,second);
        List<UpdateTransfer.Stage> stages=new ArrayList<>();script.transfer().download(ORIGIN,file,6,hash(FULL),()->false,(stage,b,t,a)->stages.add(stage));
        assertArrayEquals(FULL,Files.readAllBytes(file.toPath()));assertEquals("bytes=3-",second.getRequestProperty("Range"));assertTrue(stages.contains(UpdateTransfer.Stage.RETRYING));assertEquals(UpdateTransfer.Stage.VERIFYING,stages.get(stages.size()-1));file.delete();
    }
    @Test public void transientTlsReadFailureAlsoResumesWithoutBypassingHandshakeChecks()throws Exception{
        File file=part();Response first=new Response(200,new byte[]{1,2,3},6);first.tlsReadInterrupted=true;
        Response second=new Response(206,new byte[]{4,5,6},3).range("bytes 3-5/6");new Script(first,second).transfer().download(ORIGIN,file,6,hash(FULL),()->false,NONE);
        assertArrayEquals(FULL,Files.readAllBytes(file.toPath()));assertEquals("bytes=3-",second.getRequestProperty("Range"));file.delete();
        File rejected=part();UpdateTransfer transfer=new UpdateTransfer(url->{throw new javax.net.ssl.SSLHandshakeException("Untrusted certificate");},ms->{throw new AssertionError("Unexpected retry");});
        try{transfer.download(ORIGIN,rejected,6,hash(FULL),()->false,NONE);fail("Expected TLS handshake failure");}catch(UpdateTransfer.Failure e){assertEquals(UpdateTransfer.Problem.TLS,e.problem);}rejected.delete();
    }
    @Test public void ignoredRangeRestartsWithoutAppendingFullResponse()throws Exception{
        File file=part();Files.write(file.toPath(),new byte[]{1,2,3});
        Response response=new Response(200,FULL,6);new Script(response).transfer().download(ORIGIN,file,6,hash(FULL),()->false,NONE);
        assertEquals("bytes=3-",response.getRequestProperty("Range"));assertArrayEquals(FULL,Files.readAllBytes(file.toPath()));file.delete();
    }
    @Test public void cancellationPreservesValidBytesAcrossInstances()throws Exception{
        File file=part();AtomicBoolean cancelled=new AtomicBoolean();Response first=new Response(200,new byte[]{1,2,3},6);
        try{new Script(first).transfer().download(ORIGIN,file,6,hash(FULL),cancelled::get,(s,b,t,a)->{if(b==3)cancelled.set(true);});fail("Expected cancellation");}
        catch(UpdateTransfer.Failure e){assertEquals(UpdateTransfer.Problem.CANCELLED,e.problem);}
        assertEquals(3,file.length());Response second=new Response(206,new byte[]{4,5,6},3).range("bytes 3-5/6");
        new Script(second).transfer().download(ORIGIN,file,6,hash(FULL),()->false,NONE);assertArrayEquals(FULL,Files.readAllBytes(file.toPath()));file.delete();
    }
    @Test public void invalidContentRangeDiscardsPartialAndRestarts()throws Exception{
        File file=part();Files.write(file.toPath(),new byte[]{1,2,3});Response invalid=new Response(206,new byte[]{3,4,5,6},4).range("bytes 2-5/6");Response valid=new Response(200,FULL,6);
        new Script(invalid,valid).transfer().download(ORIGIN,file,6,hash(FULL),()->false,NONE);
        assertNull(valid.getRequestProperty("Range"));assertArrayEquals(FULL,Files.readAllBytes(file.toPath()));file.delete();
    }
    @Test public void wrongDigestRetriesOnceThenRejectsAndRemoves()throws Exception{
        File file=part();byte[] bad={1,2,3,4,5,7};Script script=new Script(new Response(200,bad,6),new Response(200,bad,6));
        try{script.transfer().download(ORIGIN,file,6,hash(FULL),()->false,NONE);fail("Expected integrity failure");}catch(UpdateTransfer.Failure e){assertEquals(UpdateTransfer.Problem.INTEGRITY,e.problem);}
        assertFalse(file.exists());assertEquals(2,script.opened.size());
    }
    @Test public void rejectsUntrustedRedirectAndOverlongBody()throws Exception{
        File file=part();Script redirect=new Script(new Response(302,new byte[0],0).redirect("https://example.org/invalid.apk"));
        try{redirect.transfer().download(ORIGIN,file,6,hash(FULL),()->false,NONE);fail("Unexpected host accepted");}catch(UpdateTransfer.Failure e){assertEquals(UpdateTransfer.Problem.INVALID,e.problem);}
        assertEquals(1,redirect.opened.size());
        try{new Script(new Response(200,new byte[]{1,2,3,4,5,6,7},-1)).transfer().download(ORIGIN,file,6,hash(FULL),()->false,NONE);fail("Oversized body accepted");}catch(UpdateTransfer.Failure e){assertEquals(UpdateTransfer.Problem.INVALID,e.problem);}
        assertFalse(file.exists());
    }
    @Test public void retryCountIsBoundedAndPartialDataRemains()throws Exception{
        File file=part();Files.write(file.toPath(),new byte[]{1,2});Response[] unavailable=new Response[4];for(int i=0;i<4;i++)unavailable[i]=new Response(503,new byte[0],0);Script script=new Script(unavailable);
        try{script.transfer().download(ORIGIN,file,6,hash(FULL),()->false,NONE);fail("Expected network failure");}catch(UpdateTransfer.Failure e){assertEquals(UpdateTransfer.Problem.NETWORK,e.problem);}
        assertEquals(4,script.opened.size());assertEquals(2,file.length());file.delete();
    }
    @Test public void noDigestNeverAppendsPreviousBytes()throws Exception{
        File file=part();Files.write(file.toPath(),new byte[]{1,2});Response response=new Response(200,FULL,6);
        new Script(response).transfer().download(ORIGIN,file,6,"",()->false,NONE);assertNull(response.getRequestProperty("Range"));assertArrayEquals(FULL,Files.readAllBytes(file.toPath()));file.delete();
    }
}
