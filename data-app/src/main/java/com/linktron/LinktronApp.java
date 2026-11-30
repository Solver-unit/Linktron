package com.linktron;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.awt.Desktop;
import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.sql.SQLException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Scanner;
import java.util.Set;
import java.util.stream.Collectors;

public class LinktronApp {
    private static final int TRACK_LIMIT = 50;
    private static final int ARTISTS_FOR_TAGS = 8;

    public static void main(String[] args) {
        try {
            Config config = Config.fromEnvironment();
            Database database = new Database(config.dbUrl, config.dbUser, config.dbPassword);
            database.initialize();

            LastFmClient api = new LastFmClient(config.lastFmApiKey);
            ConsoleApp app = new ConsoleApp(api, database);

            app.run();
        } catch (Exception e) {
            System.err.println("Linktron could not start: " + e.getMessage());
            System.err.println("Check your environment variables and MySQL connection.");
        }
    }

    // ---------- Configuration ----------

    private record Config(
            String lastFmApiKey,
            String dbUrl,
            String dbUser,
            String dbPassword) {

        static Config fromEnvironment() {
            return new Config(
                    requiredEnv("LASTFM_API_KEY"),
                    requiredEnv("DB_URL"),
                    requiredEnv("DB_USER"),
                    requiredEnv("DB_PASSWORD"));
        }

        private static String requiredEnv(String name) {
            String value = System.getenv(name);
            if (value == null || value.isBlank()) {
                throw new IllegalStateException("Missing environment variable: " + name);
            }
            return value;
        }
    }

    // ---------- Data models ----------

    private static final class Track {
        final String artist;
        final String name;
        long playCount;
        boolean inTopChart;
        boolean loved;

        Track(String artist, String name, long playCount, boolean inTopChart, boolean loved) {
            this.artist = artist;
            this.name = name;
            this.playCount = playCount;
            this.inTopChart = inTopChart;
            this.loved = loved;
        }

        String key() {
            return normalize(artist) + "\u001f" + normalize(name);
        }

        String display() {
            return artist + " — " + name;
        }
    }

    private static final class Profile {
        final String username;
        final Map<String, Track> tracks = new LinkedHashMap<>();
        final Map<String, Double> tags = new LinkedHashMap<>();

        Profile(String username) {
            this.username = username;
        }

        void addTrack(Track track) {
            String key = track.key();
            Track existing = tracks.get(key);

            if (existing == null) {
                tracks.put(key, track);
            } else {
                existing.playCount = Math.max(existing.playCount, track.playCount);
                existing.inTopChart |= track.inTopChart;
                existing.loved |= track.loved;
            }
        }

        List<Track> topTracks() {
            return tracks.values().stream()
                    .filter(t -> t.inTopChart)
                    .sorted(Comparator.comparingLong((Track t) -> t.playCount).reversed())
                    .toList();
        }

        List<Track> lovedTracks() {
            return tracks.values().stream()
                    .filter(t -> t.loved)
                    .sorted(Comparator.comparing(Track::display, String.CASE_INSENSITIVE_ORDER))
                    .toList();
        }

        Set<String> topTrackKeys() {
            return topTracks().stream().map(Track::key).collect(Collectors.toSet());
        }
    }

    // ---------- Last.fm API client ----------

    private static final class LastFmClient {
        private static final String ENDPOINT = "https://ws.audioscrobbler.com/2.0/";
        private final String apiKey;
        private final HttpClient http = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(15))
                .build();
        private final ObjectMapper mapper = new ObjectMapper();
        private long lastRequestAt = 0;

        LastFmClient(String apiKey) {
            this.apiKey = apiKey;
        }

        Profile fetchProfile(String username) throws Exception {
            Profile profile = new Profile(username);

            JsonNode topResponse = request(Map.of(
                    "method", "user.getTopTracks",
                    "user", username,
                    "period", "overall",
                    "limit", String.valueOf(TRACK_LIMIT),
                    "page", "1"));

            JsonNode topTracks = topResponse.path("toptracks").path("track");
            for (JsonNode node : asList(topTracks)) {
                String artist = node.path("artist").path("name").asText("");
                String name = node.path("name").asText("");
                long plays = node.path("playcount").asLong(0);

                if (!artist.isBlank() && !name.isBlank()) {
                    profile.addTrack(new Track(artist, name, plays, true, false));
                }
            }

            JsonNode lovedResponse = request(Map.of(
                    "method", "user.getLovedTracks",
                    "user", username,
                    "limit", String.valueOf(TRACK_LIMIT),
                    "page", "1"));

            JsonNode lovedTracks = lovedResponse.path("lovedtracks").path("track");
            for (JsonNode node : asList(lovedTracks)) {
                String artist = node.path("artist").path("name").asText("");
                String name = node.path("name").asText("");

                if (!artist.isBlank() && !name.isBlank()) {
                    profile.addTrack(new Track(artist, name, 0, false, true));
                }
            }

            fetchArtistTags(profile);
            return profile;
        }

        private void fetchArtistTags(Profile profile) throws Exception {
            Set<String> artists = profile.topTracks().stream()
                    .map(t -> t.artist)
                    .filter(s -> !s.isBlank())
                    .limit(ARTISTS_FOR_TAGS)
                    .collect(Collectors.toCollection(LinkedHashSet::new));

            for (String artist : artists) {
                JsonNode response = request(Map.of(
                        "method", "artist.getTopTags",
                        "artist", artist,
                        "autocorrect", "1"));

                JsonNode tagNodes = response.path("toptags").path("tag");
                for (JsonNode tagNode : asList(tagNodes)) {
                    String tag = tagNode.path("name").asText("").trim();
                    if (!tag.isBlank()) {
                        String key = normalize(tag);
                        double weight = Math.max(1, tagNode.path("count").asDouble(1));
                        profile.tags.merge(key, weight, Double::sum);
                    }
                }
            }
        }

        private JsonNode request(Map<String, String> parameters) throws Exception {
            // Be conservative with request frequency.
            long wait = 1000 - (System.currentTimeMillis() - lastRequestAt);
            if (wait > 0) {
                Thread.sleep(wait);
            }

            Map<String, String> all = new LinkedHashMap<>(parameters);
            all.put("api_key", apiKey);
            all.put("format", "json");

            String query = all.entrySet().stream()
                    .map(e -> encode(e.getKey()) + "=" + encode(e.getValue()))
                    .collect(Collectors.joining("&"));

            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(ENDPOINT + "?" + query))
                    .timeout(Duration.ofSeconds(30))
                    .header("User-Agent", "Linktron/1.0")
                    .GET()
                    .build();

            lastRequestAt = System.currentTimeMillis();
            HttpResponse<String> response =
                    http.send(request, HttpResponse.BodyHandlers.ofString());

            if (response.statusCode() >= 400) {
                throw new IOException("Last.fm returned HTTP " + response.statusCode());
            }

            JsonNode json = mapper.readTree(response.body());
            if (json.has("error")) {
                throw new IOException("Last.fm API error: " + json.path("message").asText());
            }
            return json;
        }

        private static String encode(String value) {
            return URLEncoder.encode(value, StandardCharsets.UTF_8);
        }

        private static List<JsonNode> asList(JsonNode node) {
            List<JsonNode> result = new ArrayList<>();
            if (node == null || node.isMissingNode() || node.isNull()) {
                return result;
            }
            if (node.isArray()) {
                node.forEach(result::add);
            } else {
                result.add(node);
            }
            return result;
        }
    }

    // ---------- MySQL repository ----------

    private static final class Database {
        private final String url;
        private final String user;
        private final String password;

        Database(String url, String user, String password) {
            this.url = url;
            this.user = user;
            this.password = password;
        }

        private Connection connect() throws SQLException {
            return DriverManager.getConnection(url, user, password);
        }

        void initialize() throws SQLException {
            try (Connection c = connect(); Statement s = c.createStatement()) {
                s.execute("""
                    CREATE TABLE IF NOT EXISTS linktron_users (
                        id BIGINT PRIMARY KEY AUTO_INCREMENT,
                        username VARCHAR(100) NOT NULL UNIQUE,
                        fetched_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
                            ON UPDATE CURRENT_TIMESTAMP
                    ) ENGINE=InnoDB
                    """);

                s.execute("""
                    CREATE TABLE IF NOT EXISTS user_tracks (
                        user_id BIGINT NOT NULL,
                        artist VARCHAR(255) NOT NULL,
                        track_name VARCHAR(255) NOT NULL,
                        play_count BIGINT NOT NULL DEFAULT 0,
                        in_top_chart BOOLEAN NOT NULL DEFAULT FALSE,
                        loved BOOLEAN NOT NULL DEFAULT FALSE,
                        PRIMARY KEY (user_id, artist, track_name),
                        FOREIGN KEY (user_id) REFERENCES linktron_users(id)
                            ON DELETE CASCADE
                    ) ENGINE=InnoDB
                    """);

                s.execute("""
                    CREATE TABLE IF NOT EXISTS user_tags (
                        user_id BIGINT NOT NULL,
                        tag_name VARCHAR(191) NOT NULL,
                        weight DOUBLE NOT NULL DEFAULT 1,
                        PRIMARY KEY (user_id, tag_name),
                        FOREIGN KEY (user_id) REFERENCES linktron_users(id)
                            ON DELETE CASCADE
                    ) ENGINE=InnoDB
                    """);
            }
        }

        void saveProfile(Profile profile) throws SQLException {
            try (Connection c = connect()) {
                c.setAutoCommit(false);
                try {
                    try (PreparedStatement ps = c.prepareStatement("""
                            INSERT INTO linktron_users(username)
                            VALUES (?)
                            ON DUPLICATE KEY UPDATE fetched_at = CURRENT_TIMESTAMP
                            """)) {
                        ps.setString(1, profile.username);
                        ps.executeUpdate();
                    }

                    long userId;
                    try (PreparedStatement ps = c.prepareStatement(
                            "SELECT id FROM linktron_users WHERE username = ?")) {
                        ps.setString(1, profile.username);
                        try (ResultSet rs = ps.executeQuery()) {
                            if (!rs.next()) {
                                throw new SQLException("Could not find saved user.");
                            }
                            userId = rs.getLong("id");
                        }
                    }

                    try (PreparedStatement ps = c.prepareStatement(
                            "DELETE FROM user_tracks WHERE user_id = ?")) {
                        ps.setLong(1, userId);
                        ps.executeUpdate();
                    }
                    try (PreparedStatement ps = c.prepareStatement(
                            "DELETE FROM user_tags WHERE user_id = ?")) {
                        ps.setLong(1, userId);
                        ps.executeUpdate();
                    }

                    try (PreparedStatement ps = c.prepareStatement("""
                            INSERT INTO user_tracks
                                (user_id, artist, track_name, play_count, in_top_chart, loved)
                            VALUES (?, ?, ?, ?, ?, ?)
                            """)) {
                        for (Track track : profile.tracks.values()) {
                            ps.setLong(1, userId);
                            ps.setString(2, track.artist);
                            ps.setString(3, track.name);
                            ps.setLong(4, track.playCount);
                            ps.setBoolean(5, track.inTopChart);
                            ps.setBoolean(6, track.loved);
                            ps.addBatch();
                        }
                        ps.executeBatch();
                    }

                    try (PreparedStatement ps = c.prepareStatement("""
                            INSERT INTO user_tags(user_id, tag_name, weight)
                            VALUES (?, ?, ?)
                            """)) {
                        for (Map.Entry<String, Double> tag : profile.tags.entrySet()) {
                            ps.setLong(1, userId);
                            ps.setString(2, tag.getKey());
                            ps.setDouble(3, tag.getValue());
                            ps.addBatch();
                        }
                        ps.executeBatch();
                    }

                    c.commit();
                } catch (Exception e) {
                    c.rollback();
                    if (e instanceof SQLException sqlException) {
                        throw sqlException;
                    }
                    throw new SQLException("Could not save profile.", e);
                } finally {
                    c.setAutoCommit(true);
                }
            }
        }

        Profile loadProfile(String username) throws SQLException {
            try (Connection c = connect()) {
                long userId;
                try (PreparedStatement ps = c.prepareStatement(
                        "SELECT id, username FROM linktron_users WHERE username = ?")) {
                    ps.setString(1, username);
                    try (ResultSet rs = ps.executeQuery()) {
                        if (!rs.next()) {
                            return null;
                        }
                        userId = rs.getLong("id");
                        username = rs.getString("username");
                    }
                }

                Profile profile = new Profile(username);

                try (PreparedStatement ps = c.prepareStatement("""
                        SELECT artist, track_name, play_count, in_top_chart, loved
                        FROM user_tracks WHERE user_id = ?
                        """)) {
                    ps.setLong(1, userId);
                    try (ResultSet rs = ps.executeQuery()) {
                        while (rs.next()) {
                            profile.addTrack(new Track(
                                    rs.getString("artist"),
                                    rs.getString("track_name"),
                                    rs.getLong("play_count"),
                                    rs.getBoolean("in_top_chart"),
                                    rs.getBoolean("loved")));
                        }
                    }
                }

                try (PreparedStatement ps = c.prepareStatement("""
                        SELECT tag_name, weight FROM user_tags WHERE user_id = ?
                        """)) {
                    ps.setLong(1, userId);
                    try (ResultSet rs = ps.executeQuery()) {
                        while (rs.next()) {
                            profile.tags.put(
                                    rs.getString("tag_name"),
                                    rs.getDouble("weight"));
                        }
                    }
                }

                return profile;
            }
        }

        List<String> listUsers() throws SQLException {
            List<String> users = new ArrayList<>();
            try (Connection c = connect();
                 PreparedStatement ps = c.prepareStatement(
                         "SELECT username FROM linktron_users ORDER BY username");
                 ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    users.add(rs.getString("username"));
                }
            }
            return users;
        }
    }

    // ---------- Comparison ----------

    private record Comparison(
            Profile first,
            Profile second,
            double tagOverlap,
            double trackOverlap,
            double combinedScore,
            List<String> sharedTracks,
            List<Track> firstLeastPlayed,
            List<Track> secondLeastPlayed,
            List<Track> compatibleSongs) {
    }

    private static final class ComparisonService {
        Comparison compare(Profile a, Profile b) {
            Set<String> tagA = a.tags.keySet();
            Set<String> tagB = b.tags.keySet();

            double tagScore = jaccard(tagA, tagB);
            Set<String> tracksA = a.topTrackKeys();
            Set<String> tracksB = b.topTrackKeys();
            double trackScore = jaccard(tracksA, tracksB);

            double combined = tagA.isEmpty()
                    ? trackScore
                    : (tagScore + trackScore) / 2.0;

            List<String> shared = a.topTracks().stream()
                    .filter(t -> tracksB.contains(t.key()))
                    .map(Track::display)
                    .distinct()
                    .toList();

            List<Track> leastA = leastPlayed(a);
            List<Track> leastB = leastPlayed(b);
            List<Track> compatible = compatible(a, b);

            return new Comparison(
                    a, b, tagScore, trackScore, combined,
                    shared, leastA, leastB, compatible);
        }

        private static List<Track> leastPlayed(Profile profile) {
            return profile.topTracks().stream()
                    .sorted(Comparator.comparingLong(t -> t.playCount))
                    .limit(10)
                    .toList();
        }

        private static List<Track> compatible(Profile a, Profile b) {
            Map<String, Track> candidates = new LinkedHashMap<>();
            Set<String> keysA = a.topTrackKeys();
            Set<String> keysB = b.topTrackKeys();

            // Exact shared tracks are strongest matches.
            for (Track t : a.topTracks()) {
                if (keysB.contains(t.key())) {
                    candidates.put(t.key(), t);
                }
            }

            // Weaker proxy: one user's top tracks by an artist the other listens to.
            Set<String> artistsA = a.topTracks().stream()
                    .map(t -> normalize(t.artist)).collect(Collectors.toSet());
            Set<String> artistsB = b.topTracks().stream()
                    .map(t -> normalize(t.artist)).collect(Collectors.toSet());

            for (Track t : a.topTracks()) {
                if (artistsB.contains(normalize(t.artist))) {
                    candidates.putIfAbsent(t.key(), t);
                }
            }
            for (Track t : b.topTracks()) {
                if (artistsA.contains(normalize(t.artist))) {
                    candidates.putIfAbsent(t.key(), t);
                }
            }

            return candidates.values().stream().limit(3).toList();
        }

        private static double jaccard(Set<String> a, Set<String> b) {
            if (a.isEmpty() && b.isEmpty()) {
                return 0;
            }
            Set<String> intersection = new LinkedHashSet<>(a);
            intersection.retainAll(b);
            Set<String> union = new LinkedHashSet<>(a);
            union.addAll(b);
            return union.isEmpty() ? 0 : (double) intersection.size() / union.size();
        }
    }

    // ---------- HTML chart report ----------

    private static final class HtmlReportWriter {
        private final ObjectMapper mapper = new ObjectMapper();

        Path write(Comparison c) throws IOException {
            Path dir = Path.of("reports");
            Files.createDirectories(dir);

            String filename = "linktron-" + safeFilename(c.first.username)
                    + "-vs-" + safeFilename(c.second.username) + ".html";
            Path file = dir.resolve(filename);

            List<List<Object>> tagRows = new ArrayList<>();
            tagRows.add(List.of("Tag", c.first.username, c.second.username));

            Set<String> allTags = new LinkedHashSet<>();
            allTags.addAll(topTagNames(c.first));
            allTags.addAll(topTagNames(c.second));

            for (String tag : allTags) {
                tagRows.add(List.of(
                        tag,
                        percentTag(c.first, tag),
                        percentTag(c.second, tag)));
            }

            List<List<Object>> scoreRows = List.of(
                    List.of("Measure", "Overlap %"),
                    List.of("Taste tags", percent(c.tagOverlap)),
                    List.of("Top tracks", percent(c.trackOverlap)),
                    List.of("Combined estimate", percent(c.combinedScore)));

            String chartData = mapper.writeValueAsString(Map.of(
                    "tagRows", tagRows,
                    "scoreRows", scoreRows));

            // Prevent API text from ending the embedded script element.
            chartData = chartData.replace("<", "\\u003c");

            String html = """
                    <!doctype html>
                    <html lang="en">
                    <head>
                      <meta charset="utf-8">
                      <meta name="viewport" content="width=device-width, initial-scale=1">
                      <title>Linktron comparison</title>
                      <script src="https://www.gstatic.com/charts/loader.js"></script>
                      <style>
                        body { font: 16px system-ui, sans-serif; max-width: 1100px;
                               margin: 2rem auto; padding: 0 1rem; color: #202124; }
                        .chart { min-height: 360px; margin: 1rem 0 2rem; }
                        li { margin: .35rem 0; }
                        .note { color: #555; }
                      </style>
                    </head>
                    <body>
                      <h1>Linktron: __A__ vs __B__</h1>
                      <p class="note">The percentage is an overlap estimate based on the
                      fetched top tracks and artist tags. It is not a prediction of whether
                      either person will like a song.</p>

                      <h2>Tag comparison</h2>
                      <div id="tagChart" class="chart"></div>

                      <h2>Overlap scores</h2>
                      <div id="scoreChart" class="chart"></div>

                      <h2>Shared top tracks</h2>
                      __SHARED__

                      <h2>Loved tracks</h2>
                      <h3>__A__</h3> __LOVED_A__
                      <h3>__B__</h3> __LOVED_B__

                      <h2>Least played in the fetched top-track sample</h2>
                      <h3>__A__</h3> __LEAST_A__
                      <h3>__B__</h3> __LEAST_B__

                      <h2>Compatible song candidates</h2>
                      <p class="note">Exact shared tracks are strongest matches.
                      Other candidates are top tracks by an artist also present in the
                      other user's top-track sample. This is a simple heuristic.</p>
                      __COMPATIBLE__

                      <script>
                        const payload = __DATA__;
                        google.charts.load('current', {packages:['corechart']});
                        google.charts.setOnLoadCallback(drawCharts);

                        function drawCharts() {
                          if (payload.tagRows.length > 1) {
                            const tagData = google.visualization.arrayToDataTable(payload.tagRows);
                            new google.visualization.BarChart(
                              document.getElementById('tagChart')
                            ).draw(tagData, {
                              title: 'Relative tag weights (normalized %)',
                              bars: 'horizontal',
                              hAxis: {minValue: 0, maxValue: 100},
                              height: Math.max(360, payload.tagRows.length * 35)
                            });
                          } else {
                            document.getElementById('tagChart').textContent =
                              'Not enough tag data for a chart.';
                          }

                          const scoreData =
                            google.visualization.arrayToDataTable(payload.scoreRows);
                          new google.visualization.BarChart(
                            document.getElementById('scoreChart')
                          ).draw(scoreData, {
                            title: 'Overlap estimate',
                            legend: {position: 'none'},
                            hAxis: {minValue: 0, maxValue: 100},
                            height: 300
                          });
                        }
                      </script>
                    </body>
                    </html>
                    """;

            html = html.replace("__A__", escapeHtml(c.first.username))
                    .replace("__B__", escapeHtml(c.second.username))
                    .replace("__SHARED__", htmlList(c.sharedTracks))
                    .replace("__LOVED_A__", htmlList(
                            c.first.lovedTracks().stream().map(Track::display).toList()))
                    .replace("__LOVED_B__", htmlList(
                            c.second.lovedTracks().stream().map(Track::display).toList()))
                    .replace("__LEAST_A__", htmlList(
                            c.firstLeastPlayed.stream()
                                    .map(t -> t.display() + " (" + t.playCount + " plays)")
                                    .toList()))
                    .replace("__LEAST_B__", htmlList(
                            c.secondLeastPlayed.stream()
                                    .map(t -> t.display() + " (" + t.playCount + " plays)")
                                    .toList()))
                    .replace("__COMPATIBLE__", htmlList(
                            c.compatibleSongs.stream().map(Track::display).toList()))
                    .replace("__DATA__", chartData);

            Files.writeString(file, html, StandardCharsets.UTF_8);
            return file;
        }

        private static List<String> topTagNames(Profile p) {
            return p.tags.entrySet().stream()
                    .sorted(Map.Entry.<String, Double>comparingByValue().reversed())
                    .limit(12)
                    .map(Map.Entry::getKey)
                    .toList();
        }

        private static double percentTag(Profile p, String tag) {
            double total = p.tags.values().stream().mapToDouble(Double::doubleValue).sum();
            if (total == 0) return 0;
            return Math.round(p.tags.getOrDefault(tag, 0.0) * 100.0 / total);
        }

        private static int percent(double value) {
            return (int) Math.round(value * 100);
        }

        private static String htmlList(List<String> values) {
            if (values.isEmpty()) {
                return "<p>Not enough data available.</p>";
            }
            return "<ul>" + values.stream()
                    .map(v -> "<li>" + escapeHtml(v) + "</li>")
                    .collect(Collectors.joining()) + "</ul>";
        }

        private static String escapeHtml(String s) {
            return s.replace("&", "&amp;")
                    .replace("<", "&lt;")
                    .replace(">", "&gt;")
                    .replace("\"", "&quot;")
                    .replace("'", "&#39;");
        }

        private static String safeFilename(String s) {
            return s.replaceAll("[^A-Za-z0-9._-]", "_");
        }
    }

    // ---------- Terminal interface ----------

    private static final class ConsoleApp {
        private final LastFmClient api;
        private final Database database;
        private final ComparisonService comparisonService = new ComparisonService();
        private final HtmlReportWriter reportWriter = new HtmlReportWriter();
        private final Scanner scanner = new Scanner(System.in);

        ConsoleApp(LastFmClient api, Database database) {
            this.api = api;
            this.database = database;
        }

        void run() {
            while (true) {
                System.out.println("""
                        \n=== Linktron ===
                        1. Compare users and refresh their Last.fm data
                        2. Compare two saved users
                        3. List saved users
                        0. Exit
                        """);

                String choice = prompt("Choose an option: ");
                if (choice == null || choice.equals("0")) {
                    System.out.println("Goodbye.");
                    return;
                }

                try {
                    switch (choice) {
                        case "1" -> compareFreshUsers();
                        case "2" -> compareSavedUsers();
                        case "3" -> listUsers();
                        default -> System.out.println("Choose 1, 2, 3, or 0.");
                    }
                } catch (Exception e) {
                    System.out.println("Could not complete that action: " + e.getMessage());
                }
            }
        }

        private void compareFreshUsers() throws Exception {
            String first = prompt("First Last.fm username (0 to cancel): ");
            if (first == null) return;
            String second = prompt("Second Last.fm username (0 to cancel): ");
            if (second == null) return;

            System.out.println("Fetching " + first + "...");
            Profile a = api.fetchProfile(first.trim());
            database.saveProfile(a);

            System.out.println("Fetching " + second + "...");
            Profile b = api.fetchProfile(second.trim());
            database.saveProfile(b);

            createReport(a, b);
        }

        private void compareSavedUsers() throws Exception {
            String first = prompt("First saved username (0 to cancel): ");
            if (first == null) return;
            String second = prompt("Second saved username (0 to cancel): ");
            if (second == null) return;

            Profile a = database.loadProfile(first.trim());
            Profile b = database.loadProfile(second.trim());

            if (a == null || b == null) {
                System.out.println("One or both users are not saved. Refresh them first.");
                return;
            }
            createReport(a, b);
        }

        private void listUsers() throws SQLException {
            List<String> users = database.listUsers();
            if (users.isEmpty()) {
                System.out.println("No users saved yet.");
            } else {
                users.forEach(System.out::println);
            }
        }

        private void createReport(Profile a, Profile b) throws Exception {
            Comparison c = comparisonService.compare(a, b);

            System.out.printf(
                    "Top-track overlap: %d%% | Tag overlap: %d%% | Combined estimate: %d%%%n",
                    Math.round(c.trackOverlap * 100),
                    Math.round(c.tagOverlap * 100),
                    Math.round(c.combinedScore * 100));

            Path report = reportWriter.write(c);
            System.out.println("Report created: " + report.toAbsolutePath());

            if (Desktop.isDesktopSupported()) {
                try {
                    Desktop.getDesktop().browse(report.toUri());
                } catch (Exception e) {
                    System.out.println("Open the report manually in a browser.");
                }
            } else {
                System.out.println("Open the report manually in a browser.");
            }
        }

        private String prompt(String message) {
            System.out.print(message);
            String value = scanner.nextLine().trim();
            if (value.equals("0")) return null;
            return value;
        }
    }

    private static String normalize(String text) {
        return text == null ? "" : text.trim().toLowerCase(Locale.ROOT);
    }
}
