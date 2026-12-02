package net.sf.jsignpdf.utils;

/**
 * Visible signature geometry shared by the signing engines and the GUI, so that both place a rectangle the same way.
 */
public final class SignaturePositionUtils {

    private SignaturePositionUtils() {
    }

    /**
     * Resolves a configured signature coordinate: a negative value is measured from the right (X) or top (Y) edge.
     *
     * @param position configured coordinate
     * @param pageSize width (for X) or height (for Y) of the page as displayed
     * @return absolute coordinate
     */
    public static float resolve(float position, float pageSize) {
        return position >= 0 ? position : pageSize + position;
    }

    /**
     * Normalizes a page {@code /Rotate} value to 0, 90, 180 or 270. Values that are not a multiple of 90 are invalid
     * and treated as 0.
     */
    public static int normalizeRotation(int rotation) {
        final int rot = ((rotation % 360) + 360) % 360;
        return rot % 90 == 0 ? rot : 0;
    }

    /**
     * Returns the size of the page as displayed: width and height swap for a quarter turn.
     *
     * @return {@code {width, height}}
     */
    public static float[] displayedSize(float width, float height, int rotation) {
        final int rot = normalizeRotation(rotation);
        return rot == 90 || rot == 270 ? new float[] { height, width } : new float[] { width, height };
    }
}
