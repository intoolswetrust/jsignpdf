package net.sf.jsignpdf.fx.viewmodel;

import net.sf.jsignpdf.utils.SignaturePositionUtils;

/**
 * Page corner the visible signature keeps its margins from. The corner is not stored on its own: coordinates measured
 * from the right or top edge are negative, see {@link SignaturePositionUtils#resolve(float, float)}.
 */
public enum ReferenceCorner {

    LL(false, false),
    LR(true, false),
    UL(false, true),
    UR(true, true);

    /**
     * Stored form of a zero margin from the right or top edge; a plain zero means the left or bottom edge.
     */
    static final float ZERO_FAR_MARGIN = -Float.MIN_VALUE;

    /**
     * Margins from the right or top edge below this value (in PDF points) are stored as zero.
     */
    static final float SNAP = 0.01f;

    private final boolean right;
    private final boolean top;

    ReferenceCorner(boolean right, boolean top) {
        this.right = right;
        this.top = top;
    }

    /**
     * Converts an absolute rectangle to the coordinates stored for this corner.
     *
     * @param rect absolute {@code {LLX, LLY, URX, URY}}
     * @param pageWidth width of the page as displayed
     * @param pageHeight height of the page as displayed
     * @return coordinates that resolve to the same rectangle on that page, never outside of it
     */
    public float[] toStored(float[] rect, float pageWidth, float pageHeight) {
        return new float[] { toStored(rect[0], pageWidth, right), toStored(rect[1], pageHeight, top),
                toStored(rect[2], pageWidth, right), toStored(rect[3], pageHeight, top) };
    }

    /**
     * Returns the distances of an absolute rectangle from this corner.
     *
     * @return {@code {horizontal, vertical}} margins
     */
    public float[] margins(float[] rect, float pageWidth, float pageHeight) {
        return new float[] { right ? pageWidth - rect[2] : rect[0], top ? pageHeight - rect[3] : rect[1] };
    }

    /**
     * Derives the corner from stored coordinates. Mixed signs on an axis do not describe a corner and give {@link #LL}.
     */
    public static ReferenceCorner of(float llx, float lly, float urx, float ury) {
        final boolean right = llx < 0;
        final boolean top = lly < 0;
        if (right != urx < 0 || top != ury < 0) {
            return LL;
        }
        if (top) {
            return right ? UR : UL;
        }
        return right ? LR : LL;
    }

    private static float toStored(float position, float pageSize, boolean fromFarEdge) {
        final float clamped = Math.max(0f, Math.min(position, pageSize));
        if (!fromFarEdge) {
            return clamped;
        }
        final float margin = pageSize - clamped;
        return margin < SNAP ? ZERO_FAR_MARGIN : -margin;
    }
}
