package app.moviso.tmdb4j;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import app.moviso.tmdb4j.model.core.responses.TmdbResponseException;
import app.moviso.tmdb4j.model.movies.MovieDb;
import app.moviso.tmdb4j.testutil.TestUtils;
import app.moviso.tmdb4j.tools.ApiUrl;
import app.moviso.tmdb4j.tools.RequestType;
import app.moviso.tmdb4j.tools.TmdbException;
import app.moviso.tmdb4j.tools.TmdbResponseCode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrowsExactly;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TmdbResponseMappingTest {
    @ParameterizedTest
    @EnumSource(RequestType.class)
    void mapperNeverRetriesACustomReader(RequestType type) {
        AtomicInteger calls = new AtomicInteger();
        TmdbApi api = new TmdbApi((url, body, method) -> {
            assertEquals(1, calls.incrementAndGet());

            return "{\"status_code\":25,\"success\":false}";
        });

        var failure = assertThrowsExactly(TmdbResponseException.class,
                () -> api.getMovies().mapJsonResult(new ApiUrl("movie", 1), null, type, MovieDb.class));
        assertEquals(TmdbResponseCode.REQUEST_LIMIT_EXCEEDED, failure.getResponseCode());
        assertEquals(1, calls.get());
    }

    @Test
    void preservesAnErrorAlreadyVerifiedByTheReader() {
        var missing = new TmdbResponseException(TmdbResponseCode.RESOURCE_NOT_FOUND);
        TmdbApi api = new TmdbApi((url, body, type) -> {
            throw missing;
        });

        assertSame(missing, assertThrowsExactly(TmdbResponseException.class, () -> api.getMovies().getDetails(1, null)));
    }

    @ParameterizedTest
    @ValueSource(ints = {6, 34, 37})
    void neverConfirmsNotFoundFromTheBodyAlone(int code) {
        var api = respondingWith("{\"success\":false,\"status_code\":" + code + "}");
        var failure = assertThrowsExactly(TmdbResponseException.class, () -> api.getMovies().getDetails(1, null));

        assertNull(failure.getResponseCode());
    }

    @Test
    void checksTopLevelStatusBeforeMappingAnArrayResult() {
        var api = respondingWith("{\"status_message\":\"failed\",\"status_code\":21}");
        var failure = assertThrowsExactly(TmdbResponseException.class, api.getConfiguration()::getLanguages);

        assertEquals(TmdbResponseCode.ENTRY_NOT_FOUND, failure.getResponseCode());
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {
        "  ", "<html>private-value</html>", "null", "true", "{}", "{\"id\":2} {}", "[1,]", "[] []",
        "{\"status_code\":34", "{\"status_code\":34} private-value", "{\"status_code\":34,\"id\":2}",
        "{\"status_code\":34,\"success\":true}", "{\"status_code\":34,\"status_code\":34}",
        "{\"status_code\":null}", "{\"status_code\":\"34\"}", "{\"status_code\":34.5}",
        "{\"status_code\":999}", "{\"status_code\":4294967330}", "{\"status_code\":1,\"success\":false}",
        "{\"success\":false}", "{\"success\":\"false\"}", "{\"errors\":[\"private-value\"]}",
        "{\"status_message\":[]}", "{\"id\":2,\"nested\":{\"key\":1,\"key\":2}}", "{\"id\":2,\"name\":\"private-value"
    })
    void neverExposesAnInvalidStatusOrBody(String json) {
        var api = respondingWith(json);
        var failure = assertThrowsExactly(TmdbResponseException.class, () -> api.getMovies().getDetails(1, null));

        assertNull(failure.getResponseCode());
        assertFalse(failure.getMessage().contains("private-value"));
        assertNull(failure.getCause());
    }

    @Test
    void mappingErrorsDoNotEchoFieldValues() {
        var api = respondingWith("{\"id\":\"private-value\"}");
        var failure = assertThrowsExactly(TmdbException.class, () -> api.getMovies().getDetails(1, null));

        assertFalse(failure.getMessage().contains("private-value"));
        assertNull(failure.getCause());
    }

    @Test
    void preservesNegativeAuthenticationResultsWithoutAStatusCode() throws IOException, TmdbException {
        String json = TestUtils.readTestFile("api_responses/authentication/create_request_token_unsuccessful.json");
        var token = respondingWith(json).getAuthentication().createRequestToken();

        assertFalse(token.getSuccess());
    }

    @Test
    void keepsUnknownFieldsAndNestedStatusesInMappedObjects() throws TmdbException {
        var api = respondingWith("""
                {"id":1,"cast":[{"id":2,"name":"Test","status_code":25}],"crew":[],
                 "extra":{"status_code":34,"success":false}}
                """);
        var credits = api.getMovies().getCredits(1, null);

        assertEquals(1, credits.getId());
        assertEquals("Test", credits.getCast().get(0).getName());
        assertEquals(Map.of("status_code", 25), credits.getCast().get(0).getNewItems());
        assertTrue(credits.getCrew().isEmpty());
        assertEquals(Map.of("extra", Map.of("status_code", 34, "success", false)), credits.getNewItems());
    }

    @Test
    void allowsArrayResponsesWithoutInterpretingElementStatuses() throws TmdbException {
        var api = respondingWith("[{\"name\":\"Test\",\"status_code\":34}]");
        var languages = api.getConfiguration().getLanguages();

        assertEquals(1, languages.size());
        assertEquals("Test", languages.get(0).getName());
        assertEquals(Map.of("status_code", 34), languages.get(0).getNewItems());
        assertEquals(List.of(), respondingWith("[]").getConfiguration().getLanguages());
    }

    private static TmdbApi respondingWith(String json) {

        return new TmdbApi((url, body, method) -> json);
    }
}
