CREATE DATABASE IF NOT EXISTS linktron
  CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;

USE linktron;

CREATE TABLE IF NOT EXISTS linktron_users (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    username VARCHAR(100) NOT NULL UNIQUE,
    fetched_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
        ON UPDATE CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS user_tracks (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    user_id BIGINT NOT NULL,
    track_name VARCHAR(255) NOT NULL,
    artist_name VARCHAR(255) NOT NULL,
    play_count INT NOT NULL DEFAULT 0,
    loved BOOLEAN NOT NULL DEFAULT FALSE,
    UNIQUE KEY uq_user_track (user_id, track_name, artist_name),
    CONSTRAINT fk_track_user FOREIGN KEY (user_id)
        REFERENCES linktron_users(id) ON DELETE CASCADE
);

CREATE TABLE IF NOT EXISTS user_tags (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    user_id BIGINT NOT NULL,
    tag_name VARCHAR(100) NOT NULL,
    UNIQUE KEY uq_user_tag (user_id, tag_name),
    CONSTRAINT fk_tag_user FOREIGN KEY (user_id)
        REFERENCES linktron_users(id) ON DELETE CASCADE
);

saved_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
last_fetched_at TIMESTAMP NULL,
UNIQUE KEY uq_linktron_users_username (username)


INSERT INTO linktron_users (username, last_fetched_at)
VALUES (?, CURRENT_TIMESTAMP)
ON DUPLICATE KEY UPDATE
    last_fetched_at = CURRENT_TIMESTAMP

