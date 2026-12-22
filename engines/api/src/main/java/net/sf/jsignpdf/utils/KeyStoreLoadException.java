package net.sf.jsignpdf.utils;

/**
 * A keystore cannot be opened. The message is user-facing and names the keystore type and the cause.
 */
public class KeyStoreLoadException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public KeyStoreLoadException(String message, Throwable cause) {
        super(message, cause);
    }
}
