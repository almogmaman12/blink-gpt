package com.blinkgpt.app;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.security.MessageDigest;
import java.security.SecureRandom;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import org.json.JSONObject;

final class PortfolioSync {
    static final String SITE = "https://blink-gpt-2.finenova7.chatgpt.site";
    private static final String RELAY = "https://blink-gpt-sync-test.spowl.workers.dev";
    private static final String ALIAS = "blink-portfolio-sync";
    private static final Object LOCK = new Object();
    private final SharedPreferences storage;
    private final String relayOrigin;

    PortfolioSync(Context context) {
        this(context, RELAY);
    }

    PortfolioSync(Context context, String relayOrigin) {
        this.relayOrigin = relayOrigin;
        storage = context.getSharedPreferences("portfolio-sync", Context.MODE_PRIVATE);
    }

    boolean linked() {
        return storage.contains("session");
    }

    boolean pendingLink() {
        long started = storage.getLong("pairingSince", 0);
        long age = System.currentTimeMillis() - started;
        return storage.contains("pairing") && age >= 0 && age < 10 * 60 * 1000;
    }

    long lastSyncMillis() {
        return storage.getLong("cachedAt", 0);
    }

    Uri beginLink() throws Exception {
        synchronized (LOCK) {
            String verifier = pendingLink() ? get("pairing") : null;
            if (verifier == null) {
                byte[] bytes = new byte[32];
                new SecureRandom().nextBytes(bytes);
                verifier = encode(bytes);
                if (!storage.edit().putString("pairing", seal("pairing", verifier))
                    .putLong("pairingSince", System.currentTimeMillis()).commit()) {
                    throw new IOException("Could not store the pairing request.");
                }
            }
            String challenge = encode(MessageDigest.getInstance("SHA-256")
                .digest(verifier.getBytes(StandardCharsets.UTF_8)));
            return Uri.parse(SITE + "/link?challenge=" + challenge);
        }
    }

    Uri restartLink() throws Exception {
        synchronized (LOCK) {
            if (!storage.edit().remove("pairing").remove("pairingSince").commit()) {
                throw new IOException("Could not reset the pairing request.");
            }
            return beginLink();
        }
    }

    void finishLink() throws Exception {
        synchronized (LOCK) {
            String verifier = pendingLink() ? get("pairing") : null;
            if (verifier == null) throw new IOException("Start linking first.");
            JSONObject credentials = call("/exchange", new JSONObject().put("verifier", verifier), null);
            // Never show the previous account's cache after a newly approved link.
            String sealed = seal("session", credentials.toString());
            if (!storage.edit().putString("session", sealed).remove("pairing").remove("pairingSince")
                .remove("portfolio").remove("cachedAt").commit()) {
                throw new IOException("Could not store the linked session.");
            }
        }
    }

    JSONObject refreshPortfolio() throws Exception {
        synchronized (LOCK) {
            JSONObject portfolio = authorized("/portfolio", null);
            String sealed = seal("portfolio", portfolio.toString());
            if (!storage.edit().putString("portfolio", sealed)
                .putLong("cachedAt", System.currentTimeMillis()).commit()) {
                throw new IOException("Could not store the offline portfolio.");
            }
            return portfolio;
        }
    }

    JSONObject cachedPortfolio() {
        synchronized (LOCK) {
            try {
                String raw = get("portfolio");
                return raw == null ? null : new JSONObject(raw);
            } catch (Exception error) {
                return null;
            }
        }
    }

    String propose(String operation, JSONObject payload, int reviewedRevision) throws Exception {
        synchronized (LOCK) {
            JSONObject proposal = authorized("/propose", new JSONObject().put("operation", operation)
                .put("expectedRevision", reviewedRevision).put("payload", payload));
            return proposal.getString("id");
        }
    }

    JSONObject pendingProposals() throws Exception {
        synchronized (LOCK) {
            return authorized("/proposals", null);
        }
    }

    JSONObject proposal(String id) throws Exception {
        synchronized (LOCK) {
            return authorized("/proposal", new JSONObject().put("id", id));
        }
    }

    void approveProposal(String id) throws Exception {
        synchronized (LOCK) {
            authorized("/approve-proposal", new JSONObject().put("id", id));
            refreshPortfolio();
        }
    }

    void revoke() throws Exception {
        synchronized (LOCK) {
            if (linked()) authorized("/revoke", new JSONObject());
            if (!storage.edit().clear().commit()) throw new IOException("Could not clear sync data.");
        }
    }

    private JSONObject authorized(String path, JSONObject body) throws Exception {
        String raw = get("session");
        if (raw == null) throw new IOException("Link your account first.");
        JSONObject session = new JSONObject(raw);
        if (session.getLong("expiresAt") <= System.currentTimeMillis() / 1000 + 30) {
            JSONObject updated = call("/refresh", new JSONObject()
                .put("refreshToken", session.getString("refreshToken")), null);
            put("session", updated.toString());
            session = updated;
        }
        return call(path, body, session.getString("token"));
    }

    private JSONObject call(String path, JSONObject body, String token) throws Exception {
        HttpURLConnection connection = (HttpURLConnection) new URL(relayOrigin + "/device/v2" + path).openConnection();
        try {
            connection.setInstanceFollowRedirects(false);
            connection.setConnectTimeout(10000);
            connection.setReadTimeout(15000);
            if (token != null) connection.setRequestProperty("Authorization", "Bearer " + token);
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
            if (status != 200) throw new SyncException(status);
            try (var input = connection.getInputStream()) {
                ByteArrayOutputStream buffer = new ByteArrayOutputStream();
                byte[] bytes = new byte[4096];
                int count;
                while ((count = input.read(bytes)) != -1) {
                    if (buffer.size() + count > 320 * 1024) throw new IOException("Response too large.");
                    buffer.write(bytes, 0, count);
                }
                return new JSONObject(new String(buffer.toByteArray(), StandardCharsets.UTF_8));
            }
        } finally {
            connection.disconnect();
        }
    }

    static final class SyncException extends IOException {
        final int status;
        SyncException(int status) {
            super(status == 401 ? "Link approval is pending, or the session expired." :
                status == 409 ? "The shared portfolio changed. Refresh and review again." :
                    "Sync unavailable (HTTP " + status + ").");
            this.status = status;
        }
    }

    private void put(String name, String value) throws Exception {
        if (!storage.edit().putString(name, seal(name, value)).commit()) {
            throw new IOException("Could not store sync credentials.");
        }
    }

    private String seal(String name, String value) throws Exception {
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, key());
        cipher.updateAAD(name.getBytes(StandardCharsets.UTF_8));
        return encode(cipher.getIV()) + "." + encode(cipher.doFinal(value.getBytes(StandardCharsets.UTF_8)));
    }

    private String get(String name) throws Exception {
        String packed = storage.getString(name, null);
        if (packed == null) return null;
        String[] parts = packed.split("\\.", 2);
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE, key(), new GCMParameterSpec(128, Base64.decode(parts[0], Base64.URL_SAFE)));
        cipher.updateAAD(name.getBytes(StandardCharsets.UTF_8));
        return new String(cipher.doFinal(Base64.decode(parts[1], Base64.URL_SAFE)), StandardCharsets.UTF_8);
    }

    private static SecretKey key() throws Exception {
        KeyStore keys = KeyStore.getInstance("AndroidKeyStore");
        keys.load(null);
        if (keys.containsAlias(ALIAS)) return (SecretKey) keys.getKey(ALIAS, null);
        KeyGenerator generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        generator.init(new KeyGenParameterSpec.Builder(ALIAS,
            KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build());
        return generator.generateKey();
    }

    private static String encode(byte[] value) {
        return Base64.encodeToString(value, Base64.URL_SAFE | Base64.NO_PADDING | Base64.NO_WRAP);
    }
}
