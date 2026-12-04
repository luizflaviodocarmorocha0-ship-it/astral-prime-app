package br.com.astralprime;

import android.content.Context;
import android.os.Build;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

final class SessionVault {
    private static final String ALIAS = "astral_tv_session";
    private static final String FIELD = "encrypted_session";
    private SessionVault() {}

    private static SecretKey key(boolean generate) throws Exception {
        if (Build.VERSION.SDK_INT < 23) return null;
        KeyStore store = KeyStore.getInstance("AndroidKeyStore");
        store.load(null);
        if (store.containsAlias(ALIAS)) return (SecretKey) store.getKey(ALIAS, null);
        if (!generate) return null;
        KeyGenerator generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        generator.init(new KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build());
        return generator.generateKey();
    }

    static String read(Context context) {
        if (Build.VERSION.SDK_INT < 23) return null;
        String value = context.getSharedPreferences(Api.PREFS, Context.MODE_PRIVATE).getString(FIELD, "");
        try {
            String[] parts = value.split(":", 2);
            SecretKey secret = key(false);
            if (parts.length != 2 || secret == null) return null;
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, secret, new GCMParameterSpec(128, Base64.decode(parts[0], Base64.NO_WRAP)));
            return new String(cipher.doFinal(Base64.decode(parts[1], Base64.NO_WRAP)), StandardCharsets.UTF_8);
        } catch (Exception ignored) { return null; }
    }

    static void clear(Context context) {
        context.getSharedPreferences(Api.PREFS,Context.MODE_PRIVATE).edit().remove(FIELD).apply();
    }

    static void save(Context context, String recovery) {
        if (Build.VERSION.SDK_INT < 23 || recovery == null || recovery.isEmpty()) return;
        try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, key(true));
            String value = Base64.encodeToString(cipher.getIV(), Base64.NO_WRAP) + ":" +
                    Base64.encodeToString(cipher.doFinal(recovery.getBytes(StandardCharsets.UTF_8)), Base64.NO_WRAP);
            context.getSharedPreferences(Api.PREFS, Context.MODE_PRIVATE).edit().putString(FIELD, value).apply();
        } catch (Exception ignored) { /* O acesso continua em memória sem armazenamento seguro. */ }
    }
}
