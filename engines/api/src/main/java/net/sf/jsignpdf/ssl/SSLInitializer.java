package net.sf.jsignpdf.ssl;

import static net.sf.jsignpdf.Constants.LOGGER;

import java.io.IOException;
import java.security.KeyManagementException;
import java.security.KeyStore;
import java.security.KeyStoreException;
import java.security.NoSuchAlgorithmException;
import java.security.UnrecoverableKeyException;
import java.security.cert.CertificateException;

import javax.net.ssl.HostnameVerifier;
import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.KeyManager;
import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLSession;
import javax.net.ssl.TrustManager;

import net.sf.jsignpdf.BasicSignerOptions;
import net.sf.jsignpdf.Constants;
import net.sf.jsignpdf.types.ServerAuthentication;
import net.sf.jsignpdf.utils.AppConfig;
import net.sf.jsignpdf.utils.KeyStoreUtils;

import org.apache.commons.lang3.StringUtils;

/**
 * Helper class for handling default SSL connections settings (HTTPS).
 *
 * @author Josef Cacek
 */
public class SSLInitializer {

    private static final TrustManager[] TRUST_MANAGERS = new TrustManager[] { new DynamicX509TrustManager() };

    public static final void init()
            throws NoSuchAlgorithmException, KeyManagementException, KeyStoreException, CertificateException, IOException {
        if (AppConfig.relaxSslSecurity()) {
            LOGGER.fine("Relaxing SSL security.");

            // Details for the properties -
            // http://docs.oracle.com/javase/7/docs/technotes/guides/security/jsse/JSSERefGuide.html
            // Workaround for
            // http://sourceforge.net/tracker/?func=detail&atid=1037906&aid=3491269&group_id=216921
            System.setProperty("jsse.enableSNIExtension", "false");

            // just in case...
            System.setProperty("sun.security.ssl.allowUnsafeRenegotiation", "true");
            System.setProperty("sun.security.ssl.allowLegacyHelloMessages", "true");

            HttpsURLConnection.setDefaultHostnameVerifier(new HostnameVerifier() {
                @Override
                public boolean verify(String hostname, SSLSession session) {
                    return true;
                }
            });
        }

        SSLContext sslContext = SSLContext.getInstance("TLS");
        sslContext.init(null, TRUST_MANAGERS, null);

        HttpsURLConnection.setDefaultSSLSocketFactory(sslContext.getSocketFactory());
    }

    /**
     * Sets the default HTTPS socket factory used for the TSA connection. A client-certificate key manager is set up only
     * when the signature is timestamped, the TSA uses certificate authentication and a certificate file is configured.
     * The TSA settings are persisted in the user's configuration even while timestamping is off, so they must not be
     * used unless the timestamp is actually requested (issue 535).
     *
     * @param options signer options; may be {@code null}
     * @throws UnrecoverableKeyException when the key in the TSA certificate file cannot be read, typically because its
     *         password is missing or wrong
     */
    public static void init(BasicSignerOptions options) throws NoSuchAlgorithmException, KeyManagementException,
            KeyStoreException, CertificateException, IOException, UnrecoverableKeyException {
        KeyManager[] km = null;
        if (usesTsaClientCertificate(options)) {
            final String certFile = options.getTsaCertFile();
            final String certPwd = options.getTsaCertFilePwd();
            LOGGER.info(Constants.RES.get("ssl.keymanager.init", certFile));
            final String ksType = StringUtils.defaultIfBlank(options.getTsaCertFileType(), "PKCS12");
            // A null password lets the keystore load without an integrity check, as before.
            KeyStore keyStore = KeyStoreUtils.loadKeyStore(ksType, certFile,
                    StringUtils.isNotEmpty(certPwd) ? certPwd.toCharArray() : null);
            if (keyStore == null) {
                throw new KeyStoreException(Constants.RES.get("ssl.keymanager.loadFailed", certFile));
            }
            // KeyManagerFactory needs a non-null password: PKCS12 fails with a NullPointerException on null.
            final char[] keyPwd = certPwd != null ? certPwd.toCharArray() : new char[0];
            KeyManagerFactory keyManagerFactory = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
            try {
                keyManagerFactory.init(keyStore, keyPwd);
            } catch (UnrecoverableKeyException e) {
                final UnrecoverableKeyException wrapped = new UnrecoverableKeyException(
                        Constants.RES.get("ssl.keymanager.keyFailed", certFile));
                wrapped.initCause(e);
                throw wrapped;
            }
            km = keyManagerFactory.getKeyManagers();
        }
        SSLContext sslContext = SSLContext.getInstance("TLS");
        sslContext.init(km, TRUST_MANAGERS, null);

        HttpsURLConnection.setDefaultSSLSocketFactory(sslContext.getSocketFactory());
    }

    /**
     * Returns true when signing with the given options contacts a TSA that requires a client certificate. Mirrors the
     * condition the signing engines use to decide whether to request a timestamp.
     */
    static boolean usesTsaClientCertificate(BasicSignerOptions options) {
        return options != null && options.isTimestampX() && StringUtils.isNotEmpty(options.getTsaUrl())
                && options.getTsaServerAuthn() == ServerAuthentication.CERTIFICATE
                && StringUtils.isNotBlank(options.getTsaCertFile());
    }
}
