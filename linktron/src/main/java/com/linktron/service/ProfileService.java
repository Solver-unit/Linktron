package com.linktron.service;

import com.linktron.api.ListenBrainzClient;
import com.linktron.model.SavedUser;
import com.linktron.model.UserProfile;
import com.linktron.repository.TrackRepository;
import com.linktron.repository.UserRepository;

import java.io.IOException;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;

public final class ProfileService {
    /**
     * How many of a user's top recordings are read from ListenBrainz.
     * The API keeps at most the top 1000; each 100 costs one request
     * (about 1 second), so 200 is a good balance.
     */
    public static final int SAMPLE_SIZE = 200;

    private final ListenBrainzClient client;
    private final UserRepository users;
    private final TrackRepository tracks;

    public ProfileService(
            ListenBrainzClient client,
            UserRepository users,
            TrackRepository tracks) {
        this.client = client;
        this.users = users;
        this.tracks = tracks;
    }

    /** Always calls the API, then saves (new user) or refreshes (saved user). */
    public UserProfile fetchAndStore(String username)
            throws IOException, InterruptedException, SQLException {
        UserProfile profile = client.fetchProfile(username.trim(), SAMPLE_SIZE);

        long userId = users.upsert(username);
        tracks.replaceProfileData(
            userId, profile.tracks(), profile.tagWeights()
        );

        return profile;
    }

    /** Loads a user that is already saved. Never touches the API. */
    public UserProfile loadSaved(String username) throws SQLException {
        SavedUser saved = users.find(username).orElseThrow(() ->
            new IllegalArgumentException(
                "'" + username + "' is not saved yet."));
        long userId = users.findId(saved.username()).orElseThrow();
        return tracks.loadProfile(userId, saved.username());
    }

    public boolean isSaved(String username) throws SQLException {
        return users.exists(username);
    }

    public Optional<SavedUser> findSaved(String username) throws SQLException {
        return users.find(username);
    }

    public List<SavedUser> listSaved() throws SQLException {
        return users.findAll();
    }
}