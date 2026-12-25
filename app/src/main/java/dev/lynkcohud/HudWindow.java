package dev.lynkcohud;

import android.content.Context;
import android.graphics.PixelFormat;
import android.graphics.Point;
import android.view.Display;
import android.view.Gravity;
import android.view.SurfaceView;
import android.view.WindowManager;
import android.widget.FrameLayout;

/** 副屏上的悬浮窗口：不可触摸、不抢焦点、背景透明。 */
final class HudWindow {
    private static final float MAP_W = HudView.H * MapFilter.WIDTH / MapFilter.HEIGHT;

    private final Context context;
    private final WindowManager wm;
    private final FrameLayout root;
    private final HudView view;
    private final MapSurface map;

    /** @throws RuntimeException 系统拒绝显示窗口 */
    HudWindow(Context service, Display display, Prefs prefs) {
        context = service.createDisplayContext(display);
        wm = context.getSystemService(WindowManager.class);
        root = new FrameLayout(context);
        view = new HudView(context);

        Point size = new Point();
        display.getRealSize(size);
        boolean withMap = prefs.map();
        // 街道地图放在右侧，3:2
        float virtualW = HudView.W + (withMap ? MAP_W + 10 : 0);
        float s = Math.min(size.x / virtualW, size.y / HudView.H) * prefs.scale() / 100f;
        int w = Math.round(virtualW * s);
        int h = Math.round(HudView.H * s);
        root.addView(view, new FrameLayout.LayoutParams(Math.round(HudView.W * s), h, Gravity.START | Gravity.TOP));

        SurfaceView surface = null;
        if (withMap) {
            surface = new SurfaceView(context);
            surface.setZOrderOnTop(true);
            surface.getHolder().setFormat(PixelFormat.TRANSLUCENT);
            root.addView(surface, new FrameLayout.LayoutParams(Math.round(MAP_W * s), h, Gravity.END | Gravity.TOP));
        }

        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(w, h,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                        | WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.START | Gravity.TOP;
        lp.x = (size.x - w) * prefs.x() / 100;
        lp.y = (size.y - h) * prefs.y() / 100;
        lp.setTitle("LynkcoHud");
        wm.addView(root, lp);
        map = surface == null ? null : new MapSurface(service, surface, prefs.rawMap(), prefs.clarity(), prefs.cardType());
    }

    void show(Guidance g, boolean frame) {
        view.show(g, frame);
        if (map != null) map.navigating(g.status == Guidance.Status.ACTIVE);
    }

    /** @return 街道地图的状态；没有开启时为空 */
    String mapState() { return map == null ? "" : map.state(); }

    void close() {
        try {
            wm.removeViewImmediate(root);
        } catch (IllegalArgumentException ignored) {
            // 显示屏已消失，窗口已被系统移除
        }
        if (map != null) map.close();
    }
}
