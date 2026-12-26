package app.moviso.tmdb4j;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;

import app.moviso.tmdb4j.model.core.responses.TmdbResponseException;
import app.moviso.tmdb4j.model.people.Data;
import app.moviso.tmdb4j.model.people.PersonDb;
import app.moviso.tmdb4j.model.people.Translations;
import app.moviso.tmdb4j.model.tv.season.TvSeasonDb;

/**
 * Optional pre-write checks for importers. Compare against the last trusted result before replacing it.
 * A disappearance may be a genuine edit. Verify it separately before accepting a smaller snapshot.
 * This class never stores or changes either document and makes no requests.
 */
public final class TmdbSnapshotGuard {
    private TmdbSnapshotGuard() {
    }

    /**
     * Checks the main profile and any translations previously requested with the profile.
     *
     * @param previous trusted person details
     * @param candidate new details for the same person
     * @throws TmdbResponseException if identity, name, biography or existing localized fields would be lost
     */
    public static void requirePersonDetails(PersonDb previous, PersonDb candidate) throws TmdbResponseException {
        if (previous == null || candidate == null || previous.getId() <= 0 || previous.getId() != candidate.getId()
                || blank(candidate.getName()) || lost(previous.getBiography(), candidate.getBiography())) {
            throw new TmdbResponseException("Incomplete TMDB person update");
        }
        if (previous.getTranslations() != null) {
            compareTranslations(previous.getTranslations(), candidate.getTranslations(), previous.getId());
        }
    }

    /**
     * Checks standalone translation responses, including locales with only a biography or only a name.
     *
     * @param previous trusted response from the person translations endpoint
     * @param candidate proposed replacement from that endpoint
     * @throws TmdbResponseException if identity, a locale or a previously present name or biography is missing
     */
    public static void requirePersonTranslations(Translations previous, Translations candidate) throws TmdbResponseException {
        if (previous == null || candidate == null || previous.getId() <= 0 || previous.getId() != candidate.getId()) {
            throw new TmdbResponseException("Mismatched TMDB person translations");
        }
        compareTranslations(previous, candidate, previous.getId());
    }

    private static void compareTranslations(Translations previous, Translations candidate, int personId) throws TmdbResponseException {
        var current = indexTranslations(candidate, personId);
        for (var row : indexTranslations(previous, personId).entrySet()) {
            var old = row.getValue();
            var next = current.get(row.getKey());
            if (next == null || lost(old.getName(), next.getName()) || lost(old.getBiography(), next.getBiography())) {
                throw new TmdbResponseException("Missing TMDB person translation or localized text");
            }
        }
    }

    private static Map<LocaleKey, Data> indexTranslations(Translations translations, int personId) throws TmdbResponseException {
        if (translations == null || translations.getTranslations() == null
                || translations.getId() != 0 && translations.getId() != personId) {
            throw new TmdbResponseException("Incomplete TMDB person translations");
        }
        var rows = new HashMap<LocaleKey, Data>();
        for (var row : translations.getTranslations()) {
            if (row == null || blank(row.getIso6391()) || blank(row.getIso31661()) || row.getData() == null
                    || rows.put(new LocaleKey(row.getIso6391(), row.getIso31661()), row.getData()) != null) {
                throw new TmdbResponseException("Invalid or duplicate TMDB person translation");
            }
        }

        return rows;
    }

    private static boolean lost(String old, String next) {

        return !blank(old) && blank(next);
    }

    private static boolean blank(String value) {

        return value == null || value.isBlank();
    }

    /**
     * Checks the season ID, season number and all known episode number and ID pairs, independent of order.
     *
     * @param previous trusted season
     * @param candidate proposed replacement season
     * @throws TmdbResponseException for missing or conflicting identities, including renumbered episodes
     */
    public static void requireSeasonEpisodes(TvSeasonDb previous, TvSeasonDb candidate) throws TmdbResponseException {
        if (previous == null || candidate == null || previous.getId() <= 0 || previous.getId() != candidate.getId()
                || previous.getSeasonNumber() == null || !previous.getSeasonNumber().equals(candidate.getSeasonNumber())) {
            throw new TmdbResponseException("Mismatched TMDB season update");
        }
        var known = indexEpisodes(previous, null);
        var current = indexEpisodes(candidate, known.showId());
        if (!current.numbers().entrySet().containsAll(known.numbers().entrySet())) {
            throw new TmdbResponseException("Missing or changed TMDB episode identities");
        }
    }

    static void checkEpisodes(TvSeasonDb season, int seriesId) throws TmdbResponseException {
        indexEpisodes(season, Integer.toString(seriesId));
    }

    // A season may identify the show only on individual episodes. Check every available parent ID.
    private static EpisodeIndex indexEpisodes(TvSeasonDb season, String seriesId) throws TmdbResponseException {
        if (season.getEpisodes() == null) {
            throw new TmdbResponseException("Missing TMDB episode list");
        }
        String show = matchShow(seriesId, season.getNewItems().get("show_id"));
        var ids = new HashSet<Integer>();
        var numbers = new HashMap<Integer, Integer>();
        for (var episode : season.getEpisodes()) {
            if (episode == null || episode.getId() <= 0 || episode.getEpisodeNumber() == null || episode.getEpisodeNumber() < 0
                    || episode.getSeasonNumber() != null && !episode.getSeasonNumber().equals(season.getSeasonNumber())) {
                throw new TmdbResponseException("Invalid TMDB season episode");
            }
            show = matchShow(show, episode.getShowId());
            if (!ids.add(episode.getId()) || numbers.put(episode.getEpisodeNumber(), episode.getId()) != null) {
                throw new TmdbResponseException("Conflicting TMDB season episode");
            }
        }

        return new EpisodeIndex(show, numbers);
    }

    private static String matchShow(String known, Object supplied) throws TmdbResponseException {
        if (supplied == null) {

            return known;
        }
        String actual = supplied.toString();
        if (known != null && !known.equals(actual)) {
            throw new TmdbResponseException("Mismatched TMDB parent show");
        }

        return actual;
    }

    private record EpisodeIndex(String showId, Map<Integer, Integer> numbers) { }

    private record LocaleKey(String language, String country) { }
}
