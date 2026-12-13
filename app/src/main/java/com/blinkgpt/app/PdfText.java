package com.blinkgpt.app;
import android.content.Context;
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader;
import com.tom_roush.pdfbox.pdmodel.PDDocument;
import com.tom_roush.pdfbox.text.PDFTextStripper;
final class PdfText {
 static String extract(Context c,byte[] bytes)throws Exception{
  PDFBoxResourceLoader.init(c.getApplicationContext());
  try(PDDocument doc=PDDocument.load(bytes)){
   if(doc.isEncrypted()||doc.getNumberOfPages()>100)throw new java.io.IOException("Encrypted or very large PDF");
   PDFTextStripper stripper=new PDFTextStripper();stripper.setSortByPosition(true);String text=stripper.getText(doc);
   if(text.length()>250000)throw new java.io.IOException("PDF text too large");return text;
  }
 }
}
