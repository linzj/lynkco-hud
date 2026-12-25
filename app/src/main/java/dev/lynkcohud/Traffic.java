package dev.lynkcohud;

import org.json.JSONArray;
import org.json.JSONObject;

/** 路况条：从 0（起点）到 1（终点）的分段，不可变。 */
final class Traffic {
    static final int MAX_SEGMENTS = 2000;

    final int[] status;
    final float[] end;     // 每段的终点位置，0-1
    final float progress;  // 车在条上的位置，0-1

    Traffic(int[] status, float[] end, float progress) {
        this.status = status;
        this.end = end;
        this.progress = progress;
    }

    /** @return 数据不完整或自相矛盾时返回 null */
    static Traffic parse(JSONObject d) {
        long total = d.optLong("totalDistance", -1);
        long remain = d.optLong("remainDistance", -1);
        JSONArray a = d.optJSONArray("tmcInfoList");
        if (total <= 0 || remain < 0 || remain > total || a == null || a.length() > MAX_SEGMENTS) return null;
        int[] status = new int[a.length()];
        long[] distance = new long[a.length()];
        int n = 0;
        long sum = 0;
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            long m = o == null ? 0 : o.optLong("distance", 0);
            if (m <= 0) continue;
            if (m > 100_000_000L) return null;
            status[n] = o.optInt("status", -1);
            distance[n++] = m;
            sum += m;
        }
        if (n == 0) return null;
        // 有的数据只含剩余路段，此时车在条的起点；否则按已行驶比例定位
        long travelled = total - remain;
        boolean remainingOnly = remain > 0 && travelled > 0
                && Math.abs(sum - remain) <= Math.max(50.0, remain * 0.02)
                && Math.abs(sum - remain) < Math.abs(sum - total);
        float[] end = new float[n];
        long at = 0;
        for (int i = 0; i < n; i++) {
            at += distance[i];
            end[i] = (float) ((double) at / sum);
        }
        return new Traffic(java.util.Arrays.copyOf(status, n), end,
                remainingOnly ? 0 : (float) ((double) travelled / total));
    }
}
