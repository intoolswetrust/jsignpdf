package net.sf.jsignpdf.engine.dss;

import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import eu.europa.esig.dss.service.http.commons.CommonsDataLoader;

/**
 * One request-timeout scheduler shared by every DSS {@link CommonsDataLoader} the engine creates.
 *
 * <p>
 * Left alone, each {@code CommonsDataLoader} (and its {@code TimestampDataLoader} / {@code OCSPDataLoader}
 * subclasses) lazily starts its own {@link ScheduledThreadPoolExecutor} on the first HTTP call, built with the
 * default thread factory and never shut down. Those threads are non-daemon, so after a DSS signing that went
 * online (TSA, OCSP, CRL, AIA, trusted lists) the JavaFX GUI kept the JVM alive once its window was closed, and
 * every further signing in the same session leaked another one.
 * </p>
 *
 * <p>
 * The shared executor runs daemon threads that time out when idle. Its tasks only abort an HTTP request that
 * overran the configured timeout, so a single thread is enough, and nothing is lost if the JVM exits meanwhile.
 * </p>
 */
final class DataLoaderTimeouts {

    private static final AtomicInteger THREAD_COUNTER = new AtomicInteger();

    private static final ScheduledThreadPoolExecutor EXECUTOR = createExecutor();

    private DataLoaderTimeouts() {
    }

    /**
     * Makes the loader schedule its request timeouts on the shared daemon executor.
     *
     * @param loader the loader to configure
     * @return the same loader, for chaining
     */
    static <T extends CommonsDataLoader> T configure(T loader) {
        loader.setRequestTimeoutExecutor(EXECUTOR);
        return loader;
    }

    /** Package-private for tests. */
    static ScheduledThreadPoolExecutor executor() {
        return EXECUTOR;
    }

    private static ScheduledThreadPoolExecutor createExecutor() {
        final ScheduledThreadPoolExecutor executor = new ScheduledThreadPoolExecutor(1, r -> {
            final Thread t = new Thread(r, "jsignpdf-dss-request-timeout-" + THREAD_COUNTER.incrementAndGet());
            t.setDaemon(true);
            return t;
        });
        executor.setRemoveOnCancelPolicy(true);
        executor.setKeepAliveTime(30, TimeUnit.SECONDS);
        executor.allowCoreThreadTimeOut(true);
        return executor;
    }
}
