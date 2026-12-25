package dev.lynkcohud;

/** 一条车道。dirs 由 L/S/R/U/V 组成：左转、直行、右转、左掉头、右掉头；label 用于特殊车道。 */
final class Lane {
    private static final String[] DIRS = {
            // 0-14
            "S", "L", "LS", "R", "SR", "U", "LR", "LSR", "V", "SU", "SV", "LU", "RV", "S", "LU",
            // 15-29
            "S", "L", "LS", "R", "SR", "U", "LR", "LSR", "V", "SU", "SV", "LU", "RV", "S", "LU",
            // 30-47
            "LS", "LS", "SR", "SR", "LR", "LR", "LSR", "LSR", "LSR", "SU", "SU", "SV", "SV", "LU", "LU", "RV", "RV", "LU",
            // 48 未定义，49-53
            null, "LSU", "RU", "LRU", "SRU", "LV",
            // 54 公交 55 可变 56-60 61 公交 62 可变
            null, null, "LSU", "RU", "LRU", "SRU", "LV", null, null,
            // 63-70 未定义
            null, null, null, null, null, null, null, null,
            // 71-83
            "LSU", "LSU", "LSU", "RU", "RU", "LRU", "LRU", "LRU", "SRU", "SRU", "SRU", "LV", "LV",
    };

    final String dirs;
    final String label;
    final boolean advised;
    final boolean bus;

    Lane(String dirs, String label, boolean advised, boolean bus) {
        this.dirs = dirs;
        this.label = label;
        this.advised = advised;
        this.bus = bus;
    }

    static Lane fromCode(int code, boolean advised) { return fromCode(code, advised, false); }

    static Lane fromCode(int code, boolean advised, boolean bus) {
        String dirs = code >= 0 && code < DIRS.length ? DIRS[code] : null;
        String label = "";
        if (dirs == null) {
            dirs = "";
            switch (code) {
                case 54: case 61: label = "公交"; break;
                case 55: case 62: label = "可变"; break;
                case 85: case 86: label = "潮汐"; break;
                case 88: label = "专用"; break;
                default: label = "?"; // 保留占位，否则后面的车道会错位
            }
        }
        return new Lane(dirs, label, advised, bus);
    }
}
