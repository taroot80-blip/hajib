package com.almaateeq.hajib;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.net.VpnService;

/** يعيد تشغيل الحماية بعد إعادة تشغيل الهاتف إن كانت مفعّلة. */
public class Boot extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent i) {
        if (c.getSharedPreferences("h", 0).getBoolean("on", false) && VpnService.prepare(c) == null) {
            try { AdVpn.send(c, null); } catch (Exception ignored) { }
        }
    }
}
