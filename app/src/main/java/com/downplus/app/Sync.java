package com.downplus.app;

import android.content.Context;
import android.database.Cursor;
import java.io.IOException;
import java.util.concurrent.*;
import org.json.*;

/** Best-effort sync. Never throws to callers, never blocks the UI or a download. */
class Sync {
  private static final ExecutorService EX = Executors.newSingleThreadExecutor();
  private static long nextTry = 0; private static int fails = 0;

  static void flushAsync(final Context c) {
    if (!Backend.enabled() || !Session.signedIn()) return;
    EX.execute(() -> { try { flush(c); } catch (Throwable t) { fail(); } });
  }

  static void afterSignIn(final Context c) {
    LocalDb.get(c).queueUnsynced(); nextTry = 0; fails = 0;
    EX.execute(() -> { try { flush(c); pull(c); } catch (Throwable t) { fail(); } });
  }

  static void signOut(Context c) {
    final String a = Session.access();
    LocalDb.get(c).clearQueue();   // pending writes belong to the account that made them
    Session.clear();
    if (a != null) EX.execute(() -> Backend.logout(a));
  }

  private static void fail() { fails = Math.min(fails + 1, 8); nextTry = System.currentTimeMillis() + Math.min(30000L << fails, 3600000L); }

  /** Returns true if token refreshed. Dead refresh token signs out locally; downloading is unaffected. */
  private static boolean refresh(Context c) throws JSONException {
    String rt = Session.refresh();
    if (rt == null) { return false; }
    Backend.Auth a = Backend.refresh(rt);
    if (a.ok()) { Session.saveTokens(a); return true; }
    if (a.error != null && a.error.startsWith("rejected")) { LocalDb.get(c).clearQueue(); Session.clear(); }
    return false;
  }

  static synchronized void flush(Context c) throws Exception {
    if (!Backend.enabled() || !Session.signedIn() || System.currentTimeMillis() < nextTry) return;
    LocalDb db = LocalDb.get(c);
    while (true) {
      long id = -1; String kind = null, payload = null;
      try (Cursor cur = db.ops()) { if (cur.moveToFirst()) { id = cur.getLong(0); kind = cur.getString(1); payload = cur.getString(2); } }
      if (kind == null) break;
      JSONObject p = new JSONObject(payload);
      Backend.Res r;
      try {
        r = exec(db, kind, p);
        if (r != null && r.code == 401) { if (!refresh(c)) { fail(); return; } r = exec(db, kind, p); }
      } catch (IOException e) { fail(); return; }
      if (r == null) { db.dropOp(id); continue; }                       // nothing to send any more
      if (r.ok() || r.code == 409) { done(db, kind, p, r); db.dropOp(id); fails = 0; continue; }
      if (r.code == 401 || r.code == 408 || r.code == 429 || r.code >= 500) { fail(); return; }   // retry later
      db.dropOp(id);                                                    // other 4xx: this write can never succeed
    }
    fails = 0;
  }

  private static Backend.Res exec(LocalDb db, String kind, JSONObject p) throws IOException, JSONException {
    String tok = Session.access(), uid = Session.uid();
    if (tok == null || uid == null) throw new IOException("signed out");
    switch (kind) {
      case "dl_insert": {
        LocalDb.Item i = db.downloadById(p.getLong("local_id"));
        if (i == null) return null;
        JSONObject b = new JSONObject().put("user_id", uid).put("title", i.title).put("source_url", i.url)
          .put("file_size_bytes", i.size).put("status", "completed").put("downloaded_at", i.at);
        return Backend.call("POST", "/rest/v1/downloads", tok, b.toString(), "return=representation");
      }
      case "dl_delete":
        return Backend.call("DELETE", "/rest/v1/downloads?id=eq." + Backend.enc(p.getString("remote_id")), tok, null, null);
      case "fav_insert": {
        String u = p.getString("url");
        JSONObject b = new JSONObject().put("user_id", uid).put("title", db.favTitle(u)).put("source_url", u);
        return Backend.call("POST", "/rest/v1/favourites", tok, b.toString(), null);
      }
      case "fav_delete":
        return Backend.call("DELETE", "/rest/v1/favourites?source_url=eq." + Backend.enc(p.getString("url")), tok, null, null);
    }
    return null;
  }

  private static void done(LocalDb db, String kind, JSONObject p, Backend.Res r) throws JSONException {
    if (kind.equals("dl_insert") && r.ok()) {
      JSONArray a = new JSONArray(r.body);
      if (a.length() > 0) db.setRemote(p.getLong("local_id"), a.getJSONObject(0).getString("id"));
    } else if (kind.equals("fav_insert")) db.setFavSynced(p.getString("url"));
  }

  /** Pull server history and favourites into the local database (merge, never delete local rows). */
  static synchronized void pull(Context c) throws Exception {
    if (!Backend.enabled() || !Session.signedIn()) return;
    LocalDb db = LocalDb.get(c);
    for (int attempt = 0; attempt < 2; attempt++) {
      String tok = Session.access();
      Backend.Res r = Backend.call("GET", "/rest/v1/downloads?select=id,title,source_url,file_size_bytes,status,downloaded_at&order=downloaded_at.desc&limit=50&offset=0", tok, null, null);
      if (r.code == 401) { if (refresh(c)) continue; return; }
      if (!r.ok()) return;
      JSONArray a = new JSONArray(r.body);
      for (int i = 0; i < a.length(); i++) { JSONObject o = a.getJSONObject(i);
        if ("completed".equals(o.optString("status"))) db.mergeRemoteDownload(o.getString("id"), o.optString("title"), o.getString("source_url"), o.optLong("file_size_bytes", 0), o.optString("downloaded_at")); }
      Backend.Res f = Backend.call("GET", "/rest/v1/favourites?select=id,title,source_url,created_at&order=created_at.desc", tok, null, null);
      if (f.ok()) { JSONArray fa = new JSONArray(f.body); for (int i = 0; i < fa.length(); i++) { JSONObject o = fa.getJSONObject(i); db.mergeRemoteFav(o.optString("title"), o.getString("source_url"), o.optString("created_at")); } }
      return;
    }
  }
}
