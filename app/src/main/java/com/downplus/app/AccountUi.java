package com.downplus.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.Color;
import android.graphics.Typeface;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.*;
import java.util.List;
import java.util.Locale;

/** Account, history and favourites screens. All optional: none of this is needed to download. */
class AccountUi {
  static final int NAVY = 0xFF0F172A, TEAL = 0xFF14B8A6, CARD = 0xFF1E293B, MUTED = 0xFF94A3B8;

  static int dp(Activity a, int v) { return (int) (v * a.getResources().getDisplayMetrics().density); }

  static TextView tv(Activity a, Typeface f, String s, int sp, int color, boolean bold) {
    TextView t = new TextView(a); t.setText(s); t.setTextSize(sp); t.setTextColor(color); t.setTypeface(f, bold ? Typeface.BOLD : Typeface.NORMAL); return t;
  }

  static EditText field(Activity a, Typeface f, String hint, boolean pw) {
    EditText e = new EditText(a); e.setTypeface(f); e.setHint(hint); e.setHintTextColor(MUTED); e.setTextColor(Color.WHITE); e.setSingleLine(true);
    e.setInputType(pw ? (InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD) : (InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS));
    return e;
  }

  static LinearLayout panel(Activity a) {
    LinearLayout l = new LinearLayout(a); l.setOrientation(LinearLayout.VERTICAL); l.setBackgroundColor(NAVY);
    l.setPadding(dp(a, 20), dp(a, 16), dp(a, 20), dp(a, 12)); return l;
  }

  static void account(final Activity a, final Typeface f, final Runnable onChange) {
    final LinearLayout p = panel(a);
    final AlertDialog[] dlg = new AlertDialog[1];
    p.addView(tv(a, f, "الحساب (اختياري)", 18, Color.WHITE, true));
    p.addView(tv(a, f, "التحميل شغال من غير حساب. الحساب بس لمزامنة السجل والمفضلة.", 12, MUTED, false));
    if (!Backend.enabled()) {
      p.addView(tv(a, f, "\nالمزامنة مش متفعلة في النسخة دي.", 14, Color.WHITE, false));
    } else if (Session.signedIn()) {
      p.addView(tv(a, f, "\nداخل بـ: " + Session.email(), 14, Color.WHITE, false));
      int n = LocalDb.get(a).pending();
      p.addView(tv(a, f, n > 0 ? "في " + n + " تغييرات مستنية المزامنة" : "كل حاجة متزامنة", 12, MUTED, false));
      Button out = new Button(a); out.setText("تسجيل خروج"); out.setTypeface(f);
      out.setOnClickListener(v -> { Sync.signOut(a); dlg[0].dismiss(); onChange.run(); });
      p.addView(out);
    } else {
      final EditText em = field(a, f, "الإيميل", false), pw = field(a, f, "كلمة السر (٦ حروف على الأقل)", true);
      final TextView msg = tv(a, f, "", 12, 0xFFF87171, false);
      p.addView(em); p.addView(pw); p.addView(msg);
      LinearLayout row = new LinearLayout(a);
      final Button in = new Button(a), up = new Button(a);
      in.setText("دخول"); up.setText("حساب جديد"); in.setTypeface(f); up.setTypeface(f);
      row.addView(in, new LinearLayout.LayoutParams(0, -2, 1)); row.addView(up, new LinearLayout.LayoutParams(0, -2, 1));
      p.addView(row);
      View.OnClickListener go = v -> {
        final boolean signup = v == up;
        final String e = em.getText().toString().trim(), w = pw.getText().toString();
        if (!e.contains("@") || w.length() < 6) { msg.setText("اكتب إيميل صحيح وكلمة سر ٦ حروف على الأقل"); return; }
        in.setEnabled(false); up.setEnabled(false); msg.setTextColor(MUTED); msg.setText("جاري…");
        new Thread(() -> {
          Backend.Auth r;
          try { r = signup ? Backend.signUp(e, w) : Backend.signIn(e, w); } catch (Exception ex) { r = new Backend.Auth(); r.error = "network"; }
          final Backend.Auth res = r;
          a.runOnUiThread(() -> {
            if (res.ok() && Session.save(res)) { Sync.afterSignIn(a); dlg[0].dismiss(); onChange.run(); return; }
            in.setEnabled(true); up.setEnabled(true); msg.setTextColor(0xFFF87171);
            String er = res.error == null ? "تعذر حفظ الجلسة على الجهاز" : res.error;
            msg.setText(er.equals("network") ? "مفيش إنترنت أو السيرفر مش بيرد. حاول بعدين."
              : er.equals("rate_limited") ? "محاولات كتير. استنى شوية وحاول تاني."
              : er.equals("server") ? "السيرفر مش متاح دلوقتي. التحميل لسه شغال عادي."
              : er.equals("confirm_email") ? "اتعمل الحساب. أكّد الإيميل وبعدين ادخل."
              : er.startsWith("rejected") ? (er.length() > 9 ? er.substring(9) : "البيانات غلط") : er);
          });
        }).start();
      };
      in.setOnClickListener(go); up.setOnClickListener(go);
    }
    dlg[0] = new AlertDialog.Builder(a).setView(p).setNegativeButton("إغلاق", null).create(); dlg[0].show();
  }

  /** mode: history or favourites. Tapping a row puts its link into the input. */
  static void list(final Activity a, final Typeface f, final boolean history, final EditText input, final Runnable onChange) {
    final LocalDb db = LocalDb.get(a);
    List<LocalDb.Item> items = history ? db.history() : db.favs();
    final LinearLayout p = panel(a);
    p.addView(tv(a, f, history ? "السجل" : "المفضلة", 18, Color.WHITE, true));
    final AlertDialog dlg = new AlertDialog.Builder(a).setView(wrap(a, p)).setNegativeButton("إغلاق", null).create();
    if (items.isEmpty()) p.addView(tv(a, f, "\nمفيش حاجة هنا لسه.", 14, MUTED, false));
    for (final LocalDb.Item it : items) {
      LinearLayout row = new LinearLayout(a); row.setOrientation(LinearLayout.HORIZONTAL); row.setGravity(Gravity.CENTER_VERTICAL);
      row.setPadding(0, dp(a, 10), 0, dp(a, 10));
      LinearLayout txt = new LinearLayout(a); txt.setOrientation(LinearLayout.VERTICAL);
      TextView t = tv(a, f, it.title == null || it.title.isEmpty() ? it.url : it.title, 14, Color.WHITE, true); t.setMaxLines(2);
      String sub = (history && it.size > 0 ? String.format(Locale.US, "%.1f MB  ", it.size / 1048576.0) : "") + (it.at == null ? "" : it.at.replace('T', ' ').replace("Z", ""));
      txt.addView(t); txt.addView(tv(a, f, sub, 11, MUTED, false));
      txt.setOnClickListener(v -> { input.setText(it.url); dlg.dismiss(); });
      row.addView(txt, new LinearLayout.LayoutParams(0, -2, 1));
      if (history) {
        final TextView star = tv(a, f, db.isFav(it.url) ? "★" : "☆", 22, TEAL, false); star.setPadding(dp(a, 10), 0, dp(a, 10), 0);
        star.setOnClickListener(v -> { if (db.isFav(it.url)) db.removeFav(it.url); else db.addFav(it.title, it.url); star.setText(db.isFav(it.url) ? "★" : "☆"); Sync.flushAsync(a); });
        row.addView(star);
      }
      final TextView del = tv(a, f, "✕", 18, MUTED, false); del.setPadding(dp(a, 10), 0, 0, 0);
      del.setOnClickListener(v -> { if (history) db.deleteDownload(it.id); else db.removeFav(it.url); Sync.flushAsync(a); dlg.dismiss(); list(a, f, history, input, onChange); });
      row.addView(del);
      p.addView(row);
    }
    dlg.show();
  }

  static ScrollView wrap(Activity a, View v) { ScrollView s = new ScrollView(a); s.setBackgroundColor(NAVY); s.addView(v); return s; }
}
