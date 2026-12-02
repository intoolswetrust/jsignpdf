package net.sf.jsignpdf.signing;

import static org.junit.Assert.assertEquals;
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
import net.sf.jsignpdf.signing.validation.PdfSignatureValidator.ValidationResult;

/**
 * Places a visible signature 20 pt from the right and 30 pt from the bottom of the page as displayed, on pages with
 * every {@code /Rotate} value, with both engines and both coordinate forms (absolute and edge-relative).
 */
@RunWith(Parameterized.class)
public class RotatedPageSigningTest extends SigningTestBase {

    private static final float W = PDRectangle.LETTER.getWidth();
    private static final float H = PDRectangle.LETTER.getHeight();

    private final String engine;
    private final int rotation;
    private final boolean edgeRelative;

    public RotatedPageSigningTest(String engine, int rotation, boolean edgeRelative) {
        this.engine = engine;
        this.rotation = rotation;
        this.edgeRelative = edgeRelative;
    }

    @Parameters(name = "{0} rotate={1} edgeRelative={2}")
    public static Collection<Object[]> parameters() {
        List<Object[]> result = new ArrayList<>();
        for (String engine : new String[] { "openpdf", "dss" }) {
            for (int rotation : new int[] { 0, 90, 180, 270, -90, 450 }) {
                result.add(new Object[] { engine, rotation, false });
                result.add(new Object[] { engine, rotation, true });
            }
        }
        return result;
    }

    @Test
    public void signatureLandsInTheDisplayedLowerRightCorner() throws Exception {
        BasicSignerOptions options = createDefaultOptions();
        writeRotatedPdf(new File(options.getInFile()));
        options.setEngine(engine);
        options.setVisible(true);
        options.setPage(1);

        int rot = ((rotation % 360) + 360) % 360;
        float displayWidth = rot == 90 || rot == 270 ? H : W;
        float u1 = displayWidth - 170f;
        float u2 = displayWidth - 20f;
        float v1 = 30f;
        float v2 = 90f;
        if (edgeRelative) {
            options.setPositionLLX(-170f);
            options.setPositionURX(-20f);
        } else {
            options.setPositionLLX(u1);
            options.setPositionURX(u2);
        }
        options.setPositionLLY(v1);
        options.setPositionURY(v2);

        ValidationResult result = signAndValidate(options);
        assertTrue(result.signatureValid);

        float[] a = toUnrotated(rot, u1, v1);
        float[] b = toUnrotated(rot, u2, v2);
        assertEquals("llx", Math.min(a[0], b[0]), Math.min(result.rectLLX, result.rectURX), 1f);
        assertEquals("lly", Math.min(a[1], b[1]), Math.min(result.rectLLY, result.rectURY), 1f);
        assertEquals("urx", Math.max(a[0], b[0]), Math.max(result.rectLLX, result.rectURX), 1f);
        assertEquals("ury", Math.max(a[1], b[1]), Math.max(result.rectLLY, result.rectURY), 1f);
    }

    private static float[] toUnrotated(int rot, float u, float v) {
        return switch (rot) {
            case 90 -> new float[] { W - v, u };
            case 180 -> new float[] { W - u, H - v };
            case 270 -> new float[] { v, H - u };
            default -> new float[] { u, v };
        };
    }

    private void writeRotatedPdf(File target) throws Exception {
        try (PDDocument doc = new PDDocument()) {
            doc.getDocument().setVersion(1.7f);
            PDPage page = new PDPage(PDRectangle.LETTER);
            page.getCOSObject().setInt(COSName.ROTATE, rotation);
            doc.addPage(page);
            doc.save(target);
        }
    }
}
