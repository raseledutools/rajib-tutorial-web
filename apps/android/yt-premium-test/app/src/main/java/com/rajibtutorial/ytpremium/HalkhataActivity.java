package com.rajibtutorial.ytpremium;

import android.app.*;
import android.content.*;
import android.os.Bundle;
import android.text.*;
import android.view.*;
import android.widget.*;
import org.json.*;
import java.io.*;
import java.text.SimpleDateFormat;
import java.util.*;

/** হালখাতা: money, daily checklists and diary. Everything is stored on the phone. */
public class HalkhataActivity extends Activity {
    private static final String[] TABS = {"হিসাব", "অ্যাকাউন্ট", "ইসলামিক", "খাবার", "রুটিন", "ডায়েরি", "ব্যাকআপ"};
    private static final int INK = 0xFFF2F2F2;
    private static final int DIM = 0xFF9A9A9A;
    private Runnable changed = () -> { };
    private boolean oldDiary;
    private JSONObject db;
    private LinearLayout body;
    private String tab = TABS[0], day;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        day = new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date());
        try { db = new JSONObject(getSharedPreferences("halkhata", 0).getString("db", "{}")); }
        catch (JSONException e) { db = new JSONObject(); }
        if (!db.has("acc")) put(db, "acc", put(put(put(put(new JSONObject(), "ক্যাশ", 0), "বিকাশ", 0), "Nagad", 0), "ব্যাংক", 0));
        draw();
    }

    private static JSONObject put(JSONObject o, String k, Object v) {
        try { o.put(k, v); } catch (JSONException e) { throw new RuntimeException(e); }
        return o;
    }
    private JSONObject obj(String k) { if (db.optJSONObject(k) == null) put(db, k, new JSONObject()); return db.optJSONObject(k); }
    private JSONArray tx() { if (db.optJSONArray("tx") == null) put(db, "tx", new JSONArray()); return db.optJSONArray("tx"); }
    private void save() { getSharedPreferences("halkhata", 0).edit().putString("db", db.toString()).apply(); }
    private double balance(String a) {
        double s = obj("acc").optDouble(a, 0);
        for (int i = 0; i < tx().length(); i++) {
            JSONObject t = tx().optJSONObject(i);
            if (a.equals(t.optString("via"))) s += t.optBoolean("in") ? t.optDouble("amt") : -t.optDouble("amt");
        }
        return s;
    }

    private TextView text(String s, int size) {
        TextView t = new TextView(this);
        t.setText(s); t.setTextSize(size); t.setTextColor(INK);
        t.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 8));
        body.addView(t);
        return t;
    }
    private Button button(String s, Runnable go) {
        Button x = new Button(this);
        x.setText(s); x.setOnClickListener(v -> go.run()); body.addView(x);
        return x;
    }
    private EditText field(String hint, String value, int type) {
        EditText e = new EditText(this);
        e.setHint(hint); e.setInputType(type); e.setText(value);
        e.setTextColor(INK); e.setHintTextColor(DIM); body.addView(e);
        return e;
    }
    private void watch(EditText e, JSONObject into, String key) {
        e.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            public void onTextChanged(CharSequence s, int a, int b, int c) { }
            public void afterTextChanged(Editable s) { put(into, key, s.toString()); save(); }
        });
    }
    private Spinner spinner(String[] items) {
        Spinner s = new Spinner(this, Spinner.MODE_DIALOG);
        s.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, items));
        body.addView(s);
        return s;
    }
    private void checks(String group, String... names) {
        JSONObject all = obj(group);
        if (all.optJSONObject(day) == null) put(all, day, new JSONObject());
        JSONObject d = all.optJSONObject(day);
        for (String n : names) {
            CheckBox c = new CheckBox(this);
            c.setText(n); c.setTextColor(INK); c.setChecked(d.optBoolean(n));
            c.setOnCheckedChangeListener((v, on) -> { put(d, n, on); save(); changed.run(); });
            body.addView(c);
        }
    }

    private void draw() {
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setBackgroundColor(Ui.BG);
        HorizontalScrollView hs = new HorizontalScrollView(this);
        LinearLayout bar = new LinearLayout(this);
        for (String n : TABS) {
            Button x = new Button(this);
            x.setText(n); x.setAlpha(n.equals(tab) ? 1f : .55f);
            x.setOnClickListener(v -> { tab = n; draw(); });
            bar.addView(x);
        }
        hs.addView(bar); page.addView(hs);
        ScrollView sv = new ScrollView(this);
        body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        int p = Ui.dp(this, 16);
        body.setPadding(p, p, p, p);
        sv.addView(body); page.addView(sv);
        setContentView(page);
        changed = () -> { };

        if (!tab.equals(TABS[1]) && !tab.equals(TABS[6])) button("📅 " + day, () -> {
            String[] d = day.split("-");
            new DatePickerDialog(this, (v, y, m, dd) -> { day = String.format(Locale.US, "%04d-%02d-%02d", y, m + 1, dd); draw(); },
                    Integer.parseInt(d[0]), Integer.parseInt(d[1]) - 1, Integer.parseInt(d[2])).show();
        });
        int num = InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL | InputType.TYPE_NUMBER_FLAG_SIGNED;
        int words = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE;
        if (tab.equals(TABS[0])) money(num & ~InputType.TYPE_NUMBER_FLAG_SIGNED, words);
        else if (tab.equals(TABS[1])) {
            Iterator<String> it = obj("acc").keys();
            while (it.hasNext()) {
                String a = it.next();
                TextView t = text(a + ": ৳" + balance(a), 18);
                double start = obj("acc").optDouble(a, 0);
                EditText e = field("শুরুর টাকা", start == 0 ? "" : String.valueOf(start), num);
                e.addTextChangedListener(new TextWatcher() {
                    public void beforeTextChanged(CharSequence s, int x, int y, int z) { }
                    public void onTextChanged(CharSequence s, int x, int y, int z) { }
                    public void afterTextChanged(Editable s) {
                        double val = 0;
                        try { val = Double.parseDouble(s.toString()); } catch (NumberFormatException ignored) { }
                        put(obj("acc"), a, val); save(); t.setText(a + ": ৳" + balance(a));
                    }
                });
            }
            EditText n = field("নতুন ব্যাংকের নাম", "", InputType.TYPE_CLASS_TEXT);
            button("ব্যাংক যোগ করুন", () -> {
                String a = n.getText().toString().trim();
                if (!a.isEmpty() && !obj("acc").has(a)) { put(obj("acc"), a, 0); save(); draw(); }
            });
        } else if (tab.equals(TABS[2])) {
            TextView count = text("", 17);
            changed = () -> {
                int n = 0;
                for (String w : new String[]{"ফজর", "যোহর", "আসর", "মাগরিব", "এশা"}) if (obj("islam").optJSONObject(day).optBoolean(w)) n++;
                count.setText("নামাজ: ৫ ওয়াক্তের মধ্যে " + n + " ওয়াক্ত");
            };
            checks("islam", "ফজর", "যোহর", "আসর", "মাগরিব", "এশা", "কোরআন তিলাওয়াত", "মোনাজাত");
            changed.run();
        }
        else if (tab.equals(TABS[3])) {
            for (String m : new String[]{"সকাল", "দুপুর", "বিকেল", "রাত"}) {
                JSONObject all = obj("meals");
                watch(field(m + "ে কী খেলেন?", all.optString(day + " " + m), words), all, day + " " + m);
            }
            boolean on = WaterReminder.isOn(this);
            button(on ? "⏰ পানির রিমাইন্ডার চালু আছে (বন্ধ করুন)" : "⏰ প্রতি ঘণ্টায় পানির রিমাইন্ডার চালু করুন", () -> {
                if (!on && android.os.Build.VERSION.SDK_INT >= 33) requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 9);
                WaterReminder.set(this, !on); draw();
            });
            text("সকাল ৮টা থেকে রাত ১০টা", 13);
            int w = obj("water").optInt(day);
            button("পানি +১ (আজ " + w + " গ্লাস)", () -> { put(obj("water"), day, w + 1); save(); draw(); });
            button("এক গ্লাস কমান", () -> { put(obj("water"), day, Math.max(0, w - 1)); save(); draw(); });
            String[] good = {"ডিম", "দুধ", "মধু", "লেবু", "অলিভ অয়েল", "কিশমিশ", "কাঠ বাদাম", "কাজু বাদাম", "চীনা বাদাম", "আখরোট","লাল চাল/আটা", "ওটস", "ছোলা/ডাল", "মাছ/মাংস", "টক দই", "শাকসবজি", "ফল", "চিয়া/তিসি/কুমড়ার বীজ"};
            TextView miss = text("", 14);
            changed = () -> {
                List<String> left = new ArrayList<>();
                for (String g : good) if (!obj("food").optJSONObject(day).optBoolean(g)) left.add(g);
                miss.setText(left.isEmpty() ? "তালিকার সব খাওয়া হয়েছে।" : "এখনো খাওয়া হয়নি: " + TextUtils.join(", ", left));
            };
            checks("food", good);
            changed.run();
            text("আজ খেয়েছি কি? (কম রাখবেন)", 17);
            checks("food", "কোমল পানীয়", "ভাজাপোড়া", "প্যাকেটের খাবার", "বাড়তি চিনি/লবণ");
        } else if (tab.equals(TABS[4])) checks("routine", "৭–৮ ঘণ্টা ঘুম", "৩০ মিনিট ব্যায়াম", "৩০ মিনিট পড়া/শেখা", "আজকের ৩টা কাজ",
                "সোশ্যাল মিডিয়া কম", "পরিবার/বন্ধুর খোঁজ", "পরিচ্ছন্নতা", "সঞ্চয়");
        else if (tab.equals(TABS[5])) {
            JSONObject all = obj("diary");
            button(oldDiary ? "✍ লিখুন" : "📖 আগের লেখা", () -> { oldDiary = !oldDiary; draw(); });
            if (!oldDiary) {
            EditText e = field("আজকের দিনটা কেমন গেল?", all.optString(day), words);
            e.setMinLines(8); e.setGravity(Gravity.TOP); watch(e, all, day);
            return;
            }
            List<String> keys = new ArrayList<>();
            for (Iterator<String> it = all.keys(); it.hasNext(); ) keys.add(it.next());
            Collections.sort(keys, Collections.reverseOrder());
            for (String k : keys) if (!all.optString(k).trim().isEmpty())
                text(k + "\n" + all.optString(k), 15).setOnClickListener(v -> { day = k; oldDiary = false; draw(); });
        } else {
            text("সেভ করার সময় ফোন বা Google Drive বেছে নিতে পারবেন।", 15);
            button("টেক্সট ফাইল সেভ করুন", () -> create("halkhata-" + day + ".txt", "text/plain", 1));
            button("ব্যাকআপ সেভ করুন", () -> create("halkhata-backup.json", "application/json", 2));
            button("ব্যাকআপ ফেরত আনুন (এখনকার হিসাব বদলে যাবে)", () -> startActivityForResult(
                    new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), 3));
        }
    }

    private void money(int num, int words) {
        double total = 0;
        for (Iterator<String> it = obj("acc").keys(); it.hasNext(); ) total += balance(it.next());
        text("হাতে আছে ৳" + total, 24);
        Spinner type = spinner(new String[]{"খরচ (ডেবিট)", "আয় (ক্রেডিট)"});
        EditText amt = field("কত টাকা?", "", num);
        Spinner cat = spinner(new String[]{"খাবার", "যাতায়াত", "বিল", "পড়াশোনা", "বেতন", "কাজের আয়", "অন্যান্য", "কাস্টম"});
        EditText custom = field("কাস্টম হলে খাতের নাম লিখুন", "", InputType.TYPE_CLASS_TEXT);
        List<String> names = new ArrayList<>();
        for (Iterator<String> it = obj("acc").keys(); it.hasNext(); ) names.add(it.next());
        Spinner via = spinner(names.toArray(new String[0]));
        EditText note = field("নোট", "", words);
        button("হিসাবে যোগ করুন", () -> {
            double v;
            try { v = Double.parseDouble(amt.getText().toString()); } catch (NumberFormatException e) { v = 0; }
            if (v <= 0) { amt.setError("টাকার পরিমাণ লিখুন"); return; }
            String c = cat.getSelectedItem().toString(), own = custom.getText().toString().trim();
            if (c.equals("কাস্টম") && !own.isEmpty()) c = own;
            JSONObject t = put(put(new JSONObject(), "date", day), "in", type.getSelectedItemPosition() == 1);
            tx().put(put(put(put(put(t, "amt", v), "cat", c), "via", via.getSelectedItem().toString()), "note", note.getText().toString()));
            save(); draw();
        });
        for (int i = tx().length() - 1; i >= 0; i--) {
            JSONObject t = tx().optJSONObject(i);
            if (!t.optString("date").startsWith(day.substring(0, 7))) continue;
            final int at = i;
            text(line(t), 15).setOnClickListener(x -> new AlertDialog.Builder(this).setMessage("হিসাবটি মুছবেন?")
                    .setPositiveButton("মুছুন", (d, w) -> { tx().remove(at); save(); draw(); }).setNegativeButton("না", null).show());
        }
    }

    private static String line(JSONObject t) {
        return t.optString("date") + " | " + (t.optBoolean("in") ? "+" : "−") + "৳" + t.optDouble("amt") + " | "
                + t.optString("cat") + " | " + t.optString("via") + " | " + t.optString("note");
    }

    private void create(String name, String mime, int code) {
        startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                .setType(mime).putExtra(Intent.EXTRA_TITLE, name), code);
    }

    private String asText() throws JSONException {
        StringBuilder s = new StringBuilder("হিসাব\n");
        for (int i = 0; i < tx().length(); i++) s.append(line(tx().optJSONObject(i))).append('\n');
        s.append("\nঅ্যাকাউন্ট\n");
        for (Iterator<String> it = obj("acc").keys(); it.hasNext(); ) { String a = it.next(); s.append(a).append(": ").append(balance(a)).append('\n'); }
        String[][] parts = {{"islam", "ইসলামিক"}, {"meals", "খাবার"}, {"food", "খাবারের তালিকা"}, {"water", "পানি"}, {"routine", "রুটিন"}, {"diary", "ডায়েরি"}};
        for (String[] part : parts) s.append('\n').append(part[1]).append('\n').append(obj(part[0]).toString(2)).append('\n');
        return s.toString();
    }

    @Override protected void onActivityResult(int code, int result, Intent data) {
        if (result != RESULT_OK || data == null || data.getData() == null) return;
        try {
            if (code == 3) {
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                try (InputStream in = getContentResolver().openInputStream(data.getData())) {
                    byte[] buf = new byte[8192];
                    for (int n; (n = in.read(buf)) > 0; ) out.write(buf, 0, n);
                }
                JSONObject next = new JSONObject(out.toString("UTF-8"));
                next.getJSONObject("acc");
                db = next; save(); draw();
            } else {
                try (OutputStream out = getContentResolver().openOutputStream(data.getData(), "wt")) {
                    out.write((code == 1 ? asText() : db.toString()).getBytes("UTF-8"));
                }
            }
            Toast.makeText(this, "হয়ে গেছে", Toast.LENGTH_SHORT).show();
        } catch (Exception e) {
            Toast.makeText(this, "ফাইলের কাজটি হয়নি, আবার চেষ্টা করুন", Toast.LENGTH_LONG).show();
        }
    }
}
