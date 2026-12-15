package com.example.smartSearch.dto;

import java.time.Instant;
import java.util.Map;

import org.jspecify.annotations.Nullable;

/** En sparad bild med plats som visas som markör på kartan över alla sökta bilder. */
public record PhotoMarkerDto(
        Long id,
        String filename,
        String imageUrl,
        double latitude,
        double longitude,
        String source,
        @Nullable String locationName,
        @Nullable String aiReasoning,
        Map<String, String> exifMetadata,
        Instant searchedAt
) {
}
