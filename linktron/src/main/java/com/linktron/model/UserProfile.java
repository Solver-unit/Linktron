package com.linktron.model;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * tagWeights: for every tag, how many of the user's listens came from top
 * artists carrying that tag (bigger = more important for this user).
 */
public record UserProfile(
        String username,
        List<Track> tracks,
        Set<String> tags,
        Map<String, Integer> tagWeights
) {
    public UserProfile(String username, List<Track> tracks, Set<String> tags) {
        this(username, tracks, tags, null);
    }

    public UserProfile {
        if (tagWeights == null) {
            tagWeights = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
            for (String tag : tags) {
                tagWeights.put(tag, 1);
            }
        }
    }

    public int weightOf(String tag) {
        Integer weight = tagWeights.get(tag);
        return weight == null ? 0 : weight;
    }
}