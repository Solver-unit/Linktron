package com.linktron.model;

import java.util.List;
import java.util.Set;

public record ComparisonReport(
    UserProfile first,
    UserProfile second,
    double tagSimilarity,
    Set<String> sharedTags,
    List<Track> sharedTracks,
    List<Track> firstFavorites,
    List<Track> secondFavorites,
    List<Track> firstLeastPlayed,
    List<Track> secondLeastPlayed,
    List<Track> recommendations
) {}
