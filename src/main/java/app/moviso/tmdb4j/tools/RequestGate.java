package app.moviso.tmdb4j.tools;

import java.time.Duration;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * One admission gate per client. Both initial calls and retries must pass it.
 * Never sleep with the scheduler lock held or reserve a future slot for an interrupted caller.
 */
final class RequestGate {
    // Only the head of the FIFO queue tracks the next start. The other callers wait without
    // repeatedly waking and competing with the same unlucky request at every tick.
    private final Semaphore turn = new Semaphore(1, true);
    private final Semaphore slots;
    private final long intervalNanos;
    private long nextStart = System.nanoTime();

    RequestGate(TmdbClientOptions options) {
        slots = new Semaphore(options.maxConcurrentRequests());
        intervalNanos = Math.ceilDiv(1_000_000_000L, options.requestsPerSecond());
    }

    void acquire(long deadline) throws InterruptedException, TimeoutException {
        if (!turn.tryAcquire(remaining(deadline), TimeUnit.NANOSECONDS)) {
            throw new TimeoutException();
        }
        try {
            admit(deadline);
        }
        finally {
            turn.release();
        }
    }

    private void admit(long deadline) throws InterruptedException, TimeoutException {
        if (!slots.tryAcquire(remaining(deadline), TimeUnit.NANOSECONDS)) {
            throw new TimeoutException();
        }
        try {
            while (true) {
                long delay;
                synchronized (this) {
                    long now = System.nanoTime();
                    delay = nextStart - now;
                    if (delay <= 0) {
                        remaining(deadline);
                        nextStart = now + intervalNanos;
                        break;
                    }
                    if (delay >= deadline - now) {
                        throw new TimeoutException();
                    }
                }
                TimeUnit.NANOSECONDS.sleep(delay);
            }
        }
        catch (InterruptedException | TimeoutException error) {
            slots.release();
            throw error;
        }
    }

    synchronized void coolDown(Duration wait) {
        long now = System.nanoTime();
        long nanos = Math.min(TimeUnit.NANOSECONDS.convert(wait), Long.MAX_VALUE / 2);
        if (nanos > nextStart - now) {
            nextStart = now + nanos;
        }
    }

    void release() {
        slots.release();
    }

    static long remaining(long deadline) throws TimeoutException {
        long nanos = deadline - System.nanoTime();
        if (nanos <= 0) {
            throw new TimeoutException();
        }

        return nanos;
    }
}
