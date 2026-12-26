package app.moviso.tmdb4j;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.function.Function;

import app.moviso.tmdb4j.model.core.IdElement;
import app.moviso.tmdb4j.model.core.StringIdElement;
import app.moviso.tmdb4j.model.core.responses.TmdbResponseException;
import app.moviso.tmdb4j.tools.ApiUrl;
import app.moviso.tmdb4j.tools.RequestType;
import app.moviso.tmdb4j.tools.TmdbException;
import app.moviso.tmdb4j.tools.appendtoresponse.AppendToResponse;
import app.moviso.tmdb4j.util.JsonUtil;
import tools.jackson.core.JacksonException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectReader;

/**
 * Class to be inherited by a TmdbApi class.
 */
public abstract class AbstractTmdbApi {
    public static final String PARAM_YEAR = "year";

    public static final String PARAM_PAGE = "page";

    public static final String PARAM_LANGUAGE = "language";

    public static final String PARAM_ADULT = "include_adult";

    public static final String PARAM_SORT_BY = "sort_by";

    private final TmdbApi tmdbApi;

    AbstractTmdbApi(TmdbApi tmdbApi) {
        this.tmdbApi = tmdbApi;
    }

    // Latest, search and nested results have independent IDs.
    <T extends IdElement> T mapDetails(ApiUrl url, Class<T> type, int requestedId) throws TmdbException {
        T result = mapJsonResult(url, type);
        if (result.getId() <= 0 || result.getId() != requestedId) {
            throw new TmdbResponseException("Missing or mismatched TMDB detail ID");
        }

        return result;
    }

    <T extends StringIdElement> T mapDetails(ApiUrl url, Class<T> type, String requestedId) throws TmdbException {
        T result = mapJsonResult(url, type);
        if (requestedId.isBlank() || !requestedId.equals(result.getId())) {
            throw new TmdbResponseException("Missing or mismatched TMDB detail ID");
        }

        return result;
    }

    // A season or episode has its own ID. TMDB does not always include the parent show ID.
    static void checkSeason(IdElement result, int seriesId, int requestedSeason, Integer seasonNumber) throws TmdbResponseException {
        Object showId = result.getNewItems().get("show_id");
        if (result.getId() <= 0 || seasonNumber == null || seasonNumber != requestedSeason
                || (showId != null && !Integer.valueOf(seriesId).equals(showId) && !Integer.toString(seriesId).equals(showId))) {
            throw new TmdbResponseException("Missing or mismatched TMDB season identity");
        }
    }

    <T extends IdElement> T mapTranslations(ApiUrl url, Class<T> type, Integer expectedId,
                                           Function<T, List<?>> rows) throws TmdbException {
        T section = mapJsonResult(url, type);
        if (section.getId() <= 0 || expectedId != null && section.getId() != expectedId || rows.apply(section) == null) {
            throw new TmdbResponseException("Missing or mismatched TMDB translations");
        }

        return section;
    }

    static void checkTranslationParent(IdElement section, int seriesId, int season, Integer episode) throws TmdbResponseException {
        var fields = section.getNewItems();
        if (!Integer.valueOf(seriesId).equals(fields.getOrDefault("show_id", seriesId))
                || !Integer.valueOf(season).equals(fields.getOrDefault("season_number", season))
                || (episode == null ? fields.containsKey("episode_number")
                        : !episode.equals(fields.getOrDefault("episode_number", episode)))) {
            throw new TmdbResponseException("Mismatched TMDB translation parent");
        }
    }

    static void checkAppendedTranslations(IdElement section, AppendToResponse[] requested) throws TmdbResponseException {
        if (section == null && requested != null) {
            for (var part : requested) {
                if ("translations".equals(part.getValue())) {
                    throw new TmdbResponseException("Missing requested TMDB translations");
                }
            }
        }
    }

    static AppendToResponse[] withImages(AppendToResponse images, AppendToResponse[] extra) {
        var sections = new LinkedHashSet<AppendToResponse>();
        sections.add(images);
        if (extra != null) {
            Collections.addAll(sections, extra);
        }

        return sections.toArray(AppendToResponse[]::new);
    }

    /**
     * Maps a JSON result to a class.
     *
     * @param apiUrl the api url to map
     * @param clazz  the class to map to
     * @param <T>    the type of class to map to
     * @return the mapped class
     */
    protected <T> T mapJsonResult(ApiUrl apiUrl, Class<T> clazz) throws TmdbException {
        return mapJsonResult(apiUrl, null, clazz);
    }

    /**
     * Maps a JSON result to a class.
     *
     * @param apiUrl      the api url to map
     * @param resultClass the class to map to
     * @param <T>         the type of class to map to
     * @return the mapped class
     */
    protected <T> T mapJsonResult(ApiUrl apiUrl, TypeReference<T> resultClass) throws TmdbException {
        return mapJsonResult(apiUrl, null, resultClass);
    }

    /**
     * Maps a JSON result to a class.
     *
     * @param apiUrl   the api url to map
     * @param jsonBody the JSON body
     * @param clazz    the class to map to
     * @param <T>      the type of class to map to
     * @return the mapped class.
     */
    protected <T> T mapJsonResult(ApiUrl apiUrl, String jsonBody, Class<T> clazz) throws TmdbException {
        return mapJsonResult(apiUrl, jsonBody, RequestType.GET, clazz);
    }

    /**
     * Maps a JSON result to a class.
     *
     * @param apiUrl      the api url to map
     * @param jsonBody    the JSON body
     * @param resultClass the class to map to
     * @param <T>         the type of class to map to
     * @return the mapped class
     */
    protected <T> T mapJsonResult(ApiUrl apiUrl, String jsonBody, TypeReference<T> resultClass) throws TmdbException {
        return mapJsonResult(apiUrl, jsonBody, RequestType.GET, resultClass);
    }

    /**
     * Maps a JSON result to a class.
     *
     * @param apiUrl      the api url to map
     * @param jsonBody    the JSON body
     * @param requestType the type of request
     * @param clazz       the class to map to
     * @param <T>         the type of class to map to
     * @return the mapped class.
     */
    protected <T> T mapJsonResult(ApiUrl apiUrl, String jsonBody, RequestType requestType, Class<T> clazz) throws TmdbException {
        return mapJsonResult(apiUrl, jsonBody, requestType, JsonUtil.OBJECT_MAPPER.readerFor(clazz));
    }

    /**
     * Maps a JSON result to a class.
     *
     * @param apiUrl      the api url to map
     * @param jsonBody    the JSON body
     * @param requestType the type of request
     * @param resultClass the class to map to
     * @param <T>         the type of class to map to
     * @return the mapped class.
     */
    protected <T> T mapJsonResult(ApiUrl apiUrl, String jsonBody, RequestType requestType, TypeReference<T> resultClass)
            throws TmdbException {
        return mapJsonResult(apiUrl, jsonBody, requestType, JsonUtil.OBJECT_MAPPER.readerFor(resultClass));
    }

    /**
     * Maps a JSON result to a class.
     *
     * @param apiUrl       the api url to map
     * @param jsonBody     the JSON body
     * @param requestType  the type of request
     * @param objectReader the object reader
     * @param <T>          the type of class to map to
     * @return the mapped class.
     */
    private <T> T mapJsonResult(ApiUrl apiUrl, String jsonBody, RequestType requestType, ObjectReader objectReader) throws TmdbException {
        String jsonResponse = tmdbApi.readDocument(apiUrl.buildUrl(), jsonBody, requestType);

        try {

            return objectReader.readValue(jsonResponse);
        }
        catch (JacksonException exception) {
            // Jackson messages may include a raw field value, including a session token.
            String target = objectReader.getValueType().getRawClass().getSimpleName();
            throw new TmdbException("Cannot map TMDB response to " + target + " (" + exception.getClass().getSimpleName() + ")");
        }
    }
}
