package app.moviso.tmdb4j;

import java.util.Objects;

import app.moviso.tmdb4j.model.movies.MovieDb;
import app.moviso.tmdb4j.tools.TmdbException;

/**
 * One outcome in a movie detail batch. The requested ID remains available even if mapping failed.
 */
public sealed interface MovieDetailResult {
    /**
     * The original request's movie ID.
     */
    int movieId();

    /**
     * A validated movie. The returned model retains the mutability of single movie lookups.
     *
     * @param movieId requested movie ID
     * @param movie validated detail response
     */
    record Success(int movieId, MovieDb movie) implements MovieDetailResult {
        /**
         * Creates a result for a matching movie.
         */
        public Success {
            if (movieId <= 0 || movie.getId() != movieId) {
                throw new IllegalArgumentException("Mismatched movie ID");
            }
        }

        @Override
        public String toString() {

            return "Success[movieId=" + movieId + "]";
        }
    }

    /**
     * An unsuccessful lookup with the same checked exception a single request would throw.
     *
     * @param movieId requested movie ID
     * @param error checked TMDB failure
     */
    record Failure(int movieId, TmdbException error) implements MovieDetailResult {
        /**
         * Creates a failure for a specific movie.
         */
        public Failure {
            if (movieId <= 0) {
                throw new IllegalArgumentException("Invalid movie ID");
            }
            Objects.requireNonNull(error, "error");
        }

        @Override
        public String toString() {

            return "Failure[movieId=" + movieId + ", error=" + error.getClass().getSimpleName() + "]";
        }
    }
}
