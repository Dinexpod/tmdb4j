package app.moviso.tmdb4j.tools;

import app.moviso.tmdb4j.model.core.responses.TmdbResponseException;

/**
 * HTTP-aware extension point for custom clients. A transport owns its retries, deadlines, size limits
 * and cancellation, and must accurately report framing and the total number of physical attempts.
 * Implementations used for batches must be thread-safe.
 */
@FunctionalInterface
public interface TmdbTransport {
    /** Returns the final response, including non-success statuses. Never log request parameters. */
    TmdbHttpResponse execute(String url, String jsonBody, RequestType method) throws TmdbResponseException;

    /** Exposes a validating adapter for the existing reader API. */
    static TmdbUrlReader asReader(TmdbTransport transport) {

        return (url, body, method) -> {
            TmdbHttpResponse response = transport.execute(url, body, method);
            if (response == null) {
                throw new TmdbResponseException("Missing TMDB transport response");
            }

            return response.checkedBody(url);
        };
    }
}
