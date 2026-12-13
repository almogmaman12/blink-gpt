package com.blinkgpt.app;
import java.security.*;
import javax.crypto.*;
import javax.crypto.spec.*;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import org.json.*;
final class Vault {
 static final int ROUNDS=210000;
 static SecretKeySpec key(char[] password,byte[] salt)throws Exception{
  PBEKeySpec spec=new PBEKeySpec(password,salt,ROUNDS,256);
  try{return new SecretKeySpec(SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded(),"AES");}finally{spec.clearPassword();}
 }
 static String encrypt(String text,char[] password)throws Exception{
  byte[] salt=new byte[16],iv=new byte[12];SecureRandom random=new SecureRandom();random.nextBytes(salt);random.nextBytes(iv);
  Cipher c=Cipher.getInstance("AES/GCM/NoPadding");c.init(Cipher.ENCRYPT_MODE,key(password,salt),new GCMParameterSpec(128,iv));c.updateAAD("BlinkGPT-vault-1".getBytes(StandardCharsets.UTF_8));
  var b=Base64.getEncoder();return new JSONObject().put("format","BlinkGPT-vault-1").put("salt",b.encodeToString(salt)).put("iv",b.encodeToString(iv)).put("ciphertext",b.encodeToString(c.doFinal(text.getBytes(StandardCharsets.UTF_8)))).toString();
 }
 static String decrypt(String raw,char[] password)throws Exception{
  JSONObject o=new JSONObject(raw);if(!o.getString("format").equals("BlinkGPT-vault-1"))throw new IllegalArgumentException("Unsupported backup");
  var b=Base64.getDecoder();byte[] salt=b.decode(o.getString("salt")),iv=b.decode(o.getString("iv")),cipher=b.decode(o.getString("ciphertext"));
  if(salt.length!=16||iv.length!=12)throw new IllegalArgumentException("Invalid backup");
  Cipher c=Cipher.getInstance("AES/GCM/NoPadding");c.init(Cipher.DECRYPT_MODE,key(password,salt),new GCMParameterSpec(128,iv));c.updateAAD("BlinkGPT-vault-1".getBytes(StandardCharsets.UTF_8));return new String(c.doFinal(cipher),StandardCharsets.UTF_8);
 }
}
