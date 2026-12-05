package com.downplus.app;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.*;
import java.text.SimpleDateFormat;
import java.util.*;
import org.json.*;

/** Local history, favourites and the offline write queue. This is the source of truth on the phone. */
class LocalDb extends SQLiteOpenHelper {
  private static LocalDb inst;
  static synchronized LocalDb get(Context c) { if (inst == null) inst = new LocalDb(c.getApplicationContext()); return inst; }
  private LocalDb(Context c) { super(c, "downplus.db", null, 1); }

  @Override public void onCreate(SQLiteDatabase d) {
    d.execSQL("CREATE TABLE history(id INTEGER PRIMARY KEY AUTOINCREMENT, title TEXT, url TEXT, size INTEGER, status TEXT, at TEXT, remote_id TEXT)");
    d.execSQL("CREATE TABLE favs(url TEXT PRIMARY KEY, title TEXT, at TEXT, synced INTEGER DEFAULT 0)");
    d.execSQL("CREATE TABLE ops(id INTEGER PRIMARY KEY AUTOINCREMENT, kind TEXT, payload TEXT)");
  }
  @Override public void onUpgrade(SQLiteDatabase d, int o, int n) { }

  static String now() { SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US); f.setTimeZone(TimeZone.getTimeZone("UTC")); return f.format(new Date()); }

  static class Item { long id; String title, url, at, remoteId; long size; boolean fav; }

  synchronized void addDownload(String title, String url, long size) {
    SQLiteDatabase d = getWritableDatabase();
    ContentValues cv = new ContentValues(); cv.put("title", title); cv.put("url", url); cv.put("size", size); cv.put("status", "completed"); cv.put("at", now());
    long id = d.insert("history", null, cv);
    enqueue("dl_insert", J.o("local_id", id));
  }

  synchronized void deleteDownload(long id) {
    SQLiteDatabase d = getWritableDatabase();
    String remote = null;
    try (Cursor c = d.rawQuery("SELECT remote_id FROM history WHERE id=?", new String[]{String.valueOf(id)})) { if (c.moveToFirst()) remote = c.getString(0); }
    d.delete("history", "id=?", new String[]{String.valueOf(id)});
    if (remote != null) enqueue("dl_delete", J.o("remote_id", remote));
    else d.delete("ops", "kind='dl_insert' AND payload LIKE ?", new String[]{"%\"local_id\":" + id + "}%"});
  }

  synchronized List<Item> history() {
    List<Item> l = new ArrayList<>();
    try (Cursor c = getReadableDatabase().rawQuery("SELECT id,title,url,size,at,remote_id FROM history ORDER BY at DESC, id DESC LIMIT 200", null)) {
      while (c.moveToNext()) { Item i = new Item(); i.id = c.getLong(0); i.title = c.getString(1); i.url = c.getString(2); i.size = c.getLong(3); i.at = c.getString(4); i.remoteId = c.getString(5); i.fav = isFav(i.url); l.add(i); }
    }
    return l;
  }

  synchronized boolean isFav(String url) {
    try (Cursor c = getReadableDatabase().rawQuery("SELECT 1 FROM favs WHERE url=?", new String[]{url})) { return c.moveToFirst(); }
  }

  synchronized void addFav(String title, String url) {
    if (isFav(url)) return;
    ContentValues cv = new ContentValues(); cv.put("url", url); cv.put("title", title); cv.put("at", now());
    getWritableDatabase().insert("favs", null, cv);
    enqueue("fav_insert", J.o("url", url));
  }

  synchronized void removeFav(String url) {
    getWritableDatabase().delete("favs", "url=?", new String[]{url});
    getWritableDatabase().delete("ops", "kind='fav_insert' AND payload LIKE ?", new String[]{"%" + J.o("url", url).toString().replace("{", "").replace("}", "") + "%"});
    enqueue("fav_delete", J.o("url", url));
  }

  synchronized List<Item> favs() {
    List<Item> l = new ArrayList<>();
    try (Cursor c = getReadableDatabase().rawQuery("SELECT title,url,at FROM favs ORDER BY at DESC", null)) {
      while (c.moveToNext()) { Item i = new Item(); i.title = c.getString(0); i.url = c.getString(1); i.at = c.getString(2); i.fav = true; l.add(i); }
    }
    return l;
  }

  synchronized void enqueue(String kind, JSONObject p) {
    ContentValues cv = new ContentValues(); cv.put("kind", kind); cv.put("payload", p.toString());
    getWritableDatabase().insert("ops", null, cv);
  }
  synchronized void clearQueue() { getWritableDatabase().delete("ops", null, null); }

  /** On sign-in: queue everything on the phone that the server has not seen. */
  synchronized void queueUnsynced() {
    SQLiteDatabase d = getWritableDatabase();
    d.delete("ops", null, null);
    try (Cursor c = d.rawQuery("SELECT id FROM history WHERE remote_id IS NULL", null)) { while (c.moveToNext()) enqueue("dl_insert", J.o("local_id", c.getLong(0))); }
    try (Cursor c = d.rawQuery("SELECT url FROM favs WHERE synced=0", null)) { while (c.moveToNext()) enqueue("fav_insert", J.o("url", c.getString(0))); }
  }

  synchronized Cursor ops() { return getReadableDatabase().rawQuery("SELECT id,kind,payload FROM ops ORDER BY id", null); }
  synchronized int pending() { try (Cursor c = getReadableDatabase().rawQuery("SELECT COUNT(*) FROM ops", null)) { c.moveToFirst(); return c.getInt(0); } }
  synchronized void dropOp(long id) { getWritableDatabase().delete("ops", "id=?", new String[]{String.valueOf(id)}); }
  synchronized Item downloadById(long id) {
    try (Cursor c = getReadableDatabase().rawQuery("SELECT id,title,url,size,at FROM history WHERE id=?", new String[]{String.valueOf(id)})) {
      if (!c.moveToFirst()) return null; Item i = new Item(); i.id = c.getLong(0); i.title = c.getString(1); i.url = c.getString(2); i.size = c.getLong(3); i.at = c.getString(4); return i; }
  }
  synchronized String favTitle(String url) {
    try (Cursor c = getReadableDatabase().rawQuery("SELECT title FROM favs WHERE url=?", new String[]{url})) { return c.moveToFirst() ? c.getString(0) : ""; }
  }
  synchronized void setRemote(long id, String rid) { ContentValues cv = new ContentValues(); cv.put("remote_id", rid); getWritableDatabase().update("history", cv, "id=?", new String[]{String.valueOf(id)}); }
  synchronized void setFavSynced(String url) { ContentValues cv = new ContentValues(); cv.put("synced", 1); getWritableDatabase().update("favs", cv, "url=?", new String[]{url}); }
  synchronized boolean hasRemote(String rid) { try (Cursor c = getReadableDatabase().rawQuery("SELECT 1 FROM history WHERE remote_id=?", new String[]{rid})) { return c.moveToFirst(); } }
  synchronized void mergeRemoteDownload(String rid, String title, String url, long size, String at) {
    if (hasRemote(rid)) return;
    ContentValues cv = new ContentValues(); cv.put("title", title); cv.put("url", url); cv.put("size", size); cv.put("status", "completed"); cv.put("at", at); cv.put("remote_id", rid);
    getWritableDatabase().insert("history", null, cv);
  }
  synchronized void mergeRemoteFav(String title, String url, String at) {
    ContentValues cv = new ContentValues(); cv.put("url", url); cv.put("title", title); cv.put("at", at); cv.put("synced", 1);
    getWritableDatabase().insertWithOnConflict("favs", null, cv, SQLiteDatabase.CONFLICT_IGNORE);
  }
}

/** Tiny helper: build a JSONObject with one key without checked exceptions. */
class J {
  static JSONObject o(String k, Object v) { try { return new JSONObject().put(k, v); } catch (JSONException e) { return new JSONObject(); } }
}
