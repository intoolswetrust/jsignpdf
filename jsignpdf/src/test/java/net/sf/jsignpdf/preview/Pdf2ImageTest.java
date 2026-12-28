package net.sf.jsignpdf.preview;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;

import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.File;

import net.sf.jsignpdf.BasicSignerOptions;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class Pdf2ImageTest {

    private static final float WIDTH = 200;
    private static final float HEIGHT = 100;

    @Rule
    public TemporaryFolder tmp = new TemporaryFolder();

    private Pdf2Image pdf2Image;

    @Before
    public void setUp() throws Exception {
        File pdf = tmp.newFile("two-pages.pdf");
        try (PDDocument document = new PDDocument()) {
            document.addPage(new PDPage(PDRectangle.A4));
            PDPage page = new PDPage(new PDRectangle(WIDTH, HEIGHT));
            document.addPage(page);
            try (PDPageContentStream content = new PDPageContentStream(document, page)) {
                content.setNonStrokingColor(Color.RED);
                content.addRect(0, 0, WIDTH / 2, HEIGHT);
                content.fill();
            }
            document.save(pdf);
        }
        BasicSignerOptions options = new BasicSignerOptions();
        options.setInFile(pdf.getAbsolutePath());
        pdf2Image = new Pdf2Image(options);
    }

    @Test
    public void openPdfRendererDrawsRequestedPage() {
        assertSecondPage(pdf2Image.getImageUsingOpenPdfRenderer(2));
    }

    @Test
    public void pdfBoxDrawsRequestedPage() {
        assertSecondPage(pdf2Image.getImageUsingPdfBox(2));
    }

    private void assertSecondPage(BufferedImage image) {
        assertNotNull(image);
        double scale = pdf2Image.getLastRenderDpi() / PreviewRenderSettings.PDF_POINTS_PER_INCH;
        assertEquals(WIDTH * scale, image.getWidth(), 1);
        assertEquals(HEIGHT * scale, image.getHeight(), 1);
        assertEquals(Color.RED.getRGB(), image.getRGB(image.getWidth() / 4, image.getHeight() / 2));
        assertEquals(Color.WHITE.getRGB(), image.getRGB(image.getWidth() * 3 / 4, image.getHeight() / 2));
    }
}
