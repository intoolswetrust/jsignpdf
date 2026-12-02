package net.sf.jsignpdf.fx.viewmodel;

import net.sf.jsignpdf.Constants;
import net.sf.jsignpdf.types.PageInfo;

/**
 * Static helpers for moving the visible-signature rectangle between the placement overlay (relative page coords in
 * {@link SignaturePlacementViewModel}) and the signing configuration (PDF coords in {@link SigningOptionsViewModel}).
 * <p>
 * The callers in {@code MainWindowController} need to do this sync at several moments (window close, signing, save
 * preset, load preset). Centralising it here avoids three-way drift and makes the coordinate conversion easy to test
 * without a real PDF document.
 */
public final class VisibleSignatureCoordinator {

    private VisibleSignatureCoordinator() {
    }

    /**
     * Captures the placement rectangle as PDF coordinates and stores them on the signing view model, along with
     * {@code visible=true} and the active page number. No-op if no rectangle is placed.
     *
     * @param placementVM source of the rectangle (in relative 0..1 page coords)
     * @param signingVM target view model receiving PDF coords + visibility flag
     * @param page the current (1-based) page number the signature is placed on
     * @param pageWidth width of that page in PDF units
     * @param pageHeight height of that page in PDF units
     */
    public static void pushPlacementToSigning(SignaturePlacementViewModel placementVM,
                                              SigningOptionsViewModel signingVM,
                                              int page, float pageWidth, float pageHeight) {
        pushPlacementToSigning(placementVM, signingVM, page, new PageInfo(pageWidth, pageHeight));
    }

    /**
     * Same as {@link #pushPlacementToSigning(SignaturePlacementViewModel, SigningOptionsViewModel, int, float, float)}
     * for a page whose visible area may be smaller than the page.
     */
    public static void pushPlacementToSigning(SignaturePlacementViewModel placementVM,
                                              SigningOptionsViewModel signingVM,
                                              int page, PageInfo pageInfo) {
        if (!placementVM.isPlaced()) {
            return;
        }
        signingVM.visibleProperty().set(true);
        signingVM.pageProperty().set(page);
        float[] coords = placementVM.toPdfCoordinates(pageInfo);
        signingVM.positionLLXProperty().set(coords[0]);
        signingVM.positionLLYProperty().set(coords[1]);
        signingVM.positionURXProperty().set(coords[2]);
        signingVM.positionURYProperty().set(coords[3]);
    }

    /**
     * Applies the signing view model's PDF coordinates to the placement overlay (converting to relative page coords).
     * Intended for "preset just loaded — move the rectangle to match" flows; unlike
     * {@code MainWindowController#autoPlaceVisibleSignature()}, this always replaces the existing placement rather than
     * bailing out when one is already present.
     * <p>
     * No-op if the signing VM has {@code visible=false} or {@link #hasUsablePosition} rejects the coordinates. The
     * latter guard means callers can pass stale default coordinates without corrupting the placement — the user just
     * has to place the rectangle themselves.
     *
     * @return true when the placement was updated
     */
    public static boolean pushSigningToPlacement(SigningOptionsViewModel signingVM,
                                                 SignaturePlacementViewModel placementVM,
                                                 float pageWidth, float pageHeight) {
        return pushSigningToPlacement(signingVM, placementVM, new PageInfo(pageWidth, pageHeight));
    }

    /**
     * Same as {@link #pushSigningToPlacement(SigningOptionsViewModel, SignaturePlacementViewModel, float, float)} for a
     * page whose visible area may be smaller than the page. Negative coordinates are resolved against the page size,
     * as the signing engines do.
     *
     * @return true when the placement was updated
     */
    public static boolean pushSigningToPlacement(SigningOptionsViewModel signingVM,
                                                 SignaturePlacementViewModel placementVM,
                                                 PageInfo pageInfo) {
        if (!signingVM.visibleProperty().get()) {
            return false;
        }
        float llx = signingVM.positionLLXProperty().get();
        float lly = signingVM.positionLLYProperty().get();
        float urx = signingVM.positionURXProperty().get();
        float ury = signingVM.positionURYProperty().get();
        if (!hasUsablePosition(llx, lly, urx, ury, pageInfo)) {
            return false;
        }
        float[] r = resolve(llx, lly, urx, ury, pageInfo);
        placementVM.fromPdfCoordinates(r[0], r[1], r[2], r[3], pageInfo);
        return true;
    }

    /**
     * Decides whether the given PDF coordinates are a position worth restoring on screen, i.e. a rectangle with
     * positive dimensions that sits inside the page.
     * <p>
     * The untouched default rectangle ({@code DEFVAL_LLX..DEFVAL_URY}) is rejected even though it technically fits:
     * it is what a fresh profile starts with, and what selecting an existing signature field writes back, so it means
     * "no position chosen yet" rather than "put a 100×100 box in the lower-left corner". Callers fall back to their
     * own default placement instead.
     *
     * @param llx lower-left X in PDF points
     * @param lly lower-left Y in PDF points
     * @param urx upper-right X in PDF points
     * @param ury upper-right Y in PDF points
     * @param pageWidth width of the target page in PDF units
     * @param pageHeight height of the target page in PDF units
     * @return true when the rectangle can be shown as-is
     */
    public static boolean hasUsablePosition(float llx, float lly, float urx, float ury,
                                            float pageWidth, float pageHeight) {
        return hasUsablePosition(llx, lly, urx, ury, new PageInfo(pageWidth, pageHeight));
    }

    /**
     * Same as {@link #hasUsablePosition(float, float, float, float, float, float)}, with negative coordinates resolved
     * against the page size first and the rectangle required to fit the page's visible area.
     */
    public static boolean hasUsablePosition(float llx, float lly, float urx, float ury, PageInfo pageInfo) {
        if (llx == Constants.DEFVAL_LLX && lly == Constants.DEFVAL_LLY
                && urx == Constants.DEFVAL_URX && ury == Constants.DEFVAL_URY) {
            return false;
        }
        float[] r = resolve(llx, lly, urx, ury, pageInfo);
        float visibleRight = pageInfo.getVisibleX() + pageInfo.getVisibleWidth();
        float visibleTop = pageInfo.getVisibleY() + pageInfo.getVisibleHeight();
        return r[2] - r[0] > 1f && r[3] - r[1] > 1f
                && r[0] >= pageInfo.getVisibleX() && r[1] >= pageInfo.getVisibleY()
                && r[2] <= visibleRight && r[3] <= visibleTop;
    }

    /**
     * Resolves stored coordinates the way the signing engines do: a negative value is measured from the right (X) or
     * top (Y) edge of the page.
     *
     * @return {@code {llx, lly, urx, ury}} in absolute PDF coordinates
     */
    public static float[] resolve(float llx, float lly, float urx, float ury, PageInfo pageInfo) {
        return new float[] { resolve(llx, pageInfo.getWidth()), resolve(lly, pageInfo.getHeight()),
                resolve(urx, pageInfo.getWidth()), resolve(ury, pageInfo.getHeight()) };
    }

    private static float resolve(float value, float base) {
        return value >= 0 ? value : base + value;
    }
}
