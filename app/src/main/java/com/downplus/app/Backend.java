package com.downplus.app;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import org.json.*;

/** Thin Supabase REST client. Every call can fail; callers must never block downloads on it. */
class Backend {
  static class Res {
    int code; String body = "";
    boolean ok() { return code >= 200 && code < 300; }
  }

  static String URL = BuildConfig.SUPABASE_URL;
  static String KEY = BuildConfig.SUPABASE_KEY;   // publishable key only, never the secret key

  static boolean enabled() { return URL != null && !URL.isEmpty() && KEY != null && !KEY.isEmpty(); }

  /** Throws IOException on no network / timeout. Returns the HTTP result otherwise. */
  static Res call(String method, String path, String bearer, String body, String prefer) throws IOException {
    HttpURLConnection c = (HttpURLConnection) new java.net.URL(URL + path).openConnection();
    c.setConnectTimeout(10000); c.setReadTimeout(20000);
    c.setRequestMethod(method);
    c.setRequestProperty("apikey", KEY);
    c.setRequestProperty("Content-Type", "application/json");
    c.setRequestProperty("Accept", "application/json");
    if (bearer != null) c.setRequestProperty("Authorization", "Bearer " + bearer);
    if (prefer != null) c.setRequestProperty("Prefer", prefer);
    if (body != null) {
      c.setDoOutput(true);
      try (OutputStream os = c.getOutputStream()) { os.write(body.getBytes(StandardCharsets.UTF_8)); }
    }
    Res r = new Res();
    r.code = c.getResponseCode();
    InputStream is = r.code >= 400 ? c.getErrorStream() : c.getInputStream();
    if (is != null) {
      try (InputStream in = is; ByteArrayOutputStream bo = new ByteArrayOutputStream()) {
        byte[] b = new byte[4096]; int n; while ((n = in.read(b)) > 0) bo.write(b, 0, n);
        r.body = bo.toString("UTF-8");
      }
    }
    c.disconnect();
    return r;
  }

  static String enc(String s) { try { return URLEncoder.encode(s, "UTF-8"); } catch (Exception e) { return s; } }

  /** Result of an auth attempt: session tokens on success, a short error text otherwise. */
  static class Auth { String access, refresh, uid, email, error; boolean ok() { return error == null; } }

  static Auth auth(String path, JSONObject payload, String email) {
    Auth a = new Auth();
    if (!enabled()) { a.error = "disabled"; return a; }
    try {
      Res r = call("POST", path, null, payload.toString(), null);
      JSONObject j = r.body.isEmpty() ? new JSONObject() : new JSONObject(r.body);
      if (r.ok() && j.has("access_token")) {
        a.access = j.getString("access_token"); a.refresh = j.optString("refresh_token", "");
        JSONObject u = j.optJSONObject("user");
        a.uid = u != null ? u.optString("id", "") : ""; a.email = u != null ? u.optString("email", email) : email;
        if (a.uid.isEmpty()) a.error = "bad_response";
      } else if (r.ok()) a.error = "confirm_email";
      else if (r.code == 429) a.error = "rate_limited";
      else if (r.code >= 500) a.error = "server";
      else a.error = "rejected:" + j.optString("msg", j.optString("error_description", j.optString("message", "")));
    } catch (IOException e) { a.error = "network"; }
    catch (JSONException e) { a.error = "bad_response"; }
    return a;
  }

  static Auth signUp(String email, String pw) throws JSONException {
    return auth("/auth/v1/signup", new JSONObject().put("email", email).put("password", pw), email);
  }
  static Auth signIn(String email, String pw) throws JSONException {
    return auth("/auth/v1/token?grant_type=password", new JSONObject().put("email", email).put("password", pw), email);
  }
  /** error "rejected:..." means the refresh token is dead (sign out locally); anything else is transient. */
  static Auth refresh(String refreshToken) throws JSONException {
    return auth("/auth/v1/token?grant_type=refresh_token", new JSONObject().put("refresh_token", refreshToken), null);
  }
  static void logout(String access) { try { call("POST", "/auth/v1/logout", access, null, null); } catch (IOException ignored) { } }
}
