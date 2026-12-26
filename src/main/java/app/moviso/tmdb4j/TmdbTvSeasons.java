package app.moviso.tmdb4j;

import app.moviso.tmdb4j.model.core.responses.TmdbResponseException;
import app.moviso.tmdb4j.model.core.video.VideoResults;
import app.moviso.tmdb4j.model.core.watchproviders.ProviderResults;
import app.moviso.tmdb4j.model.tv.core.Translations;
import app.moviso.tmdb4j.model.tv.core.credits.AggregateCredits;
import app.moviso.tmdb4j.model.tv.core.credits.Credits;
import app.moviso.tmdb4j.model.tv.season.AccountStateResults;
import app.moviso.tmdb4j.model.tv.season.ChangeResults;
import app.moviso.tmdb4j.model.tv.season.ExternalIds;
import app.moviso.tmdb4j.model.tv.season.Images;
import app.moviso.tmdb4j.model.tv.season.TvSeasonDb;
import app.moviso.tmdb4j.tools.ApiUrl;
import app.moviso.tmdb4j.tools.TmdbException;
import app.moviso.tmdb4j.tools.appendtoresponse.AppendToResponse;
import app.moviso.tmdb4j.tools.appendtoresponse.TvSeasonsAppendToResponse;

import static app.moviso.tmdb4j.TmdbTvSeries.TMDB_METHOD_TV;

/**
 * The movie database api for tv seasons. See the
 * <a href="https://developer.themoviedb.org/reference/tv-season-details">documentation</a> for more info.
 */
public class TmdbTvSeasons extends AbstractTmdbApi {
    public static final String TMDB_METHOD_TV_SEASON = "season";

    /**
     * Create a new TmdbTvSeasons instance to call the tv seasons TMDb API methods.
     */
    TmdbTvSeasons(TmdbApi tmdbApi) {
        super(tmdbApi);
    }

    /**
     * <p>Query the details of the TV season.</p>
     * <p>See the <a href="https://developer.themoviedb.org/reference/tv-season-details">documentation</a> for more info.</p>
     *
     * @param seriesId         The TMDb id of the TV series.
     * @param seasonNumber     The season number.
     * @param language         nullable - The language to query the results in. Default: en-US.
     * @param appendToResponse nullable - additional namespaces to append to the result (20 max).
     * @return The TV season details.
     * @throws TmdbException If there was an error making the request or mapping the response.
     */
    public TvSeasonDb getDetails(int seriesId, int seasonNumber, String language, TvSeasonsAppendToResponse... appendToResponse)
        throws TmdbException {

        return details(seriesId, seasonNumber, language, null, appendToResponse);
    }

    /**
     * Gets details with images and optional additional sections. The image language filter is separate
     * from the language of the description. Use the literal "null" for images without a language.
     *
     * @param seriesId TMDB identifier or number
     * @param seasonNumber TMDB identifier or number
     * @param language language of the details
     * @param imageLanguages image language codes, for example {"uk", "en", "null"}
     * @param appendToResponse additional responses, images are always included
     * @return the details with images
     * @throws TmdbException if the request fails
     */
    public TvSeasonDb getDetailsWithImages(int seriesId, int seasonNumber, String language, String[] imageLanguages,
                                           TvSeasonsAppendToResponse... appendToResponse) throws TmdbException {

        return details(seriesId, seasonNumber, language, imageLanguages, withImages(TvSeasonsAppendToResponse.IMAGES, appendToResponse));
    }

    private TvSeasonDb details(int seriesId, int seasonNumber, String language, String[] imageLanguages,
                               AppendToResponse[] appendToResponse) throws TmdbException {
        ApiUrl apiUrl = new ApiUrl(TMDB_METHOD_TV, seriesId, TMDB_METHOD_TV_SEASON, seasonNumber)
            .addLanguage(language)
            .addAppendToResponses(appendToResponse)
            .addQueryParamCommandSeparated("include_image_language", imageLanguages);
        TvSeasonDb season = mapJsonResult(apiUrl, TvSeasonDb.class);
        checkSeason(season, seriesId, seasonNumber, season.getSeasonNumber());
        if (season.getNewItems().containsKey("episode_number")) {
            throw new TmdbResponseException("Expected a season, received an episode");
        }
        TmdbSnapshotGuard.checkEpisodes(season, seriesId);
        checkAppendedTranslations(season.getTranslations(), appendToResponse);

        return season;
    }

    /**
     * <p>Get the rating, watchlist and favourite status.</p>
     * <p>See the <a href="https://developer.themoviedb.org/reference/tv-season-account-states">documentation</a> for more info.</p>
     *
     * @param seriesId       The TMDb id of the TV series.
     * @param seasonNumber   The season number.
     * @param sessionId      nullable - The session id of the user.
     * @param guestSessionId nullable - The guest session id of the user.
     * @return The account states.
     * @throws TmdbException If there was an error making the request or mapping the response.
     */
    public AccountStateResults getAccountStates(int seriesId, int seasonNumber, String sessionId, String guestSessionId)
        throws TmdbException {
        ApiUrl apiUrl = new ApiUrl(TMDB_METHOD_TV, seriesId, TMDB_METHOD_TV_SEASON, seasonNumber, "account_states")
            .addQueryParam("session_id", sessionId)
            .addQueryParam("guest_session_id", guestSessionId);
        return mapJsonResult(apiUrl, AccountStateResults.class);
    }

    /**
     * <p>Get the aggregate credits (cast and crew) that have been added to a TV season.</p>
     * <p>See the <a href="https://developer.themoviedb.org/reference/tv-season-aggregate-credits">documentation</a> for more info.</p>
     *
     * @param seriesId     The TMDb id of the TV series.
     * @param seasonNumber The season number.
     * @param language     nullable - The language to query the results in. Default: en-US.
     * @return The aggregate credits.
     * @throws TmdbException If there was an error making the request or mapping the response.
     */
    public AggregateCredits getAggregateCredits(int seriesId, int seasonNumber, String language) throws TmdbException {
        ApiUrl apiUrl = new ApiUrl(TMDB_METHOD_TV, seriesId, TMDB_METHOD_TV_SEASON, seasonNumber, "aggregate_credits")
            .addLanguage(language);
        return mapJsonResult(apiUrl, AggregateCredits.class);
    }

    /**
     * <p>Get the recent changes for a TV season.</p>
     * <p>See the <a href="https://developer.themoviedb.org/reference/tv-season-changes-by-id">documentation</a> for more info.</p>
     *
     * @param seasonId  The TMDb id of the TV season.
     * @param startDate nullable - The start date, in format: YYYY-MM-DD.
     * @param endDate   nullable - The end date, in format: YYYY-MM-DD.
     * @param page      nullable - The page of results to return. Default: 1.
     * @return The changes.
     * @throws TmdbException If there was an error making the request or mapping the response.
     */
    public ChangeResults getChanges(int seasonId, String startDate, String endDate, int page) throws TmdbException {
        ApiUrl apiUrl = new ApiUrl(TMDB_METHOD_TV, TMDB_METHOD_TV_SEASON, seasonId, "changes")
            .addQueryParam("start_date", startDate)
            .addQueryParam("end_date", endDate)
            .addPage(page);
        return mapJsonResult(apiUrl, ChangeResults.class);
    }

    /**
     * Gets the changes for one TV season in the supplied date range.
     *
     * @param seasonId the TMDB ID of the TV season
     * @param range date bounds, either or both of which can be omitted
     * @param page the result page
     * @return changes to this TV season
     * @throws TmdbException if the request or response mapping fails
     */
    public ChangeResults getChanges(int seasonId, ChangeRange range, int page) throws TmdbException {

        return getChanges(seasonId, range.startParameter(), range.endParameter(), page);
    }

    /**
     * <p>Get the latest tv season credits.</p>
     * <p>See the <a href="https://developer.themoviedb.org/reference/tv-season-credits">documentation</a> for more info.</p>
     *
     * @param seriesId     The TMDb id of the TV series.
     * @param seasonNumber The season number.
     * @param language     nullable - The language to query the results in. Default: en-US.
     * @return The credits.
     * @throws TmdbException If there was an error making the request or mapping the response.
     */
    public Credits getCredits(int seriesId, int seasonNumber, String language) throws TmdbException {
        ApiUrl apiUrl = new ApiUrl(TMDB_METHOD_TV, seriesId, TMDB_METHOD_TV_SEASON, seasonNumber, "credits")
            .addLanguage(language);
        return mapJsonResult(apiUrl, Credits.class);
    }

    /**
     * <p>Get a list of external IDs that have been added to a TV season.</p>
     * <p>See the <a href="https://developer.themoviedb.org/reference/tv-season-external-ids">documentation</a> for more info.</p>
     *
     * @param seriesId     The TMDb id of the TV series.
     * @param seasonNumber The season number.
     * @return The external IDs.
     * @throws TmdbException If there was an error making the request or mapping the response.
     */
    public ExternalIds getExternalIds(int seriesId, int seasonNumber) throws TmdbException {
        ApiUrl apiUrl = new ApiUrl(TMDB_METHOD_TV, seriesId, TMDB_METHOD_TV_SEASON, seasonNumber, "external_ids");
        return mapJsonResult(apiUrl, ExternalIds.class);
    }

    /**
     * <p>Get the images that belong to a TV season.</p>
     * <p>See the <a href="https://developer.themoviedb.org/reference/tv-season-images">documentation</a> for more info.</p>
     *
     * @param seriesId             The TMDb id of the TV series.
     * @param seasonNumber         The season number.
     * @param language             nullable - The language to query the results in. Default: en-US.
     * @param includeImageLanguage nullable - Specify a comma separated list of ISO-639-1 values to query, for example: en,it
     * @return The images.
     * @throws TmdbException If there was an error making the request or mapping the response.
     */
    public Images getImages(int seriesId, int seasonNumber, String language, String... includeImageLanguage) throws TmdbException {
        ApiUrl apiUrl = new ApiUrl(TMDB_METHOD_TV, seriesId, TMDB_METHOD_TV_SEASON, seasonNumber, "images")
            .addLanguage(language)
            .addQueryParamCommandSeparated("include_image_language", includeImageLanguage);
        return mapJsonResult(apiUrl, Images.class);
    }

    /**
     * <p>Get the translations for a TV season.</p>
     * <p>See the <a href="https://developer.themoviedb.org/reference/tv-season-translations">documentation</a> for more info.</p>
     *
     * @param seriesId     The TMDb id of the TV series.
     * @param seasonNumber The season number.
     * @return The translations.
     * @throws TmdbException If there was an error making the request or mapping the response.
     */
    public Translations getTranslations(int seriesId, int seasonNumber) throws TmdbException {
        ApiUrl apiUrl = new ApiUrl(TMDB_METHOD_TV, seriesId, TMDB_METHOD_TV_SEASON, seasonNumber, "translations");
        var section = mapTranslations(apiUrl, Translations.class, null, Translations::getTranslations);
        checkTranslationParent(section, seriesId, seasonNumber, null);

        return section;
    }

    /**
     * <p>Get the videos that belong to a TV season.</p>
     * <p>See the <a href="https://developer.themoviedb.org/reference/tv-season-videos">documentation</a> for more info.</p>
     *
     * @param seriesId             The TMDb id of the TV series.
     * @param seasonNumber         The season number.
     * @param language             nullable - The language to query the results in. Default: en-US.
     * @param includeVideoLanguage nullable - Specify a comma separated list of ISO-639-1 values to query, for example: en,it
     * @return The videos.
     * @throws TmdbException If there was an error making the request or mapping the response.
     */
    public VideoResults getVideos(int seriesId, int seasonNumber, String language, String... includeVideoLanguage) throws TmdbException {
        ApiUrl apiUrl = new ApiUrl(TMDB_METHOD_TV, seriesId, TMDB_METHOD_TV_SEASON, seasonNumber, "videos")
            .addLanguage(language)
            .addQueryParamCommandSeparated("include_video_language", includeVideoLanguage);
        return mapJsonResult(apiUrl, VideoResults.class);
    }

    /**
     * <p>Get the list of streaming providers we have for a TV season.</p>
     * <p>In order to use this data you must attribute the source of the data as JustWatch. If TMDb find any usage not complying with these
     * terms TMDb will revoke access to the API.</p>
     * <p>See the <a href="https://developer.themoviedb.org/reference/tv-season-watch-providers">documentation</a> for more info.</p>
     *
     * @param seriesId     The TMDb id of the TV series.
     * @param seasonNumber The season number.
     * @param language     nullable - The language to query the results in. Default: en-US.
     * @return The watch providers.
     * @throws TmdbException If there was an error making the request or mapping the response.
     */
    public ProviderResults getWatchProviders(int seriesId, int seasonNumber, String language) throws TmdbException {
        ApiUrl apiUrl = new ApiUrl(TMDB_METHOD_TV, seriesId, TMDB_METHOD_TV_SEASON, seasonNumber, "watch/providers")
            .addLanguage(language);
        return mapJsonResult(apiUrl, ProviderResults.class);
    }
}
