package com.linktron.api;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.linktron.model.Track;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.*;

public final class LastFmClient {
    private static final String ENDPOINT = "https://ws.audioscrobbler.com/2.0/";
    private final String apiKey;
    private final HttpClient http = HttpClient.newHttpClient();
    private final ObjectMapper mapper = new ObjectMapper();

    public LastFmClient(String apiKey) {
        this.apiKey = apiKey;
    }

    public List<Track> fetchTracks(String username, int limit)
            throws IOException, InterruptedException {
        Map<String, Track> tracks = new LinkedHashMap<>();

        JsonNode top = request("user.getTopTracks", Map.of(
            "user", username, "limit", Integer.toString(limit), "period", "overall"
        )).path("toptracks").path("track");

        for (JsonNode node : top) {
            String name = text(node, "name");
            String artist = node.path("artist").path("name").asText("");
            int count = node.path("@attr").path("playcount").asInt(0);
            if (!name.isBlank() && !artist.isBlank()) {
                Track track = new Track(name, artist, count, false);
                tracks.put(track.key(), track);
            }
        }

        JsonNode loved = request("user.getLovedTracks", Map.of(
            "user", username, "limit", Integer.toString(limit)
        )).path("lovedtracks").path("track");

        for (JsonNode node : loved) {
            String name = text(node, "name");
            String artist = node.path("artist").path("name").asText("");
            if (!name.isBlank() && !artist.isBlank()) {
                String key = (artist + "\u0000" + name).toLowerCase();
                Track previous = tracks.get(key);
                tracks.put(key, new Track(
                    name, artist, previous == null ? 0 : previous.playCount(), true
                ));
            }
        }

        return new ArrayList<>(tracks.values());
    }

    public Set<String> fetchTagsForArtists(List<Track> tracks, int artistLimit)
            throws IOException, InterruptedException {
        Set<String> artists = new LinkedHashSet<>();
        for (Track track : tracks) {
            artists.add(track.artist());
            if (artists.size() >= artistLimit) break;
        }

        Set<String> result = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        for (String artist : artists) {
            JsonNode tagNodes = request("artist.getTopTags", Map.of("artist", artist))
                .path("toptags").path("tag");

            for (JsonNode tag : tagNodes) {
                String name = tag.path("name").asText("").trim();
                if (!name.isBlank()) result.add(name);
            }
        }
        return result;
    }

    private JsonNode request(String method, Map<String, String> params)
            throws IOException, InterruptedException {
        StringBuilder query = new StringBuilder("method=")
            .append(encode(method))
            .append("&api_key=").append(encode(apiKey))
            .append("&format=json");

        params.forEach((key, value) ->
            query.append('&').append(encode(key)).append('=').append(encode(value))
        );

        HttpRequest request = HttpRequest.newBuilder()
            .uri(URI.create(ENDPOINT + "?" + query))
            .header("Accept", "application/json")
            .GET()
            .build();

        HttpResponse<String> response =
            http.send(request, HttpResponse.BodyHandlers.ofString());

        if (response.statusCode() != 200) {
            throw new IOException("Last.fm returned HTTP " + response.statusCode());
        }

        JsonNode json = mapper.readTree(response.body());
        if (json.has("error")) {
            throw new IOException("Last.fm API error: " + json.path("message").asText());
        }
        return json;
    }

    private static String text(JsonNode node, String field) {
        return node.path(field).asText("").trim();
    }

    private static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }
}
