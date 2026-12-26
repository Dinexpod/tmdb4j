package app.moviso.tmdb4j.tools;

import java.time.Duration;
import java.util.Objects;
import java.util.function.Consumer;

import lombok.With;

/**
 * Immutable limits shared by every request using the same client. Each with-method returns a new value.
 * The timeout covers admission, attempts and backoff. The listener runs after the HTTP operation.
 *
 * @param timeout maximum duration of one HTTP operation, including retries
 * @param maxConcurrentRequests concurrent attempts admitted by this client
 * @param requestsPerSecond maximum rate of admission, paced evenly
 * @param maxAttempts maximum total attempts on safe GETs, from one to three
 * @param maxResponseBytes upper bound for both wire and decompressed bodies
 * @param listener per-operation HTTP observer, called on the calling thread
 */
@With
public record TmdbClientOptions(Duration timeout, int maxConcurrentRequests, int requestsPerSecond,
                                int maxAttempts, int maxResponseBytes, Consumer<TmdbRequestEvent> listener) {
    /** Reject invalid limits before any requests are made. */
    public TmdbClientOptions {
        Objects.requireNonNull(timeout, "timeout");
        Objects.requireNonNull(listener, "listener");
        if (timeout.isNegative() || timeout.isZero() || timeout.compareTo(Duration.ofDays(1)) > 0) {
            throw new IllegalArgumentException("Timeout must be positive and at most one day");
        }
        if (maxConcurrentRequests < 1 || requestsPerSecond < 1 || maxAttempts < 1 || maxAttempts > 3
                || maxResponseBytes < 1 || maxResponseBytes == Integer.MAX_VALUE) {
            throw new IllegalArgumentException("Limits must be positive, attempts at most 3 and response size below Integer.MAX_VALUE");
        }
    }

    /** Default policy for one client, independent of other API tokens and clients. */
    public static TmdbClientOptions defaults() {

        return new TmdbClientOptions(Duration.ofSeconds(60), 8, 30, 3, 16 * 1024 * 1024, event -> { });
    }
}
