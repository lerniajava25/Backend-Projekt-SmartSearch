package com.example.smartSearch.service;

import java.io.IOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import com.example.smartSearch.ImageStorageService;
import com.example.smartSearch.dto.PhotoLocationDto;
import com.example.smartSearch.dto.PhotoMarkerDto;
import com.example.smartSearch.entity.SearchedImageEntity;
import com.example.smartSearch.repository.SearchedImageRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

/**
 * Sparar sökta bilder (bildinformation + plats från EXIF eller Gemini AI) i PostgreSQL/PostGIS
 * och lägger samtidigt bildens EXIF-metadata och plats som JSON i S3 Garage bredvid bilden.
 */
@Service
public class SearchedImageService {

    private static final Logger logger = LoggerFactory.getLogger(SearchedImageService.class);

    private final SearchedImageRepository repository;
    private final ImageStorageService imageStorageService;
    private final JsonMapper jsonMapper;

    public SearchedImageService(
            SearchedImageRepository repository,
            ImageStorageService imageStorageService,
            JsonMapper jsonMapper) {
        this.repository = repository;
        this.imageStorageService = imageStorageService;
        this.jsonMapper = jsonMapper;
    }

    /** SHA-256 av bildens innehåll, så att samma bild känns igen även om filnamnet är ett annat. */
    public static String hash(byte[] imageBytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(imageBytes));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is not available", exception);
        }
    }

    @Transactional(readOnly = true)
    public Optional<SearchedImageEntity> findByFilename(String filename) {
        return repository.findByFilename(filename);
    }

    @Transactional(readOnly = true)
    public Optional<SearchedImageEntity> findByImageHash(String imageHash) {
        return repository.findByImageHash(imageHash);
    }

    @Transactional
    public SearchedImageEntity save(PhotoLocationDto photo, Map<String, String> exifMetadata, String imageHash) {
        SearchedImageEntity entity = repository.findByFilename(photo.filename())
                .orElseGet(() -> new SearchedImageEntity(photo.filename(), photo.imageUrl()));
        entity.setImageHash(imageHash);
        entity.setExifMetadata(exifMetadata);
        applyLocation(entity, photo);
        SearchedImageEntity saved = repository.saveAndFlush(entity);
        storeMetadataInS3(saved);
        return saved;
    }

    /**
     * Uppdaterar den sparade platsen när användaren justerar markören manuellt.
     *
     * @return {@code false} om bilden inte finns i databasen
     */
    @Transactional
    public boolean updateLocation(PhotoLocationDto photo) {
        Optional<SearchedImageEntity> stored = repository.findByFilename(photo.filename());
        if (stored.isEmpty()) {
            return false;
        }
        SearchedImageEntity entity = stored.get();
        applyLocation(entity, photo);
        storeMetadataInS3(repository.saveAndFlush(entity));
        return true;
    }

    @Transactional(readOnly = true)
    public List<PhotoMarkerDto> findAllWithLocation() {
        return repository.findByLocationIsNotNullOrderBySearchedAtDesc().stream()
                .map(entity -> new PhotoMarkerDto(
                        entity.getId(),
                        entity.getFilename(),
                        entity.getImageUrl(),
                        entity.getLatitude(),
                        entity.getLongitude(),
                        entity.getSource(),
                        entity.getLocationName(),
                        entity.getAiReasoning(),
                        entity.getExifMetadata() != null ? Map.copyOf(entity.getExifMetadata()) : Map.of(),
                        entity.getSearchedAt()))
                .toList();
    }

    private void applyLocation(SearchedImageEntity entity, PhotoLocationDto photo) {
        entity.setSource(photo.source());
        entity.setLocationName(photo.locationName());
        entity.setAiReasoning(photo.aiReasoning());
        entity.setCoordinates(photo.latitude(), photo.longitude());
    }

    /** Lägger EXIF-metadata och plats som JSON i S3 Garage (metadata/{filnamn}.json). */
    private void storeMetadataInS3(SearchedImageEntity entity) {
        Map<String, Object> document = new LinkedHashMap<>();
        document.put("id", entity.getId());
        document.put("filename", entity.getFilename());
        document.put("imageUrl", entity.getImageUrl());
        document.put("imageHash", entity.getImageHash());
        document.put("source", entity.getSource());
        document.put("locationName", entity.getLocationName());
        document.put("aiReasoning", entity.getAiReasoning());
        document.put("latitude", entity.getLatitude());
        document.put("longitude", entity.getLongitude());
        document.put("location", entity.getLocation());
        document.put("exifMetadata", entity.getExifMetadata());
        document.put("searchedAt", entity.getSearchedAt() != null ? entity.getSearchedAt().toString() : null);
        document.put("updatedAt", entity.getUpdatedAt() != null ? entity.getUpdatedAt().toString() : null);
        try {
            byte[] json = jsonMapper.writerWithDefaultPrettyPrinter().writeValueAsBytes(document);
            imageStorageService.storeMetadataJson(entity.getFilename(), json);
        } catch (IOException | RuntimeException exception) {
            logger.error("Could not store metadata JSON for {} in S3", entity.getFilename(), exception);
        }
    }
}
