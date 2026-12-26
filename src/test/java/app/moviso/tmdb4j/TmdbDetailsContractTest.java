package app.moviso.tmdb4j;

import java.util.ArrayList;
import java.util.List;

import app.moviso.tmdb4j.model.collections.CollectionInfo;
import app.moviso.tmdb4j.model.credits.CreditTvSeason;
import app.moviso.tmdb4j.model.people.Data;
import app.moviso.tmdb4j.tools.TmdbException;
import app.moviso.tmdb4j.tools.appendtoresponse.MovieAppendToResponse;
import app.moviso.tmdb4j.util.JsonUtil;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Checks typed fields and independent language filters for appended images.
 */
class TmdbDetailsContractTest {
    @Test
    void localizedDetailsRequestImagesOnlyOnce() throws TmdbException {
        var urls = new ArrayList<String>();
        var api = new TmdbApi((url, body, method) -> {
            urls.add(url);

            return """
                    {"id":7,"origin_country":["UA","GB"],"images":{},"credits":{},"future_field":12}
                    """;
        });
        var details = api.getMovies().getDetailsWithImages(7, "uk-UA", new String[]{"uk", "en", "null"},
                MovieAppendToResponse.CREDITS, MovieAppendToResponse.IMAGES);

        assertEquals(List.of("UA", "GB"), details.getOriginCountry());
        assertEquals(12, details.getNewItems().get("future_field"));
        assertNotNull(details.getImages());
        assertNotNull(details.getCredits());
        assertEquals(List.of("https://api.themoviedb.org/3/movie/7?language=uk-UA"
                + "&append_to_response=images%2Ccredits&include_image_language=uk%2Cen%2Cnull"), urls);
    }

    @Test
    void localizedTvImagesAndNewSeasonFields() throws TmdbException {
        var urls = new ArrayList<String>();
        var api = new TmdbApi((url, body, method) -> {
            urls.add(url);

            if (url.contains("/episode/")) {

                return "{\"id\":24,\"season_number\":3,\"episode_number\":4,\"images\":{}}";
            }
            if (!url.contains("/season/")) {

                return "{\"id\":7,\"images\":{}}";
            }

            return """
                    {"id":15,"season_number":3,"networks":[{"id":1,"name":"Example"}],
                     "episodes":[{"id":2,"episode_number":4,"episode_type":"finale"}],"images":{}}
                    """;
        });
        String[] languages = {"uk", "null"};
        assertNotNull(api.getTvSeries().getDetailsWithImages(7, "uk-UA", languages).getImages());
        var season = api.getTvSeasons().getDetailsWithImages(7, 3, "uk-UA", languages);
        assertEquals("Example", season.getNetworks().get(0).getName());
        assertEquals("finale", season.getEpisodes().get(0).getEpisodeType());
        assertNotNull(season.getImages());
        assertNotNull(api.getTvEpisodes().getDetailsWithImages(7, 3, 4, "uk-UA", languages).getImages());
        String prefix = "https://api.themoviedb.org/3/tv/7";
        String suffix = "?language=uk-UA&append_to_response=images&include_image_language=uk%2Cnull";
        assertEquals(List.of(prefix + suffix, prefix + "/season/3" + suffix, prefix + "/season/3/episode/4" + suffix), urls);
    }

    @Test
    void typedPersonTranslationCreditAndCollection() {
        var mapper = JsonUtil.OBJECT_MAPPER;
        assertEquals("Ім’я", mapper.readValue("{\"name\":\"Ім’я\"}", Data.class).getName());
        assertEquals(7, mapper.readValue("{\"show_id\":7}", CreditTvSeason.class).getShowId());
        var info = mapper.readValue("{\"original_name\":\"Назва\",\"original_language\":\"uk\"}", CollectionInfo.class);
        assertEquals("Назва", info.getOriginalName());
        assertEquals("uk", info.getOriginalLanguage());
        assertTrue(info.getNewItems().isEmpty());
    }
}
