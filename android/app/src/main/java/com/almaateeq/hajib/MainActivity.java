package com.almaateeq.hajib;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;
import android.net.VpnService;
import android.os.Build;
import android.os.Bundle;
import android.os.Vibrator;
import android.provider.Settings;
import android.view.View;
import android.view.WindowInsets;
import android.webkit.JavascriptInterface;
import android.webkit.ValueCallback;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.LinearLayout;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class MainActivity extends Activity {

    private static final int GREEN = 0xff173a2b, LIGHT = 0xfff6f7f5;
    private WebView web;
    private View topPad, bottomPad;
    private SharedPreferences prefs;
    private AdsManager ads;
    private InAppUpdates updates;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        prefs = getSharedPreferences("h", MODE_PRIVATE);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        topPad = new View(this); topPad.setBackgroundColor(GREEN);
        bottomPad = new View(this); bottomPad.setBackgroundColor(LIGHT);
        web = new WebView(this);
        web.setBackgroundColor(LIGHT);
        web.setOverScrollMode(View.OVER_SCROLL_NEVER);
        root.addView(topPad, new LinearLayout.LayoutParams(-1, 0));
        root.addView(web, new LinearLayout.LayoutParams(-1, 0, 1f));
        // مكان البانر أسفل الواجهة، ويبقى مخفيًا ما دام مفتاح الإعلانات مطفأً
        FrameLayout bannerHolder = new FrameLayout(this);
        bannerHolder.setBackgroundColor(LIGHT);
        root.addView(bannerHolder, new LinearLayout.LayoutParams(-1, -2));
        ads = new AdsManager(this, bannerHolder);
        root.addView(bottomPad, new LinearLayout.LayoutParams(-1, 0));
        setContentView(root);
        root.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            public WindowInsets onApplyWindowInsets(View v, WindowInsets in) {
                int top, bottom;
                if (Build.VERSION.SDK_INT >= 30) {
                    android.graphics.Insets i = in.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                    top = i.top; bottom = i.bottom;
                } else { top = in.getSystemWindowInsetTop(); bottom = in.getSystemWindowInsetBottom(); }
                topPad.getLayoutParams().height = top;
                bottomPad.getLayoutParams().height = bottom;
                topPad.requestLayout();
                return in;
            }
        });
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setTextZoom(100);
        web.addJavascriptInterface(new Bridge(), "H");
        web.setWebViewClient(new WebViewClient() {
            @Override
            public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) {
                if (!"icon.hajib".equals(r.getUrl().getHost())) return null;
                return new WebResourceResponse("image/png", null, new ByteArrayInputStream(icon(r.getUrl().getLastPathSegment())));
            }
        });
        web.loadUrl("file:///android_asset/www/index.html");
        ads.start();
        updates = new InAppUpdates(this);
        updates.check();
    }

    /** استراحة طبيعية (بعد تشغيل الحجب أو تحديث القوائم): قد يظهر إعلان بيني، واحد كل 3 دقائق على الأكثر. */
    private void brk() {
        web.postDelayed(new Runnable() { public void run() { if (ads != null && !isFinishing()) ads.maybeShowInterstitial(); } }, 1200);
    }

    @Override
    protected void onPause() { if (ads != null) ads.pause(); super.onPause(); }

    @Override
    protected void onDestroy() { if (updates != null) updates.release(); if (ads != null) ads.destroy(); super.onDestroy(); }

    private byte[] icon(String pkg) {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        try {
            Drawable d = getPackageManager().getApplicationIcon(pkg);
            Bitmap bm = Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888);
            d.setBounds(0, 0, 96, 96);
            d.draw(new Canvas(bm));
            bm.compress(Bitmap.CompressFormat.PNG, 100, o);
        } catch (Exception ignored) { }
        return o.toByteArray();
    }

    private void js(final String code) {
        runOnUiThread(new Runnable() { public void run() { web.evaluateJavascript(code, null); } });
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        if (updates != null && updates.onActivityResult(req, res)) return;
        if (req == 1) {
            if (res == RESULT_OK) { AdVpn.send(this, null); brk(); }
            js("window.onVpn&&onVpn(" + (res == RESULT_OK) + ")");
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (updates != null) updates.onResume();
        if (ads != null) ads.resume();
        js("window.refresh&&refresh()");
    }

    @Override
    public void onBackPressed() {
        web.evaluateJavascript("window.back?back():false", new ValueCallback<String>() {
            public void onReceiveValue(String v) { if (!"true".equals(v)) finish(); }
        });
    }

    private Set<String> set(String key) { return new HashSet<String>(prefs.getStringSet(key, new HashSet<String>())); }

    class Bridge {
        @JavascriptInterface
        public String state() {
            try {
                JSONObject o = new JSONObject();
                o.put("on", AdVpn.running);
                long t = AdVpn.running ? AdVpn.today.get() : prefs.getLong("today", 0);
                if (!AdVpn.running && !new java.text.SimpleDateFormat("yyyyMMdd", java.util.Locale.US)
                        .format(new java.util.Date()).equals(prefs.getString("day", ""))) t = 0;
                o.put("today", t);
                o.put("total", AdVpn.running ? AdVpn.total.get() : prefs.getLong("total", 0));
                o.put("count", AdVpn.blocked != null ? AdVpn.blocked.size() : prefs.getInt("count", 0));
                o.put("updated", prefs.getLong("updated", 0));
                JSONArray r = new JSONArray();
                synchronized (AdVpn.recent) { for (String d : AdVpn.recent) r.put(d); }
                o.put("recent", r);
                o.put("allow", new JSONArray(set("allow")));
                o.put("pdns", Settings.Global.getString(getContentResolver(), "private_dns_mode"));
                return o.toString();
            } catch (Exception e) { return "{}"; }
        }

        @JavascriptInterface
        public void toggle(boolean on) {
            if (!on) { AdVpn.send(MainActivity.this, AdVpn.STOP); return; }
            runOnUiThread(new Runnable() {
                public void run() {
                    Intent i = VpnService.prepare(MainActivity.this);
                    if (i != null) startActivityForResult(i, 1);
                    else onActivityResult(1, RESULT_OK, null);
                }
            });
        }

        @JavascriptInterface
        public String apps() {
            PackageManager pm = getPackageManager();
            Intent q = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
            List<ResolveInfo> l = pm.queryIntentActivities(q, 0);
            Set<String> skip = set("skip"), seen = new HashSet<String>();
            JSONArray a = new JSONArray();
            java.util.ArrayList<JSONObject> rows = new java.util.ArrayList<JSONObject>();
            for (ResolveInfo r : l) {
                String p = r.activityInfo.packageName;
                if (p.equals(getPackageName()) || !seen.add(p)) continue;
                try {
                    rows.add(new JSONObject().put("p", p).put("n", r.loadLabel(pm).toString()).put("s", skip.contains(p)));
                } catch (Exception ignored) { }
            }
            Collections.sort(rows, new Comparator<JSONObject>() {
                public int compare(JSONObject x, JSONObject y) { return x.optString("n").compareToIgnoreCase(y.optString("n")); }
            });
            for (JSONObject o : rows) a.put(o);
            return a.toString();
        }

        @JavascriptInterface
        public void skip(String pkg, boolean on) {
            Set<String> s = set("skip");
            if (on) s.add(pkg); else s.remove(pkg);
            prefs.edit().putStringSet("skip", s).commit();
            if (AdVpn.running) AdVpn.send(MainActivity.this, AdVpn.RESTART);
        }

        @JavascriptInterface
        public void allow(String d, boolean on) {
            Set<String> s = set("allow");
            if (on) s.add(d); else s.remove(d);
            prefs.edit().putStringSet("allow", s).apply();
            Lists.allow = s;
        }

        @JavascriptInterface
        public void update() {
            new Thread(new Runnable() {
                public void run() {
                    js("window.onUpdate&&onUpdate(" + Lists.update(MainActivity.this) + ")");
                    runOnUiThread(new Runnable() { public void run() { brk(); } });
                }
            }).start();
        }

        @JavascriptInterface
        public void buzz(int ms) {
            Vibrator v = (Vibrator) getSystemService(VIBRATOR_SERVICE);
            if (v != null) v.vibrate(ms);
        }

        @JavascriptInterface
        public void dnsSettings() {
            try { startActivity(new Intent(Settings.ACTION_WIRELESS_SETTINGS)); }
            catch (Exception e) { startActivity(new Intent(Settings.ACTION_SETTINGS)); }
        }
    }
}
