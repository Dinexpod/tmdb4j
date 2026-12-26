package app.moviso.tmdb4j.model.authentication;

import java.io.Serial;

import app.moviso.tmdb4j.model.core.AbstractJsonMapping;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.ToString;

@Data
@EqualsAndHashCode(callSuper = false)
@ToString(onlyExplicitlyIncluded = true)
public class Session extends AbstractJsonMapping {
    @Serial
    private static final long serialVersionUID = -7199430488344886740L;

    @JsonProperty("session_id")
    private String sessionId;

    @JsonProperty("success")
    @ToString.Include
    private Boolean success;
}
