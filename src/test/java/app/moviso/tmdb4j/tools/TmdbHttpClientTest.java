package app.moviso.tmdb4j.tools;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import app.moviso.tmdb4j.model.core.responses.TmdbResponseException;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

import static app.moviso.tmdb4j.tools.RequestType.DELETE;
import static app.moviso.tmdb4j.tools.RequestType.GET;
import static app.moviso.tmdb4j.tools.TmdbResponseCode.REQUEST_LIMIT_EXCEEDED;
import static app.moviso.tmdb4j.tools.TmdbResponseCode.RESOURCE_NOT_FOUND;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Exercises the default transport against an isolated loopback server.
 */
@Timeout(10)
class TmdbHttpClientTest {
    private static final String NOT_FOUND = "{\"success\":false,\"status_code\":34}";
    private static final String RATE_LIMIT = "{\"status_code\":25}";
    private static final String SESSION = "{\"session_id\":\"private-session\"}";

    private final TmdbHttpClient client = new TmdbHttpClient("private-token");
    private final AtomicInteger calls = new AtomicInteger();
    private final AtomicReference<String> requestBody = new AtomicReference<>();
    private final AtomicReference<String> method = new AtomicReference<>();

    private HttpServer server;
    private String url;

    @BeforeEach
    void setUp() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        url = "http://127.0.0.1:" + server.getAddress().getPort() + "/3/movie/1?session_id=private-session";
    }

    @AfterEach
    void tearDown() {
        server.stop(0);
    }

    @Test
    void deleteSendsTheSuppliedSessionBody() throws TmdbResponseException {
        String result = "{\"success\":true,\"status_code\":13}";
        serve(exchange -> respond(exchange, 200, result));

        assertEquals(result, client.readUrl(url, SESSION, DELETE));
        assertEquals("DELETE", method.get());
        assertEquals(SESSION, requestBody.get());
        assertEquals(1, calls.get());
    }

    @ParameterizedTest
    @ValueSource(strings = {"guest_session/new", "token/new"})
    void neverReplaysAuthenticationCreationAfterServiceFailure(String endpoint) {
        serve(exchange -> respond(exchange, 503, "{}"));
        String auth = url.replace("movie/1", "authentication/" + endpoint);

        assertThrows(TmdbResponseException.class, () -> client.readUrl(auth, null, GET));
        assertEquals(1, calls.get());
    }

    @ParameterizedTest
    @ValueSource(strings = {"guest_session/new", "token/new"})
    void neverReplaysAuthenticationCreationAfterBrokenResponse(String endpoint) {
        serve(exchange -> respond(exchange, 200, "{"));
        String auth = url.replace("movie/1", "authentication/" + endpoint);

        assertThrows(TmdbResponseException.class, () -> client.readUrl(auth, null, GET));
        assertEquals(1, calls.get());
    }

    @ParameterizedTest
    @EnumSource(value = RequestType.class, names = {"POST", "DELETE"})
    void writesAreNotReplayedEvenOnImmediateServiceRetry(RequestType type) {
        serve(exchange -> respond(exchange, 503, "{}"));

        assertThrows(TmdbResponseException.class, () -> client.readUrl(url, SESSION, type));
        assertEquals(1, calls.get());
        assertEquals(SESSION, requestBody.get());
    }

    @ParameterizedTest
    @EnumSource(value = RequestType.class, names = {"POST", "DELETE"})
    void writesAreNotReplayedAfterLostResponse(RequestType type) {
        serve(HttpExchange::close);

        assertThrows(TmdbResponseException.class, () -> client.readUrl(url, SESSION, type));
        assertEquals(1, calls.get());
    }

    @ParameterizedTest
    @EnumSource(value = RequestType.class, names = {"POST", "DELETE"})
    void writesAreNotReplayedOnRateLimit(RequestType type) {
        serve(exchange -> respond(exchange, 200, RATE_LIMIT));

        TmdbResponseException failure = assertThrows(TmdbResponseException.class, () -> client.readUrl(url, SESSION, type));
        assertEquals(REQUEST_LIMIT_EXCEEDED, failure.getResponseCode());
        assertEquals(1, calls.get());
    }

    @ParameterizedTest
    @EnumSource(RequestType.class)
    void redirectsAreNotFollowed(RequestType type) {
        serve(exchange -> {
            exchange.getResponseHeaders().set("Location", "/redirected");
            respond(exchange, 307, "{}");
        });

        assertThrows(TmdbResponseException.class, () -> client.readUrl(url, SESSION, type));
        assertEquals(1, calls.get());
    }

    @Test
    void serviceUnavailableWithJsonIsNotSuccessAndHasOneRetryBudget() {
        serve(exchange -> respond(exchange, 503, "{}"));

        TmdbResponseException failure = assertThrows(TmdbResponseException.class, () -> client.readUrl(url, null, GET));
        assertTrue(failure.getMessage().contains("503"));
        assertNull(failure.getResponseCode());
        assertEquals(3, calls.get());
    }

    @Test
    void successfulJsonCannotOverrideAnHttpFailure() {
        serve(exchange -> respond(exchange, 401, "{\"status_code\":1,\"success\":true}"));

        TmdbResponseException failure = assertThrows(TmdbResponseException.class, () -> client.readUrl(url, null, GET));
        assertNull(failure.getResponseCode());
        assertEquals(1, calls.get());
    }

    @Test
    void successfulHttpCannotOverrideATmdbFailure() {
        serve(exchange -> respond(exchange, 200, "{\"status_code\":21}"));

        TmdbResponseException failure = assertThrows(TmdbResponseException.class, () -> client.readUrl(url, null, GET));
        assertEquals(TmdbResponseCode.ENTRY_NOT_FOUND, failure.getResponseCode());
        assertEquals(1, calls.get());
    }

    @Test
    void getSharesOneBudgetAcrossRateLimitResponses() {
        serve(exchange -> {
            if (calls.get() == 1) {
                respond(exchange, 429, "<html>busy</html>");
            }
            else {
                respond(exchange, 200, RATE_LIMIT);
            }
        });

        TmdbResponseException failure = assertThrows(TmdbResponseException.class, () -> client.readUrl(url, null, GET));
        assertEquals(REQUEST_LIMIT_EXCEEDED, failure.getResponseCode());
        assertEquals(3, calls.get());
    }

    @Test
    void longRetryAfterStopsWithoutAnEarlyRetry() {
        serve(exchange -> {
            exchange.getResponseHeaders().set("Retry-After", "3600");
            respond(exchange, 429, RATE_LIMIT);
        });

        TmdbResponseException failure = assertThrows(TmdbResponseException.class, () -> client.readUrl(url, null, GET));
        assertEquals(REQUEST_LIMIT_EXCEEDED, failure.getResponseCode());
        assertEquals(1, calls.get());
    }

    @Test
    void retryAfterAcceptsSecondsAndHttpDateWithBoundedFallback() {
        Instant now = Instant.parse("2026-12-26T00:00:00Z");
        assertEquals(2000L, TmdbHttpClient.retryDelayMillis("2", 1, now));
        assertEquals(3000L, TmdbHttpClient.retryDelayMillis("Sat, 26 Dec 2026 00:00:03 GMT", 1, now));
        assertEquals(0L, TmdbHttpClient.retryDelayMillis("Sat, 26 Dec 2026 00:00:03 GMT", 1, now.plusSeconds(10)));
        assertEquals(500L, TmdbHttpClient.retryDelayMillis(null, 1, now));
        assertEquals(1000L, TmdbHttpClient.retryDelayMillis("invalid", 2, now));
        assertEquals(Long.MAX_VALUE, TmdbHttpClient.retryDelayMillis("99999999999999999999", 1, now));
    }

    @ParameterizedTest
    @ValueSource(ints = {6, 34, 37})
    void cleanFirstNotFoundIsTyped(int code) {
        serve(exchange -> respond(exchange, 404, "{\"success\":false,\"status_code\":" + code + "}"));

        TmdbResponseException failure = assertThrows(TmdbResponseException.class, () -> client.readUrl(url, null, GET));
        assertEquals(TmdbResponseCode.fromCode(code), failure.getResponseCode());
        assertEquals(1, calls.get());
    }

    @ParameterizedTest
    @ValueSource(ints = {6, 34, 37})
    void connectionCloseAloneCannotConfirmNotFound(int code) throws IOException {
        TmdbResponseException failure = rawNotFound("", "{\"success\":false,\"status_code\":" + code + "}");
        assertNull(failure.getResponseCode());
        assertTrue(failure.getMessage().contains("404"));
    }

    @Test
    void onlyCompleteUnambiguousChunksConfirmNotFound() throws IOException {
        String chunked = "Transfer-Encoding: chunked\r\n";
        String chunk = Integer.toHexString(NOT_FOUND.length()) + "\r\n" + NOT_FOUND + "\r\n";
        String complete = chunk + "0\r\n\r\n";
        assertEquals(RESOURCE_NOT_FOUND, rawNotFound(chunked, complete).getResponseCode());
        assertNull(rawNotFound(chunked, chunk).getResponseCode());
        assertNull(rawNotFound(chunked + "Content-Length: " + NOT_FOUND.length() + "\r\n", complete).getResponseCode());
    }

    @Test
    void inconsistentHeadersCannotConfirmNotFound() throws IOException {
        String length = "Content-Length: " + NOT_FOUND.length() + "\r\n";
        assertNull(rawNotFound("Content-Length: 1\r\n" + length, NOT_FOUND).getResponseCode());
        assertNull(rawNotFound("Content-Encoding: gzip\r\n" + length, NOT_FOUND).getResponseCode());
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "{\"success\":true,\"status_code\":34}", "{\"id\":1,\"status_code\":34}",
        "{\"status_code\":34,\"status_code\":34}", "{\"status_code\":34", "{\"status_code\":34}[]"})
    void ambiguousNotFoundCannotSignalResourceDeletion(String body) {
        serve(exchange -> respond(exchange, 404, body));

        TmdbResponseException failure = assertThrows(TmdbResponseException.class, () -> client.readUrl(url, null, GET));
        assertNull(failure.getResponseCode());
        assertEquals(1, calls.get());
    }

    @ParameterizedTest
    @ValueSource(ints = {200, 400, 401})
    void mismatchedNotFoundIsNotTyped(int status) {
        serve(exchange -> respond(exchange, status, NOT_FOUND));

        TmdbResponseException failure = assertThrows(TmdbResponseException.class, () -> client.readUrl(url, null, GET));
        assertNull(failure.getResponseCode());
        assertEquals(1, calls.get());
    }

    @ParameterizedTest
    @ValueSource(ints = {6, 34, 37})
    void notFoundAfterBrokenReadCannotSignalResourceDeletion(int code) {
        serve(exchange -> {
            if (calls.get() == 1) {
                respond(exchange, 200, "{\"id\":");
            }
            else {
                respond(exchange, 404, "{\"success\":false,\"status_code\":" + code + "}");
            }
        });

        TmdbResponseException failure = assertThrows(TmdbResponseException.class, () -> client.readUrl(url, null, GET));
        assertNull(failure.getResponseCode());
        assertEquals(2, calls.get());
    }

    @Test
    void validArrayAfterMalformedUtf8IsReturnedIntact() throws TmdbResponseException {
        String expected = "[{\"name\":\"Київ\"}]";
        serve(exchange -> {
            if (calls.get() == 1) {
                byte[] invalid = "[\"x\"]".getBytes(StandardCharsets.UTF_8);
                invalid[2] = (byte) 0xc3;
                exchange.sendResponseHeaders(200, invalid.length);
                exchange.getResponseBody().write(invalid);
            }
            else {
                respond(exchange, 200, expected);
            }
        });

        assertEquals(expected, client.readUrl(url, null, GET));
        assertEquals(2, calls.get());
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "null", "[]{}", "{\"id\":1", "<html>private-response</html>"})
    void invalidBodiesAreRetriedOnceAndRedacted(String body) {
        serve(exchange -> respond(exchange, 200, body));

        TmdbResponseException failure = assertThrows(TmdbResponseException.class, () -> client.readUrl(url, null, GET));
        assertNull(failure.getResponseCode());
        assertNull(failure.getCause());
        assertFalse(failure.getMessage().contains("private-"));
        assertEquals(2, calls.get());
    }

    @ParameterizedTest
    @ValueSource(ints = {200, 206})
    void partialResponseCannotPassAsACompleteDocument(int status) {
        serve(exchange -> {
            if (status == 200) {
                exchange.getResponseHeaders().set("Content-Range", "bytes 0-1/4");
            }
            respond(exchange, status, "[]");
        });

        assertThrows(TmdbResponseException.class, () -> client.readUrl(url, null, GET));
        assertEquals(2, calls.get());
    }

    @Test
    void shortReadCannotSignalResourceDeletionEvenWhenJsonLooksComplete() {
        serve(exchange -> {
            byte[] bytes = NOT_FOUND.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Connection", "close");
            exchange.sendResponseHeaders(404, bytes.length + 5L);
            exchange.getResponseBody().write(bytes);
            exchange.getResponseBody().flush();
        });

        TmdbResponseException failure = assertThrows(TmdbResponseException.class, () -> client.readUrl(url, null, GET));
        assertNull(failure.getResponseCode());
        assertEquals(1, calls.get());
    }

    @Test
    void invalidUrlIsNotEchoed() {
        TmdbResponseException failure = assertThrows(TmdbResponseException.class,
                () -> client.readUrl("private-url", null, GET));
        assertNull(failure.getCause());
        assertFalse(failure.getMessage().contains("private-"));
    }

    // HttpServer automatically supplies framing. Use a loopback socket to exercise the exact wire headers.
    private TmdbResponseException rawNotFound(String headers, String body) throws IOException {
        CompletableFuture<TmdbResponseException> result;
        try (ServerSocket listener = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))) {
            listener.setSoTimeout(4000);
            String target = "http://127.0.0.1:" + listener.getLocalPort() + "/3/movie/1";
            result = CompletableFuture.supplyAsync(() -> assertThrows(TmdbResponseException.class,
                    () -> client.readUrl(target, null, GET)));
            try (Socket socket = listener.accept()) {
                socket.setSoTimeout(4000);
                BufferedReader reader = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.US_ASCII));
                String line = reader.readLine();
                while (line != null && !line.isEmpty()) {
                    line = reader.readLine();
                }
                String wire = "HTTP/1.1 404 Not Found\r\nConnection: close\r\n" + headers + "\r\n" + body;
                socket.getOutputStream().write(wire.getBytes(StandardCharsets.US_ASCII));
            }
        }

        return result.join();
    }

    private void serve(HttpHandler handler) {
        server.createContext("/", exchange -> {
            try (exchange) {
                calls.incrementAndGet();
                method.set(exchange.getRequestMethod());
                requestBody.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
                exchange.getResponseHeaders().set("Content-Type", "application/json");
                exchange.getResponseHeaders().set("Retry-After", "0");
                handler.handle(exchange);
            }
        });
        server.start();
    }

    private static void respond(HttpExchange exchange, int status, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.sendResponseHeaders(status, bytes.length);
        exchange.getResponseBody().write(bytes);
    }
}
