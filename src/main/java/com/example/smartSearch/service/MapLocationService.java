package com.example.smartSearch.service;

import java.util.Locale;
import java.util.Map;

import com.example.smartSearch.dto.AiLocationPrediction;
import com.example.smartSearch.dto.PhotoLocationDto;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

@Service
public class MapLocationService {

    private final String osmEndpoint;
    private final SmartSearchService smartSearchService;

    public MapLocationService(
            @Value("${map.openstreetmap.endpoint}") String osmEndpoint,
            SmartSearchService smartSearchService) {
        this.osmEndpoint = osmEndpoint.endsWith("/")
                ? osmEndpoint.substring(0, osmEndpoint.length() - 1)
                : osmEndpoint;
        this.smartSearchService = smartSearchService;
    }

    public PhotoLocationDto buildFromMetadata(String filename, Map<String, String> metadata) {
        String imageUrl = "/map/image/" + filename;
        String gpsString = metadata.get("GPS-koordinater");

        // 1. Försök först med bildens inbäddade EXIF GPS-koordinater
        if (gpsString != null && gpsString.contains(",")) {
            String[] parts = gpsString.split(",");
            try {
                double lat = Double.parseDouble(parts[0].trim());
                double lng = Double.parseDouble(parts[1].trim());
                return createDto(filename, imageUrl, lat, lng, "EXIF", null, null);
            } catch (NumberFormatException ignored) {
            }
        }

        // 2. Om GPS saknas i EXIF: hämta bilden från S3 och analysera med Google Gemini AI
        AiLocationPrediction aiPrediction = smartSearchService.predictLocationFromS3Image(filename);
        if (aiPrediction.found() && aiPrediction.latitude() != null && aiPrediction.longitude() != null) {
            return createDto(
                    filename,
                    imageUrl,
                    aiPrediction.latitude(),
                    aiPrediction.longitude(),
                    "AI",
                    aiPrediction.locationName(),
                    aiPrediction.reasoning()
            );
        }

        // 3. Om varken EXIF eller AI hittade platsen
        return createDto(filename, imageUrl, null, null, "MISSING", null, aiPrediction.reasoning());
    }

    /** Bygger kartinformationen från en bild som redan finns sparad i PostgreSQL. */
    public PhotoLocationDto buildFromStored(
            String filename,
            String imageUrl,
            @Nullable Double latitude,
            @Nullable Double longitude,
            String source,
            @Nullable String locationName,
            @Nullable String aiReasoning) {
        return createDto(filename, imageUrl, latitude, longitude, source, locationName, aiReasoning);
    }

    public PhotoLocationDto updateManualLocation(PhotoLocationDto current, double latitude, double longitude) {
        return createDto(
                current.filename(),
                current.imageUrl(),
                latitude,
                longitude,
                "MANUAL",
                current.locationName(),
                current.aiReasoning()
        );
    }

    private PhotoLocationDto createDto(
            String filename,
            String imageUrl,
            @Nullable Double latitude,
            @Nullable Double longitude,
            String source,
            @Nullable String locationName,
            @Nullable String aiReasoning) {

        double centerLat = latitude != null ? latitude : 59.6099;
        double centerLng = longitude != null ? longitude : 16.5448;
        double delta = latitude != null ? 0.01 : 4.0;
        int zoom = latitude != null ? 15 : 5;

        String bbox = String.format(
                Locale.US,
                "%.6f,%.6f,%.6f,%.6f",
                centerLng - delta,
                centerLat - delta,
                centerLng + delta,
                centerLat + delta
        );

        String embedUrl = osmEndpoint + "/export/embed.html?bbox=" + bbox + "&layer=mapnik";
        if (latitude != null && longitude != null) {
            embedUrl += String.format(Locale.US, "&marker=%.6f,%.6f", latitude, longitude);
        }

        String externalUrl = String.format(Locale.US, "%s/#map=%d/%.6f/%.6f", osmEndpoint, zoom, centerLat, centerLng);

        return new PhotoLocationDto(
                filename,
                imageUrl,
                latitude,
                longitude,
                source,
                locationName,
                aiReasoning,
                embedUrl,
                externalUrl
        );
    }
}
