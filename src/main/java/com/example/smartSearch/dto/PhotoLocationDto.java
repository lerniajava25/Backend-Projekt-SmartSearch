package com.example.smartSearch.dto;

import org.jspecify.annotations.Nullable;

public record PhotoLocationDto(
        String filename,
        String imageUrl,
        @Nullable Double latitude,
        @Nullable Double longitude,
        String source,
        String embedMapUrl,
        String externalMapUrl
) {
    public boolean hasCoordinates() {
        return latitude != null && longitude != null;
    }
}


