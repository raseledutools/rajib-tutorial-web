package com.rajibtutorial.ytpremium;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Adult block page: master switch, layers (each with its own switch and keywords) and the user's own keywords. */
public class AdultBlockActivity extends Activity {

    private LinearLayout col;
    private final Set<String> open = new HashSet<>();

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        try { getWindow().setStatusBarColor(Ui.BG); getWindow().setNavigationBarColor(Ui.BG); } catch (Exception ignored) { }
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Ui.BG);
        setContentView(root);
        root.addView(Ui.topBar(this, "Adult block"), new LinearLayout.LayoutParams(-1, -2));
        ScrollView sv = new ScrollView(this);
        sv.setFillViewport(true);
        col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(4), 0, dp(4), dp(40));
        sv.addView(col, new ScrollView.LayoutParams(-1, -2));
        root.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1f));
        render();
        PinLock.guard(this, () -> { }, true);
    }

    @Override protected void onStop() {
        super.onStop();
        if (Kids.on(this) && !isChangingConfigurations()) finish();
    }

    private int dp(int v) { return Ui.dp(this, v); }

    private static String hh(int h) { return String.format(java.util.Locale.US, "%02d:00", h); }

    private void render() {
        col.removeAllViews();

        // master switch
        LinearLayout m = row();
        LinearLayout tx = new LinearLayout(this);
        tx.setOrientation(LinearLayout.VERTICAL);
        tx.addView(text("Adult block", 18, Color.WHITE, true), new LinearLayout.LayoutParams(-1, -2));
        tx.addView(text("চালু থাকলে নিচের স্তরের শব্দ সার্চ করলে ব্লক হবে, আর বাংলায় কুরআনের আয়াত, হাদীস ও মনীষীদের উক্তি আসবে।", 13, 0xFFAAAAAA, false), new LinearLayout.LayoutParams(-1, -2));
        m.addView(tx, new LinearLayout.LayoutParams(0, -2, 1f));
        Switch ms = new Switch(this);
        ms.setChecked(AdultGuard.masterOn(this));
        ms.setOnCheckedChangeListener((v, on) -> { AdultGuard.setMaster(this, on); Toast.makeText(this, on ? "Adult block ON" : "Adult block OFF", Toast.LENGTH_SHORT).show(); });
        m.addView(ms);

        LinearLayout sk = new LinearLayout(this);
        sk.setOrientation(LinearLayout.VERTICAL);
        sk.setPadding(dp(18), dp(16), dp(18), dp(16));
        sk.setBackground(Ui.round(this, Ui.CARD, 16));
        col.addView(sk, Ui.cardLp(this));
        if (!AdultGuard.masterOn(this)) {
            sk.addView(text("🔥 Streak", 18, Color.WHITE, true), new LinearLayout.LayoutParams(-1, -2));
            TextView off = text("Adult block চালু করলে ব্লক পেজ ছাড়া কত দিন চলছে তার হিসাব শুরু হবে।", 13, 0xFFAAAAAA, false);
            off.setPadding(0, dp(4), 0, 0);
            sk.addView(off, new LinearLayout.LayoutParams(-1, -2));
        } else {
            int sNow = AdultGuard.streak(this), sBest = AdultGuard.best(this), sNext = AdultGuard.nextMile(sNow), sPrev = AdultGuard.prevMile(sNow);
            sk.addView(text("🔥 " + sNow + " দিন", 30, Color.WHITE, true), new LinearLayout.LayoutParams(-1, -2));
            sk.addView(text("ব্লক পেজ ছাড়া টানা দিন  ·  সর্বোচ্চ " + sBest + " দিন", 13, 0xFFAAAAAA, false), new LinearLayout.LayoutParams(-1, -2));
            float frac = Math.max(0.03f, Math.min(1f, (sNow - sPrev) / (float) Math.max(1, sNext - sPrev)));
            LinearLayout track = new LinearLayout(this);
            track.setOrientation(LinearLayout.HORIZONTAL);
            track.setBackground(Ui.round(this, Ui.CARD2, 6));
            View fill = new View(this);
            fill.setBackground(Ui.round(this, 0xFF4CD964, 6));
            track.addView(fill, new LinearLayout.LayoutParams(0, -1, frac * 100f));
            track.addView(new View(this), new LinearLayout.LayoutParams(0, -1, (1f - frac) * 100f + 0.01f));
            LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(-1, dp(10));
            tl.topMargin = dp(12);
            sk.addView(track, tl);
            TextView nx = text("পরের লক্ষ্য: " + sNext + " দিন (আর " + (sNext - sNow) + " দিন)", 12, 0xFF4CD964, true);
            nx.setPadding(0, dp(8), 0, 0);
            sk.addView(nx, new LinearLayout.LayoutParams(-1, -2));
            TextView mv = text(sNow == 0 ? "আজ থেকেই শুরু। আপনি পারবেন, ইনশাআল্লাহ।" : "মাশাআল্লাহ! এভাবেই আল্লাহর ভয়ে চালিয়ে যান।", 12, 0xFF8A8A8A, false);
            mv.setPadding(0, dp(4), 0, 0);
            sk.addView(mv, new LinearLayout.LayoutParams(-1, -2));
        }

        TextView st = text("এই সপ্তাহে " + AdultGuard.blocks(this, 7) + " বার ব্লক হয়েছে  ·  আজ " + AdultGuard.blocks(this, 1) + " বার", 12, 0xFF4CD964, false);
        st.setPadding(dp(18), dp(10), dp(18), 0);
        col.addView(st, new LinearLayout.LayoutParams(-1, -2));

        section("স্তর (Layers)");
        for (final AdultGuard.Layer l : AdultGuard.LAYERS) layer(l);

        section("রাতের সময়");
        LinearLayout nt = row();
        LinearLayout ntx = new LinearLayout(this);
        ntx.setOrientation(LinearLayout.VERTICAL);
        ntx.addView(text("রাতে সব স্তর চালু", 16, Color.WHITE, true), new LinearLayout.LayoutParams(-1, -2));
        TextView hrs = text(hh(AdultGuard.nightFrom(this)) + " থেকে " + hh(AdultGuard.nightTo(this)) + "  ·  সময় বদলাতে ট্যাপ করুন", 12, 0xFFFF5252, true);
        hrs.setPadding(0, dp(4), 0, 0);
        ntx.addView(hrs, new LinearLayout.LayoutParams(-1, -2));
        ntx.setOnClickListener(v -> new android.app.TimePickerDialog(this, (tv, h1, m1) ->
            new android.app.TimePickerDialog(this, (tv2, h2, m2) -> { AdultGuard.setNightHours(this, h1, h2); render(); },
                AdultGuard.nightTo(this), 0, true).show(), AdultGuard.nightFrom(this), 0, true).show());
        nt.addView(ntx, new LinearLayout.LayoutParams(0, -2, 1f));
        Switch ns = new Switch(this);
        ns.setChecked(AdultGuard.nightOn(this));
        ns.setOnCheckedChangeListener((v, on) -> AdultGuard.setNight(this, on));
        nt.addView(ns);
        TextView nn = text("প্রথমে শুরুর ঘণ্টা, তারপর শেষের ঘণ্টা বেছে নিন। ঐ সময়ে বন্ধ করা স্তরগুলোও চালু থাকবে।", 12, 0xFF777777, false);
        nn.setPadding(dp(18), dp(6), dp(18), 0);
        col.addView(nn, new LinearLayout.LayoutParams(-1, -2));

        section("ব্লক করা চ্যানেল");
        LinearLayout chCard = new LinearLayout(this);
        chCard.setOrientation(LinearLayout.VERTICAL);
        chCard.setPadding(dp(16), dp(14), dp(16), dp(14));
        chCard.setBackground(Ui.round(this, Ui.CARD, 16));
        col.addView(chCard, Ui.cardLp(this));
        for (final String ch : AdultGuard.channels(this)) {
            LinearLayout r = new LinearLayout(this);
            r.setOrientation(LinearLayout.HORIZONTAL);
            r.setGravity(Gravity.CENTER_VERTICAL);
            r.addView(text("@" + ch, 14, Color.WHITE, false), new LinearLayout.LayoutParams(0, -2, 1f));
            TextView x = text("✕", 16, 0xFFFF5252, true);
            x.setPadding(dp(14), dp(8), dp(4), dp(8));
            x.setOnClickListener(v -> { AdultGuard.removeChannel(this, ch); render(); });
            r.addView(x);
            chCard.addView(r, new LinearLayout.LayoutParams(-1, -2));
        }
        LinearLayout chAdd = new LinearLayout(this);
        chAdd.setOrientation(LinearLayout.HORIZONTAL);
        chAdd.setGravity(Gravity.CENTER_VERTICAL);
        final EditText chEt = new EditText(this);
        chEt.setHint("@handle বা চ্যানেল লিংক");
        chEt.setHintTextColor(0xFF777777);
        chEt.setTextColor(Color.WHITE);
        chEt.setTextSize(14);
        chEt.setSingleLine(true);
        chEt.setBackground(Ui.round(this, Ui.CARD2, 12));
        chEt.setPadding(dp(14), 0, dp(14), 0);
        chAdd.addView(chEt, new LinearLayout.LayoutParams(0, dp(44), 1f));
        TextView chBtn = pill("যোগ");
        chBtn.setOnClickListener(v -> {
            if (AdultGuard.addChannel(this, chEt.getText().toString())) render();
            else Toast.makeText(this, "খালি, আগে থেকেই আছে বা বেশি বড়", Toast.LENGTH_SHORT).show();
        });
        LinearLayout.LayoutParams cbl = new LinearLayout.LayoutParams(dp(76), dp(44));
        cbl.leftMargin = dp(8);
        chAdd.addView(chBtn, cbl);
        LinearLayout.LayoutParams cal = new LinearLayout.LayoutParams(-1, -2);
        cal.topMargin = dp(10);
        chCard.addView(chAdd, cal);
        TextView cn = text("চ্যানেলের পেজ খুললে বা তার নাম সার্চ করলে ব্লক পেজ আসবে। (চ্যানেলের ভিডিও অন্য জায়গায় এলে সেটা আটকানো যায় না।)", 12, 0xFF777777, false);
        cn.setPadding(dp(18), dp(6), dp(18), 0);
        col.addView(cn, new LinearLayout.LayoutParams(-1, -2));

        TextView prev = pill("ব্লক পেজ দেখুন (preview)");
        prev.setOnClickListener(v -> startActivity(new Intent(this, BlockedActivity.class).putExtra("layer", "hard")));
        LinearLayout.LayoutParams pl = Ui.cardLp(this);
        pl.height = dp(46);
        pl.topMargin = dp(18);
        col.addView(prev, pl);

        TextView note = text("আয়াত ও হাদীসের অনুবাদ ও সূত্র নির্ভরযোগ্য আলেমকে দিয়ে একবার যাচাই করে নেওয়ার অনুরোধ রইল।", 12, 0xFF777777, false);
        note.setPadding(dp(18), dp(14), dp(18), 0);
        col.addView(note, new LinearLayout.LayoutParams(-1, -2));
    }

    private void layer(final AdultGuard.Layer l) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(16), dp(14), dp(16), dp(14));
        card.setBackground(Ui.round(this, Ui.CARD, 16));
        col.addView(card, Ui.cardLp(this));

        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout tx = new LinearLayout(this);
        tx.setOrientation(LinearLayout.VERTICAL);
        tx.addView(text(l.emoji + "  " + l.name, 16, Color.WHITE, true), new LinearLayout.LayoutParams(-1, -2));
        tx.addView(text(l.desc, 12, 0xFFAAAAAA, false), new LinearLayout.LayoutParams(-1, -2));
        int n = l.words.length + AdultGuard.custom(this, l).size();
        boolean isOpen = open.contains(l.id);
        TextView cnt = text(n + " টি শব্দ  ·  " + (isOpen ? "লুকান ▲" : "শব্দ দেখুন / যোগ করুন ▼"), 12, 0xFFFF5252, true);
        cnt.setPadding(0, dp(6), 0, 0);
        tx.addView(cnt, new LinearLayout.LayoutParams(-1, -2));
        tx.setOnClickListener(v -> { if (open.contains(l.id)) open.remove(l.id); else open.add(l.id); render(); });
        head.addView(tx, new LinearLayout.LayoutParams(0, -2, 1f));
        Switch sw = new Switch(this);
        sw.setChecked(AdultGuard.layerOn(this, l));
        sw.setOnCheckedChangeListener((v, on) -> AdultGuard.setLayer(this, l, on));
        head.addView(sw);
        card.addView(head, new LinearLayout.LayoutParams(-1, -2));

        if (!isOpen) return;

        if (l.words.length > 0) {
            TextView w = text(android.text.TextUtils.join("  ·  ", l.words), 13, 0xFF8A8A8A, false);
            w.setPadding(0, dp(10), 0, 0);
            card.addView(w, new LinearLayout.LayoutParams(-1, -2));
        }
        List<String> mine = AdultGuard.custom(this, l);
        if (!mine.isEmpty()) {
            TextView h = text("আপনার যোগ করা শব্দ", 12, 0xFF4CD964, true);
            h.setPadding(0, dp(12), 0, dp(2));
            card.addView(h, new LinearLayout.LayoutParams(-1, -2));
            for (final String k : mine) {
                LinearLayout r = new LinearLayout(this);
                r.setOrientation(LinearLayout.HORIZONTAL);
                r.setGravity(Gravity.CENTER_VERTICAL);
                r.addView(text(k, 14, Color.WHITE, false), new LinearLayout.LayoutParams(0, -2, 1f));
                TextView x = text("✕", 16, 0xFFFF5252, true);
                x.setPadding(dp(14), dp(8), dp(4), dp(8));
                x.setOnClickListener(v -> { AdultGuard.removeWord(this, l, k); render(); });
                r.addView(x);
                card.addView(r, new LinearLayout.LayoutParams(-1, -2));
            }
        }

        LinearLayout add = new LinearLayout(this);
        add.setOrientation(LinearLayout.HORIZONTAL);
        add.setGravity(Gravity.CENTER_VERTICAL);
        final EditText et = new EditText(this);
        et.setHint("নতুন শব্দ লিখুন");
        et.setHintTextColor(0xFF777777);
        et.setTextColor(Color.WHITE);
        et.setTextSize(14);
        et.setSingleLine(true);
        et.setInputType(InputType.TYPE_CLASS_TEXT);
        et.setBackground(Ui.round(this, Ui.CARD2, 12));
        et.setPadding(dp(14), 0, dp(14), 0);
        add.addView(et, new LinearLayout.LayoutParams(0, dp(44), 1f));
        TextView btn = pill("যোগ");
        btn.setOnClickListener(v -> {
            if (AdultGuard.addWord(this, l, et.getText().toString())) render();
            else Toast.makeText(this, "শব্দ খালি, আগে থেকেই আছে বা বেশি বড়", Toast.LENGTH_SHORT).show();
        });
        LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(dp(76), dp(44));
        bl.leftMargin = dp(8);
        add.addView(btn, bl);
        LinearLayout.LayoutParams al = new LinearLayout.LayoutParams(-1, -2);
        al.topMargin = dp(12);
        card.addView(add, al);
    }

    // ── small helpers ────────────────────────────────────────────────────────
    private LinearLayout row() {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(dp(16), dp(16), dp(16), dp(16));
        r.setBackground(Ui.round(this, Ui.CARD, 16));
        col.addView(r, Ui.cardLp(this));
        return r;
    }

    private TextView text(String s, int sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextColor(color);
        t.setTextSize(sp);
        if (bold) t.setTypeface(null, Typeface.BOLD);
        return t;
    }

    private TextView pill(String s) {
        TextView t = text(s, 14, Color.WHITE, true);
        t.setGravity(Gravity.CENTER);
        t.setBackground(Ui.round(this, Ui.ACCENT, 22));
        Ui.press(t);
        return t;
    }

    private void section(String s) {
        TextView h = text(s.toUpperCase(java.util.Locale.ROOT), 12, 0xFFFF5252, true);
        h.setPadding(dp(18), dp(20), dp(18), dp(6));
        col.addView(h, new LinearLayout.LayoutParams(-1, -2));
    }
}
