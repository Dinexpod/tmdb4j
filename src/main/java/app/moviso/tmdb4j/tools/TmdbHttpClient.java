package app.moviso.tmdb4j.tools;

import java.time.Duration;
import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.Objects;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import app.moviso.tmdb4j.model.core.responses.TmdbResponseException;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;

/**
 * Thread-safe OkHttp reader. Reuse an instance to share admission limits between operations.
 * Only safe GETs can be retried. No redirects or implicit connection retries are allowed.
 */
public class TmdbHttpClient implements TmdbUrlReader {
    private static final long MAX_RETRY_DELAY_MILLIS = 30_000;
    private static final String RETRY_AFTER = "Retry-After";
    private static final MediaType JSON = MediaType.parse("application/json; charset=utf-8");

    private static final OkHttpClient HTTP_CLIENT = new OkHttpClient.Builder()
            .retryOnConnectionFailure(false)
            .followRedirects(false)
            .addNetworkInterceptor(chain -> {
                Response response = chain.proceed(chain.request());
                // OkHttp can replay these responses even with connection retries disabled.
                if (response.code() == 421) {
                    response.close();
                    throw new TmdbExchange.MisdirectedRequest();
                }
                if (response.code() == 503) {
                    String wait = response.header(RETRY_AFTER, "");
                    // OkHttp handles zero itself and parses numeric values as signed ints.
                    if (wait.matches("0+")) {

                        return response.newBuilder().header(RETRY_AFTER, "Thu, 01 Jan 1970 00:00:00 GMT").build();
                    }
                    if (wait.matches("[0-9]{10,}")) {
                        long delay = retryDelayMillis(wait, 1, Instant.now());
                        long seconds = Math.min(Integer.MAX_VALUE, TimeUnit.MILLISECONDS.toSeconds(delay));

                        return response.newBuilder().header(RETRY_AFTER, Long.toString(seconds)).build();
                    }
                }

                return response;
            })
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .build();

    private final String apiKey;
    private final TmdbClientOptions options;
    private final RequestGate gate;

    /** Creates a client using the default admission and response limits. */
    public TmdbHttpClient(String apiKey) {
        this(apiKey, TmdbClientOptions.defaults());
    }

    /** Creates an independent admission gate while sharing OkHttp connections. */
    public TmdbHttpClient(String apiKey, TmdbClientOptions options) {
        this.apiKey = Objects.requireNonNull(apiKey, "apiKey");
        this.options = Objects.requireNonNull(options, "options");
        this.gate = new RequestGate(options);
    }

    @Override
    public String readUrl(String url, String jsonBody, RequestType requestType) throws TmdbResponseException {

        return readResponse(url, jsonBody, requestType).body();
    }

    /** Returns a validated document with its HTTP metadata, or throws a classified failure. */
    public TmdbHttpResponse readResponse(String url, String jsonBody, RequestType method) throws TmdbResponseException {
        long started = System.nanoTime();
        Request request = buildRequest(url, jsonBody, method);
        try {
            TmdbHttpResponse result = execute(request, started + options.timeout().toNanos());
            observe(request, method, TmdbOutcome.SUCCESS, result.status(), result.attempts(), started);

            return result;
        }
        catch (TmdbResponseException failure) {
            observe(request, method, failure.getOutcome(), failure.getHttpStatus(), failure.getAttempts(), started);
            throw failure;
        }
    }

    private TmdbHttpResponse execute(Request request, long deadline) throws TmdbResponseException {
        boolean safe = canRetry(request);
        boolean retriedReadFailure = false;
        int attempts = 0;
        try {
            while (true) {
                gate.acquire(deadline);
                TmdbResponseException failure;
                boolean readFailure;
                try {
                    var exchange = new TmdbExchange(HTTP_CLIENT.newCall(request), attempts + 1, options.maxResponseBytes());
                    RequestGate.remaining(deadline);
                    if (Thread.interrupted()) {
                        throw new InterruptedException();
                    }
                    attempts++;
                    try {

                        return exchange.execute(deadline);
                    }
                    catch (TmdbResponseException error) {
                        RequestGate.remaining(deadline);
                        failure = error;
                        readFailure = exchange.readFailed();
                        if (error.getOutcome() == TmdbOutcome.RATE_LIMITED || error.getHttpStatus() == 429) {
                            gate.coolDown(retryDelay(error, attempts));
                        }
                    }
                }
                finally {
                    gate.release();
                }
                int status = failure.getHttpStatus();
                boolean retryable = isTransient(status) || failure.getOutcome() == TmdbOutcome.RATE_LIMITED
                        || readFailure && !retriedReadFailure;
                if (!safe || attempts >= options.maxAttempts() || !retryable || failure.getOutcome() == TmdbOutcome.REJECTED) {
                    throw failure;
                }
                retriedReadFailure |= readFailure;
                long delay = retryDelay(failure, attempts).toMillis();
                if (delay > MAX_RETRY_DELAY_MILLIS || TimeUnit.MILLISECONDS.toNanos(delay) >= RequestGate.remaining(deadline)) {
                    throw failure;
                }
                Thread.sleep(delay);
            }
        }
        catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new TmdbResponseException("TMDB request cancelled", null, TmdbOutcome.CANCELLED, 0, attempts, null);
        }
        catch (TimeoutException timeout) {
            throw new TmdbResponseException("TMDB deadline exceeded", null, TmdbOutcome.TIMEOUT, 0, attempts, null);
        }
    }

    private static Duration retryDelay(TmdbResponseException failure, int attempts) {

        return failure.getRetryAfter() == null ? Duration.ofMillis(attempts * 500L) : failure.getRetryAfter();
    }

    private static boolean canRetry(Request request) {
        // Avoid ambiguous replays for token and guest session creation, including escaped and trailing slashes.
        String path = String.join("/", request.url().pathSegments()).replaceAll("/+$", "");

        return request.method().equals("GET") && !path.endsWith("authentication/guest_session/new")
                && !path.endsWith("authentication/token/new");
    }

    private void observe(Request request, RequestType method, TmdbOutcome outcome, int status, int attempts, long started) {
        var segments = request.url().pathSegments();
        String group = segments.getFirst().equals("3") && segments.size() > 1 ? segments.get(1) : segments.getFirst();
        String operation = switch (group) {
            case "authentication", "account", "guest_session", "configuration", "movie", "tv", "person", "credit",
                    "collection", "company", "network", "list", "search", "discover", "genre", "review", "keyword",
                    "trending", "watch", "find", "certification" -> group;
            default -> "other";
        };
        try {
            options.listener().accept(new TmdbRequestEvent(operation, method, outcome, status, attempts,
                    Duration.ofNanos(System.nanoTime() - started)));
        }
        catch (RuntimeException ignored) {
            // Instrumentation failures must never change a request result or lead to a second write.
        }
    }

    private Request buildRequest(String url, String jsonBody, RequestType requestType) throws TmdbResponseException {
        try {
            Request.Builder builder = new Request.Builder()
                    .url(url)
                    .header("Authorization", "Bearer " + apiKey)
                    .header("Accept", "application/json")
                    .header("Content-Type", "application/json")
                    .header("Accept-Encoding", "gzip");

            if (requestType != RequestType.GET) {
                builder.method(requestType.name(), RequestBody.create(jsonBody == null ? "" : jsonBody, JSON));
            }

            return builder.build();
        }
        catch (IllegalArgumentException exception) {
            throw new TmdbResponseException("Invalid TMDB request", null, TmdbOutcome.REJECTED, 0, 0, null);
        }
    }

    private static boolean isTransient(int status) {

        return status == 408 || status == 429 || status == 500 || status == 502 || status == 503 || status == 504;
    }

    static long retryDelayMillis(String retryAfter, int attempt, Instant now) {
        long backoff = attempt * 500L;
        if (retryAfter == null) {

            return backoff;
        }
        if (retryAfter.matches("[0-9]+")) {
            try {

                return TimeUnit.SECONDS.toMillis(Long.parseLong(retryAfter));
            }
            catch (NumberFormatException exception) {

                return Long.MAX_VALUE;
            }
        }

        try {
            Instant target = DateTimeFormatter.RFC_1123_DATE_TIME.parse(retryAfter, Instant::from);
            Duration delay = Duration.between(now.truncatedTo(ChronoUnit.MILLIS), target);

            return Math.max(0, delay.toMillis());
        }
        catch (DateTimeParseException exception) {

            return backoff;
        }
    }
}
