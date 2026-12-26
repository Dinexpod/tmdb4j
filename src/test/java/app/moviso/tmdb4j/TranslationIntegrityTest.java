package app.moviso.tmdb4j;

import app.moviso.tmdb4j.model.core.responses.TmdbResponseException;
import app.moviso.tmdb4j.tools.TmdbException;
import app.moviso.tmdb4j.tools.TmdbHttpResponse;
import app.moviso.tmdb4j.tools.TmdbOutcome;
import app.moviso.tmdb4j.tools.appendtoresponse.MovieAppendToResponse;
import app.moviso.tmdb4j.tools.appendtoresponse.PersonAppendToResponse;
import app.moviso.tmdb4j.tools.appendtoresponse.TvEpisodesAppendToResponse;
import app.moviso.tmdb4j.tools.appendtoresponse.TvSeasonsAppendToResponse;
import app.moviso.tmdb4j.tools.appendtoresponse.TvSeriesAppendToResponse;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TranslationIntegrityTest {
    private static final String PERSON = "\"id\":31,\"name\":\"Test\"";

    private static TmdbApi response(String json) {

        return new TmdbApi((url, body, method) -> json);
    }

    private static void incomplete(Executable call) {
        var error = assertThrows(TmdbResponseException.class, call);
        assertEquals(TmdbOutcome.INCOMPLETE, error.getOutcome());
        assertNull(error.getResponseCode());
        assertNull(error.getCause());
        assertFalse(error.getMessage().contains("sensitive"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"287", "0", "-1", "31.5", "\"31\"", "null"})
    void checksAllStandaloneParentIds(String id) {
        var api = response("{\"translations\":[],\"id\":" + id + "}");
        incomplete(() -> api.getPeople().getTranslations(31));
        incomplete(() -> api.getMovies().getTranslations(31));
        incomplete(() -> api.getTvSeries().getTranslations(31));
        incomplete(() -> api.getCollections().getTranslations(31));
    }

    @ParameterizedTest
    @ValueSource(strings = {"{\"translations\":[]}", "{\"id\":31}", "{\"id\":31,\"translations\":null}",
        "{\"id\":31,\"translations\":[null]}", "{\"id\":31,\"translations\":[{}]}",
        "{\"id\":31,\"translations\":[{\"iso_639_1\":\"uk\",\"iso_3166_1\":\"UA\"}]}",
        "{\"id\":31,\"translations\":[{\"iso_639_1\":\"uk\",\"iso_3166_1\":\"UA\",\"data\":null}]}",
        "{\"id\":31,\"translations\":[{\"iso_639_1\":\"uk\",\"iso_3166_1\":\"UA\",\"data\":{}}]}",
        "{\"id\":31,\"translations\":[{\"iso_639_1\":\"uk\",\"iso_3166_1\":\"UA\",\"data\":{\"biography\":42}}]}",
        "{\"id\":31,\"translations\":[{\"iso_639_1\":\" \",\"iso_3166_1\":\"UA\",\"data\":{\"name\":\"sensitive\"}}]}",
        "{\"id\":31,\"translations\":[{\"iso_639_1\":\"uk\",\"data\":{\"name\":\"sensitive\"}}]}"})
    void rejectsIncompleteTranslationDocuments(String json) {
        incomplete(() -> response(json).getPeople().getTranslations(31));
    }

    @Test
    void usesSeasonAndEpisodeIdsIndependentlyOfTheSeries() throws TmdbException {
        var api = response("{\"id\":3624,\"translations\":[]}");
        assertEquals(3624, api.getTvSeasons().getTranslations(1399, 1).getId());
        var episode = response("{\"id\":63056,\"translations\":[]}");
        assertEquals(63056, episode.getTvEpisodes().getTranslations(1399, 1, 1).getId());
        incomplete(() -> response("{\"translations\":[]}").getTvSeasons().getTranslations(1399, 1));
        incomplete(() -> response("{\"id\":63056}").getTvEpisodes().getTranslations(1399, 1, 1));
        incomplete(() -> response("{\"id\":3624,\"season_number\":2,\"translations\":[]}").getTvSeasons().getTranslations(1399, 1));
        incomplete(() -> response("{\"id\":63056,\"episode_number\":2,\"translations\":[]}").getTvEpisodes().getTranslations(1399, 1, 1));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", ",\"translations\":null", ",\"translations\":{}",
        ",\"translations\":{\"id\":0,\"translations\":[]}", ",\"translations\":{\"id\":31.5,\"translations\":[]}",
        ",\"translations\":{\"id\":287,\"translations\":[]}", ",\"translations\":{\"translations\":[null]}",
        ",\"translations\":{\"success\":false,\"status_code\":34,\"translations\":[]}"})
    void checksAllRequestedSectionsIncludingImageOverloads(String suffix) {
        var api = response("{" + PERSON + suffix + "}");
        incomplete(() -> api.getPeople().getDetails(31, null, PersonAppendToResponse.TRANSLATIONS));
        incomplete(() -> api.getMovies().getDetailsWithImages(31, null, null, MovieAppendToResponse.TRANSLATIONS));
        incomplete(() -> api.getTvSeries().getDetails(31, null, TvSeriesAppendToResponse.TRANSLATIONS));
        var season = response("{\"id\":31,\"season_number\":1,\"episodes\":[]" + suffix + "}");
        incomplete(() -> season.getTvSeasons().getDetails(7, 1, null, TvSeasonsAppendToResponse.TRANSLATIONS));
        var episode = response("{\"id\":31,\"season_number\":1,\"episode_number\":2" + suffix + "}");
        incomplete(() -> episode.getTvEpisodes().getDetailsWithImages(7, 1, 2, null, null, TvEpisodesAppendToResponse.TRANSLATIONS));
    }

    @Test
    void acceptsNestedSectionsWithOrWithoutIdentifiers() throws TmdbException {
        var api = response("{\"translations\":{\"translations\":[]}," + PERSON + "}");
        var p = api.getPeople().getDetails(31, null, PersonAppendToResponse.TRANSLATIONS);
        assertTrue(p.getTranslations().getTranslations().isEmpty());
        var movie = response("{\"translations\":{\"translations\":[],\"id\":31},\"id\":31}");
        var details = movie.getMovies().getDetails(31, null, MovieAppendToResponse.TRANSLATIONS);
        assertTrue(details.getTranslations().getTranslations().isEmpty());
        var mismatch = response("{\"translations\":{\"translations\":[],\"id\":287},\"id\":31}");
        incomplete(() -> mismatch.getMovies().getDetails(31, null, MovieAppendToResponse.TRANSLATIONS));
    }

    @Test
    void protectsProfilesAndAllowsMissingBiographies() throws TmdbException {
        incomplete(() -> response("{\"id\":31}").getPeople().getDetails(31, null));
        incomplete(() -> response("{\"id\":31,\"name\":\" \"}").getPeople().getDetails(31, null));
        assertEquals("Test", response("{" + PERSON + "}").getPeople().getDetails(31, null).getName());
    }

    @Test
    void transportAndLegacyReaderRejectWrongPersonWithoutSignallingDeletion() {
        var api = TmdbApi.withTransport((url, body, method) ->
                new TmdbHttpResponse(200, "{\"id\":287,\"translations\":[]}", true, 1, null));
        incomplete(() -> api.getPeople().getTranslations(31));
        incomplete(() -> response("{\"id\":287,\"translations\":[]}").getPeople().getTranslations(31));
    }

    @ParameterizedTest
    @ValueSource(strings = {"\"success\":false", "\"status_code\":34", "\"errors\":[\"sensitive\"]", "\"error\":true"})
    void rejectsErrorObjectsInsideRowsAndTheirData(String error) {
        String header = "{\"id\":31,\"translations\":[{\"iso_639_1\":\"uk\",\"iso_3166_1\":\"UA\",";
        incomplete(() -> response(header + error + ",\"data\":{\"name\":\"Text\"}}]}").getPeople().getTranslations(31));
        incomplete(() -> response(header + "\"data\":{" + error + "}}]}").getPeople().getTranslations(31));
    }

    @Test
    void keepsUnknownFieldsAndRejectsInterchangedEnvelopeShapes() throws TmdbException {
        var extra = response("""
                {"id":31,"translations":[{"iso_639_1":"uk","iso_3166_1":"UA",
                   "data":{"name":null,"biography":"Text","new_field":{"nested":true}}}]}
                """).getPeople().getTranslations(31);
        assertTrue(extra.getTranslations().getFirst().getData().getNewItems().containsKey("new_field"));
        var standalone = response("{\"id\":31,\"translations\":{\"translations\":[]}}");
        incomplete(() -> standalone.getPeople().getTranslations(31));
        var appended = response("{" + PERSON + ",\"translations\":[]}");
        incomplete(() -> appended.getPeople().getDetails(31, null, PersonAppendToResponse.TRANSLATIONS));
    }
}
