package app.moviso.tmdb4j;

import app.moviso.tmdb4j.model.core.responses.TmdbResponseException;
import app.moviso.tmdb4j.tools.TmdbException;
import app.moviso.tmdb4j.tools.TmdbUrlReader;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class TmdbCreditIdentityTest {
    @ParameterizedTest
    @ValueSource(strings = {"{\"id\":111}", "{\"cast\":[],\"crew\":[]}"})
    void rejectsCrossedMovieSeriesAndPersonCredits(String json) {
        var api = new TmdbApi((url, body, method) -> json);
        assertThrows(TmdbResponseException.class, () -> api.getMovies().getCredits(550, null));
        assertThrows(TmdbResponseException.class, () -> api.getTvSeries().getCredits(1399, null));
        assertThrows(TmdbResponseException.class, () -> api.getTvSeries().getAggregateCredits(1399, null));
        assertThrows(TmdbResponseException.class, () -> api.getPeople().getMovieCredits(31, null));
        assertThrows(TmdbResponseException.class, () -> api.getPeople().getTvCredits(31, null));
        assertThrows(TmdbResponseException.class, () -> api.getPeople().getCombinedCredits(31, null));
    }

    @Test
    void neverTruncatesAFractionalPersonId() {
        var api = new TmdbApi((url, body, method) -> "{\"id\":550,\"cast\":[{\"id\":31.8}]}");
        assertThrows(TmdbException.class, () -> api.getMovies().getCredits(550, null));
    }

    @Test
    void subclassCannotSkipValidationByReplacingTheReader() {
        var api = new TmdbApi("test") {
            @Override
            protected TmdbUrlReader getTmdbUrlReader() {

                return (url, body, method) -> "{\"status_code\":34}";
            }
        };
        var failure = assertThrows(TmdbResponseException.class, () -> api.getMovies().getVideos(550, null));
        assertNull(failure.getResponseCode());
    }
}
