package dev.lynkcohud;

import android.content.ComponentName;
import android.content.Context;
import android.content.ServiceConnection;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.IBinder;
import android.os.RemoteException;
import android.util.Log;
import android.view.Surface;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import com.autosimilarwidget.view.IAutoSimilarWidgetViewService;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * 实验功能：把一块画布交给地图公开的“桌面小地图”服务，由地图自己渲染。
 * 不注入、不改样式；地图不愿意画就保持透明。
 */
final class MapSurface implements SurfaceHolder.Callback, ServiceConnection {
    private static final int WIDGET = 1;

    private final Context context;
    private final HandlerThread thread = new HandlerThread("map-surface");
    private final Handler worker;
    private IAutoSimilarWidgetViewService remote; // 以下两项仅 worker 线程访问
    private Surface surface;
    private boolean attached;
    private boolean bound;

    MapSurface(Context context, SurfaceView view) {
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

    /** 必须在 SurfaceView 从窗口移除之后调用。 */
    void close() {
        worker.post(this::detach);
        thread.quitSafely();
        if (bound) context.unbindService(this);
        bound = false;
    }

    @Override public void surfaceCreated(SurfaceHolder holder) {}

    @Override public void surfaceChanged(SurfaceHolder holder, int format, int width, int height) {
        Surface s = holder.getSurface();
        worker.post(() -> {
            detach();
            surface = s;
            attach();
        });
    }

    @Override public void surfaceDestroyed(SurfaceHolder holder) {
        CountDownLatch done = new CountDownLatch(1);
        boolean posted = worker.post(() -> {
            detach();
            surface = null;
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
        if (remote == null || surface == null || !surface.isValid() || attached) return;
        try {
            remote.addSurface(surface, WIDGET, 0);
            attached = true;
        } catch (RemoteException | RuntimeException e) {
            Log.w("LynkcoHud", "addSurface failed: " + e.getClass().getSimpleName());
        }
    }

    private void detach() {
        if (!attached) return;
        attached = false;
        try {
            if (remote != null && surface != null) remote.removeSurface(surface, WIDGET, 0);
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
        });
    }
}
