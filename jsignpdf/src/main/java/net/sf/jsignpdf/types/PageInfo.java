package net.sf.jsignpdf.types;

/**
 * PDF page info: the page size as displayed (rotation applied) and the visible area within it.
 * <p>
 * The visible area is the crop box, which is what viewers - and the preview - show. Its coordinates are in the
 * displayed page's space, bottom-left origin, PDF points. Without a crop box it covers the whole page.
 *
 * @author Josef Cacek
 */
public class PageInfo {

    private final float width;
    private final float height;
    private final float visibleX;
    private final float visibleY;
    private final float visibleWidth;
    private final float visibleHeight;

    public PageInfo(float width, float height) {
        this(width, height, 0f, 0f, width, height);
    }

    public PageInfo(float width, float height, float visibleX, float visibleY, float visibleWidth,
            float visibleHeight) {
        this.width = width;
        this.height = height;
        this.visibleX = visibleX;
        this.visibleY = visibleY;
        this.visibleWidth = visibleWidth;
        this.visibleHeight = visibleHeight;
    }

    public float getWidth() {
        return width;
    }

    public float getHeight() {
        return height;
    }

    /**
     * Tells whether only a part of the page is visible. Differences under 0.01 pt are ignored.
     */
    public boolean isCropped() {
        return visibleX > 0.01f || visibleY > 0.01f || width - visibleWidth > 0.01f || height - visibleHeight > 0.01f;
    }

    public float getVisibleX() {
        return visibleX;
    }

    public float getVisibleY() {
        return visibleY;
    }

    public float getVisibleWidth() {
        return visibleWidth;
    }

    public float getVisibleHeight() {
        return visibleHeight;
    }
}
