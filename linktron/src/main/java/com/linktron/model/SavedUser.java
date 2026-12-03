package com.linktron.model;

import java.time.LocalDateTime;

public record SavedUser(
        String username,
        LocalDateTime savedAt,
        LocalDateTime lastFetchedAt
) {}
