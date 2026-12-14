package com.example.smartSearch;

import java.io.IOException;
import java.util.Map;
import java.util.Optional;

import com.example.smartSearch.controller.MapLocationController;
import com.example.smartSearch.dto.PhotoLocationDto;
import com.example.smartSearch.entity.SearchedImageEntity;
import com.example.smartSearch.service.MapLocationService;
import com.example.smartSearch.service.SearchedImageService;
import jakarta.servlet.http.HttpSession;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
public class HomeController {
    private static final Logger logger = LoggerFactory.getLogger(HomeController.class);
    private final ImageStorageService imageStorageService;
    private final ExifMetadataReader exifMetadataReader;
    static final String DATABASE_WARNING =
            "Bilden visas, men den kunde inte sparas i databasen. Den finns därför inte bland alla sökta bilder.";

    private final MapLocationService mapLocationService;
    private final SearchedImageService searchedImageService;

    public HomeController(
            ImageStorageService imageStorageService,
            ExifMetadataReader exifMetadataReader,
            MapLocationService mapLocationService,
            SearchedImageService searchedImageService) {
        this.imageStorageService = imageStorageService;
        this.exifMetadataReader = exifMetadataReader;
        this.mapLocationService = mapLocationService;
        this.searchedImageService = searchedImageService;
    }

    @GetMapping("/")
    public String home() {
        return "index";
    }

    @PostMapping("/upload")
    public String upload(
            @RequestParam("image") MultipartFile image,
            HttpSession session,
            RedirectAttributes redirectAttributes) {
        try {
            // Kontrollera först om exakt samma bild redan har sökts (SHA-256 av bildens innehåll)
            String imageHash = SearchedImageService.hash(image.getBytes());
            Optional<SearchedImageEntity> existing = Optional.empty();
            try {
                existing = searchedImageService.findByImageHash(imageHash);
            } catch (RuntimeException exception) {
                logger.error("Could not check the database for an existing image", exception);
            }
            if (existing.isPresent()) {
                return loadExisting(existing.get(), imageHash, session, redirectAttributes);
            }

            Map<String, String> imageMetadata;
            try (var input = image.getInputStream()) {
                imageMetadata = exifMetadataReader.read(input);
            }
            String storedFilename = imageStorageService.store(image);

            PhotoLocationDto photoLocation = mapLocationService.buildFromMetadata(storedFilename, imageMetadata);
            boolean saved = false;
            try {
                // Spara bildinformation + plats (EXIF eller Gemini AI) i PostgreSQL/PostGIS och som JSON i S3 Garage
                searchedImageService.save(photoLocation, imageMetadata, imageHash);
                saved = true;
            } catch (DataIntegrityViolationException exception) {
                // Samma bild sparades samtidigt av en annan uppladdning – använd raden som redan finns
                logger.warn("Image {} was saved concurrently; loading the existing row", storedFilename);
                Optional<SearchedImageEntity> concurrent = Optional.empty();
                try {
                    concurrent = searchedImageService.findByImageHash(imageHash);
                } catch (RuntimeException lookupException) {
                    logger.error("Could not load the existing image after a failed insert", lookupException);
                }
                if (concurrent.isPresent()) {
                    return loadExisting(concurrent.get(), imageHash, session, redirectAttributes);
                }
                logger.error("Could not save searched image {} in the database", storedFilename, exception);
            } catch (RuntimeException exception) {
                logger.error("Could not save searched image {} in the database", storedFilename, exception);
            }
            session.setAttribute(MapLocationController.SESSION_PHOTO_KEY, photoLocation);
            session.setAttribute(MapLocationController.SESSION_METADATA_KEY, imageMetadata);

            if (saved) {
                redirectAttributes.addFlashAttribute("uploadSuccess", "Bilden laddades upp.");
            } else {
                redirectAttributes.addFlashAttribute("uploadWarning", DATABASE_WARNING);
            }
            return "redirect:/map";
        } catch (IllegalArgumentException exception) {
            redirectAttributes.addFlashAttribute("uploadError", exception.getMessage());
            return "redirect:/";
        } catch (IOException exception) {
            logger.error("Could not save uploaded image", exception);
            redirectAttributes.addFlashAttribute("uploadError", "Bilden kunde inte sparas. Försök igen.");
            return "redirect:/";
        }
    }

    /**
     * Laddar en bild som redan finns i PostgreSQL. Om den tidigare sökningen inte hittade någon plats
     * (t.ex. för att Gemini AI inte gick att nå just då) görs ett nytt försök istället för att återanvända felet.
     */
    private String loadExisting(
            SearchedImageEntity stored,
            String imageHash,
            HttpSession session,
            RedirectAttributes redirectAttributes) {
        Map<String, String> storedMetadata =
                stored.getExifMetadata() != null ? Map.copyOf(stored.getExifMetadata()) : Map.of();
        PhotoLocationDto location;
        boolean saved = true;
        if ("MISSING".equals(stored.getSource())) {
            location = mapLocationService.buildFromMetadata(stored.getFilename(), storedMetadata);
            try {
                searchedImageService.save(location, storedMetadata, imageHash);
            } catch (RuntimeException exception) {
                saved = false;
                logger.error("Could not update searched image {} in the database", stored.getFilename(), exception);
            }
        } else {
            location = mapLocationService.buildFromStored(
                    stored.getFilename(),
                    stored.getImageUrl(),
                    stored.getLatitude(),
                    stored.getLongitude(),
                    stored.getSource(),
                    stored.getLocationName(),
                    stored.getAiReasoning());
        }
        session.setAttribute(MapLocationController.SESSION_PHOTO_KEY, location);
        session.setAttribute(MapLocationController.SESSION_METADATA_KEY, storedMetadata);
        redirectAttributes.addFlashAttribute("alreadyExists",
                "Bilden finns redan i databasen. Bildinformation och plats har hämtats från PostgreSQL.");
        if (!saved) {
            redirectAttributes.addFlashAttribute("uploadWarning", DATABASE_WARNING);
        }
        return "redirect:/map";
    }
}
