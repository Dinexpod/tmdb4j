package app.moviso.tmdb4j;

import java.net.URI;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import app.moviso.tmdb4j.model.core.responses.TmdbResponseException;
import app.moviso.tmdb4j.tools.RequestType;
import app.moviso.tmdb4j.tools.TmdbResponseCode;
import app.moviso.tmdb4j.tools.appendtoresponse.MovieAppendToResponse;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import static app.moviso.tmdb4j.tools.appendtoresponse.MovieAppendToResponse.CREDITS;
import static app.moviso.tmdb4j.tools.appendtoresponse.MovieAppendToResponse.VIDEOS;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Timeout(15)
class MovieDetailBatchTest {
    @Test
    void preservesOrderAndDuplicateIdsAcrossFailuresAndOutOfOrderCompletions() throws InterruptedException {
        var active = new AtomicInteger();
        var peak = new AtomicInteger();
        var calls = new AtomicInteger();
        var thirdStarted = new CountDownLatch(1);
        var movies = new TmdbApi((url, body, method) -> {
            assertTrue(Thread.currentThread().isVirtual());
            assertEquals(RequestType.GET, method);
            calls.incrementAndGet();
            peak.accumulateAndGet(active.incrementAndGet(), Math::max);
            try {
                String path = URI.create(url).getPath();
                if (path.equals("/3/movie/1")) {
                    // Only a completed second request can free the slot for the third.
                    await(thirdStarted);
                }
                if (path.equals("/3/movie/2")) {
                    throw new TmdbResponseException(TmdbResponseCode.REQUEST_LIMIT_EXCEEDED);
                }
                if (path.equals("/3/movie/3")) {
                    thirdStarted.countDown();

                    return "{\"id\":999}";
                }

                return "{\"id\":1,\"title\":\"example\"}";
            }
            finally {
                active.decrementAndGet();
            }
        }).getMovies();

        var ids = List.of(1, 2, 3, 1);
        var results = movies.getDetailsBatch(ids, null, 2);
        assertEquals(ids, results.stream().map(MovieDetailResult::movieId).toList());
        var first = assertInstanceOf(MovieDetailResult.Success.class, results.getFirst());
        var limited = assertInstanceOf(MovieDetailResult.Failure.class, results.get(1));
        var exception = assertInstanceOf(TmdbResponseException.class, limited.error());
        assertEquals(TmdbResponseCode.REQUEST_LIMIT_EXCEEDED, exception.getResponseCode());
        assertInstanceOf(MovieDetailResult.Failure.class, results.get(2));
        var last = assertInstanceOf(MovieDetailResult.Success.class, results.getLast());
        assertNotSame(first.movie(), last.movie());
        assertEquals("example", last.movie().getTitle());
        assertEquals(4, calls.get());
        assertEquals(2, peak.get());
        assertEquals(0, active.get());
        assertThrows(UnsupportedOperationException.class, results::clear);
    }

    @Test
    void copiesTheIdListAndSectionArrayBeforeTheFirstRead() throws InterruptedException {
        var ids = new ArrayList<>(List.of(4, 5));
        MovieAppendToResponse[] sections = {CREDITS, VIDEOS};
        var movies = new TmdbApi((url, body, method) -> {
            ids.clear();
            sections[0] = VIDEOS;
            assertEquals("language=uk-UA&append_to_response=credits,videos", URI.create(url).getQuery());

            return url.contains("/movie/4?") ? "{\"id\":4}" : "{\"id\":5}";
        }).getMovies();

        var results = movies.getDetailsBatch(ids, "uk-UA", 1, sections);
        assertEquals(List.of(4, 5), results.stream().map(MovieDetailResult::movieId).toList());
        assertTrue(results.stream().allMatch(MovieDetailResult.Success.class::isInstance));
    }

    @Test
    void validatesEveryInputBeforeSendingAnyRequests() throws InterruptedException {
        var movies = new TmdbApi((url, body, method) -> {
            throw new AssertionError("No request expected");
        }).getMovies();

        assertTrue(movies.getDetailsBatch(List.of(), null, 1).isEmpty());
        assertThrows(IllegalArgumentException.class, () -> movies.getDetailsBatch(List.of(1), null, 0));
        assertThrows(IllegalArgumentException.class, () -> movies.getDetailsBatch(List.of(1), null, Integer.MAX_VALUE));
        assertThrows(IllegalArgumentException.class, () -> movies.getDetailsBatch(List.of(1, 0), null, 1));
        assertThrows(NullPointerException.class, () -> movies.getDetailsBatch(Arrays.asList(1, null), null, 1));
        assertThrows(NullPointerException.class, () -> movies.getDetailsBatch(List.of(1), null, 1, VIDEOS, null));
        assertThrows(IllegalArgumentException.class, () -> movies.getDetailsBatch(List.of(1), null, 1, new MovieAppendToResponse[21]));
    }

    @Test
    void preInterruptedCallerStartsNoReads() {
        var movies = new TmdbApi((url, body, method) -> {
            throw new AssertionError("No request expected");
        }).getMovies();

        Thread.currentThread().interrupt();
        try {
            assertThrows(InterruptedException.class, () -> movies.getDetailsBatch(List.of(1), null, 1));
        }
        finally {
            Thread.interrupted();
        }
    }

    @Test
    void interruptsOutstandingReadsAndJoinsThemBeforeReturning() throws InterruptedException {
        var started = new CountDownLatch(2);
        var blocked = new CountDownLatch(1);
        var calls = new AtomicInteger();
        var stopped = new AtomicInteger();
        var joined = new AtomicBoolean();
        var movies = new TmdbApi((url, body, method) -> {
            calls.incrementAndGet();
            started.countDown();
            try {
                await(blocked);

                return "{\"id\":1}";
            }
            finally {
                stopped.incrementAndGet();
            }
        }).getMovies();

        Thread caller = Thread.startVirtualThread(() -> {
            try {
                movies.getDetailsBatch(List.of(1, 2, 3, 4, 5), null, 2);
            }
            catch (InterruptedException interrupted) {
                joined.set(stopped.get() == 2);
            }
        });
        try {
            assertTrue(started.await(5, TimeUnit.SECONDS));
            caller.interrupt();
            assertTrue(caller.join(Duration.ofSeconds(3)));
            assertTrue(joined.get());
            assertEquals(2, calls.get());
        }
        finally {
            blocked.countDown();
            caller.interrupt();
        }
    }

    @Test
    void brokenReaderAbortsTheBatchInsteadOfReturningAnApiFailure() {
        var calls = new AtomicInteger();
        var movies = new TmdbApi((url, body, method) -> {
            calls.incrementAndGet();
            throw new AssertionError("Broken reader");
        }).getMovies();

        assertThrows(AssertionError.class, () -> movies.getDetailsBatch(List.of(1, 2), null, 1));
        assertEquals(1, calls.get());
    }

    @Test
    void failuresDoNotLogTheErrorMessage() {
        var failure = new MovieDetailResult.Failure(1, new TmdbResponseException("private-session"));
        assertFalse(failure.toString().contains("private-session"));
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
}
