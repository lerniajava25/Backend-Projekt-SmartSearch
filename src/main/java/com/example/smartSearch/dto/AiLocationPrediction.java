package com.example.smartSearch.dto;

import org.jspecify.annotations.Nullable;

public record AiLocationPrediction(
        boolean found,
        @Nullable String locationName,
        @Nullable Double latitude,
        @Nullable Double longitude,
        @Nullable String reasoning
) {
}

