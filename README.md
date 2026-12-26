# TMDb4J (The Movie Database API)

[![Maven Central](https://img.shields.io/maven-central/v/io.github.dinexpod/tmdb4j.svg?label=Maven%20Central)](https://search.maven.org/artifact/io.github.dinexpod/tmdb4j)
[![BSD 2 License](http://img.shields.io/badge/license-BSD_2_Clause-green.svg)](https://opensource.org/licenses/BSD-2-Clause)

This library provides a Java-wrapper around
the [JSON API](https://developer.themoviedb.org/docs/getting-started) provided by
[TMDb](https://www.themoviedb.org/), which is an open database for Movie and TV content.

The wrapper implements most, if not all, of the JSON API. However, because the API is subject to
constantly change, new functionality may
not be implemented, or current functionality may break. Please point this out by submitting an
issue, or even better, just send us a pull
request!

It's available via [Maven Central](https://central.sonatype.com/artifact/io.github.dinexpod/tmdb4j). Just add it as dependency to your project.

## Why this fork exists

This project started from `c-eg/themoviedbapi`, but has been significantly updated and maintained for Moviso production needs.

Key changes include:
- New package name and Maven coordinates: `io.github.dinexpod:tmdb4j`
- Updated API structure under `app.moviso.tmdb4j`
- Extended TMDb API coverage
- Improved exception handling
- Packaged shrinker rules for model classes
- Maven Central publishing
- Ongoing updates for Moviso movie and TV data integrations

## Java compatibility

tmdb4j 3.0.0 requires Java 25. Build it with JDK 25 using
`./gradlew clean build generatePomFileForMavenJavaPublication`. Run
`bash ci/maven-consumer/check.sh` to exercise the packaged JAR and its Maven dependencies.
For Java 17 and 21, use **2.1.2**. Android compatibility has not been verified for 3.x.

## Installation

Use **2.1.1** or later for Maven. The 2.1.0 POM does not pull in the OkHttp JVM classes required
by the default client. This also applies to builds that use only POM metadata.

### Gradle (Kotlin)

<details open>
<summary>Gradle (Kotlin)</summary>

```kotlin
dependencies {
    implementation("io.github.dinexpod:tmdb4j:3.0.0")
}
```

</details>

<details open>
<summary>Maven</summary>

```xml

<dependency>
    <groupId>io.github.dinexpod</groupId>
    <artifactId>tmdb4j</artifactId>
    <version>3.0.0</version>
</dependency>
```

</details>

## Usage

To register for a TMDb API key, click the [TMDb API link](https://www.themoviedb.org/settings/api)
from within your account settings page.
There are two types of API keys currently provided by TMDb, please ensure you are using the
`API Read Access Token` key.

With this you can instantiate `app.moviso.tmdb4j.TmdbApi`, which has getters for all subcategories
of the API, e.g.

```java
TmdbApi tmdbApi = new TmdbApi("<apikey>");
```

### Examples

#### Get movie details

```java
TmdbMovies tmdbMovies = tmdbApi.getMovies();
MovieDb movie = tmdbMovies.getDetails(5353, "en-US");
```

#### Append to response

Some of the API methods support appending additional requests to the response. This concept is part
of the underlying
[TMDb API - Append To Response](https://developer.themoviedb.org/docs/append-to-response), our
wrapper just mimics the scheme.

If you try to call the getter for a model that has fields for appendable responses, without
providing the append to response parameter to
the function, it will return  `null`.

```java
TmdbMovies tmdbMovies = tmdbApi.getMovies();

MovieDb movie = tmdbMovies.getDetails(5353, "en-US");
Images images = movie.getImages();  // this will be null

MovieDb movie = tmdbMovies.getDetails(5353, "en-US", MovieAppendToResponse.IMAGES);
Images images = movie.getImages();  // this will NOT be null
```

You can also append multiple responses to the same request by providing multiple append to response
values.

```java
TmdbMovies tmdbMovies = tmdbApi.getMovies();

MovieDb movie = tmdbMovies.getDetails(5353, "en-US", MovieAppendToResponse.IMAGES, MovieAppendToResponse.VIDEOS);
MovieDb allSections = tmdbMovies.getDetails(5353, "en-US", MovieAppendToResponse.values());
```

To find all methods that use append to response, see the
`app.moviso.tmdb4j.tools.appendtoresponse.AppendToResponse` interface
implementations.

#### Get localized images with details (2.1.0)

```java
MovieDb movie = tmdbApi.getMovies().getDetailsWithImages(
        550, "uk-UA", new String[]{"uk", "en", "null"}, MovieAppendToResponse.CREDITS);
Images images = movie.getImages();
```

The string `"null"` includes artwork without an assigned language. The method appends images automatically.
The same option is available for series, seasons and episodes. Existing `getDetails` calls keep their signatures.

### Upgrading to 3.0.0

Run both the build and the application on **Java 25**. Existing single-resource calls, model
getters, and `TmdbUrlReader` integrations are retained. Applications using SLF4J or Apache
Commons Lang directly should declare their own dependencies. The built-in client uses OkHttp 5
and Jackson 3. No preview features are needed.

#### Set a shared request budget

Reuse one client across threads and endpoints. The following example lowers the defaults for a
small background job. Import `TmdbClientOptions` from `app.moviso.tmdb4j.tools` and `Duration`
from `java.time`.

```java
var options = TmdbClientOptions.defaults()
        .withTimeout(Duration.ofSeconds(15))
        .withMaxConcurrentRequests(4)
        .withRequestsPerSecond(10)
        .withMaxAttempts(2)
        .withListener(event -> System.out.println(event));
var api = new TmdbApi(System.getenv("TMDB_READ_TOKEN"), options);
```

The defaults are eight concurrent attempts, 30 starts per second, at most three attempts on
safe reads and 60 seconds per HTTP operation. These are local limits. A separate client or
process has its own budget. All attempts, including retries, go through the same gate. A 429
pauses new starts on that client. A wait above 30 seconds or beyond the remaining budget
returns control to the caller. There is no automatic replay of writes, guest session creation
or request token creation. Check remote state before retrying an ambiguous write.

The timeout covers admission, HTTP, body validation and retry delays. DTO mapping and the
listener run outside this budget. The listener receives a low-cardinality operation group,
method, outcome, status, attempts and duration. It runs on the calling thread. Keep it fast
and thread-safe. Request parameters, response bodies and tokens are excluded from these events.

The default response size limit is 16 MiB, applied separately to the encoded and decoded body.
Adjust it with `withMaxResponseBytes` for large responses. Allow enough memory for concurrent
responses, JSON strings, and mapped models. HTTP/1.x responses require a clear length or complete
chunked framing. Malformed UTF-8, truncated gzip, trailing data and fractional values for
integer fields are rejected. Check your fixtures and custom providers before upgrading.
Movie, series and person credit lookups also require a matching parent ID.

#### Protect stored translations and episodes

Standalone translations for a movie, person, series or collection must identify the requested
entity. Seasons and episodes have independent IDs. Their translation endpoints check the
positive resource ID and any supplied parent coordinates. When the caller knows the season
or episode ID, compare it with the returned ID before saving. Appended translations may
omit their own ID. A supplied ID must match the detail object. A requested section must
be present, with one data object per distinct language and country pair.

Person details require a name. Season details require an episode list with distinct episode
numbers and IDs. Empty lists can be legitimate. A single reply cannot establish whether an
existing translation or episode has actually been removed.

For replacement imports, compare the candidate with a separate, trusted snapshot **before**
writing. Use the same language and requested sections across reads.

```java
var current = api.getPeople().getTranslations(personId);
TmdbSnapshotGuard.requirePersonTranslations(previousTranslations, current);

var season = api.getTvSeasons().getDetails(seriesId, seasonNumber, "uk-UA");
TmdbSnapshotGuard.requireSeasonEpisodes(previousSeason, season);
```

Use `requirePersonDetails(previous, current)` to also check the profile biography and any
previously appended translations. Each guard throws `TmdbResponseException` with outcome
`INCOMPLETE` and no TMDB error code on an unsafe replacement. Keep the previous data and
verify the change separately, including possible renumbering. The guards have no database
access, store no history and issue no further requests. They accept additions, reordering
and edits to nonempty text. They cannot certify that a first snapshot is exhaustive.

#### Read multiple movies

```java
var ids = List.of(550, 603, 550);
var movies = api.getMovies();
var results = movies.getDetailsBatch(ids, "uk-UA", 4, MovieAppendToResponse.CREDITS);
for (var result : results) {
    switch (result) {
        case MovieDetailResult.Success item -> System.out.println(item.movie().getTitle());
        case MovieDetailResult.Failure item -> System.out.println(item.movieId() + " unavailable");
    }
}
```

The list preserves order and duplicates. Each position receives a success or a checked failure.
The batch uses virtual threads, with a window of 1–256 entries. On TMDB code 7 or 10 it stops
scheduling new requests and reports skipped entries with zero attempts. Other batches are
independent. Propagate `InterruptedException` or restore the interrupt flag after handling it.

For a large source, use a cursor with a total deadline and a bounded window. It keeps at most
one window of undelivered positions. The deadline starts when the cursor opens and includes
pauses between reads. It can throw `TimeoutException` or `InterruptedException`.

```java
try (var cursor = movies.openDetailsBatch(ids.iterator(), "uk-UA", 4,
        Duration.ofSeconds(45), MovieAppendToResponse.CREDITS)) {
    while (cursor.hasNext()) {
        var result = cursor.next();
        System.out.println(result.movieId());
    }
}
```

Use the cursor from one thread with a nonblocking iterator. After a key rejection the cursor
drains positions already taken and leaves the rest unread. Closing early cancels outstanding
reads. Custom readers must honor interruption and support concurrent calls.

#### Search and change windows

```java
var filters = MovieSearch.query("Dune").includeAdult(false).language("uk-UA")
        .region("UA").page(1).build();
var matches = api.getSearch().searchMovie(filters);
var week = new ChangeRange(LocalDate.of(2026, 1, 1), LocalDate.of(2026, 1, 7));
var changes = api.getChanges().getMovieChangesList(week, 1);
```

Either date may be omitted. When both are supplied, the end must be within 14 days of the start.
The original positional and string overloads remain available.

#### Handle uncertain data

`TmdbResponseException` exposes `getOutcome()`, `getResponseCode()`, `getHttpStatus()`,
`getAttempts()` and `getRetryAfter()`. Unknown HTTP status and attempt count are zero.
Only a complete first-attempt HTTP 404 with matching TMDB code 34 confirms a missing resource
in the built-in client. Keep existing data on any ambiguous response, including a 404 after
a failed attempt. The library never deletes local data.

For a custom HTTP engine use `TmdbApi.withTransport(transport)`. Return a `TmdbHttpResponse`
with the real status, decoded body, verified completeness, attempt count and any retry delay.
The custom engine owns retries, limits and cancellation. Existing string-only readers cannot
confirm resource absence from JSON alone. A trusted reader can throw a verified typed exception
as described below. See [the standalone consumer](ci/maven-consumer/Consumer.java) for an
executable example with a loopback server.

### Upgrading to 2.1.2

Detail lookups now reject a missing or mismatched ID. Seasons and episodes have their own IDs,
so the library checks the requested numbers and, when returned, the parent `show_id`.
Custom readers and test fixtures must return the requested resource. A mismatched response is
an error and provides no evidence that the requested resource was deleted.

For HTTP/1.x, the built-in client requires an unambiguous content length or complete chunked
transfer before it can confirm a not-found response. An exception with no response code
must never be used as a deletion signal.

For seasons listed in series details, `TvSeason.getVoteAverageExact()` returns a nullable
`Double` (for example, `8.3`). The existing `getVoteAverage()` still returns an `Integer`
(`8` in this example). Old Java caches contain only the integer. Refresh the data from TMDB
to recover the fractional part. JSON still uses the single field `vote_average`.

The authentication models omit secrets from `toString()`. Their JSON still contains credentials
for use with the API. Do not log serialized authentication responses.

### Upgrading to 2.1.0

The built-in client makes at most three attempts per GET, including at most one retry after a failed read.
It respects `Retry-After` and stops if the requested wait exceeds 30 seconds. POST, DELETE and the GET requests
that create guest sessions and request tokens are never retried automatically. If a write times out, check the remote state before trying again.

A custom `TmdbUrlReader` owns its own retry policy. The mapper calls it once. For a verified not-found
response, validate HTTP 404 and the complete matching TMDB error document in the reader, then throw
a typed exception such as `new TmdbResponseException(TmdbResponseCode.RESOURCE_NOT_FOUND)`.
Returning a JSON string with status code 6, 34 or 37 alone produces an exception without a response
code. The built-in client also withholds those codes after any failed attempt. Keep the existing record
on an ambiguous response and check again in a later refresh.

Newly typed properties move from `getNewItems()` to model getters. See [release notes](NEWS.md) for the list.
Refresh cached Java objects to populate the new fields when upgrading from 2.0.3.
If your project pins Jackson versions, verify its resolved runtime dependencies against the updated versions.

### Exception Handling

Every API method can throw a `app.moviso.tmdb4j.tools.TmdbException` if the request fails for any
reason. You should catch this
exception and handle it appropriately.

Some exceptions are caused because the response status provided by the TMDb API is not successful.
To see more details, see the
`app.moviso.tmdb4j.tools.TmdbResponseCode`
and [TMDb Errors](https://developer.themoviedb.org/docs/errors).

Catch `TmdbResponseException` before its base class `TmdbException`. Avoid logging request
URLs, serialized models, authentication responses or exceptions from an untrusted reader.

```java
try {
    var movie = tmdbApi.getMovies().getDetails(550, "en-US");
    System.out.println(movie.getTitle());
} catch (TmdbResponseException failure) {
    System.err.println(failure.getOutcome());
} catch (TmdbException failure) {
    System.err.println("Unable to map the response");
}
```

## ProGuard / R8 rules

The JAR contains shrinker rules for reflection-based model deserialization.
Verify the target runtime and toolchain before using this Java 25 build on Android.

## Notes & Acknowledgements

This library was developed for [Moviso](https://moviso.app) to interact with TMDb services.

Inspired by [themoviedbapi](https://github.com/c-eg/themoviedbapi).

## Versioning

TMDb4J follows semantic versioning (SemVer).

Version `1.0.0` marks the first stable release under the new package name
and artifact coordinates.
