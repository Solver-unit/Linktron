package com.linktron.service;

import com.linktron.model.*;

import java.util.*;
import java.util.stream.Collectors;

public final class ComparisonService {
    private final RecommendationService recommendationService;

    public ComparisonService(RecommendationService recommendationService) {
        this.recommendationService = recommendationService;
    }

    public ComparisonReport compare(UserProfile first, UserProfile second) {
        Set<String> sharedTags = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        sharedTags.addAll(first.tags());
        sharedTags.retainAll(second.tags());

        Set<String> allTags = new HashSet<>(first.tags());
        allTags.addAll(second.tags());

        double similarity = allTags.isEmpty()
            ? 0.0 : (double) sharedTags.size() / allTags.size();

        Map<String, Track> secondTracks = second.tracks().stream()
            .collect(Collectors.toMap(Track::key, track -> track, (a, b) -> a));

        List<Track> sharedTracks = first.tracks().stream()
            .filter(track -> secondTracks.containsKey(track.key()))
            .toList();

        Comparator<Track> byPlays = Comparator.comparingInt(Track::playCount);
        List<Track> firstFavorites = first.tracks().stream()
            .sorted(byPlays.reversed()).limit(5).toList();
        List<Track> secondFavorites = second.tracks().stream()
            .sorted(byPlays.reversed()).limit(5).toList();
        List<Track> firstLeast = first.tracks().stream()
        	    .filter(track -> track.playCount() >= 0)
        	    .sorted(byPlays)
        	    .limit(5)
        	    .toList();

        List<Track> secondLeast = second.tracks().stream()
        		.filter(track -> track.playCount() >= 0)
        	    .sorted(byPlays)
        	    .limit(5)
        	    .toList();


        return new ComparisonReport(
            first, second, similarity, sharedTags, sharedTracks,
            firstFavorites, secondFavorites, firstLeast, secondLeast,
            recommendationService.recommend(first, second, 3)
        );
    }
}
