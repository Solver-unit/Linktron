package Test;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;

public class ImporterTest {
    private static String enc(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }

    public static void main(String[] args) throws Exception {
        String apiKey = System.getenv("LASTFM_API_KEY");
        String username = System.getenv("LASTFM_USERNAME");

        String dbUrl = System.getenv("MYSQL_URL"); // e.g. jdbc:mysql://localhost:3306/music
        String dbUser = System.getenv("MYSQL_USER");
        String dbPassword = System.getenv("MYSQL_PASSWORD");

        if (apiKey == null || username == null) {
            throw new IllegalStateException("Set LASTFM_API_KEY and LASTFM_USERNAME");
        }

        String url = "https://ws.audioscrobbler.com/2.0/"
                + "?method=user.getRecentTracks"
                + "&user=" + enc(username)
                + "&api_key=" + enc(apiKey)
                + "&format=json"
                + "&limit=200"
                + "&page=1";

        HttpClient client = HttpClient.newHttpClient();
        HttpRequest request = HttpRequest.newBuilder(URI.create(url)).GET().build();
        HttpResponse<String> response =
                client.send(request, HttpResponse.BodyHandlers.ofString());

        if (response.statusCode() != 200) {
            throw new RuntimeException("Last.fm returned HTTP " + response.statusCode()
                    + ": " + response.body());
        }

        ObjectMapper mapper = new ObjectMapper();
        JsonNode root = mapper.readTree(response.body());

        if (root.has("error")) {
            throw new RuntimeException("Last.fm API error: " + root.get("message").asText());
        }

        JsonNode tracks = root.path("recenttracks").path("track");
        if (!tracks.isArray()) {
            throw new RuntimeException("Unexpected response: recenttracks.track was not an array");
        }

        String insertSql = """
            INSERT IGNORE INTO scrobbles (artist, track, album, played_at, track_url)
            VALUES (?, ?, ?, ?, ?)
            """;

        try (Connection db = DriverManager.getConnection(dbUrl, dbUser, dbPassword);
             PreparedStatement stmt = db.prepareStatement(insertSql)) {

            for (JsonNode item : tracks) {
                // Skip the currently playing track; it has no completed scrobble timestamp.
                if ("true".equals(item.path("@attr").path("nowplaying").asText())) {
                    continue;
                }

                String artist = item.path("artist").path("#text").asText();
                String track = item.path("name").asText();
                String album = item.path("album").path("#text").asText(null);
                String trackUrl = item.path("url").asText(null);
                long playedAt = item.path("date").path("uts").asLong(0);

                if (artist.isBlank() || track.isBlank() || playedAt == 0) {
                    continue;
                }

                stmt.setString(1, artist);
                stmt.setString(2, track);
                stmt.setString(3, album);
                stmt.setLong(4, playedAt);
                stmt.setString(5, trackUrl);
                stmt.addBatch();
            }

            stmt.executeBatch();
        }

        System.out.println("Import complete.");
    }
}
