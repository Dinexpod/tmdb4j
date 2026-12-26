package app.moviso.tmdb4j;

import java.util.Objects;

import app.moviso.tmdb4j.model.core.responses.TmdbResponseException;
import app.moviso.tmdb4j.tools.RequestType;
import app.moviso.tmdb4j.tools.TmdbClientOptions;
import app.moviso.tmdb4j.tools.TmdbHttpClient;
import app.moviso.tmdb4j.tools.TmdbJsonResponse;
import app.moviso.tmdb4j.tools.TmdbTransport;
import app.moviso.tmdb4j.tools.TmdbUrlReader;
import lombok.AccessLevel;
import lombok.Getter;

/**
 * The movie db api for getting started. See the
 * <a href="https://developer.themoviedb.org/docs/getting-started">documentation</a> for more info.
 *
 * @author Holger Brandl.
 */
public class TmdbApi {
    /**
     * Http client to make requests to the movie database api.
     */
    @Getter(AccessLevel.PROTECTED)
    private final TmdbUrlReader tmdbUrlReader;
    private final boolean validatesHttp;

    /**
     * Constructor.
     *
     * @param apiKey your TMDB api key
     */
    public TmdbApi(String apiKey) {
        this(apiKey, TmdbClientOptions.defaults());
    }

    /** Creates a client whose endpoints share admission limits, retries and telemetry. */
    public TmdbApi(String apiKey, TmdbClientOptions options) {
        this.tmdbUrlReader = new TmdbHttpClient(apiKey, options);
        this.validatesHttp = true;
    }

    /** Uses an HTTP-aware custom transport, with shared document and status validation. */
    public static TmdbApi withTransport(TmdbTransport transport) {

        return new TmdbApi(transport);
    }

    private TmdbApi(TmdbTransport transport) {
        this.tmdbUrlReader = TmdbTransport.asReader(Objects.requireNonNull(transport, "transport"));
        this.validatesHttp = true;
    }

    /**
     * Constructor.
     *
     * @param tmdbUrlReader the url reader to use
     */
    public TmdbApi(TmdbUrlReader tmdbUrlReader) {
        this.tmdbUrlReader = Objects.requireNonNull(tmdbUrlReader, "tmdbUrlReader");
        this.validatesHttp = false;
    }

    String readDocument(String url, String body, RequestType method) throws TmdbResponseException {
        TmdbUrlReader reader = getTmdbUrlReader();
        String document = reader.readUrl(url, body, method);
        if (validatesHttp && reader == tmdbUrlReader) {

            return document;
        }
        // A string-only reader (including a subclass override) cannot prove a 404 from JSON alone.
        // No synthetic HTTP status or attempt count for readers that do not report them.
        var code = TmdbJsonResponse.readStatus(document, url);
        if (code != null && code.getHttpStatus() == 404) {
            throw new TmdbResponseException("Unconfirmed TMDB resource status");
        }
        if (code != null && !code.isSuccess()) {
            throw new TmdbResponseException(code);
        }

        return document;
    }

    public TmdbAccount getAccount() {
        return new TmdbAccount(this);
    }

    public TmdbAuthentication getAuthentication() {
        return new TmdbAuthentication(this);
    }

    public TmdbCertifications getCertifications() {
        return new TmdbCertifications(this);
    }

    public TmdbChanges getChanges() {
        return new TmdbChanges(this);
    }

    public TmdbCollections getCollections() {
        return new TmdbCollections(this);
    }

    public TmdbCompanies getCompanies() {
        return new TmdbCompanies(this);
    }

    public TmdbConfiguration getConfiguration() {
        return new TmdbConfiguration(this);
    }

    public TmdbCredits getCredits() {
        return new TmdbCredits(this);
    }

    public TmdbDiscover getDiscover() {
        return new TmdbDiscover(this);
    }

    public TmdbFind getFind() {
        return new TmdbFind(this);
    }

    public TmdbGenre getGenre() {
        return new TmdbGenre(this);
    }

    public TmdbGuestSessions getGuestSessions() {
        return new TmdbGuestSessions(this);
    }

    public TmdbKeywords getKeywords() {
        return new TmdbKeywords(this);
    }

    public TmdbLists getLists() {
        return new TmdbLists(this);
    }

    public TmdbMovieLists getMovieLists() {
        return new TmdbMovieLists(this);
    }

    public TmdbMovies getMovies() {
        return new TmdbMovies(this);
    }

    public TmdbNetworks getNetworks() {
        return new TmdbNetworks(this);
    }

    public TmdbPeopleLists getPeopleLists() {
        return new TmdbPeopleLists(this);
    }

    public TmdbPeople getPeople() {
        return new TmdbPeople(this);
    }

    public TmdbReviews getReviews() {
        return new TmdbReviews(this);
    }

    public TmdbSearch getSearch() {
        return new TmdbSearch(this);
    }

    public TmdbTrending getTrending() {
        return new TmdbTrending(this);
    }

    public TmdbTvEpisodes getTvEpisodes() {
        return new TmdbTvEpisodes(this);
    }

    public TmdbTvEpisodeGroups getTvEpisodeGroups() {
        return new TmdbTvEpisodeGroups(this);
    }

    public TmdbTvSeasons getTvSeasons() {
        return new TmdbTvSeasons(this);
    }

    public TmdbTvSeries getTvSeries() {
        return new TmdbTvSeries(this);
    }

    public TmdbTvSeriesLists getTvSeriesLists() {
        return new TmdbTvSeriesLists(this);
    }

    public TmdbWatchProviders getWatchProviders() {
        return new TmdbWatchProviders(this);
    }
}
