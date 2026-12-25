package dev.lynkcohud;

/** 转向动作，以及吉利/高德图标编号到动作的映射。不认识的编号一律 UNKNOWN，绝不猜方向。 */
enum Turn {
    NONE, UNKNOWN,
    STRAIGHT, LEFT, RIGHT, SLIGHT_LEFT, SLIGHT_RIGHT, SHARP_LEFT, SHARP_RIGHT,
    UTURN_LEFT, UTURN_RIGHT, KEEP_LEFT, KEEP_RIGHT,
    ROUNDABOUT, ROUNDABOUT_EXIT, ROUNDABOUT_LEFT, ROUNDABOUT_RIGHT, ROUNDABOUT_STRAIGHT, ROUNDABOUT_UTURN,
    WAYPOINT, SERVICE_AREA, TOLL, DESTINATION, TUNNEL;

    static Turn fromCode(int code) {
        if (code >= 101 && code <= 120) code -= 100;
        else if (code >= 121 && code <= 140) return ROUNDABOUT_EXIT;
        switch (code) {
            case 1: return NONE; // 自车图标，没有动作
            case 2: return LEFT;
            case 3: return RIGHT;
            case 4: return SLIGHT_LEFT;
            case 5: return SLIGHT_RIGHT;
            case 6: return SHARP_LEFT;
            case 7: return SHARP_RIGHT;
            case 8: return UTURN_LEFT;
            case 9: case 20: return STRAIGHT;
            case 10: return WAYPOINT;
            case 11: case 17: return ROUNDABOUT;
            case 12: case 18: return ROUNDABOUT_EXIT;
            case 13: return SERVICE_AREA;
            case 14: return TOLL;
            case 15: return DESTINATION;
            case 16: return TUNNEL;
            case 19: return UTURN_RIGHT;
            case 21: case 25: case 141: case 144: return ROUNDABOUT_LEFT;
            case 22: case 26: case 142: case 145: return ROUNDABOUT_RIGHT;
            case 23: case 27: return ROUNDABOUT_STRAIGHT;
            case 24: case 28: case 143: case 146: return ROUNDABOUT_UTURN;
            case 65: case 147: return KEEP_LEFT;
            case 66: case 148: return KEEP_RIGHT;
            default: return UNKNOWN;
        }
    }

    /** 环岛出口序号；没有时返回 0。 */
    static int exitNumber(int code, int roundAboutNum) {
        if (code >= 121 && code <= 130) return code - 120;
        if (code >= 131 && code <= 140) return code - 130;
        return fromCode(code) == ROUNDABOUT_EXIT && roundAboutNum >= 1 && roundAboutNum <= 10 ? roundAboutNum : 0;
    }
}
