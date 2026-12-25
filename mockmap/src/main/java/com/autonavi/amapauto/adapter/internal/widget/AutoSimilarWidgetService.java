package com.autonavi.amapauto.adapter.internal.widget;

import android.app.Service;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.os.IBinder;
import android.util.Log;
import android.view.Surface;
import com.autosimilarwidget.view.IAutoSimilarWidgetViewService;

public final class AutoSimilarWidgetService extends Service {
    @Override public IBinder onBind(Intent i) {
        return new IAutoSimilarWidgetViewService.Stub() {
            @Override public void addSurface(Surface s, int id, int flags) {
                Log.i("MockMap", "addSurface valid=" + s.isValid());
                Canvas c = s.lockCanvas(null);
                c.drawColor(Color.rgb(20, 40, 80));
                Paint p = new Paint();
                p.setColor(Color.CYAN);
                p.setStrokeWidth(12);
                c.drawLine(0, c.getHeight(), c.getWidth(), 0, p);
                s.unlockCanvasAndPost(c);
            }
            @Override public void removeSurface(Surface s, int id, int flags) { Log.i("MockMap", "removeSurface"); }
            @Override public boolean isMapRunning(int id) { return true; }
        };
    }
}
