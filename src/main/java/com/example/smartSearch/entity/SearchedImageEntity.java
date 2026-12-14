package com.example.smartSearch.entity;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.ColumnTransformer;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.UpdateTimestamp;
import org.hibernate.type.SqlTypes;

/**
 * En sökt/uppladdad bild med bildinformation och plats.
 * Platsen sparas både som latitud/longitud och som en PostGIS-geometri (Point, SRID 4326/WGS84).
 */
@Entity
@Table(name = "searched_images")
public class SearchedImageEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true)
    private String filename;

    @Column(name = "image_url", nullable = false)
    private String imageUrl;

    /** SHA-256 av bildens innehåll – används för att känna igen en bild som redan har sökts. */
    @Column(name = "image_hash", length = 64, unique = true)
    private String imageHash;

    /** EXIF, AI, MANUAL eller MISSING. */
    @Column(nullable = false, length = 20)
    private String source;

    @Column(name = "location_name", length = 500)
    private String locationName;

    @Column(name = "ai_reasoning", columnDefinition = "text")
    private String aiReasoning;

    private Double latitude;

    private Double longitude;

    /** PostGIS spatial data – lagras som geometry(Point, 4326), läses/skrivs som WKT ("POINT(lng lat)"). */
    @Column(name = "location", columnDefinition = "geometry(Point,4326)")
    @ColumnTransformer(read = "ST_AsText(location)", write = "ST_GeomFromText(?, 4326)")
    private String location;

    /** Bildens EXIF-metadata (kamera, datum, ISO, GPS m.m.). */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "exif_metadata", columnDefinition = "jsonb")
    private Map<String, String> exifMetadata = new LinkedHashMap<>();

    @CreationTimestamp
    @Column(name = "searched_at", nullable = false, updatable = false)
    private Instant searchedAt;

    @UpdateTimestamp
    @Column(name = "updated_at")
    private Instant updatedAt;

    protected SearchedImageEntity() {
    }

    public SearchedImageEntity(String filename, String imageUrl) {
        this.filename = filename;
        this.imageUrl = imageUrl;
    }

    public void setCoordinates(Double latitude, Double longitude) {
        this.latitude = latitude;
        this.longitude = longitude;
        this.location = (latitude != null && longitude != null)
                ? String.format(Locale.US, "POINT(%s %s)", longitude, latitude)
                : null;
    }

    public Long getId() {
        return id;
    }

    public String getFilename() {
        return filename;
    }

    public String getImageUrl() {
        return imageUrl;
    }

    public String getImageHash() {
        return imageHash;
    }

    public void setImageHash(String imageHash) {
        this.imageHash = imageHash;
    }

    public String getSource() {
        return source;
    }

    public void setSource(String source) {
        this.source = source;
    }

    public String getLocationName() {
        return locationName;
    }

    public void setLocationName(String locationName) {
        this.locationName = locationName;
    }

    public String getAiReasoning() {
        return aiReasoning;
    }

    public void setAiReasoning(String aiReasoning) {
        this.aiReasoning = aiReasoning;
    }

    public Double getLatitude() {
        return latitude;
    }

    public Double getLongitude() {
        return longitude;
    }

    public String getLocation() {
        return location;
    }

    public Map<String, String> getExifMetadata() {
        return exifMetadata;
    }

    public void setExifMetadata(Map<String, String> exifMetadata) {
        this.exifMetadata = new LinkedHashMap<>(exifMetadata);
    }

    public Instant getSearchedAt() {
        return searchedAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
