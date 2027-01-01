package com.rajibtutorial.ytpremium;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import androidx.drawerlayout.widget.DrawerLayout;
import com.rajibtutorial.ytpremium.rt.*;

/** Gateway home page with a sidebar. Shown over MainActivity when the app is opened from its icon. */
public class HomeActivity extends Activity {
    private static final int INK = 0xFFF2F2F2, DIM = 0xFF9A9A9A;
    private DrawerLayout drawer;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().setStatusBarColor(Ui.BG);
        getWindow().setNavigationBarColor(Ui.BG);

        LinearLayout page = column();
        LinearLayout bar = new LinearLayout(this);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        TextView menu = text("☰", 24, INK);
        menu.setPadding(dp(6), dp(6), dp(16), dp(6));
        menu.setContentDescription("Menu");
        menu.setOnClickListener(v -> drawer.openDrawer(Gravity.START));
        bar.addView(menu);
        bar.addView(text("YT Premium", 21, INK));
        page.addView(bar);

        section(page, "Media & social");
        card(page, "▶", "YouTube", "Videos without interruption", 0xFFC62828, this::finish);   // MainActivity is underneath
        card(page, "f", "Facebook", "Feed, videos and reels", 0xFF1877F2, this::facebook);
        card(page, "W", "WhatsApp", "WhatsApp Web", 0xFF128C4A, () -> web("WhatsApp", "https://web.whatsapp.com/", true, "whatsapp.com,whatsapp.net"));
        card(page, "✈", "Telegram", "Telegram Web", 0xFF1E7FB0, () -> web("Telegram", "https://web.telegram.org/k/", false, "telegram.org,t.me"));
        section(page, "My life");
        card(page, "📒", "হালখাতা", "হিসাব, রুটিন, খাবার ও ডায়েরি", 0xFFA3182F, () -> open(HalkhataActivity.class));
        section(page, "Study & focus");
        card(page, "🧰", "Study Tools", "PDF, photo and QR tools, offline", 0xFF6A4BC4, () -> open(StudyToolsActivity.class));
        card(page, "🎯", "Focus Mode", "App limits and study sessions", 0xFF00796B, () -> open(FocusActivity.class));
        card(page, "📞", "Phone Mode", "Only phone and messages", 0xFF8D5A18, () -> PhoneMode.showSetup(this));

        LinearLayout side = column();
        side.addView(text("YT Premium", 20, INK));
        row(side, "🏠   Home", () -> { });
        row(side, "🧰   Study Tools", () -> open(StudyToolsActivity.class));
        row(side, "🐙   GitHub", () -> open(GitHubActivity.class));
        row(side, "🎯   Focus Mode", () -> open(FocusActivity.class));
        row(side, "📞   Phone Mode", () -> PhoneMode.showSetup(this));
        section(side, "App");
        row(side, "🤖   AI Chat", () -> open(AiChatActivity.class));
        row(side, "☎   Alap", () -> open(AlapActivity.class));
        row(side, "📁   Saved videos", () -> open(SavedActivity.class));
        row(side, "🔍   Search", () -> open(SearchActivity.class));
        row(side, "🕘   Watch history", () -> open(HistoryActivity.class));
        row(side, "🖥   Server", () -> open(com.rajibtutorial.ytpremium.chat.ServerActivity.class));
        row(side, "⚙   Settings", () -> open(SettingsActivity.class));
        row(side, "🔄   Check for update", () -> startActivity(new Intent(this, MainActivity.class)
                .putExtra("checkUpdate", true).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)));

        drawer = new DrawerLayout(this);
        drawer.addView(scroll(page, Ui.BG), new DrawerLayout.LayoutParams(-1, -1));
        drawer.addView(scroll(side, Ui.CARD), new DrawerLayout.LayoutParams(dp(280), -1, Gravity.START));
        setContentView(drawer);
    }

    private void facebook() {
        startActivity(new Intent(this, FacebookActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT));
    }

    private void open(Class<?> c) { startActivity(new Intent(this, c)); }

    private void web(String title, String url, boolean desktop, String hosts) {
        startActivity(new Intent(this, WebAppActivity.class).putExtra("title", title)
                .putExtra("url", url).putExtra("desktop", desktop).putExtra("hosts", hosts));
    }

    private int dp(int v) { return Ui.dp(this, v); }

    private TextView text(String s, int size, int color) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(size);
        t.setTextColor(color);
        return t;
    }

    private LinearLayout column() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setPadding(dp(16), dp(16), dp(16), dp(24));
        return l;
    }

    private ScrollView scroll(View child, int color) {
        ScrollView s = new ScrollView(this);
        s.setBackgroundColor(color);
        s.addView(child);
        return s;
    }

    private void section(LinearLayout to, String title) {
        TextView t = text(title, 13, DIM);
        t.setPadding(dp(4), dp(18), 0, dp(8));
        to.addView(t);
    }

    private void card(LinearLayout to, String icon, String title, String sub, int color, Runnable go) {
        LinearLayout c = new LinearLayout(this);
        c.setGravity(Gravity.CENTER_VERTICAL);
        c.setPadding(dp(14), dp(14), dp(14), dp(14));
        c.setBackground(Ui.round(this, Ui.CARD, 16));
        TextView i = text(icon, 20, 0xFFFFFFFF);
        i.setGravity(Gravity.CENTER);
        i.setBackground(Ui.round(this, color, 12));
        c.addView(i, new LinearLayout.LayoutParams(dp(44), dp(44)));
        LinearLayout words = new LinearLayout(this);
        words.setOrientation(LinearLayout.VERTICAL);
        words.setPadding(dp(14), 0, 0, 0);
        words.addView(text(title, 16, INK));
        words.addView(text(sub, 13, DIM));
        c.addView(words, new LinearLayout.LayoutParams(0, -2, 1));
        c.addView(text("›", 22, DIM));
        c.setOnClickListener(v -> go.run());
        Ui.press(c);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.setMargins(0, 0, 0, dp(10));
        to.addView(c, lp);
    }

    private void row(LinearLayout to, String label, Runnable go) {
        TextView t = text(label, 15, INK);
        t.setPadding(dp(4), dp(13), dp(4), dp(13));
        t.setOnClickListener(v -> { drawer.closeDrawers(); go.run(); });
        to.addView(t);
    }

    @Override public void onBackPressed() {
        if (drawer.isDrawerOpen(Gravity.START)) drawer.closeDrawers(); else moveTaskToBack(true);
    }
}
