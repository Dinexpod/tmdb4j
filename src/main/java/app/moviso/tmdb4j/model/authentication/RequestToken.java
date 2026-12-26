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
public class RequestToken extends AbstractJsonMapping {
    @Serial
    private static final long serialVersionUID = 3077105185288628316L;

    @JsonProperty("expires_at")
    private String expires;

    @JsonProperty("request_token")
    private String requestToken;

    @JsonProperty("success")
    @ToString.Include
    private Boolean success;
}
