package app.moviso.tmdb4j;

import java.time.Duration;
import java.util.ArrayDeque;
import java.util.Iterator;
import java.util.NoSuchElementException;
import java.util.Objects;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import app.moviso.tmdb4j.tools.appendtoresponse.MovieAppendToResponse;

/**
 * Lazy movie details in input order. All methods belong to one consumer thread.
 * Close the cursor when leaving the loop early. The caller retains ownership of the input iterator.
 * Custom readers must support interruption and the source must not block indefinitely.
 */
public final class MovieDetailCursor implements AutoCloseable {
    private final MovieDetailBatch batch;
    private final Iterator<Integer> source;
    private final int window;
    private final long deadline;
    private final ArrayDeque<Future<MovieDetailResult>> pending = new ArrayDeque<>();

    private boolean started;
    private boolean closed;

    MovieDetailCursor(TmdbMovies movies, Iterator<Integer> movieIds, String language, int parallelism,
                      Duration timeout, MovieAppendToResponse[] sections) {
        if (timeout.isNegative() || timeout.isZero() || timeout.compareTo(Duration.ofDays(1)) > 0) {
            throw new IllegalArgumentException("Batch timeout must be positive and at most one day");
        }
        deadline = System.nanoTime() + timeout.toNanos();
        source = Objects.requireNonNull(movieIds, "movieIds");
        window = parallelism;
        batch = new MovieDetailBatch(movies, language, parallelism, sections);
    }

    /**
     * Checks for buffered results or more input without pulling another ID.
     *
     * @return false after exhaustion or close
     * @throws InterruptedException if the consumer is interrupted
     * @throws TimeoutException if the batch deadline passes before the next read
     */
    public boolean hasNext() throws InterruptedException, TimeoutException {
        if (closed) {

            return false;
        }
        try {
            remaining();
            boolean more = !pending.isEmpty() || !batch.keyRejected() && source.hasNext();
            remaining();
            if (!more) {
                close();
            }

            return more;
        }
        catch (InterruptedException | TimeoutException | RuntimeException | Error failure) {
            close();
            throw failure;
        }
    }

    /**
     * Pulls up to one window of IDs and delivers the oldest result. A movie-specific error is a regular result.
     *
     * @return the next outcome, including duplicates
     * @throws NoSuchElementException if the cursor is closed or exhausted
     * @throws InterruptedException if the consumer is interrupted, after cancelling outstanding reads
     * @throws TimeoutException if the entire batch exceeds its time budget
     */
    public MovieDetailResult next() throws InterruptedException, TimeoutException {
        if (!hasNext()) {
            throw new NoSuchElementException();
        }
        try {
            if (!started) {
                batch.cancelAt(deadline);
                started = true;
            }
            while (pending.size() < window && !batch.keyRejected() && source.hasNext()) {
                remaining();
                int id = source.next();
                remaining();
                pending.addLast(batch.submit(id));
            }
            var result = pending.getFirst().get(remaining(), TimeUnit.NANOSECONDS);
            remaining();
            pending.removeFirst();

            return result;
        }
        catch (ExecutionException error) {
            close();
            remaining();
            throw MovieDetailBatch.propagate(error);
        }
        catch (RuntimeException error) {
            close();
            remaining();
            throw error;
        }
        catch (InterruptedException | TimeoutException | Error failure) {
            close();
            throw failure;
        }
    }

    private long remaining() throws InterruptedException, TimeoutException {
        MovieDetailBatch.checkInterrupted();
        long nanos = deadline - System.nanoTime();
        if (nanos <= 0) {
            throw new TimeoutException("Movie batch deadline exceeded");
        }

        return nanos;
    }

    /**
     * Cancels and joins all remaining reads. This operation is idempotent.
     */
    @Override
    public void close() {
        if (!closed) {
            closed = true;
            batch.close();
            pending.clear();
        }
    }
}
