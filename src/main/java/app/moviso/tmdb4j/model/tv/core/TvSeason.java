package app.moviso.tmdb4j.model.tv.core;

import java.io.Serial;

import app.moviso.tmdb4j.model.core.NamedIdElement;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.ToString;

@Data
@EqualsAndHashCode(callSuper = true)
@JsonIgnoreProperties(value = {"media_type"})
public class TvSeason extends NamedIdElement {
    @Serial
    private static final long serialVersionUID = -4738015271607243729L;

    @JsonProperty("air_date")
    private String airDate;

    @JsonProperty("episode_count")
    private Integer episodeCount;

    @JsonProperty("overview")
    private String overview;

    @JsonProperty("poster_path")
    private String posterPath;

    @JsonProperty("season_number")
    private Integer seasonNumber;

    /** Legacy integer rating for 2.x clients and caches. Use {@link #getVoteAverageExact()} for fractional values. */
    @JsonIgnore
    @EqualsAndHashCode.Exclude
    @ToString.Exclude
    private Integer voteAverage;

    @JsonProperty("vote_average")
    private Double voteAverageExact;

    /** Replaces the rating with a whole number, or clears it for null. */
    public void setVoteAverage(Integer voteAverage) {
        this.voteAverage = voteAverage;
        this.voteAverageExact = voteAverage == null ? null : voteAverage.doubleValue();
    }

    /**
     * Returns the fractional TMDB rating, or the stored integer for older cached seasons.
     *
     * @return the rating, or null when absent
     */
    public Double getVoteAverageExact() {
        if (voteAverageExact == null && voteAverage != null) {

            return voteAverage.doubleValue();
        }

        return voteAverageExact;
    }

    /** Sets both views of the rating, truncating the legacy integer toward zero. */
    public void setVoteAverageExact(Double voteAverageExact) {
        this.voteAverageExact = voteAverageExact;
        this.voteAverage = voteAverageExact == null ? null : voteAverageExact.intValue();
    }
}
