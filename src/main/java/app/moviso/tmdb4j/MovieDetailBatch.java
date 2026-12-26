package app.moviso.tmdb4j;

import java.util.List;
import java.util.Objects;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorCompletionService;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import app.moviso.tmdb4j.model.core.responses.TmdbResponseException;
import app.moviso.tmdb4j.tools.TmdbException;
import app.moviso.tmdb4j.tools.TmdbOutcome;
import app.moviso.tmdb4j.tools.TmdbResponseCode;
import app.moviso.tmdb4j.tools.appendtoresponse.MovieAppendToResponse;

/**
 * One batch owns its admission window and key status. Neither survives into unrelated calls.
 */
final class MovieDetailBatch implements AutoCloseable {
    private static final int MAX_PARALLELISM = 256;
    private static final int MAX_SECTIONS = 20;

    private final TmdbMovies movies;
    private final String language;
    private final MovieAppendToResponse[] sections;
    private final AtomicReference<TmdbResponseCode> rejectedKey = new AtomicReference<>();
    private final ExecutorService workers;

    MovieDetailBatch(TmdbMovies movies, String language, int parallelism, MovieAppendToResponse[] sections) {
        if (parallelism < 1 || parallelism > MAX_PARALLELISM) {
            throw new IllegalArgumentException("Parallelism must be between 1 and " + MAX_PARALLELISM);
        }
        if (sections != null && sections.length > MAX_SECTIONS) {
            throw new IllegalArgumentException("Too many additional sections");
        }
        this.movies = movies;
        this.language = language;
        this.sections = sections == null ? new MovieAppendToResponse[0] : sections.clone();
        for (MovieAppendToResponse section : this.sections) {
            Objects.requireNonNull(section, "section");
        }
        workers = Executors.newVirtualThreadPerTaskExecutor();
    }

    static List<MovieDetailResult> read(TmdbMovies movies, List<Integer> movieIds, String language,
                                        int parallelism, MovieAppendToResponse[] sections) throws InterruptedException {
        checkInterrupted();
        try (var batch = new MovieDetailBatch(movies, language, parallelism, sections)) {
            List<Integer> ids = List.copyOf(movieIds);
            ids.forEach(MovieDetailBatch::validateId);

            return batch.collect(ids, parallelism);
        }
    }

    private List<MovieDetailResult> collect(List<Integer> ids, int parallelism) throws InterruptedException {
        Thread caller = Thread.currentThread();
        MovieDetailResult[] results = new MovieDetailResult[ids.size()];
        var completed = new ExecutorCompletionService<Void>(workers);
        int outstanding = 0;
        try {
            for (int i = 0; i < ids.size(); i++) {
                if (outstanding == parallelism) {
                    completed.take().get();
                    outstanding--;
                }
                checkInterrupted();
                int index = i;
                int id = ids.get(i);
                if (keyRejected()) {
                    results[index] = skipped(id);
                    continue;
                }
                completed.submit(() -> {
                    results[index] = lookup(id, caller);
                }, null);
                outstanding++;
            }
            while (outstanding > 0) {
                completed.take().get();
                outstanding--;
            }
        }
        catch (ExecutionException error) {
            checkInterrupted();
            throw propagate(error);
        }
        checkInterrupted();

        return List.of(results);
    }

    static void validateId(int id) {
        if (id <= 0) {
            throw new IllegalArgumentException("Movie IDs must be positive");
        }
    }

    static void checkInterrupted() throws InterruptedException {
        if (Thread.interrupted()) {
            throw new InterruptedException("Movie batch interrupted");
        }
    }

    static RuntimeException propagate(ExecutionException error) {
        // Per-item TMDB errors were captured by lookup. Surface programming errors to the caller.

        return switch (error.getCause()) {
            case Error fatal -> throw fatal;
            case RuntimeException failure -> failure;
            default -> new IllegalStateException(error.getCause());
        };
    }

    // A consumer may pause between next() calls. Stop pending HTTP work even if it never asks again.
    void cancelAt(long deadline) {
        workers.execute(() -> {
            try {
                TimeUnit.NANOSECONDS.sleep(deadline - System.nanoTime());
                workers.shutdownNow();
            }
            catch (InterruptedException closed) {
                Thread.currentThread().interrupt();
            }
        });
    }

    Future<MovieDetailResult> submit(int id) {
        validateId(id);
        Thread caller = Thread.currentThread();

        return workers.submit(() -> lookup(id, caller));
    }

    boolean keyRejected() {

        return rejectedKey.get() != null;
    }

    private MovieDetailResult skipped(int id) {
        var code = rejectedKey.get();
        var error = new TmdbResponseException("Skipped after API key rejection: " + code.name(), code, TmdbOutcome.REJECTED, 0, 0, null);

        return new MovieDetailResult.Failure(id, error);
    }

    private MovieDetailResult lookup(int id, Thread caller) {
        if (caller.isInterrupted() || workers.isShutdown()) {
            throw new CancellationException("Movie batch cancelled");
        }
        if (keyRejected()) {

            return skipped(id);
        }
        try {
            var movie = movies.getDetails(id, language, sections);

            return new MovieDetailResult.Success(id, movie);
        }
        catch (TmdbException error) {
            if (error instanceof TmdbResponseException response) {
                var code = response.getResponseCode();
                if (code == TmdbResponseCode.INVALID_API_KEY || code == TmdbResponseCode.SUSPENDED_API_KEY) {
                    rejectedKey.compareAndSet(null, code);
                }
            }

            return new MovieDetailResult.Failure(id, error);
        }
    }

    @Override
    public void close() {
        workers.shutdownNow();
        workers.close();
    }
}
