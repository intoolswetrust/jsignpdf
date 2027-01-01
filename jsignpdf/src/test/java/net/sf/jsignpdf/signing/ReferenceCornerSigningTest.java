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
import net.sf.jsignpdf.fx.viewmodel.ReferenceCorner;
import net.sf.jsignpdf.signing.validation.PdfSignatureValidator.ValidationResult;

/**
 * Signs with coordinates stored for the right-hand reference corners: LR with margins, UR flush with both edges.
 */
@RunWith(Parameterized.class)
public class ReferenceCornerSigningTest extends SigningTestBase {

    private final String engine;
    private final ReferenceCorner corner;
    private final PDRectangle size;
    private final int rotation;

    public ReferenceCornerSigningTest(String engine, ReferenceCorner corner, String name, PDRectangle size,
            int rotation) {
        this.engine = engine;
        this.corner = corner;
        this.size = size;
        this.rotation = rotation;
    }

    @Parameters(name = "{0} {1} {2} rotate={4}")
    public static Collection<Object[]> parameters() {
        List<Object[]> result = new ArrayList<>();
        for (String engine : new String[] { "openpdf", "dss" }) {
            for (ReferenceCorner corner : new ReferenceCorner[] { ReferenceCorner.LR, ReferenceCorner.UR }) {
                for (int rotation : new int[] { 0, 90, 180, 270 }) {
                    result.add(new Object[] { engine, corner, "A4", PDRectangle.A4, rotation });
                    result.add(new Object[] { engine, corner, "A4 landscape", landscape(PDRectangle.A4), rotation });
                    result.add(new Object[] { engine, corner, "A3", PDRectangle.A3, rotation });
                    result.add(new Object[] { engine, corner, "A3 landscape", landscape(PDRectangle.A3), rotation });
                }
            }
        }
        return result;
    }

    @Test
    public void signatureKeepsItsMarginsFromTheCorner() throws Exception {
        BasicSignerOptions options = createDefaultOptions();
        writePdf(new File(options.getInFile()));
        options.setEngine(engine);
        options.setVisible(true);
        options.setPage(1);

        boolean quarterTurn = rotation % 180 != 0;
        float w = quarterTurn ? size.getHeight() : size.getWidth();
        float h = quarterTurn ? size.getWidth() : size.getHeight();
        float[] rect = corner == ReferenceCorner.LR ? new float[] { w - 170f, 30f, w - 20f, 90f }
                : new float[] { w - 150f, h - 60f, w, h };
        float[] stored = corner.toStored(rect, w, h);
        options.setPositionLLX(stored[0]);
        options.setPositionLLY(stored[1]);
        options.setPositionURX(stored[2]);
        options.setPositionURY(stored[3]);

        ValidationResult result = signAndValidate(options);
        assertTrue(result.signatureValid);

        float[] a = toUnrotated(rect[0], rect[1]);
        float[] b = toUnrotated(rect[2], rect[3]);
        assertEquals("llx", Math.min(a[0], b[0]), Math.min(result.rectLLX, result.rectURX), 1f);
        assertEquals("lly", Math.min(a[1], b[1]), Math.min(result.rectLLY, result.rectURY), 1f);
        assertEquals("urx", Math.max(a[0], b[0]), Math.max(result.rectLLX, result.rectURX), 1f);
        assertEquals("ury", Math.max(a[1], b[1]), Math.max(result.rectLLY, result.rectURY), 1f);
    }

    private float[] toUnrotated(float u, float v) {
        return switch (rotation) {
            case 90 -> new float[] { size.getWidth() - v, u };
            case 180 -> new float[] { size.getWidth() - u, size.getHeight() - v };
            case 270 -> new float[] { v, size.getHeight() - u };
            default -> new float[] { u, v };
        };
    }

    private static PDRectangle landscape(PDRectangle portrait) {
        return new PDRectangle(portrait.getHeight(), portrait.getWidth());
    }

    private void writePdf(File target) throws Exception {
        try (PDDocument doc = new PDDocument()) {
            doc.getDocument().setVersion(1.7f);
            PDPage page = new PDPage(size);
            page.getCOSObject().setInt(COSName.ROTATE, rotation);
            doc.addPage(page);
            doc.save(target);
        }
    }
}
