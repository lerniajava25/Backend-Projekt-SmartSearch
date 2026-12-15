package com.example.smartSearch.repository;

import java.util.List;
import java.util.Optional;

import com.example.smartSearch.entity.SearchedImageEntity;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SearchedImageRepository extends JpaRepository<SearchedImageEntity, Long> {

    Optional<SearchedImageEntity> findByFilename(String filename);

    Optional<SearchedImageEntity> findByImageHash(String imageHash);

    /** Alla sökta bilder som har en plats (PostGIS-punkt), senaste först. */
    List<SearchedImageEntity> findByLocationIsNotNullOrderBySearchedAtDesc();
}
