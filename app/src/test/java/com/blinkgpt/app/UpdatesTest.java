package com.blinkgpt.app;
import org.junit.Test;
import static org.junit.Assert.*;
public class UpdatesTest {
 @Test public void versions(){assertTrue(Updates.compare("v0.10.0","0.6.0")>0);assertEquals(0,Updates.compare("v1.0.0","1.0.0"));assertTrue(Updates.compare("v0.5.1","0.6.0")<0);}
 @Test(expected=IllegalArgumentException.class) public void rejectsInvalidVersion(){Updates.compare("v1.0.0-beta","0.6.0");}
 @Test public void translations(){assertEquals("תיק",Hebrew.text("Portfolio"));assertEquals("VTI",Hebrew.text("VTI"));}
 @Test public void validatesPublishedAssetMetadata() throws Exception {
  org.json.JSONObject release=new org.json.JSONObject("""
   {"tag_name":"v2.3.0","assets":[{"name":"Blink-GPT.apk","state":"uploaded","size":85671855,"digest":"sha256:d33e80571a55bb398d921492814058c1b72ceeab221b3a193ea36ee310e08916","browser_download_url":"https://github.com/almogmaman12/blink-gpt/releases/download/v2.3.0/Blink-GPT.apk"}]}
   """);
  Updates.ReleaseAsset asset=new Updates.ReleaseAsset(release);assertEquals("2.3.0",asset.version());assertEquals(85671855,asset.size);assertTrue(asset.digest.matches("[0-9a-f]{64}"));
  release.getJSONArray("assets").getJSONObject(0).put("digest", "sha256:wrong");
  try{new Updates.ReleaseAsset(release);fail("Expected invalid digest");}catch(java.io.IOException expected){}
  release.getJSONArray("assets").getJSONObject(0).put("digest",org.json.JSONObject.NULL).put("size",UpdateTransfer.MAX_BYTES+1);
  try{new Updates.ReleaseAsset(release);fail("Expected invalid size");}catch(java.io.IOException expected){}
 }
}
