package app.moviso.tmdb4j;

import java.io.IOException;

import app.moviso.tmdb4j.model.core.MovieResultsPage;
import app.moviso.tmdb4j.model.core.TvSeriesResultsPage;
import app.moviso.tmdb4j.testutil.TestUtils;
import app.moviso.tmdb4j.tools.RequestType;
import app.moviso.tmdb4j.tools.TmdbException;
import app.moviso.tmdb4j.tools.builders.discover.DiscoverMovieParamBuilder;
import app.moviso.tmdb4j.tools.builders.discover.DiscoverTvParamBuilder;
import org.junit.jupiter.api.Test;

import static app.moviso.tmdb4j.TmdbDiscover.TMDB_METHOD_DISCOVER;
import static app.moviso.tmdb4j.TmdbDiscover.TMDB_METHOD_MOVIE;
import static app.moviso.tmdb4j.TmdbDiscover.TMDB_METHOD_TV;
import static app.moviso.tmdb4j.testutil.TestUtils.validateAbstractJsonMappingFields;
import static app.moviso.tmdb4j.tools.ApiUrl.TMDB_API_BASE_URL;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.when;

/**
 * Tests for {@link TmdbDiscover}.
 */
public class TmdbDiscoverTest extends AbstractTmdbApiTest<TmdbDiscover> {
    @Override
    public TmdbDiscover createApiToTest() {
        return getTmdbApi().getDiscover();
    }

    /**
     * Both Discover builders accept zero and positive vote count limits.
     */
    @Test
    public void testVoteCountLimits() {
        DiscoverMovieParamBuilder movies = new DiscoverMovieParamBuilder().voteCountGte(0).voteCountLte(100);
        assertEquals("0.0", movies.getParameterMap().get("vote_count.gte"));
        assertEquals("100.0", movies.getParameterMap().get("vote_count.lte"));

        DiscoverTvParamBuilder tv = new DiscoverTvParamBuilder().voteCountLte(0);
        assertEquals("0.0", tv.getParameterMap().get("vote_count.lte"));
    }

    /**
     * Invalid limits must never be serialized into the query.
     */
    @Test
    public void testInvalidVoteCountLimits() {
        for (double limit : new double[] {-1, Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY}) {
            assertThrows(IllegalArgumentException.class, () -> new DiscoverMovieParamBuilder().voteCountLte(limit));
            assertThrows(IllegalArgumentException.class, () -> new DiscoverTvParamBuilder().voteCountGte(limit));
        }
    }

    /**
     * Test for {@link TmdbDiscover#getMovie(DiscoverMovieParamBuilder)} with an expected result & search params from the builder.
     */
    @Test
    public void testGetMovie() throws IOException, TmdbException {
        String body = TestUtils.readTestFile("api_responses/discover/movies.json");
        String url = TMDB_API_BASE_URL + TMDB_METHOD_DISCOVER + "/" + TMDB_METHOD_MOVIE + "?page=1";
        when(getTmdbUrlReader().readUrl(url, null, RequestType.GET)).thenReturn(body);

        DiscoverMovieParamBuilder discoverMovieParamBuilder = new DiscoverMovieParamBuilder()
            .page(1);

        MovieResultsPage movieResultsPage = getApiToTest().getMovie(discoverMovieParamBuilder);
        assertNotNull(movieResultsPage);
        validateAbstractJsonMappingFields(movieResultsPage);
    }

    /**
     * Test for {@link TmdbDiscover#getMovie(DiscoverMovieParamBuilder)} with an expected result, mull builder.
     */
    @Test
    public void testGetMovieNullBuilder() throws IOException, TmdbException {
        String body = TestUtils.readTestFile("api_responses/discover/movies.json");
        String url = TMDB_API_BASE_URL + TMDB_METHOD_DISCOVER + "/" + TMDB_METHOD_MOVIE;
        when(getTmdbUrlReader().readUrl(url, null, RequestType.GET)).thenReturn(body);

        MovieResultsPage movieResultsPage = getApiToTest().getMovie(null);
        assertNotNull(movieResultsPage);
        validateAbstractJsonMappingFields(movieResultsPage);
    }

    /**
     * Test for {@link TmdbDiscover#getTv(DiscoverTvParamBuilder)} with an expected result & search params from the builder.
     */
    @Test
    public void testGetTv() throws IOException, TmdbException {
        String body = TestUtils.readTestFile("api_responses/discover/tv.json");
        String url = TMDB_API_BASE_URL + TMDB_METHOD_DISCOVER + "/" + TMDB_METHOD_TV + "?page=1";
        when(getTmdbUrlReader().readUrl(url, null, RequestType.GET)).thenReturn(body);

        DiscoverTvParamBuilder discoverTvParamBuilder = new DiscoverTvParamBuilder()
            .page(1);

        TvSeriesResultsPage tvSeriesResultsPage = getApiToTest().getTv(discoverTvParamBuilder);
        assertNotNull(tvSeriesResultsPage);
        validateAbstractJsonMappingFields(tvSeriesResultsPage);
    }

    /**
     * Test for {@link TmdbDiscover#getTv(DiscoverTvParamBuilder)} with an expected result, null builder.
     */
    @Test
    public void testGetTvNullBuilder() throws IOException, TmdbException {
        String body = TestUtils.readTestFile("api_responses/discover/tv.json");
        String url = TMDB_API_BASE_URL + TMDB_METHOD_DISCOVER + "/" + TMDB_METHOD_TV;
        when(getTmdbUrlReader().readUrl(url, null, RequestType.GET)).thenReturn(body);

        TvSeriesResultsPage tvSeriesResultsPage = getApiToTest().getTv(null);
        assertNotNull(tvSeriesResultsPage);
        validateAbstractJsonMappingFields(tvSeriesResultsPage);
    }
}
