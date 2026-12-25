package com.autosimilarwidget.view;

import android.view.Surface;

// 方法顺序决定事务号（1/2/3），不可调换。参数名是推测的
interface IAutoSimilarWidgetViewService {
    void addSurface(in Surface surface, int widgetId, int flags);
    void removeSurface(in Surface surface, int widgetId, int flags);
    boolean isMapRunning(int widgetId);
}
