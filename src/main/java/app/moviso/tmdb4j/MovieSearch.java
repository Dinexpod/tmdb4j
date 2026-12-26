package app.moviso.tmdb4j;

/**
 * Immutable filters for {@link TmdbSearch#searchMovie(MovieSearch)}.
 * Start with {@code MovieSearch.query("Dune").language("uk-UA").page(1).build()}.
 * Null filters are omitted so TMDB applies its defaults.
 *
 * @param query the required movie title or search phrase
 * @param includeAdult whether to include adult results
 * @param language the result language
 * @param primaryReleaseYear restrict matches to the primary release year
 * @param page the one-based page number
 * @param region the region for release information
 * @param year a release year to match
 */
public record MovieSearch(String query, Boolean includeAdult, String language, Integer primaryReleaseYear,
                          Integer page, String region, Integer year) {
    /**
     * Validates the search before sending a request.
     */
    public MovieSearch {
        if (query == null || query.trim().isBlank()) {
            throw new IllegalArgumentException("A movie search query is required.");
        }
        query = query.trim();
        if (page != null && page < 1) {
            throw new IllegalArgumentException("Page must be positive.");
        }
        if ((primaryReleaseYear != null && primaryReleaseYear < 1) || (year != null && year < 1)) {
            throw new IllegalArgumentException("Release years must be positive.");
        }
        if (region != null && region.trim().isBlank()) {
            throw new IllegalArgumentException("Region must not be blank.");
        }
    }

    /**
     * Starts a search with all optional filters unset.
     */
    public static Builder query(String query) {

        return new Builder(query);
    }

    @Override
    public String toString() {

        return "MovieSearch[redacted]";
    }

    /**
     * Collects optional filters. Building a request takes a snapshot of the current values.
     */
    public static final class Builder {
        private final String query;
        private Boolean includeAdult;
        private String language;
        private Integer primaryReleaseYear;
        private Integer page;
        private String region;
        private Integer year;

        private Builder(String query) {
            this.query = query;
        }

        /**
         * Includes or excludes adult results explicitly.
         */
        public Builder includeAdult(boolean includeAdult) {
            this.includeAdult = includeAdult;

            return this;
        }

        /**
         * Selects the language of the response.
         */
        public Builder language(String language) {
            this.language = language;

            return this;
        }

        /**
         * Restricts results by primary release year.
         */
        public Builder primaryReleaseYear(int primaryReleaseYear) {
            this.primaryReleaseYear = primaryReleaseYear;

            return this;
        }

        /**
         * Selects a one-based page.
         */
        public Builder page(int page) {
            this.page = page;

            return this;
        }

        /**
         * Selects the region for release information.
         */
        public Builder region(String region) {
            this.region = region;

            return this;
        }

        /**
         * Filters by release year, independently of the primary release year.
         */
        public Builder year(int year) {
            this.year = year;

            return this;
        }

        /**
         * Creates an immutable request which can be reused across threads.
         */
        public MovieSearch build() {

            return new MovieSearch(query, includeAdult, language, primaryReleaseYear, page, region, year);
        }
    }
}
