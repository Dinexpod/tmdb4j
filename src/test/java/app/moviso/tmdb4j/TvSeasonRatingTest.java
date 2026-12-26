package app.moviso.tmdb4j;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.io.ObjectStreamClass;

import app.moviso.tmdb4j.model.tv.core.TvSeason;
import app.moviso.tmdb4j.tools.TmdbException;
import org.junit.jupiter.api.Test;

import static app.moviso.tmdb4j.util.JsonUtil.OBJECT_MAPPER;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;

class TvSeasonRatingTest {
    @Test
    void seriesDetailsKeepFractionalRatingsAndWriteOnlyTheTmdbProperty() throws TmdbException {
        var api = new TmdbApi((url, body, method) -> """
                {"id":550,"seasons":[{"id":17,"vote_average":8.3}]}
                """);
        TvSeason season = api.getTvSeries().getDetails(550, "en").getSeasons().get(0);
        Integer legacy = season.getVoteAverage();

        assertEquals(8, legacy);
        assertEquals(8.3, season.getVoteAverageExact());
        String json = OBJECT_MAPPER.writeValueAsString(season);
        var tree = OBJECT_MAPPER.readTree(json);
        assertEquals(8.3, tree.get("vote_average").doubleValue());
        assertFalse(tree.has("voteAverage"));
        assertFalse(tree.has("voteAverageExact"));
        assertEquals(season, OBJECT_MAPPER.readValue(json, TvSeason.class));
    }

    @Test
    void bothSettersReplaceThePreviousRatingAndPreserveNulls() {
        var season = OBJECT_MAPPER.readValue("{}", TvSeason.class);
        assertNull(season.getVoteAverageExact());
        assertNull(season.getVoteAverage());

        season.setVoteAverageExact(7.9);
        assertEquals(7, season.getVoteAverage());
        season.setVoteAverage(6);
        assertEquals(6.0, season.getVoteAverageExact());
        season.setVoteAverage(null);
        assertNull(season.getVoteAverageExact());
        season.setVoteAverage(0);
        assertEquals(0.0, season.getVoteAverageExact());
        season.setVoteAverageExact(null);
        assertNull(season.getVoteAverage());
    }

    @Test
    void javaCachesRetainTheLegacySerialVersionAndBothRatingViews() throws IOException, ClassNotFoundException {
        assertEquals(-4738015271607243729L, ObjectStreamClass.lookup(TvSeason.class).getSerialVersionUID());
        var season = new TvSeason();
        season.setVoteAverageExact(8.3);
        var bytes = new ByteArrayOutputStream();
        try (var output = new ObjectOutputStream(bytes)) {
            output.writeObject(season);
        }
        try (var input = new ObjectInputStream(new ByteArrayInputStream(bytes.toByteArray()))) {
            TvSeason restored = (TvSeason) input.readObject();
            assertEquals(8, restored.getVoteAverage());
            assertEquals(8.3, restored.getVoteAverageExact());
        }
    }
}
