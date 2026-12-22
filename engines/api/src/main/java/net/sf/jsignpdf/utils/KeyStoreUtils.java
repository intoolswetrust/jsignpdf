package net.sf.jsignpdf.utils;

import static net.sf.jsignpdf.Constants.RES;
import static net.sf.jsignpdf.Constants.LOGGER;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Field;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.security.KeyStoreException;
import java.security.KeyStoreSpi;
import java.security.NoSuchAlgorithmException;
import java.security.PrivateKey;
import java.security.Provider;
import java.security.Security;
import java.security.UnrecoverableKeyException;
import java.security.cert.Certificate;
import java.security.cert.CertificateException;
import java.security.cert.CertificateExpiredException;
import java.security.cert.CertificateFactory;
import java.security.cert.CertificateNotYetValidException;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Enumeration;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.SortedSet;
import java.util.TreeSet;
import java.util.logging.Level;

import javax.crypto.Cipher;

import net.sf.jsignpdf.BasicSignerOptions;
import net.sf.jsignpdf.Constants;
import net.sf.jsignpdf.PrivateKeyInfo;

import net.sf.jsignpdf.extcsp.CloudFoxy;
import net.sf.jsignpdf.pkcs11.Pkcs11Exception;
import net.sf.jsignpdf.pkcs11.Pkcs11Profile;
import net.sf.jsignpdf.pkcs11.Pkcs11Profiles;
import org.apache.commons.io.FileUtils;
import org.apache.commons.io.IOUtils;
import org.apache.commons.lang3.StringUtils;
import org.bouncycastle.jce.provider.BouncyCastleProvider;

/**
 * This class provides methods for KeyStore(s) handling.
 *
 * @author Josef Cacek
 */
public class KeyStoreUtils {

    private static final String NTE_BAD_KEYSET = "2148073494";

    static {
        Security.addProvider(new BouncyCastleProvider());
    }

    /**
     * Returns array of supported KeyStores
     *
     * @return String array with supported KeyStore implementation names
     */
    public static SortedSet<String> getKeyStores() {
        final Set<String> tmpKeyStores = java.security.Security.getAlgorithms("KeyStore");
        TreeSet<String> result = new TreeSet<String>(tmpKeyStores);
        result.addAll(Pkcs11Profiles.getInstance().offeredTypes());
        result.add(CloudFoxy.getInstance().getName()); // an external CSP
        return result;
    }

    /**
     * Loads key names (aliases) from the keystore
     *
     * @return array of key aliases
     */
    public static String[] getKeyAliases(final BasicSignerOptions options) {
        if (options == null) {
            throw new NullPointerException("Options are empty.");
        }
        LOGGER.info(RES.get("console.getKeystoreType", options.getKsType()));
        final List<String> tmpResult;
        if (StringUtils.equalsIgnoreCase(options.getKsType(), Constants.KEYSTORE_TYPE_CLOUDFOXY)) {
            tmpResult = CloudFoxy.getInstance().getAliasesList(options);
        } else {
            final KeyStore tmpKs = loadKeyStore(options);
            if (tmpKs == null) {
                throw new NullPointerException(RES.get("error.keystoreNull"));
            }
            tmpResult = getAliasesList(tmpKs, options);
        }

        return tmpResult.toArray(new String[tmpResult.size()]);
    }

    /**
     * Returns list of key aliases in given keystore.
     *
     * @param aKs
     * @param options
     * @return
     */
    private static List<String> getAliasesList(final KeyStore aKs, final BasicSignerOptions options) {
        if (options == null) {
            throw new NullPointerException("Options are empty.");
        }
        if (aKs == null) {
            throw new NullPointerException(RES.get("error.keystoreNull"));
        }
        final List<String> tmpResult = new ArrayList<String>();
        try {
            LOGGER.info(RES.get("console.getAliases"));
            final Enumeration<String> tmpAliases = aKs.aliases();
            final boolean checkValidity = AppConfig.checkValidity();
            final boolean checkKeyUsage = AppConfig.checkKeyUsage();
            final boolean checkCriticalExtensions = AppConfig.checkCriticalExtensions();
            while (tmpAliases.hasMoreElements()) {
                String tmpAlias = tmpAliases.nextElement();
                if (aKs.isKeyEntry(tmpAlias)) {
                    final Certificate tmpCert = aKs.getCertificate(tmpAlias);
                    boolean tmpAddAlias = true;
                    if (tmpCert instanceof X509Certificate tmpX509) {
                        if (checkValidity) {
                            try {
                                tmpX509.checkValidity();
                            } catch (CertificateExpiredException e) {
                                LOGGER.info(RES.get("console.certificateExpired", tmpAlias));
                                tmpAddAlias = false;
                            } catch (CertificateNotYetValidException e) {
                                LOGGER.info(RES.get("console.certificateNotYetValid", tmpAlias));
                                tmpAddAlias = false;
                            }
                        }
                        if (checkKeyUsage) {
                            // check if the certificate is supposed to be
                            // used for digital signatures
                            final boolean keyUsage[] = tmpX509.getKeyUsage();
                            if (keyUsage != null && keyUsage.length > 0) {
                                // KeyUsage ::= BIT STRING {
                                // digitalSignature (0),
                                // nonRepudiation (1),
                                // keyEncipherment (2),
                                // dataEncipherment (3),
                                // keyAgreement (4),
                                // keyCertSign (5),
                                // cRLSign (6),
                                // encipherOnly (7),
                                // decipherOnly (8) }
                                if (!(keyUsage[0] || keyUsage[1])) {
                                    LOGGER.info(RES.get("console.certificateNotForSignature", tmpAlias));
                                    tmpAddAlias = false;
                                }
                            }
                        }
                        // check critical extensions
                        if (checkCriticalExtensions) {
                            final Set<String> criticalExtensionOIDs = tmpX509.getCriticalExtensionOIDs();
                            if (criticalExtensionOIDs != null) {
                                for (String oid : criticalExtensionOIDs) {
                                    if (!Constants.SUPPORTED_CRITICAL_EXTENSION_OIDS.contains(oid)) {
                                        LOGGER.info(RES.get("console.criticalExtensionNotSupported", tmpAlias, oid));
                                        tmpAddAlias = false;
                                    }
                                }
                            }
                        }
                    }
                    if (tmpAddAlias) {
                        tmpResult.add(tmpAlias);
                    }
                }
            }
        } catch (Exception e) {
            LOGGER.log(Level.SEVERE, RES.get("console.exception"), e);
        }
        return tmpResult;
    }

    /**
     * Returns alias defined (either as a string or as an key index) in options
     *
     * @param options
     * @return key alias
     */
    public static String getKeyAlias(final BasicSignerOptions options) {
        final KeyStore tmpKs = loadKeyStore(options);

        String tmpResult = getKeyAliasInternal(options, tmpKs);
        return tmpResult;
    }

    private static String getKeyAliasInternal(final BasicSignerOptions options, final KeyStore aKs) {
        if (aKs == null) {
            final String message = RES.get("error.keystoreNull");
            LOGGER.warning(message);
            throw new NullPointerException(message);
        }
        String tmpResult = null;
        final String tmpAlias = options.getKeyAliasX();
        final List<String> tmpList = getAliasesList(aKs, options);
        final int tmpIndex = options.getKeyIndexX();

        if (StringUtils.isNotEmpty(tmpAlias)) {
            tmpResult = tmpAlias;
        } else if (tmpList.size() > tmpIndex && tmpIndex >= 0) {
            tmpResult = tmpList.get(tmpIndex);
        } else if (tmpList.size() > 0) {
            // fallback - return the first key
            tmpResult = tmpList.get(0);
        }
        LOGGER.info(RES.get("console.usedKeyAlias", tmpResult));
        return tmpResult;
    }

    /**
     * Loads certificate names (aliases) from the given keystore
     *
     * @return array of certificate aliases
     */
    public static String[] getCertAliases(KeyStore tmpKs) {
        if (tmpKs == null)
            return null;
        final List<String> tmpResult = new ArrayList<String>();
        try {
            final Enumeration<String> tmpAliases = tmpKs.aliases();
            while (tmpAliases.hasMoreElements()) {
                final String tmpAlias = tmpAliases.nextElement();
                if (tmpKs.isCertificateEntry(tmpAlias)) {
                    tmpResult.add(tmpAlias);
                }
            }
        } catch (Exception e) {
            e.printStackTrace();
            return null;
        }
        return tmpResult.toArray(new String[tmpResult.size()]);
    }

    /**
     * Loads certificate names (aliases) from the given keystore
     *
     * @param aKsType
     * @param aKsFile
     * @param aKsPasswd
     * @return array of certificate aliases
     */
    public static String[] getCertAliases(String aKsType, String aKsFile, String aKsPasswd) {
        return getCertAliases(loadKeyStore(aKsType, aKsFile, aKsPasswd));
    }

    /**
     * Opens given keystore.
     *
     * @param aKsType
     * @param aKsFile
     * @param aKsPasswd
     * @return
     */
    public static KeyStore loadKeyStore(String aKsType, final String aKsFile, final String aKsPasswd) {
        char[] tmpPass = null;
        if (aKsPasswd != null) {
            tmpPass = aKsPasswd.toCharArray();
        }
        return loadKeyStore(aKsType, aKsFile, tmpPass);
    }

    /**
     * Opens the keystore selected in the options. For a PKCS#11 type the keystore is loaded from the provider of the
     * selected profile, which is registered on first use.
     *
     * @throws Pkcs11Exception when the PKCS#11 profile cannot be resolved, registered or opened
     * @throws KeyStoreLoadException when any other keystore cannot be opened
     */
    public static KeyStore loadKeyStore(final BasicSignerOptions options) {
        final Provider provider = PKCS11Utils.getProvider(options);
        if (provider == null) {
            final String ksType = options.getKsType();
            final String ksFile = options.getKsFile();
            if (StringUtils.isEmpty(ksType) && StringUtils.isEmpty(ksFile)) {
                return loadCacertsKeyStore(null);
            }
            try {
                return openKeyStore(ksType, ksFile, options.getKsPasswd());
            } catch (Pkcs11Exception e) {
                throw e;
            } catch (Exception e) {
                LOGGER.log(Level.FINE, "Loading the keystore failed", e);
                throw new KeyStoreLoadException(RES.get("error.keystoreLoadFailed",
                        StringUtils.defaultIfEmpty(ksType, KeyStore.getDefaultType()), describeLoadError(e)), e);
            }
        }
        try {
            final KeyStore tmpKs = KeyStore.getInstance(options.getKsType().trim().toUpperCase(Locale.ROOT), provider);
            tmpKs.load(null, options.getKsPasswd());
            fixAliases(tmpKs);
            return tmpKs;
        } catch (Exception e) {
            LOGGER.log(Level.FINE, "Loading the PKCS#11 keystore failed", e);
            final Pkcs11Profile profile = Pkcs11Profiles.getInstance().resolve(options.getKsProvider(),
                    options.getKsType());
            throw new Pkcs11Exception(RES.get("console.pkcs11.loadFailed", profile.id(), describeTokenError(e)), e);
        }
    }

    static String describeTokenError(Throwable e) {
        String root = null;
        for (Throwable t = e; t != null; t = t.getCause() == t ? null : t.getCause()) {
            final String msg = t.getMessage();
            if (msg != null) {
                if (msg.contains("CKR_PIN_INCORRECT") || msg.contains("CKR_PIN_LEN_RANGE")) {
                    return RES.get("console.pkcs11.pinIncorrect");
                }
                if (msg.contains("CKR_PIN_LOCKED")) {
                    return RES.get("console.pkcs11.pinLocked");
                }
                if (msg.contains("CKR_TOKEN_NOT_PRESENT") || msg.contains("Token has been removed")) {
                    return RES.get("console.pkcs11.tokenNotPresent");
                }
                root = msg;
            }
        }
        return root != null ? root : e.getClass().getName();
    }

    static String describeLoadError(Throwable e) {
        final String hint = signingFailureHint(e);
        if (hint != null) {
            return hint;
        }
        String first = null;
        for (Throwable t = e; t != null; t = t.getCause() == t ? null : t.getCause()) {
            if (t instanceof UnrecoverableKeyException) {
                return RES.get("error.keystorePasswordIncorrect");
            }
            if (first == null && StringUtils.isNotBlank(t.getMessage())) {
                first = t.getMessage();
            }
        }
        return first != null ? first : e.getClass().getName();
    }

    /**
     * Returns a user-facing explanation of a signing failure that has a known cause and remedy, or {@code null}.
     */
    public static String signingFailureHint(Throwable e) {
        for (Throwable t = e; t != null; t = t.getCause() == t ? null : t.getCause()) {
            final String msg = t.getMessage();
            if (msg != null && (msg.contains(NTE_BAD_KEYSET) || msg.contains("Keyset does not exist"))) {
                return RES.get("error.windowsKeysetMissing");
            }
        }
        return null;
    }

    /**
     * Creates empty JKS keystore..
     *
     * @return new JKS keystore
     * @throws KeyStoreException
     * @throws IOException
     * @throws CertificateException
     * @throws NoSuchAlgorithmException
     */
    public static KeyStore createKeyStore()
            throws KeyStoreException, NoSuchAlgorithmException, CertificateException, IOException {
        final KeyStore newKeyStore = KeyStore.getInstance("JKS");
        newKeyStore.load(null, null);
        return newKeyStore;
    }

    /**
     * Copies certificates from one keystore to another (both keystore has to be initialized.
     *
     * @param fromKeyStore
     * @param toKeyStore
     * @return
     */
    public static boolean copyCertificates(KeyStore fromKeyStore, KeyStore toKeyStore) {
        if (fromKeyStore == null || toKeyStore == null) {
            return false;
        }

        try {
            for (String alias : getCertAliases(fromKeyStore)) {
                toKeyStore.setCertificateEntry(alias, fromKeyStore.getCertificate(alias));
            }
            return true;
        } catch (KeyStoreException e) {
            e.printStackTrace();
        }
        return false;
    }

    /**
     * Opens given keystore.
     *
     * @param aKsType
     * @param aKsFile
     * @param aKsPasswd
     * @return
     */
    public static KeyStore loadKeyStore(String aKsType, final String aKsFile, final char[] aKsPasswd) {

        if (StringUtils.isEmpty(aKsType) && StringUtils.isEmpty(aKsFile)) {
            return loadCacertsKeyStore(null);
        }
        try {
            return openKeyStore(aKsType, aKsFile, aKsPasswd);
        } catch (Pkcs11Exception e) {
            throw e;
        } catch (Exception e) {
            e.printStackTrace();
            return null;
        }
    }

    /**
     * Opens the given keystore like {@link #loadKeyStore(String, String, char[])}, but reports failures instead of
     * returning {@code null}.
     */
    public static KeyStore openKeyStore(String aKsType, final String aKsFile, final char[] aKsPasswd)
            throws GeneralSecurityException, IOException {
        if (StringUtils.isEmpty(aKsType)) {
            aKsType = KeyStore.getDefaultType();
        }

        final KeyStore tmpKs;
        InputStream tmpIS = null;
        try {
            final Provider tmpProvider = Pkcs11Profiles.getInstance().provider(null, aKsType);
            if (tmpProvider != null) {
                tmpKs = KeyStore.getInstance(aKsType.trim().toUpperCase(Locale.ROOT), tmpProvider);
            } else {
                tmpKs = KeyStore.getInstance(aKsType);
                if (StringUtils.isNotEmpty(aKsFile)) {
                    tmpIS = new FileInputStream(aKsFile);
                }
            }
            tmpKs.load(tmpIS, aKsPasswd);
            fixAliases(tmpKs);
        } finally {
            IOUtils.closeQuietly(tmpIS);
        }
        return tmpKs;
    }

    /**
     * Loads the default root certificates at &lt;java.home&gt;/lib/security/cacerts.
     *
     * @param provider the provider or <code>null</code> for the default provider
     * @return a <CODE>KeyStore</CODE>
     */
    public static KeyStore loadCacertsKeyStore(String provider) {
        String trustStorePath = System.getProperty("javax.net.ssl.trustStore");
        if (StringUtils.isEmpty(trustStorePath)) {
            trustStorePath = System.getProperty("java.home") + "/lib/security/cacerts";
        }
        File file = new File(trustStorePath);
        FileInputStream fin = null;
        try {
            fin = new FileInputStream(file);
            KeyStore k;
            if (provider == null)
                k = KeyStore.getInstance("JKS");
            else
                k = KeyStore.getInstance("JKS", provider);
            k.load(fin, null);
            return k;
        } catch (Exception e) {
            e.printStackTrace();
            return null;
        } finally {
            IOUtils.closeQuietly(fin);
        }
    }

    /**
     * Returns PrivateKey and its certificate chain
     *
     * @param options
     * @return
     * @throws NoSuchAlgorithmException
     * @throws KeyStoreException
     * @throws UnrecoverableKeyException
     */
    public static PrivateKeyInfo getPkInfo(BasicSignerOptions options)
            throws UnrecoverableKeyException, KeyStoreException, NoSuchAlgorithmException {
        final KeyStore tmpKs = loadKeyStore(options);

        String tmpAlias = getKeyAliasInternal(options, tmpKs);
        if (tmpAlias == null) {
            return null;
        }
        LOGGER.info(RES.get("console.getPrivateKey"));
        final PrivateKey tmpPk = (PrivateKey) tmpKs.getKey(tmpAlias, options.getKeyPasswdX());
        LOGGER.info(RES.get("console.getCertChain"));
        final Certificate[] tmpChain = tmpKs.getCertificateChain(tmpAlias);
        CertificateInfo.logChain("Signing certificate chain", tmpChain);
        PrivateKeyInfo tmpResult = new PrivateKeyInfo(tmpPk, tmpChain, tmpKs.getProvider());
        return tmpResult;
    }

    /**
     * Loads a {@link X509Certificate} from the given path. Returns null if the certificate can't be loaded.
     *
     * @param filePath
     * @return
     */
    public static X509Certificate loadCertificate(final String filePath) {
        if (StringUtils.isEmpty(filePath)) {
            LOGGER.fine("Empty file path");
            return null;
        }
        FileInputStream inStream = null;
        X509Certificate cert = null;
        try {
            final CertificateFactory certFac = CertificateFactory.getInstance(Constants.CERT_TYPE_X509); // X.509
            inStream = FileUtils.openInputStream(new File(filePath));
            cert = (X509Certificate) certFac.generateCertificate(inStream);
        } catch (Exception e) {
            LOGGER.log(Level.FINE, "Unable to load certificate", e);
        } finally {
            IOUtils.closeQuietly(inStream);
        }
        return cert;
    }

    /**
     * Returns true if the given certificate can be used for encryption, false otherwise.
     *
     * @param cert
     * @return
     */
    public static boolean isEncryptionSupported(final Certificate cert) {
        boolean result = false;
        if (cert != null) {
            try {
                Cipher.getInstance(cert.getPublicKey().getAlgorithm());
                result = true;
            } catch (Exception e) {
                LOGGER.log(Level.FINE, "Not possible to encrypt with the certificate", e);
            }
        }
        return result;
    }

    public static KeyStore createTrustStore()
            throws KeyStoreException, NoSuchAlgorithmException, CertificateException, IOException {
        final KeyStore trustStore = createKeyStore();
        KeyStore ks = loadCacertsKeyStore(null);
        copyCertificates(ks, trustStore);
        return trustStore;
    }

    /**
     * For WINDOWS-MY keystore fixes problem with non-unique aliases
     *
     * @param keyStore
     */
    @SuppressWarnings("unchecked")
    private static void fixAliases(final KeyStore keyStore) {
        Field field;
        KeyStoreSpi keyStoreVeritable;
        final Set<String> tmpAliases = new HashSet<String>();
        try {
            field = keyStore.getClass().getDeclaredField("keyStoreSpi");
            field.setAccessible(true);
            keyStoreVeritable = (KeyStoreSpi) field.get(keyStore);

            if ("sun.security.mscapi.KeyStore$MY".equals(keyStoreVeritable.getClass().getName())) {
                Collection<Object> entries;
                String alias, hashCode;
                X509Certificate[] certificates;

                field = keyStoreVeritable.getClass().getEnclosingClass().getDeclaredField("entries");
                field.setAccessible(true);
                entries = (Collection<Object>) field.get(keyStoreVeritable);

                for (Object entry : entries) {
                    field = entry.getClass().getDeclaredField("certChain");
                    field.setAccessible(true);
                    certificates = (X509Certificate[]) field.get(entry);

                    hashCode = Integer.toString(certificates[0].hashCode());

                    field = entry.getClass().getDeclaredField("alias");
                    field.setAccessible(true);
                    alias = (String) field.get(entry);
                    String tmpAlias = alias;
                    int i = 0;
                    while (tmpAliases.contains(tmpAlias)) {
                        i++;
                        tmpAlias = alias + "-" + i;
                    }
                    tmpAliases.add(tmpAlias);
                    if (!alias.equals(hashCode)) {
                        field.set(entry, tmpAlias);
                    }
                }
            }
        } catch (Exception exception) {
            // nothing to do here
        }
    }

}
