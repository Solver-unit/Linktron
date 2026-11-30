package com.linktron.service;

import com.linktron.api.LastFmClient;
import com.linktron.model.UserProfile;
import com.linktron.repository.TrackRepository;
import com.linktron.repository.UserRepository;

import java.io.IOException;

public final class ProfileService {
    private final LastFmClient client;
    private final UserRepository users;
    private final TrackRepository tracks;

    public ProfileService(
            LastFmClient client, UserRepository users, TrackRepository tracks) {
        this.client = client;
        this.users = users;
        this.tracks = tracks;
    }

    public UserProfile fetchAndStore(String username)
            throws IOException, InterruptedException, java.sql.SQLException {
        var fetchedTracks = client.fetchTracks(username, 50);
        var tags = client.fetchTagsForArtists(fetchedTracks, 15);

        long userId = users.upsert(username);
        tracks.replaceProfileData(userId, fetchedTracks, tags);

        return new UserProfile(username, fetchedTracks, tags);
    }
}
