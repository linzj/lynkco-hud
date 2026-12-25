package dev.lynkcohud;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.graphics.Point;
import android.hardware.display.DisplayManager;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.Display;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;
import java.util.ArrayList;
import java.util.List;

/** 设置界面。 */
public final class MainActivity extends Activity {
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable refresh = this::refresh;
    private Prefs prefs;
    private LinearLayout list;
    private TextView status;
    private Button toggle, overlay, display, demo;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        prefs = new Prefs(this);
        int pad = Math.round(24 * getResources().getDisplayMetrics().density);
        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(pad, pad, pad, pad);
        ScrollView scroll = new ScrollView(this);
        scroll.setFitsSystemWindows(true);
        scroll.addView(list);
        setContentView(scroll);

        text("领克 HUD 导航", 28);
        text("只在本机读取吉利地图的导航提示并显示到 HUD。没有联网权限，不用 root，不修改地图。请停车后设置，行车以中控地图和实际路况为准。", 16);
        status = text("", 18);

        overlay = button(v -> {
            try {
                startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.parse("package:" + getPackageName())));
            } catch (ActivityNotFoundException | SecurityException e) {
                // 部分车机没有原生的权限设置页
                Toast.makeText(this, "车机没有悬浮窗权限设置页，请看项目 README 的安装说明", Toast.LENGTH_LONG).show();
            }
        });
        display = button(v -> chooseDisplay());
        toggle = button(v -> {
            if (HudService.running == null) HudService.start(this); else HudService.stop(this);
        });
        demo = button(v -> {
            HudService s = HudService.running;
            if (s == null) Toast.makeText(this, "请先启动 HUD", Toast.LENGTH_SHORT).show();
            else s.demo(!s.demo());
        });

        slider("大小", Prefs.SCALE, prefs.scale(), 30);
        slider("左右位置", Prefs.X, prefs.x(), 0);
        slider("上下位置", Prefs.Y, prefs.y(), 0);
        option("开机自动启动", Prefs.BOOT, prefs.boot(), null);
        option("显示街道地图", Prefs.MAP, prefs.map(),
                "街道由吉利地图绘制，能否显示取决于车机版本。它可能占用桌面上的地图卡片，请停车时试用；有异常就关掉这个开关。");
        slider("街道清晰度", Prefs.CLARITY, prefs.clarity(), 0);
        Button card = button(null);
        card.setText("地图卡片类型：" + prefs.cardType());
        card.setOnClickListener(v -> {
            int[] types = {1, 0, 5, 4};
            new AlertDialog.Builder(this).setTitle("街道闪烁或大小不对时，换一种试试")
                    .setItems(new String[] {"1 · 大卡片（默认）", "0 · 小卡片", "5 · 新版大卡片", "4 · 新版小卡片"}, (dialog, i) -> {
                        prefs.sp.edit().putInt(Prefs.CARD, types[i]).apply();
                        card.setText("地图卡片类型：" + types[i]);
                        rebuild();
                    }).show();
        });
        option("保留地图背景", Prefs.RAW_MAP, prefs.rawMap(), "只在街道显示不清楚时打开，HUD 上会出现一整块地图。");
    }

    @Override protected void onResume() {
        super.onResume();
        refresh();
    }

    @Override protected void onPause() {
        main.removeCallbacks(refresh);
        super.onPause();
    }

    private void refresh() {
        HudService s = HudService.running;
        status.setText(s == null ? "HUD 未启动" : s.state());
        toggle.setText(s == null ? "启动 HUD" : "停止 HUD");
        demo.setText(s != null && s.demo() ? "结束示例" : "显示示例（用来调整位置）");
        boolean allowed = Settings.canDrawOverlays(this);
        overlay.setText(allowed ? "悬浮窗权限：已允许" : "悬浮窗权限：点此允许");
        display.setText(prefs.displayId() < 0 ? "选择 HUD 屏幕"
                : "HUD 屏幕：" + prefs.displayId() + "（" + prefs.displayName() + "）");
        main.removeCallbacks(refresh);
        main.postDelayed(refresh, 500);
    }

    private void chooseDisplay() {
        List<Display> found = new ArrayList<>();
        List<String> names = new ArrayList<>();
        for (Display d : getSystemService(DisplayManager.class).getDisplays()) {
            if (d.getDisplayId() == Display.DEFAULT_DISPLAY) continue; // 不允许盖住中控
            Point p = new Point();
            d.getRealSize(p);
            found.add(d);
            names.add(d.getDisplayId() + " · " + d.getName() + " · " + p.x + "×" + p.y
                    + (d.getDisplayId() == 2 ? "（可能是 HUD）" : ""));
        }
        if (found.isEmpty()) {
            Toast.makeText(this, "没有找到副屏，请先在车机设置里打开 HUD", Toast.LENGTH_LONG).show();
            return;
        }
        new AlertDialog.Builder(this).setTitle("选择 HUD 屏幕（请确认不是仪表屏）")
                .setItems(names.toArray(new String[0]), (dialog, i) -> {
                    prefs.display(found.get(i), getSystemService(DisplayManager.class).getDisplays());
                    rebuild();
                }).show();
    }

    private void rebuild() {
        HudService s = HudService.running;
        if (s != null) s.rebuild();
    }

    private TextView text(String s, float sp) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        t.setPadding(0, 8, 0, 16);
        list.addView(t);
        return t;
    }

    private Button button(View.OnClickListener l) {
        Button b = new Button(this);
        b.setAllCaps(false);
        b.setTextSize(18);
        b.setOnClickListener(l);
        list.addView(b);
        return b;
    }

    private void slider(String name, String key, int value, int min) {
        TextView t = text(name + "：" + value + "%", 18);
        SeekBar bar = new SeekBar(this);
        bar.setMin(min);
        bar.setMax(100);
        bar.setProgress(value);
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar b, int v, boolean user) { t.setText(name + "：" + v + "%"); }

            @Override public void onStartTrackingTouch(SeekBar b) {}

            @Override public void onStopTrackingTouch(SeekBar b) {
                prefs.sp.edit().putInt(key, b.getProgress()).apply();
                rebuild();
            }
        });
        list.addView(bar);
    }

    private void option(String name, String key, boolean value, String warning) {
        Switch s = new Switch(this);
        s.setText(name);
        s.setTextSize(18);
        s.setPadding(0, 24, 0, 24);
        s.setChecked(value);
        s.setOnCheckedChangeListener((v, on) -> {
            prefs.sp.edit().putBoolean(key, on).apply();
            if (!Prefs.BOOT.equals(key)) rebuild();
            if (on && warning != null) new AlertDialog.Builder(this).setMessage(warning).setPositiveButton("知道了", null).show();
        });
        list.addView(s);
    }
}
