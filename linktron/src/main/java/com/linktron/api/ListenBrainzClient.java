package com.linktron.api;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.linktron.model.Track;
import com.linktron.model.UserProfile;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.*;

public final class ListenBrainzClient {
    private static final String API_ROOT = "https://api.listenbrainz.org";

    private final String userToken;
    private final String contact;
    private final HttpClient http = HttpClient.newHttpClient();
    private final ObjectMapper mapper = new ObjectMapper();

    // This client is used serially by Linktron. Pause between requests to
    // respect ListenBrainz's one-request-per-second guidance.
    private long lastRequestNanos = 0;

    public ListenBrainzClient(String userToken, String contact) {
        this.userToken = userToken;
        this.contact = contact;
    }

    public UserProfile fetchProfile(String username, int limit)
            throws IOException, InterruptedException {
        String userPath = encodePath(username);
        Map<String, Track> tracks = new LinkedHashMap<>();
        Map<String, Track> tracksByMbid = new HashMap<>();

        JsonNode topRecordings = get(
            "/1/stats/user/" + userPath
                + "/recordings?range=all_time&count=" + limit
        ).path("payload").path("recordings");

        for (JsonNode node : topRecordings) {
            String name = text(node, "track_name");
            String artist = text(node, "artist_name");
            String mbid = text(node, "recording_mbid");
            int listens = node.path("listen_count").asInt(0);

            if (name.isBlank() || artist.isBlank()) {
                continue;
            }

            String album = text(node, "release_name");
            Track track = new Track(
                name, artist, listens, false, album, coverUrl(node)
            );
            tracks.put(track.key(), track);
            if (!mbid.isBlank()) {
                tracksByMbid.put(mbid, track);
            }
        }

        // ListenBrainz feedback score 1 means "loved".
        JsonNode feedback = get(
            "/1/feedback/user/" + userPath
                + "/get-feedback?score=1&count=100&metadata=true"
        ).path("feedback");

        for (JsonNode item : feedback) {
            String mbid = text(item, "recording_mbid");
            Track matchingTopTrack = tracksByMbid.get(mbid);

            if (matchingTopTrack != null) {
                tracks.put(matchingTopTrack.key(), matchingTopTrack.withLoved(true));
                continue;
            }

            // Loved-only items may have metadata, but not a play count.
            JsonNode metadata = item.path("track_metadata");
            if (!metadata.isObject()) {
                metadata = item.path("metadata");
            }

            String name = firstText(item, "track_name", "recording_name");
            String artist = firstText(item, "artist_name", "artist_credit_name");

            if (name.isBlank()) {
                name = firstText(metadata, "track_name", "recording_name", "name");
            }
            if (artist.isBlank()) {
                artist = firstText(metadata, "artist_name", "artist_credit_name");
            }

            if (!name.isBlank() && !artist.isBlank()) {
                Track lovedTrack = new Track(name, artist, -1, true);
                Track existing = tracks.get(lovedTrack.key());

                if (existing == null) {
                    tracks.put(lovedTrack.key(), lovedTrack);
                } else {
                    tracks.put(existing.key(), existing.withLoved(true));
                }
            }
        }

        Set<String> tags = fetchArtistTags(username);
        return new UserProfile(username, List.copyOf(tracks.values()), tags);
    }

    /**
     * Album cover from the Cover Art Archive. Uses caa_id + caa_release_mbid
     * when ListenBrainz sends them, otherwise falls back to release_mbid.
     * Returns "" when the track has no release information.
     */
    private static String coverUrl(JsonNode node) {
        String caaId = text(node, "caa_id");
        String caaRelease = text(node, "caa_release_mbid");
        if (!caaId.isBlank() && !caaRelease.isBlank()) {
            return "https://archive.org/download/mbid-" + caaRelease
                + "/mbid-" + caaRelease + "-" + caaId + "_thumb500.jpg";
        }

        String release = text(node, "release_mbid");
        if (!release.isBlank()) {
            return "https://coverartarchive.org/release/" + release + "/front-500";
        }
        return "";
    }

    private Set<String> fetchArtistTags(String username)
            throws IOException, InterruptedException {
        String userPath = encodePath(username);

        JsonNode artists = get(
            "/1/stats/user/" + userPath
                + "/artists?range=all_time&count=50"
        ).path("payload").path("artists");

        Set<String> uniqueMbids = new LinkedHashSet<>();

        for (JsonNode artist : artists) {
            String mbid = text(artist, "artist_mbid");
            if (!mbid.isBlank()) {
                uniqueMbids.add(mbid);
            }
        }

        if (uniqueMbids.isEmpty()) {
            return Set.of();
        }

        String mbids = uniqueMbids.stream()
            .map(id -> URLEncoder.encode(id, StandardCharsets.UTF_8))
            .collect(java.util.stream.Collectors.joining(","));

        JsonNode artistMetadata = get(
            "/1/metadata/artist/?artist_mbids=" + mbids + "&inc=tag"
        );

        Set<String> tags = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        JsonNode metadataItems = artistMetadata.isArray()
            ? artistMetadata : artistMetadata.path("artists");

        for (JsonNode artist : metadataItems) {
            JsonNode tagData = artist.path("tag");

            for (String category : List.of("artist", "recording")) {
                for (JsonNode tag : tagData.path(category)) {
                    String name = text(tag, "tag");
                    if (!name.isBlank()) {
                        tags.add(name);
                    }
                }
            }
        }

        return tags;
    }


    private JsonNode get(String path) throws IOException, InterruptedException {
        HttpRequest request = HttpRequest.newBuilder()
            .uri(URI.create(API_ROOT + path))
            .header("User-Agent", "Linktron/1.0 (" + contact + ")")
            .header("Authorization", "Token " + userToken)
            .header("Accept", "application/json")
            .GET()
            .build();

        return send(request);
    }

    private JsonNode post(String path, JsonNode body)
            throws IOException, InterruptedException {
        HttpRequest request = HttpRequest.newBuilder()
            .uri(URI.create(API_ROOT + path))
            .header("User-Agent", "Linktron/1.0 (" + contact + ")")
            .header("Authorization", "Token " + userToken)
            .header("Accept", "application/json")
            .header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(body.toString()))
            .build();

        return send(request);
    }

    private synchronized JsonNode send(HttpRequest request)
            throws IOException, InterruptedException {
        long elapsedMillis =
            (System.nanoTime() - lastRequestNanos) / 1_000_000L;
        long waitMillis = 1100 - elapsedMillis;

        if (lastRequestNanos != 0 && waitMillis > 0) {
            Thread.sleep(waitMillis);
        }

        HttpResponse<String> response =
            http.send(request, HttpResponse.BodyHandlers.ofString());
        lastRequestNanos = System.nanoTime();

        if (response.statusCode() != 200) {
            String body = response.body() == null ? "" : response.body();
            if (body.length() > 300) {
                body = body.substring(0, 300);
            }
            throw new IOException(
                "ListenBrainz returned HTTP " + response.statusCode()
                    + (body.isBlank() ? "" : ": " + body)
            );
        }

        return mapper.readTree(response.body());
    }

    private static String encodePath(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8)
            .replace("+", "%20");
    }

    private static String text(JsonNode node, String field) {
        return node.path(field).asText("").trim();
    }

    private static String firstText(JsonNode node, String... fields) {
        for (String field : fields) {
            String value = text(node, field);
            if (!value.isBlank()) {
                return value;
            }
        }
        return "";
    }
}