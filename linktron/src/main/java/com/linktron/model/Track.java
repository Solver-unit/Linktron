package com.linktron.model;

import java.util.Locale;

public record Track(
        String name,
        String artist,
        int playCount,
        boolean loved,
        String album,
        String coverUrl,
        String recordingMbid
) {
    // Older constructors keep working (album / cover / mbid default to "").
    public Track(String name, String artist, int playCount, boolean loved) {
        this(name, artist, playCount, loved, "", "", "");
    }

    public Track(String name, String artist, int playCount, boolean loved,
                 String album, String coverUrl) {
        this(name, artist, playCount, loved, album, coverUrl, "");
    }

    public Track {
        album = album == null ? "" : album;
        coverUrl = coverUrl == null ? "" : coverUrl;
        recordingMbid = recordingMbid == null ? "" : recordingMbid;
    }

    public String key() {
        return (artist + "\u0000" + name).toLowerCase(Locale.ROOT);
    }

    /** Same track (album, cover and mbid included) with a different "loved" flag. */
    public Track withLoved(boolean value) {
        return new Track(name, artist, playCount, value, album, coverUrl, recordingMbid);
    }

    /**
     * True when both tracks are the same song: same MusicBrainz recording id
     * (when both have one) or the same artist + title.
     */
    public boolean sameSong(Track other) {
        if (!recordingMbid.isBlank() && recordingMbid.equals(other.recordingMbid)) {
            return true;
        }
        return key().equals(other.key());
    }

    /** Combines two entries of the same song (plays are added, blanks are filled in). */
    public Track mergedWith(Track other) {
        int plays = (playCount >= 0 && other.playCount >= 0)
            ? playCount + other.playCount
            : Math.max(playCount, other.playCount);
        return new Track(
            name, artist, plays, loved || other.loved,
            pick(album, other.album),
            pick(coverUrl, other.coverUrl),
            pick(recordingMbid, other.recordingMbid)
        );
    }

    private static String pick(String first, String second) {
        return first.isBlank() ? second : first;
    }
}