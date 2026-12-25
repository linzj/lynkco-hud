package com.geely.map;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.util.Base64;
import java.nio.charset.StandardCharsets;

/** adb shell am broadcast -n com.geely.map/.MockInput -a mock.PACKET --es b64 ... */
public final class MockInput extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent i) {
        String b64 = i.getStringExtra("b64");
        if (b64 == null) return;
        String json = new String(Base64.decode(b64, Base64.DEFAULT), StandardCharsets.UTF_8);
        new Thread(() -> MockGuidanceService.send(json)).start();
    }
}
