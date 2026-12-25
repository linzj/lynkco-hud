package com.geely.map;

import android.app.Service;
import android.content.Intent;
import android.os.IBinder;
import android.os.RemoteCallbackList;
import android.os.RemoteException;
import com.autonavi.amapauto.aidl.IJsonProtocolInterface;
import com.autonavi.amapauto.aidl.IJsonProtocolReceiveInterface;

public final class MockGuidanceService extends Service {
    static final RemoteCallbackList<IJsonProtocolReceiveInterface> CLIENTS = new RemoteCallbackList<>();

    static synchronized void send(String json) {
        int n = CLIENTS.beginBroadcast();
        for (int i = 0; i < n; i++) {
            try { CLIENTS.getBroadcastItem(i).received(json); } catch (RemoteException ignored) { }
        }
        CLIENTS.finishBroadcast();
    }

    @Override public IBinder onBind(Intent i) {
        return new IJsonProtocolInterface.Stub() {
            @Override public void request(String c, String j) {}
            @Override public void registerReceive(String c, IJsonProtocolReceiveInterface r) { CLIENTS.register(r); }
            @Override public void unregisterCallback(String c, IJsonProtocolReceiveInterface r) { CLIENTS.unregister(r); }
        };
    }
}
