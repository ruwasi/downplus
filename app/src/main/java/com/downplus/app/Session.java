package com.downplus.app;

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

/** Tokens are AES-GCM encrypted with a non-exportable Android Keystore key. The password is never stored.
 *  If the keystore is unavailable, nothing is stored (the user simply stays signed out). */
class Session {
  private static SharedPreferences sp;
  private static SecretKey key;
  private static final String ALIAS = "dp_session_key";

  static synchronized void init(Context c) {
    if (sp != null) return;
    try {
      KeyStore ks = KeyStore.getInstance("AndroidKeyStore"); ks.load(null);
      if (!ks.containsAlias(ALIAS)) {
        KeyGenerator g = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        g.init(new KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
          .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setKeySize(256).build());
        g.generateKey();
      }
      key = (SecretKey) ks.getKey(ALIAS, null);
      sp = c.getSharedPreferences("dp_session", Context.MODE_PRIVATE);
    } catch (Throwable t) { sp = null; key = null; }
  }

  private static String enc(String s) {
    try {
      Cipher c = Cipher.getInstance("AES/GCM/NoPadding"); c.init(Cipher.ENCRYPT_MODE, key);
      byte[] iv = c.getIV(), ct = c.doFinal(s.getBytes("UTF-8")), o = new byte[iv.length + ct.length];
      System.arraycopy(iv, 0, o, 0, iv.length); System.arraycopy(ct, 0, o, iv.length, ct.length);
      return Base64.encodeToString(o, Base64.NO_WRAP);
    } catch (Throwable t) { return null; }
  }
  private static String dec(String s) {
    try {
      byte[] o = Base64.decode(s, Base64.NO_WRAP);
      Cipher c = Cipher.getInstance("AES/GCM/NoPadding"); c.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(128, o, 0, 12));
      return new String(c.doFinal(o, 12, o.length - 12), "UTF-8");
    } catch (Throwable t) { return null; }
  }
  private static String get(String k) { if (sp == null) return null; String v = sp.getString(k, null); return v == null ? null : dec(v); }

  static synchronized boolean signedIn() { return get("uid") != null; }
  static synchronized String uid() { return get("uid"); }
  static synchronized String email() { String e = get("email"); return e == null ? "" : e; }
  static synchronized String access() { return get("access"); }
  static synchronized String refresh() { return get("refresh"); }

  static synchronized boolean save(Backend.Auth a) {
    if (sp == null) return false;
    String u = enc(a.uid), e = enc(a.email == null ? "" : a.email), t = enc(a.access), r = enc(a.refresh == null ? "" : a.refresh);
    if (u == null || e == null || t == null || r == null) return false;
    sp.edit().putString("uid", u).putString("email", e).putString("access", t).putString("refresh", r).apply();
    return true;
  }
  static synchronized void saveTokens(Backend.Auth a) {
    if (sp == null) return;
    String t = enc(a.access), r = enc(a.refresh == null ? "" : a.refresh);
    if (t != null && r != null) sp.edit().putString("access", t).putString("refresh", r).apply();
  }
  static synchronized void clear() { if (sp != null) sp.edit().clear().apply(); }
}
