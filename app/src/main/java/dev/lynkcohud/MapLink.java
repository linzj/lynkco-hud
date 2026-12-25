package dev.lynkcohud;

import android.content.ComponentName;
import android.content.Context;
import android.content.ServiceConnection;
import android.os.Binder;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.IBinder;
import android.os.Looper;
import android.os.RemoteException;
import android.os.SystemClock;
import android.util.Log;
import com.autonavi.amapauto.aidl.IJsonProtocolInterface;
import com.autonavi.amapauto.aidl.IJsonProtocolReceiveInterface;

/** 绑定地图公开的引导数据服务，只接收，不向地图发送任何请求。 */
final class MapLink {
    interface Listener { void onLinkState(String text); }

    private static final String TAG = "LynkcoHud";
    private static final String CLIENT = "LynkcoHud";
    private static final long RETRY_MS = 10_000;

    private final Context context;
    private final GuidanceModel model;
    private final Listener listener;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final HandlerThread thread = new HandlerThread("map-link");
    private final Runnable connect = this::connect;
    private Handler worker;
    private Connection connection;
    private boolean running;
    private volatile int packets;
    private volatile int lastProtocol = -1;

    MapLink(Context context, GuidanceModel model, Listener listener) {
        this.context = context;
        this.model = model;
        this.listener = listener;
    }

    int packets() { return packets; }

    int lastProtocol() { return lastProtocol; }

    void start() {
        running = true;
        thread.start();
        worker = new Handler(thread.getLooper());
        connect();
    }

    void stop() {
        running = false;
        main.removeCallbacks(connect);
        disconnect();
        thread.quitSafely();
    }

    private void connect() {
        if (!running || connection != null) return;
        int uid = GeelyMap.trustedUid(context);
        if (uid < 0) {
            retry("没有找到系统自带的吉利地图");
            return;
        }
        Connection c = new Connection(uid);
        connection = c;
        boolean ok;
        try {
            ok = context.bindService(GeelyMap.guidanceService(), c, Context.BIND_AUTO_CREATE);
        } catch (SecurityException e) {
            ok = false;
        }
        if (ok) {
            listener.onLinkState("正在连接地图…");
        } else {
            disconnect();
            retry("地图拒绝了连接");
        }
    }

    private void disconnect() {
        Connection c = connection;
        connection = null;
        model.reset();
        if (c == null) return;
        c.release();
        try {
            context.unbindService(c);
        } catch (IllegalArgumentException ignored) {
            // 从未绑定成功
        }
    }

    private void retry(String reason) {
        listener.onLinkState(reason + "，10 秒后重试");
        main.removeCallbacks(connect);
        if (running) main.postDelayed(connect, RETRY_MS);
    }

    private final class Connection implements ServiceConnection {
        private final int mapUid;
        private volatile boolean live = true;
        private IJsonProtocolInterface remote; // 仅 worker 线程访问

        private final IJsonProtocolReceiveInterface.Stub callback = new IJsonProtocolReceiveInterface.Stub() {
            @Override public void received(String json) {
                if (!live || Binder.getCallingUid() != mapUid) return; // 只接受地图本身的回调
                int id = model.onPacket(json, SystemClock.elapsedRealtime());
                if (id >= 0) {
                    lastProtocol = id;
                    packets++;
                }
            }

            @Override public String receivedSync(String json) { return null; }
        };

        Connection(int mapUid) { this.mapUid = mapUid; }

        @Override public void onServiceConnected(ComponentName name, IBinder binder) {
            if (connection != this) return;
            model.reset();
            worker.post(() -> {
                if (!live) return;
                try {
                    IJsonProtocolInterface r = IJsonProtocolInterface.Stub.asInterface(binder);
                    r.registerReceive(CLIENT, callback);
                    remote = r;
                    main.post(() -> { if (connection == this) listener.onLinkState("已连接地图"); });
                } catch (RemoteException | RuntimeException e) {
                    Log.w(TAG, "register failed: " + e.getClass().getSimpleName());
                    main.post(() -> fail("注册导航数据失败"));
                }
            });
        }

        @Override public void onServiceDisconnected(ComponentName name) { fail("地图已退出"); }

        @Override public void onBindingDied(ComponentName name) { fail("地图连接已失效"); }

        @Override public void onNullBinding(ComponentName name) { fail("地图没有开放导航数据"); }

        private void fail(String reason) {
            if (connection != this) return;
            disconnect();
            retry(reason);
        }

        void release() {
            live = false;
            worker.post(() -> {
                if (remote == null) return;
                try {
                    remote.unregisterCallback(CLIENT, callback);
                } catch (RemoteException | RuntimeException ignored) {
                    // 地图已退出
                }
                remote = null;
            });
        }
    }
}
