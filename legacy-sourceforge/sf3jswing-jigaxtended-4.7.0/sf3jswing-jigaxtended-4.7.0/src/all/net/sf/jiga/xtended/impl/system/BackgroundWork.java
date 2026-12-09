package net.sf.jiga.xtended.impl.system;

import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import java.util.concurrent.TimeoutException;
import net.sf.jiga.xtended.kernel.ThreadWorks;
import net.sf.jiga.xtended.kernel.WorkScheduler;

/**
 * Opt-in background entry point for the framework.
 *
 * <p>THEGAME (including {@code ModelAnimBrowser}) and IMC Browser /
 * ImageMultiConverter can call this without joining a {@link ThreadWorks}
 * FIFO queue. Existing {@code doLater} / {@code doAndWait} ordering is
 * unchanged. Pass a {@link ThreadWorks} owner when cancellation must follow
 * {@link ThreadWorks#cancelAllSchedules()}.
 *
 * <p>The shared scheduler uses daemon threads so a headless test JVM can exit.
 */
public final class BackgroundWork {

    private static final WorkScheduler SHARED = new WorkScheduler("jxa-background");

    private BackgroundWork() {
    }

    /**
     * @param <T> result type
     * @param task required
     * @param timeoutMillis positive timeout
     * @return the task result
     * @throws InterruptedException if the wait is interrupted
     * @throws ExecutionException if the task fails
     * @throws TimeoutException if the timeout elapses
     */
    public static <T> T call(Callable<T> task, long timeoutMillis)
            throws InterruptedException, ExecutionException, TimeoutException {
        return SHARED.callAndWait(task, timeoutMillis);
    }

    /**
     * @param <T> result type
     * @param owner when non-null, work is cancelled with that instance
     * @param task required
     * @param timeoutMillis positive timeout
     * @return the task result
     * @throws InterruptedException if the wait is interrupted
     * @throws ExecutionException if the task fails
     * @throws TimeoutException if the timeout elapses
     */
    public static <T> T call(ThreadWorks owner, Callable<T> task, long timeoutMillis)
            throws InterruptedException, ExecutionException, TimeoutException {
        if (owner == null) {
            return call(task, timeoutMillis);
        }
        return owner.callDetached(task, timeoutMillis);
    }

    /**
     * @param task required
     * @return a future for the shared scheduler
     */
    public static Future<?> submit(Runnable task) {
        return SHARED.submit(task);
    }
}
