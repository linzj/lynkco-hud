package dev.lynkcohud;

import java.util.Arrays;

/** 从缩小的地图画面里判断底色，以及道路比底色亮还是暗。日间道路通常更亮；夜间两种都有。 */
final class Palette {
    final float r, g, b;
    /** 1：道路比底色亮；-1：比底色暗。 */
    final int roadSign;

    private Palette(float r, float g, float b, int roadSign) {
        this.r = r;
        this.g = g;
        this.b = b;
        this.roadSign = roadSign;
    }

    static float lum(float r, float g, float b) { return .299f * r + .587f * g + .114f * b; }

    boolean dark() { return lum(r, g, b) < .5f; }

    /** @param rgba 每像素 4 字节，忽略透明度 */
    static Palette of(byte[] rgba) {
        // 出现最多的颜色就是底色，按每通道 32 级统计
        int[] count = new int[32768];
        for (int i = 0; i + 3 < rgba.length; i += 4) count[bin(rgba, i)]++;
        int most = 0;
        for (int i = 1; i < count.length; i++) if (count[i] > count[most]) most = i;
        float r = 0, g = 0, b = 0;
        int n = Math.max(1, count[most]);
        for (int i = 0; i + 3 < rgba.length; i += 4) {
            if (bin(rgba, i) != most) continue;
            r += value(rgba[i]);
            g += value(rgba[i + 1]);
            b += value(rgba[i + 2]);
        }
        r /= n;
        g /= n;
        b /= n;
        float l = lum(r, g, b);
        if (l >= .5f) return new Palette(r, g, b, 1);

        // 夜间：在色调与底色接近、明暗略有差别的像素里，看哪一边多
        int lighter = 0, darker = 0;
        for (int i = 0; i + 3 < rgba.length; i += 4) {
            float pr = value(rgba[i]), pg = value(rgba[i + 1]), pb = value(rgba[i + 2]);
            float d = lum(pr, pg, pb) - l;
            float tint = Math.max(Math.abs(pr - r - d), Math.max(Math.abs(pg - g - d), Math.abs(pb - b - d)));
            if (tint >= .05f) continue;
            if (d > .02f && d < .2f) lighter++;
            else if (d < -.02f && d > -.15f) darker++;
        }
        return new Palette(r, g, b, lighter > darker ? 1 : -1);
    }

    private static int bin(byte[] p, int i) {
        return ((p[i] & 255) >> 3) << 10 | ((p[i + 1] & 255) >> 3) << 5 | (p[i + 2] & 255) >> 3;
    }

    private static float value(byte v) { return (v & 255) / 255f; }

    @Override public String toString() { return Arrays.toString(new float[] {r, g, b, roadSign}); }
}
