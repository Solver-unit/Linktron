package com.linktron.repository;

import java.sql.*;

public final class UserRepository {
    private final Database database;

    public UserRepository(Database database) {
        this.database = database;
    }

    public long upsert(String username) throws SQLException {
        String sql = """
            INSERT INTO linktron_users(username) VALUES (?)
            ON DUPLICATE KEY UPDATE fetched_at = CURRENT_TIMESTAMP
            """;

        try (Connection connection = database.getConnection();
             PreparedStatement statement =
                 connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            statement.setString(1, username);
            statement.executeUpdate();

            try (PreparedStatement lookup = connection.prepareStatement(
                    "SELECT id FROM linktron_users WHERE username = ?")) {
                lookup.setString(1, username);
                try (ResultSet result = lookup.executeQuery()) {
                    if (!result.next()) throw new SQLException("Could not find user row");
                    return result.getLong("id");
                }
            }
        }
    }
}
