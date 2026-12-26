package app.moviso.tmdb4j.tools;

import java.io.IOException;
import java.net.ProtocolException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import app.moviso.tmdb4j.model.core.responses.TmdbResponseException;
import okhttp3.Call;
import okhttp3.Protocol;
import okhttp3.Response;
import okio.BufferedSource;
import okio.GzipSource;
import okio.Okio;

/** One physical attempt. The waiting caller retains the call handle even during a blocked socket read. */
final class TmdbExchange {
    private final Call call;
    private final int attempt;
    private final int maxBytes;
    private int status;
    private Duration retryAfter;
    private boolean parsedDocument;

    TmdbExchange(Call call, int attempt, int maxBytes) {
        this.call = call;
        this.attempt = attempt;
        this.maxBytes = maxBytes;
    }

    TmdbHttpResponse execute(long deadline) throws TmdbResponseException, TimeoutException, InterruptedException {
        RequestGate.remaining(deadline);
        if (Thread.interrupted()) {
            throw new InterruptedException();
        }
        call.timeout().deadlineNanoTime(deadline);
        var task = new FutureTask<>(this::read);
        Thread.startVirtualThread(task);
        try {

            return task.get(RequestGate.remaining(deadline), TimeUnit.NANOSECONDS);
        }
        catch (InterruptedException | TimeoutException stop) {
            call.cancel();
            task.cancel(true);
            throw stop;
        }
        catch (ExecutionException error) {
            if (error.getCause() instanceof TmdbResponseException failure) {
                throw failure;
            }
            if (error.getCause() instanceof Error fatal) {
                throw fatal;
            }
            // Provider and socket errors may contain a host, query, headers or body.
            throw new TmdbResponseException("TMDB exchange failed. HTTP status=" + status, null,
                    TmdbOutcome.TRANSIENT_ERROR, status, attempt, retryAfter);
        }
    }

    // A complete but contradictory API status is not a broken read. Do not repeat that request.
    boolean readFailed() {

        return !parsedDocument && (status == 0 || status >= 200 && status < 300);
    }

    private TmdbHttpResponse read() throws TmdbResponseException {
        try (Response response = call.execute()) {
            status = response.code();
            String header = response.header("Retry-After");
            if (header != null) {
                long millis = TmdbHttpClient.retryDelayMillis(header, attempt, Instant.now());
                retryAfter = Duration.ofMillis(millis);
            }
            if (status == 206 || response.header("Content-Range") != null || !hasDefiniteFraming(response)) {
                throw invalidResponse();
            }
            long declared = response.body().contentLength();
            if (declared > maxBytes) {
                throw tooLarge();
            }
            BufferedSource wire = response.body().source();
            long encodedSize = boundedSize(wire);
            if (declared >= 0 && encodedSize != declared) {
                throw invalidResponse();
            }
            List<String> encoding = response.headers("Content-Encoding");
            byte[] bytes;
            if (encoding.size() == 1 && "gzip".equalsIgnoreCase(encoding.getFirst())) {
                // Require a valid checksum and EOF after exactly one gzip member. Do not ignore trailing garbage.
                try (BufferedSource gzip = Okio.buffer(new GzipSource(wire))) {
                    boundedSize(gzip);
                    bytes = gzip.readByteArray();
                }
            }
            else if (encoding.isEmpty() || encoding.size() == 1 && "identity".equalsIgnoreCase(encoding.getFirst())) {
                bytes = wire.readByteArray();
            }
            else {
                throw invalidResponse();
            }
            String body = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString();
            var result = new TmdbHttpResponse(status, body, true, attempt, retryAfter);
            TmdbResponseCode code = result.readCode(call.request().url().toString());
            parsedDocument = true;
            result.verifyCode(code);

            return result;
        }
        catch (ProtocolException protocol) {
            if (protocol instanceof MisdirectedRequest) {
                status = 421;
            }
            throw invalidResponse();
        }
        catch (IOException | IllegalArgumentException error) {
            throw invalidResponse();
        }
    }

    private long boundedSize(BufferedSource source) throws IOException, TmdbResponseException {
        if (source.request((long) maxBytes + 1)) {
            throw tooLarge();
        }

        return source.getBuffer().size();
    }

    private TmdbResponseException invalidResponse() {

        return TmdbHttpResponse.failure(status, null, attempt, retryAfter);
    }

    private TmdbResponseException tooLarge() {

        return new TmdbResponseException("TMDB response exceeds configured limit", null,
                TmdbOutcome.REJECTED, status, attempt, retryAfter);
    }

    // HTTP/1.x connection close alone cannot distinguish a complete body from a dropped connection.
    private static boolean hasDefiniteFraming(Response response) {
        List<String> lengths = response.headers("Content-Length");
        List<String> transfers = response.headers("Transfer-Encoding");
        if (!transfers.isEmpty()) {

            return response.protocol() == Protocol.HTTP_1_1 && lengths.isEmpty()
                    && transfers.size() == 1 && "chunked".equalsIgnoreCase(transfers.getFirst());
        }
        if (!lengths.isEmpty()) {

            return lengths.size() == 1 && lengths.getFirst().matches("[0-9]+") && response.body().contentLength() >= 0;
        }

        return response.protocol() == Protocol.HTTP_2 || response.protocol() == Protocol.H2_PRIOR_KNOWLEDGE;
    }

    static final class MisdirectedRequest extends ProtocolException {
    }
}
