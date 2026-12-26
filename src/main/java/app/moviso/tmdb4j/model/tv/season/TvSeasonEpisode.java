package app.moviso.tmdb4j.model.tv.season;

import java.io.Serial;
import java.util.List;

import app.moviso.tmdb4j.model.core.NamedIdElement;
import app.moviso.tmdb4j.model.tv.core.credits.Crew;
import app.moviso.tmdb4j.model.tv.episode.GuestStar;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;
import lombok.EqualsAndHashCode;

@Data
@EqualsAndHashCode(callSuper = true)
public class TvSeasonEpisode extends NamedIdElement {
    @Serial
    private static final long serialVersionUID = 3278179536402533964L;

    @JsonProperty("air_date")
    private String airDate;

    @JsonProperty("episode_type")
    private String episodeType;

    @JsonProperty("episode_number")
    private Integer episodeNumber;

    @JsonProperty("overview")
    private String overview;

    @JsonProperty("production_code")
    private String productionCode;

    @JsonProperty("runtime")
    private Integer runtime;

    @JsonProperty("season_number")
    private Integer seasonNumber;

    @JsonProperty("still_path")
    private String stillPath;

    @JsonProperty("vote_average")
    private Double voteAverage;

    @JsonProperty("vote_count")
    private Integer voteCount;

    @JsonProperty("crew")
    private List<Crew> crew;

    @JsonProperty("guest_stars")
    private List<GuestStar> guestStars;

    @JsonProperty("show_id")
    private Integer showId;
}
