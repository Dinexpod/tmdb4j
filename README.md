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
- Android-friendly ProGuard / R8 rules
- Maven Central publishing
- Ongoing updates for Moviso movie and TV data integrations

## Java compatibility

The library requires Java 17 or newer. CI builds the JAR with JDK 25 and runs the same test suite
against it on Java 17, 21 and 25. For local development, use JDK 25 and `./gradlew clean build`.
With all three JDKs installed, run `./gradlew clean build testJava17 testJava21 --continue`.
CI also runs a standalone Maven consumer against a local HTTP server on all three runtimes.

## Installation

Use **2.1.1** or later for Maven. The 2.1.0 POM does not pull in the OkHttp JVM classes required
by the default client. This also applies to builds that use only POM metadata.

### Gradle (Kotlin)

<details open>
<summary>Gradle (Kotlin)</summary>

```kotlin
dependencies {
    implementation("io.github.dinexpod:tmdb4j:{version}")
}
```

</details>

<details open>
<summary>Maven</summary>

```xml

<dependency>
    <groupId>io.github.dinexpod</groupId>
    <artifactId>tmdb4j</artifactId>
    <version>{version}</version>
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
MovieDb movie = tmdbMovies.getDetails(5353, "en-US", MovieAppendToResponse.values());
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

In the example below, the response was successful, but response code returned by TMDb API was not
successful due to an authentication
failure.

```java

@RequireArgumentsConstructor
public class MyClass {
    
    private final TmdbApi tmdbApi;

    public void method() {
        TmdbMovies tmdbMovies = tmdbApi.getMovies();
        
        try {
            AccountStates accountStates = tmdbMovies.getAccountStates(-1, "accountId", null);
        } catch (TmdbResponseException exception) {
            TmdbResponseCode responseCode = exception.getResponseCode();
            // handle unsuccessful TMdB response code
        } catch (TmdbException exception) {
            // handle unknown-cause exception
        }
    }
}

```

We chose to throw exceptions rather than returning `null`, so you have more control over what you do
with each failure case. E.g. with the
example above, you may want to display an error message to the user about failing authentication.

## Project Logging

This project uses [SLF4J](http://www.slf4j.org) to abstract the logging in the project. To use the
logging in your own
project you should add one of the provided [adapter bindings](http://www.slf4j.org/manual.html).

## ProGuard / R8 rules

This library provides built-in ProGuard / R8 rules for Android projects.

Model classes are located under the `app.moviso.tmdb4j.model` package and rely on
reflection-based JSON deserialization. To prevent these classes from being removed
or obfuscated during code shrinking, the required rules are automatically bundled
with the library.

No additional configuration is required for most Android projects.

## Notes & Acknowledgements

This library was developed for [Moviso](https://moviso.app) to interact with TMDb services.

Inspired by [themoviedbapi](https://github.com/c-eg/themoviedbapi).

## Versioning

TMDb4J follows semantic versioning (SemVer).

Version `1.0.0` marks the first stable release under the new package name
and artifact coordinates.
