package dev.lynkcohud;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class PaletteTest {
    /** 参数依次为：颜色, 像素数, 颜色, 像素数…… */
    private static Palette of(int... parts) {
        int n = 0;
        for (int i = 1; i < parts.length; i += 2) n += parts[i];
        byte[] out = new byte[n * 4];
        int at = 0;
        for (int i = 0; i < parts.length; i += 2) {
            for (int k = 0; k < parts[i + 1]; k++, at += 4) {
                out[at] = (byte) (parts[i] >> 16);
                out[at + 1] = (byte) (parts[i] >> 8);
                out[at + 2] = (byte) parts[i];
            }
        }
        return Palette.of(out);
    }

    @Test public void dayRoadsAreLighter() {
        Palette p = of(0xE6F0F5, 700, 0xFFFFFF, 200, 0xBFE6B3, 80, 0x404040, 20);
        assertFalse(p.dark());
        assertEquals(1, p.roadSign);
        assertEquals(0xE6 / 255f, p.r, .001f);
        assertEquals(0xF5 / 255f, p.b, .001f);
    }

    @Test public void nightRoadsCanBeDarker() {
        Palette p = of(0x292E3D, 700, 0x1B202E, 150, 0x7A8699, 60, 0x16302A, 90);
        assertTrue(p.dark());
        assertEquals(-1, p.roadSign);
    }

    @Test public void nightRoadsCanBeLighter() {
        assertEquals(1, of(0x1B2230, 700, 0x3A4252, 150, 0x1D3230, 100).roadSign);
    }

    @Test public void blankFrameIsHarmless() {
        assertTrue(of(0x000000, 100).dark());
        assertTrue(Palette.of(new byte[0]).dark());
    }
}
