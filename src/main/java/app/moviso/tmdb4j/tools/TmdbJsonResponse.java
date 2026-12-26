package app.moviso.tmdb4j.tools;

import java.net.URI;

import app.moviso.tmdb4j.model.core.responses.TmdbResponseException;
import tools.jackson.core.JacksonException;
import tools.jackson.core.JsonParser;
import tools.jackson.core.JsonToken;
import tools.jackson.core.ObjectReadContext;
import tools.jackson.core.StreamReadFeature;
import tools.jackson.core.json.JsonFactory;

/**
 * Checks the complete JSON document without materializing a second copy of the response data.
 */
public final class TmdbJsonResponse {
    private static final JsonFactory JSON = JsonFactory.builder()
            .enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
            .build();

    private TmdbJsonResponse() {
    }

    /**
     * Reads only the top-level status. The caller decides how to handle errors and retries.
     *
     * @param body the response body
     * @param url the request URL, for authentication responses that carry a boolean result
     * @return the TMDB response code, or null for a document without a status code
     * @throws TmdbResponseException for invalid JSON or an ambiguous or unknown status
     */
    public static TmdbResponseCode readStatus(String body, String url) throws TmdbResponseException {
        if (body == null || body.isBlank()) {
            throw new TmdbResponseException("TMDB returned empty response");
        }

        try (JsonParser parser = JSON.createParser(ObjectReadContext.empty(), body)) {
            JsonToken root = parser.nextToken();
            TmdbResponseCode code = null;
            if (root == JsonToken.START_ARRAY) {
                parser.skipChildren();
            }
            else if (root == JsonToken.START_OBJECT) {
                code = readObject(parser, url);
            }
            else {
                throw new TmdbResponseException("Expected a TMDB object or array");
            }
            if (parser.nextToken() != null) {
                throw new TmdbResponseException("Unexpected data after TMDB response");
            }

            return code;
        }
        catch (JacksonException malformed) {
            // Parser diagnostics can contain response data. Never propagate a partially read status.
            throw new TmdbResponseException("TMDB returned non-JSON response");
        }
    }

    private static TmdbResponseCode readObject(JsonParser parser, String url) throws TmdbResponseException {
        TmdbResponseCode code = null;
        Boolean success = null;
        boolean hasData = false;
        int parentId = 0;
        int translationId = -1;
        while (parser.nextToken() == JsonToken.PROPERTY_NAME) {
            String name = parser.currentName();
            JsonToken value = parser.nextToken();
            switch (name) {
                case "id", "season_number", "episode_number", "show_id" -> {
                    // Do not let integer coercion turn a fractional identifier into a match.
                    if (value == JsonToken.VALUE_NUMBER_FLOAT) {
                        throw new TmdbResponseException("Invalid fractional TMDB identifier");
                    }
                    if (name.equals("id") && value == JsonToken.VALUE_NUMBER_INT && parser.getNumberValue() instanceof Integer id) {
                        parentId = id;
                    }
                    hasData = true;
                }
                case "translations" -> {
                    boolean standalone = url != null && URI.create(url).getPath().endsWith("/translations");
                    translationId = TranslationDocument.read(parser, standalone);
                    hasData = true;
                }
                case "status_code" -> {
                    if (value != JsonToken.VALUE_NUMBER_INT) {
                        throw new TmdbResponseException("Invalid TMDB status code");
                    }
                    code = TmdbResponseCode.fromCode(parser.getIntValue());
                    if (code == null) {
                        throw new TmdbResponseException("Unknown TMDB status code");
                    }
                }
                case "success" -> {
                    if (value != JsonToken.VALUE_TRUE && value != JsonToken.VALUE_FALSE) {
                        throw new TmdbResponseException("Invalid TMDB success flag");
                    }
                    success = value == JsonToken.VALUE_TRUE;
                }
                case "status_message" -> {
                    if (value != JsonToken.VALUE_STRING) {
                        throw new TmdbResponseException("Invalid TMDB status message");
                    }
                }
                case "error", "errors" -> throw new TmdbResponseException("TMDB returned an error");
                default -> hasData = true;
            }
            parser.skipChildren();
        }
        if (parser.currentToken() != JsonToken.END_OBJECT || (!hasData && success == null && code == null)) {
            throw new TmdbResponseException("Incomplete TMDB response");
        }
        if (translationId >= 0 && (parentId <= 0 || translationId > 0 && translationId != parentId)) {
            throw new TmdbResponseException("Missing or mismatched TMDB translation ID");
        }
        if (code != null && success != null && success != code.isSuccess()) {
            throw new TmdbResponseException("Conflicting TMDB response status");
        }
        // Session and token endpoints return a boolean result even when no status code is present.
        if (code == null && Boolean.FALSE.equals(success) && !URI.create(url).getPath().contains("/authentication/")) {
            throw new TmdbResponseException("TMDB returned an unsuccessful response");
        }
        if (hasData && code != null && code.getHttpStatus() == 404) {
            throw new TmdbResponseException("Conflicting TMDB data and not-found status");
        }

        return code;
    }
}
