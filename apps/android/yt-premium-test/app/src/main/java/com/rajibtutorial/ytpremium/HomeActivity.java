package com.rajibtutorial.ytpremium;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** Gateway home page: one tile per section. Shown over MainActivity when the app is opened from its icon. */
public class HomeActivity extends Activity {
    private LinearLayout list, row;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().setStatusBarColor(Ui.BG);
        getWindow().setNavigationBarColor(Ui.BG);
        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        int p = Ui.dp(this, 14);
        list.setPadding(p, p * 2, p, p);

        TextView head = new TextView(this);
        head.setText("কোথায় যাবেন?");
        head.setTextSize(24);
        head.setTextColor(0xFFFFFFFF);
        head.setPadding(Ui.dp(this, 6), 0, 0, p);
        list.addView(head);

        tile("▶", "YouTube", 0xFFC62828, v -> finish());   // MainActivity is right underneath
        tile("📘", "Facebook", 0xFF1877F2, v -> startActivity(new Intent(this, FacebookActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)));
        tile("💬", "WhatsApp", 0xFF128C4A, v -> web("WhatsApp", "https://web.whatsapp.com/", true, "whatsapp.com,whatsapp.net"));
        tile("✈", "Telegram", 0xFF1E7FB0, v -> web("Telegram", "https://web.telegram.org/k/", false, "telegram.org,t.me"));
        tile("🤖", "AI Chat", 0xFF6A4BC4, v -> open(AiChatActivity.class));
        tile("📞", "Alap", 0xFF00796B, v -> open(AlapActivity.class));
        tile("📁", "Saved videos", 0xFF8D5A18, v -> open(SavedActivity.class));
        tile("🔍", "Search", 0xFF455A64, v -> open(SearchActivity.class));
        tile("🕘", "Watch history", 0xFF5D4037, v -> open(HistoryActivity.class));
        tile("🖥", "Server", 0xFF37474F, v -> open(com.rajibtutorial.ytpremium.chat.ServerActivity.class));
        tile("⚙", "Settings", 0xFF333333, v -> open(SettingsActivity.class));

        ScrollView s = new ScrollView(this);
        s.setBackgroundColor(Ui.BG);
        s.addView(list);
        setContentView(s);
    }

    private void open(Class<?> c) { startActivity(new Intent(this, c)); }

    private void web(String title, String url, boolean desktop, String hosts) {
        startActivity(new Intent(this, WebAppActivity.class).putExtra("title", title)
                .putExtra("url", url).putExtra("desktop", desktop).putExtra("hosts", hosts));
    }

    private void tile(String icon, String label, int color, View.OnClickListener l) {
        if (row == null || row.getChildCount() == 2) {
            row = new LinearLayout(this);
            list.addView(row, new LinearLayout.LayoutParams(-1, -2));
        }
        TextView t = new TextView(this);
        t.setText(icon + "\n" + label);
        t.setTextSize(17);
        t.setTextColor(0xFFFFFFFF);
        t.setGravity(Gravity.CENTER);
        t.setBackground(Ui.round(this, color, 18));
        t.setOnClickListener(l);
        Ui.press(t);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, Ui.dp(this, 104), 1);
        int m = Ui.dp(this, 6);
        lp.setMargins(m, m, m, m);
        row.addView(t, lp);
        row.setWeightSum(2);
    }

    @Override public void onBackPressed() { moveTaskToBack(true); }
}
