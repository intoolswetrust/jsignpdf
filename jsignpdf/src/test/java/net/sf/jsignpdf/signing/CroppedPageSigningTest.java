package net.sf.jsignpdf.signing;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.Parameterized;
import org.junit.runners.Parameterized.Parameters;

import net.sf.jsignpdf.BasicSignerOptions;
import net.sf.jsignpdf.PdfExtraInfo;
import net.sf.jsignpdf.fx.viewmodel.SignaturePlacementViewModel;
import net.sf.jsignpdf.signing.validation.PdfSignatureValidator.ValidationResult;
import net.sf.jsignpdf.types.PageInfo;

/**
 * Places a rectangle on the preview of a cropped page the way the GUI does - relative to the visible crop box - and
 * checks that both engines sign it where it was drawn, for every {@code /Rotate} value.
 */
@RunWith(Parameterized.class)
public class CroppedPageSigningTest extends SigningTestBase {

    private static final float W = PDRectangle.LETTER.getWidth();
    private static final float H = PDRectangle.LETTER.getHeight();
    private static final PDRectangle CROP = new PDRectangle(50f, 60f, 450f, 640f);

    private final String engine;
    private final int rotation;

    public CroppedPageSigningTest(String engine, int rotation) {
        this.engine = engine;
        this.rotation = rotation;
    }

    @Parameters(name = "{0} rotate={1}")
    public static Collection<Object[]> parameters() {
        List<Object[]> result = new ArrayList<>();
        for (String engine : new String[] { "openpdf", "dss" }) {
            for (int rotation : new int[] { 0, 90, 180, 270 }) {
                result.add(new Object[] { engine, rotation });
            }
        }
        return result;
    }

    @Test
    public void signatureLandsWhereItWasDrawnOnThePreview() throws Exception {
        BasicSignerOptions options = createDefaultOptions();
        writeCroppedPdf(new File(options.getInFile()));
        options.setEngine(engine);
        options.setVisible(true);
        options.setPage(1);

        PageInfo pageInfo = new PdfExtraInfo(options).getPageInfo(1);
        assertNotNull(pageInfo);
        SignaturePlacementViewModel placement = new SignaturePlacementViewModel();
        placement.setRelX(0.5);
        placement.setRelY(0.5);
        placement.setRelWidth(0.25);
        placement.setRelHeight(0.1);
        placement.setPlaced(true);
        float[] coords = placement.toPdfCoordinates(pageInfo);
        options.setPositionLLX(coords[0]);
        options.setPositionLLY(coords[1]);
        options.setPositionURX(coords[2]);
        options.setPositionURY(coords[3]);

        ValidationResult result = signAndValidate(options);
        assertTrue(result.signatureValid);

        // The visible box as displayed, from the crop box corners, independent of PdfExtraInfo.
        float[] c1 = toDisplayed(CROP.getLowerLeftX(), CROP.getLowerLeftY());
        float[] c2 = toDisplayed(CROP.getUpperRightX(), CROP.getUpperRightY());
        float left = Math.min(c1[0], c2[0]);
        float top = Math.max(c1[1], c2[1]);
        float visibleWidth = Math.abs(c2[0] - c1[0]);
        float visibleHeight = Math.abs(c2[1] - c1[1]);
        float[] a = toUnrotated(left + 0.5f * visibleWidth, top - 0.5f * visibleHeight);
        float[] b = toUnrotated(left + 0.75f * visibleWidth, top - 0.6f * visibleHeight);

        assertEquals("llx", Math.min(a[0], b[0]), Math.min(result.rectLLX, result.rectURX), 1f);
        assertEquals("lly", Math.min(a[1], b[1]), Math.min(result.rectLLY, result.rectURY), 1f);
        assertEquals("urx", Math.max(a[0], b[0]), Math.max(result.rectLLX, result.rectURX), 1f);
        assertEquals("ury", Math.max(a[1], b[1]), Math.max(result.rectLLY, result.rectURY), 1f);
    }

    private float[] toDisplayed(float x, float y) {
        return switch (rotation) {
            case 90 -> new float[] { y, W - x };
            case 180 -> new float[] { W - x, H - y };
            case 270 -> new float[] { H - y, x };
            default -> new float[] { x, y };
        };
    }

    private float[] toUnrotated(float u, float v) {
        return switch (rotation) {
            case 90 -> new float[] { W - v, u };
            case 180 -> new float[] { W - u, H - v };
            case 270 -> new float[] { v, H - u };
            default -> new float[] { u, v };
        };
    }

    private void writeCroppedPdf(File target) throws Exception {
        try (PDDocument doc = new PDDocument()) {
            doc.getDocument().setVersion(1.7f);
            PDPage page = new PDPage(PDRectangle.LETTER);
            page.setCropBox(CROP);
            page.getCOSObject().setInt(COSName.ROTATE, rotation);
            doc.addPage(page);
            doc.save(target);
        }
    }
}
