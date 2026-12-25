package dev.lynkcohud;

import android.content.ComponentName;
import android.content.Context;
import android.content.ServiceConnection;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.IBinder;
import android.os.RemoteException;
import android.os.SystemClock;
import android.util.Log;
import android.view.Surface;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import com.autosimilarwidget.view.IAutoSimilarWidgetViewService;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * 实验功能：把一块画布交给地图公开的“桌面小地图”服务，由地图自己渲染，
 * 再由 {@link MapFilter} 在本进程去掉背景。不注入地图；地图不愿意画就保持透明。
 */
final class MapSurface implements SurfaceHolder.Callback, ServiceConnection {
    /** 导航中这么久没有新画面，就当作地图停住了。停车时地图本来就可能不刷新，所以不能太短。 */
    private static final long STALL_MS = 30_000;
    private static final long CHECK_MS = 3_000;
    /** 先撤下画布，隔一会儿再递。 */
    private static final long REATTACH_MS = 300;
    /** 反复重递会让地图卡死，因此限制次数，持续出画面后才重新计数。 */
    private static final int MAX_REATTACH = 2;
    private static final int HEALTHY_FRAMES = 30;

    private final Context context;
    private final HandlerThread thread = new HandlerThread("map-surface");
    private final Handler worker;
    private IAutoSimilarWidgetViewService remote; // 以下两项仅 worker 线程访问
    private MapFilter filter;
    private int frames;
    private int sinceAttach;
    private int reattached;
    private long lastFrame;
    private volatile boolean navigating;
    private final Runnable check = this::check;
    private final Runnable attachLater = this::attach;
    private boolean attached;
    private boolean bound;
    private final boolean raw;
    private final int clarity;
    private final int type;
    private volatile String state = "未连接";

    MapSurface(Context context, SurfaceView view, boolean raw, int clarity, int type) {
        this.type = type;
        this.raw = raw;
        this.clarity = clarity;
        this.context = context;
        thread.start();
        worker = new Handler(thread.getLooper());
        view.getHolder().addCallback(this);
        if (GeelyMap.trustedUid(context) < 0) return;
        try {
            bound = context.bindService(GeelyMap.widgetService(), this, Context.BIND_AUTO_CREATE);
            if (!bound) context.unbindService(this);
        } catch (SecurityException | IllegalArgumentException e) {
            bound = false;
        }
    }

    String state() { return state; }

    /** 导航中画面本应持续更新，只有这时才检查是否停住。 */
    void navigating(boolean on) { navigating = on; }

    /** 必须在 SurfaceView 从窗口移除之后调用。 */
    void close() {
        worker.post(this::release);
        thread.quitSafely();
        if (bound) context.unbindService(this);
        bound = false;
    }

    @Override public void surfaceCreated(SurfaceHolder holder) {}

    @Override public void surfaceChanged(SurfaceHolder holder, int format, int width, int height) {
        Surface s = holder.getSurface();
        worker.post(() -> {
            release();
            if (!s.isValid()) return;
            try {
                filter = new MapFilter(s, width, height, raw, clarity);
                filter.texture().setOnFrameAvailableListener(x -> draw(), worker);
            } catch (RuntimeException e) {
                Log.w("LynkcoHud", "map filter failed: " + e.getMessage());
                state = "这台设备无法处理地图画面";
                return;
            }
            attach();
        });
    }

    private void draw() {
        if (filter == null || !attached) return;
        try {
            filter.draw();
            frames++;
            lastFrame = SystemClock.elapsedRealtime();
            if (++sinceAttach == HEALTHY_FRAMES) reattached = 0;
            state = "已收到 " + frames + " 帧";
        } catch (RuntimeException e) {
            Log.w("LynkcoHud", "map frame failed: " + e.getMessage());
        }
    }

    private void release() {
        detach();
        if (filter != null) filter.close();
        filter = null;
    }

    @Override public void surfaceDestroyed(SurfaceHolder holder) {
        CountDownLatch done = new CountDownLatch(1);
        boolean posted = worker.post(() -> {
            release();
            done.countDown();
        });
        try {
            // 尽量等地图停止绘制再释放画布，但不让界面卡死
            if (posted) done.await(500, TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private void attach() {
        if (remote == null || filter == null || attached) return;
        try {
            remote.addSurface(filter.input, type, 0);
            attached = true;
            sinceAttach = 0;
            lastFrame = SystemClock.elapsedRealtime();
            worker.removeCallbacks(check);
            worker.postDelayed(check, CHECK_MS);
            state = "已连接，等待地图绘制";
        } catch (RemoteException | RuntimeException e) {
            Log.w("LynkcoHud", "addSurface failed: " + e.getClass().getSimpleName());
            state = "地图拒绝了画布";
        }
    }

    private void check() {
        if (!attached) return;
        if (navigating && reattached < MAX_REATTACH && SystemClock.elapsedRealtime() - lastFrame > STALL_MS) {
            reattached++;
            Log.i("LynkcoHud", "map stalled, reattach " + reattached);
            detach();
            state = "画面停住，正在重新连接";
            worker.postDelayed(attachLater, REATTACH_MS);
            return;
        }
        worker.postDelayed(check, CHECK_MS);
    }

    private void detach() {
        worker.removeCallbacks(attachLater);
        if (!attached) return;
        attached = false;
        try {
            if (remote != null && filter != null) remote.removeSurface(filter.input, type, 0);
        } catch (RemoteException | RuntimeException ignored) {
            // 地图已退出
        }
    }

    @Override public void onServiceConnected(ComponentName name, IBinder binder) {
        worker.post(() -> {
            remote = IAutoSimilarWidgetViewService.Stub.asInterface(binder);
            attached = false;
            attach();
        });
    }

    @Override public void onServiceDisconnected(ComponentName name) {
        worker.post(() -> {
            remote = null;
            attached = false;
            state = "地图已断开，等待恢复";
            if (filter != null) filter.clear();
        });
    }
}
