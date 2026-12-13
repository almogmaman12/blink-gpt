package com.blinkgpt.app;

import java.io.*;
import java.util.*;
import java.util.zip.*;
import javax.xml.parsers.*;
import org.w3c.dom.*;

final class Statement {
 static final int LIMIT = 20 * 1024 * 1024;
 static byte[] read(InputStream in, int limit) throws IOException {
  ByteArrayOutputStream out = new ByteArrayOutputStream(); byte[] b = new byte[8192]; int n;
  while ((n=in.read(b))!=-1) { if(out.size()+n>limit) throw new IOException("File too large"); out.write(b,0,n); }
  return out.toByteArray();
 }
 static List<List<String>> csv(String raw) {
  raw=raw.replaceFirst("^\\uFEFF","");
  String first=raw.split("\\r?\\n",2)[0]; char sep=first.indexOf('\t')>=0?'\t':first.indexOf(';')>=0 && first.indexOf(',')<0?';':',';
  List<List<String>> rows=new ArrayList<>(); List<String> row=new ArrayList<>(); StringBuilder cell=new StringBuilder(); boolean quote=false;
  for(int i=0;i<raw.length();i++){char c=raw.charAt(i); if(c=='"'){if(quote&&i+1<raw.length()&&raw.charAt(i+1)=='"'){cell.append('"');i++;}else if(quote||cell.length()==0)quote=!quote;else cell.append(c);}
   else if(!quote&&c==sep){row.add(cell.toString());cell.setLength(0);}
   else if(!quote&&(c=='\n'||c=='\r')){if(c=='\r'&&i+1<raw.length()&&raw.charAt(i+1)=='\n')i++;row.add(cell.toString());rows.add(row);row=new ArrayList<>();cell.setLength(0);}
   else cell.append(c);
  }
  if(quote)throw new IllegalArgumentException("Unclosed CSV quote");
  if(cell.length()>0||!row.isEmpty()){row.add(cell.toString());rows.add(row);}return rows;
 }
 static Document xml(byte[] data)throws Exception{
  // Reject DTDs and non-UTF-8 XML before parsing, including on Android's limited JAXP implementation.
  String source=new String(data,java.nio.charset.StandardCharsets.UTF_8);
  if(source.indexOf(0)>=0||source.indexOf('\uFFFD')>=0||source.contains("<!DOCTYPE")||source.contains("<!ENTITY"))throw new IOException("Unsupported XML encoding or declaration");
  DocumentBuilderFactory f=DocumentBuilderFactory.newInstance();
  f.setExpandEntityReferences(false);
  DocumentBuilder b=f.newDocumentBuilder();
  b.setEntityResolver((publicId,systemId)->{throw new org.xml.sax.SAXException("External entity blocked");});
  return b.parse(new org.xml.sax.InputSource(new StringReader(source)));
 }
 static String tag(Element e,String name){NodeList n=e.getElementsByTagName(name);return n.getLength()==0?"":n.item(0).getTextContent();}
 static String texts(Element e){NodeList n=e.getElementsByTagName("t");StringBuilder s=new StringBuilder();for(int i=0;i<n.getLength();i++)s.append(n.item(i).getTextContent());return s.toString();}
 static int col(String ref){int n=0;for(char c:ref.toCharArray()){if(c<'A'||c>'Z')break;n=n*26+c-'A'+1;if(n>512)throw new IllegalArgumentException("Too many columns");}return Math.max(0,n-1);}
 static Map<String,List<List<String>>> parse(byte[] data)throws Exception{
  Map<String,List<List<String>>> result=new LinkedHashMap<>();
  if(data.length<2||data[0]!='P'||data[1]!='K'){result.put("CSV",csv(new String(data,java.nio.charset.StandardCharsets.UTF_8)));return result;}
  Map<String,byte[]> entries=new TreeMap<>();int total=0;
  try(ZipInputStream z=new ZipInputStream(new ByteArrayInputStream(data))){ZipEntry e;while((e=z.getNextEntry())!=null){String n=e.getName();if(n.equals("xl/sharedStrings.xml")||n.matches("xl/worksheets/sheet[0-9]+\\.xml")){byte[] bytes=read(z,LIMIT-total);total+=bytes.length;entries.put(n,bytes);}z.closeEntry();}}
  List<String> shared=new ArrayList<>();if(entries.containsKey("xl/sharedStrings.xml")){NodeList si=xml(entries.remove("xl/sharedStrings.xml")).getElementsByTagName("si");for(int i=0;i<si.getLength();i++)shared.add(texts((Element)si.item(i)));}
  for(Map.Entry<String,byte[]> e:entries.entrySet()){List<List<String>> rows=new ArrayList<>();NodeList rn=xml(e.getValue()).getElementsByTagName("row");if(rn.getLength()>50000)throw new IOException("Too many rows");
   for(int i=0;i<rn.getLength();i++){List<String> row=new ArrayList<>();NodeList cn=((Element)rn.item(i)).getElementsByTagName("c");for(int j=0;j<cn.getLength();j++){Element c=(Element)cn.item(j);int idx=col(c.getAttribute("r"));while(row.size()<=idx)row.add("");String v=tag(c,"v"),type=c.getAttribute("t");if("s".equals(type)&&!v.isEmpty())v=shared.get(Integer.parseInt(v));else if("inlineStr".equals(type))v=texts(c);row.set(idx,v);}rows.add(row);}
   result.put(e.getKey().substring(e.getKey().lastIndexOf('/')+1),rows);
  }
  if(result.isEmpty())throw new IOException("No supported worksheet");return result;
 }

 static final String[] BLINK_HEADER={"Date","Transaction Type","Symbol","Quantity","Average Price","Amount","Fee","Cash Balance"};
 static boolean isBlink(List<List<String>> rows){
  if(rows.isEmpty()||rows.get(0).size()!=BLINK_HEADER.length)return false;
  for(int i=0;i<BLINK_HEADER.length;i++)if(!rows.get(0).get(i).trim().equalsIgnoreCase(BLINK_HEADER[i]))return false;
  return true;
 }
 static String blinkType(String raw){
  switch(raw.trim()){
   case "הפקדה": return "deposit";
   case "קנייה": case "קניה": return "buy";
   case "מכירה": return "sell";
   case "זיכוי כספי": return "credit";
   case "משיכה": return "withdrawal";
   case "דיבידנד": return "dividend";
   case "עמלה": return "fee";
   case "מס": case "ניכוי מס": return "tax";
   default: return "other";
  }
 }
 static List<Map<String,Object>> blinkRows(List<List<String>> rows,String currency){
  if(!isBlink(rows))throw new IllegalArgumentException("Not a Blink CSV");
  if(!Arrays.asList("USD","ILS","UNKNOWN").contains(currency))throw new IllegalArgumentException("Select currency");
  if(rows.size()>50001)throw new IllegalArgumentException("Too many rows");
  List<Map<String,Object>> result=new ArrayList<>();Map<String,Integer> seen=new HashMap<>();
  String[] keys={"date","rawType","symbol","quantity","averagePrice","amount","fee","cashBalance"};
  for(int r=1;r<rows.size();r++){
   List<String> row=rows.get(r);if(row.stream().allMatch(s->s.trim().isEmpty()))continue;
   if(row.size()!=8)throw new IllegalArgumentException("Unexpected columns on row "+(r+1));
   Map<String,Object> o=new LinkedHashMap<>();StringBuilder canonical=new StringBuilder();
   for(int i=0;i<8;i++){String s=row.get(i).trim();if(i==0){java.time.LocalDate.parse(s);}
    if(i>=3&&!s.isEmpty()){java.math.BigDecimal n=new java.math.BigDecimal(s);if(!Double.isFinite(n.doubleValue()))throw new IllegalArgumentException("Invalid number");o.put(keys[i],n.toPlainString());s=n.stripTrailingZeros().toPlainString();}
    else if(!s.isEmpty())o.put(keys[i],s);
    canonical.append(s.length()).append(':').append(s).append('|');
   }
   if(!o.containsKey("amount")||!o.containsKey("rawType"))throw new IllegalArgumentException("Missing amount or type at row "+(r+1));
   String type=blinkType((String)o.get("rawType"));o.put("type",type);o.put("currency",currency);o.put("source","blink_csv");
   if((type.equals("buy")||type.equals("sell"))&&(!o.containsKey("symbol")||!o.containsKey("quantity")))throw new IllegalArgumentException("Missing trade data on row "+(r+1));
   String rowKey=canonical.toString();int occurrence=seen.getOrDefault(rowKey,0)+1;seen.put(rowKey,occurrence);
   o.put("reference","blink:"+UUID.nameUUIDFromBytes((rowKey+"#"+occurrence).getBytes(java.nio.charset.StandardCharsets.UTF_8)));
   result.add(o);
  }
  return result;
 }
}
