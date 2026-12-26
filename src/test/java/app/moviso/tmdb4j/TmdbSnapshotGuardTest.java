package app.moviso.tmdb4j;

import app.moviso.tmdb4j.model.core.responses.TmdbResponseException;
import app.moviso.tmdb4j.model.people.Translations;
import app.moviso.tmdb4j.model.tv.season.TvSeasonDb;
import app.moviso.tmdb4j.tools.TmdbException;
import app.moviso.tmdb4j.tools.TmdbOutcome;
import app.moviso.tmdb4j.tools.appendtoresponse.PersonAppendToResponse;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TmdbSnapshotGuardTest {
    private static final String BIO = """
            {"iso_639_1":"en","iso_3166_1":"GB","data":{"biography":"First"}}
            """;
    private static final String NAME = """
            {"iso_639_1":"en","iso_3166_1":"US","data":{"name":"Second"}}
            """;
    private static final String ONE = "{\"id\":10,\"episode_number\":1}";
    private static final String TWO = "{\"id\":20,\"episode_number\":2}";
    private static final String THREE = "{\"id\":30,\"episode_number\":3}";

    private static TmdbApi response(String document) {

        return new TmdbApi((url, body, method) -> document);
    }

    private static Translations translations(String... rows) throws TmdbException {
        String document = "{\"id\":31,\"translations\":[" + String.join(",", rows) + "]}";

        return response(document).getPeople().getTranslations(31);
    }

    private static TvSeasonDb season(String... episodes) throws TmdbException {
        String document = "{\"id\":81,\"season_number\":0,\"episodes\":[" + String.join(",", episodes) + "]}";

        return response(document).getTvSeasons().getDetails(7, 0, null);
    }

    private static void incomplete(Executable operation) {
        var error = assertThrows(TmdbResponseException.class, operation);
        assertNull(error.getResponseCode());
        assertEquals(TmdbOutcome.INCOMPLETE, error.getOutcome());
    }

    @Test
    void preservesRegionsAndBiographyOnlyLocalesWithoutRejectingAdditionsOrReordering() throws TmdbException {
        var original = translations(BIO, NAME);
        var updated = translations(NAME, BIO.replace("First", "Edited"), NAME.replace("US", "CA"));
        TmdbSnapshotGuard.requirePersonTranslations(original, updated);
        assertEquals(2, original.getTranslations().size());
        assertEquals("First", original.getTranslations().getFirst().getData().getBiography());
        assertEquals("US", updated.getTranslations().getFirst().getIso31661());
        assertEquals(3, updated.getTranslations().size());
        TmdbSnapshotGuard.requirePersonTranslations(translations(), translations());
    }

    @Test
    void fewerLocalesOrLossOfKnownTextRequiresConfirmation() throws TmdbException {
        var original = translations(BIO, NAME);
        incomplete(() -> TmdbSnapshotGuard.requirePersonTranslations(original, translations()));
        incomplete(() -> TmdbSnapshotGuard.requirePersonTranslations(original, translations(BIO)));
        incomplete(() -> TmdbSnapshotGuard.requirePersonTranslations(original, translations(BIO, NAME.replace("US", "CA"))));
        incomplete(() -> TmdbSnapshotGuard.requirePersonTranslations(original, translations(BIO.replace("First", " "), NAME)));
        incomplete(() -> TmdbSnapshotGuard.requirePersonTranslations(original, translations(BIO, NAME.replace("Second", ""))));
        incomplete(() -> translations(BIO, BIO));
        var unrelated = translations(BIO, NAME);
        unrelated.setId(287);
        incomplete(() -> TmdbSnapshotGuard.requirePersonTranslations(original, unrelated));
        assertEquals("Second", original.getTranslations().getLast().getData().getName());
    }

    @Test
    void comparesEmbeddedTranslationsByProfileAndRejectsLosingThePrimaryBiography() throws TmdbException {
        String profile = "{\"id\":31,\"name\":\"Actor\",\"biography\":\"Text\",\"translations\":{\"translations\":[" + BIO + "]}}";
        var old = response(profile).getPeople().getDetails(31, null, PersonAppendToResponse.TRANSLATIONS);
        TmdbSnapshotGuard.requirePersonDetails(old, response(profile.replace("Text", "Edited")).getPeople().getDetails(31, null));
        incomplete(() -> TmdbSnapshotGuard.requirePersonDetails(old,
                response(profile.replace("Text", "")).getPeople().getDetails(31, null)));
        incomplete(() -> TmdbSnapshotGuard.requirePersonDetails(old,
                response(profile.replace(BIO, "")).getPeople().getDetails(31, null)));
        incomplete(() -> TmdbSnapshotGuard.requirePersonDetails(old,
                response(profile.replace("31", "287")).getPeople().getDetails(287, null)));
        var missing = response("{\"id\":31,\"name\":\"Actor\",\"biography\":\"Text\"}").getPeople().getDetails(31, null);
        incomplete(() -> TmdbSnapshotGuard.requirePersonDetails(old, missing));
    }

    @Test
    void comparesEpisodeIdentitiesAndAllowsGenuineEmptyAndGrowingSeasons() throws TmdbException {
        var old = season(ONE, TWO);
        var upcoming = season();
        assertTrue(upcoming.getEpisodes().isEmpty());
        TmdbSnapshotGuard.requireSeasonEpisodes(upcoming, season());
        TmdbSnapshotGuard.requireSeasonEpisodes(old, season(TWO, THREE, ONE));
        incomplete(() -> TmdbSnapshotGuard.requireSeasonEpisodes(old, upcoming));
        incomplete(() -> TmdbSnapshotGuard.requireSeasonEpisodes(old, season(ONE)));
        incomplete(() -> TmdbSnapshotGuard.requireSeasonEpisodes(old, season(ONE, THREE)));
        incomplete(() -> TmdbSnapshotGuard.requireSeasonEpisodes(old, season(ONE, TWO.replace("20", "25"))));
        incomplete(() -> TmdbSnapshotGuard.requireSeasonEpisodes(old, season(ONE, TWO.replace(":2}", ":3}"))));
        var wrong = season(ONE, TWO);
        wrong.setId(82);
        incomplete(() -> TmdbSnapshotGuard.requireSeasonEpisodes(old, wrong));
        assertEquals(2, old.getEpisodes().size());
    }

    @ParameterizedTest
    @ValueSource(strings = {"null", "{}", "{\"id\":1}", "{\"episode_number\":1}", "{\"id\":-1,\"episode_number\":1}",
        "{\"id\":20,\"episode_number\":1}", "{\"id\":10,\"episode_number\":2}", "{\"id\":25,\"episode_number\":-1}",
        "{\"id\":25,\"episode_number\":2,\"show_id\":8}", "{\"id\":25,\"episode_number\":2,\"season_number\":1}"})
    void rejectsMalformedEpisodesEvenWithoutHistory(String row) {
        incomplete(() -> season(ONE, row));
    }

    @Test
    void missingEpisodeListIsNotAnEmptySeason() {
        incomplete(() -> response("{\"id\":81,\"season_number\":0}").getTvSeasons().getDetails(7, 0, null));
        incomplete(() -> response("{\"id\":81,\"season_number\":0,\"episodes\":null}").getTvSeasons().getDetails(7, 0, null));
    }

    @Test
    void protectsAgainstDifferentShowsEvenWithTheSameSeasonId() throws TmdbException {
        String seven = "{\"id\":81,\"season_number\":0,\"episodes\":[{\"episode_number\":1,\"id\":10,\"show_id\":7}]}";
        String eight = "{\"id\":81,\"season_number\":0,\"show_id\":8,\"episodes\":[" + ONE + "]}";
        var previous = response(seven).getTvSeasons().getDetails(7, 0, null);
        var wrongShow = response(eight).getTvSeasons().getDetails(8, 0, null);
        incomplete(() -> TmdbSnapshotGuard.requireSeasonEpisodes(previous, wrongShow));
        TmdbSnapshotGuard.requireSeasonEpisodes(previous, season(ONE));
    }
}
