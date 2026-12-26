package app.moviso.tmdb4j.tools;

import java.time.Duration;

/**
 * Low-cardinality HTTP telemetry. No URLs, IDs, query values, headers or response bodies are included.
 * Status zero means no HTTP status was available. Attempts exclude admission timeouts.
 *
 * @param operation low-cardinality endpoint group
 * @param method HTTP method
 * @param outcome HTTP and document validation outcome before model mapping
 * @param httpStatus last HTTP status or zero
 * @param attempts count of dispatched attempts
 * @param elapsed total transport time including queue and retries
 */
public record TmdbRequestEvent(String operation, RequestType method, TmdbOutcome outcome,
                               int httpStatus, int attempts, Duration elapsed) {
}
