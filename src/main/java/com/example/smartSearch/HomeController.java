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
                // Bilden finns redan – ladda bildinformation och plats från PostgreSQL
                SearchedImageEntity stored = existing.get();
                PhotoLocationDto storedLocation = mapLocationService.buildFromStored(
                        stored.getFilename(),
                        stored.getImageUrl(),
                        stored.getLatitude(),
                        stored.getLongitude(),
                        stored.getSource(),
                        stored.getLocationName(),
                        stored.getAiReasoning());
                session.setAttribute(MapLocationController.SESSION_PHOTO_KEY, storedLocation);
                session.setAttribute(MapLocationController.SESSION_METADATA_KEY,
                        stored.getExifMetadata() != null ? Map.copyOf(stored.getExifMetadata()) : Map.of());
                redirectAttributes.addFlashAttribute("alreadyExists",
                        "Bilden finns redan i databasen. Bildinformation och plats har hämtats från PostgreSQL.");
                return "redirect:/map";
            }

            Map<String, String> imageMetadata;
            try (var input = image.getInputStream()) {
                imageMetadata = exifMetadataReader.read(input);
            }
            String storedFilename = imageStorageService.store(image);

            PhotoLocationDto photoLocation = mapLocationService.buildFromMetadata(storedFilename, imageMetadata);
            try {
                // Spara bildinformation + plats (EXIF eller Gemini AI) i PostgreSQL/PostGIS och som JSON i S3 Garage
                searchedImageService.save(photoLocation, imageMetadata, imageHash);
            } catch (RuntimeException exception) {
                logger.error("Could not save searched image {} in the database", storedFilename, exception);
            }
            session.setAttribute(MapLocationController.SESSION_PHOTO_KEY, photoLocation);
            session.setAttribute(MapLocationController.SESSION_METADATA_KEY, imageMetadata);

            redirectAttributes.addFlashAttribute("uploadSuccess", "Bilden laddades upp.");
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
}
