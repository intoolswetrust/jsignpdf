package net.sf.jsignpdf.utils;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.security.KeyStore;
import java.security.KeyStoreException;
import java.security.ProviderException;
import java.security.SignatureException;

import net.sf.jsignpdf.BasicSignerOptions;
import net.sf.jsignpdf.Constants;
import net.sf.jsignpdf.pkcs11.Pkcs11Profiles;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class KeyStoreUtilsTest {

    private static final char[] PWD = "secret".toCharArray();

    @Rule
    public TemporaryFolder tmp = new TemporaryFolder();

    @Before
    public void setUp() throws Exception {
        Pkcs11Profiles.setInstance(new Pkcs11Profiles(tmp.newFolder("config").toPath()));
    }

    @After
    public void tearDown() {
        Pkcs11Profiles.setInstance(null);
    }

    @Test
    public void loadKeyStore_opensAFileKeystore() throws Exception {
        BasicSignerOptions options = options("PKCS12", emptyPkcs12().getAbsolutePath(), PWD);
        assertEquals(0, KeyStoreUtils.loadKeyStore(options).size());
        assertEquals(0, KeyStoreUtils.getKeyAliases(options).length);
    }

    @Test
    public void loadKeyStore_reportsAWrongPassword() throws Exception {
        String message = expectLoadFailure(options("PKCS12", emptyPkcs12().getAbsolutePath(), "wrong".toCharArray()));
        assertEquals(Constants.RES.get("error.keystoreLoadFailed", "PKCS12",
                Constants.RES.get("error.keystorePasswordIncorrect")), message);
    }

    @Test
    public void loadKeyStore_reportsAWrongJksPassword() throws Exception {
        KeyStore ks = KeyStore.getInstance("JKS");
        ks.load(null, null);
        File file = tmp.newFile("empty.jks");
        try (OutputStream out = new FileOutputStream(file)) {
            ks.store(out, PWD);
        }
        String message = expectLoadFailure(options("JKS", file.getAbsolutePath(), "wrong".toCharArray()));
        assertTrue(message, message.endsWith(Constants.RES.get("error.keystorePasswordIncorrect")));
    }

    @Test
    public void loadKeyStore_reportsAMissingFile() throws Exception {
        String path = new File(tmp.getRoot(), "missing.p12").getAbsolutePath();
        String message = expectLoadFailure(options("PKCS12", path, PWD));
        assertTrue(message, message.contains(path));
    }

    @Test
    public void loadKeyStore_reportsAnUnknownType() {
        String message = expectLoadFailure(options("NO-SUCH-TYPE", null, null));
        assertTrue(message, message.contains("NO-SUCH-TYPE"));
    }

    @Test
    public void getKeyAliases_reportsTheCauseInsteadOfANullKeystore() throws Exception {
        try {
            KeyStoreUtils.getKeyAliases(options("PKCS12", emptyPkcs12().getAbsolutePath(), "wrong".toCharArray()));
            fail("Expected KeyStoreLoadException");
        } catch (KeyStoreLoadException e) {
            assertTrue(e.getMessage(), e.getMessage().contains("PKCS12"));
        }
    }

    @Test
    public void signingFailureHint_recognizesAMissingWindowsKeyset() {
        String hint = Constants.RES.get("error.windowsKeysetMissing");
        assertEquals(hint, KeyStoreUtils.signingFailureHint(
                new RuntimeException(new SignatureException("error 2148073494, Keyset does not exist"))));
        assertEquals(hint, KeyStoreUtils.signingFailureHint(new SignatureException("error 2148073494, Sada klíčů neexistuje")));
        assertNull(KeyStoreUtils.signingFailureHint(new SignatureException("error 2148073493, Bad key")));
        assertNull(KeyStoreUtils.signingFailureHint(new RuntimeException()));
    }

    @Test
    public void describeLoadError_suggestsPkcs11ForAMissingWindowsKeyset() {
        assertEquals(Constants.RES.get("error.windowsKeysetMissing"), KeyStoreUtils.describeLoadError(
                new KeyStoreException(new ProviderException("error 2148073494, Keyset does not exist"))));
    }

    private static BasicSignerOptions options(String type, String file, char[] password) {
        BasicSignerOptions options = new BasicSignerOptions();
        options.setKsType(type);
        options.setKsFile(file);
        options.setKsPasswd(password);
        return options;
    }

    private static String expectLoadFailure(BasicSignerOptions options) {
        try {
            KeyStoreUtils.loadKeyStore(options);
            fail("Expected KeyStoreLoadException");
            return null;
        } catch (KeyStoreLoadException e) {
            return e.getMessage();
        }
    }

    private File emptyPkcs12() throws Exception {
        KeyStore ks = KeyStore.getInstance("PKCS12");
        ks.load(null, null);
        File file = tmp.newFile("empty.p12");
        try (OutputStream out = new FileOutputStream(file)) {
            ks.store(out, PWD);
        }
        return file;
    }
}
