package com.linktron.repository;

import com.linktron.config.AppConfig;

import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;

public final class Database {
    private final AppConfig config;

    public Database(AppConfig config) {
        this.config = config;
    }

    public Connection getConnection() throws SQLException {
        return DriverManager.getConnection(
            config.dbUrl(), config.dbUser(), config.dbPassword()
        );
    }

    /**
     * Creates the tables when missing and upgrades older ones (new columns
     * are added, nothing is deleted). Safe to run on every start.
     */
    public void initSchema() throws SQLException {
        try (Connection connection = getConnection();
             Statement statement = connection.createStatement()) {

            statement.executeUpdate("""
                CREATE TABLE IF NOT EXISTS linktron_users (
                    id BIGINT AUTO_INCREMENT PRIMARY KEY,
                    username VARCHAR(100) NOT NULL UNIQUE,
                    saved_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
                    last_fetched_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP
                ) CHARACTER SET utf8mb4
                """);

            // --- migration for databases created by the oldest version ---
            if (!columnExists(connection, "linktron_users", "last_fetched_at")) {
                if (columnExists(connection, "linktron_users", "fetched_at")) {
                    statement.executeUpdate("""
                        ALTER TABLE linktron_users
                        CHANGE fetched_at last_fetched_at
                        DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP
                        """);
                } else {
                    statement.executeUpdate("""
                        ALTER TABLE linktron_users
                        ADD COLUMN last_fetched_at
                        DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP
                        """);
                }
            }
            if (!columnExists(connection, "linktron_users", "saved_at")) {
                statement.executeUpdate("""
                    ALTER TABLE linktron_users
                    ADD COLUMN saved_at
                    DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP
                    """);
                // Best guess for users saved before this column existed.
                statement.executeUpdate(
                    "UPDATE linktron_users SET saved_at = last_fetched_at");
            }

            statement.executeUpdate("""
                CREATE TABLE IF NOT EXISTS user_tracks (
                    id BIGINT AUTO_INCREMENT PRIMARY KEY,
                    user_id BIGINT NOT NULL,
                    track_name VARCHAR(500) NOT NULL,
                    artist_name VARCHAR(500) NOT NULL,
                    play_count INT NOT NULL,
                    loved BOOLEAN NOT NULL DEFAULT FALSE,
                    album_name VARCHAR(500) NOT NULL DEFAULT '',
                    cover_url VARCHAR(600) NOT NULL DEFAULT '',
                    recording_mbid VARCHAR(40) NOT NULL DEFAULT '',
                    FOREIGN KEY (user_id) REFERENCES linktron_users(id)
                        ON DELETE CASCADE
                ) CHARACTER SET utf8mb4
                """);
            addColumnIfMissing(connection, statement, "user_tracks", "album_name",
                "VARCHAR(500) NOT NULL DEFAULT ''");
            addColumnIfMissing(connection, statement, "user_tracks", "cover_url",
                "VARCHAR(600) NOT NULL DEFAULT ''");
            addColumnIfMissing(connection, statement, "user_tracks", "recording_mbid",
                "VARCHAR(40) NOT NULL DEFAULT ''");

            statement.executeUpdate("""
                CREATE TABLE IF NOT EXISTS user_tags (
                    id BIGINT AUTO_INCREMENT PRIMARY KEY,
                    user_id BIGINT NOT NULL,
                    tag_name VARCHAR(255) NOT NULL,
                    weight INT NOT NULL DEFAULT 1,
                    FOREIGN KEY (user_id) REFERENCES linktron_users(id)
                        ON DELETE CASCADE
                ) CHARACTER SET utf8mb4
                """);
            addColumnIfMissing(connection, statement, "user_tags", "weight",
                "INT NOT NULL DEFAULT 1");
        }
    }

    private void addColumnIfMissing(Connection connection, Statement statement,
                                    String table, String column, String definition)
            throws SQLException {
        if (!columnExists(connection, table, column)) {
            // Names and definitions are fixed constants, not user input.
            statement.executeUpdate(
                "ALTER TABLE " + table + " ADD COLUMN " + column + " " + definition);
        }
    }

    private boolean columnExists(Connection connection, String table, String column)
            throws SQLException {
        DatabaseMetaData meta = connection.getMetaData();
        try (ResultSet columns =
                 meta.getColumns(connection.getCatalog(), null, table, column)) {
            return columns.next();
        }
    }
}