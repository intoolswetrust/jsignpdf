package net.sf.jsignpdf.extcsp;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.StringReader;
import java.io.PrintWriter;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;
import java.util.concurrent.CompletableFuture;

import org.junit.Test;

import net.sf.jsignpdf.BasicSignerOptions;

public class CloudFoxyTest {

    private static final byte[] FINGERPRINT = new byte[] { 1, 2, 3, 4 };

    private static final class StubCloudFoxy extends CloudFoxy {
        private final String response;
        private String lastRequest;

        StubCloudFoxy(String response) {
            this.response = response;
        }

        @Override
        public String readRequest(String hostName, int port, String requestMessage) {
            lastRequest = requestMessage;
            return response;
        }
    }

    private static BasicSignerOptions options() {
        BasicSignerOptions options = new BasicSignerOptions();
        options.setKsFile("localhost:12345");
        options.setKeyAlias("alias");
        return options;
    }

    @Test
    public void signatureNullResponse() {
        assertNull(new StubCloudFoxy(null).getSignature(options(), FINGERPRINT));
    }

    @Test
    public void signatureOddLengthHex() {
        assertNull(new StubCloudFoxy(">1:ABCDE").getSignature(options(), FINGERPRINT));
    }

    @Test
    public void signatureNonHex() {
        assertNull(new StubCloudFoxy(">1:ABCDXZ").getSignature(options(), FINGERPRINT));
    }

    @Test
    public void signatureMissingPayload() {
        assertNull(new StubCloudFoxy(">1").getSignature(options(), FINGERPRINT));
    }

    @Test
    public void signatureValidHex() {
        assertArrayEquals(new byte[] { (byte) 0xAB, (byte) 0xCD, (byte) 0xEF },
                new StubCloudFoxy(">1:ABCDEF").getSignature(options(), FINGERPRINT));
    }

    @Test
    public void signatureRequestWithoutPin() {
        StubCloudFoxy cf = new StubCloudFoxy(">1:ABCDEF");
        cf.getSignature(options(), FINGERPRINT);
        assertTrue(cf.lastRequest, cf.lastRequest.matches(">alias:\\|\n>\\d+:SIGN:[0-9A-F]{64}\\|"));
    }

    @Test
    public void signatureRequestWithPin() {
        BasicSignerOptions options = options();
        options.setKeyPasswd("1234".toCharArray());
        StubCloudFoxy cf = new StubCloudFoxy(">1:ABCDEF");
        cf.getSignature(options, FINGERPRINT);
        assertTrue(cf.lastRequest, cf.lastRequest.matches(">alias:1234\\|\n>\\d+:SIGN:[0-9A-F]{64}\\|"));
    }

    @Test
    public void signatureRejectsProtocolCharsInAliasAndPin() {
        BasicSignerOptions options = options();
        options.setKeyAlias("alias|\n>1:ALIASES");
        StubCloudFoxy cf = new StubCloudFoxy(">1:ABCDEF");
        assertNull(cf.getSignature(options, FINGERPRINT));
        assertNull(cf.lastRequest);

        options = options();
        options.setKeyPasswd("12|34".toCharArray());
        assertNull(cf.getSignature(options, FINGERPRINT));
        assertNull(cf.lastRequest);
    }

    @Test
    public void signatureRejectsInvalidAddress() {
        BasicSignerOptions options = options();
        options.setKsFile("localhost");
        StubCloudFoxy cf = new StubCloudFoxy(">1:ABCDEF");
        assertNull(cf.getSignature(options, FINGERPRINT));
        options.setKsFile("localhost:notaport");
        assertNull(cf.getSignature(options, FINGERPRINT));
        assertNull(cf.lastRequest);
    }

    @Test
    public void chainNullResponse() {
        assertNull(new StubCloudFoxy(null).getChain(options()));
    }

    @Test
    public void chainInvalidBase64() {
        assertNull(new StubCloudFoxy(">1:@@@@@@@@").getChain(options()));
    }

    @Test
    public void aliasesDecoded() {
        String response = ">1:" + b64("Reader A") + "|" + b64("Čtečka B");
        List<String> aliases = new StubCloudFoxy(response).getAliasesList(options());
        assertEquals(List.of("Reader A", "Čtečka B"), aliases);
    }

    @Test(expected = NullPointerException.class)
    public void aliasesNullResponse() {
        new StubCloudFoxy(null).getAliasesList(options());
    }

    @Test
    public void addressParse() {
        assertNull(CloudFoxy.Address.parse(null));
        assertNull(CloudFoxy.Address.parse("host"));
        assertNull(CloudFoxy.Address.parse(":80"));
        assertNull(CloudFoxy.Address.parse("host:0"));
        assertNull(CloudFoxy.Address.parse("host:70000"));
        CloudFoxy.Address address = CloudFoxy.Address.parse("host:8080");
        assertEquals("host", address.host);
        assertEquals(8080, address.port);
        address = CloudFoxy.Address.parse("[::1]:8080");
        assertEquals("::1", address.host);
        assertEquals(8080, address.port);
    }

    @Test
    public void readLineBounded() throws Exception {
        assertEquals(">1:OK", CloudFoxy.readLine(new StringReader(">1:OK\r\nrest"), 10));
        assertEquals("", CloudFoxy.readLine(new StringReader("\n"), 10));
        assertNull(CloudFoxy.readLine(new StringReader(""), 10));
        assertEquals("0123456789", CloudFoxy.readLine(new StringReader("0123456789"), 10));
        assertThrows(IOException.class, () -> CloudFoxy.readLine(new StringReader("0123456789A"), 10));
    }

    @Test
    public void safeField() {
        assertTrue(CloudFoxy.isSafeField("alias:with colon"));
        assertFalse(CloudFoxy.isSafeField("a|b"));
        assertFalse(CloudFoxy.isSafeField("a\nb"));
        assertFalse(CloudFoxy.isSafeField("a\rb"));
    }

    @Test
    public void readRequestRoundTrip() throws Exception {
        try (ServerSocket server = new ServerSocket(0)) {
            CompletableFuture<String> received = CompletableFuture.supplyAsync(() -> {
                try (Socket s = server.accept();
                        BufferedReader in = new BufferedReader(
                                new InputStreamReader(s.getInputStream(), StandardCharsets.UTF_8));
                        PrintWriter out = new PrintWriter(s.getOutputStream(), true)) {
                    String line = in.readLine();
                    out.println(">1:OK");
                    return line;
                } catch (Exception e) {
                    throw new IllegalStateException(e);
                }
            });
            assertEquals(">1:OK", new CloudFoxy().readRequest("localhost", server.getLocalPort(), ">ping"));
            assertEquals(">ping", received.get());
        }
    }

    private static String b64(String value) {
        return Base64.getEncoder().encodeToString(value.getBytes(StandardCharsets.UTF_8));
    }
}
