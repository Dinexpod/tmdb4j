package app.moviso.tmdb4j.tools;

import java.io.IOException;
import java.net.ProtocolException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.concurrent.TimeUnit;

import app.moviso.tmdb4j.model.core.responses.TmdbResponseException;
import lombok.AllArgsConstructor;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Protocol;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import static app.moviso.tmdb4j.tools.TmdbResponseCode.REQUEST_LIMIT_EXCEEDED;

/**
 * Reads complete JSON documents from TMDB. Only GET requests are eligible for retries.
 */
@AllArgsConstructor
public class TmdbHttpClient implements TmdbUrlReader {
    private static final Logger LOGGER = LoggerFactory.getLogger(TmdbHttpClient.class);

    private static final int MAX_ATTEMPTS = 3;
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
                    throw new ProtocolException("Misdirected TMDB request");
                }
                if (response.code() == 503 && response.header(RETRY_AFTER, "").matches("0+")) {

                    return response.newBuilder().removeHeader(RETRY_AFTER).build();
                }

                return response;
            })
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .callTimeout(60, TimeUnit.SECONDS)
            .build();

    private final String apiKey;

    @Override
    public String readUrl(String url, String jsonBody, RequestType requestType) throws TmdbResponseException {
        Request request = buildRequest(url, jsonBody, requestType);
        // These two GET endpoints create credentials. Never replay an ambiguous result.
        String path = request.url().encodedPath();
        boolean canRetry = requestType == RequestType.GET
                && !path.endsWith("/authentication/guest_session/new") && !path.endsWith("/authentication/token/new");
        boolean retriedReadFailure = false;

        for (int attempt = 1; ; attempt++) {
            long started = System.nanoTime();
            int status = 0;
            String retryAfter = null;
            TmdbResponseException failure;
            boolean readFailure = false;

            try (Response response = HTTP_CLIENT.newCall(request).execute()) {
                status = response.code();
                retryAfter = response.header(RETRY_AFTER);
                if (status == 206 || response.header("Content-Range") != null) {
                    throw new TmdbResponseException("TMDB returned a partial response");
                }
                if (status == 404 && !hasDefiniteFraming(response)) {
                    throw new TmdbResponseException("Unconfirmed TMDB resource status");
                }

                ByteBuffer bytes = ByteBuffer.wrap(response.body().bytes());
                String body = StandardCharsets.UTF_8.newDecoder().decode(bytes).toString();
                TmdbResponseCode code = TmdbJsonResponse.readStatus(body, url);
                if (response.isSuccessful() && (code == null || code.isSuccess())) {

                    return body;
                }

                failure = responseFailure(status, code, attempt);
            }
            catch (IOException | TmdbResponseException exception) {
                readFailure = status == 0 || (status >= 200 && status < 300);
                failure = new TmdbResponseException("TMDB response could not be read. HTTP status=" + status);
            }
            catch (IllegalArgumentException exception) {
                throw new TmdbResponseException("Invalid TMDB response headers");
            }
            finally {
                LOGGER.debug("TMDB {} status={} attempt={} elapsedMs={}", requestType, status, attempt,
                        TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started));
            }

            boolean retryable = isTransient(status) || failure.getResponseCode() == REQUEST_LIMIT_EXCEEDED
                    || (readFailure && !retriedReadFailure);
            if (!canRetry || attempt >= MAX_ATTEMPTS || !retryable) {
                throw failure;
            }
            retriedReadFailure |= readFailure;
            long delay = retryDelayMillis(retryAfter, attempt, Instant.now());
            if (delay > MAX_RETRY_DELAY_MILLIS) {
                // Never retry earlier than requested when the wait exceeds this client's budget.
                throw failure;
            }
            try {
                Thread.sleep(delay);
            }
            catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
                throw new TmdbResponseException("TMDB retry interrupted");
            }
        }
    }

    private Request buildRequest(String url, String jsonBody, RequestType requestType) throws TmdbResponseException {
        try {
            Request.Builder builder = new Request.Builder()
                    .url(url)
                    .header("Authorization", "Bearer " + apiKey)
                    .header("Accept", "application/json")
                    .header("Content-Type", "application/json")
                    .header("Accept-Encoding", "identity");

            if (requestType != RequestType.GET) {
                builder.method(requestType.name(), RequestBody.create(jsonBody == null ? "" : jsonBody, JSON));
            }

            return builder.build();
        }
        catch (IllegalArgumentException exception) {
            throw new TmdbResponseException("Invalid TMDB request");
        }
    }

    // HTTP/1.x connection close alone cannot distinguish completion from a dropped connection.
    // OkHttp checks the declared length, final chunk or HTTP/2 end of stream when bytes() reads the body.
    private static boolean hasDefiniteFraming(Response response) {
        List<String> encodings = response.headers("Content-Encoding");
        if (!encodings.isEmpty() && (encodings.size() != 1 || !"identity".equalsIgnoreCase(encodings.get(0)))) {

            return false;
        }
        List<String> lengths = response.headers("Content-Length");
        List<String> transfers = response.headers("Transfer-Encoding");
        if (!transfers.isEmpty()) {

            return response.protocol() == Protocol.HTTP_1_1 && lengths.isEmpty()
                    && transfers.size() == 1 && "chunked".equalsIgnoreCase(transfers.get(0));
        }
        if (!lengths.isEmpty()) {

            return lengths.size() == 1 && lengths.get(0).matches("[0-9]+") && response.body().contentLength() >= 0;
        }

        return response.protocol() == Protocol.HTTP_2 || response.protocol() == Protocol.H2_PRIOR_KNOWLEDGE;
    }

    private static TmdbResponseException responseFailure(int status, TmdbResponseCode code, int attempt) {
        // Consumers may delete records on a not-found status. Only a clean first 404 is authoritative.
        if (code != null && code.getHttpStatus() == 404 && (status != 404 || attempt != 1)) {

            return new TmdbResponseException("Unconfirmed TMDB resource status. HTTP status=" + status);
        }
        if (code != null && !code.isSuccess() && (status == code.getHttpStatus() || (status >= 200 && status < 300))) {

            return new TmdbResponseException(code);
        }

        return new TmdbResponseException("TMDB request failed. HTTP status=" + status);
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
