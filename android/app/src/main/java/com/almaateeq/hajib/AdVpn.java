package com.almaateeq.hajib;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.VpnService;
import android.os.ParcelFileDescriptor;

import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.text.SimpleDateFormat;
import java.util.ArrayDeque;
import java.util.Date;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicLong;

/**
 * حاجب الإعلانات: VPN محلي لا يمر به إلا سؤال DNS.
 * كل التطبيقات تسأل عنوان DNS الوهمي 10.111.222.2؛ نجيب «غير موجود» لنطاقات الإعلانات،
 * ونمرر الباقي إلى 1.1.1.1. بقية الإنترنت لا تدخل النفق أصلًا، فلا أثر على السرعة.
 */
public class AdVpn extends VpnService {

    static final String STOP = "stop", RESTART = "restart";
    static volatile boolean running;
    static volatile Set<String> blocked;              // قوائم الحجب
    static final AtomicLong total = new AtomicLong(), today = new AtomicLong();
    static final ArrayDeque<String> recent = new ArrayDeque<String>(); // آخر المحجوب

    private static final byte[] VDNS = {10, 111, (byte) 222, 2};
    private static final String[] UPSTREAM = {"1.1.1.1", "8.8.8.8"};

    private ParcelFileDescriptor tun;
    private FileOutputStream out;
    private Thread reader;
    private ExecutorService pool;
    private SharedPreferences prefs;
    private String day;

    @Override
    public int onStartCommand(Intent i, int flags, int id) {
        prefs = getSharedPreferences("h", MODE_PRIVATE);
        String a = i == null ? null : i.getAction();
        if (STOP.equals(a)) {
            prefs.edit().putBoolean("on", false).apply();
            close();
            stopSelf();
            return START_NOT_STICKY;
        }
        close();
        open();
        return START_STICKY;
    }

    private void open() {
        loadStats();
        if (blocked == null) new Thread(new Runnable() { public void run() { blocked = Lists.load(AdVpn.this); } }).start();
        try {
            Builder b = new Builder().setSession(getString(R.string.app_name))
                    .addAddress("10.111.222.1", 24)
                    .addDnsServer("10.111.222.2")
                    .addRoute("10.111.222.2", 32)
                    .setBlocking(true);
            b.addDisallowedApplication(getPackageName());
            for (String p : prefs.getStringSet("skip", java.util.Collections.<String>emptySet())) {
                try { b.addDisallowedApplication(p); } catch (Exception ignored) { }
            }
            tun = b.establish();
            if (tun == null) { stopSelf(); return; }
        } catch (Exception e) { stopSelf(); return; }
        out = new FileOutputStream(tun.getFileDescriptor());
        pool = Executors.newFixedThreadPool(6);
        running = true;
        prefs.edit().putBoolean("on", true).apply();
        final FileInputStream in = new FileInputStream(tun.getFileDescriptor());
        reader = new Thread(new Runnable() {
            public void run() {
                byte[] buf = new byte[32767];
                try {
                    while (running) {
                        int n = in.read(buf);
                        if (n > 28) handle(java.util.Arrays.copyOf(buf, n));
                    }
                } catch (Exception ignored) { }
            }
        });
        reader.start();
    }

    private void handle(final byte[] p) {
        if ((p[0] >> 4) != 4 || p[9] != 17) return;          // IPv4 + UDP فقط
        final int ihl = (p[0] & 15) * 4;
        int dport = ((p[ihl + 2] & 255) << 8) | (p[ihl + 3] & 255);
        if (dport != 53) return;
        final byte[] q = java.util.Arrays.copyOfRange(p, ihl + 8, p.length);
        String name = qname(q);
        if (name != null && isBlocked(name)) {
            q[2] = (byte) (0x80 | (q[2] & 0x79));              // جواب، مع RD
            q[3] = (byte) 0x83;                                // RA + NXDOMAIN
            reply(p, ihl, q);
            count(name);
            return;
        }
        pool.execute(new Runnable() {
            public void run() {
                for (String up : UPSTREAM) {
                    DatagramSocket s = null;
                    try {
                        s = new DatagramSocket();
                        protect(s);
                        s.setSoTimeout(3500);
                        s.send(new DatagramPacket(q, q.length, InetAddress.getByName(up), 53));
                        byte[] r = new byte[4096];
                        DatagramPacket dp = new DatagramPacket(r, r.length);
                        s.receive(dp);
                        reply(p, ihl, java.util.Arrays.copyOf(r, dp.getLength()));
                        return;
                    } catch (Exception ignored) {
                    } finally { if (s != null) s.close(); }
                }
            }
        });
    }

    static boolean isBlocked(String d) {
        Set<String> set = blocked;
        if (set == null || Lists.allowed(d)) return false;
        while (true) {
            if (set.contains(d)) return true;
            int k = d.indexOf('.');
            if (k < 0 || d.indexOf('.', k + 1) < 0) return false;
            d = d.substring(k + 1);
        }
    }

    private static String qname(byte[] q) {
        if (q.length < 13) return null;
        StringBuilder sb = new StringBuilder();
        int i = 12;
        while (i < q.length) {
            int len = q[i] & 255;
            if (len == 0) break;
            if (len > 63 || i + 1 + len > q.length) return null;
            if (sb.length() > 0) sb.append('.');
            for (int j = 1; j <= len; j++) sb.append(Character.toLowerCase((char) (q[i + j] & 255)));
            i += len + 1;
        }
        return sb.length() == 0 ? null : sb.toString();
    }

    /** يغلّف جواب DNS في حزمة IPv4/UDP معكوسة المصدر والوجهة ويكتبها في النفق. */
    private void reply(byte[] p, int ihl, byte[] dns) {
        int len = 28 + dns.length;
        byte[] r = new byte[len];
        r[0] = 0x45; r[2] = (byte) (len >> 8); r[3] = (byte) len;
        r[6] = 0x40; r[8] = 64; r[9] = 17;
        System.arraycopy(p, 16, r, 12, 4);
        System.arraycopy(p, 12, r, 16, 4);
        int sum = 0;
        for (int i = 0; i < 20; i += 2) sum += ((r[i] & 255) << 8) | (r[i + 1] & 255);
        while ((sum >> 16) != 0) sum = (sum & 0xffff) + (sum >> 16);
        sum = ~sum; r[10] = (byte) (sum >> 8); r[11] = (byte) sum;
        r[20] = p[ihl + 2]; r[21] = p[ihl + 3];                // من 53
        r[22] = p[ihl]; r[23] = p[ihl + 1];                    // إلى منفذ السائل
        int ul = 8 + dns.length; r[24] = (byte) (ul >> 8); r[25] = (byte) ul;
        System.arraycopy(dns, 0, r, 28, dns.length);
        try { synchronized (this) { if (out != null) out.write(r); } } catch (Exception ignored) { }
    }

    private void count(String name) {
        String d = new SimpleDateFormat("yyyyMMdd", Locale.US).format(new Date());
        if (!d.equals(day)) { day = d; today.set(0); }
        total.incrementAndGet();
        long t = today.incrementAndGet();
        synchronized (recent) {
            recent.remove(name);
            recent.addFirst(name);
            while (recent.size() > 40) recent.removeLast();
        }
        if (t % 20 == 0) saveStats();
    }

    private void loadStats() {
        day = new SimpleDateFormat("yyyyMMdd", Locale.US).format(new Date());
        total.set(prefs.getLong("total", 0));
        today.set(day.equals(prefs.getString("day", "")) ? prefs.getLong("today", 0) : 0);
    }

    private void saveStats() {
        prefs.edit().putLong("total", total.get()).putLong("today", today.get()).putString("day", day).apply();
    }

    private void close() {
        running = false;
        if (prefs != null && day != null) saveStats();
        if (pool != null) pool.shutdownNow();
        try { if (tun != null) tun.close(); } catch (Exception ignored) { }
        synchronized (this) { out = null; }
        tun = null;
    }

    @Override public void onRevoke() { if (prefs != null) prefs.edit().putBoolean("on", false).apply(); close(); stopSelf(); }
    @Override public void onDestroy() { close(); super.onDestroy(); }

    static void send(Context c, String action) {
        Intent i = new Intent(c, AdVpn.class);
        if (action != null) i.setAction(action);
        c.startService(i);
    }
}
