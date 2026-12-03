package com.linktron.model;

public record Track(
        String name,
        String artist,
        int playCount,
        boolean loved,
        String album,
        String coverUrl
) {
    // Keeps older code like new Track(name, artist, plays, loved) working.
    public Track(String name, String artist, int playCount, boolean loved) {
        this(name, artist, playCount, loved, "", "");
    }

    public Track {
        album = album == null ? "" : album;
        coverUrl = coverUrl == null ? "" : coverUrl;
    }

    public String key() {
        return (artist + "\u0000" + name).toLowerCase();
    }

    /** Same track (album and cover included) with a different "loved" flag. */
    public Track withLoved(boolean value) {
        return new Track(name, artist, playCount, value, album, coverUrl);
    }
}