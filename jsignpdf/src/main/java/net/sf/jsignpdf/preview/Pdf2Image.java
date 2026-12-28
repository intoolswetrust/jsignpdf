package net.sf.jsignpdf.preview;

import java.awt.image.BufferedImage;
import java.io.File;

import net.sf.jsignpdf.BasicSignerOptions;
import net.sf.jsignpdf.Constants;
import net.sf.jsignpdf.utils.AppConfig;
import net.sf.jsignpdf.utils.PdfUtils;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.jpedal.PdfDecoder;
import org.jpedal.exception.PdfException;
import org.openpdf.renderer.core.OpenPdfCoreRenderer;
import org.openpdf.text.pdf.PdfReader;

/** Converts PDF pages to images for the JavaFX preview. */
public class Pdf2Image {
    private static final int JPEDAL_MAX_IMAGE_RENDER_SIZE = 2000 * 2000;

    private final BasicSignerOptions options;
    private double lastRenderDpi = PreviewRenderSettings.PDF_POINTS_PER_INCH;

    public Pdf2Image(BasicSignerOptions options) {
        if (options == null) {
            throw new NullPointerException("Options have to be not-null");
        }
        this.options = options;
    }

    /** DPI actually used for the most recent successful render (may be below the target for large pages). */
    public double getLastRenderDpi() {
        return lastRenderDpi;
    }

    /**
     * Renders the page with the libraries named in {@code pdf2image.libraries}, in the configured
     * order, returning the first one that succeeds. The bundled default lists {@code pdfbox} first
     * because placement accuracy depends on preserving page geometry; the remaining entries act as
     * fallbacks.
     */
    public BufferedImage getImageForPage(final int page) {
        for (String library : AppConfig.pdf2imageLibraries().split("\\s*,\\s*")) {
            BufferedImage image = switch (library) {
                case Constants.PDF2IMAGE_PDFBOX -> getImageUsingPdfBox(page);
                case Constants.PDF2IMAGE_JPEDAL -> getImageUsingJPedal(page);
                case Constants.PDF2IMAGE_OPENPDF -> getImageUsingOpenPdfRenderer(page);
                default -> {
                    Constants.LOGGER.fine("Unknown pdf2image library: " + library);
                    yield null;
                }
            };
            if (image != null) {
                return image;
            }
        }
        return null;
    }

    public BufferedImage getImageUsingJPedal(final int page) {
        BufferedImage result = null;
        PdfReader reader = null;
        PdfDecoder decoder = null;
        try {
            reader = PdfUtils.getPdfReader(options.getInFile(), options.getPdfOwnerPwdStrX().getBytes());
            if (JPEDAL_MAX_IMAGE_RENDER_SIZE > reader.getPageSize(page).getWidth() * reader.getPageSize(page).getHeight()) {
                decoder = new PdfDecoder();
                try {
                    decoder.openPdfFile(options.getInFile(), options.getPdfOwnerPwdStrX());
                } catch (PdfException e) {
                    try {
                        decoder.openPdfFile(options.getInFile(), "");
                    } catch (PdfException e1) {
                        decoder.openPdfFile(options.getInFile());
                    }
                }
                double dpi = PreviewRenderSettings.effectiveRenderDpi(
                        reader.getPageSize(page).getWidth(), reader.getPageSize(page).getHeight());
                lastRenderDpi = dpi;
                decoder.setPageParameters((float) (dpi / PreviewRenderSettings.PDF_POINTS_PER_INCH), page);
                result = decoder.getPageAsImage(page);
            }
        } catch (Exception e) {
            e.printStackTrace();
        } finally {
            if (reader != null) reader.close();
            if (decoder != null) decoder.closePdfFile();
        }
        return result;
    }

    /**
     * Renders the page with the OpenPDF renderer, which cannot open files that need a password.
     */
    public BufferedImage getImageUsingOpenPdfRenderer(final int page) {
        try (var renderer = new OpenPdfCoreRenderer(new File(options.getInFile()))) {
            var pageSize = renderer.getPageSize(page);
            double dpi = PreviewRenderSettings.effectiveRenderDpi(pageSize.getWidth(), pageSize.getHeight());
            lastRenderDpi = dpi;
            return renderer.renderPage(page, (float) dpi);
        } catch (Exception e) {
            e.printStackTrace();
            return null;
        }
    }

    public BufferedImage getImageUsingPdfBox(final int page) {
        try (PDDocument document = Loader.loadPDF(new File(options.getInFile()), options.getPdfOwnerPwdStrX())) {
            var mediaBox = document.getPage(page - 1).getMediaBox();
            double dpi = PreviewRenderSettings.effectiveRenderDpi(mediaBox.getWidth(), mediaBox.getHeight());
            lastRenderDpi = dpi;
            PDFRenderer renderer = new PDFRenderer(document);
            return renderer.renderImageWithDPI(page - 1, (float) dpi);
        } catch (Exception e) {
            e.printStackTrace();
            return null;
        }
    }
}
