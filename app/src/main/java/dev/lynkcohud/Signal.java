package dev.lynkcohud;

/** 一个红绿灯。 */
final class Signal {
    enum Color { RED, YELLOW, GREEN }

    final Color color;
    final int seconds; // 0 不显示
    final Turn turn;   // NONE 表示方向未知

    Signal(Color color, int seconds, Turn turn) {
        this.color = color;
        this.seconds = seconds;
        this.turn = turn;
    }

    /** @return 灯色编号未知或信号丢失时返回 null */
    static Signal fromCode(int status, int seconds, int dir) {
        Color c = status == 2 ? Color.RED : status == 5 ? Color.GREEN : status == 8 ? Color.YELLOW : null;
        if (c == null) return null;
        Turn t = dir == 0 ? Turn.STRAIGHT : dir == 1 ? Turn.LEFT : dir == 2 ? Turn.RIGHT
                : dir == 3 ? Turn.UTURN_LEFT : Turn.NONE;
        return new Signal(c, seconds > 0 && seconds <= 600 ? seconds : 0, t);
    }

    Signal after(long elapsedMs) {
        return new Signal(color, (int) Math.max(0, seconds - elapsedMs / 1000), turn);
    }
}
