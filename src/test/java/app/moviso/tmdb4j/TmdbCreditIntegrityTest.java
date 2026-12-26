package app.moviso.tmdb4j;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;

import app.moviso.tmdb4j.model.movies.Credits;
import app.moviso.tmdb4j.model.people.credits.MovieCredits;
import app.moviso.tmdb4j.testutil.TestUtils;
import app.moviso.tmdb4j.tools.TmdbException;
import app.moviso.tmdb4j.tools.appendtoresponse.MovieAppendToResponse;
import app.moviso.tmdb4j.tools.appendtoresponse.PersonAppendToResponse;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Compare public API results with an independent tree of the original document, in wire order.
 */
class TmdbCreditIntegrityTest {
    private static final JsonMapper TREE = JsonMapper.builder().build();

    @Test
    void standaloneMovieCreditsPreserveEachPersonAndRole() throws IOException, TmdbException {
        String json = TestUtils.readTestFile("api_responses/movies/credits.json");
        JsonNode raw = TREE.readTree(json);
        var credits = respondingWith(json).getMovies().getCredits(550, "en-US");

        assertEquals(raw.get("id").intValue(), credits.getId());
        checkMovieCredits(raw, credits);
    }

    @Test
    void standaloneFilmographyPreservesEveryAppearanceAndJob() throws IOException, TmdbException {
        String json = TestUtils.readTestFile("api_responses/people/movie_credits.json");
        JsonNode raw = TREE.readTree(json);
        var credits = respondingWith(json).getPeople().getMovieCredits(31, "en-US");

        assertEquals(raw.get("id").intValue(), credits.getId());
        checkFilmography(raw, credits);
    }

    @Test
    void appendedFilmographyKeepsSeparateCreditsForTheSameMovie() throws IOException, TmdbException {
        String json = TestUtils.readTestFile("api_responses/people/details_with_append_to_response.json");
        JsonNode raw = TREE.readTree(json);
        var person = respondingWith(json).getPeople().getDetails(12312, "en-US", PersonAppendToResponse.values());

        assertEquals(raw.get("id").intValue(), person.getId());
        checkFilmography(raw.get("movie_credits"), person.getMovieCredits());
    }

    @Test
    void appendedMovieSectionsKeepTheirEntriesAlongsideCredits() throws IOException, TmdbException {
        String json = TestUtils.readTestFile("api_responses/movies/details_with_append_to_response.json");
        JsonNode raw = TREE.readTree(json);
        var movie = respondingWith(json).getMovies().getDetails(12313, "en-US", MovieAppendToResponse.values());

        assertEquals(raw.get("id").intValue(), movie.getId());
        assertEquals(raw.get("vote_average").doubleValue(), movie.getVoteAverage());
        checkMovieCredits(raw.get("credits"), movie.getCredits());
        checkRows(raw.get("videos").get("results"), movie.getVideos().getResults(), (video, result) -> {
            assertEquals(video.get("id").asString(), result.getId());
            assertEquals(video.get("key").asString(), result.getKey());
        });
        checkRows(raw.get("images").get("posters"), movie.getImages().getPosters(), (poster, result) -> {
            assertEquals(poster.get("file_path").asString(), result.getFilePath());
            assertEquals(poster.get("vote_average").doubleValue(), result.getVoteAverage());
        });
        checkRows(raw.get("translations").get("translations"), movie.getTranslations().getTranslations(), (entry, result) -> {
            assertEquals(entry.get("iso_639_1").asString(), result.getIso6391());
            assertEquals(entry.get("iso_3166_1").asString(), result.getIso31661());
            assertEquals(entry.get("data").get("title").asString(), result.getData().getTitle());
        });
        var regions = raw.get("watch/providers").get("results");
        var providers = movie.getWatchProviders().getResults();
        assertEquals(regions.size(), providers.size());
        providers.forEach((region, result) -> assertEquals(regions.get(region).get("link").asString(), result.getLink()));
    }

    @Test
    void seriesAggregateCreditsPreserveNestedRolesAndEpisodeCounts() throws IOException, TmdbException {
        String json = TestUtils.readTestFile("api_responses/tv_series/aggregate_credits.json");
        JsonNode raw = TREE.readTree(json);
        var credits = respondingWith(json).getTvSeries().getAggregateCredits(1399, "en-US");

        assertEquals(raw.get("id").intValue(), credits.getId());
        checkRows(raw.get("cast"), credits.getCast(), (person, actor) -> {
            assertEquals(person.get("id").intValue(), actor.getId());
            assertEquals(person.get("order").intValue(), actor.getOrder());
            checkRows(person.get("roles"), actor.getRoles(), (role, result) -> {
                assertEquals(role.get("credit_id").asString(), result.getCreditId());
                assertEquals(role.get("character").asString(), result.getCharacter());
                assertEquals(role.get("episode_count").intValue(), result.getEpisodeCount());
            });
        });
        checkRows(raw.get("crew"), credits.getCrew(), (person, member) -> {
            assertEquals(person.get("id").intValue(), member.getId());
            assertEquals(person.get("department").asString(), member.getDepartment());
            checkRows(person.get("jobs"), member.getJobs(), (job, result) -> {
                assertEquals(job.get("credit_id").asString(), result.getCreditId());
                assertEquals(job.get("job").asString(), result.getJob());
                assertEquals(job.get("episode_count").intValue(), result.getEpisodeCount());
            });
        });
    }

    @Test
    void duplicatesMissingOptionalFieldsAndFutureDataSurviveTogether() throws TmdbException {
        String json = """
                {"id":44,"credits":{"cast":[
                    {"id":5,"credit_id":"b","character":"Лис","order":4,"extra":{"tags":["a","b"]}},
                    {"id":5,"credit_id":"a","order":0},
                    {"id":5,"credit_id":"a","order":0}],
                    "crew":[{"id":5,"credit_id":"c","job":"Writer"},{"id":5,"credit_id":"d","job":"Director"}],
                    "extra_count":2},"extra_count":3}
                """;
        var movie = respondingWith(json).getMovies().getDetails(44, "uk-UA", MovieAppendToResponse.CREDITS);
        var cast = movie.getCredits().getCast();
        var crew = movie.getCredits().getCrew();

        assertEquals(3, movie.getNewItems().get("extra_count"));
        assertEquals(2, movie.getCredits().getNewItems().get("extra_count"));
        assertEquals(List.of("b", "a", "a"), cast.stream().map(actor -> actor.getCreditId()).toList());
        assertEquals(List.of(4, 0, 0), cast.stream().map(actor -> actor.getOrder()).toList());
        assertEquals("Лис", cast.getFirst().getCharacter());
        assertEquals(Map.of("tags", List.of("a", "b")), cast.getFirst().getNewItems().get("extra"));
        assertNull(cast.getLast().getCharacter());
        assertNull(cast.getLast().getCastId());
        assertEquals(List.of("Writer", "Director"), crew.stream().map(member -> member.getJob()).toList());
        assertNull(movie.getVideos());
    }

    private static void checkMovieCredits(JsonNode raw, Credits credits) {
        checkRows(raw.get("cast"), credits.getCast(), (person, actor) -> {
            assertEquals(person.get("id").intValue(), actor.getId());
            assertEquals(person.get("name").asString(), actor.getName());
            assertEquals(person.get("credit_id").asString(), actor.getCreditId());
            assertEquals(person.get("cast_id").intValue(), actor.getCastId());
            assertEquals(person.get("character").asString(), actor.getCharacter());
            assertEquals(person.get("order").intValue(), actor.getOrder());
        });
        checkRows(raw.get("crew"), credits.getCrew(), (person, member) -> {
            assertEquals(person.get("id").intValue(), member.getId());
            assertEquals(person.get("name").asString(), member.getName());
            assertEquals(person.get("credit_id").asString(), member.getCreditId());
            assertEquals(person.get("department").asString(), member.getDepartment());
            assertEquals(person.get("job").asString(), member.getJob());
        });
    }

    private static void checkFilmography(JsonNode raw, MovieCredits credits) {
        checkRows(raw.get("cast"), credits.getCast(), (movie, appearance) -> {
            assertEquals(movie.get("id").intValue(), appearance.getId());
            assertEquals(movie.get("credit_id").asString(), appearance.getCreditId());
            assertEquals(movie.get("character").asString(), appearance.getCharacter());
            assertEquals(movie.get("order").intValue(), appearance.getOrder());
            assertEquals(movie.get("vote_average").doubleValue(), appearance.getVoteAverage());
        });
        checkRows(raw.get("crew"), credits.getCrew(), (movie, work) -> {
            assertEquals(movie.get("id").intValue(), work.getId());
            assertEquals(movie.get("credit_id").asString(), work.getCreditId());
            assertEquals(movie.get("department").asString(), work.getDepartment());
            assertEquals(movie.get("job").asString(), work.getJob());
            assertEquals(movie.get("vote_average").doubleValue(), work.getVoteAverage());
        });
    }

    private static <T> void checkRows(JsonNode raw, List<T> mapped, BiConsumer<JsonNode, T> check) {
        assertTrue(raw.isArray());
        assertEquals(raw.size(), mapped.size());
        for (int i = 0; i < raw.size(); i++) {
            check.accept(raw.get(i), mapped.get(i));
        }
    }

    private static TmdbApi respondingWith(String json) {

        return new TmdbApi((url, body, type) -> json);
    }
}
