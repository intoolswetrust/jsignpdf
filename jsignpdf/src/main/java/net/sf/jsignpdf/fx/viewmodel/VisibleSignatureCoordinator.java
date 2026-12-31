package net.sf.jsignpdf.fx.viewmodel;

import net.sf.jsignpdf.Constants;
import net.sf.jsignpdf.types.PageInfo;
import net.sf.jsignpdf.utils.SignaturePositionUtils;

/**
 * Static helpers for moving the visible-signature rectangle between the placement overlay (relative page coords in
 * {@link SignaturePlacementViewModel}) and the signing configuration (PDF coords in {@link SigningOptionsViewModel}).
 * <p>
 * The callers in {@code MainWindowController} need to do this sync at several moments (window close, signing, save
 * preset, load preset). Centralising it here avoids three-way drift and makes the coordinate conversion easy to test
 * without a real PDF document.
 */
public final class VisibleSignatureCoordinator {

    private static final float EDGE_TOLERANCE = 0.01f;

    private VisibleSignatureCoordinator() {
    }

    /**
     * Captures the placement rectangle as PDF coordinates, measured from the placement's reference corner, and stores
     * them on the signing view model, along with {@code visible=true} and the active page number. No-op if no rectangle
     * is placed.
     *
     * @param placementVM source of the rectangle (in relative 0..1 coords of the page's visible area)
     * @param signingVM target view model receiving PDF coords + visibility flag
     * @param page the current (1-based) page number the signature is placed on
     * @param pageInfo size and visible area of that page
     */
    public static void pushPlacementToSigning(SignaturePlacementViewModel placementVM,
                                              SigningOptionsViewModel signingVM,
                                              int page, PageInfo pageInfo) {
        if (!placementVM.isPlaced()) {
            return;
        }
        signingVM.visibleProperty().set(true);
        signingVM.pageProperty().set(page);
        float[] coords = placementVM.getReferenceCorner().toStored(placementVM.toPdfCoordinates(pageInfo),
                pageInfo.getWidth(), pageInfo.getHeight());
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
     * has to place the rectangle themselves. Negative coordinates are resolved against the page size, as the signing
     * engines do, and the signing VM keeps them as they are. Chosen coordinates also select the reference corner, even
     * when they do not fit the page.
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
        if (!isDefaultPosition(llx, lly, urx, ury)) {
            placementVM.setReferenceCorner(ReferenceCorner.of(llx, lly, urx, ury));
        }
        if (!hasUsablePosition(llx, lly, urx, ury, pageInfo)) {
            return false;
        }
        float[] r = resolve(llx, lly, urx, ury, pageInfo);
        placementVM.fromPdfCoordinates(r[0], r[1], r[2], r[3], pageInfo);
        return true;
    }

    /**
     * Decides whether the given PDF coordinates are a position worth restoring on screen, i.e. a rectangle with
     * positive dimensions that sits inside the page's visible area once negative coordinates are resolved.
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
     * @param pageInfo size and visible area of the target page
     * @return true when the rectangle can be shown as-is
     */
    public static boolean hasUsablePosition(float llx, float lly, float urx, float ury, PageInfo pageInfo) {
        if (isDefaultPosition(llx, lly, urx, ury)) {
            return false;
        }
        float[] r = resolve(llx, lly, urx, ury, pageInfo);
        float visibleRight = pageInfo.getVisibleX() + pageInfo.getVisibleWidth();
        float visibleTop = pageInfo.getVisibleY() + pageInfo.getVisibleHeight();
        return r[2] - r[0] > 1f && r[3] - r[1] > 1f
                && r[0] >= pageInfo.getVisibleX() - EDGE_TOLERANCE && r[1] >= pageInfo.getVisibleY() - EDGE_TOLERANCE
                && r[2] <= visibleRight + EDGE_TOLERANCE && r[3] <= visibleTop + EDGE_TOLERANCE;
    }

    /**
     * Tells whether the coordinates are the untouched default rectangle, i.e. no position was chosen yet.
     */
    public static boolean isDefaultPosition(float llx, float lly, float urx, float ury) {
        return llx == Constants.DEFVAL_LLX && lly == Constants.DEFVAL_LLY
                && urx == Constants.DEFVAL_URX && ury == Constants.DEFVAL_URY;
    }

    /**
     * Resolves stored coordinates to the absolute rectangle on the given page.
     */
    public static float[] resolve(float llx, float lly, float urx, float ury, PageInfo pageInfo) {
        return new float[] { SignaturePositionUtils.resolve(llx, pageInfo.getWidth()),
                SignaturePositionUtils.resolve(lly, pageInfo.getHeight()),
                SignaturePositionUtils.resolve(urx, pageInfo.getWidth()),
                SignaturePositionUtils.resolve(ury, pageInfo.getHeight()) };
    }
}
