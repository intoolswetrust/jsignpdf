package net.sf.jsignpdf.utils;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class SignaturePositionUtilsTest {

    @Test
    public void resolveMeasuresNegativeValuesFromTheFarEdge() {
        assertEquals(30f, SignaturePositionUtils.resolve(30f, 600f), 0f);
        assertEquals(0f, SignaturePositionUtils.resolve(0f, 600f), 0f);
        assertEquals(580f, SignaturePositionUtils.resolve(-20f, 600f), 0f);
        assertEquals(600f, SignaturePositionUtils.resolve(-Float.MIN_VALUE, 600f), 0f);
    }

    @Test
    public void normalizeRotation() {
        assertEquals(0, SignaturePositionUtils.normalizeRotation(0));
        assertEquals(90, SignaturePositionUtils.normalizeRotation(450));
        assertEquals(270, SignaturePositionUtils.normalizeRotation(-90));
        assertEquals(180, SignaturePositionUtils.normalizeRotation(-180));
        assertEquals(0, SignaturePositionUtils.normalizeRotation(45));
    }

    @Test
    public void displayedSizeSwapsForQuarterTurns() {
        assertArrayEquals(new float[] { 600f, 800f }, SignaturePositionUtils.displayedSize(600f, 800f, 180), 0f);
        assertArrayEquals(new float[] { 800f, 600f }, SignaturePositionUtils.displayedSize(600f, 800f, 90), 0f);
        assertArrayEquals(new float[] { 800f, 600f }, SignaturePositionUtils.displayedSize(600f, 800f, -90), 0f);
        assertArrayEquals(new float[] { 600f, 800f }, SignaturePositionUtils.displayedSize(600f, 800f, 45), 0f);
    }
}
