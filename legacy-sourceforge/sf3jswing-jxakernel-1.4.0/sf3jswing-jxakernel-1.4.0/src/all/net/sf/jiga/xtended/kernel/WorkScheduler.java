package net.sf.jiga.xtended.kernel;

import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Bounded daemon executor for work that must not join a {@link ThreadWorks}
 * FIFO queue.
 *
 * <p>Java 8 compatible. The pool is capped so callers do not spawn one thread
 * per task the way {@code ThreadWorks} still does. Do not nest
 * {@link #callAndWait(Callable, long)} on the same instance: a fixed pool can
 * deadlock if every worker waits for another task on that same pool.
 *
 * <p>This type does not touch Swing. Headless tests and THEGAME / IMC Browser
 * can share it. Closing the scheduler interrupts queued and running tasks.
 */
public final class WorkScheduler implements AutoCloseable {

    private final String name;
    private final ExecutorService executor;

    /**
     * @param name thread-name prefix, required
     */
    public WorkScheduler(String name) {
        this(name, defaultPoolSize());
    }

    /**
     * @param name thread-name prefix, required
     * @param poolSize at least 1
     */
    public WorkScheduler(String name, int poolSize) {
        if (name == null || name.trim().isEmpty()) {
            throw new IllegalArgumentException("name");
        }
        if (poolSize < 1) {
            throw new IllegalArgumentException("poolSize");
        }
        this.name = name;
        final AtomicInteger sequence = new AtomicInteger();
        final String prefix = "WS-" + name + "-";
        ThreadFactory factory = new ThreadFactory() {
            @Override
            public Thread newThread(Runnable runnable) {
                Thread thread = new Thread(runnable, prefix + sequence.incrementAndGet());
                thread.setDaemon(true);
                return thread;
            }
        };
        this.executor = Executors.newFixedThreadPool(poolSize, factory);
    }

    /**
     * @return a pool size between 1 and 4
     */
    public static int defaultPoolSize() {
        return Math.max(1, Math.min(4, Runtime.getRuntime().availableProcessors()));
    }

    /**
     * @param task required
     * @return a future for the detached task
     */
    public Future<?> submit(Runnable task) {
        if (task == null) {
            throw new IllegalArgumentException("task");
        }
        try {
            return executor.submit(task);
        } catch (RejectedExecutionException ex) {
            throw new IllegalStateException("scheduler is closed: " + name, ex);
        }
    }

    /**
     * @param <T> result type
     * @param task required
     * @return a future for the detached task
     */
    public <T> Future<T> submit(Callable<T> task) {
        if (task == null) {
            throw new IllegalArgumentException("task");
        }
        try {
            return executor.submit(task);
        } catch (RejectedExecutionException ex) {
            throw new IllegalStateException("scheduler is closed: " + name, ex);
        }
    }

    /**
     * Java 8 composition entry point. The returned future completes on a pool
     * thread. Rejection after {@link #close()} completes the future
     * exceptionally instead of throwing.
     *
     * @param <T> result type
     * @param task required
     * @return a future completed by {@code task}
     */
    public <T> CompletableFuture<T> supplyAsync(final Callable<T> task) {
        if (task == null) {
            throw new IllegalArgumentException("task");
        }
        final CompletableFuture<T> future = new CompletableFuture<T>();
        try {
            executor.execute(new Runnable() {
                @Override
                public void run() {
                    try {
                        future.complete(task.call());
                    } catch (Throwable ex) {
                        future.completeExceptionally(ex);
                    }
                }
            });
        } catch (RejectedExecutionException ex) {
            future.completeExceptionally(ex);
        }
        return future;
    }

    /**
     * Runs {@code task} and waits up to {@code timeoutMillis}. On timeout or
     * interruption the task is cancelled with an interrupt.
     *
     * @param <T> result type
     * @param task required
     * @param timeoutMillis positive timeout
     * @return the task result
     * @throws InterruptedException if the wait is interrupted
     * @throws ExecutionException if the task fails
     * @throws TimeoutException if the timeout elapses
     */
    public <T> T callAndWait(Callable<T> task, long timeoutMillis)
            throws InterruptedException, ExecutionException, TimeoutException {
        if (timeoutMillis <= 0L) {
            throw new IllegalArgumentException("timeoutMillis");
        }
        Future<T> future = submit(task);
        try {
            return future.get(timeoutMillis, TimeUnit.MILLISECONDS);
        } catch (TimeoutException ex) {
            future.cancel(true);
            throw ex;
        } catch (InterruptedException ex) {
            future.cancel(true);
            throw ex;
        }
    }

    /**
     * @return the scheduler name
     */
    public String getName() {
        return name;
    }

    /**
     * Interrupts running tasks and rejects new ones.
     */
    @Override
    public void close() {
        executor.shutdownNow();
    }
}
