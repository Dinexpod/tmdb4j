package app.moviso.tmdb4j.tools;

/**
 * Outcome of a transport operation. Only a confirmed TMDB code 34 means the requested resource was absent.
 */
public enum TmdbOutcome {
    SUCCESS,
    RESOURCE_NOT_FOUND,
    INCOMPLETE,
    RATE_LIMITED,
    TRANSIENT_ERROR,
    REJECTED,
    TIMEOUT,
    CANCELLED
}
