package app.moviso.tmdb4j.model.people;

import java.io.Serial;

import app.moviso.tmdb4j.model.core.AbstractJsonMapping;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.EqualsAndHashCode;

@lombok.Data
@EqualsAndHashCode(callSuper = false)
public class Data extends AbstractJsonMapping {
    @Serial
    private static final long serialVersionUID = 2374498551121032127L;

    @JsonProperty("name")
    private String name;

    @JsonProperty("biography")
    private String biography;
}
