package com.linktron.model;

import java.util.List;
import java.util.Set;

public record UserProfile(String username, List<Track> tracks, Set<String> tags) {}
