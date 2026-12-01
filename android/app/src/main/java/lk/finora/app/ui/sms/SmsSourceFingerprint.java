package lk.finora.app.ui.sms;

import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.text.Normalizer;
import java.util.Base64;

import javax.crypto.KeyGenerator;
import javax.crypto.Mac;
import javax.crypto.SecretKey;

/** The server receives only a keyed, owner-scoped digest for manually completed messages. */
final class SmsSourceFingerprint {
    private static final String ALIAS = "finora.sms.manual.v1";
    private static final String ALGORITHM = "HmacSHA256";

    private SmsSourceFingerprint() {}

    static String forSession(String token, String message) throws GeneralSecurityException, IOException {
        return compute(key(), owner(token), message);
    }

    static String owner(String token) throws IOException {
        try {
            String[] parts = token.split("\\.", -1);
            if (parts.length != 3) throw new IOException("Invalid session identity");
            var payload = new JSONObject(new String(Base64.getUrlDecoder().decode(parts[1]), StandardCharsets.UTF_8));
            String subject = payload.getString("sub");
            if (!subject.matches("[1-9][0-9]{0,18}")) throw new IOException("Invalid session identity");
            return subject;
        } catch (IllegalArgumentException | JSONException invalid) {
            // Never retain exception text from credentials.
            throw new IOException("Invalid session identity");
        }
    }

    static String compute(SecretKey key, String owner, String message) throws GeneralSecurityException {
        var mac = Mac.getInstance(ALGORITHM);
        mac.init(key);
        mac.update("FINORA-SMS-MANUAL-v1\n".getBytes(StandardCharsets.UTF_8));
        mac.update(owner.getBytes(StandardCharsets.UTF_8));
        mac.update((byte) '\n');
        String canonical = Normalizer.normalize(message.replace("\r\n", "\n").replace('\r', '\n').strip(),
                Normalizer.Form.NFC);
        byte[] digest = mac.doFinal(canonical.getBytes(StandardCharsets.UTF_8));
        var hex = new StringBuilder(digest.length * 2);
        for (byte digit : digest) {
            hex.append(Character.forDigit((digit >>> 4) & 15, 16));
            hex.append(Character.forDigit(digit & 15, 16));
        }
        return hex.toString();
    }

    private static synchronized SecretKey key() throws GeneralSecurityException, IOException {
        var store = KeyStore.getInstance("AndroidKeyStore");
        store.load(null);
        var existing = store.getKey(ALIAS, null);
        if (existing instanceof SecretKey secret) return secret;
        var generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_HMAC_SHA256, "AndroidKeyStore");
        generator.init(new KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_SIGN)
                .setKeySize(256).setDigests(KeyProperties.DIGEST_SHA256).build());
        return generator.generateKey();
    }
}
