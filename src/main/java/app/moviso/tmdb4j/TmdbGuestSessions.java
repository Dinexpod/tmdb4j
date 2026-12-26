package app.moviso.tmdb4j;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

import app.moviso.tmdb4j.model.rated.RatedMovieResultsPage;
import app.moviso.tmdb4j.model.rated.RatedTvEpisodeResultsPage;
import app.moviso.tmdb4j.model.rated.RatedTvSeriesResultsPage;
import app.moviso.tmdb4j.tools.ApiUrl;
import app.moviso.tmdb4j.tools.TmdbException;
import app.moviso.tmdb4j.tools.sortby.AccountSortBy;

/**
 * The movie database api for guest sessions. See the
 * <a href="https://developer.themoviedb.org/reference/guest-session-rated-movies">documentation</a> for more info.
 */
public class TmdbGuestSessions extends AbstractTmdbApi {
    protected static final String TMDB_METHOD_GUEST_SESSIONS = "guest_session";

    /**
     * Create a new TmdbGuestSessions instance to call the guest sessions related TMDb API methods.
     */
    public TmdbGuestSessions(TmdbApi tmdbApi) {
        super(tmdbApi);
    }

    /**
     * Numeric ID overload of {@link #getRatedMovies(String, String, Integer, AccountSortBy)}.
     */
    public RatedMovieResultsPage getRatedMovies(int guestSessionId, String language, Integer page,
                                                AccountSortBy sortBy) throws TmdbException {

        return getRatedMovies(Integer.toString(guestSessionId), language, page, sortBy);
    }

    /**
     * <p>Get the rated movies for a guest session.</p>
     * <p>See the <a href="https://developer.themoviedb.org/reference/guest-session-rated-movies">documentation</a> for more info.</p>
     *
     * @param guestSessionId The guest session id of the user.
     * @param language       nullable - The language to query the results in. Default: en-US.
     * @param page           nullable - The page of results to return. Default: 1.
     * @param sortBy         nullable - The sort order of the results.
     * @return The rated movies of the user.
     * @throws TmdbException If there was an error making the request or mapping the response.
     */
    public RatedMovieResultsPage getRatedMovies(String guestSessionId, String language, Integer page,
                                                AccountSortBy sortBy) throws TmdbException {
        String id = encodeGuestSessionId(guestSessionId);
        ApiUrl apiUrl = new ApiUrl(TMDB_METHOD_GUEST_SESSIONS, id, "rated/movies")
            .addLanguage(language)
            .addPage(page)
            .addSortBy(sortBy);

        return mapJsonResult(apiUrl, RatedMovieResultsPage.class);
    }

    /**
     * Numeric ID overload of {@link #getRatedTvSeries(String, String, Integer, AccountSortBy)}.
     */
    public RatedTvSeriesResultsPage getRatedTvSeries(int guestSessionId, String language, Integer page,
                                                     AccountSortBy sortBy) throws TmdbException {

        return getRatedTvSeries(Integer.toString(guestSessionId), language, page, sortBy);
    }

    /**
     * <p>Get the rated tv shows for a guest session.</p>
     * <p>See the <a href="https://developer.themoviedb.org/reference/guest-session-rated-tv">documentation</a> for more info.</p>
     *
     * @param guestSessionId The guest session id of the user.
     * @param language       nullable - The language to query the results in. Default: en-US.
     * @param page           nullable - The page of results to return. Default: 1.
     * @param sortBy         nullable - The sort order of the results.
     * @return The rated tv series of the user.
     * @throws TmdbException If there was an error making the request or mapping the response.
     */
    public RatedTvSeriesResultsPage getRatedTvSeries(String guestSessionId, String language, Integer page,
                                                     AccountSortBy sortBy) throws TmdbException {
        String id = encodeGuestSessionId(guestSessionId);
        ApiUrl apiUrl = new ApiUrl(TMDB_METHOD_GUEST_SESSIONS, id, "rated/tv")
            .addLanguage(language)
            .addPage(page)
            .addSortBy(sortBy);

        return mapJsonResult(apiUrl, RatedTvSeriesResultsPage.class);
    }

    /**
     * Numeric ID overload of {@link #getRatedTvEpisodes(String, String, Integer, AccountSortBy)}.
     */
    public RatedTvEpisodeResultsPage getRatedTvEpisodes(int guestSessionId, String language, Integer page,
                                                        AccountSortBy sortBy) throws TmdbException {

        return getRatedTvEpisodes(Integer.toString(guestSessionId), language, page, sortBy);
    }

    /**
     * <p>Get the rated tv episodes for a guest session.</p>
     * <p>See the <a href="https://developer.themoviedb.org/reference/guest-session-rated-tv-episodes">documentation</a> for more info.</p>
     *
     * @param guestSessionId The guest session id of the user.
     * @param language       nullable - The language to query the results in. Default: en-US.
     * @param page           nullable - The page of results to return. Default: 1.
     * @param sortBy         nullable - The sort order of the results.
     * @return The rated tv episodes of the user.
     * @throws TmdbException If there was an error making the request or mapping the response.
     */
    public RatedTvEpisodeResultsPage getRatedTvEpisodes(String guestSessionId, String language, Integer page,
                                                        AccountSortBy sortBy) throws TmdbException {
        String id = encodeGuestSessionId(guestSessionId);
        ApiUrl apiUrl = new ApiUrl(TMDB_METHOD_GUEST_SESSIONS, id, "rated/tv/episodes")
            .addLanguage(language)
            .addPage(page)
            .addSortBy(sortBy);

        return mapJsonResult(apiUrl, RatedTvEpisodeResultsPage.class);
    }

    private static String encodeGuestSessionId(String guestSessionId) {
        if (guestSessionId == null || guestSessionId.isBlank() || guestSessionId.equals(".") || guestSessionId.equals("..")) {
            throw new IllegalArgumentException("A valid guest session ID is required.");
        }

        return URLEncoder.encode(guestSessionId, StandardCharsets.UTF_8).replace("+", "%20");
    }
}
