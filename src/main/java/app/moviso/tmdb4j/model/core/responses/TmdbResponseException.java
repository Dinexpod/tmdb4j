package app.moviso.tmdb4j.model.core.responses;

import java.io.Serial;
import java.time.Duration;

import app.moviso.tmdb4j.tools.TmdbException;
import app.moviso.tmdb4j.tools.TmdbOutcome;
import app.moviso.tmdb4j.tools.TmdbResponseCode;
import lombok.Getter;
import lombok.ToString;

/**
 * A TMDB failure. The HTTP status and attempt count are zero if unavailable.
 * Retry-after is nullable and reports the server's requested wait, even when it exceeds the time budget.
 */
@Getter
@ToString
public class TmdbResponseException extends TmdbException {
    @Serial
    private static final long serialVersionUID = -398602370109471012L;

    private final TmdbResponseCode responseCode;
    private final TmdbOutcome outcome;
    private final int httpStatus;
    private final int attempts;
    private final Duration retryAfter;

    /** For readers that have already verified a TMDB error. */
    public TmdbResponseException(TmdbResponseCode responseCode) {
        this(responseCode.toString(), responseCode, classify(responseCode), 0, 0, null);
    }

    /** For response validation failures without a confirmed code. */
    public TmdbResponseException(String message) {
        this(message, null, TmdbOutcome.INCOMPLETE, 0, 0, null);
    }

    /** Preserves the existing custom reader constructor. */
    public TmdbResponseException(Exception exception) {
        super(exception);
        this.responseCode = null;
        this.outcome = TmdbOutcome.TRANSIENT_ERROR;
        this.httpStatus = 0;
        this.attempts = 0;
        this.retryAfter = null;
    }

    /** Constructs an error from verified response metadata and a safe diagnostic message. */
    public TmdbResponseException(String message, TmdbResponseCode code, TmdbOutcome outcome,
                                 int httpStatus, int attempts, Duration retryAfter) {
        super(message);
        this.responseCode = code;
        this.outcome = outcome;
        this.httpStatus = httpStatus;
        this.attempts = attempts;
        this.retryAfter = retryAfter;
    }

    /** Infers the outcome for exceptions serialized by 2.x, which had only a response code. */
    public TmdbOutcome getOutcome() {
        if (outcome != null) {

            return outcome;
        }

        return responseCode == null ? TmdbOutcome.INCOMPLETE : classify(responseCode);
    }

    private static TmdbOutcome classify(TmdbResponseCode code) {

        return switch (code) {
            case RESOURCE_NOT_FOUND -> TmdbOutcome.RESOURCE_NOT_FOUND;
            case REQUEST_LIMIT_EXCEEDED -> TmdbOutcome.RATE_LIMITED;
            default -> code.getHttpStatus() >= 500 ? TmdbOutcome.TRANSIENT_ERROR : TmdbOutcome.REJECTED;
        };
    }
}
