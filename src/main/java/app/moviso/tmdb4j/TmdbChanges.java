package app.moviso.tmdb4j;

import java.util.Objects;

import app.moviso.tmdb4j.model.changes.ChangesResultsPage;
import app.moviso.tmdb4j.tools.ApiUrl;
import app.moviso.tmdb4j.tools.TmdbException;

/**
 * The movie database api for changes. See the
 * <a href="https://developer.themoviedb.org/reference/changes-movie-list">documentation</a> for more info.
 */
public class TmdbChanges extends AbstractTmdbApi {
    protected static final String TMDB_METHOD_CHANGES = "changes";

    protected static final String TMDB_METHOD_MOVIE = "movie";

    protected static final String TMDB_METHOD_PERSON = "person";

    protected static final String TMDB_METHOD_TV = "tv";

    /**
     * Create a new TmdbChanges instance to call the changes related TMDb API methods.
     */
    TmdbChanges(TmdbApi tmdbApi) {
        super(tmdbApi);
    }

    /**
     * <p>Get a list of all the movie ids that have been changed in the past 24 hours.</p>
     * <p>See the <a href="https://developer.themoviedb.org/reference/changes-movie-list">documentation</a> for more info.</p>
     *
     * @param startDate nullable - The start date, in format: YYYY-MM-DD.
     * @param endDate   nullable - The end date, in format: YYYY-MM-DD.
     * @param page      nullable - The page of results to return. Default: 1.
     * @return The changes results page.
     * @throws TmdbException If there was an error making the request or mapping the response.
     */
    public ChangesResultsPage getMovieChangesList(String startDate, String endDate, Integer page) throws TmdbException {

        return getMovieChangesList(ChangeRange.parse(startDate, endDate), page);
    }

    /**
     * Lists changed movie IDs for the supplied date range.
     *
     * @param range date bounds, either or both of which can be omitted
     * @param page optional one-based page
     * @return a page of changes
     * @throws TmdbException if the request or response mapping fails
     */
    public ChangesResultsPage getMovieChangesList(ChangeRange range, Integer page) throws TmdbException {

        return changes(TMDB_METHOD_MOVIE, range, page);
    }

    /**
     * <p>Get a list of all the people ids that have been changed in the past 24 hours.</p>
     * <p>See the <a href="https://developer.themoviedb.org/reference/changes-people-list">documentation</a> for more info.</p>
     *
     * @param startDate nullable - The start date, in format: YYYY-MM-DD.
     * @param endDate   nullable - The end date, in format: YYYY-MM-DD.
     * @param page      nullable - The page of results to return. Default: 1.
     * @return The changes results page.
     * @throws TmdbException If there was an error making the request or mapping the response.
     */
    public ChangesResultsPage getPeopleChangesList(String startDate, String endDate, Integer page) throws TmdbException {

        return getPeopleChangesList(ChangeRange.parse(startDate, endDate), page);
    }

    /**
     * Lists changed person IDs for the supplied date range.
     *
     * @param range date bounds, either or both of which can be omitted
     * @param page optional one-based page
     * @return a page of changes
     * @throws TmdbException if the request or response mapping fails
     */
    public ChangesResultsPage getPeopleChangesList(ChangeRange range, Integer page) throws TmdbException {

        return changes(TMDB_METHOD_PERSON, range, page);
    }

    /**
     * <p>Get a list of all the tv ids that have been changed in the past 24 hours.</p>
     * <p>See the <a href="https://developer.themoviedb.org/reference/changes-tv-list">documentation</a> for more info.</p>
     *
     * @param startDate nullable - The start date, in format: YYYY-MM-DD.
     * @param endDate   nullable - The end date, in format: YYYY-MM-DD.
     * @param page      nullable - The page of results to return. Default: 1.
     * @return nullable - The changes results page.
     * @throws TmdbException If there was an error making the request or mapping the response.
     */
    public ChangesResultsPage getTvChangesList(String startDate, String endDate, Integer page) throws TmdbException {

        return getTvChangesList(ChangeRange.parse(startDate, endDate), page);
    }

    /**
     * Lists changed TV series IDs for the supplied date range.
     *
     * @param range date bounds, either or both of which can be omitted
     * @param page optional one-based page
     * @return a page of changes
     * @throws TmdbException if the request or response mapping fails
     */
    public ChangesResultsPage getTvChangesList(ChangeRange range, Integer page) throws TmdbException {

        return changes(TMDB_METHOD_TV, range, page);
    }

    private ChangesResultsPage changes(String resource, ChangeRange range, Integer page) throws TmdbException {
        Objects.requireNonNull(range, "range");
        ApiUrl apiUrl = new ApiUrl(resource, TMDB_METHOD_CHANGES)
            .addQueryParam("start_date", range.startDate())
            .addQueryParam("end_date", range.endDate())
            .addPage(page);

        return mapJsonResult(apiUrl, ChangesResultsPage.class);
    }
}
