package net.sf.jsignpdf.engine.dss;

import static net.sf.jsignpdf.Constants.RES;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.math.BigInteger;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.KeyStore;
import java.security.Security;
import java.security.cert.Certificate;
import java.security.cert.X509Certificate;
import java.util.Date;
import java.util.HashMap;
import java.util.Map;

import net.sf.jsignpdf.BasicSignerOptions;
import net.sf.jsignpdf.engine.EngineConfig;
import net.sf.jsignpdf.engine.dss.DssSigningEngine.TsaClientCertificateException;
import net.sf.jsignpdf.types.HashAlgorithm;
import net.sf.jsignpdf.types.ServerAuthentication;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.bouncycastle.asn1.x500.X500Name;
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter;
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder;
import org.bouncycastle.jce.provider.BouncyCastleProvider;
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder;
import org.junit.AfterClass;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.ClassRule;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import eu.europa.esig.dss.service.http.commons.TimestampDataLoader;

/**
 * TSA client-certificate authentication on the {@code dss} engine (issue 570). The embedded TSA runs on HTTPS and
 * refuses any connection without the expected client certificate, so a successful signature proves the engine
 * presented it. The JVM default truststore is pointed at the server's self-signed certificate for the duration of
 * the class, because DSS validates the TSA's TLS certificate against it.
 */
public class DssTsaClientCertTest {

    private static final char[] KS_PASSWD = "keystorepass".toCharArray();
    private static final String KS_FILE = "src/test/resources/test-keystore.jks";
    private static final String KEY_ALIAS = "rsa2048";
    private static final char[] KEY_PASSWD = "RSA2048pass".toCharArray();

    private static final String CLIENT_PASSWORD = "clientpass";
    private static final String[] TRUSTSTORE_PROPS = { "javax.net.ssl.trustStore", "javax.net.ssl.trustStorePassword",
            "javax.net.ssl.trustStoreType" };

    @ClassRule
    public static final TemporaryFolder CLASS_TMP = new TemporaryFolder();

    private static EmbeddedTsaServer tsaServer;
    private static File clientP12;
    private static final Map<String, String> savedProps = new HashMap<>();
    private static boolean addedBcProvider;

    @Rule
    public TemporaryFolder tmp = new TemporaryFolder();

    private File inputFile;
    private File outputFile;

    @BeforeClass
    public static void startTsa() throws Exception {
        addedBcProvider = Security.addProvider(new BouncyCastleProvider()) != -1;

        KeyPairGenerator kpg = KeyPairGenerator.getInstance("RSA");
        kpg.initialize(2048);
        KeyPair kp = kpg.generateKeyPair();
        X500Name name = new X500Name("CN=TSA client, O=JSignPdf Test");
        Date now = new Date();
        X509Certificate clientCert = new JcaX509CertificateConverter().getCertificate(new JcaX509v3CertificateBuilder(
                name, BigInteger.TEN, new Date(now.getTime() - 86_400_000L), new Date(now.getTime() + 86_400_000L),
                name, kp.getPublic()).build(new JcaContentSignerBuilder("SHA256withRSA").build(kp.getPrivate())));
        KeyStore clientKs = KeyStore.getInstance("PKCS12");
        clientKs.load(null, null);
        clientKs.setKeyEntry("client", kp.getPrivate(), CLIENT_PASSWORD.toCharArray(),
                new Certificate[] { clientCert });
        clientP12 = CLASS_TMP.newFile("tsa-client.p12");
        try (OutputStream os = new FileOutputStream(clientP12)) {
            clientKs.store(os, CLIENT_PASSWORD.toCharArray());
        }

        tsaServer = new EmbeddedTsaServer();
        tsaServer.requireClientCertificate(clientCert);
        tsaServer.start();

        KeyStore trustKs = KeyStore.getInstance("PKCS12");
        trustKs.load(null, null);
        trustKs.setCertificateEntry("tsa-server", tsaServer.getServerCertificate());
        File trustFile = CLASS_TMP.newFile("trust.p12");
        try (OutputStream os = new FileOutputStream(trustFile)) {
            trustKs.store(os, "trust".toCharArray());
        }
        for (String p : TRUSTSTORE_PROPS) {
            savedProps.put(p, System.getProperty(p));
        }
        System.setProperty("javax.net.ssl.trustStore", trustFile.getAbsolutePath());
        System.setProperty("javax.net.ssl.trustStorePassword", "trust");
        System.setProperty("javax.net.ssl.trustStoreType", "PKCS12");
    }

    @AfterClass
    public static void stopTsa() {
        if (tsaServer != null) {
            tsaServer.stop();
        }
        if (addedBcProvider) {
            Security.removeProvider(BouncyCastleProvider.PROVIDER_NAME);
        }
        for (String p : TRUSTSTORE_PROPS) {
            String v = savedProps.get(p);
            if (v == null) {
                System.clearProperty(p);
            } else {
                System.setProperty(p, v);
            }
        }
    }

    @Before
    public void createInputPdf() throws Exception {
        inputFile = tmp.newFile("input.pdf");
        outputFile = new File(tmp.getRoot(), "out.pdf");
        try (PDDocument doc = new PDDocument()) {
            doc.setVersion(1.7f);
            PDPage page = new PDPage();
            doc.addPage(page);
            try (PDPageContentStream cs = new PDPageContentStream(doc, page)) {
                cs.beginText();
                cs.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 12);
                cs.newLineAtOffset(100, 700);
                cs.showText("TSA client certificate test");
                cs.endText();
            }
            doc.save(inputFile);
        }
    }

    @Test
    public void signsWithTsaClientCertificate() {
        assertTrue("signing should succeed", new DssSigningEngine().sign(signOptions(ServerAuthentication.CERTIFICATE),
                emptyConfig()));
        assertTrue(outputFile.length() > 0);
        assertNotNull("TSA must have seen a client certificate", tsaServer.getLastClientSubject());
        assertTrue(tsaServer.getLastClientSubject(), tsaServer.getLastClientSubject().contains("CN=TSA client"));
    }

    @Test
    public void signingWithoutClientCertificateIsRefusedByTheTsa() {
        // Control: the server really enforces client authentication, so the test above is meaningful.
        assertFalse(new DssSigningEngine().sign(signOptions(ServerAuthentication.NONE), emptyConfig()));
    }

    @Test
    public void documentTimestampWithTsaClientCertificate() {
        BasicSignerOptions o = new BasicSignerOptions();
        o.setAdvanced(true);
        o.setTimestampOnly(true);
        o.setInFile(inputFile.getAbsolutePath());
        o.setOutFile(outputFile.getAbsolutePath());
        useTsa(o, ServerAuthentication.CERTIFICATE);
        assertTrue("document timestamp should succeed", new DssSigningEngine().timestamp(o, emptyConfig()));
    }

    @Test
    public void wrongPasswordIsReportedByName() {
        BasicSignerOptions o = new BasicSignerOptions();
        useTsa(o, ServerAuthentication.CERTIFICATE);
        o.setTsaCertFilePwd("wrong");
        assertConfigureFails(o, RES.get("console.dss.tsaCertLoadFailed", clientP12.getAbsolutePath()), true);
        assertFalse(new DssSigningEngine().sign(signOptionsFrom(o), emptyConfig()));
    }

    @Test
    public void missingCertificateFileIsReported() {
        BasicSignerOptions o = new BasicSignerOptions();
        useTsa(o, ServerAuthentication.CERTIFICATE);
        o.setTsaCertFile(" ");
        assertConfigureFails(o, RES.get("console.dss.tsaCertMissing"), false);
    }

    @Test
    public void pkcs11CertificateTypeIsRejected() {
        BasicSignerOptions o = new BasicSignerOptions();
        useTsa(o, ServerAuthentication.CERTIFICATE);
        o.setTsaCertFileType("PKCS11");
        assertConfigureFails(o, RES.get("console.dss.tsaCertNotFile", "PKCS11"), false);
    }

    @Test
    public void systemKeyStoreTypesAreRejected() {
        for (String type : new String[] { "Windows-MY", "KeychainStore", "CloudFoxy" }) {
            BasicSignerOptions o = new BasicSignerOptions();
            useTsa(o, ServerAuthentication.CERTIFICATE);
            o.setTsaCertFileType(type);
            assertConfigureFails(o, RES.get("console.dss.tsaCertNotFile", type), false);
        }
    }

    @Test
    public void keystoreWithoutPrivateKeyIsReported() throws Exception {
        KeyStore certOnly = KeyStore.getInstance("PKCS12");
        certOnly.load(null, null);
        certOnly.setCertificateEntry("cert", tsaServer.getServerCertificate());
        File certOnlyFile = tmp.newFile("cert-only.p12");
        try (OutputStream os = new FileOutputStream(certOnlyFile)) {
            certOnly.store(os, CLIENT_PASSWORD.toCharArray());
        }
        BasicSignerOptions o = new BasicSignerOptions();
        useTsa(o, ServerAuthentication.CERTIFICATE);
        o.setTsaCertFile(certOnlyFile.getAbsolutePath());
        assertConfigureFails(o, RES.get("console.dss.tsaCertNoKey", certOnlyFile.getAbsolutePath()), false);
    }

    private static void assertConfigureFails(BasicSignerOptions o, String expectedMessage, boolean withCause) {
        try {
            DssSigningEngine.configureTsaClientCertificate(new TimestampDataLoader(), o);
            fail("TsaClientCertificateException expected");
        } catch (TsaClientCertificateException e) {
            assertEquals(expectedMessage, e.getMessage());
            if (withCause) {
                assertNotNull(e.getCause());
            } else {
                assertNull(e.getCause());
            }
        }
    }

    private BasicSignerOptions signOptions(ServerAuthentication authn) {
        BasicSignerOptions o = new BasicSignerOptions();
        useTsa(o, authn);
        return signOptionsFrom(o);
    }

    private BasicSignerOptions signOptionsFrom(BasicSignerOptions o) {
        o.setAdvanced(true);
        o.setHashAlgorithm(HashAlgorithm.SHA256);
        o.setKsType("JKS");
        o.setKsFile(KS_FILE);
        o.setKsPasswd(KS_PASSWD);
        o.setKeyAlias(KEY_ALIAS);
        o.setKeyPasswd(KEY_PASSWD);
        o.setInFile(inputFile.getAbsolutePath());
        o.setOutFile(outputFile.getAbsolutePath());
        return o;
    }

    private static void useTsa(BasicSignerOptions o, ServerAuthentication authn) {
        o.setTimestamp(true);
        o.setTsaUrl(tsaServer.getUrl());
        o.setTsaHashAlg("SHA-256");
        o.setTsaServerAuthn(authn);
        o.setTsaCertFileType("PKCS12");
        o.setTsaCertFile(clientP12.getAbsolutePath());
        o.setTsaCertFilePwd(CLIENT_PASSWORD);
    }

    private static EngineConfig emptyConfig() {
        return new MapEngineConfig(new HashMap<>());
    }

    /** Minimal in-memory {@link EngineConfig} backed by a map (keys already engine-relative). */
    private static final class MapEngineConfig implements EngineConfig {
        private final Map<String, String> map;

        MapEngineConfig(Map<String, String> map) {
            this.map = map;
        }

        @Override
        public String getString(String key) {
            return map.get(key);
        }

        @Override
        public String getString(String key, String fallback) {
            return map.getOrDefault(key, fallback);
        }

        @Override
        public boolean getBoolean(String key, boolean fallback) {
            String v = map.get(key);
            return v == null ? fallback : Boolean.parseBoolean(v);
        }

        @Override
        public int getInt(String key, int fallback) {
            String v = map.get(key);
            try {
                return v == null ? fallback : Integer.parseInt(v);
            } catch (NumberFormatException e) {
                return fallback;
            }
        }
    }
}
