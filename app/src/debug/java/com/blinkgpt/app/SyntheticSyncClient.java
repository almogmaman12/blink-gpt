package com.blinkgpt.app;

import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.net.HttpURLConnection;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import org.json.JSONObject;

final class SyntheticSyncClient {
    private static final String SITE = "https://blink-gpt-2.finenova7.chatgpt.site";
    private static final String RELAY = "https://blink-gpt-sync-test.spowl.workers.dev";
    private final String verifier;
    private String token;

    SyntheticSyncClient() {
        byte[] random = new byte[32];
        new SecureRandom().nextBytes(random);
        verifier = encode(random);
    }

    URI approvalUri() throws Exception {
        byte[] digest = MessageDigest.getInstance("SHA-256")
            .digest(verifier.getBytes(StandardCharsets.UTF_8));
        return URI.create(SITE + "/pair-test?challenge=" + encode(digest));
    }

    void exchange() throws Exception {
        JSONObject body = new JSONObject().put("verifier", verifier);
        token = call("/exchange", body, false).getString("token");
    }

    JSONObject read() throws Exception {
        return call("/portfolio", null, true);
    }

    JSONObject writeFixture() throws Exception {
        return call("/fixture", new JSONObject(), true);
    }

    void revoke() throws Exception {
        call("/revoke", new JSONObject(), true);
        token = null;
    }

    private JSONObject call(String path, JSONObject body, boolean authorize) throws Exception {
        if (authorize && token == null) throw new IllegalStateException("Link this device first.");
        HttpURLConnection connection = (HttpURLConnection) URI.create(RELAY + "/device" + path)
            .toURL().openConnection();
        try {
            connection.setInstanceFollowRedirects(false);
            connection.setConnectTimeout(10000);
            connection.setReadTimeout(10000);
            if (authorize) connection.setRequestProperty("Authorization", "Bearer " + token);
            if (body != null) {
                connection.setRequestMethod("POST");
                connection.setRequestProperty("Content-Type", "application/json");
                connection.setDoOutput(true);
                byte[] bytes = body.toString().getBytes(StandardCharsets.UTF_8);
                connection.setFixedLengthStreamingMode(bytes.length);
                try (var output = connection.getOutputStream()) {
                    output.write(bytes);
                }
            }
            int status = connection.getResponseCode();
            if (status == 401) throw new IllegalStateException("Approval pending or session expired.");
            if (status != 200) throw new IllegalStateException("Sync test returned HTTP " + status);
            try (var input = connection.getInputStream()) {
                ByteArrayOutputStream buffer = new ByteArrayOutputStream();
                byte[] bytes = new byte[1024];
                int count;
                while ((count = input.read(bytes)) != -1) {
                    if (buffer.size() + count > 16384) throw new IllegalStateException("Response too large.");
                    buffer.write(bytes, 0, count);
                }
                return new JSONObject(new String(buffer.toByteArray(), StandardCharsets.UTF_8));
            }
        } finally {
            connection.disconnect();
        }
    }

    private static String encode(byte[] bytes) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
}
