package net.sf.jsignpdf.extcsp;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertNull;

import net.sf.jsignpdf.BasicSignerOptions;

import org.junit.Test;

/**
 * Regression tests for {@link CloudFoxy#getSignature} robustness against malformed responses from the
 * remote signing server. Like {@link CloudFoxy#getChain}, a bad response must be logged and reported as a
 * {@code null} signature, never propagate an unchecked exception out of the method.
 */
public class CloudFoxyGetSignatureTest {

    private static final byte[] FINGERPRINT = new byte[] { 1, 2, 3, 4 };

    /** CloudFoxy stub that returns a canned server response instead of opening a socket. */
    private static final class StubCloudFoxy extends CloudFoxy {
        private final String response;

        StubCloudFoxy(String response) {
            this.response = response;
        }

        @Override
        public String readRequest(String hostName, int port, String requestMessage) {
            return response;
        }
    }

    private static BasicSignerOptions options() {
        BasicSignerOptions options = new BasicSignerOptions();
        options.setKsFile("localhost:12345");
        options.setKeyAlias("alias");
        return options;
    }

    /**
     * An odd-length hex payload used to walk off the end of the string in the hex-decoding loop
     * ({@code charAt(i + 1)} with {@code i == len - 1}), throwing StringIndexOutOfBoundsException.
     */
    @Test
    public void oddLengthHexResponseReturnsNullInsteadOfCrashing() {
        CloudFoxy cf = new StubCloudFoxy(">1:ABCDE");
        assertNull(cf.getSignature(options(), FINGERPRINT));
    }

    /** A closed/empty connection yields a null response line, which used to NPE on {@code line.split}. */
    @Test
    public void nullResponseReturnsNullInsteadOfCrashing() {
        CloudFoxy cf = new StubCloudFoxy(null);
        assertNull(cf.getSignature(options(), FINGERPRINT));
    }

    /** A well-formed even-length hex payload must still decode correctly. */
    @Test
    public void validHexResponseIsDecoded() {
        CloudFoxy cf = new StubCloudFoxy(">1:ABCDEF");
        assertArrayEquals(new byte[] { (byte) 0xAB, (byte) 0xCD, (byte) 0xEF },
                cf.getSignature(options(), FINGERPRINT));
    }
}
