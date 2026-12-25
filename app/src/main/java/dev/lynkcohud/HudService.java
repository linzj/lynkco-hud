package dev.lynkcohud;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.hardware.display.DisplayManager;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.util.Log;
import android.view.Display;
import java.util.Arrays;
import java.util.Collections;

/** 前台服务：接收引导数据并驱动 HUD 窗口。界面与服务同进程，用静态字段交换状态。 */
public final class HudService extends Service implements DisplayManager.DisplayListener {
    static volatile HudService running;
    private static final long TICK_MS = 250;
    private static final long RETRY_MS = 5_000;

    private final Handler main = new Handler(Looper.getMainLooper());
    private final GuidanceModel model = new GuidanceModel();
    private final Runnable tick = this::tick;
    private MapLink link;
    private Prefs prefs;
    private DisplayManager displays;
    private HudWindow window;
    private int windowDisplay = -1;
    private String linkState = "";
    private String windowState = "";
    private boolean demo;
    private long retryAt;

    static void start(Context c) { c.startForegroundService(new Intent(c, HudService.class)); }

    static void stop(Context c) { c.stopService(new Intent(c, HudService.class)); }

    @Override public void onCreate() {
        super.onCreate();
        prefs = new Prefs(this);
        displays = getSystemService(DisplayManager.class);
        foreground();
        running = this;
        displays.registerDisplayListener(this, main);
        link = new MapLink(this, model, s -> linkState = s);
        link.start();
        rebuild();
        tick();
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) { return START_STICKY; }

    @Override public void onDestroy() {
        running = null;
        main.removeCallbacks(tick);
        displays.unregisterDisplayListener(this);
        closeWindow();
        link.stop();
        super.onDestroy();
    }

    @Override public IBinder onBind(Intent intent) { return null; }

    private void foreground() {
        NotificationManager nm = getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel("hud", "HUD 运行状态", NotificationManager.IMPORTANCE_LOW));
        PendingIntent open = PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class),
                PendingIntent.FLAG_IMMUTABLE);
        startForeground(1, new Notification.Builder(this, "hud")
                .setSmallIcon(R.drawable.ic_app).setContentTitle("领克 HUD 导航 正在运行")
                .setContentIntent(open).setOngoing(true).build());
    }

    String state() {
        int p = link.lastProtocol();
        String map = window == null ? "" : window.mapState();
        return linkState + "\n" + windowState + (map.isEmpty() ? "" : "\n街道地图：" + map) + "\n已收到 " + link.packets() + " 条数据"
                + (p < 0 ? "" : "，最近协议号 " + p);
    }

    boolean demo() { return demo; }

    void demo(boolean on) { demo = on; }

    /** 显示屏或设置变化后重建窗口。 */
    void rebuild() {
        closeWindow();
        if (prefs.displayId() < 0) { windowState = "还没有选择 HUD 屏幕"; return; }
        Display d = prefs.findDisplay(displays.getDisplays());
        if (d == null) { windowState = "等待 HUD 屏幕出现"; return; }
        int id = d.getDisplayId();
        if (!Settings.canDrawOverlays(this)) { windowState = "缺少悬浮窗权限"; return; }
        try {
            window = new HudWindow(this, d, prefs);
            windowDisplay = id;
            windowState = "已显示在屏幕 " + id;
        } catch (RuntimeException e) {
            Log.w("LynkcoHud", "window rejected: " + e.getClass().getSimpleName());
            windowState = "系统拒绝在屏幕 " + id + " 上显示";
        }
    }

    private void closeWindow() {
        if (window != null) window.close();
        window = null;
        windowDisplay = -1;
    }

    private void tick() {
        long now = SystemClock.elapsedRealtime();
        if (window == null && now >= retryAt) { // 屏幕晚出现，或刚刚才授予悬浮窗权限
            retryAt = now + RETRY_MS;
            rebuild();
        }
        if (window != null) window.show(demo ? sample() : model.snapshot(now), demo);
        main.postDelayed(tick, TICK_MS);
    }

    private static Guidance sample() {
        return new Guidance(Guidance.Status.ACTIVE, Turn.RIGHT, 0, 350, "示例路", "示例大道", 12_300, 1500,
                Arrays.asList(Lane.fromCode(1, false), Lane.fromCode(0, false), Lane.fromCode(4, true), Lane.fromCode(3, true)),
                Collections.singletonList(new Signal(Signal.Color.RED, 18, Turn.STRAIGHT)),
                new Traffic(new int[] {1, 2, 3, 1}, new float[] {0.4f, 0.55f, 0.65f, 1f}, 0.2f));
    }

    @Override public void onDisplayAdded(int id) { if (window == null) rebuild(); }

    @Override public void onDisplayRemoved(int id) { if (id == windowDisplay) rebuild(); }

    @Override public void onDisplayChanged(int id) {}
}
