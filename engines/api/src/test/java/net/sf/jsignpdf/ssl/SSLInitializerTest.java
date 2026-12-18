package net.sf.jsignpdf.ssl;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.math.BigInteger;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.KeyStore;
import java.security.KeyStoreException;
import java.security.UnrecoverableKeyException;
import java.security.cert.Certificate;
import java.security.cert.X509Certificate;
import java.util.Date;

import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SSLSocketFactory;

import net.sf.jsignpdf.BasicSignerOptions;
import net.sf.jsignpdf.Constants;
import net.sf.jsignpdf.types.ServerAuthentication;

import org.bouncycastle.asn1.x500.X500Name;
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter;
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder;
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder;
import org.junit.After;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.ClassRule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

/**
 * Tests for {@link SSLInitializer#init(BasicSignerOptions)}, in particular the TSA client-certificate handling from
 * issue 535: a persisted "certificate" TSA authentication without a stored password must not break signing.
 */
public class SSLInitializerTest {

    private static final String PASSWORD = "secret";

    @ClassRule
    public static final TemporaryFolder TMP = new TemporaryFolder();

    private static File p12File;

    private SSLSocketFactory originalFactory;

    @BeforeClass
    public static void createKeystore() throws Exception {
        KeyPairGenerator kpg = KeyPairGenerator.getInstance("RSA");
        kpg.initialize(2048);
        KeyPair kp = kpg.generateKeyPair();
        X500Name name = new X500Name("CN=TSA client");
        Date now = new Date();
        X509Certificate cert = new JcaX509CertificateConverter().getCertificate(new JcaX509v3CertificateBuilder(name,
                BigInteger.ONE, now, new Date(now.getTime() + 86_400_000L), name, kp.getPublic())
                        .build(new JcaContentSignerBuilder("SHA256withRSA").build(kp.getPrivate())));

        KeyStore ks = KeyStore.getInstance("PKCS12");
        ks.load(null, null);
        ks.setKeyEntry("tsa", kp.getPrivate(), PASSWORD.toCharArray(), new Certificate[] { cert });
        p12File = TMP.newFile("tsa-client.p12");
        try (OutputStream os = new FileOutputStream(p12File)) {
            ks.store(os, PASSWORD.toCharArray());
        }
    }

    @Before
    public void saveFactory() {
        originalFactory = HttpsURLConnection.getDefaultSSLSocketFactory();
    }

    @After
    public void restoreFactory() {
        HttpsURLConnection.setDefaultSSLSocketFactory(originalFactory);
    }

    private static BasicSignerOptions certAuthOptions(boolean timestamp, String certPwd) {
        BasicSignerOptions options = new BasicSignerOptions();
        options.setAdvanced(true);
        options.setTimestamp(timestamp);
        options.setTsaUrl("https://tsa.example.invalid/");
        options.setTsaServerAuthn(ServerAuthentication.CERTIFICATE);
        options.setTsaCertFileType("PKCS12");
        options.setTsaCertFile(p12File.getAbsolutePath());
        options.setTsaCertFilePwd(certPwd);
        return options;
    }

    @Test
    public void certificateIgnoredWhenTimestampDisabled() throws Exception {
        // The exact state from issue 535: certificate auth persisted, timestamp off, password not stored.
        BasicSignerOptions options = certAuthOptions(false, null);
        assertFalse(SSLInitializer.usesTsaClientCertificate(options));
        SSLInitializer.init(options);
        assertNotNull(HttpsURLConnection.getDefaultSSLSocketFactory());
    }

    @Test
    public void certificateIgnoredWithoutTsaUrl() throws Exception {
        BasicSignerOptions options = certAuthOptions(true, null);
        options.setTsaUrl(null);
        assertFalse(SSLInitializer.usesTsaClientCertificate(options));
        SSLInitializer.init(options);
    }

    @Test
    public void certificateIgnoredWithoutCertFile() throws Exception {
        BasicSignerOptions options = certAuthOptions(true, null);
        options.setTsaCertFile(" ");
        assertFalse(SSLInitializer.usesTsaClientCertificate(options));
        SSLInitializer.init(options);
    }

    @Test
    public void missingPasswordGivesClearError() throws Exception {
        BasicSignerOptions options = certAuthOptions(true, null);
        try {
            SSLInitializer.init(options);
            fail("UnrecoverableKeyException expected");
        } catch (UnrecoverableKeyException e) {
            assertEquals(Constants.RES.get("ssl.keymanager.keyFailed", p12File.getAbsolutePath()), e.getMessage());
            assertNotNull(e.getCause());
        }
    }

    @Test
    public void wrongPasswordReportsLoadFailureWithCause() throws Exception {
        BasicSignerOptions options = certAuthOptions(true, "wrong");
        try {
            SSLInitializer.init(options);
            fail("KeyStoreException expected");
        } catch (KeyStoreException e) {
            assertEquals(Constants.RES.get("ssl.keymanager.loadFailed", p12File.getAbsolutePath()), e.getMessage());
            assertNotNull(e.getCause());
        }
    }

    @Test
    public void correctPasswordInitializesKeyManager() throws Exception {
        BasicSignerOptions options = certAuthOptions(true, PASSWORD);
        assertTrue(SSLInitializer.usesTsaClientCertificate(options));
        SSLInitializer.init(options);
        assertNotNull(HttpsURLConnection.getDefaultSSLSocketFactory());
    }
}
