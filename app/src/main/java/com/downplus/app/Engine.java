package com.downplus.app;

import java.io.*;
import java.net.*;
import java.util.regex.*;

/** Pure-Java download engine: direct media links, plus pages that embed a direct video. */
public class Engine {
  public interface Sink {
    void status(String s);
    OutputStream begin(String name, String mime, long total) throws IOException;
    void progress(long done);
    void done(long size);
    void fail();
  }

  static HttpURLConnection open(String u) throws IOException {
    HttpURLConnection c = (HttpURLConnection) new URL(u).openConnection();
    c.setConnectTimeout(15000); c.setReadTimeout(20000); c.setInstanceFollowRedirects(true);
    c.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 13) DownPlus/1.0");
    return c;
  }

  public static void fetch(String url, Sink sink) throws Exception {
    String host = "";
    try { host = new URL(url).getHost().toLowerCase(); } catch (Exception e) {}
    if (host.matches(".*(youtube\\.com|youtu\\.be)$")) throw new IOException("يوتيوب غير مدعوم");
    for (int hop = 0; hop < 2; hop++) {
      HttpURLConnection c = open(url);
      int code = c.getResponseCode();
      if (code >= 400) throw new IOException("السيرفر رد بـ " + code);
      String type = c.getContentType() == null ? "" : c.getContentType().toLowerCase();
      if (type.startsWith("text/html") || type.contains("xhtml")) {
        if (hop == 1) throw new IOException("الرابط مش ملف فيديو");
        StringBuilder sb = new StringBuilder(); byte[] buf = new byte[8192]; int n; InputStream in = c.getInputStream();
        while ((n = in.read(buf)) > 0 && sb.length() < 2000000) sb.append(new String(buf, 0, n, "UTF-8"));
        in.close();
        String found = findMedia(sb.toString(), url);
        if (found == null) throw new IOException("الصفحة مفيهاش فيديو مباشر. التطبيق بيدعم روابط الملفات فقط");
        url = found; sink.status("لقيت الفيديو في الصفحة…"); continue;
      }
      download(c, type, sink); return;
    }
  }

  static String findMedia(String html, String base) {
    Pattern[] ps = {
      Pattern.compile("<meta[^>]+property=[\"']og:video(?::secure_url|:url)?[\"'][^>]+content=[\"']([^\"']+)", Pattern.CASE_INSENSITIVE),
      Pattern.compile("<meta[^>]+content=[\"']([^\"']+)[\"'][^>]+property=[\"']og:video", Pattern.CASE_INSENSITIVE),
      Pattern.compile("<(?:video|source)[^>]+src=[\"']([^\"']+)", Pattern.CASE_INSENSITIVE),
      Pattern.compile("[\"'](https?:[^\"'\\s<>]+?\\.(?:mp4|webm|mp3|m4a)(?:\\?[^\"'\\s<>]*)?)[\"']", Pattern.CASE_INSENSITIVE)};
    for (Pattern p : ps) {
      Matcher m = p.matcher(html);
      while (m.find()) {
        String u = m.group(1).replace("&amp;", "&").replace("\\/", "/");
        if (u.matches("(?i).*\\.(m3u8|mpd)(\\?.*)?$")) continue;
        try { return new URL(new URL(base), u).toString(); } catch (Exception e) {}
      }
    }
    return null;
  }

  static void download(HttpURLConnection c, String type, Sink sink) throws Exception {
    long total = c.getContentLengthLong();
    String mime = type.contains(";") ? type.substring(0, type.indexOf(';')).trim() : type;
    if (mime.contains("mpegurl")) throw new IOException("روابط البث (m3u8) غير مدعومة");
    if (!(mime.startsWith("video/") || mime.startsWith("audio/") || mime.equals("application/octet-stream") || mime.equals("application/mp4")))
      throw new IOException("نوع الملف (" + mime + ") مش فيديو ولا صوت");
    String name = null;
    String cd = c.getHeaderField("Content-Disposition");
    if (cd != null) { Matcher m = Pattern.compile("filename=\"?([^\";]+)").matcher(cd); if (m.find()) name = m.group(1); }
    if (name == null) { String p = c.getURL().getPath(); name = p.substring(p.lastIndexOf('/') + 1); if (name.isEmpty()) name = "video"; }
    name = name.replaceAll("[\\\\/:*?\"<>|]", "_");
    if (!name.contains(".")) name += mime.equals("audio/mpeg") ? ".mp3" : mime.startsWith("audio/") ? ".m4a" : ".mp4";
    if (mime.equals("application/octet-stream")) mime = name.endsWith(".mp3") ? "audio/mpeg" : name.endsWith(".webm") ? "video/webm" : "video/mp4";
    name = "DownPlus_" + name;
    long done = 0;
    OutputStream os = sink.begin(name, mime, total);
    try (InputStream in = c.getInputStream()) {
      byte[] buf = new byte[65536]; int n;
      while ((n = in.read(buf)) > 0) { os.write(buf, 0, n); done += n; sink.progress(done); }
      os.close();
    } catch (Exception e) { sink.fail(); throw e; }
    if (done == 0) { sink.fail(); throw new IOException("الملف فاضي"); }
    sink.done(done);
  }
}
