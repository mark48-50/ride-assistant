package com.example.rideassistant;

import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;
import android.util.Log;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/**
 * The saved rides, encrypted with AES-GCM under a key that never leaves Android Keystore.
 *
 * A readable copy under {@link RideHistory#KEY} (from an older version, or written because the
 * Keystore failed) is always the true one until an encrypted copy has been read back and matched.
 */
final class RideStore {
    static final String ENCRYPTED = "ride_history_enc";
    /** Where history that cannot be opened is set aside, so that a new ride never writes over it. */
    static final String UNREADABLE = "ride_history_unreadable_";
    private static final String ALIAS = "ride_history_v1";
    private static final int IV_BYTES = 12;
    private static String openedFrom, opened;
    private static boolean migrationFailed;

    /** All saved rides as a JSON array, "[]" when there are none or they cannot be opened. */
    static synchronized String read(SharedPreferences prefs) {
        String plain = prefs.getString(RideHistory.KEY, null);
        if (plain != null) {
            migrate(prefs, plain);
            if (BuildConfig.SECURE_RELEASE && prefs.contains(RideHistory.KEY)) {
                SecurityGate.violate();
                throw new SecurityException("Secure ride storage unavailable");
            }
            return plain;
        }
        String sealed = prefs.getString(ENCRYPTED, null);
        if (sealed == null) return "[]";
        String rides = open(sealed);
        if (BuildConfig.SECURE_RELEASE && rides == null) {
            SecurityGate.violate();
            throw new SecurityException("Secure ride storage unavailable");
        }
        return rides == null ? "[]" : rides;
    }

    static synchronized boolean secureReady(SharedPreferences prefs) {
        if (!BuildConfig.SECURE_RELEASE) return true;
        if (prefs.contains(RideHistory.KEY)) return false;
        String sealed = prefs.getString(ENCRYPTED, null);
        return sealed == null || open(sealed) != null;
    }

    static synchronized void forgetDecryptedCache() {
        openedFrom = null;
        opened = null;
    }

    /** Adds the new history to the caller's edit. */
    static synchronized void put(SharedPreferences prefs, SharedPreferences.Editor editor, String rides) {
        String old = prefs.getString(ENCRYPTED, null);
        if (old != null && !prefs.contains(RideHistory.KEY) && open(old) == null) {
            if (BuildConfig.SECURE_RELEASE) {
                SecurityGate.violate();
                throw new SecurityException("Secure ride storage unavailable");
            }
            editor.putString(UNREADABLE + System.currentTimeMillis(), old);
        }
        try {
            editor.putString(ENCRYPTED, seal(rides)).remove(RideHistory.KEY);
        } catch (GeneralSecurityException | java.io.IOException error) {
            if (BuildConfig.SECURE_RELEASE) {
                SecurityGate.violate();
                throw new SecurityException("Secure ride storage unavailable");
            }
            // Losing a ride is worse than storing it readable; the next start tries again.
            Log.e("RideAssistant", "Could not encrypt ride history", error);
            editor.putString(RideHistory.KEY, rides).remove(ENCRYPTED);
        }
    }

    /** Removes every saved ride, including any that could not be opened. */
    static synchronized void clear(SharedPreferences prefs, SharedPreferences.Editor editor) {
        editor.remove(RideHistory.KEY).remove(ENCRYPTED);
        for (String key : prefs.getAll().keySet()) {
            if (key.startsWith(UNREADABLE)) editor.remove(key);
        }
        openedFrom = null;
        opened = null;
    }

    /** Write the encrypted copy, read it back, and only then remove the readable one. */
    private static void migrate(SharedPreferences prefs, String plain) {
        if (migrationFailed) return;
        try {
            if (!prefs.edit().putString(ENCRYPTED, seal(plain)).commit()) throw new java.io.IOException("write failed");
            openedFrom = null;
            if (!plain.equals(open(prefs.getString(ENCRYPTED, "")))) throw new java.io.IOException("copy did not match");
            prefs.edit().remove(RideHistory.KEY).commit();
        } catch (GeneralSecurityException | java.io.IOException error) {
            migrationFailed = true;
            Log.e("RideAssistant", "Ride history stays unencrypted for now", error);
        }
    }

    private static String open(String sealed) {
        // The screen re-reads the history every second; decrypt only when it has changed.
        if (sealed.equals(openedFrom)) return opened;
        try {
            byte[] bytes = Base64.decode(sealed, Base64.NO_WRAP);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, key(), new GCMParameterSpec(128, bytes, 0, IV_BYTES));
            String rides = new String(cipher.doFinal(bytes, IV_BYTES, bytes.length - IV_BYTES),
                    StandardCharsets.UTF_8);
            openedFrom = sealed;
            opened = rides;
            return rides;
        } catch (GeneralSecurityException | java.io.IOException | IllegalArgumentException error) {
            Log.e("RideAssistant", "Could not open ride history", error);
            return null;
        }
    }

    private static String seal(String rides) throws GeneralSecurityException, java.io.IOException {
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, key());
        byte[] iv = cipher.getIV();
        byte[] data = cipher.doFinal(rides.getBytes(StandardCharsets.UTF_8));
        if (iv.length != IV_BYTES) throw new GeneralSecurityException("unexpected IV length");
        byte[] bytes = new byte[IV_BYTES + data.length];
        System.arraycopy(iv, 0, bytes, 0, IV_BYTES);
        System.arraycopy(data, 0, bytes, IV_BYTES, data.length);
        return Base64.encodeToString(bytes, Base64.NO_WRAP);
    }

    private static SecretKey key() throws GeneralSecurityException, java.io.IOException {
        KeyStore store = KeyStore.getInstance("AndroidKeyStore");
        store.load(null);
        java.security.Key saved = store.getKey(ALIAS, null);
        if (saved != null) return (SecretKey) saved;
        KeyGenerator generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        generator.init(new KeyGenParameterSpec.Builder(ALIAS,
                KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256).build());
        return generator.generateKey();
    }
}
