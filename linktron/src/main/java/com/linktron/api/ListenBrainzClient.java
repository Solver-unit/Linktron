package com.linktron.api;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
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
import java.util.stream.Collectors;

public final class ListenBrainzClient {
    private static final String DEFAULT_API_ROOT = "https://api.listenbrainz.org";

    /** Items requested per call (the API paginates with count + offset). */
    private static final int PAGE_SIZE = 100;
    /** Most loved tracks we read per user. */
    private static final int MAX_LOVED = 300;
    /** Top artists used to build the tag profile. */
    private static final int TOP_ARTISTS_FOR_TAGS = 100;
    private static final int ARTISTS_PER_METADATA_CALL = 50;

    private final String apiRoot;
    private final String userToken;
    private final String contact;
    private final HttpClient http = HttpClient.newHttpClient();
    private final ObjectMapper mapper = new ObjectMapper();

    // This client is used serially by Linktron. Pause between requests to
    // respect ListenBrainz's one-request-per-second guidance.
    private long lastRequestNanos = 0;

    public ListenBrainzClient(String userToken, String contact) {
        this(userToken, contact, DEFAULT_API_ROOT);
    }

    public ListenBrainzClient(String userToken, String contact, String apiRoot) {
        this.userToken = userToken;
        this.contact = contact;
        this.apiRoot = apiRoot;
    }

    /**
     * @param limit how many of the user's top recordings to read (the API
     *              keeps at most the top 1000 per user).
     */
    public UserProfile fetchProfile(String username, int limit)
            throws IOException, InterruptedException {
        String userPath = encodePath(username);
        Map<String, Track> tracks = new LinkedHashMap<>();
        Map<String, String> keyByMbid = new HashMap<>();

        fetchTopRecordings(userPath, limit, tracks, keyByMbid);
        fetchLovedTracks(userPath, tracks, keyByMbid);

        if (tracks.isEmpty()) {
            throw new IOException(
                "No listening statistics found for '" + username + "'. "
                + "ListenBrainz may not have calculated them yet, "
                + "or the user has no listens.");
        }

        Map<String, Integer> tagWeights = fetchTagWeights(userPath);
        Set<String> tags = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        tags.addAll(tagWeights.keySet());

        return new UserProfile(
            username, List.copyOf(tracks.values()), tags, tagWeights);
    }

    // ------------------------------------------------------ top recordings
    private void fetchTopRecordings(
            String userPath, int limit,
            Map<String, Track> tracks, Map<String, String> keyByMbid)
            throws IOException, InterruptedException {
        int offset = 0;

        while (offset < limit) {
            int pageSize = Math.min(PAGE_SIZE, limit - offset);
            JsonNode recordings = get(
                "/1/stats/user/" + userPath
                    + "/recordings?range=all_time&count=" + pageSize
                    + "&offset=" + offset
            ).path("payload").path("recordings");

            int received = 0;
            for (JsonNode node : recordings) {
                received++;

                String name = text(node, "track_name");
                String artist = text(node, "artist_name");
                if (name.isBlank() || artist.isBlank()) {
                    continue;
                }

                String mbid = text(node, "recording_mbid");
                Track incoming = new Track(
                    name, artist,
                    node.path("listen_count").asInt(0),
                    false,
                    text(node, "release_name"),
                    coverUrl(node),
                    mbid
                );

                // Two recordings with the same artist + title are one song to
                // the listener, so their plays are added together.
                Track existing = tracks.get(incoming.key());
                tracks.put(incoming.key(),
                    existing == null ? incoming : existing.mergedWith(incoming));

                if (!mbid.isBlank()) {
                    keyByMbid.put(mbid, incoming.key());
                }
            }

            if (received < pageSize) {
                break;                      // no more pages
            }
            offset += pageSize;
        }
    }

    // ---------------------------------------------------------- loved tracks
    private void fetchLovedTracks(
            String userPath,
            Map<String, Track> tracks, Map<String, String> keyByMbid)
            throws IOException, InterruptedException {
        // ListenBrainz feedback score 1 means "loved".
        int offset = 0;
        int total = Integer.MAX_VALUE;

        while (offset < total && offset < MAX_LOVED) {
            JsonNode response = get(
                "/1/feedback/user/" + userPath
                    + "/get-feedback?score=1&count=" + PAGE_SIZE
                    + "&offset=" + offset + "&metadata=true"
            );
            JsonNode feedback = response.path("feedback");
            total = response.path("total_count").asInt(0);

            int received = feedback.size();
            if (received == 0) {
                break;
            }
            for (JsonNode item : feedback) {
                applyLoved(item, tracks, keyByMbid);
            }
            offset += received;
        }
    }

    private void applyLoved(
            JsonNode item, Map<String, Track> tracks, Map<String, String> keyByMbid) {
        String mbid = text(item, "recording_mbid");

        // A loved track that is also in the top recordings: just mark it.
        String knownKey = keyByMbid.get(mbid);
        if (knownKey != null && tracks.containsKey(knownKey)) {
            tracks.put(knownKey, tracks.get(knownKey).withLoved(true));
            return;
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
        if (name.isBlank() || artist.isBlank()) {
            return;
        }

        JsonNode mapping = metadata.path("mbid_mapping");
        String album = firstText(metadata, "release_name");
        if (album.isBlank()) {
            album = firstText(mapping, "release_name");
        }
        String cover = coverUrl(mapping);
        if (cover.isBlank()) {
            cover = coverUrl(metadata.path("additional_info"));
        }
        String recordingMbid = mbid.isBlank() ? firstText(mapping, "recording_mbid") : mbid;

        Track loved = new Track(name, artist, -1, true, album, cover, recordingMbid);
        Track existing = tracks.get(loved.key());
        tracks.put(loved.key(), existing == null ? loved : existing.mergedWith(loved));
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

    // ------------------------------------------------------------------ tags
    /**
     * tag -> number of the user's listens that came from top artists carrying
     * that tag. (The old code only kept the tag names, so every tag looked
     * like "1".)
     */
    private Map<String, Integer> fetchTagWeights(String userPath)
            throws IOException, InterruptedException {
        Map<String, Integer> weights = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);

        JsonNode artists = get(
            "/1/stats/user/" + userPath
                + "/artists?range=all_time&count=" + TOP_ARTISTS_FOR_TAGS
        ).path("payload").path("artists");

        Map<String, Integer> listensByMbid = new LinkedHashMap<>();
        for (JsonNode artist : artists) {
            String mbid = text(artist, "artist_mbid");
            if (!mbid.isBlank()) {
                listensByMbid.merge(mbid, artist.path("listen_count").asInt(1), Integer::sum);
            }
        }
        if (listensByMbid.isEmpty()) {
            return weights;
        }

        List<String> mbidList = new ArrayList<>(listensByMbid.keySet());
        for (int from = 0; from < mbidList.size(); from += ARTISTS_PER_METADATA_CALL) {
            List<String> chunk = mbidList.subList(
                from, Math.min(from + ARTISTS_PER_METADATA_CALL, mbidList.size()));

            String mbids = chunk.stream()
                .map(id -> URLEncoder.encode(id, StandardCharsets.UTF_8))
                .collect(Collectors.joining(","));

            JsonNode artistMetadata = get(
                "/1/metadata/artist/?artist_mbids=" + mbids + "&inc=tag");
            JsonNode items = artistMetadata.isArray()
                ? artistMetadata : artistMetadata.path("artists");

            for (JsonNode artist : items) {
                String mbid = firstText(artist, "artist_mbid", "mbid");
                int listens = listensByMbid.getOrDefault(mbid, 1);

                // Count each tag once per artist.
                Set<String> artistTags = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
                for (JsonNode tag : artist.path("tag").path("artist")) {
                    String name = text(tag, "tag");
                    if (!name.isBlank()) {
                        artistTags.add(name);
                    }
                }
                for (String tag : artistTags) {
                    weights.merge(tag, listens, Integer::sum);
                }
            }
        }
        return weights;
    }

    // ------------------------------------------------------------- HTTP
    private JsonNode get(String path) throws IOException, InterruptedException {
        HttpRequest request = HttpRequest.newBuilder()
            .uri(URI.create(apiRoot + path))
            .header("User-Agent", "Linktron/1.0 (" + contact + ")")
            .header("Authorization", "Token " + userToken)
            .header("Accept", "application/json")
            .GET()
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

        // 204 = ListenBrainz has not calculated these statistics yet.
        if (response.statusCode() == 204) {
            ObjectNode empty = mapper.createObjectNode();
            return empty;
        }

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