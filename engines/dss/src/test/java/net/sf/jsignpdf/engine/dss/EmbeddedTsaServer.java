package net.sf.jsignpdf.engine.dss;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.math.BigInteger;
import java.net.InetSocketAddress;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.KeyStore;
import java.security.Principal;
import java.security.PrivateKey;
import java.security.cert.X509Certificate;
import java.util.Collections;
import java.util.Date;
import java.util.concurrent.atomic.AtomicLong;

import org.bouncycastle.asn1.ASN1ObjectIdentifier;
import org.bouncycastle.asn1.x500.X500Name;
import org.bouncycastle.asn1.x509.AlgorithmIdentifier;
import org.bouncycastle.asn1.x509.BasicConstraints;
import org.bouncycastle.asn1.x509.Extension;
import org.bouncycastle.asn1.x509.ExtendedKeyUsage;
import org.bouncycastle.asn1.x509.GeneralName;
import org.bouncycastle.asn1.x509.GeneralNames;
import org.bouncycastle.asn1.x509.KeyPurposeId;
import org.bouncycastle.cert.X509CertificateHolder;
import org.bouncycastle.cert.X509v3CertificateBuilder;
import org.bouncycastle.cert.jcajce.JcaCertStore;
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter;
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder;
import org.bouncycastle.cms.jcajce.JcaSimpleSignerInfoGeneratorBuilder;
import org.bouncycastle.operator.DigestCalculator;
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder;
import org.bouncycastle.operator.jcajce.JcaDigestCalculatorProviderBuilder;
import org.bouncycastle.tsp.TSPAlgorithms;
import org.bouncycastle.tsp.TimeStampRequest;
import org.bouncycastle.tsp.TimeStampRequestGenerator;
import org.bouncycastle.tsp.TimeStampResponse;
import org.bouncycastle.tsp.TimeStampResponseGenerator;
import org.bouncycastle.tsp.TimeStampTokenGenerator;

import com.sun.net.httpserver.BasicAuthenticator;
import com.sun.net.httpserver.HttpContext;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;
import com.sun.net.httpserver.HttpsConfigurator;
import com.sun.net.httpserver.HttpsExchange;
import com.sun.net.httpserver.HttpsParameters;
import com.sun.net.httpserver.HttpsServer;

import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLParameters;
import javax.net.ssl.TrustManagerFactory;

/**
 * Embedded RFC 3161 TSA server for the DSS engine tests, ported from the {@code jsignpdf-pades}
 * test suite. It runs in-JVM on a random loopback port (no external network), using a self-signed
 * timestamping certificate generated on the fly and BouncyCastle TSP to produce timestamp responses,
 * so level-T signatures can be produced and asserted deterministically.
 */
final class EmbeddedTsaServer {

    private static final String TSA_POLICY_OID = "1.2.3.4.5";

    private HttpServer httpServer;
    private PrivateKey tsaPrivateKey;
    private X509Certificate tsaCertificate;
    private final AtomicLong serialCounter = new AtomicLong(1);
    private String requiredUsername;
    private String requiredPassword;
    private volatile BigInteger lastRequestNonce;
    private volatile String lastRequestImprintAlgOid;
    private volatile int requestCount;
    private volatile boolean echoWrongNonce;
    private X509Certificate requiredClientCertificate;
    private X509Certificate serverCertificate;
    private volatile String lastClientSubject;

    /** @return the nonce carried by the most recent timestamp request, or {@code null} if it had none. */
    /** @return the message-imprint digest algorithm OID of the last request, or {@code null} if none was made. */
    String getLastRequestImprintAlgOid() {
        return lastRequestImprintAlgOid;
    }

    /** @return how many timestamp requests this server has answered. */
    int getRequestCount() {
        return requestCount;
    }

    BigInteger getLastRequestNonce() {
        return lastRequestNonce;
    }

    /**
     * Makes the server answer with a token generated for a <em>different</em> nonce than the one requested,
     * simulating a replayed or mishandled response. A client that checks the echo must reject it.
     */
    void echoWrongNonce(boolean corrupt) {
        this.echoWrongNonce = corrupt;
    }

    /**
     * Makes the server listen on HTTPS and require TLS client authentication with the given certificate (the only
     * one it trusts). Must be called before {@link #start()}. The server's own certificate is self-signed for
     * {@code 127.0.0.1}; clients must trust {@link #getServerCertificate()}.
     */
    void requireClientCertificate(X509Certificate clientCertificate) {
        this.requiredClientCertificate = clientCertificate;
    }

    /** @return the TLS certificate of the HTTPS server, or {@code null} when it runs plain HTTP. */
    X509Certificate getServerCertificate() {
        return serverCertificate;
    }

    /** @return the subject of the client certificate of the last HTTPS request, or {@code null}. */
    String getLastClientSubject() {
        return lastClientSubject;
    }

    /**
     * Configures the server to require HTTP Basic authentication. Must be called before {@link #start()}.
     */
    void requireBasicAuth(String username, String password) {
        this.requiredUsername = username;
        this.requiredPassword = password;
    }

    /**
     * Generates a self-signed RSA key pair and certificate suitable for timestamping, and starts an HTTP
     * server on a random available loopback port.
     */
    void start() throws Exception {
        KeyPairGenerator kpg = KeyPairGenerator.getInstance("RSA");
        kpg.initialize(2048);
        KeyPair keyPair = kpg.generateKeyPair();
        tsaPrivateKey = keyPair.getPrivate();

        // Self-signed certificate with the id-kp-timeStamping extended key usage.
        X500Name subject = new X500Name("CN=Test TSA, O=JSignPdf Test");
        BigInteger serial = BigInteger.valueOf(1);
        Date notBefore = new Date(System.currentTimeMillis() - 24 * 60 * 60 * 1000L);
        Date notAfter = new Date(System.currentTimeMillis() + 365 * 24 * 60 * 60 * 1000L);

        X509v3CertificateBuilder certBuilder = new JcaX509v3CertificateBuilder(
                subject, serial, notBefore, notAfter, subject, keyPair.getPublic());
        certBuilder.addExtension(Extension.basicConstraints, true, new BasicConstraints(false));
        certBuilder.addExtension(Extension.extendedKeyUsage, true,
                new ExtendedKeyUsage(KeyPurposeId.id_kp_timeStamping));

        X509CertificateHolder certHolder = certBuilder.build(
                new JcaContentSignerBuilder("SHA256withRSA").setProvider("BC").build(tsaPrivateKey));
        tsaCertificate = new JcaX509CertificateConverter().setProvider("BC").getCertificate(certHolder);

        if (requiredClientCertificate != null) {
            httpServer = createHttpsServer(keyPair);
        } else {
            httpServer = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        }
        HttpContext context = httpServer.createContext("/tsa", new TsaHandler());
        if (requiredUsername != null) {
            context.setAuthenticator(new BasicAuthenticator("tsa") {
                @Override
                public boolean checkCredentials(String username, String password) {
                    return requiredUsername.equals(username) && requiredPassword.equals(password);
                }
            });
        }
        httpServer.start();
    }

    /** Creates an HTTPS server that needs a client certificate and trusts only {@link #requiredClientCertificate}. */
    private HttpsServer createHttpsServer(KeyPair keyPair) throws Exception {
        X500Name subject = new X500Name("CN=127.0.0.1, O=JSignPdf Test");
        Date notBefore = new Date(System.currentTimeMillis() - 24 * 60 * 60 * 1000L);
        Date notAfter = new Date(System.currentTimeMillis() + 365 * 24 * 60 * 60 * 1000L);
        X509v3CertificateBuilder builder = new JcaX509v3CertificateBuilder(subject, BigInteger.valueOf(2), notBefore,
                notAfter, subject, keyPair.getPublic());
        builder.addExtension(Extension.subjectAlternativeName, false,
                new GeneralNames(new GeneralName(GeneralName.iPAddress, "127.0.0.1")));
        builder.addExtension(Extension.extendedKeyUsage, false, new ExtendedKeyUsage(KeyPurposeId.id_kp_serverAuth));
        serverCertificate = new JcaX509CertificateConverter().setProvider("BC").getCertificate(
                builder.build(new JcaContentSignerBuilder("SHA256withRSA").setProvider("BC").build(keyPair.getPrivate())));

        char[] pwd = "server".toCharArray();
        KeyStore serverKs = KeyStore.getInstance("PKCS12");
        serverKs.load(null, null);
        serverKs.setKeyEntry("server", keyPair.getPrivate(), pwd, new X509Certificate[] { serverCertificate });
        KeyManagerFactory kmf = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
        kmf.init(serverKs, pwd);

        KeyStore trusted = KeyStore.getInstance("PKCS12");
        trusted.load(null, null);
        trusted.setCertificateEntry("client", requiredClientCertificate);
        TrustManagerFactory tmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
        tmf.init(trusted);

        SSLContext sslContext = SSLContext.getInstance("TLS");
        sslContext.init(kmf.getKeyManagers(), tmf.getTrustManagers(), null);
        HttpsServer server = HttpsServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.setHttpsConfigurator(new HttpsConfigurator(sslContext) {
            @Override
            public void configure(HttpsParameters params) {
                SSLParameters sslParams = sslContext.getDefaultSSLParameters();
                sslParams.setNeedClientAuth(true);
                params.setSSLParameters(sslParams);
            }
        });
        return server;
    }

    /** Stops the HTTP server. */
    void stop() {
        if (httpServer != null) {
            httpServer.stop(0);
        }
    }

    /** @return the URL of the running TSA server. */
    String getUrl() {
        int port = httpServer.getAddress().getPort();
        return (requiredClientCertificate != null ? "https" : "http") + "://127.0.0.1:" + port + "/tsa";
    }

    /**
     * @return the self-signed TSA certificate, so tests can pin it as a trust anchor. LTA adds an archive
     *         timestamp whose TSA chain must validate; trusting this (self-signed) certificate satisfies that
     *         without needing revocation data for the timestamp's own chain.
     */
    X509Certificate getCertificate() {
        return tsaCertificate;
    }

    /** HTTP handler that processes RFC 3161 timestamp requests. */
    private final class TsaHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            try {
                if (!"POST".equalsIgnoreCase(exchange.getRequestMethod())) {
                    exchange.sendResponseHeaders(405, -1);
                    return;
                }

                if (exchange instanceof HttpsExchange) {
                    Principal peer = ((HttpsExchange) exchange).getSSLSession().getPeerPrincipal();
                    lastClientSubject = peer != null ? peer.getName() : null;
                }
                final byte[] requestBytes;
                try (InputStream is = exchange.getRequestBody()) {
                    requestBytes = is.readAllBytes();
                }

                TimeStampRequest tsRequest = new TimeStampRequest(requestBytes);
                lastRequestNonce = tsRequest.getNonce();
                lastRequestImprintAlgOid = tsRequest.getMessageImprintAlgOID().getId();
                requestCount++;
                if (echoWrongNonce && tsRequest.getNonce() != null) {
                    TimeStampRequestGenerator regen = new TimeStampRequestGenerator();
                    regen.setCertReq(true);
                    tsRequest = regen.generate(
                            new ASN1ObjectIdentifier(tsRequest.getMessageImprintAlgOID().getId()),
                            tsRequest.getMessageImprintDigest(),
                            tsRequest.getNonce().add(BigInteger.ONE));
                }

                // SHA-1 digest calculator, used internally by the token generator for serial-number hashing.
                DigestCalculator digestCalculator = new JcaDigestCalculatorProviderBuilder().setProvider("BC").build()
                        .get(new AlgorithmIdentifier(new ASN1ObjectIdentifier("1.3.14.3.2.26")));

                TimeStampTokenGenerator tokenGenerator = new TimeStampTokenGenerator(
                        new JcaSimpleSignerInfoGeneratorBuilder()
                                .setProvider("BC")
                                .build("SHA256withRSA", tsaPrivateKey, tsaCertificate),
                        digestCalculator,
                        new ASN1ObjectIdentifier(TSA_POLICY_OID));

                tokenGenerator.addCertificates(new JcaCertStore(Collections.singletonList(tsaCertificate)));

                TimeStampResponseGenerator responseGenerator = new TimeStampResponseGenerator(
                        tokenGenerator, TSPAlgorithms.ALLOWED);

                BigInteger serialNumber = BigInteger.valueOf(serialCounter.getAndIncrement());
                TimeStampResponse tsResponse = responseGenerator.generate(tsRequest, serialNumber, new Date());

                byte[] responseBytes = tsResponse.getEncoded();
                exchange.getResponseHeaders().set("Content-Type", "application/timestamp-reply");
                exchange.sendResponseHeaders(200, responseBytes.length);
                try (OutputStream os = exchange.getResponseBody()) {
                    os.write(responseBytes);
                }
            } catch (Exception e) {
                exchange.sendResponseHeaders(500, -1);
            }
        }
    }
}
