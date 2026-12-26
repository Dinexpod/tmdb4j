package app.moviso.tmdb4j;

import java.io.IOException;
import java.time.format.DateTimeParseException;

import app.moviso.tmdb4j.model.changes.ChangesResultsPage;
import app.moviso.tmdb4j.testutil.TestUtils;
import app.moviso.tmdb4j.tools.RequestType;
import app.moviso.tmdb4j.tools.TmdbException;
import org.junit.jupiter.api.Test;

import static app.moviso.tmdb4j.TmdbChanges.TMDB_METHOD_CHANGES;
import static app.moviso.tmdb4j.TmdbChanges.TMDB_METHOD_MOVIE;
import static app.moviso.tmdb4j.TmdbChanges.TMDB_METHOD_PERSON;
import static app.moviso.tmdb4j.TmdbChanges.TMDB_METHOD_TV;
import static app.moviso.tmdb4j.testutil.TestUtils.validateAbstractJsonMappingFields;
import static app.moviso.tmdb4j.tools.ApiUrl.TMDB_API_BASE_URL;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Tests for {@link TmdbChanges}.
 */
public class TmdbChangesTest extends AbstractTmdbApiTest<TmdbChanges> {
    @Override
    public TmdbChanges createApiToTest() {
        return getTmdbApi().getChanges();
    }

    /**
     * Missing date bounds are omitted so TMDB can apply its defaults.
     */
    @Test
    public void testOptionalDates() throws TmdbException {
        stubChanges("movie/changes?page=1");
        stubChanges("tv/changes?start_date=2024-02-29");
        stubChanges("person/changes?end_date=2024-03-01&page=2");

        assertNotNull(getApiToTest().getMovieChangesList(null, null, 1));
        assertNotNull(getApiToTest().getTvChangesList("2024-02-29", null, null));
        assertNotNull(getApiToTest().getPeopleChangesList(null, "2024-03-01", 2));
    }

    /**
     * Same-day and fourteen-day windows are both valid.
     */
    @Test
    public void testDateRangeBoundaries() throws TmdbException {
        stubChanges("tv/changes?start_date=2024-02-16&end_date=2024-03-01");
        stubChanges("movie/changes?start_date=2024-03-01&end_date=2024-03-01");

        assertNotNull(getApiToTest().getTvChangesList("2024-02-16", "2024-03-01", null));
        assertNotNull(getApiToTest().getMovieChangesList("2024-03-01", "2024-03-01", null));
    }

    /**
     * Invalid calendar dates, reversed dates and windows over fourteen days fail before the request.
     */
    @Test
    public void testInvalidDates() {
        assertThrows(IllegalArgumentException.class, () -> getApiToTest().getMovieChangesList("2024-03-01", "2024-02-29", null));
        assertThrows(IllegalArgumentException.class, () -> getApiToTest().getPeopleChangesList("2024-02-15", "2024-03-01", null));
        assertThrows(DateTimeParseException.class, () -> getApiToTest().getTvChangesList("2023-02-29", null, null));
        assertThrows(DateTimeParseException.class, () -> getApiToTest().getPeopleChangesList(null, "2024-02-30", null));
        verifyNoInteractions(getTmdbUrlReader());
    }

    private void stubChanges(String path) throws TmdbException {
        when(getTmdbUrlReader().readUrl(TMDB_API_BASE_URL + path, null, RequestType.GET)).thenReturn("{\"results\":[]}");
    }

    /**
     * Tests the {@link TmdbChanges#getMovieChangesList(String, String, Integer)} with an expected result.
     */
    @Test
    public void testGetMovieChangesList() throws TmdbException, IOException {
        String startDate = "2023-01-13";
        String endDate = "2023-01-14";
        int page = 1;

        String body = TestUtils.readTestFile("api_responses/changes/movie_list.json");
        String url = TMDB_API_BASE_URL + TMDB_METHOD_MOVIE + "/" + TMDB_METHOD_CHANGES +
            "?start_date=" + startDate + "&end_date=" + endDate + "&page=" + page;
        when(getTmdbUrlReader().readUrl(url, null, RequestType.GET)).thenReturn(body);

        ChangesResultsPage changesResultsPage = getApiToTest().getMovieChangesList(startDate, endDate, page);
        assertNotNull(changesResultsPage);
        validateAbstractJsonMappingFields(changesResultsPage);
    }

    /**
     * Tests the {@link TmdbChanges#getPeopleChangesList(String, String, Integer)} with an expected result.
     */
    @Test
    public void testGetPeopleChangesList() throws TmdbException, IOException {
        String startDate = "2023-01-13";
        String endDate = "2023-01-14";
        int page = 1;

        String body = TestUtils.readTestFile("api_responses/changes/people_list.json");
        String url = TMDB_API_BASE_URL + TMDB_METHOD_PERSON + "/" + TMDB_METHOD_CHANGES +
            "?start_date=" + startDate + "&end_date=" + endDate + "&page=" + page;
        when(getTmdbUrlReader().readUrl(url, null, RequestType.GET)).thenReturn(body);

        ChangesResultsPage changesResultsPage = getApiToTest().getPeopleChangesList(startDate, endDate, page);
        assertNotNull(changesResultsPage);
        validateAbstractJsonMappingFields(changesResultsPage);
    }

    /**
     * Tests the {@link TmdbChanges#getTvChangesList(String, String, Integer)} with an expected result.
     */
    @Test
    public void testGetTvChangesList() throws TmdbException, IOException {
        String startDate = "2023-01-13";
        String endDate = "2023-01-14";
        int page = 1;

        String body = TestUtils.readTestFile("api_responses/changes/tv_list.json");
        String url = TMDB_API_BASE_URL + TMDB_METHOD_TV + "/" + TMDB_METHOD_CHANGES +
            "?start_date=" + startDate + "&end_date=" + endDate + "&page=" + page;
        when(getTmdbUrlReader().readUrl(url, null, RequestType.GET)).thenReturn(body);

        ChangesResultsPage changesResultsPage = getApiToTest().getTvChangesList(startDate, endDate, page);
        assertNotNull(changesResultsPage);
        validateAbstractJsonMappingFields(changesResultsPage);
    }
}
