package net.sf.jsignpdf.fx.view;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Locale;
import java.util.ResourceBundle;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import javafx.application.Platform;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.stage.Stage;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import net.sf.jsignpdf.BasicSignerOptions;
import net.sf.jsignpdf.Constants;
import net.sf.jsignpdf.fx.MonocleAssumption;
import net.sf.jsignpdf.fx.preset.Preset;
import net.sf.jsignpdf.fx.preset.PresetManager;
import net.sf.jsignpdf.fx.viewmodel.ReferenceCorner;
import net.sf.jsignpdf.fx.viewmodel.SignaturePlacementViewModel;
import net.sf.jsignpdf.fx.viewmodel.SigningOptionsViewModel;

/**
 * The reference corner in the main window, on a document with a 600x800 page, a 1200x1000 page and a cropped page.
 */
public class MainWindowReferenceCornerTest {

    private static final float EPS = 0.01f;
    private static final float[] ANCHORED_LR = { -170f, 30f, -20f, 90f };

    @Rule
    public TemporaryFolder tmp = new TemporaryFolder();

    private File pdf;

    @BeforeClass
    public static void initFx() throws Exception {
        MonocleAssumption.assumeUsable();
        CountDownLatch latch = new CountDownLatch(1);
        try {
            Platform.startup(latch::countDown);
        } catch (IllegalStateException e) {
            latch.countDown();
        }
        latch.await(5, TimeUnit.SECONDS);
    }

    @Before
    public void createPdf() throws Exception {
        pdf = tmp.newFile("doc.pdf");
        try (PDDocument doc = new PDDocument()) {
            doc.addPage(new PDPage(new PDRectangle(600f, 800f)));
            doc.addPage(new PDPage(new PDRectangle(1200f, 1000f)));
            PDPage cropped = new PDPage(new PDRectangle(600f, 800f));
            cropped.setCropBox(new PDRectangle(100f, 100f, 400f, 600f));
            doc.addPage(cropped);
            doc.save(pdf);
        }
    }

    @Test
    public void autoPlacementIsAnchoredToTheLowerRight() throws Exception {
        runOnFxThread(() -> {
            Window w = new Window();
            assertTrue(w.corner().isDisabled());

            w.signing.visibleProperty().set(true);

            assertFalse(w.corner().isDisabled());
            assertEquals(ReferenceCorner.LR, w.corner().getValue());
            assertArrayEquals(new float[] { -120f, 40f, -30f, 104f }, w.stored(), EPS);
            assertEquals("LR 30/40 pt · 90×64", w.label("lblSigCoords").getText());
        });
    }

    @Test
    public void changingTheCornerKeepsTheRectangleInPlace() throws Exception {
        runOnFxThread(() -> {
            Window w = new Window();
            w.signing.visibleProperty().set(true);
            double x = w.placement.getRelX();
            double y = w.placement.getRelY();

            w.corner().setValue(ReferenceCorner.UL);

            assertEquals(x, w.placement.getRelX(), 0);
            assertEquals(y, w.placement.getRelY(), 0);
            assertArrayEquals(new float[] { 480f, -760f, 570f, -696f }, w.stored(), EPS);
        });
    }

    @Test
    public void anchoredPresetRestoresItsCornerAndKeepsMarginsAcrossPages() throws Exception {
        runOnFxThread(() -> {
            Window w = new Window();
            w.loadPreset(ANCHORED_LR);

            assertEquals(ReferenceCorner.LR, w.corner().getValue());
            assertEquals(430.0 / 600, w.placement.getRelX(), 0.001);

            w.controller.getDocumentViewModel().setCurrentPage(2);

            assertEquals(1030.0 / 1200, w.placement.getRelX(), 0.001);
            assertEquals(910.0 / 1000, w.placement.getRelY(), 0.001);
            w.flush();
            assertArrayEquals(ANCHORED_LR, w.stored(), 0f);
        });
    }

    @Test
    public void presetOutsideTheCropBoxClearsTheRectangleAndKeepsItsCoordinates() throws Exception {
        for (boolean visibleBefore : new boolean[] { true, false }) {
            runOnFxThread(() -> {
                Window w = new Window();
                w.controller.getDocumentViewModel().setCurrentPage(3);
                w.signing.visibleProperty().set(visibleBefore);
                assertEquals(visibleBefore, w.placement.isPlaced());

                w.loadPreset(ANCHORED_LR);

                assertFalse(w.placement.isPlaced());
                assertTrue(w.corner().isDisabled());
                assertEquals(Constants.RES.get("jfx.gui.sig.positionHint.notShown"), w.label("lblPositionHint").getText());
                w.flush();
                assertArrayEquals(ANCHORED_LR, w.stored(), 0f);
            });
        }
    }

    @Test
    public void presetWithoutAChosenPositionIsAutoPlaced() throws Exception {
        runOnFxThread(() -> {
            Window w = new Window();
            w.loadPreset(new float[] { Constants.DEFVAL_LLX, Constants.DEFVAL_LLY, Constants.DEFVAL_URX,
                    Constants.DEFVAL_URY });

            assertTrue(w.placement.isPlaced());
            assertEquals(ReferenceCorner.LR, w.corner().getValue());
        });
    }

    @Test
    public void mixedSignPresetIsRewrittenOnlyWhenACornerIsPicked() throws Exception {
        runOnFxThread(() -> {
            float[] mixed = { 50f, 30f, -20f, 90f };
            Window w = new Window();
            w.loadPreset(mixed);
            w.flush();

            assertEquals(ReferenceCorner.LL, w.corner().getValue());
            assertArrayEquals(mixed, w.stored(), 0f);
            assertEquals("LL 50/30 pt · 530×60", w.label("lblSigCoords").getText());

            w.corner().setValue(ReferenceCorner.LR);
            assertArrayEquals(new float[] { -550f, 30f, -20f, 90f }, w.stored(), EPS);
        });
    }

    @Test
    public void croppedPageShowsAHint() throws Exception {
        runOnFxThread(() -> {
            Window w = new Window();
            w.signing.visibleProperty().set(true);
            assertEquals("", w.label("lblPositionHint").getText());

            w.signing.visibleProperty().set(false);
            w.controller.getDocumentViewModel().setCurrentPage(3);
            w.signing.visibleProperty().set(true);

            assertNotEquals("", w.label("lblPositionHint").getText());
            w.signing.visibleProperty().set(false);
            assertEquals("", w.label("lblPositionHint").getText());
        });
    }

    @Test
    public void movingTheRectangleDoesNotReadThePdfAgain() throws Exception {
        runOnFxThread(() -> {
            Window w = new Window();
            w.signing.visibleProperty().set(true);
            w.options.setInFile(new File(tmp.getRoot(), "missing.pdf").getPath());

            w.placement.setRelX(0.5);

            assertArrayEquals(new float[] { -300f, 40f, -210f, 104f }, w.stored(), EPS);
        });
    }

    @Test
    public void openingADocumentDropsThePageInfoOfThePreviousOne() throws Exception {
        runOnFxThread(() -> {
            Window w = new Window();
            w.controller.setStage(new Stage());
            w.signing.visibleProperty().set(true);
            File other = new File(tmp.getRoot(), "other.pdf");
            try (PDDocument doc = new PDDocument()) {
                doc.addPage(new PDPage(new PDRectangle(1200f, 1000f)));
                doc.save(other);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
            resetPosition(w.signing);

            w.call("openDocument", other);
            w.signing.visibleProperty().set(true);

            assertArrayEquals(new float[] { -240f, 50f, -60f, 130f }, w.stored(), EPS);
        });
    }

    private static void resetPosition(SigningOptionsViewModel signing) {
        signing.positionLLXProperty().set(Constants.DEFVAL_LLX);
        signing.positionLLYProperty().set(Constants.DEFVAL_LLY);
        signing.positionURXProperty().set(Constants.DEFVAL_URX);
        signing.positionURYProperty().set(Constants.DEFVAL_URY);
    }

    private final class Window {
        final MainWindowController controller;
        final SigningOptionsViewModel signing;
        final SignaturePlacementViewModel placement;
        final BasicSignerOptions options = new BasicSignerOptions();

        Window() {
            try {
                FXMLLoader loader = new FXMLLoader(getClass().getResource("/net/sf/jsignpdf/fx/view/MainWindow.fxml"),
                        ResourceBundle.getBundle(Constants.RESOURCE_BUNDLE_BASE, Locale.ENGLISH));
                loader.<Parent>load();
                controller = loader.getController();
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
            signing = controller.getSigningOptionsViewModel();
            placement = controller.getPlacementViewModel();
            controller.initFromOptions(options);
            options.setInFile(pdf.getAbsolutePath());
            controller.getDocumentViewModel().setPageCount(3);
            controller.getDocumentViewModel().setDocumentFile(pdf);
            controller.getDocumentViewModel().setCurrentPage(1);
        }

        @SuppressWarnings("unchecked")
        ComboBox<ReferenceCorner> corner() {
            return (ComboBox<ReferenceCorner>) field(field(controller, "signatureSettingsController"),
                    "cmbReferenceCorner");
        }

        Label label(String name) {
            Object owner = "lblPositionHint".equals(name) ? field(controller, "signatureSettingsController") : controller;
            return (Label) field(owner, name);
        }

        float[] stored() {
            return new float[] { signing.positionLLXProperty().get(), signing.positionLLYProperty().get(),
                    signing.positionURXProperty().get(), signing.positionURYProperty().get() };
        }

        void loadPreset(float[] position) {
            BasicSignerOptions options = new BasicSignerOptions();
            options.setVisible(true);
            options.setPositionLLX(position[0]);
            options.setPositionLLY(position[1]);
            options.setPositionURX(position[2]);
            options.setPositionURY(position[3]);
            PresetManager presets = (PresetManager) field(controller, "presetManager");
            Preset preset = presets.saveAsNew(options, "corner-" + System.nanoTime());
            try {
                call("loadPreset", preset);
            } finally {
                presets.delete(preset);
            }
        }

        void flush() {
            call("flushUiToViewModel");
        }

        private void call(String name, Object... args) {
            try {
                Class<?>[] types = new Class<?>[args.length];
                for (int i = 0; i < args.length; i++) {
                    types[i] = args[i].getClass();
                }
                Method method = MainWindowController.class.getDeclaredMethod(name, types);
                method.setAccessible(true);
                method.invoke(controller, args);
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException(e);
            }
        }
    }

    private static Object field(Object owner, String name) {
        try {
            Field field = owner.getClass().getDeclaredField(name);
            field.setAccessible(true);
            return field.get(owner);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void runOnFxThread(Runnable action) throws Exception {
        CountDownLatch latch = new CountDownLatch(1);
        AtomicReference<Throwable> error = new AtomicReference<>();
        Platform.runLater(() -> {
            try {
                action.run();
            } catch (Throwable t) {
                error.set(t);
            } finally {
                latch.countDown();
            }
        });
        assertTrue(latch.await(30, TimeUnit.SECONDS));
        if (error.get() != null) {
            throw new AssertionError(error.get());
        }
    }
}
