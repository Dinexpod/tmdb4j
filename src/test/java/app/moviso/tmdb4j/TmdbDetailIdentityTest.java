package app.moviso.tmdb4j;

import java.io.IOException;
import java.util.concurrent.atomic.AtomicInteger;

import app.moviso.tmdb4j.model.core.responses.TmdbResponseException;
import app.moviso.tmdb4j.testutil.TestUtils;
import app.moviso.tmdb4j.tools.TmdbException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertThrowsExactly;

class TmdbDetailIdentityTest {
    @ParameterizedTest
    @ValueSource(strings = {
        "{\"id\":111}", "{\"unexpected\":42}", "{\"id\":0}", "{\"id\":550.7}",
        "{\"id\":111,\"collection\":{\"id\":550}}", "{\"success\":true,\"credits\":{\"id\":550}}"
    })
    void neverReturnsAnotherMovieOrSignalsDeletion(String response) {
        var calls = new AtomicInteger();
        var api = new TmdbApi((url, body, method) -> {
            calls.incrementAndGet();

            return response;
        });

        assertUnconfirmed(() -> api.getMovies().getDetails(550, "en"));
        assertEquals(1, calls.get());
    }

    @Test
    void nullPrimitiveIdRemainsAMappingFailure() {
        var api = respondingWith("{\"id\":null}");
        assertThrowsExactly(TmdbException.class, () -> api.getMovies().getDetails(550, null));
    }

    @Test
    void rejectsWrongNumericDetailsAcrossEndpoints() {
        var api = respondingWith("{\"id\":111}");
        assertUnconfirmed(() -> api.getMovies().getDetailsWithImages(550, "uk", null));
        assertUnconfirmed(() -> api.getTvSeries().getDetails(550, null));
        assertUnconfirmed(() -> api.getTvSeries().getDetailsWithImages(550, "uk", null));
        assertUnconfirmed(() -> api.getPeople().getDetails(550, null));
        assertUnconfirmed(() -> api.getCompanies().getDetails(550));
        assertUnconfirmed(() -> api.getCollections().getDetails(550, null));
        assertUnconfirmed(() -> api.getKeywords().getDetails(550));
        assertUnconfirmed(() -> api.getNetworks().getDetails(550));
        assertUnconfirmed(() -> api.getLists().getDetails(550, null, null));
        assertUnconfirmed(() -> api.getAccount().getDetails(550, "private-value"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"{\"id\":\"private-value\"}", "{\"name\":\"Example\"}"})
    void rejectsWrongOrMissingTextIds(String response) {
        var api = respondingWith(response);
        assertUnconfirmed(() -> api.getTvEpisodeGroups().getDetails("abc"));
        assertUnconfirmed(() -> api.getCredits().getDetails("abc", null));
        assertUnconfirmed(() -> api.getReviews().getDetails("abc"));
        assertUnconfirmed(() -> api.getReviews().getDetails(123));
    }

    @Test
    void usesSeasonAndEpisodeNumbersInsteadOfComparingDifferentIds() throws TmdbException {
        var seasons = respondingWith("{\"id\":254,\"season_number\":0,\"show_id\":7,\"episodes\":[]}").getTvSeasons();
        assertEquals(254, seasons.getDetails(7, 0, null).getId());
        assertUnconfirmed(() -> seasons.getDetails(7, 1, null));
        assertUnconfirmed(() -> seasons.getDetailsWithImages(8, 0, "uk", null));
        var api = respondingWith("{\"id\":802,\"season_number\":0,\"episode_number\":3,\"show_id\":7}");
        assertEquals(802, api.getTvEpisodes().getDetails(7, 0, 3, null).getId());
        assertUnconfirmed(() -> api.getTvSeasons().getDetails(7, 0, null));
        assertUnconfirmed(() -> api.getTvEpisodes().getDetails(7, 0, 2, null));
        assertUnconfirmed(() -> api.getTvEpisodes().getDetailsWithImages(8, 0, 3, "uk", null));
        assertUnconfirmed(() -> respondingWith("{\"id\":7}").getTvSeasons().getDetails(7, 0, null));
        assertUnconfirmed(() -> respondingWith("{\"season_number\":0}").getTvSeasons().getDetails(7, 0, null));
        assertUnconfirmed(() -> respondingWith("{\"id\":7,\"season_number\":0}").getTvEpisodes().getDetails(7, 0, 1, null));
    }

    @Test
    void checksTheParentShowAndSeasonEvenWhenOnlyEpisodesIdentifyThem() throws IOException {
        var api = respondingWith(TestUtils.readTestFile("api_responses/tv_seasons/details.json"));
        assertUnconfirmed(() -> api.getTvSeasons().getDetails(123, 1, "en-US"));
        var mixed = respondingWith("""
                {"id":123,"season_number":1,"episodes":[{"show_id":7,"season_number":1},{"show_id":7,"season_number":2}]}
                """);
        assertUnconfirmed(() -> mixed.getTvSeasons().getDetails(7, 1, null));
    }

    private static TmdbApi respondingWith(String response) {

        return new TmdbApi((url, body, method) -> response);
    }

    private static void assertUnconfirmed(Executable call) {
        var error = assertThrows(TmdbResponseException.class, call);
        assertNull(error.getResponseCode());
        assertFalse(error.getMessage().contains("private-value"));
        assertNull(error.getCause());
    }
}
