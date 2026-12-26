package app.moviso.tmdb4j.tools;

import java.time.Duration;

import app.moviso.tmdb4j.model.core.responses.TmdbResponseException;

/**
 * Decoded HTTP response. Mark complete only after checking the entire transfer, including encoding
 * and framing. The body can contain secrets and is excluded from the string representation.
 *
 * @param status HTTP status from the last attempt
 * @param body decoded response document, possibly missing on failure
 * @param complete whether framing and decoding were verified
 * @param attempts total physical request count
 * @param retryAfter optional wait specified by the server
 */
public record TmdbHttpResponse(int status, String body, boolean complete, int attempts, Duration retryAfter) {
    /** Constructs a response with a nullable server delay. */
    public TmdbHttpResponse {
        if (status < 100 || status > 599 || attempts < 1 || retryAfter != null && retryAfter.isNegative()) {
            throw new IllegalArgumentException("Invalid TMDB response metadata");
        }
    }

    @Override
    public String toString() {

        return "TmdbHttpResponse[status=" + status + ", complete=" + complete + ", attempts=" + attempts + "]";
    }

    /** Only a complete matching first response may establish a not-found status. */
    public String checkedBody(String url) throws TmdbResponseException {
        return verifyCode(readCode(url));
    }

    TmdbResponseCode readCode(String url) throws TmdbResponseException {
        if (!complete || status == 206) {
            throw failure(status, null, attempts, retryAfter);
        }
        try {

            return TmdbJsonResponse.readStatus(body, url);
        }
        catch (TmdbResponseException invalid) {
            if (status >= 200 && status < 300) {
                throw new TmdbResponseException(invalid.getMessage(), null, TmdbOutcome.INCOMPLETE, status, attempts, retryAfter);
            }
            throw failure(status, null, attempts, retryAfter);
        }
    }

    String verifyCode(TmdbResponseCode code) throws TmdbResponseException {
        boolean success = status >= 200 && status < 300;
        if (success && (code == null || code.isSuccess())) {

            return body;
        }
        if (code == null || code.isSuccess() || (code.getHttpStatus() == 404 && (status != 404 || attempts != 1))
                || (!success && status != code.getHttpStatus())) {
            throw failure(status, null, attempts, retryAfter);
        }
        throw failure(status, code, attempts, retryAfter);
    }

    static TmdbResponseException failure(int status, TmdbResponseCode code, int attempts, Duration retryAfter) {
        TmdbOutcome outcome;
        if (code == TmdbResponseCode.RESOURCE_NOT_FOUND) {
            outcome = TmdbOutcome.RESOURCE_NOT_FOUND;
        }
        else if (status == 429 || code == TmdbResponseCode.REQUEST_LIMIT_EXCEEDED) {
            outcome = TmdbOutcome.RATE_LIMITED;
        }
        else if (status == 0 || status == 408 || status >= 500 || code != null && code.getHttpStatus() >= 500) {
            outcome = TmdbOutcome.TRANSIENT_ERROR;
        }
        else if (code == null && (status == 404 || status >= 200 && status < 300)) {
            outcome = TmdbOutcome.INCOMPLETE;
        }
        else {
            outcome = TmdbOutcome.REJECTED;
        }
        String message = code == null ? "TMDB request failed. HTTP status=" + status : code.toString();

        return new TmdbResponseException(message, code, outcome, status, attempts, retryAfter);
    }
}
