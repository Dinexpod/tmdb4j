package app.moviso.tmdb4j;

import java.io.ObjectStreamClass;

import app.moviso.tmdb4j.tools.TmdbException;
import org.junit.jupiter.api.Test;

import static app.moviso.tmdb4j.util.JsonUtil.OBJECT_MAPPER;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class TmdbAuthenticationDiagnosticsTest {
    private static final String MARKER = "synthetic-private-value";

    @Test
    void keepsCredentialsInApiFieldsButOutOfDiagnostics() throws TmdbException {
        var token = response("request_token").createRequestToken();
        var session = response("session_id").createSession(token);
        var guest = response("guest_session_id").createGuestSession();

        assertEquals(MARKER, token.getRequestToken());
        assertEquals(MARKER, session.getSessionId());
        assertEquals(MARKER, guest.getGuestSessionId());
        assertSafeRepresentation(token, "request_token", 3077105185288628316L);
        assertSafeRepresentation(session, "session_id", -7199430488344886740L);
        assertSafeRepresentation(guest, "guest_session_id", 5346354264449341943L);
    }

    @Test
    void doesNotEchoMalformedCredentialsInMappingErrors() {
        String json = "{\"success\":true,\"request_token\":{\"value\":\"" + MARKER + "\"}}";
        var auth = new TmdbApi((url, body, method) -> json).getAuthentication();
        var failure = assertThrows(TmdbException.class, auth::createRequestToken);

        assertFalse(failure.getMessage().contains(MARKER));
        assertNull(failure.getCause());
    }

    private static TmdbAuthentication response(String field) {
        String json = """
                {"success":true,"%s":"%s","future_credential":"%s"}
                """.formatted(field, MARKER, MARKER);

        return new TmdbApi((url, body, method) -> json).getAuthentication();
    }

    private static void assertSafeRepresentation(Object value, String field, long previousSerialVersion) {
        assertFalse(value.toString().contains(MARKER));
        assertEquals(previousSerialVersion, ObjectStreamClass.lookup(value.getClass()).getSerialVersionUID());
        var json = OBJECT_MAPPER.readTree(OBJECT_MAPPER.writeValueAsString(value));
        assertEquals(MARKER, json.get(field).asString());
        assertEquals(MARKER, json.get("future_credential").asString());
    }
}
