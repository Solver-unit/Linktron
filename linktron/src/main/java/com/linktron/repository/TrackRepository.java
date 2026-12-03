package com.linktron.repository;

import com.linktron.model.Track;
import com.linktron.model.UserProfile;

import java.sql.*;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

public final class TrackRepository {
    private final Database database;

    public TrackRepository(Database database) {
        this.database = database;
    }

    public void replaceProfileData(
            long userId, List<Track> tracks, Map<String, Integer> tagWeights)
            throws SQLException {
        try (Connection connection = database.getConnection()) {
            connection.setAutoCommit(false);
            try {
                deleteExisting(connection, "user_tracks", userId);
                deleteExisting(connection, "user_tags", userId);

                try (PreparedStatement statement = connection.prepareStatement("""
                    INSERT INTO user_tracks
                    (user_id, track_name, artist_name, play_count, loved,
                     album_name, cover_url, recording_mbid)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                    """)) {
                    for (Track track : tracks) {
                        statement.setLong(1, userId);
                        statement.setString(2, track.name());
                        statement.setString(3, track.artist());
                        statement.setInt(4, track.playCount());
                        statement.setBoolean(5, track.loved());
                        statement.setString(6, track.album());
                        statement.setString(7, track.coverUrl());
                        statement.setString(8, track.recordingMbid());
                        statement.addBatch();
                    }
                    statement.executeBatch();
                }

                try (PreparedStatement statement = connection.prepareStatement(
                        "INSERT INTO user_tags(user_id, tag_name, weight) VALUES (?, ?, ?)")) {
                    for (Map.Entry<String, Integer> tag : tagWeights.entrySet()) {
                        statement.setLong(1, userId);
                        statement.setString(2, tag.getKey());
                        statement.setInt(3, tag.getValue());
                        statement.addBatch();
                    }
                    statement.executeBatch();
                }
                connection.commit();
            } catch (SQLException exception) {
                connection.rollback();
                throw exception;
            } finally {
                connection.setAutoCommit(true);
            }
        }
    }

    /** Rebuilds a UserProfile from the database, without calling the API. */
    public UserProfile loadProfile(long userId, String username) throws SQLException {
        List<Track> tracks = new ArrayList<>();
        Map<String, Integer> weights = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);

        try (Connection connection = database.getConnection()) {
            try (PreparedStatement statement = connection.prepareStatement("""
                SELECT track_name, artist_name, play_count, loved,
                       album_name, cover_url, recording_mbid
                FROM user_tracks
                WHERE user_id = ?
                ORDER BY play_count DESC
                """)) {
                statement.setLong(1, userId);
                try (ResultSet results = statement.executeQuery()) {
                    while (results.next()) {
                        tracks.add(new Track(
                            results.getString("track_name"),
                            results.getString("artist_name"),
                            results.getInt("play_count"),
                            results.getBoolean("loved"),
                            results.getString("album_name"),
                            results.getString("cover_url"),
                            results.getString("recording_mbid")
                        ));
                    }
                }
            }

            try (PreparedStatement statement = connection.prepareStatement(
                    "SELECT tag_name, weight FROM user_tags WHERE user_id = ?")) {
                statement.setLong(1, userId);
                try (ResultSet results = statement.executeQuery()) {
                    while (results.next()) {
                        weights.merge(results.getString("tag_name"),
                            results.getInt("weight"), Integer::sum);
                    }
                }
            }
        }

        Set<String> tags = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        tags.addAll(weights.keySet());
        return new UserProfile(username, List.copyOf(tracks), tags, weights);
    }

    private void deleteExisting(Connection connection, String table, long userId)
            throws SQLException {
        // Table names are fixed internal constants, not user-provided input.
        try (PreparedStatement statement = connection.prepareStatement(
                "DELETE FROM " + table + " WHERE user_id = ?")) {
            statement.setLong(1, userId);
            statement.executeUpdate();
        }
    }
}