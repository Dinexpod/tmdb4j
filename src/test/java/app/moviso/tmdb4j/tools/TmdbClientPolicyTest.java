package app.moviso.tmdb4j.tools;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.zip.GZIPOutputStream;

import app.moviso.tmdb4j.TmdbApi;
import app.moviso.tmdb4j.model.core.responses.TmdbResponseException;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static app.moviso.tmdb4j.tools.RequestType.GET;
import static app.moviso.tmdb4j.tools.RequestType.POST;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Counts physical HTTP requests and observes socket closure on loopback without a TMDB account.
 */
@Timeout(12)
class TmdbClientPolicyTest {
    private static final String BODY = "{\"id\":550,\"title\":\"private-movie\"}";
    private final AtomicInteger requests = new AtomicInteger();
    private final List<TmdbRequestEvent> events = new CopyOnWriteArrayList<>();
    private final TmdbClientOptions options = TmdbClientOptions.defaults().withListener(events::add);
    private HttpServer server;

    @AfterEach
    void stop() {
        if (server != null) {
            server.stop(0);
        }
    }

    @Test
    void invalidSettingsFailBeforeDispatch() {
        assertThrows(IllegalArgumentException.class, () -> options.withRequestsPerSecond(0));
        assertThrows(IllegalArgumentException.class, () -> options.withTimeout(Duration.ZERO));
        assertThrows(IllegalArgumentException.class, () -> options.withTimeout(Duration.ofDays(2)));
        assertThrows(IllegalArgumentException.class, () -> options.withMaxConcurrentRequests(0));
        assertThrows(IllegalArgumentException.class, () -> options.withMaxResponseBytes(-1));
        assertThrows(IllegalArgumentException.class, () -> options.withMaxAttempts(4));
        assertThrows(IllegalArgumentException.class, () -> options.withMaxAttempts(0));
    }

    @Test
    void compressedDocumentIsDecodedAndCappedOnBothSides() throws IOException, TmdbResponseException {
        byte[] compressed = gzip(BODY);
        byte[] bomb = gzip("{\"title\":\"" + "A".repeat(4000) + "\"}");
        String url = serve(exchange -> {
            exchange.getResponseHeaders().add("Content-Encoding", "gzip");
            reply(exchange, 200, requests.get() == 1 ? compressed : bomb);
        });
        var client = client(options.withMaxResponseBytes(128));
        assertEquals(BODY, client.readUrl(url, null, GET));
        var expanded = assertThrows(TmdbResponseException.class, () -> client.readUrl(url, null, GET));
        assertEquals(TmdbOutcome.REJECTED, expanded.getOutcome());
        var wire = assertThrows(TmdbResponseException.class,
                () -> client(options.withMaxResponseBytes(8)).readUrl(url, null, GET));
        assertEquals(TmdbOutcome.REJECTED, wire.getOutcome());
        assertEquals(3, requests.get());
    }

    @ParameterizedTest
    @ValueSource(ints = {200, 404})
    void truncatedGzipNeverAuthenticatesAResourceStatus(int status) throws IOException {
        byte[] gzip = gzip("{\"success\":false,\"status_code\":34}");
        String url = serve(exchange -> {
            exchange.getResponseHeaders().add("Content-Encoding", "gzip");
            reply(exchange, status, Arrays.copyOf(gzip, gzip.length - 2));
        });
        var client = client(options.withMaxAttempts(1));
        var failure = assertThrows(TmdbResponseException.class, () -> client.readUrl(url, null, GET));
        assertEquals(TmdbOutcome.INCOMPLETE, failure.getOutcome());
        assertNull(failure.getResponseCode());
        assertEquals(1, requests.get());
    }

    @Test
    void serverDelayAboveBudgetIsReportedAndOtherRequestsWaitForTheSameCooldown() throws IOException {
        String url = serve(exchange -> {
            exchange.getResponseHeaders().set("Retry-After", "30");
            reply(exchange, 429, "{\"status_code\":25}".getBytes(StandardCharsets.UTF_8));
        });
        var client = client(options.withTimeout(Duration.ofSeconds(2)));
        var failure = assertThrows(TmdbResponseException.class, () -> client.readUrl(url, null, GET));
        assertEquals(TmdbOutcome.RATE_LIMITED, failure.getOutcome());
        assertEquals(Duration.ofSeconds(30), failure.getRetryAfter());
        assertEquals(1, failure.getAttempts());
        var queued = assertThrows(TmdbResponseException.class, () -> client.readUrl(url, null, GET));
        assertEquals(TmdbOutcome.TIMEOUT, queued.getOutcome());
        assertEquals(0, queued.getAttempts());
        assertEquals(1, requests.get());
    }

    @Test
    void eventsDescribeOneLogicalOperationWithoutAnyPrivateData() throws TmdbResponseException, IOException {
        String url = serve(exchange -> reply(exchange, requests.get() == 1 ? 503 : 200, BODY.getBytes(StandardCharsets.UTF_8)));
        var result = client(options.withMaxAttempts(2)).readResponse(url, null, GET);
        assertEquals(2, requests.get());
        assertEquals(2, result.attempts());
        assertEquals(1, events.size());
        var event = events.getFirst();
        assertEquals(TmdbOutcome.SUCCESS, event.outcome());
        assertEquals(2, event.attempts());
        assertEquals("movie", event.operation());
        assertEquals(200, event.httpStatus());
        assertFalse(event.elapsed().isNegative());
        assertFalse(event.toString().contains("private"));
        assertFalse(result.toString().contains("private"));
    }

    @Test
    void brokenMetricsNeverRepeatAWriteOrChangeTheResult() throws TmdbResponseException, IOException {
        String url = serve(exchange -> reply(exchange, 200, BODY.getBytes(StandardCharsets.UTF_8)));
        var client = client(options.withListener(event -> {
            throw new IllegalStateException("private-listener");
        }));
        assertEquals(BODY, client.readUrl(url, "{\"value\":\"private\"}", POST));
        assertEquals(1, requests.get());
    }

    @Test
    void attemptsIncludeServiceFailuresAndCannotConfirmALater404() throws IOException {
        String url = serve(exchange -> reply(exchange, requests.get() == 1 ? 503 : 404,
                "{\"status_code\":34}".getBytes(StandardCharsets.UTF_8)));
        var failure = assertThrows(TmdbResponseException.class, () -> client(options).readUrl(url, null, GET));
        assertEquals(2, requests.get());
        assertEquals(2, failure.getAttempts());
        assertEquals(404, failure.getHttpStatus());
        assertEquals(TmdbOutcome.INCOMPLETE, failure.getOutcome());
        assertNull(failure.getResponseCode());
    }

    @ParameterizedTest
    @ValueSource(strings = {"authentication/token/new/", "authentication/guest_session/new", "authentication/%74oken/new"})
    void credentialRequestsCannotBeReplayed(String path) throws IOException {
        String url = serve(exchange -> reply(exchange, 503, BODY.getBytes(StandardCharsets.UTF_8)))
                .replace("movie/550", path);
        assertThrows(TmdbResponseException.class, () -> client(options).readUrl(url, null, GET));
        assertEquals(1, requests.get());
    }

    @Test
    void retryAdmissionAndNewCallsShareOneRateLimit() throws IOException, TmdbResponseException {
        String url = serve(exchange -> reply(exchange, requests.get() == 1 ? 429 : 200, BODY.getBytes(StandardCharsets.UTF_8)));
        var client = client(options.withRequestsPerSecond(10));
        long start = System.nanoTime();
        assertEquals(BODY, client.readUrl(url, null, GET));
        assertEquals(BODY, client.readUrl(url, null, GET));
        assertTrue(System.nanoTime() - start >= TimeUnit.MILLISECONDS.toNanos(190));
        assertEquals(3, requests.get());
    }

    @Test
    void cancelledWaiterCannotLeakSlotsOrStartHttp()
            throws IOException, InterruptedException, ExecutionException, TimeoutException {
        try (var listener = listener(); var pool = Executors.newVirtualThreadPerTaskExecutor()) {
            var client = client(options.withMaxConcurrentRequests(1).withTimeout(Duration.ofSeconds(4)));
            var first = pool.submit(() -> assertThrows(TmdbResponseException.class,
                    () -> client.readUrl(url(listener.getLocalPort()), null, GET)));
            try (Socket socket = accept(listener)) {
                var queued = new CompletableFuture<TmdbOutcome>();
                var thread = Thread.startVirtualThread(() -> {
                    var error = assertThrows(TmdbResponseException.class,
                            () -> client.readUrl(url(listener.getLocalPort()), null, GET));
                    queued.complete(error.getOutcome());
                });
                thread.interrupt();
                assertEquals(TmdbOutcome.CANCELLED, queued.get(2, TimeUnit.SECONDS));
                assertEquals(0, events.getFirst().attempts());
                first.cancel(true);
                assertDisconnected(socket);
            }
            var next = serve(exchange -> reply(exchange, 200, BODY.getBytes(StandardCharsets.UTF_8)));
            assertEquals(BODY, pool.submit(() -> client.readUrl(next, null, GET)).get(3, TimeUnit.SECONDS));
            assertEquals(1, requests.get());
        }
    }

    @Test
    void deadlineAtHeadOfQueueReleasesTheTurn() throws InterruptedException, TimeoutException {
        var gate = new RequestGate(options.withMaxConcurrentRequests(1).withRequestsPerSecond(1000));
        gate.acquire(System.nanoTime() + TimeUnit.SECONDS.toNanos(2));
        try {
            assertThrows(TimeoutException.class, () -> gate.acquire(System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(30)));
        }
        finally {
            gate.release();
        }
        gate.acquire(System.nanoTime() + TimeUnit.SECONDS.toNanos(2));
        gate.release();
    }

    @Test
    void concurrencyGateIsSharedAndReturnsAllPermits() throws IOException, InterruptedException, ExecutionException {
        var active = new AtomicInteger();
        var peak = new AtomicInteger();
        var both = new CountDownLatch(2);
        var release = new CountDownLatch(1);
        try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
            server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            server.setExecutor(pool);
            String url = serve(exchange -> {
                peak.accumulateAndGet(active.incrementAndGet(), Math::max);
                both.countDown();
                try {
                    release.await(3, TimeUnit.SECONDS);
                }
                catch (InterruptedException error) {
                    Thread.currentThread().interrupt();
                }
                finally {
                    active.decrementAndGet();
                }
                reply(exchange, 200, BODY.getBytes(StandardCharsets.UTF_8));
            });
            var client = client(options.withMaxConcurrentRequests(2).withRequestsPerSecond(500));
            var tasks = java.util.stream.IntStream.range(0, 12)
                    .mapToObj(i -> pool.submit(() -> client.readUrl(url, null, GET))).toList();
            try {
                assertTrue(both.await(3, TimeUnit.SECONDS));
                Thread.sleep(75);
                assertEquals(2, requests.get());
            }
            finally {
                release.countDown();
            }
            for (var item : tasks) {
                assertEquals(BODY, item.get());
            }
            assertEquals(2, peak.get());
            assertEquals(12, requests.get());
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void interruptCancelsTheSocketAndDoesNotRestart(boolean virtual)
            throws IOException, InterruptedException, ExecutionException, TimeoutException {
        try (var listener = listener()) {
            var client = client(options.withMaxConcurrentRequests(1));
            String url = url(listener.getLocalPort());
            var result = new CompletableFuture<TmdbOutcome>();
            Thread thread = (virtual ? Thread.ofVirtual() : Thread.ofPlatform()).start(() -> {
                try {
                    client.readUrl(url, null, GET);
                    result.complete(TmdbOutcome.SUCCESS);
                }
                catch (TmdbResponseException failure) {
                    if (Thread.currentThread().isInterrupted()) {
                        result.complete(failure.getOutcome());
                    }
                }
            });
            try (Socket socket = accept(listener)) {
                thread.interrupt();
                assertEquals(TmdbOutcome.CANCELLED, result.get(3, TimeUnit.SECONDS));
                assertDisconnected(socket);
            }
            assertEquals(1, events.size());
            assertEquals(1, events.getFirst().attempts());
        }
    }

    @Test
    void timeBudgetEndsAStalledResponseAndClosesItsSocket()
            throws IOException, InterruptedException, ExecutionException, TimeoutException {
        try (var listener = listener(); var pool = Executors.newVirtualThreadPerTaskExecutor()) {
            var client = client(options.withTimeout(Duration.ofMillis(850)));
            var result = pool.submit(() -> assertThrows(TmdbResponseException.class,
                    () -> client.readUrl(url(listener.getLocalPort()), null, GET)));
            try (Socket socket = accept(listener)) {
                var failure = result.get(3, TimeUnit.SECONDS);
                assertEquals(TmdbOutcome.TIMEOUT, failure.getOutcome());
                assertEquals(1, failure.getAttempts());
                assertDisconnected(socket);
            }
        }
    }

    @Test
    void cursorDeadlineClosesActiveSocketAndStopsBeforeTheNextId()
            throws IOException, InterruptedException, ExecutionException, TimeoutException {
        try (var listener = listener(); var pool = Executors.newVirtualThreadPerTaskExecutor()) {
            var client = client(options.withMaxConcurrentRequests(1));
            var api = TmdbApi.withTransport((target, body, method) -> client.readResponse(url(listener.getLocalPort()), body, method));
            var result = pool.submit(() -> {
                try (var cursor = api.getMovies().openDetailsBatch(List.of(550, 551, 552).iterator(), "en", 1, Duration.ofSeconds(1))) {
                    assertThrows(TimeoutException.class, cursor::next);
                    assertFalse(cursor.hasNext());
                }

                return true;
            });
            try (Socket socket = accept(listener)) {
                assertTrue(result.get(3, TimeUnit.SECONDS));
                assertDisconnected(socket);
            }
            assertEquals(1, events.size());
            assertEquals(TmdbOutcome.CANCELLED, events.getFirst().outcome());
            assertEquals(1, events.getFirst().attempts());
        }
    }

    @Test
    void garbageAfterGzipCannotConfirmADeletion() throws IOException {
        byte[] valid = gzip("{\"success\":false,\"status_code\":34}");
        String url = serve(exchange -> {
            exchange.getResponseHeaders().set("Content-Encoding", "gzip");
            reply(exchange, 404, Arrays.copyOf(valid, valid.length + 1));
        });
        var failure = assertThrows(TmdbResponseException.class, () -> client(options).readUrl(url, null, GET));
        assertNull(failure.getResponseCode());
        assertEquals(TmdbOutcome.INCOMPLETE, failure.getOutcome());
    }

    @Test
    void extremeRetryAfterOn503CannotBeRetriedEarly() throws IOException {
        String url = serve(exchange -> {
            exchange.getResponseHeaders().set("Retry-After", "999999999999999");
            reply(exchange, 503, BODY.getBytes(StandardCharsets.UTF_8));
        });
        var failure = assertThrows(TmdbResponseException.class, () -> client(options).readUrl(url, null, GET));
        assertEquals(503, failure.getHttpStatus());
        assertEquals(1, requests.get());
        assertTrue(failure.getRetryAfter().compareTo(Duration.ofDays(1)) > 0);
    }

    @Test
    void rateLimitWithoutHeaderSlowsOtherCallsEvenIfRetriesAreDisabled() throws IOException {
        String url = serve(exchange -> {
            exchange.getResponseHeaders().remove("Retry-After");
            reply(exchange, requests.get() == 1 ? 429 : 200, BODY.getBytes(StandardCharsets.UTF_8));
        });
        var client = client(options.withTimeout(Duration.ofMillis(300)).withMaxAttempts(1));
        var first = assertThrows(TmdbResponseException.class, () -> client.readUrl(url, null, GET));
        assertEquals(TmdbOutcome.RATE_LIMITED, first.getOutcome());
        var next = assertThrows(TmdbResponseException.class, () -> client.readUrl(url, null, GET));
        assertEquals(0, next.getAttempts());
        assertEquals(1, requests.get());
    }

    private TmdbHttpClient client(TmdbClientOptions policy) {

        return new TmdbHttpClient("private-api-key", policy);
    }

    private static ServerSocket listener() throws IOException {
        var listener = new ServerSocket(0, 8, InetAddress.getByName("127.0.0.1"));
        listener.setSoTimeout(3000);

        return listener;
    }

    private static Socket accept(ServerSocket listener) throws IOException {
        Socket socket = listener.accept();
        socket.setSoTimeout(3000);
        var reader = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.US_ASCII));
        String line = reader.readLine();
        while (line != null && !line.isEmpty()) {
            line = reader.readLine();
        }
        assertEquals("", line);

        return socket;
    }

    private static void assertDisconnected(Socket socket) throws IOException {
        try {
            assertEquals(-1, socket.getInputStream().read());
        }
        catch (SocketException reset) {
            // A peer reset is also a terminal close.
        }
    }

    private static String url(int port) {

        return "http://127.0.0.1:" + port + "/3/movie/550?query=private-query";
    }

    private String serve(HttpHandler handler) throws IOException {
        if (server == null) {
            server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        }
        server.createContext("/", exchange -> {
            try (exchange) {
                requests.incrementAndGet();
                exchange.getResponseHeaders().set("Retry-After", "0");
                handler.handle(exchange);
            }
        });
        server.start();

        return url(server.getAddress().getPort());
    }

    private static void reply(HttpExchange exchange, int status, byte[] bytes) throws IOException {
        exchange.sendResponseHeaders(status, bytes.length);
        exchange.getResponseBody().write(bytes);
    }

    private static byte[] gzip(String text) throws IOException {
        var bytes = new ByteArrayOutputStream();
        try (var gzip = new GZIPOutputStream(bytes)) {
            gzip.write(text.getBytes(StandardCharsets.UTF_8));
        }

        return bytes.toByteArray();
    }
}
