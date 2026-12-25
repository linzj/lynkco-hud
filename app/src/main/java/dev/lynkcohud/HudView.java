package dev.lynkcohud;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.View;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** 在 720x200 的虚拟画布上绘制引导信息，再等比缩放到实际区域。黑色在 HUD 上等于透明。 */
final class HudView extends View {
    static final float W = 720;
    static final float H = 200;

    private static final int WHITE = Color.WHITE;
    private static final int GREEN = 0xFF35E08A;
    private static final int YELLOW = 0xFFFFC53D;
    private static final int GREY = 0xFF8A8F98;

    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint text = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final RectF rect = new RectF();
    private Guidance g = Guidance.IDLE;
    private boolean frame;

    HudView(Context c) {
        super(c);
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeJoin(Paint.Join.ROUND);
        text.setTypeface(Typeface.DEFAULT_BOLD);
    }

    /** @param frame 画出边框，调整位置时使用 */
    void show(Guidance guidance, boolean frame) {
        this.g = guidance;
        this.frame = frame;
        invalidate();
    }

    @Override protected void onDraw(Canvas c) {
        float s = Math.min(getWidth() / W, getHeight() / H);
        c.scale(s, s);
        if (frame) {
            stroke.setColor(GREEN);
            stroke.setStrokeWidth(3);
            c.drawRect(2, 2, W - 2, H - 2, stroke);
        }
        if (g.status == Guidance.Status.IDLE) return;
        if (g.status == Guidance.Status.CRUISE) {
            for (int i = 0; i < g.signals.size(); i++) drawSignal(c, 48 + i * 172, 56, g.signals.get(i));
            drawLanes(c, 20, 106, 76, 680);
            return;
        }
        boolean stale = g.status == Guidance.Status.STALE;
        int main = stale ? GREY : WHITE;

        if (!stale) drawTurn(c, 10, 10, 130, g.turn, g.exitNumber, GREEN);

        String title = stale ? "导航未更新"
                : g.turnMeters >= 0 ? Guidance.distance(g.turnMeters) : "请看中控";
        label(c, title, 160, 58, 54, main, 330);
        String next = g.nextRoad.isEmpty() ? g.road : g.nextRoad;
        label(c, next, 160, 104, 34, main, 330);

        drawLanes(c, 160, 114, 64, 340);
        if (!g.signals.isEmpty()) drawSignal(c, 548, 60, g.signals.get(0));
        drawTraffic(c, 10, 184, W - 20, 12);

        if (g.remainMeters >= 0) label(c, "剩 " + Guidance.distance(g.remainMeters), 520, 134, 28, main, 195);
        if (g.remainSeconds >= 0) {
            String eta = new SimpleDateFormat("HH:mm", Locale.CHINA)
                    .format(new Date(System.currentTimeMillis() + g.remainSeconds * 1000L));
            label(c, eta + " 到", 520, 170, 28, main, 195);
        }
    }

    private void label(Canvas c, String s, float x, float baseline, float size, int color, float maxWidth) {
        text.setTextSize(size);
        text.setColor(color);
        text.setTextAlign(Paint.Align.LEFT);
        c.drawText(TextUtils.ellipsize(s, text, maxWidth, TextUtils.TruncateAt.END).toString(), x, baseline, text);
    }

    private void centered(Canvas c, String s, float cx, float cy, float size, int color) {
        text.setTextSize(size);
        text.setColor(color);
        text.setTextAlign(Paint.Align.CENTER);
        c.drawText(s, cx, cy - (text.ascent() + text.descent()) / 2, text);
    }

    private void drawSignal(Canvas c, float cx, float cy, Signal s) {
        int color = s.color == Signal.Color.RED ? 0xFFFF4B4B : s.color == Signal.Color.GREEN ? GREEN : YELLOW;
        fill.setColor(color);
        c.drawCircle(cx, cy, 30, fill);
        drawTurn(c, cx - 21, cy - 21, 42, s.turn, 0, Color.BLACK);
        if (s.seconds > 0) label(c, String.valueOf(s.seconds), cx + 38, cy + 20, 56, color, 100);
    }

    private void drawTraffic(Canvas c, float x, float y, float width, float height) {
        Traffic t = g.traffic;
        if (t == null) return;
        float from = 0;
        for (int i = 0; i < t.end.length; i++) {
            fill.setColor(trafficColor(t.status[i]));
            c.drawRect(x + from * width, y, x + t.end[i] * width, y + height, fill);
            from = t.end[i];
        }
        float car = x + t.progress * width;
        fill.setColor(0xFF4A4E55); // 已经走过的部分
        c.drawRect(x, y, car, y + height, fill);
        fill.setColor(WHITE);
        c.drawCircle(car, y + height / 2, 9, fill);
    }

    private static int trafficColor(int status) {
        switch (status) {
            case 0: return 0xFF4784FF; // 无路况
            case 1: case 5: return 0xFF1FBF75;
            case 2: return YELLOW;
            case 3: return 0xFFFF4B4B;
            case 4: return 0xFFA8182B; // 严重拥堵
            default: return GREY;
        }
    }

    private void drawLanes(Canvas c, float x, float y, float size, float width) {
        int n = g.lanes.size();
        if (n == 0) return;
        float step = Math.min(size + 4, width / n);
        float box = Math.min(size, step - 2);
        for (int i = 0; i < n; i++) {
            Lane lane = g.lanes.get(i);
            int color = lane.advised ? GREEN : g.status == Guidance.Status.CRUISE ? WHITE : GREY;
            float left = x + i * step;
            if (lane.dirs.isEmpty()) {
                centered(c, lane.label, left + box / 2, y + box / 2, box * 0.42f, color);
            } else {
                float arrow = lane.bus ? box * 0.7f : box;
                drawLane(c, left + (box - arrow) / 2, y, arrow, lane.dirs, color);
                if (lane.bus) centered(c, "公交", left + box / 2, y + box * 0.86f, box * 0.27f, color);
            }
        }
    }

    private static Turn laneTurn(char d) {
        switch (d) {
            case 'L': return Turn.LEFT;
            case 'R': return Turn.RIGHT;
            case 'U': return Turn.UTURN_LEFT;
            case 'V': return Turn.UTURN_RIGHT;
            default: return Turn.STRAIGHT;
        }
    }

    /** 多方向车道：共用一根竖线，直行在顶、左右转居中、掉头在下，互不重叠。 */
    private void drawLane(Canvas c, float x, float y, float size, String dirs, int color) {
        if (dirs.length() == 1) {
            drawTurn(c, x, y, size, laneTurn(dirs.charAt(0)), 0, color);
            return;
        }
        stroke.setColor(color);
        fill.setColor(color);
        stroke.setStrokeWidth(9);
        boolean straight = dirs.indexOf('S') >= 0;
        float turnY = straight ? 44 : 24;
        int save = c.save();
        c.translate(x, y);
        c.scale(size / 100, size / 100);
        line(c, 50, 96, 50, straight ? 18 : turnY - 4.5f);
        for (int i = 0; i < dirs.length(); i++) {
            char d = dirs.charAt(i);
            if (d == 'S') {
                head(c, 50, 18, 0, 0.65f);
                continue;
            }
            float side = d == 'L' || d == 'U' ? -1 : 1;
            if (d == 'L' || d == 'R') {
                line(c, 50, turnY, 50 + side * 26, turnY);
                head(c, 50 + side * 26, turnY, side * 90, 0.65f);
            } else {
                line(c, 50, 66, 50 + side * 28.5f, 66);
                line(c, 50 + side * 24, 66, 50 + side * 24, 78);
                head(c, 50 + side * 24, 78, 180, 0.65f);
            }
        }
        c.restoreToCount(save);
    }

    /** 在 100x100 坐标系里画一个动作。左向动作由右向动作镜像而来，保证两边对称、不会画反其一。 */
    private void drawTurn(Canvas c, float x, float y, float size, Turn t, int exit, int color) {
        stroke.setColor(color);
        fill.setColor(color);
        stroke.setStrokeWidth(12);
        int save = c.save();
        c.translate(x, y);
        c.scale(size / 100, size / 100);
        switch (t) {
            case LEFT: case SLIGHT_LEFT: case SHARP_LEFT: case UTURN_LEFT: case KEEP_LEFT: case ROUNDABOUT_LEFT:
                c.scale(-1, 1, 50, 50);
                break;
            default: break;
        }
        path.reset();
        switch (t) {
            case STRAIGHT: line(c, 50, 95, 50, 30); head(c, 50, 30, 0); break;
            case LEFT: case RIGHT:
                path.moveTo(50, 95); path.lineTo(50, 45); path.lineTo(70, 45);
                c.drawPath(path, stroke); head(c, 70, 45, 90); break;
            case SLIGHT_LEFT: case SLIGHT_RIGHT:
                path.moveTo(40, 95); path.lineTo(40, 60); path.lineTo(64, 36);
                c.drawPath(path, stroke); head(c, 64, 36, 45); break;
            case SHARP_LEFT: case SHARP_RIGHT:
                path.moveTo(35, 95); path.lineTo(35, 22); path.lineTo(66, 53);
                c.drawPath(path, stroke); head(c, 66, 53, 135); break;
            case UTURN_LEFT: case UTURN_RIGHT:
                path.moveTo(32, 95); path.lineTo(32, 38);
                rect.set(32, 18, 72, 58); path.arcTo(rect, 180, 180);
                path.lineTo(72, 64);
                c.drawPath(path, stroke); head(c, 72, 64, 180); break;
            case KEEP_LEFT: case KEEP_RIGHT:
                stroke.setAlpha(90); line(c, 45, 62, 18, 25); stroke.setAlpha(255);
                path.moveTo(45, 95); path.lineTo(45, 62); path.lineTo(68, 34);
                c.drawPath(path, stroke); head(c, 68, 34, 40); break;
            case ROUNDABOUT: case ROUNDABOUT_EXIT: case ROUNDABOUT_LEFT: case ROUNDABOUT_RIGHT:
            case ROUNDABOUT_STRAIGHT: case ROUNDABOUT_UTURN:
                roundabout(c, t, exit, color); break;
            case WAYPOINT: sign(c, "途经点", color); break;
            case SERVICE_AREA: sign(c, "服务区", color); break;
            case TOLL: sign(c, "收费站", color); break;
            case DESTINATION: sign(c, "终点", color); break;
            case TUNNEL: sign(c, "隧道", color); break;
            case UNKNOWN: sign(c, "看中控", color); break;
            default: break;
        }
        c.restoreToCount(save);
    }

    private void roundabout(Canvas c, Turn t, int exit, int color) {
        stroke.setStrokeWidth(9);
        c.drawCircle(50, 50, 24, stroke);
        line(c, 50, 74, 50, 98);
        switch (t) {
            case ROUNDABOUT_STRAIGHT: head(c, 50, 24, 0); break;
            case ROUNDABOUT_LEFT: case ROUNDABOUT_RIGHT: head(c, 76, 50, 90); break;
            case ROUNDABOUT_UTURN: line(c, 34, 68, 34, 80); head(c, 34, 78, 180); break;
            case ROUNDABOUT_EXIT:
                centered(c, exit > 0 ? String.valueOf(exit) : "出", 50, 50, 30, color); break;
            default: centered(c, "环", 50, 50, 28, color); break;
        }
    }

    private void sign(Canvas c, String s, int color) {
        stroke.setStrokeWidth(4);
        rect.set(4, 28, 96, 72);
        c.drawRoundRect(rect, 10, 10, stroke);
        centered(c, s, 50, 50, 27, color);
    }

    private void line(Canvas c, float x1, float y1, float x2, float y2) { c.drawLine(x1, y1, x2, y2, stroke); }

    /** 箭头：底边中心在 (x,y)，angle 0 朝上，顺时针。 */
    private void head(Canvas c, float x, float y, float angle) { head(c, x, y, angle, 1); }

    private void head(Canvas c, float x, float y, float angle, float scale) {
        int save = c.save();
        c.rotate(angle, x, y);
        c.scale(scale, scale, x, y);
        Path p = new Path();
        p.moveTo(x, y - 26); p.lineTo(x + 20, y + 2); p.lineTo(x - 20, y + 2); p.close();
        c.drawPath(p, fill);
        c.restoreToCount(save);
    }
}
