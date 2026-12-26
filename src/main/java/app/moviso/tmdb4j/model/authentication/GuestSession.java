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
public class GuestSession extends AbstractJsonMapping {
    @Serial
    private static final long serialVersionUID = 5346354264449341943L;

    @JsonProperty("expires_at")
    private String expiresAt;

    @JsonProperty("guest_session_id")
    private String guestSessionId;

    @JsonProperty("success")
    @ToString.Include
    private Boolean success;
}
