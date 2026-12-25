package dev.lynkcohud;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * 把地图推送的 JSON 变成 HUD 状态。只在内存里保留最近一次的内容，不写日志、不落盘。
 * 时间由调用方传入（单调时钟毫秒），便于测试。
 */
final class GuidanceModel {
    static final int MAX_PACKET_CHARS = 256 * 1024;
    static final int MAX_LANES = 12;
    /** 超过这个时间没有新引导：变灰并提示未更新。 */
    static final long STALE_MS = 30_000;
    /** 超过这个时间：完全隐藏。 */
    static final long EXPIRE_MS = 180_000;
    /** 红绿灯信息过期很快，宁可不显示。 */
    static final long LIGHT_EXPIRE_MS = 2_500;
    static final long TRAFFIC_EXPIRE_MS = 25_000;
    static final int MAX_SIGNALS = 4;

    private boolean navigating;
    private boolean stopped;
    private long guideAt;
    private Turn turn = Turn.NONE;
    private int exitNumber;
    private int turnMeters = -1;
    private String road = "";
    private String nextRoad = "";
    private int remainMeters = -1;
    private int remainSeconds = -1;
    private List<Lane> lanes = Collections.emptyList();
    private long lanesAt;
    private List<Signal> signals = Collections.emptyList();
    private long signalsAt;
    private Traffic traffic;
    private long trafficAt;

    /** 新连接：允许中途接入一段已经开始的导航。 */
    synchronized void reset() {
        clear();
        stopped = false;
    }

    private void clear() {
        navigating = false;
        turn = Turn.NONE;
        exitNumber = 0;
        turnMeters = -1;
        road = nextRoad = "";
        remainMeters = remainSeconds = -1;
        lanes = Collections.emptyList();
        signals = Collections.emptyList();
        traffic = null;
    }

    /** @return 协议号；报文无效时返回 -1 */
    synchronized int onPacket(String json, long now) {
        if (json == null || json.length() > MAX_PACKET_CHARS) return -1;
        int id;
        JSONObject data;
        try {
            JSONObject root = new JSONObject(json);
            id = root.optInt("protocolId", -1);
            data = root.optJSONObject("data");
        } catch (JSONException | StackOverflowError e) {
            return -1;
        }
        if (id < 0 || data == null) return -1;
        if (navigating && now - guideAt >= EXPIRE_MS) clear();
        switch (id) {
            case 30200: onStatus(data.optInt("autoStatus", -1)); break;
            case 30407: onGuide(data, now); break;
            case 30424: onLanes(data, now); break;
            case 30435: onTraffic(data, now); break;
            case 80189: onNavigationSignal(data, now); break;
            case 80194: onCruiseSignals(data, now); break;
            default: break;
        }
        return id;
    }

    private void onStatus(int status) {
        if (status == 16 || status == 33) {          // 导航 / 模拟导航开始
            clear();
            stopped = false;
        } else if (status == 17 || status == 35) {   // 结束
            clear();
            stopped = true;
        } else if (status == 28 || status == 29) {   // 巡航开始 / 结束
            clear();
        }
    }

    private void onGuide(JSONObject d, long now) {
        int type = d.optInt("type", Integer.MIN_VALUE);
        if (type == 2) {                             // 巡航
            clear();
            return;
        }
        if ((type != 0 && type != 1) || stopped) return;
        if (!navigating) clear();                    // 丢掉巡航时的车道和红绿灯
        navigating = true;
        guideAt = now;
        int around = d.optInt("roundAboutNum", 0);
        int code = d.optInt("newIcon", -1);
        Turn t = Turn.fromCode(code);
        if (t == Turn.UNKNOWN) {
            code = d.optInt("icon", -1);
            t = Turn.fromCode(code);
        }
        turn = t;
        exitNumber = Turn.exitNumber(code, around);
        turnMeters = nonNegative(d, "segRemainDis");
        remainMeters = nonNegative(d, "routeRemainDis");
        remainSeconds = nonNegative(d, "routeRemainTime");
        road = text(d, "curRoadName");
        nextRoad = text(d, "nextRoadName");
    }

    private void onLanes(JSONObject d, long now) {
        lanes = Collections.emptyList();
        lanesAt = now;
        JSONArray a = d.optJSONArray("trafficLaneInfos");
        if (a == null || !d.optBoolean("trafficLaneEnabled", false) || a.length() > MAX_LANES) return;
        List<Lane> out = new ArrayList<>();
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o == null) {
                out.add(Lane.fromCode(-1, false));
                continue;
            }
            int type = o.optInt("trafficLaneType", 0);
            if (!navigating && type != 0 && type != 1) continue; // 巡航时只有 0 普通、1 公交是车道
            boolean advised = o.optBoolean("trafficLaneAdvised", o.optInt("trafficLaneAdvised", 0) == 1);
            out.add(Lane.fromCode(o.optInt("trafficLaneIcon", -1), advised, !navigating && type == 1));
        }
        lanes = Collections.unmodifiableList(out);
    }

    private void onTraffic(JSONObject d, long now) {
        traffic = navigating ? Traffic.parse(d) : null;
        trafficAt = now;
    }

    private void onNavigationSignal(JSONObject d, long now) {
        if (!navigating) return;
        Signal s = signal(d);
        signals = s == null ? Collections.<Signal>emptyList() : Collections.singletonList(s);
        signalsAt = now;
    }

    private void onCruiseSignals(JSONObject d, long now) {
        if (navigating) return;                      // 导航中以导航的红绿灯为准
        JSONArray a = d.optJSONArray("data");
        List<Signal> out = new ArrayList<>();
        for (int i = 0; a != null && i < a.length() && out.size() < MAX_SIGNALS; i++) {
            JSONObject o = a.optJSONObject(i);
            Signal s = o == null ? null : signal(o);
            if (s != null) out.add(s);
        }
        signals = Collections.unmodifiableList(out);
        signalsAt = now;
    }

    private static Signal signal(JSONObject d) {
        // 字段名虽叫 red，实际是当前灯色的倒计时，红、黄、绿共用
        return Signal.fromCode(d.optInt("trafficLightStatus", 0), d.optInt("redLightCountDownSeconds", 0),
                d.optInt("dir", 0));
    }

    synchronized Guidance snapshot(long now) {
        List<Signal> lit = new ArrayList<>();
        long signalAge = now - signalsAt;
        if (signalAge < LIGHT_EXPIRE_MS) for (Signal s : signals) lit.add(s.after(signalAge));
        if (!navigating) {
            return Guidance.cruise(now - lanesAt < STALE_MS ? lanes : Collections.<Lane>emptyList(), lit);
        }
        long age = now - guideAt;
        if (age >= EXPIRE_MS) return Guidance.IDLE;
        if (age >= STALE_MS) {
            // 过期后不再给出转向、距离、到达时间、车道、灯色和路况，避免用旧数据误导
            return new Guidance(Guidance.Status.STALE, Turn.NONE, 0, -1, road, nextRoad, -1, -1,
                    Collections.<Lane>emptyList(), Collections.<Signal>emptyList(), null);
        }
        return new Guidance(Guidance.Status.ACTIVE, turn, exitNumber, turnMeters, road, nextRoad,
                remainMeters, remainSeconds, lanes, lit, now - trafficAt < TRAFFIC_EXPIRE_MS ? traffic : null);
    }

    private static int nonNegative(JSONObject d, String key) {
        return Math.max(-1, d.optInt(key, -1));
    }

    private static String text(JSONObject d, String key) {
        String s = d.isNull(key) ? "" : d.optString(key, "").trim();
        return s.length() > 40 ? s.substring(0, 40) : s;
    }
}
