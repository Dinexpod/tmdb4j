package app.moviso.tmdb4j;

import java.net.URI;
import java.time.Duration;
import java.util.Iterator;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import app.moviso.tmdb4j.model.core.responses.TmdbResponseException;
import app.moviso.tmdb4j.tools.TmdbOutcome;
import app.moviso.tmdb4j.tools.TmdbResponseCode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Timeout(15)
class MovieDetailCursorTest {
    private static final Duration BUDGET = Duration.ofSeconds(10);

    @Test
    void limitsUndeliveredIdsEvenWhenLaterReadsFinishFirst() throws InterruptedException, TimeoutException {
        var ids = new CountingIds(List.of(1, 2, 3, 1));
        var second = new CountDownLatch(1);
        var movies = new TmdbApi((url, body, method) -> {
            int id = movieId(url);
            if (id == 1) {
                await(second);
            }
            if (id == 2) {
                second.countDown();
                throw new TmdbResponseException(TmdbResponseCode.INVALID_TOKEN);
            }

            return "{\"id\":" + id + "}";
        }).getMovies();

        try (var cursor = movies.openDetailsBatch(ids, null, 2, BUDGET)) {
            assertTrue(cursor.hasNext());
            assertTrue(cursor.hasNext());
            assertEquals(0, ids.pulled);
            assertEquals(1, assertInstanceOf(MovieDetailResult.Success.class, cursor.next()).movieId());
            assertEquals(2, ids.pulled);
            var failure = assertInstanceOf(MovieDetailResult.Failure.class, cursor.next());
            assertEquals(2, failure.movieId());
            assertEquals(3, ids.pulled);
            assertEquals(3, assertInstanceOf(MovieDetailResult.Success.class, cursor.next()).movieId());
            assertEquals(4, ids.pulled);
            assertEquals(1, assertInstanceOf(MovieDetailResult.Success.class, cursor.next()).movieId());
            assertFalse(cursor.hasNext());
            assertThrows(NoSuchElementException.class, cursor::next);
        }
    }

    @Test
    void closingEarlyInterruptsAndJoinsPendingReadsWithoutConsumingMoreIds() throws InterruptedException, TimeoutException {
        var ids = new CountingIds(List.of(1, 2, 3, 4));
        var started = new CountDownLatch(1);
        var stopped = new CountDownLatch(1);
        var movies = withBlockedSecondRead(started, stopped);
        var cursor = movies.openDetailsBatch(ids, null, 2, BUDGET);
        try (cursor) {
            assertEquals(1, cursor.next().movieId());
        }
        cursor.close();
        assertEquals(0, stopped.getCount());
        assertFalse(cursor.hasNext());
        assertEquals(2, ids.pulled);
    }

    @Test
    void deadlineIncludesTimeWhileConsumerIsIdle() throws InterruptedException, TimeoutException {
        var started = new CountDownLatch(1);
        var stopped = new CountDownLatch(1);
        var movies = withBlockedSecondRead(started, stopped);
        try (var cursor = movies.openDetailsBatch(List.of(1, 2).iterator(), null, 2, Duration.ofSeconds(1))) {
            assertEquals(1, cursor.next().movieId());
            assertTrue(stopped.await(4, TimeUnit.SECONDS));
            assertThrows(TimeoutException.class, cursor::next);
            assertFalse(cursor.hasNext());
        }
    }

    @Test
    void timedWaitForFirstResultCancelsOutstandingWork() throws InterruptedException, TimeoutException {
        var stopped = new CountDownLatch(1);
        var movies = withBlockedSecondRead(new CountDownLatch(1), stopped);
        try (var cursor = movies.openDetailsBatch(List.of(2, 3).iterator(), null, 1, Duration.ofMillis(500))) {
            assertThrows(TimeoutException.class, cursor::next);
            assertEquals(0, stopped.getCount());
            assertFalse(cursor.hasNext());
        }
    }

    @Test
    void sourceFailureClosesTheWindow() throws InterruptedException, TimeoutException {
        Iterator<Integer> failing = new Iterator<>() {
            private boolean first = true;

            @Override
            public boolean hasNext() {

                return true;
            }

            @Override
            public Integer next() {
                if (!first) {
                    throw new IllegalStateException("Source failed");
                }
                first = false;

                return 1;
            }
        };
        var movies = new TmdbApi((url, body, method) -> "{\"id\":1}").getMovies();
        try (var cursor = movies.openDetailsBatch(failing, null, 2, BUDGET)) {
            assertThrows(IllegalStateException.class, cursor::next);
            assertFalse(cursor.hasNext());
        }
        assertThrows(IllegalArgumentException.class, () -> movies.openDetailsBatch(failing, null, 1, Duration.ZERO));
    }

    @Test
    void consumerInterruptionCleansUpBeforeThrowing() throws InterruptedException {
        var started = new CountDownLatch(1);
        var stopped = new CountDownLatch(1);
        var joined = new AtomicBoolean();
        var movies = withBlockedSecondRead(started, stopped);
        Thread consumer = Thread.startVirtualThread(() -> {
            try (var cursor = movies.openDetailsBatch(List.of(2, 3).iterator(), null, 1, BUDGET)) {
                assertThrows(InterruptedException.class, cursor::next);
                joined.set(stopped.getCount() == 0);
            }
        });
        try {
            assertTrue(started.await(4, TimeUnit.SECONDS));
            consumer.interrupt();
            assertTrue(consumer.join(Duration.ofSeconds(3)));
            assertTrue(joined.get());
        }
        finally {
            consumer.interrupt();
        }
    }

    @ParameterizedTest
    @EnumSource(value = TmdbResponseCode.class, names = {"INVALID_API_KEY", "SUSPENDED_API_KEY"})
    void rejectedKeySkipsRemainingListPositionsOnlyInThatBatch(TmdbResponseCode code) throws InterruptedException {
        var calls = new AtomicInteger();
        var movies = new TmdbApi((url, body, method) -> {
            if (calls.incrementAndGet() == 1) {
                throw rejectedKey(code);
            }

            return "{\"id\":" + movieId(url) + "}";
        }).getMovies();

        var ids = List.of(1, 2, 2, 3, 4);
        var results = movies.getDetailsBatch(ids, null, 1);
        assertEquals(1, calls.get());
        assertEquals(ids, results.stream().map(MovieDetailResult::movieId).toList());
        for (int i = 0; i < ids.size(); i++) {
            var failure = assertInstanceOf(MovieDetailResult.Failure.class, results.get(i));
            var error = assertInstanceOf(TmdbResponseException.class, failure.error());
            assertEquals(code, error.getResponseCode());
            assertEquals(TmdbOutcome.REJECTED, error.getOutcome());
            assertEquals(i == 0 ? 1 : 0, error.getAttempts());
            assertEquals(i == 0 ? 401 : 0, error.getHttpStatus());
        }
        assertInstanceOf(MovieDetailResult.Success.class, movies.getDetailsBatch(List.of(4), null, 1).getFirst());
        assertEquals(2, calls.get());
    }

    @Test
    void rejectedKeyDrainsAlreadyRunningReadsAndStopsTheSource() throws InterruptedException, TimeoutException {
        var ids = new CountingIds(List.of(1, 2, 3, 4));
        var second = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        var movies = new TmdbApi((url, body, method) -> {
            if (movieId(url) == 1) {
                await(second);
                throw rejectedKey(TmdbResponseCode.INVALID_API_KEY);
            }
            second.countDown();
            await(release);

            return "{\"id\":2}";
        }).getMovies();

        try (var cursor = movies.openDetailsBatch(ids, null, 2, BUDGET)) {
            assertInstanceOf(MovieDetailResult.Failure.class, cursor.next());
            release.countDown();
            assertEquals(2, assertInstanceOf(MovieDetailResult.Success.class, cursor.next()).movieId());
            assertFalse(cursor.hasNext());
            assertEquals(2, ids.pulled);
        }
    }

    private static TmdbResponseException rejectedKey(TmdbResponseCode code) {

        return new TmdbResponseException("Key rejected", code, TmdbOutcome.REJECTED, 401, 1, null);
    }

    private static TmdbMovies withBlockedSecondRead(CountDownLatch started, CountDownLatch stopped) {

        return new TmdbApi((url, body, method) -> {
            if (movieId(url) == 1) {
                await(started);

                return "{\"id\":1}";
            }
            started.countDown();
            try {
                await(new CountDownLatch(1));
                throw new AssertionError("Expected cancellation");
            }
            finally {
                stopped.countDown();
            }
        }).getMovies();
    }

    private static int movieId(String url) {

        return Integer.parseInt(URI.create(url).getPath().substring("/3/movie/".length()));
    }

    private static void await(CountDownLatch signal) throws TmdbResponseException {
        try {
            assertTrue(signal.await(8, TimeUnit.SECONDS));
        }
        catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new TmdbResponseException("Read interrupted");
        }
    }

    private static final class CountingIds implements Iterator<Integer> {
        private final Iterator<Integer> delegate;
        private int pulled;

        CountingIds(List<Integer> ids) {
            delegate = ids.iterator();
        }

        @Override
        public boolean hasNext() {

            return delegate.hasNext();
        }

        @Override
        public Integer next() {
            pulled++;

            return delegate.next();
        }
    }
}
