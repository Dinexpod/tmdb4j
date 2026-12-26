package app.moviso.tmdb4j.tools;

import java.util.HashSet;
import java.util.Set;

import app.moviso.tmdb4j.model.core.responses.TmdbResponseException;
import tools.jackson.core.JsonParser;
import tools.jackson.core.JsonToken;

/** Validates the wire types before mapping can turn a number into text or an absent ID into zero. */
final class TranslationDocument {
    private TranslationDocument() {
    }

    // A standalone response contains the array directly. An appended section can omit its own ID.
    static int read(JsonParser parser, boolean standalone) throws TmdbResponseException {
        if (standalone) {
            readRows(parser);

            return 0;
        }
        require(parser.currentToken() == JsonToken.START_OBJECT);
        boolean found = false;
        int id = 0;
        while (parser.nextToken() == JsonToken.PROPERTY_NAME) {
            String name = parser.currentName();
            JsonToken token = parser.nextToken();
            switch (name) {
                case "id" -> {
                    require(token == JsonToken.VALUE_NUMBER_INT);
                    id = parser.getIntValue();
                    require(id > 0);
                }
                case "translations" -> {
                    readRows(parser);
                    found = true;
                }
                default -> skipExtension(parser, name);
            }
        }
        require(found && parser.currentToken() == JsonToken.END_OBJECT);

        return id;
    }

    private static void readRows(JsonParser parser) throws TmdbResponseException {
        require(parser.currentToken() == JsonToken.START_ARRAY);
        Set<LocaleKey> locales = new HashSet<>();
        while (parser.nextToken() != JsonToken.END_ARRAY) {
            require(parser.currentToken() == JsonToken.START_OBJECT);
            String language = null;
            String country = null;
            boolean data = false;
            while (parser.nextToken() == JsonToken.PROPERTY_NAME) {
                String name = parser.currentName();
                parser.nextToken();
                switch (name) {
                    case "iso_639_1" -> language = readCode(parser);
                    case "iso_3166_1" -> country = readCode(parser);
                    case "data" -> {
                        readData(parser);
                        data = true;
                    }
                    default -> skipExtension(parser, name);
                }
            }
            require(parser.currentToken() == JsonToken.END_OBJECT && data && country != null && language != null);
            require(locales.add(new LocaleKey(language, country)));
        }
    }

    private static String readCode(JsonParser parser) throws TmdbResponseException {
        require(parser.currentToken() == JsonToken.VALUE_STRING && !parser.getString().isBlank());

        return parser.getString();
    }

    private static void readData(JsonParser parser) throws TmdbResponseException {
        require(parser.currentToken() == JsonToken.START_OBJECT);
        boolean found = false;
        while (parser.nextToken() == JsonToken.PROPERTY_NAME) {
            String name = parser.currentName();
            JsonToken token = parser.nextToken();
            switch (name) {
                case "name", "biography", "overview", "title", "tagline", "homepage" -> {
                    require(token == JsonToken.VALUE_STRING || token == JsonToken.VALUE_NULL);
                    found = true;
                }
                case "runtime" -> {
                    require(token == JsonToken.VALUE_NUMBER_INT || token == JsonToken.VALUE_NULL);
                    found = true;
                }
                case "primary" -> require(token == JsonToken.VALUE_TRUE || token == JsonToken.VALUE_FALSE || token == JsonToken.VALUE_NULL);
                default -> skipExtension(parser, name);
            }
        }
        require(found && parser.currentToken() == JsonToken.END_OBJECT);
    }

    private static void skipExtension(JsonParser parser, String name) throws TmdbResponseException {
        switch (name) {
            case "success" -> require(parser.currentToken() == JsonToken.VALUE_TRUE);
            case "status_code", "error", "errors" -> throw new TmdbResponseException("Unexpected TMDB translation status");
            default -> parser.skipChildren();
        }
    }

    private static void require(boolean valid) throws TmdbResponseException {
        if (!valid) {
            throw new TmdbResponseException("Incomplete or ambiguous TMDB translations");
        }
    }

    private record LocaleKey(String language, String country) { }
}
