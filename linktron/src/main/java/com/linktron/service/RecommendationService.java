package com.linktron.service;

import com.linktron.model.Track;
import com.linktron.model.UserProfile;

import java.util.*;

public final class RecommendationService {
    public List<Track> recommend(UserProfile first, UserProfile second, int limit) {
        List<Track> candidates = new ArrayList<>();
        first.tracks().stream()
            .filter(track -> second.tracks().stream().noneMatch(track::sameSong))
            .forEach(candidates::add);
        second.tracks().stream()
            .filter(track -> first.tracks().stream().noneMatch(track::sameSong))
            .forEach(candidates::add);

        candidates.sort(Comparator
            .comparing(Track::loved).reversed()
            .thenComparing(Track::playCount, Comparator.reverseOrder()));

        return candidates.stream().limit(limit).toList();
    }
}