import app.moviso.tmdb4j.TmdbApi;
import app.moviso.tmdb4j.tools.TmdbHttpClient;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;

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
            var client = new TmdbHttpClient("local-test");
            String url = "http://127.0.0.1:" + server.getAddress().getPort() + "/movie/550";
            var api = new TmdbApi((ignored, body, method) -> client.readUrl(url, body, method));
            if (api.getMovies().getDetails(550, "en").getId() != 550) {
                throw new AssertionError("Maven consumer failed to read movie details");
            }
            System.out.println("Maven consumer passed on Java " + Runtime.version().feature());
        } finally {
            server.stop(0);
        }
    }
}
