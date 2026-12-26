package app.moviso.tmdb4j;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import app.moviso.tmdb4j.tools.ApiUrl;
import app.moviso.tmdb4j.tools.RequestType;
import app.moviso.tmdb4j.tools.TmdbException;
import app.moviso.tmdb4j.tools.builders.discover.DiscoverMovieParamBuilder;
import app.moviso.tmdb4j.tools.builders.discover.DiscoverTvParamBuilder;
import org.junit.jupiter.api.Test;

import static app.moviso.tmdb4j.tools.ApiUrl.TMDB_API_BASE_URL;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Checks typed parameters and the legacy URL contract without network access.
 */
class RequestParametersTest {
    private static final String EM_SPACE = Character.toString(0x2003);
    private static final String NO_BREAK_SPACE = Character.toString(0x00A0);
    private final List<String> requests = new ArrayList<>();
    private final TmdbApi api = new TmdbApi((url, body, method) -> {
        assertEquals(RequestType.GET, method);
        assertNull(body);
        assertTrue(url.startsWith(TMDB_API_BASE_URL));
        String path = url.substring(TMDB_API_BASE_URL.length());
        requests.add(path);

        return path.contains("/changes") && path.chars().filter(ch -> ch == '/').count() > 1
                ? "{\"changes\":[]}" : "{\"results\":[]}";
    });

    @Test
    void namedSearchMatchesLegacyEncodingAndDoesNotLeakTheQuery() throws TmdbException {
        String query = "  Дюна + &?  ";
        var builder = MovieSearch.query(query).language("uk-UA").region("UA").includeAdult(false)
                .primaryReleaseYear(2021).year(2022).page(2);
        MovieSearch search = builder.build();
        MovieSearch next = builder.page(3).build();
        assertEquals(2, search.page());
        assertEquals(3, next.page());
        assertFalse(search.toString().contains("Дюна"));
        assertFalse(builder.toString().contains("Дюна"));

        api.getSearch().searchMovie(search);
        api.getSearch().searchMovie(query, false, "uk-UA", "2021", 2, "UA", "2022");
        String expected = "search/movie?query=%D0%94%D1%8E%D0%BD%D0%B0+%2B+%26%3F"
                + "&include_adult=false&primary_release_year=2021&region=UA&year=2022&language=uk-UA&page=2";
        assertEquals(List.of(expected, expected), requests);
    }

    @Test
    void unsetSearchOptionsDoNotIntroduceDefaults() throws TmdbException {
        api.getSearch().searchMovie(MovieSearch.query("  Star Wars  ").build());
        api.getSearch().searchMovie("Star Wars", null, EM_SPACE, null, 0, null, null);
        assertEquals(List.of("search/movie?query=Star+Wars", "search/movie?query=Star+Wars"), requests);
    }

    @Test
    void invalidSearchFailsBeforeSendingAnything() {
        assertThrows(IllegalArgumentException.class, () -> MovieSearch.query(null).build());
        assertThrows(IllegalArgumentException.class, () -> MovieSearch.query(EM_SPACE).build());
        assertThrows(IllegalArgumentException.class, () -> MovieSearch.query("film").page(0).build());
        assertThrows(IllegalArgumentException.class, () -> MovieSearch.query("film").year(-1).build());
        assertThrows(IllegalArgumentException.class, () -> MovieSearch.query("film").primaryReleaseYear(0).build());
        assertThrows(IllegalArgumentException.class, () -> MovieSearch.query("film").region(" ").build());
        assertThrows(NullPointerException.class, () -> api.getSearch().searchMovie(null));
        assertTrue(requests.isEmpty());
    }

    @Test
    void dateWindowsMatchTheOriginalFourteenDayBoundary() {
        LocalDate start = LocalDate.of(2024, 2, 16);
        for (int days : List.of(0, 13, 14)) {
            assertEquals(start.plusDays(days), new ChangeRange(start, start.plusDays(days)).endDate());
        }
        assertThrows(IllegalArgumentException.class, () -> new ChangeRange(start, start.plusDays(15)));
        assertThrows(IllegalArgumentException.class, () -> new ChangeRange(start, start.minusDays(1)));
    }

    @Test
    void optionalDateBoundsMatchTheStringApi() throws TmdbException {
        LocalDate leapDay = LocalDate.of(2024, 2, 29);
        var lists = api.getChanges();
        lists.getMovieChangesList(new ChangeRange(null, null), null);
        lists.getMovieChangesList(null, null, null);
        lists.getTvChangesList(new ChangeRange(leapDay, null), 3);
        lists.getPeopleChangesList(new ChangeRange(null, leapDay), null);

        assertEquals(List.of("movie/changes", "movie/changes", "tv/changes?start_date=2024-02-29&page=3",
                "person/changes?end_date=2024-02-29"), requests);
    }

    @Test
    void resourceChangesKeepTheOriginalEndpointAndParameterOrder() throws TmdbException {
        LocalDate start = LocalDate.of(2024, 2, 29);
        var range = new ChangeRange(start, start.plusDays(1));
        api.getMovies().getChanges(1, range, 2);
        api.getPeople().getChanges(2, range, 2);
        api.getTvSeries().getChanges(3, range, 2);
        api.getTvSeasons().getChanges(4, range, 2);
        api.getPeople().getChanges(5, new ChangeRange(null, null), null);

        String suffix = "/changes?start_date=2024-02-29&end_date=2024-03-01&page=2";
        assertEquals(List.of("movie/1" + suffix, "person/2" + suffix, "tv/3" + suffix, "tv/season/4" + suffix,
                "person/5/changes"), requests);
    }

    @Test
    void requiredParametersKeepTrimSemanticsAndOptionalLanguageUsesUnicodeWhitespace() {
        var url = new ApiUrl("search", "movie");
        assertThrows(IllegalArgumentException.class, () -> url.addPathParam(null, "title"));
        assertThrows(IllegalArgumentException.class, () -> url.addPathParam("query", null));
        assertThrows(IllegalArgumentException.class, () -> url.addPathParam("query", "\t  \r"));
        url.addPathParam(" query ", "\t test \n").addLanguage(null).addLanguage(EM_SPACE);
        assertEquals(TMDB_API_BASE_URL + "search/movie?query=test", url.buildUrl());

        url.addLanguage(NO_BREAK_SPACE);
        assertEquals(TMDB_API_BASE_URL + "search/movie?query=test&language=%C2%A0", url.buildUrl());
        assertEquals(TMDB_API_BASE_URL + "test?value=%E2%80%83", new ApiUrl("test").addPathParam("value", EM_SPACE).buildUrl());
    }

    @Test
    void discoveryFiltersKeepNullBlankAndUnicodeSemantics() {
        var movies = new DiscoverMovieParamBuilder();
        var shows = new DiscoverTvParamBuilder();
        assertThrows(IllegalArgumentException.class, () -> movies.region(null));
        assertThrows(IllegalArgumentException.class, () -> movies.certification(EM_SPACE));
        assertThrows(IllegalArgumentException.class, () -> shows.timezone(null));
        assertThrows(IllegalArgumentException.class, () -> shows.airDateGte("  "));
        assertThrows(IllegalArgumentException.class, () -> shows.language(EM_SPACE));
        assertThrows(IllegalArgumentException.class, () -> movies.watchRegion(null));
        assertEquals(NO_BREAK_SPACE, movies.language(NO_BREAK_SPACE).getParameterMap().get("language"));
        assertEquals("Europe/Kyiv", shows.timezone("Europe/Kyiv").getParameterMap().get("timezone"));
    }
}
