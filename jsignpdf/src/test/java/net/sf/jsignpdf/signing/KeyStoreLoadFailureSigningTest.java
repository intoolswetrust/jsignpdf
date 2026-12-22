package net.sf.jsignpdf.signing;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;

import java.util.ArrayList;
import java.util.List;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;

import net.sf.jsignpdf.BasicSignerOptions;
import net.sf.jsignpdf.Constants;
import net.sf.jsignpdf.SignerLogic;

import org.junit.Test;

/**
 * A keystore that cannot be opened is reported by both engines as one message naming the keystore type and the
 * cause, without a stack trace.
 */
public class KeyStoreLoadFailureSigningTest extends SigningTestBase {

    @Test
    public void openPdfReportsAWrongKeystorePassword() throws Exception {
        assertWrongPasswordReported("openpdf");
    }

    @Test
    public void dssReportsAWrongKeystorePassword() throws Exception {
        assertWrongPasswordReported("dss");
    }

    private void assertWrongPasswordReported(String engine) throws Exception {
        BasicSignerOptions options = createDefaultOptions();
        options.setEngine(engine);
        options.setKsPasswd("wrong".toCharArray());

        List<LogRecord> severe = new ArrayList<>();
        Handler handler = new Handler() {
            @Override
            public void publish(LogRecord record) {
                if (record.getLevel().intValue() >= Level.SEVERE.intValue()) {
                    severe.add(record);
                }
            }

            @Override
            public void flush() {
            }

            @Override
            public void close() {
            }
        };
        Constants.LOGGER.addHandler(handler);
        try {
            assertFalse(new SignerLogic(options).signFile());
        } finally {
            Constants.LOGGER.removeHandler(handler);
        }

        assertEquals(1, severe.size());
        assertEquals(Constants.RES.get("error.keystoreLoadFailed", options.getKsType(),
                Constants.RES.get("error.keystorePasswordIncorrect")), severe.get(0).getMessage());
        assertNull(severe.get(0).getThrown());
    }
}
