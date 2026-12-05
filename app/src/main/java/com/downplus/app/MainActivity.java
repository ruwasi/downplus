package com.downplus.app;

import android.app.Activity;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Intent;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.*;
import android.provider.MediaStore;
import android.text.InputType;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.net.*;
import java.util.*;
import java.util.regex.*;

public class MainActivity extends Activity {
  static final int NAVY = 0xFF0F172A, TEAL = 0xFF14B8A6, CARD = 0xFF1E293B, MUTED = 0xFF94A3B8;
  EditText input; Button btn; ProgressBar bar; TextView status, openBtn;
  Typeface font; Handler ui = new Handler(Looper.getMainLooper());
  String currentUrl = ""; Uri savedUri; String savedMime; volatile boolean busy = false;

  int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density); }

  GradientDrawable bg(int color, int r) { GradientDrawable g = new GradientDrawable(); g.setColor(color); g.setCornerRadius(dp(r)); return g; }

  @Override protected void onCreate(Bundle b) {
    super.onCreate(b);
    try { font = Typeface.createFromAsset(getAssets(), "Cairo.ttf"); } catch (Exception e) { font = Typeface.DEFAULT; }
    getWindow().setStatusBarColor(NAVY); getWindow().setNavigationBarColor(NAVY);
    LinearLayout root = new LinearLayout(this);
    root.setOrientation(LinearLayout.VERTICAL); root.setBackgroundColor(NAVY);
    root.setGravity(Gravity.CENTER_VERTICAL); root.setPadding(dp(24), dp(24), dp(24), dp(24));
    root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);

    TextView logo = tv("DownPlus", 34, Color.WHITE, true); logo.setGravity(Gravity.CENTER);
    logo.setText(android.text.Html.fromHtml("Down<font color='#14B8A6'>Plus</font>", 0));
    TextView sub = tv("الصق رابط الفيديو وحمّله على موبايلك", 15, MUTED, false); sub.setGravity(Gravity.CENTER);
    root.addView(logo); root.addView(sub, lp(0, 6, 0, 28));

    input = new EditText(this);
    input.setTypeface(font); input.setTextColor(Color.WHITE); input.setHintTextColor(MUTED);
    input.setHint("https://example.com/video.mp4"); input.setTextSize(15);
    input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
    input.setSingleLine(true); input.setBackground(bg(CARD, 14));
    input.setPadding(dp(16), dp(14), dp(16), dp(14)); input.setTextDirection(View.TEXT_DIRECTION_LTR);
    input.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
    root.addView(input, lp(0, 0, 0, 12));

    TextView paste = tv("لصق من الحافظة", 13, TEAL, true); paste.setPadding(dp(4), dp(4), dp(4), dp(10));
    paste.setOnClickListener(v -> {
      android.content.ClipboardManager cm = (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
      if (cm.hasPrimaryClip() && cm.getPrimaryClip().getItemCount() > 0) {
        CharSequence t = cm.getPrimaryClip().getItemAt(0).coerceToText(this);
        if (t != null) input.setText(t.toString().trim());
      }
    });
    root.addView(paste);

    btn = new Button(this); btn.setText("تحميل"); btn.setTypeface(font, Typeface.BOLD); btn.setTextSize(17);
    btn.setTextColor(NAVY); btn.setAllCaps(false); btn.setBackground(bg(TEAL, 14)); btn.setStateListAnimator(null);
    btn.setOnClickListener(v -> start());
    root.addView(btn, new LinearLayout.LayoutParams(-1, dp(54)));

    bar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
    bar.setMax(1000); bar.setVisibility(View.INVISIBLE);
    bar.getProgressDrawable().setColorFilter(TEAL, PorterDuff.Mode.SRC_IN);
    root.addView(bar, lp(0, 20, 0, 0));
    status = tv("", 14, MUTED, false); status.setGravity(Gravity.CENTER);
    root.addView(status, lp(0, 8, 0, 0));
    openBtn = tv("فتح الملف", 15, TEAL, true); openBtn.setGravity(Gravity.CENTER); openBtn.setVisibility(View.GONE);
    openBtn.setPadding(0, dp(12), 0, dp(12));
    openBtn.setOnClickListener(v -> openFile());
    root.addView(openBtn);

    TextView note = tv("للتحميل من الروابط اللي بتسمح بالتحميل. مش بيفك المحتوى المحمي (DRM). حمّل بس اللي ليك حق فيه.", 11, MUTED, false);
    note.setGravity(Gravity.CENTER); root.addView(note, lp(0, 28, 0, 0));
    LinearLayout links = new LinearLayout(this); links.setGravity(Gravity.CENTER); links.setPadding(0, dp(18), 0, 0);
    String[] names = {"حسابي", "السجل", "المفضلة"};
    for (int k = 0; k < 3; k++) {
      final int kk = k; TextView l = tv(names[k], 14, TEAL, true); l.setPadding(dp(14), dp(6), dp(14), dp(6));
      l.setOnClickListener(v -> { if (kk == 0) AccountUi.account(this, font, () -> { }); else AccountUi.list(this, font, kk == 1, input, () -> { }); });
      links.addView(l);
    }
    root.addView(links);
    TextView about = tv("حول التطبيق والترخيص (GPLv3)", 12, TEAL, false); about.setGravity(Gravity.CENTER);
    about.setPadding(0, dp(14), 0, 0); about.setOnClickListener(v -> showAbout());
    root.addView(about);
    setContentView(root);
    Session.init(getApplicationContext());
    Sync.flushAsync(getApplicationContext());
    try {
      android.net.ConnectivityManager cm = (android.net.ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
      cm.registerDefaultNetworkCallback(new android.net.ConnectivityManager.NetworkCallback() {
        @Override public void onAvailable(android.net.Network n) { Sync.flushAsync(getApplicationContext()); }
      });
    } catch (Throwable t) { }

    Intent i = getIntent();
    if (Intent.ACTION_SEND.equals(i.getAction()) && i.getStringExtra(Intent.EXTRA_TEXT) != null) {
      Matcher m = Pattern.compile("https?://\\S+").matcher(i.getStringExtra(Intent.EXTRA_TEXT));
      if (m.find()) input.setText(m.group());
    }
  }

  TextView tv(String s, int sp, int color, boolean bold) {
    TextView t = new TextView(this); t.setText(s); t.setTextSize(sp); t.setTextColor(color);
    t.setTypeface(font, bold ? Typeface.BOLD : Typeface.NORMAL); return t;
  }
  LinearLayout.LayoutParams lp(int l, int t, int r, int b) {
    LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2); p.setMargins(dp(l), dp(t), dp(r), dp(b)); return p;
  }

  void msg(String s, boolean err) { ui.post(() -> { status.setTextColor(err ? 0xFFF87171 : MUTED); status.setText(s); }); }

  void start() {
    if (busy) return;
    String url = input.getText().toString().trim();
    if (!url.matches("(?i)^https?://\\S+$")) { msg("اكتب رابط صحيح يبدأ بـ http أو https", true); return; }
    currentUrl = url;
    busy = true; btn.setEnabled(false); openBtn.setVisibility(View.GONE); bar.setProgress(0); bar.setVisibility(View.VISIBLE);
    msg("جاري الفحص…", false);
    new Thread(() -> {
      try { run(url); } catch (Exception e) { msg("فشل التحميل: " + e.getMessage(), true); }
      busy = false; ui.post(() -> { btn.setEnabled(true); });
    }).start();
  }

  static boolean engineReady = false;

  void run(final String url0) throws Exception {
    Engine.Sink sink = makeSink();
    if (url0.matches("(?i)^https?://[^?#]*\\.(mp4|webm|mkv|mp3|m4a|mov|ogg|wav)(\\?.*)?$")) { Engine.fetch(url0, sink); return; }
    ytdlp(url0, sink);
  }

  void ytdlp(String url, Engine.Sink sink) throws Exception {
    if (!engineReady) {
      msg("تجهيز المحرّك (أول مرة بياخد وقت)…", false);
      com.yausername.youtubedl_android.YoutubeDL.getInstance().init(getApplication());
      Edition.init(getApplication());
      try { com.yausername.youtubedl_android.YoutubeDL.getInstance().updateYoutubeDL(getApplication(), com.yausername.youtubedl_android.YoutubeDL.UpdateChannel._STABLE); } catch (Throwable t) { }
      engineReady = true;
    }
    File dir = new File(getCacheDir(), "dl"); dir.mkdirs();
    for (File f : dir.listFiles()) f.delete();
    com.yausername.youtubedl_android.YoutubeDLRequest rq = new com.yausername.youtubedl_android.YoutubeDLRequest(url);
    rq.addOption("--no-playlist");
    rq.addOption("-f", Edition.FORMAT);
    if (Edition.MERGE) rq.addOption("--merge-output-format", "mp4");
    rq.addOption("-o", dir.getAbsolutePath() + "/%(title).80s [%(id)s].%(ext)s");
    msg("جاري التحميل…", false);
    try {
      com.yausername.youtubedl_android.YoutubeDL.getInstance().execute(rq, "dp", (p, eta, line) -> {
        final float pf = p;
        ui.post(() -> { if (pf >= 0) bar.setProgress((int) (pf * 10)); status.setTextColor(MUTED); status.setText("جاري التحميل… " + (pf >= 0 ? Math.round(pf) + "%" : "")); });
        return kotlin.Unit.INSTANCE;
      });
    } catch (Exception e) {
      String m = String.valueOf(e.getMessage());
      String[] ls = m.split("\n"); String last = m;
      for (String l : ls) if (l.contains("ERROR")) last = l;
      throw new Exception(last.length() > 300 ? last.substring(0, 300) : last);
    }
    File best = null;
    for (File f : dir.listFiles()) if (!f.getName().endsWith(".part") && !f.getName().endsWith(".ytdl") && (best == null || f.length() > best.length())) best = f;
    if (best == null) throw new Exception("مفيش ملف اتحمّل");
    String n = best.getName(); String ext = n.substring(n.lastIndexOf('.') + 1).toLowerCase();
    String mime = ext.equals("mp4") ? "video/mp4" : ext.equals("webm") ? "video/webm" : ext.equals("mp3") ? "audio/mpeg" : ext.equals("m4a") ? "audio/mp4" : "application/octet-stream";
    OutputStream os = sink.begin(n, mime, best.length());
    try (InputStream in = new FileInputStream(best)) {
      byte[] buf = new byte[65536]; long tot = 0; int r;
      while ((r = in.read(buf)) > 0) { os.write(buf, 0, r); tot += r; sink.progress(tot); }
    } catch (IOException e) { sink.fail(); throw e; }
    os.close(); sink.done(best.length()); best.delete();
  }

  Engine.Sink makeSink() {
    return new Engine.Sink() {
      OutputStream os; Uri out; ContentResolver cr = getContentResolver(); String name, mime; long total, last;
      public void status(String s) { msg(s, false); }
      public OutputStream begin(String n, String m, long t) throws IOException {
        name = n; mime = m; total = t;
        ContentValues cv = new ContentValues();
        cv.put(MediaStore.MediaColumns.DISPLAY_NAME, n); cv.put(MediaStore.MediaColumns.MIME_TYPE, m);
        cv.put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/DownPlus");
        cv.put(MediaStore.MediaColumns.IS_PENDING, 1);
        out = cr.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, cv);
        if (out == null) throw new IOException("تعذر إنشاء الملف");
        os = cr.openOutputStream(out); return os;
      }
      public void progress(final long d) {
        long now = SystemClock.uptimeMillis();
        if (now - last > 200) { last = now; final long t = total;
          ui.post(() -> { if (t > 0) bar.setProgress((int) (d * 1000 / t)); status.setTextColor(MUTED);
            status.setText("جاري التحميل… " + mb(d) + (t > 0 ? " / " + mb(t) : "")); }); }
      }
      public void done(final long size) {
        ContentValues fin = new ContentValues(); fin.put(MediaStore.MediaColumns.IS_PENDING, 0); cr.update(out, fin, null, null);
        savedUri = out; savedMime = mime; final String fn = name;
        try { LocalDb.get(getApplicationContext()).addDownload(fn.contains(".") ? fn.substring(0, fn.lastIndexOf('.')) : fn, currentUrl, size); Sync.flushAsync(getApplicationContext()); } catch (Throwable t) { }
        ui.post(() -> { bar.setProgress(1000); status.setTextColor(TEAL);
          status.setText("اتحمّل ✓  " + fn + " (" + mb(size) + ")\nفي: Download/DownPlus"); openBtn.setVisibility(View.VISIBLE); });
      }
      public void fail() { if (out != null) cr.delete(out, null, null); }
    };
  }

  String mb(long b) { return String.format(Locale.US, "%.1f MB", b / 1048576.0); }

  void openFile() {
    if (savedUri == null) return;
    Intent i = new Intent(Intent.ACTION_VIEW).setDataAndType(savedUri, savedMime).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
    try { startActivity(i); } catch (Exception e) { msg("مفيش تطبيق يفتح الملف ده", true); }
  }

  static final String SOURCE_URL = "https://github.com/ruwasi/downplus";
  static final String UPSTREAM_YTDLA = "https://github.com/yausername/youtubedl-android";

  String readAsset(String n) {
    try (InputStream in = getAssets().open(n); ByteArrayOutputStream bo = new ByteArrayOutputStream()) {
      byte[] b = new byte[8192]; int r; while ((r = in.read(b)) > 0) bo.write(b, 0, r); return bo.toString("UTF-8");
    } catch (IOException e) { return ""; }
  }

  void showAbout() {
    String t = "DownPlus 2.0\n\nDownPlus is free software under the GNU General Public License v3 (or later). You may copy, change and share it under the same terms. It comes with NO WARRANTY.\n\n"
      + "Source code: " + SOURCE_URL + "\n\nThe complete source is also inside the app: tap \"Save source code\" to export source.zip to Download/DownPlus.\n\n"
      + "Edition: " + Edition.NAME + "\n" + Edition.NOTICE + "\nBundled components:\n- youtubedl-android (GPLv3): " + UPSTREAM_YTDLA + "\n- yt-dlp (Unlicense, public domain): https://github.com/yt-dlp/yt-dlp\n- Python (PSF licence)\n- Cairo font (SIL OFL 1.1)\n\n"
      + "Use only for content you are allowed to download. No DRM circumvention.\n\n----- GPLv3 -----\n" + readAsset("LICENSE.txt");
    TextView v = new TextView(this); v.setText(t); v.setTextSize(11); v.setTextColor(Color.WHITE); v.setPadding(dp(18), dp(12), dp(18), dp(12)); v.setTextIsSelectable(true);
    ScrollView sv = new ScrollView(this); sv.addView(v); sv.setBackgroundColor(NAVY);
    new android.app.AlertDialog.Builder(this).setView(sv).setPositiveButton("Close", null)
      .setNeutralButton("Save source code", (d, w) -> saveSource()).show();
  }

  void saveSource() {
    new Thread(() -> {
      try {
        ContentValues cv = new ContentValues();
        cv.put(MediaStore.MediaColumns.DISPLAY_NAME, "DownPlus-source.zip"); cv.put(MediaStore.MediaColumns.MIME_TYPE, "application/zip");
        cv.put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/DownPlus");
        Uri u = getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, cv);
        try (InputStream in = getAssets().open("source.zip"); OutputStream os = getContentResolver().openOutputStream(u)) {
          byte[] b = new byte[8192]; int r; while ((r = in.read(b)) > 0) os.write(b, 0, r);
        }
        msg("اتحفظ الكود المصدري: Download/DownPlus/DownPlus-source.zip", false);
      } catch (Exception e) { msg("فشل حفظ الكود: " + e.getMessage(), true); }
    }).start();
  }
}
