package net.sf.jsignpdf.fx.viewmodel;

import javafx.beans.property.BooleanProperty;
import javafx.beans.property.DoubleProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.beans.property.SimpleDoubleProperty;
import net.sf.jsignpdf.types.PageInfo;

/**
 * ViewModel for the signature placement rectangle on the PDF preview.
 * Coordinates are relative (0.0 to 1.0) to the rendered page image.
 * Conversion to PDF coordinates (LLX, LLY, URX, URY) is done during signing.
 */
public class SignaturePlacementViewModel {

    private final BooleanProperty placementMode = new SimpleBooleanProperty(false);
    private final BooleanProperty placed = new SimpleBooleanProperty(false);

    // Relative coordinates (0.0 - 1.0) on the image
    private final DoubleProperty relX = new SimpleDoubleProperty(0);
    private final DoubleProperty relY = new SimpleDoubleProperty(0);
    private final DoubleProperty relWidth = new SimpleDoubleProperty(0.15);
    private final DoubleProperty relHeight = new SimpleDoubleProperty(0.08);

    // --- Placement mode ---
    public BooleanProperty placementModeProperty() { return placementMode; }
    public boolean isPlacementMode() { return placementMode.get(); }
    public void setPlacementMode(boolean mode) { placementMode.set(mode); }

    // --- Placed ---
    public BooleanProperty placedProperty() { return placed; }
    public boolean isPlaced() { return placed.get(); }
    public void setPlaced(boolean p) { placed.set(p); }

    // --- Relative coordinates ---
    public DoubleProperty relXProperty() { return relX; }
    public double getRelX() { return relX.get(); }
    public void setRelX(double v) {
        double clamped = clamp(v, 0, 1);
        relX.set(clamped);
        // Re-clamp width so relX + relWidth never exceeds 1.0
        double maxW = 1 - clamped;
        if (relWidth.get() > maxW) {
            relWidth.set(Math.max(0.02, maxW));
        }
    }

    public DoubleProperty relYProperty() { return relY; }
    public double getRelY() { return relY.get(); }
    public void setRelY(double v) {
        double clamped = clamp(v, 0, 1);
        relY.set(clamped);
        // Re-clamp height so relY + relHeight never exceeds 1.0
        double maxH = 1 - clamped;
        if (relHeight.get() > maxH) {
            relHeight.set(Math.max(0.02, maxH));
        }
    }

    public DoubleProperty relWidthProperty() { return relWidth; }
    public double getRelWidth() { return relWidth.get(); }
    public void setRelWidth(double v) { relWidth.set(Math.max(0.02, Math.min(v, 1 - getRelX()))); }

    public DoubleProperty relHeightProperty() { return relHeight; }
    public double getRelHeight() { return relHeight.get(); }
    public void setRelHeight(double v) { relHeight.set(Math.max(0.02, Math.min(v, 1 - getRelY()))); }

    /**
     * Convert relative image coordinates to PDF coordinates.
     * PDF origin is bottom-left; image origin is top-left.
     *
     * @param pageWidth  PDF page width in points
     * @param pageHeight PDF page height in points
     * @return float[4] = {LLX, LLY, URX, URY}
     */
    public float[] toPdfCoordinates(float pageWidth, float pageHeight) {
        return toPdfCoordinates(new PageInfo(pageWidth, pageHeight));
    }

    /**
     * Convert relative image coordinates to PDF coordinates. The image shows the page's visible area.
     *
     * @param page the displayed page and its visible area
     * @return float[4] = {LLX, LLY, URX, URY}
     */
    public float[] toPdfCoordinates(PageInfo page) {
        double x = page.getVisibleX();
        double w = page.getVisibleWidth();
        double top = page.getVisibleY() + page.getVisibleHeight();
        double h = page.getVisibleHeight();
        float llx = (float) (x + getRelX() * w);
        float urx = (float) (x + (getRelX() + getRelWidth()) * w);
        float ury = (float) (top - getRelY() * h);
        float lly = (float) (top - (getRelY() + getRelHeight()) * h);
        return new float[]{llx, lly, urx, ury};
    }

    /**
     * Set relative image coordinates from PDF coordinates.
     * PDF origin is bottom-left; image origin is top-left.
     *
     * @param llx lower-left X in PDF points
     * @param lly lower-left Y in PDF points
     * @param urx upper-right X in PDF points
     * @param ury upper-right Y in PDF points
     * @param pageWidth  PDF page width in points
     * @param pageHeight PDF page height in points
     */
    public void fromPdfCoordinates(float llx, float lly, float urx, float ury,
                                   float pageWidth, float pageHeight) {
        fromPdfCoordinates(llx, lly, urx, ury, new PageInfo(pageWidth, pageHeight));
    }

    /**
     * Set relative image coordinates from PDF coordinates. The image shows the page's visible area.
     */
    public void fromPdfCoordinates(float llx, float lly, float urx, float ury, PageInfo page) {
        double w = page.getVisibleWidth();
        double h = page.getVisibleHeight();
        double top = page.getVisibleY() + h;
        setRelX((llx - page.getVisibleX()) / w);
        setRelY((top - ury) / h);
        setRelWidth((urx - llx) / w);
        setRelHeight((ury - lly) / h);
        setPlaced(true);
    }

    public void reset() {
        placementMode.set(false);
        placed.set(false);
        relX.set(0);
        relY.set(0);
        relWidth.set(0.15);
        relHeight.set(0.08);
    }

    private static double clamp(double value, double min, double max) {
        return Math.max(min, Math.min(max, value));
    }
}
