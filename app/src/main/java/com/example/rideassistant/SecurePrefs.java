package com.example.rideassistant;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;
import java.nio.ByteBuffer;
import java.security.KeyStore;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/** Encrypts the two tank measurements in secure releases, preserving the prefs API. */
final class SecurePrefs implements SharedPreferences {
    private static final String ALIAS = "ride_fuel_v1";
    private static final String PREFIX = "gcm1:";
    private final Context context;
    private final SharedPreferences source;

    static SharedPreferences ride(Context context) {
        SharedPreferences raw = context.getSharedPreferences("ride_speed", Context.MODE_PRIVATE);
        return BuildConfig.SECURE_RELEASE ? new SecurePrefs(context.getApplicationContext(), raw) : raw;
    }

    static boolean migrate(Context context) {
        SharedPreferences raw = context.getSharedPreferences("ride_speed", Context.MODE_PRIVATE);
        SecurePrefs secure = new SecurePrefs(context.getApplicationContext(), raw);
        try {
            if (raw.contains(FuelTracking.REMAINING)) secure.getFloat(FuelTracking.REMAINING, -1);
            if (raw.contains(FuelTracking.CAPACITY)) secure.getFloat(FuelTracking.CAPACITY, -1);
            return true;
        } catch (RuntimeException failure) { return false; }
    }

    private SecurePrefs(Context context, SharedPreferences source) {
        this.context = context;
        this.source = source;
    }

    private static boolean sensitive(String key) {
        return FuelTracking.REMAINING.equals(key) || FuelTracking.CAPACITY.equals(key);
    }

    private static SecretKey key() throws Exception {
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

    private static String seal(float value) throws Exception {
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, key());
        byte[] plain = ByteBuffer.allocate(4).putFloat(value).array();
        byte[] encrypted = cipher.doFinal(plain);
        java.util.Arrays.fill(plain, (byte) 0);
        byte[] iv = cipher.getIV();
        if (iv.length != 12) throw new IllegalStateException("invalid IV");
        byte[] stored = new byte[iv.length + encrypted.length];
        System.arraycopy(iv, 0, stored, 0, iv.length);
        System.arraycopy(encrypted, 0, stored, iv.length, encrypted.length);
        String result = PREFIX + Base64.encodeToString(stored, Base64.NO_WRAP);
        java.util.Arrays.fill(encrypted, (byte) 0);
        java.util.Arrays.fill(stored, (byte) 0);
        return result;
    }

    private static float open(String text) throws Exception {
        if (!text.startsWith(PREFIX)) throw new IllegalArgumentException("invalid vault version");
        byte[] stored = Base64.decode(text.substring(PREFIX.length()), Base64.NO_WRAP);
        if (stored.length < 32) throw new IllegalArgumentException("invalid vault data");
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE, key(), new GCMParameterSpec(128, stored, 0, 12));
        byte[] plain = cipher.doFinal(stored, 12, stored.length - 12);
        if (plain.length != 4) throw new IllegalArgumentException("invalid vault value");
        float value = ByteBuffer.wrap(plain).getFloat();
        java.util.Arrays.fill(plain, (byte) 0);
        java.util.Arrays.fill(stored, (byte) 0);
        return value;
    }

    private RuntimeException failure() {
        SecurityGate.violate(context);
        return new SecurityException("Secure local storage unavailable");
    }

    @Override public float getFloat(String key, float fallback) {
        if (!sensitive(key)) return source.getFloat(key, fallback);
        Object value = source.getAll().get(key);
        if (value == null) return fallback;
        try {
            if (value instanceof String) return open((String) value);
            if (!(value instanceof Float)) throw failure();
            float old = (Float) value;
            String sealed = seal(old);
            String pending = key + "_secure_pending";
            if (!source.edit().putString(pending, sealed).commit()) throw failure();
            if (Float.compare(open(source.getString(pending, "")), old) != 0) throw failure();
            if (!source.edit().putString(key, sealed).remove(pending).commit()) throw failure();
            return old;
        } catch (SecurityException error) { throw error; }
          catch (RuntimeException error) { throw failure(); }
          catch (Exception error) { throw failure(); }
    }

    @Override public Map<String, ?> getAll() {
        Map<String, Object> all = new HashMap<>(source.getAll());
        for (String key : new String[]{FuelTracking.REMAINING, FuelTracking.CAPACITY})
            if (all.containsKey(key)) all.put(key, getFloat(key, -1));
        return all;
    }
    @Override public String getString(String key, String fallback) {
        if (sensitive(key)) throw failure();
        return source.getString(key, fallback);
    }
    @Override public Set<String> getStringSet(String key, Set<String> fallback) { return source.getStringSet(key, fallback); }
    @Override public int getInt(String key, int fallback) { return source.getInt(key, fallback); }
    @Override public long getLong(String key, long fallback) { return source.getLong(key, fallback); }
    @Override public boolean getBoolean(String key, boolean fallback) { return source.getBoolean(key, fallback); }
    @Override public boolean contains(String key) { return source.contains(key); }
    @Override public void registerOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener listener) {
        source.registerOnSharedPreferenceChangeListener(listener);
    }
    @Override public void unregisterOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener listener) {
        source.unregisterOnSharedPreferenceChangeListener(listener);
    }
    @Override public Editor edit() { return new SecureEditor(source.edit()); }

    private final class SecureEditor implements Editor {
        private final Editor delegate;
        SecureEditor(Editor delegate) { this.delegate = delegate; }
        @Override public Editor putFloat(String key, float value) {
            if (!sensitive(key)) delegate.putFloat(key, value);
            else try { delegate.putString(key, seal(value)); }
                 catch (Exception failure) { throw SecurePrefs.this.failure(); }
            return this;
        }
        @Override public Editor putString(String key, String value) {
            if (sensitive(key)) throw SecurePrefs.this.failure();
            delegate.putString(key, value); return this;
        }
        @Override public Editor putStringSet(String key, Set<String> value) { delegate.putStringSet(key, value); return this; }
        @Override public Editor putInt(String key, int value) { delegate.putInt(key, value); return this; }
        @Override public Editor putLong(String key, long value) { delegate.putLong(key, value); return this; }
        @Override public Editor putBoolean(String key, boolean value) { delegate.putBoolean(key, value); return this; }
        @Override public Editor remove(String key) { delegate.remove(key); return this; }
        @Override public Editor clear() { delegate.clear(); return this; }
        @Override public boolean commit() { return delegate.commit(); }
        @Override public void apply() { delegate.apply(); }
    }
}
