package com.autonavi.amapauto.adapter.internal.widget;

import android.app.Service;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.os.IBinder;
import android.os.SystemClock;
import android.util.Log;
import android.view.Surface;
import com.autosimilarwidget.view.IAutoSimilarWidgetViewService;

/** 画一张虚构的街道图，日间和夜间配色每 10 秒切换，用来测试去背景。 */
public final class AutoSimilarWidgetService extends Service {
    private volatile Surface target;

    @Override public IBinder onBind(Intent i) {
        return new IAutoSimilarWidgetViewService.Stub() {
            @Override public void addSurface(Surface s, int id, int flags) {
                Log.i("MockMap", "addSurface valid=" + s.isValid());
                target = s;
                new Thread(() -> render(s)).start();
            }
            @Override public void removeSurface(Surface s, int id, int flags) {
                Log.i("MockMap", "removeSurface");
                target = null;
            }
            @Override public boolean isMapRunning(int id) { return true; }
        };
    }

    private void render(Surface s) {
        // adb shell setprop debug.mockmap.frames 50：每次递画布只画 50 帧就停住，用来测试恢复
        int left;
        try {
            left = Integer.parseInt(new java.io.BufferedReader(new java.io.InputStreamReader(Runtime.getRuntime()
                    .exec("getprop debug.mockmap.frames").getInputStream())).readLine());
        } catch (java.io.IOException | NumberFormatException e) {
            left = Integer.MAX_VALUE;
        }
        while (left-- > 0 && target == s && s.isValid()) {
            try {
                Canvas c = s.lockCanvas(null);
                draw(c, SystemClock.elapsedRealtime());
                s.unlockCanvasAndPost(c);
                Thread.sleep(100);
            } catch (RuntimeException | InterruptedException e) {
                return;
            }
        }
    }

    private void draw(Canvas c, long now) {
        boolean night = now / 10_000 % 2 == 1;
        // 可选：放入 files/day.png 和 files/night.png，用真实地图截图测试
        android.graphics.Bitmap shot = android.graphics.BitmapFactory.decodeFile(getFilesDir() + (night ? "/night.png" : "/day.png"));
        if (shot != null) {
            c.drawBitmap(shot, null, new android.graphics.Rect(0, 0, c.getWidth(), c.getHeight()), new Paint(Paint.FILTER_BITMAP_FLAG));
            return;
        }
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        c.drawColor(night ? 0xFF1B2230 : 0xFFF1EFEA);
        c.scale(c.getWidth() / 720f, c.getHeight() / 480f);
        c.save();
        c.translate(0, now / 40 % 40);
        p.setColor(night ? 0xFF1D3230 : 0xFFCDE8C4);
        c.drawRect(40, 60, 230, 190, p);
        p.setColor(night ? 0xFF1A2F4C : 0xFFAFD3F2);
        Path water = new Path();
        water.moveTo(520, -60); water.lineTo(760, -60); water.lineTo(760, 150); water.lineTo(600, 110); water.close();
        c.drawPath(water, p);
        p.setColor(night ? 0xFF252D3D : 0xFFE4E0D8);
        for (int i = 0; i < 5; i++) c.drawRect(440 + i * 55, 330, 480 + i * 55, 370, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.ROUND);
        int road = night ? 0xFF47536A : 0xFFFFFFFF;
        float[][] roads = {{-20, 250, 740, 200, 16}, {120, -60, 170, 540, 8}, {250, -60, 230, 540, 6}, {520, -60, 600, 540, 14},
                {-20, 400, 740, 420, 8}, {-20, 40, 740, 20, 6}, {350, 230, 700, 480, 7}};
        for (float[] r : roads) {
            p.setColor(road);
            p.setStrokeWidth(r[4]);
            c.drawLine(r[0], r[1], r[2], r[3], p);
        }
        Path route = new Path();
        route.moveTo(400, 560); route.lineTo(385, 225); route.lineTo(553, 212); route.lineTo(520, -60);
        p.setStrokeJoin(Paint.Join.ROUND);
        p.setColor(road); p.setStrokeWidth(26); c.drawPath(route, p);
        p.setColor(0xFF18B566); p.setStrokeWidth(18); c.drawPath(route, p);
        p.setStyle(Paint.Style.FILL);
        p.setColor(night ? 0xFF8A94A6 : 0xFF6B6B6B);
        p.setTextSize(22);
        c.drawText("虚构公园", 90, 130, p);
        c.restore();
        Path car = new Path();
        car.moveTo(394, 330); car.lineTo(416, 385); car.lineTo(394, 372); car.lineTo(372, 385); car.close();
        p.setColor(0xFF2F7BFF);
        c.drawPath(car, p);
    }
}
