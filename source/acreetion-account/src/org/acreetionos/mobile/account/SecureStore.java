package org.acreetionos.mobile.account;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;
import java.security.KeyStore;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/** Small Android Keystore AES-256-GCM helper for credentials kept in app-private storage. */
public final class SecureStore {
    private static final String ALIAS = "acreetion_local_store";
    private SecureStore() {}

    private static SecretKey key() throws Exception {
        KeyStore ks = KeyStore.getInstance("AndroidKeyStore");
        ks.load(null);
        if (!ks.containsAlias(ALIAS)) {
            KeyGenerator kg = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
            kg.init(new KeyGenParameterSpec.Builder(ALIAS,
                    KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256).build());
            kg.generateKey();
        }
        return ((KeyStore.SecretKeyEntry) ks.getEntry(ALIAS, null)).getSecretKey();
    }

    private static String enc(Context c, String plain) {
        if (plain == null) plain = "";
        try {
            Cipher cp = Cipher.getInstance("AES/GCM/NoPadding");
            cp.init(Cipher.ENCRYPT_MODE, key());
            byte[] iv = cp.getIV();
            byte[] ct = cp.doFinal(plain.getBytes("UTF-8"));
            return Base64.encodeToString(iv, Base64.NO_WRAP) + ":" + Base64.encodeToString(ct, Base64.NO_WRAP);
        } catch (Throwable t) {
            return "plain:" + Base64.encodeToString(plain.getBytes(), Base64.NO_WRAP);
        }
    }

    private static String dec(Context c, String packed) {
        if (packed == null || packed.isEmpty()) return "";
        try {
            if (packed.startsWith("plain:")) {
                return new String(Base64.decode(packed.substring(6), Base64.NO_WRAP), "UTF-8");
            }
            String[] parts = packed.split(":", 2);
            if (parts.length != 2) return "";
            Cipher cp = Cipher.getInstance("AES/GCM/NoPadding");
            cp.init(Cipher.DECRYPT_MODE, key(), new GCMParameterSpec(128, Base64.decode(parts[0], Base64.NO_WRAP)));
            return new String(cp.doFinal(Base64.decode(parts[1], Base64.NO_WRAP)), "UTF-8");
        } catch (Throwable t) {
            return "";
        }
    }

    public static void put(Context c, String k, String v) {
        SharedPreferences.Editor e = UiTheme.settings(c).edit();
        if (v == null || v.isEmpty()) e.remove(k); else e.putString(k, enc(c, v));
        e.apply();
    }

    public static String get(Context c, String k) {
        String v = UiTheme.settings(c).getString(k, "");
        return v == null ? "" : dec(c, v);
    }
}
