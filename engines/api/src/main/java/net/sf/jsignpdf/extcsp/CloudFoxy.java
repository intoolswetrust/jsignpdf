package net.sf.jsignpdf.extcsp;

import static net.sf.jsignpdf.Constants.LOGGER;
import static net.sf.jsignpdf.Constants.RES;

import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.io.Reader;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.cert.Certificate;
import java.security.cert.CertificateException;
import java.security.cert.CertificateFactory;
import java.util.LinkedList;
import java.util.concurrent.ThreadLocalRandom;

import org.bouncycastle.util.encoders.Base64;
import org.bouncycastle.util.encoders.DecoderException;
import org.bouncycastle.util.encoders.Hex;

import net.sf.jsignpdf.BasicSignerOptions;
import net.sf.jsignpdf.Constants;
import net.sf.jsignpdf.types.HashAlgorithm;

/**
 * This class implements a connector to CloudFoxy (https://gitlab.com/cloudfoxy) - a remote API for smart cards.
 */
public class CloudFoxy implements IExternalCryptoProvider {

    static final int CONNECT_TIMEOUT_MS = 10_000;
    static final int READ_TIMEOUT_MS = 120_000;
    static final int MAX_RESPONSE_CHARS = 1024 * 1024;

    /**
     * Creates an instance of the class
     *
     * @return CloudFoxy instance
     */
    public static CloudFoxy getInstance() {
        return new CloudFoxy();
    }

    /**
     * A short method, which simply returns the CSP name for GUI
     *
     * @return String - the CSP name
     */
    @Override
    public String getName() {
        return Constants.KEYSTORE_TYPE_CLOUDFOXY;
    }

    /**
     * The method returns a certificate chain for the provided alias
     *
     * @param options - command line / GUI provided options like keystore, PIN/password, alias, ...
     * @return Certificate[] - a list of certificates, or null if there was an error
     */
    @Override
    public Certificate[] getChain(BasicSignerOptions options) {
        Address address = Address.parse(options.getKsFile());
        if (address == null || options.getKeyAlias() == null || !isSafeField(options.getKeyAlias())) {
            LOGGER.severe(RES.get("extcsp.invalidrequest"));
            return null;
        }

        String certChainRequest = ">" + options.getKeyAlias() + "|\n>" + newCmdId() + ":CHAIN|";

        try {
            String line = readRequest(address.host, address.port, certChainRequest);
            if (line == null) {
                LOGGER.severe(RES.get("extcsp.nocert", "-"));
                return null;
            }
            String[] certChain = line.split(":");
            if (certChain.length < 2) {
                LOGGER.severe(RES.get("extcsp.nocert", "-"));
                return null;
            } else if (certChain[1].length() < 5) {
                LOGGER.severe(RES.get("extcsp.nocert", certChain[1]));
                return null;
            }
            Certificate[] chain = new Certificate[certChain.length - 1];
            CertificateFactory certFactory = CertificateFactory.getInstance("X.509");
            for (int i = 1; i < certChain.length; i++) {
                byte[] decodedBytes = Base64.decode(certChain[i]);
                chain[i - 1] = certFactory.generateCertificate(new ByteArrayInputStream(decodedBytes));
            }
            return chain;
        } catch (UnknownHostException ex) {
            LOGGER.severe(RES.get("extcsp.nohost", address.host, ex.getMessage()));
        } catch (IOException ex) {
            LOGGER.severe(RES.get("extcsp.iohost", ex.getMessage()));
        } catch (DecoderException ex) {
            LOGGER.severe(RES.get("extcsp.nocert", ex.getMessage()));
        } catch (CertificateException ex) {
            LOGGER.severe(RES.get("extcsp.certfactory", ex.getMessage()));
        }
        return null;
    }

    /**
     * The method takes an initial fingerprint of the document, and creates and external signature, which can be used for the
     * 'setExternalDigest' method.
     *
     * @param options - command line / GUI provided options like keystore, PIN/password, alias, ...
     * @param fingerprint - byte array containing the document fingerprint (only SHA1 and SHA256 are supported)
     * @return byte[] with the signature, null if there was an error
     */
    @Override
    public byte[] getSignature(BasicSignerOptions options, byte[] fingerprint) {
        HashAlgorithm hashAlgorithm = options.getHashAlgorithmX();

        if ((hashAlgorithm != HashAlgorithm.SHA1) && (hashAlgorithm != HashAlgorithm.SHA256)) {
            LOGGER.severe(RES.get("extcsp.unknownhashalg", hashAlgorithm.getAlgorithmName()));
            return null;
        }

        Address address = Address.parse(options.getKsFile());
        String alias = options.getKeyAlias();
        String pin = options.getKeyPasswdStr() != null ? options.getKeyPasswdStr() : "";
        if (address == null || alias == null || !isSafeField(alias) || !isSafeField(pin)) {
            LOGGER.severe(RES.get("extcsp.invalidrequest"));
            return null;
        }

        final MessageDigest messageDigestInner;
        try {
            messageDigestInner = MessageDigest.getInstance(hashAlgorithm.getAlgorithmName());
        } catch (NoSuchAlgorithmException e) {
            return null;
        }
        byte[] hashInner = messageDigestInner.digest(fingerprint);
        String hex = Hex.toHexString(hashInner).toUpperCase();

        String signingRequest = ">" + alias + ":" + pin + "|\n>" + newCmdId() + ":SIGN:" + hex + "|";

        try {
            String line = readRequest(address.host, address.port, signingRequest);
            if (line == null) {
                LOGGER.severe(RES.get("extcsp.nosignature"));
                return null;
            }
            String[] signatureParts = line.split(":");
            if (signatureParts.length < 2) {
                LOGGER.severe(RES.get("extcsp.nosignature"));
            } else if (signatureParts[1].length() < 5) {
                LOGGER.severe(RES.get("extcsp.nosignatureerr", signatureParts[1]));
            } else {
                return Hex.decode(signatureParts[1]);
            }
        } catch (UnknownHostException ex) {
            LOGGER.severe(RES.get("extcsp.nohost", address.host, ex.getMessage()));
        } catch (IOException ex) {
            LOGGER.severe(RES.get("extcsp.iohost", ex.getMessage()));
        } catch (DecoderException ex) {
            LOGGER.severe(RES.get("extcsp.nosignatureerr", ex.getMessage()));
        }
        return null;
    }

    /**
     * Query the crypto provider and return a list of aliases available.
     *
     * @param options - command line / GUI provided options like keystore, PIN/password, alias, ...
     * @return LinkedList<String> - a list of names
     * @throws NullPointerException - when the list can't be created
     */
    @Override
    public LinkedList<String> getAliasesList(BasicSignerOptions options) throws NullPointerException {
        Address address = Address.parse(options.getKsFile());
        if (address == null) {
            throw new NullPointerException(RES.get("error.keystoreNull"));
        }
        String aliasRequest = ">all readers\n>" + newCmdId() + ":ALIASES";
        try {
            String aliasesRaw = readRequest(address.host, address.port, aliasRequest);
            if (aliasesRaw == null) {
                LOGGER.severe(RES.get("extcsp.noaliases"));
                throw new NullPointerException(RES.get("error.keystoreNull"));
            }
            String[] aliasesResponse = aliasesRaw.split(":");
            LinkedList<String> aliasList = new LinkedList<>();
            if (aliasesResponse.length >= 2) {
                for (String eachAlias : aliasesResponse[1].split("\\|")) {
                    aliasList.add(new String(Base64.decode(eachAlias), StandardCharsets.UTF_8));
                }
            }
            return aliasList;
        } catch (UnknownHostException ex) {
            LOGGER.severe(RES.get("extcsp.nohost", address.host, ex.getMessage()));
        } catch (IOException ex) {
            LOGGER.severe(RES.get("extcsp.iohost", ex.getMessage()));
        } catch (DecoderException ex) {
            LOGGER.severe(RES.get("extcsp.noaliases"));
        }
        throw new NullPointerException(RES.get("error.keystoreNull"));
    }

    /**
     * Makes socket request to the given address and sends the given text challenge. Returns response as a String.
     *
     * @param hostName hostname part of the socket address
     * @param port port part of the socket address
     * @param requestMessage request challenge
     * @return first line of the response as a String
     * @throws IOException when the request fails
     */
    public String readRequest(String hostName, int port, String requestMessage) throws IOException {
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress(hostName, port), CONNECT_TIMEOUT_MS);
            socket.setSoTimeout(READ_TIMEOUT_MS);
            PrintWriter writer = new PrintWriter(new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8),
                    true);
            writer.println(requestMessage);
            Reader reader = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
            return readLine(reader, MAX_RESPONSE_CHARS);
        }
    }

    static String readLine(Reader reader, int maxChars) throws IOException {
        StringBuilder line = new StringBuilder();
        int c;
        while ((c = reader.read()) != -1) {
            if (c == '\n') {
                break;
            }
            if (line.length() >= maxChars) {
                throw new IOException("Response exceeds " + maxChars + " characters");
            }
            line.append((char) c);
        }
        if (c == -1 && line.length() == 0) {
            return null;
        }
        int len = line.length();
        if (len > 0 && line.charAt(len - 1) == '\r') {
            line.setLength(len - 1);
        }
        return line.toString();
    }

    private static int newCmdId() {
        return ThreadLocalRandom.current().nextInt(100000);
    }

    // ':' is left allowed: the server splits "alias:pin" itself, and the CHAIN request carries the alias alone.
    static boolean isSafeField(String value) {
        return value.indexOf('|') < 0 && value.indexOf('\n') < 0 && value.indexOf('\r') < 0;
    }

    static final class Address {
        final String host;
        final int port;

        private Address(String host, int port) {
            this.host = host;
            this.port = port;
        }

        static Address parse(String hostAndPort) {
            if (hostAndPort == null) {
                return null;
            }
            int colon = hostAndPort.lastIndexOf(':');
            if (colon <= 0) {
                return null;
            }
            String host = hostAndPort.substring(0, colon).trim();
            if (host.startsWith("[") && host.endsWith("]")) {
                host = host.substring(1, host.length() - 1);
            }
            if (host.isEmpty()) {
                return null;
            }
            try {
                int port = Integer.parseInt(hostAndPort.substring(colon + 1).trim());
                return port > 0 && port <= 65535 ? new Address(host, port) : null;
            } catch (NumberFormatException e) {
                return null;
            }
        }
    }
}
