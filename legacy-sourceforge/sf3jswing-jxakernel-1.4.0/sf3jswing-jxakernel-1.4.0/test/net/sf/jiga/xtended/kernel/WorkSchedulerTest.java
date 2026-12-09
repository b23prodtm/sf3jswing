package net.sf.jiga.xtended.kernel;

import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.After;
import org.junit.Assert;
import org.junit.Before;
import org.junit.Test;

/**
 * Headless contract for the opt-in scheduler used by the framework,
 * THEGAME / ModelAnimBrowser and IMC Browser / ImageMultiConverter.
 */
public class WorkSchedulerTest {

    private WorkScheduler scheduler;

    @Before
    public void setUp() {
        scheduler = new WorkScheduler("test", 2);
    }

    @After
    public void tearDown() {
        scheduler.close();
    }

    @Test
    public void callAndWaitReturnsValue() throws Exception {
        String value = scheduler.callAndWait(new Callable<String>() {
            @Override
            public String call() {
                return "ok";
            }
        }, 1000L);
        Assert.assertEquals("ok", value);
    }

    @Test
    public void timeoutCancelsTask() throws Exception {
        try {
            scheduler.callAndWait(new Callable<String>() {
                @Override
                public String call() throws Exception {
                    Thread.sleep(5000L);
                    return "late";
                }
            }, 50L);
            Assert.fail("expected timeout");
        } catch (TimeoutException expected) {
            Assert.assertNotNull(expected);
        }
        String value = scheduler.callAndWait(new Callable<String>() {
            @Override
            public String call() {
                return "again";
            }
        }, 1000L);
        Assert.assertEquals("again", value);
    }

    @Test
    public void cancelInterruptsStartedTask() throws Exception {
        final CountDownLatch started = new CountDownLatch(1);
        final AtomicBoolean interrupted = new AtomicBoolean(false);
        java.util.concurrent.Future<?> future = scheduler.submit(new Runnable() {
            @Override
            public void run() {
                started.countDown();
                try {
                    Thread.sleep(5000L);
                } catch (InterruptedException ex) {
                    interrupted.set(true);
                    Thread.currentThread().interrupt();
                }
            }
        });
        Assert.assertTrue(started.await(2L, TimeUnit.SECONDS));
        Assert.assertTrue(future.cancel(true));
        for (int i = 0; i < 20 && !interrupted.get(); i++) {
            Thread.sleep(25L);
        }
        Assert.assertTrue(interrupted.get());
    }

    @Test
    public void threadsAreDaemon() throws Exception {
        final AtomicReference<Boolean> daemon = new AtomicReference<Boolean>();
        scheduler.callAndWait(new Callable<Void>() {
            @Override
            public Void call() {
                daemon.set(Boolean.valueOf(Thread.currentThread().isDaemon()));
                return null;
            }
        }, 1000L);
        Assert.assertEquals(Boolean.TRUE, daemon.get());
    }

    @Test
    public void supplyAsyncCompletes() throws Exception {
        String value = scheduler.supplyAsync(new Callable<String>() {
            @Override
            public String call() {
                return "async";
            }
        }).get(1L, TimeUnit.SECONDS);
        Assert.assertEquals("async", value);
    }

    @Test
    public void rejectsNullAndClosedScheduler() {
        try {
            scheduler.submit((Runnable) null);
            Assert.fail("null task");
        } catch (IllegalArgumentException expected) {
            Assert.assertNotNull(expected);
        }
        scheduler.close();
        try {
            scheduler.submit(new Runnable() {
                @Override
                public void run() {
                }
            });
            Assert.fail("closed scheduler");
        } catch (IllegalStateException expected) {
            Assert.assertNotNull(expected);
        }
    }

    @Test
    public void rejectsNonPositiveTimeout() throws Exception {
        try {
            scheduler.callAndWait(new Callable<String>() {
                @Override
                public String call() {
                    return "no";
                }
            }, 0L);
            Assert.fail("timeout");
        } catch (IllegalArgumentException expected) {
            Assert.assertNotNull(expected);
        } catch (ExecutionException ex) {
            Assert.fail(ex.toString());
        }
    }
}
