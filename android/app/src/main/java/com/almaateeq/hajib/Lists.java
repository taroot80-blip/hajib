package com.almaateeq.hajib;

import android.content.Context;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.HashSet;
import java.util.Set;

/** قوائم الحجب: StevenBlack + AdGuard DNS. المرفقة مع التطبيق، أو المحدَّثة في ملفاته. */
final class Lists {
    static final String[] URLS = {
            "https://raw.githubusercontent.com/StevenBlack/hosts/master/hosts",
            "https://adguardteam.github.io/AdGuardSDNSFilter/Filters/filter.txt"
    };
    static volatile Set<String> allow = new HashSet<String>();

    static Set<String> load(Context c) {
        allow = new HashSet<String>(c.getSharedPreferences("h", 0).getStringSet("allow", new HashSet<String>()));
        Set<String> set = new HashSet<String>(160000);
        try {
            File f = new File(c.getFilesDir(), "lists.txt");
            InputStream in = f.length() > 1000 ? new FileInputStream(f) : c.getAssets().open("lists.txt");
            BufferedReader r = new BufferedReader(new InputStreamReader(in, "UTF-8"), 65536);
            String l;
            while ((l = r.readLine()) != null) if (l.length() > 0) set.add(l);
            r.close();
        } catch (Exception ignored) { }
        return set;
    }

    static boolean allowed(String d) {
        Set<String> a = allow;
        if (a.isEmpty()) return false;
        while (true) {
            if (a.contains(d)) return true;
            int k = d.indexOf('.');
            if (k < 0) return false;
            d = d.substring(k + 1);
        }
    }

    /** ينزّل القوائم ويحفظها نطاقًا في كل سطر. يرجع العدد، أو -1 عند الفشل. */
    static int update(Context c) {
        Set<String> set = new HashSet<String>(160000);
        for (String u : URLS) {
            try {
                HttpURLConnection h = (HttpURLConnection) new URL(u).openConnection();
                h.setConnectTimeout(15000); h.setReadTimeout(30000);
                BufferedReader r = new BufferedReader(new InputStreamReader(h.getInputStream(), "UTF-8"), 65536);
                String l;
                while ((l = r.readLine()) != null) { String d = parse(l); if (d != null) set.add(d); }
                r.close();
            } catch (Exception e) { return -1; }
        }
        if (set.size() < 1000) return -1;
        try {
            File tmp = new File(c.getFilesDir(), "lists.tmp");
            PrintWriter w = new PrintWriter(tmp, "UTF-8");
            for (String d : set) w.println(d);
            w.close();
            tmp.renameTo(new File(c.getFilesDir(), "lists.txt"));
        } catch (Exception e) { return -1; }
        AdVpn.blocked = set;
        c.getSharedPreferences("h", 0).edit().putInt("count", set.size())
                .putLong("updated", System.currentTimeMillis()).apply();
        return set.size();
    }

    static String parse(String l) {
        l = l.trim();
        if (l.isEmpty() || l.startsWith("#") || l.startsWith("!") || l.startsWith("@@")) return null;
        String d;
        if (l.startsWith("||")) {
            if (!l.endsWith("^")) return null;
            d = l.substring(2, l.length() - 1);
        } else if (l.startsWith("0.0.0.0 ") || l.startsWith("127.0.0.1 ")) {
            d = l.substring(l.indexOf(' ') + 1).trim();
            int h = d.indexOf('#'); if (h >= 0) d = d.substring(0, h).trim();
        } else return null;
        d = d.toLowerCase();
        if (d.indexOf('.') < 0 || d.equals("0.0.0.0") || !d.matches("[a-z0-9._-]+")) return null;
        return d;
    }
}
