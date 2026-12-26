package app.moviso.tmdb4j;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

/**
 * A date range for change lists and individual resources. Either or both bounds may be omitted.
 *
 * @param startDate optional first date
 * @param endDate optional last date
 */
public record ChangeRange(LocalDate startDate, LocalDate endDate) {
    /**
     * Checks the order and maximum distance between two supplied dates.
     */
    public ChangeRange {
        if (startDate != null && endDate != null) {
            if (endDate.isBefore(startDate)) {
                throw new IllegalArgumentException("The end date must not precede the start date.");
            }
            if (ChronoUnit.DAYS.between(startDate, endDate) > 14) {
                throw new IllegalArgumentException("The date range must be less than or equal to 14 days.");
            }
        }
    }

    static ChangeRange parse(String startDate, String endDate) {
        LocalDate start = startDate == null ? null : LocalDate.parse(startDate);
        LocalDate end = endDate == null ? null : LocalDate.parse(endDate);

        return new ChangeRange(start, end);
    }

    String startParameter() {

        return startDate == null ? null : startDate.toString();
    }

    String endParameter() {

        return endDate == null ? null : endDate.toString();
    }
}
