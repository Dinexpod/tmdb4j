import app.moviso.tmdb4j.ChangeRange;
import app.moviso.tmdb4j.MovieDetailResult;
import app.moviso.tmdb4j.MovieSearch;
import app.moviso.tmdb4j.TmdbApi;
import app.moviso.tmdb4j.tools.TmdbClientOptions;
import app.moviso.tmdb4j.tools.TmdbHttpClient;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

// Only tmdb4j and its Maven dependencies are available on this classpath.
public class Consumer {
    public static void main(String[] args) throws Exception {
        new TmdbApi("local-test").getMovies();
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/movie/550", exchange -> {
            try (exchange) {
                byte[] body = "{\"id\":550}".getBytes(StandardCharsets.UTF_8);
                exchange.sendResponseHeaders(200, body.length);
                exchange.getResponseBody().write(body);
            }
        });
        server.start();
        try {
            var events = new AtomicInteger();
            var options = TmdbClientOptions.defaults().withTimeout(Duration.ofSeconds(5))
                    .withMaxConcurrentRequests(2).withListener(event -> events.incrementAndGet());
            var client = new TmdbHttpClient("local-test", options);
            String url = "http://127.0.0.1:" + server.getAddress().getPort() + "/movie/550";
            var api = new TmdbApi((ignored, body, method) -> client.readUrl(url, body, method));
            if (api.getMovies().getDetails(550, "en").getId() != 550) {
                throw new AssertionError("Maven consumer failed to read movie details");
            }
            var ids = List.of(550, 550);
            var results = api.getMovies().getDetailsBatch(ids, "uk-UA", 2);
            if (results.size() != 2 || !results.stream().allMatch(MovieDetailResult.Success.class::isInstance)) {
                throw new AssertionError("Missing movie details in a batch");
            }
            var typed = TmdbApi.withTransport((target, body, method) -> client.readResponse(url, body, method));
            try (var cursor = typed.getMovies().openDetailsBatch(ids.iterator(), "en-US", 2, Duration.ofSeconds(10))) {
                for (int id : ids) {
                    if (!cursor.hasNext() || !(cursor.next() instanceof MovieDetailResult.Success item) || item.movieId() != id) {
                        throw new AssertionError("Missing movie details in a cursor");
                    }
                }
                if (cursor.hasNext() || events.get() != 5) {
                    throw new AssertionError("Unexpected operation count");
                }
            }
            var search = MovieSearch.query("Dune").language("uk-UA").includeAdult(false).page(1).build();
            var range = new ChangeRange(LocalDate.of(2026, 1, 1), LocalDate.of(2026, 1, 7));
            var empty = new TmdbApi((target, body, method) -> "{\"page\":1,\"results\":[]}");
            empty.getSearch().searchMovie(search);
            empty.getChanges().getMovieChangesList(range, 1);
            System.out.println("Consumer passed on Java " + Runtime.version().feature());
        } finally {
            server.stop(0);
        }
    }
}
