package dev.lynkcohud;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;

/** 车机自带地图的公开入口。本应用只会与这一个包通信。 */
final class GeelyMap {
    static final String PACKAGE = BuildConfig.MAP_PACKAGE; // 正式版固定为 com.geely.map

    private GeelyMap() {}

    /** @return 地图的 uid；未安装或不是系统预装（可能是冒充的）时返回 -1 */
    static int trustedUid(Context c) {
        try {
            ApplicationInfo info = c.getPackageManager().getApplicationInfo(PACKAGE, 0);
            boolean system = (info.flags & (ApplicationInfo.FLAG_SYSTEM | ApplicationInfo.FLAG_UPDATED_SYSTEM_APP)) != 0;
            return system || BuildConfig.DEBUG ? info.uid : -1; // debug 版允许模拟器里的假地图
        } catch (PackageManager.NameNotFoundException e) {
            return -1;
        }
    }

    static Intent guidanceService() {
        return new Intent("com.autonavi.amapauto.aidl.json_protocol_service").setPackage(PACKAGE);
    }

    static Intent widgetService() {
        return new Intent("com.similar.widget.view.service").setComponent(new ComponentName(PACKAGE,
                "com.autonavi.amapauto.adapter.internal.widget.AutoSimilarWidgetService"));
    }
}
