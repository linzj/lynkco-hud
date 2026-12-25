package dev.lynkcohud;

import java.util.Collections;
import java.util.List;

/** 某一时刻要画到 HUD 上的内容，不可变。 */
final class Guidance {
    enum Status { IDLE, ACTIVE, STALE, CRUISE }

    static final Guidance IDLE = new Guidance(Status.IDLE, Turn.NONE, 0, -1, "", "", -1, -1,
            Collections.emptyList(), Collections.emptyList(), null);

    final Status status;
    final Turn turn;
    final int exitNumber;
    final int turnMeters;      // -1 未知
    final String road;
    final String nextRoad;
    final int remainMeters;    // -1 未知
    final int remainSeconds;   // -1 未知
    final List<Lane> lanes;
    final List<Signal> signals; // 导航时最多一个
    final Traffic traffic;     // 可为 null

    Guidance(Status status, Turn turn, int exitNumber, int turnMeters, String road, String nextRoad,
             int remainMeters, int remainSeconds, List<Lane> lanes, List<Signal> signals, Traffic traffic) {
        this.status = status;
        this.turn = turn;
        this.exitNumber = exitNumber;
        this.turnMeters = turnMeters;
        this.road = road;
        this.nextRoad = nextRoad;
        this.remainMeters = remainMeters;
        this.remainSeconds = remainSeconds;
        this.lanes = lanes;
        this.signals = signals;
        this.traffic = traffic;
    }

    static Guidance cruise(List<Lane> lanes, List<Signal> signals) {
        if (lanes.isEmpty() && signals.isEmpty()) return IDLE;
        return new Guidance(Status.CRUISE, Turn.NONE, 0, -1, "", "", -1, -1, lanes, signals, null);
    }

    static String distance(int meters) {
        if (meters < 0) return "";
        if (meters < 1000) return meters + "米";
        if (meters < 100_000) return (meters / 1000) + "." + (meters % 1000 / 100) + "公里";
        return (meters / 1000) + "公里";
    }
}
