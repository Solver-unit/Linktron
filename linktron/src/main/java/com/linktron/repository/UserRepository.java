package com.linktron.repository;

import com.linktron.model.SavedUser;

import java.sql.*;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public final class UserRepository {
    private final Database database;

    public UserRepository(Database database) {
        this.database = database;
    }

    /**
     * Saves the user the first time (saved_at is set by the database) and
     * updates last_fetched_at on every later call. Returns the user's id.
     */
    public long upsert(String username) throws SQLException {
        String name = clean(username);

        String sql = """
            INSERT INTO linktron_users (username) VALUES (?)
            ON DUPLICATE KEY UPDATE last_fetched_at = CURRENT_TIMESTAMP
            """;

        try (Connection connection = database.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, name);
            statement.executeUpdate();

            try (PreparedStatement lookup = connection.prepareStatement(
                    "SELECT id FROM linktron_users WHERE username = ?")) {
                lookup.setString(1, name);
                try (ResultSet result = lookup.executeQuery()) {
                    if (!result.next()) throw new SQLException("Could not find user row");
                    return result.getLong("id");
                }
            }
        }
    }

    public List<SavedUser> findAll() throws SQLException {
        String sql = """
            SELECT username, saved_at, last_fetched_at
            FROM linktron_users
            ORDER BY username
            """;

        List<SavedUser> users = new ArrayList<>();
        try (Connection connection = database.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql);
             ResultSet results = statement.executeQuery()) {
            while (results.next()) {
                users.add(map(results));
            }
        }
        return users;
    }

    public Optional<SavedUser> find(String username) throws SQLException {
        String sql = """
            SELECT username, saved_at, last_fetched_at
            FROM linktron_users
            WHERE username = ?
            """;

        try (Connection connection = database.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, clean(username));
            try (ResultSet results = statement.executeQuery()) {
                return results.next() ? Optional.of(map(results)) : Optional.empty();
            }
        }
    }

    public Optional<Long> findId(String username) throws SQLException {
        try (Connection connection = database.getConnection();
             PreparedStatement statement = connection.prepareStatement(
                 "SELECT id FROM linktron_users WHERE username = ?")) {
            statement.setString(1, clean(username));
            try (ResultSet results = statement.executeQuery()) {
                return results.next() ? Optional.of(results.getLong("id")) : Optional.empty();
            }
        }
    }

    public boolean exists(String username) throws SQLException {
        return findId(username).isPresent();
    }

    private SavedUser map(ResultSet results) throws SQLException {
        Timestamp saved = results.getTimestamp("saved_at");
        Timestamp fetched = results.getTimestamp("last_fetched_at");
        return new SavedUser(
            results.getString("username"),
            saved == null ? null : saved.toLocalDateTime(),
            fetched == null ? null : fetched.toLocalDateTime()
        );
    }

    private static String clean(String username) {
        if (username == null || username.isBlank()) {
            throw new IllegalArgumentException("Username cannot be blank.");
        }
        return username.trim();
    }
}