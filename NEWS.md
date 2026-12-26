See
[releases](https://github.com/dinexpod/tmdb4j/releases)
for downloads and details

3.0.0
---

- Require Java 25. Keep OkHttp 5 and Jackson 3. Remove the Commons Lang and SLF4J runtime dependencies.
- Add bounded virtual-thread movie batches, an ordered cursor with cancellation and a whole-batch timeout, and separate per-item outcomes.
- Apply one HTTP time budget across queuing, safe retries and response validation. Pace attempts per client, honor rate limits, cap encoded and decoded bytes and expose optional request metrics.
- Add an HTTP-aware transport interface, typed failure metadata, named movie search filters and LocalDate change ranges. Retain the existing reader and positional calls.
- Validate standalone and appended translations, profile names and season episode identities. Add optional `TmdbSnapshotGuard` checks before replacing stored profiles, translations and episodes.
- Reject mismatched credit IDs, fractional values for integer fields, ambiguous framing and damaged compressed responses. Review the [migration guide](README.md#upgrading-to-300) before upgrading.

2.1.2
---

- Omit credentials from the text representations of request tokens, sessions and guest sessions.
- Treat uncertain HTTP 404 responses as unconfirmed. HTTP/1.x connection close alone does not establish that a response is complete.
- Reject missing or mismatched identities in details. Check season and episode numbers separately from the series ID.
- Preserve fractional ratings in `TvSeason.getVoteAverageExact()` and the `vote_average` JSON property. The existing integer methods and Java serialization IDs remain available.

2.1.1
---

- Fix the Maven POM to depend on OkHttp's JVM artifact. Maven users of the default HTTP client should upgrade from 2.1.0 to 2.1.1 to avoid a missing `okhttp3.MediaType` at startup. Gradle module metadata still supports platform selection.
- Test the generated POM and packaged JAR with a standalone Maven consumer and a loopback HTTP server on Java 17, 21 and 25.

2.1.0
---

- Add `getDetailsWithImages` for movies, series, seasons and episodes. The request includes images once and supports `include_image_language`.
- Add `createSessionFromV4Token` and string guest session IDs. Existing numeric overloads still work.
- Expose movie origin countries, season networks, episode types, credit season show IDs, translated person names and original collection names and languages. These values now have typed accessors. Other unknown properties remain in `getNewItems()`. Preserve the Java serialization IDs of all six updated models.
- Fix available watch provider regions, optional dates and reversed ranges in change lists, the upper vote count filter and the JSON body for DELETE.
- Validate the HTTP status, UTF-8 and complete JSON before mapping. Check top-level status without building a second object tree. Diagnostic messages omit URLs and response bodies.
- Bound automatic retries to GET in the default client. Remove recursive retries of status 25 from the mapper. POST, DELETE and the two GET requests that create guest sessions and request tokens receive a single attempt.
- Custom readers must signal verified not-found outcomes with a typed `TmdbResponseException`. Raw status codes 6, 34 and 37 lack HTTP confirmation. See the README for migration details.
- Update Jackson to 3.3.1 with Annotations 2.23, OkHttp to 5.5.1, Commons Lang to 3.22.0, Lombok to 1.18.48 and JUnit to 6.1.3. Build with JDK 25, target Java 17 and test the packaged JAR on Java 17, 21 and 25.

v1.0
---
- Initial release

