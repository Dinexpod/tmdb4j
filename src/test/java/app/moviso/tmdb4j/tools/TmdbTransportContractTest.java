package app.moviso.tmdb4j.tools;

import java.time.Duration;
import java.util.concurrent.atomic.AtomicInteger;

import app.moviso.tmdb4j.TmdbApi;
import app.moviso.tmdb4j.model.core.responses.TmdbResponseException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Exercises the HTTP-aware extension point through the public API with no network access.
 */
class TmdbTransportContractTest {
    private static final String MOVIE = "{\"id\":550,\"title\":\"private-body\"}";
    private static final String NOT_FOUND = "{\"success\":false,\"status_code\":34,\"status_message\":\"private-body\"}";
    private static final Duration RETRY_AFTER = Duration.ofSeconds(120);

    @Test
    void mapsACompleteRetriedSuccessWithoutCallingTheTransportAgain() throws TmdbException {
        var calls = new AtomicInteger();
        var api = TmdbApi.withTransport((url, body, method) -> {
            calls.incrementAndGet();
            assertEquals(RequestType.GET, method);
            assertTrue(url.endsWith("/movie/550?language=uk-UA"));
            assertNull(body);

            return new TmdbHttpResponse(200, MOVIE, true, 2, null);
        });

        var result = api.getMovies().getDetails(550, "uk-UA");
        assertEquals(1, calls.get());
        assertEquals(550, result.getId());
        assertEquals("private-body", result.getTitle());
    }

    @Test
    void requiresACompleteFirst404WithMatchingCodeBeforeReportingAMissingResource() {
        checkFailure(new TmdbHttpResponse(404, NOT_FOUND, true, 1, null),
                TmdbOutcome.RESOURCE_NOT_FOUND, TmdbResponseCode.RESOURCE_NOT_FOUND);
        checkFailure(new TmdbHttpResponse(404, NOT_FOUND, true, 2, null), TmdbOutcome.INCOMPLETE, null);
        checkFailure(new TmdbHttpResponse(404, NOT_FOUND, false, 1, null), TmdbOutcome.INCOMPLETE, null);
        checkFailure(new TmdbHttpResponse(404, MOVIE, true, 1, null), TmdbOutcome.INCOMPLETE, null);
        checkFailure(new TmdbHttpResponse(200, NOT_FOUND, true, 1, null), TmdbOutcome.INCOMPLETE, null);
        checkFailure(new TmdbHttpResponse(503, NOT_FOUND, true, 1, null), TmdbOutcome.TRANSIENT_ERROR, null);
    }

    @ParameterizedTest
    @ValueSource(ints = {6, 37})
    void missingPrerequisitesAndSessionsDoNotMeanAMovieIsMissing(int code) {
        String error = "{\"success\":false,\"status_code\":" + code + "}";
        var response = new TmdbHttpResponse(404, error, true, 1, null);

        checkFailure(response, TmdbOutcome.REJECTED, TmdbResponseCode.fromCode(code));
    }

    @Test
    void refusesTruncatedAndAmbiguousDataEvenWhenItLooksLikeASuccess() {
        checkFailure(new TmdbHttpResponse(206, MOVIE, true, 1, null), TmdbOutcome.INCOMPLETE, null);
        checkFailure(new TmdbHttpResponse(200, MOVIE, false, 1, null), TmdbOutcome.INCOMPLETE, null);
        checkFailure(new TmdbHttpResponse(200, null, true, 1, null), TmdbOutcome.INCOMPLETE, null);
        checkFailure(new TmdbHttpResponse(200, MOVIE + "{}", true, 1, null), TmdbOutcome.INCOMPLETE, null);
        checkFailure(new TmdbHttpResponse(404, NOT_FOUND + "{", true, 1, null), TmdbOutcome.INCOMPLETE, null);
        String conflicting = "{\"status_code\":34,\"status_code\":34}";
        checkFailure(new TmdbHttpResponse(404, conflicting, true, 1, null), TmdbOutcome.INCOMPLETE, null);
    }

    @Test
    void preservesServerLimitsAndFailuresEvenWithUnexpectedBodies() {
        checkFailure(new TmdbHttpResponse(429, "{\"status_code\":25}", true, 3, RETRY_AFTER),
                TmdbOutcome.RATE_LIMITED, TmdbResponseCode.REQUEST_LIMIT_EXCEEDED);
        checkFailure(new TmdbHttpResponse(429, "<html>private-body</html>", true, 1, RETRY_AFTER), TmdbOutcome.RATE_LIMITED, null);
        checkFailure(new TmdbHttpResponse(503, "{\"status_code\":9}", true, 2, Duration.ZERO),
                TmdbOutcome.TRANSIENT_ERROR, TmdbResponseCode.SERVICE_OFFLINE);
        checkFailure(new TmdbHttpResponse(503, MOVIE, true, 1, RETRY_AFTER), TmdbOutcome.TRANSIENT_ERROR, null);
        checkFailure(new TmdbHttpResponse(200, "{\"status_code\":25}", true, 1, null),
                TmdbOutcome.RATE_LIMITED, TmdbResponseCode.REQUEST_LIMIT_EXCEEDED);
        checkFailure(new TmdbHttpResponse(401, MOVIE, true, 1, null), TmdbOutcome.REJECTED, null);
    }

    @Test
    void preservesCustomTransportFailureWithoutRetryOrWrapping() {
        var expected = new TmdbResponseException("Cancelled", null, TmdbOutcome.CANCELLED, 0, 1, null);
        var calls = new AtomicInteger();
        var api = TmdbApi.withTransport((url, body, method) -> {
            calls.incrementAndGet();
            throw expected;
        });

        assertSame(expected, assertThrows(TmdbResponseException.class, () -> api.getMovies().getDetails(550, null)));
        assertEquals(1, calls.get());
    }

    @Test
    void passesTheWriteBodyOnceAndKeepsItOutOfDiagnostics() {
        var calls = new AtomicInteger();
        var api = TmdbApi.withTransport((url, body, method) -> {
            calls.incrementAndGet();
            assertEquals(RequestType.POST, method);
            assertTrue(body.contains("private-credential"));

            return new TmdbHttpResponse(503, "private-body", false, 1, null);
        });

        var failure = assertThrows(TmdbResponseException.class,
                () -> api.getAuthentication().createSessionFromV4Token("private-credential"));
        assertEquals(1, calls.get());
        assertEquals(TmdbOutcome.TRANSIENT_ERROR, failure.getOutcome());
        checkRedaction(failure);
    }

    @Test
    void doesNotInventHttpMetadataForPlainStringReaders() {
        var api = new TmdbApi((url, body, method) -> NOT_FOUND);
        var failure = assertThrows(TmdbResponseException.class, () -> api.getMovies().getDetails(550, null));
        assertEquals(0, failure.getHttpStatus());
        assertEquals(0, failure.getAttempts());
        assertEquals(TmdbOutcome.INCOMPLETE, failure.getOutcome());
        assertEquals("Unconfirmed TMDB resource status", failure.getMessage());
        assertNull(failure.getResponseCode());
    }

    @Test
    void treatsAnAbsentResponseAsUnconfirmed() {
        var api = TmdbApi.withTransport((url, body, method) -> null);
        var failure = assertThrows(TmdbResponseException.class, () -> api.getMovies().getDetails(550, null));

        assertEquals(TmdbOutcome.INCOMPLETE, failure.getOutcome());
        assertNull(failure.getResponseCode());
    }

    @Test
    void rejectsInvalidResponseMetadata() {
        assertThrows(IllegalArgumentException.class, () -> new TmdbHttpResponse(99, MOVIE, true, 1, null));
        assertThrows(IllegalArgumentException.class, () -> new TmdbHttpResponse(600, MOVIE, true, 1, null));
        assertThrows(IllegalArgumentException.class, () -> new TmdbHttpResponse(200, MOVIE, true, 0, null));
        assertThrows(IllegalArgumentException.class, () -> new TmdbHttpResponse(200, MOVIE, true, 1, Duration.ofMillis(-1)));
    }

    private static void checkFailure(TmdbHttpResponse response, TmdbOutcome outcome, TmdbResponseCode code) {
        var calls = new AtomicInteger();
        var api = TmdbApi.withTransport((url, body, method) -> {
            calls.incrementAndGet();

            return response;
        });
        var failure = assertThrows(TmdbResponseException.class, () -> api.getMovies().getDetails(550, "private-query"));

        assertEquals(1, calls.get());
        assertEquals(response.status(), failure.getHttpStatus());
        assertEquals(response.attempts(), failure.getAttempts());
        assertEquals(response.retryAfter(), failure.getRetryAfter());
        assertEquals(outcome, failure.getOutcome());
        assertEquals(code, failure.getResponseCode());
        assertFalse(response.toString().contains("private-"));
        checkRedaction(failure);
    }

    private static void checkRedaction(TmdbResponseException failure) {
        assertFalse(failure.getMessage().contains("private-"));
        assertFalse(failure.toString().contains("private-"));
        assertNull(failure.getCause());
    }
}
