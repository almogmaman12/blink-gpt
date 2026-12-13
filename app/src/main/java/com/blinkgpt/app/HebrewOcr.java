package com.blinkgpt.app;
import android.content.Context;
import android.graphics.*;
import android.graphics.pdf.PdfRenderer;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import com.googlecode.tesseract.android.TessBaseAPI;
import java.io.*;
import java.net.*;
import java.util.*;

final class HebrewOcr {
 static File root(Context c){return new File(c.getFilesDir(),"ocr");}
 static boolean ready(Context c){for(String s:new String[]{"heb","eng"})if(new File(root(c),"tessdata/"+s+".traineddata").length()<100000)return false;return true;}
 static void prepare(Context c)throws Exception{
  File dir=new File(root(c),"tessdata");if(!dir.isDirectory()&&!dir.mkdirs())throw new IOException("Cannot create OCR directory");
  for(String s:new String[]{"heb","eng"}){
   File target=new File(dir,s+".traineddata");if(target.length()>=100000)continue;
   File tmp=new File(dir,s+".download");HttpURLConnection conn=(HttpURLConnection)new URL("https://raw.githubusercontent.com/tesseract-ocr/tessdata_fast/4.1.0/"+s+".traineddata").openConnection();
   conn.setConnectTimeout(10000);conn.setReadTimeout(30000);conn.setInstanceFollowRedirects(false);
   try{if(conn.getResponseCode()!=200)throw new IOException("Language download unavailable");try(InputStream in=conn.getInputStream();OutputStream out=new FileOutputStream(tmp)){byte[] b=new byte[16384];int n,total=0;while((n=in.read(b))!=-1){total+=n;if(total>20*1024*1024)throw new IOException("Language file too large");out.write(b,0,n);}}if(tmp.length()<100000||!tmp.renameTo(target))throw new IOException("Invalid model download");}finally{conn.disconnect();tmp.delete();}
  }
 }
 static TessBaseAPI engine(Context c)throws Exception{
  TessBaseAPI tess=new TessBaseAPI();
  if(!tess.init(root(c).getAbsolutePath(),"heb+eng")){tess.recycle();throw new IOException("OCR model initialization failed");}
  tess.setPageSegMode(TessBaseAPI.PageSegMode.PSM_AUTO);return tess;
 }
 static String recognize(TessBaseAPI tess,Bitmap bitmap){tess.setImage(bitmap);String text=tess.getUTF8Text();return text==null?"":text;}
 static Bitmap bitmap(Context c,Uri u)throws Exception{
  BitmapFactory.Options o=new BitmapFactory.Options();o.inJustDecodeBounds=true;
  try(InputStream in=c.getContentResolver().openInputStream(u)){BitmapFactory.decodeStream(in,null,o);}
  if(o.outWidth<=0||o.outHeight<=0)throw new IOException("Invalid image");
  int scale=1;while(Math.max(o.outWidth,o.outHeight)/scale>3000)scale*=2;o.inJustDecodeBounds=false;o.inSampleSize=scale;o.inPreferredConfig=Bitmap.Config.ARGB_8888;
  try(InputStream in=c.getContentResolver().openInputStream(u)){Bitmap b=BitmapFactory.decodeStream(in,null,o);if(b==null)throw new IOException("Cannot decode image");return b;}
 }
 static String images(Context c,List<Uri> uris)throws Exception{
  TessBaseAPI tess=engine(c);StringBuilder out=new StringBuilder();
  try{for(int i=0;i<Math.min(uris.size(),20);i++){Bitmap b=bitmap(c,uris.get(i));try{out.append("\nImage ").append(i+1).append("\n").append(recognize(tess,b));}finally{b.recycle();}if(out.length()>200000)throw new IOException("OCR output too large");}if(uris.size()>20)out.append("\nOnly the first 20 images were processed.");return out.toString();}finally{tess.recycle();}
 }
 static String pdf(Context c,Uri uri)throws Exception{
  TessBaseAPI tess=engine(c);StringBuilder out=new StringBuilder();
  try(ParcelFileDescriptor fd=c.getContentResolver().openFileDescriptor(uri,"r");PdfRenderer renderer=new PdfRenderer(fd)){
   for(int i=0;i<Math.min(renderer.getPageCount(),20);i++){try(PdfRenderer.Page page=renderer.openPage(i)){float scale=2400f/Math.max(page.getWidth(),page.getHeight());Bitmap b=Bitmap.createBitmap(Math.max(1,Math.round(page.getWidth()*scale)),Math.max(1,Math.round(page.getHeight()*scale)),Bitmap.Config.ARGB_8888);try{b.eraseColor(Color.WHITE);page.render(b,null,null,PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);out.append("\nPage ").append(i+1).append("\n").append(recognize(tess,b));}finally{b.recycle();}}if(out.length()>200000)throw new IOException("OCR output too large");}
   if(renderer.getPageCount()>20)out.append("\nOnly the first 20 pages were processed.");return out.toString();
  }finally{tess.recycle();}
 }
}
