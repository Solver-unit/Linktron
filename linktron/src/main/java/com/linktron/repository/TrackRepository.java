package com.linktron.repository;

import com.linktron.model.Track;
import java.sql.*;
import java.util.Set;

public final class TrackRepository {
    private final Database database;

    public TrackRepository(Database database) {
        this.database = database;
    }

    public void replaceProfileData(
            long userId, java.util.List<Track> tracks, Set<String> tags)
            throws SQLException {
        try (Connection connection = database.getConnection()) {
            connection.setAutoCommit(false);
            try {
                deleteExisting(connection, "user_tracks", userId);
                deleteExisting(connection, "user_tags", userId);

                try (PreparedStatement statement = connection.prepareStatement("""
                    INSERT INTO user_tracks
                    (user_id, track_name, artist_name, play_count, loved)
                    VALUES (?, ?, ?, ?, ?)
                    """)) {
                    for (Track track : tracks) {
                        statement.setLong(1, userId);
                        statement.setString(2, track.name());
                        statement.setString(3, track.artist());
                        statement.setInt(4, track.playCount());
                        statement.setBoolean(5, track.loved());
                        statement.addBatch();
                    }
                    statement.executeBatch();
                }

                try (PreparedStatement statement = connection.prepareStatement(
                        "INSERT INTO user_tags(user_id, tag_name) VALUES (?, ?)")) {
                    for (String tag : tags) {
                        statement.setLong(1, userId);
                        statement.setString(2, tag);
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
