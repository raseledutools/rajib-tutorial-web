package com.rajibtutorial.rasclone;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Claude accounts (Claude 1, Claude 2, ...): a label plus the saved claude.ai login of each. */
final class AccountStore {

    static final class Account {
        String id;
        String name;
        String cookies = "";
    }

    private AccountStore() {
    }

    private static SharedPreferences sp(Context c) {
        return c.getSharedPreferences("claude_accounts", Context.MODE_PRIVATE);
    }

    static List<Account> all(Context c) {
        List<Account> out = read(c);
        if (out.isEmpty() && !sp(c).getBoolean("seeded", false)) {
            for (int i = 1; i <= 5; i++) {
                Account a = new Account();
                a.id = UUID.randomUUID().toString();
                a.name = "Claude " + i;
                out.add(a);
            }
            write(c, out);
            sp(c).edit().putBoolean("seeded", true).apply();
        }
        return out;
    }

    private static List<Account> read(Context c) {
        List<Account> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(sp(c).getString("list", "[]"));
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                Account x = new Account();
                x.id = o.getString("id");
                x.name = o.getString("name");
                x.cookies = o.optString("cookies", "");
                out.add(x);
            }
        } catch (Exception ignored) {
            // damaged list: start again
        }
        return out;
    }

    private static void write(Context c, List<Account> list) {
        try {
            JSONArray a = new JSONArray();
            for (Account x : list) {
                a.put(new JSONObject().put("id", x.id).put("name", x.name).put("cookies", x.cookies));
            }
            sp(c).edit().putString("list", a.toString()).apply();
        } catch (Exception ignored) {
            // plain strings cannot fail
        }
    }

    static Account find(Context c, String id) {
        List<Account> list = all(c);
        for (Account a : list) if (a.id.equals(id)) return a;
        return list.isEmpty() ? null : list.get(0);
    }

    static Account add(Context c, String name) {
        List<Account> list = all(c);
        Account a = new Account();
        a.id = UUID.randomUUID().toString();
        a.name = name;
        list.add(a);
        write(c, list);
        return a;
    }

    static void rename(Context c, String id, String name) {
        List<Account> list = all(c);
        for (Account a : list) if (a.id.equals(id)) a.name = name;
        write(c, list);
    }

    static void remove(Context c, String id) {
        List<Account> list = all(c);
        for (int i = list.size() - 1; i >= 0; i--) if (list.get(i).id.equals(id)) list.remove(i);
        write(c, list);
    }

    static void saveCookies(Context c, String id, String cookies) {
        List<Account> list = all(c);
        for (Account a : list) if (a.id.equals(id)) a.cookies = cookies == null ? "" : cookies;
        write(c, list);
    }

    static void forgetLogin(Context c, String id) {
        saveCookies(c, id, "");
    }

    /** Your own hiding rules for claude.ai (empty = built-in look). */
    static String lookCss(Context c) {
        return sp(c).getString("look_css", "");
    }

    static String lookJs(Context c) {
        return sp(c).getString("look_js", "");
    }

    static void setLook(Context c, String css, String js) {
        sp(c).edit().putString("look_css", css).putString("look_js", js).apply();
    }

    static String last(Context c) {
        return sp(c).getString("last", null);
    }

    static void setLast(Context c, String id) {
        sp(c).edit().putString("last", id).apply();
    }
}
