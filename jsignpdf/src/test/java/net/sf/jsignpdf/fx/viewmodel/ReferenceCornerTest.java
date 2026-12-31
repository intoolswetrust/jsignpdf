package net.sf.jsignpdf.fx.viewmodel;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import net.sf.jsignpdf.types.PageInfo;

public class ReferenceCornerTest {

    private static final float EPS = 0.001f;
    private static final float[][] PAGES = { { 595.32f, 841.92f }, { 841.89f, 1190.55f }, { 1190.55f, 841.89f },
            { 1683.78f, 2383.94f } };

    @Test
    public void storesMarginsFromTheCorner() {
        float[] rect = { 430f, 30f, 580f, 90f };
        assertArrayEquals(new float[] { 430f, 30f, 580f, 90f }, ReferenceCorner.LL.toStored(rect, 600f, 800f), 0f);
        assertArrayEquals(new float[] { -170f, 30f, -20f, 90f }, ReferenceCorner.LR.toStored(rect, 600f, 800f), 0f);
        assertArrayEquals(new float[] { 430f, -770f, 580f, -710f }, ReferenceCorner.UL.toStored(rect, 600f, 800f), 0f);
        assertArrayEquals(new float[] { -170f, -770f, -20f, -710f }, ReferenceCorner.UR.toStored(rect, 600f, 800f), 0f);
        assertArrayEquals(new float[] { 20f, 710f }, ReferenceCorner.UR.margins(rect, 600f, 800f), 0f);
    }

    @Test
    public void roundTripsOnAllCornersAndPageSizes() {
        for (float[] page : PAGES) {
            float w = page[0];
            float h = page[1];
            float[][] rects = { { 33.3f, 47.7f, 183.3f, 107.7f }, { 0f, 0f, 150f, 60f }, { w - 150f, h - 60f, w, h },
                    { 0f, 0f, w, h } };
            for (float[] rect : rects) {
                for (ReferenceCorner corner : ReferenceCorner.values()) {
                    float[] s = corner.toStored(rect, w, h);
                    assertEquals(corner, ReferenceCorner.of(s[0], s[1], s[2], s[3]));
                    float[] back = VisibleSignatureCoordinator.resolve(s[0], s[1], s[2], s[3], new PageInfo(w, h));
                    assertArrayEquals(corner + " " + w + "x" + h, rect, back, EPS);
                    assertTrue(back[0] >= 0f && back[1] >= 0f && back[2] <= w && back[3] <= h);
                }
            }
        }
    }

    @Test
    public void zeroFarMarginIsStoredAsTheSmallestNegativeValue() {
        for (float edge : new float[] { 600f, 599.995f, 600.01f }) {
            float[] s = ReferenceCorner.UR.toStored(new float[] { 450f, 740f, edge, 800f }, 600f, 800f);
            assertEquals(Float.floatToRawIntBits(-Float.MIN_VALUE), Float.floatToRawIntBits(s[2]));
            assertEquals(Float.floatToRawIntBits(-Float.MIN_VALUE), Float.floatToRawIntBits(s[3]));
        }
        assertEquals(-Float.MIN_VALUE, Float.parseFloat(Float.toString(-Float.MIN_VALUE)), 0f);
    }

    @Test
    public void mixedSignsAreLegacyInputShownAsLowerLeft() {
        assertEquals(ReferenceCorner.LL, ReferenceCorner.of(50f, 30f, -20f, 90f));
        assertEquals(ReferenceCorner.LL, ReferenceCorner.of(-170f, 30f, -20f, -90f));
        assertEquals(ReferenceCorner.LL, ReferenceCorner.of(-150f, 30f, -0.0f, 90f));
    }
}
