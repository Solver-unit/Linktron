package com.linktron.service;

import com.linktron.model.Track;
import com.linktron.model.UserProfile;

import java.util.*;

public final class RecommendationService {
    public List<Track> recommend(UserProfile first, UserProfile second, int limit) {
        Set<String> secondKeys = new HashSet<>();
        second.tracks().forEach(track -> secondKeys.add(track.key()));

        Set<String> firstKeys = new HashSet<>();
        first.tracks().forEach(track -> firstKeys.add(track.key()));

        List<Track> candidates = new ArrayList<>();
        first.tracks().stream()
            .filter(track -> !secondKeys.contains(track.key()))
            .forEach(candidates::add);
        second.tracks().stream()
            .filter(track -> !firstKeys.contains(track.key()))
            .forEach(candidates::add);

        candidates.sort(Comparator
            .comparing(Track::loved).reversed()
            .thenComparing(Track::playCount, Comparator.reverseOrder()));

        return candidates.stream().limit(limit).toList();
    }
}
