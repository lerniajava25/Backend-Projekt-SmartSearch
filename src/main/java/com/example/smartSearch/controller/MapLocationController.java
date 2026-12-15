package com.example.smartSearch.controller;

import java.io.IOException;
import java.util.List;
import java.util.Map;

import com.example.smartSearch.ImageStorageService;
import com.example.smartSearch.dto.PhotoLocationDto;
import com.example.smartSearch.dto.PhotoMarkerDto;
import com.example.smartSearch.entity.SearchedImageEntity;
import com.example.smartSearch.service.ExifGpsWriter;
import com.example.smartSearch.service.MapLocationService;
import com.example.smartSearch.service.SearchedImageService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import jakarta.servlet.http.HttpSession;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
@RequestMapping("/map")
public class MapLocationController {

    private static final Logger logger = LoggerFactory.getLogger(MapLocationController.class);

    public static final String SESSION_PHOTO_KEY = "currentPhotoLocation";
    public static final String SESSION_METADATA_KEY = "currentPhotoMetadata";

    private final ImageStorageService imageStorageService;
    private final MapLocationService mapLocationService;
    private final SearchedImageService searchedImageService;
    private final ExifGpsWriter exifGpsWriter;

    public MapLocationController(
            ImageStorageService imageStorageService,
            MapLocationService mapLocationService,
            SearchedImageService searchedImageService,
            ExifGpsWriter exifGpsWriter) {
        this.imageStorageService = imageStorageService;
        this.mapLocationService = mapLocationService;
        this.searchedImageService = searchedImageService;
        this.exifGpsWriter = exifGpsWriter;
    }

    @GetMapping
    public String showMap(HttpSession session, Model model, RedirectAttributes redirectAttributes) {
        PhotoLocationDto photo = (PhotoLocationDto) session.getAttribute(SESSION_PHOTO_KEY);
        if (photo == null) {
            redirectAttributes.addFlashAttribute("uploadError", "Ladda upp en bild först för att se den på kartan.");
            return "redirect:/";
        }

        Object metadata = session.getAttribute(SESSION_METADATA_KEY);
        model.addAttribute("photo", photo);
        model.addAttribute("imageMetadata", metadata instanceof Map<?, ?> ? metadata : Map.of());
        return "photo-map";
    }

    /** Karta med alla sökta bilder som har en plats sparad i databasen. */
    @GetMapping("/all")
    public String showAllPhotos() {
        return "all-photos-map";
    }

    @GetMapping("/api/photos")
    @ResponseBody
    public List<PhotoMarkerDto> getAllPhotos() {
        return searchedImageService.findAllWithLocation();
    }

    @GetMapping("/image/{filename}")
    @ResponseBody
    public ResponseEntity<byte[]> getImage(@PathVariable String filename) {
        try {
            byte[] imageBytes = imageStorageService.loadImageBytes(filename);
            MediaType mediaType = filename.endsWith(".png") ? MediaType.IMAGE_PNG : MediaType.IMAGE_JPEG;
            return ResponseEntity.ok()
                    .contentType(mediaType)
                    .body(imageBytes);
        } catch (IOException exception) {
            return ResponseEntity.notFound().build();
        }
    }

    /**
     * Laddar ner bilden med platsen som användaren har lagt till, inskriven som GPS i bildens EXIF-metadata.
     */
    @GetMapping("/download/{filename}")
    @ResponseBody
    public ResponseEntity<byte[]> downloadWithLocation(@PathVariable String filename, HttpSession session) {
        Double latitude = null;
        Double longitude = null;
        PhotoLocationDto current = (PhotoLocationDto) session.getAttribute(SESSION_PHOTO_KEY);
        if (current != null && current.filename().equals(filename) && current.hasCoordinates()) {
            latitude = current.latitude();
            longitude = current.longitude();
        } else {
            try {
                SearchedImageEntity stored = searchedImageService.findByFilename(filename).orElse(null);
                if (stored != null) {
                    latitude = stored.getLatitude();
                    longitude = stored.getLongitude();
                }
            } catch (RuntimeException exception) {
                logger.error("Could not load location for {} from the database", filename, exception);
            }
        }
        if (latitude == null || longitude == null) {
            return ResponseEntity.notFound().build();
        }

        try {
            byte[] original = imageStorageService.loadImageBytes(filename);
            String extension = filename.substring(filename.lastIndexOf('.') + 1);
            ExifGpsWriter.GeotaggedImage geotagged = exifGpsWriter.write(original, extension, latitude, longitude);
            String baseName = filename.substring(0, filename.lastIndexOf('.'));
            String downloadName = "smartsearch-" + baseName + "." + geotagged.extension();
            return ResponseEntity.ok()
                    .contentType(MediaType.parseMediaType(geotagged.contentType()))
                    .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + downloadName + "\"")
                    .body(geotagged.bytes());
        } catch (IOException | IllegalArgumentException exception) {
            logger.error("Could not create download with location for {}", filename, exception);
            return ResponseEntity.notFound().build();
        }
    }

    @PostMapping("/update")
    public String updateLocation(
            @RequestParam("latitude") double latitude,
            @RequestParam("longitude") double longitude,
            HttpSession session,
            RedirectAttributes redirectAttributes) {

        PhotoLocationDto current = (PhotoLocationDto) session.getAttribute(SESSION_PHOTO_KEY);
        if (current == null) {
            return "redirect:/";
        }

        // Validera innan något ändras: latitud måste ligga inom ±90. Longitud normaliseras till ±180,
        // eftersom ett klick på en "omlindad" världskarta i Leaflet kan ge t.ex. 190 (= -170).
        if (!Double.isFinite(latitude) || !Double.isFinite(longitude) || latitude < -90 || latitude > 90) {
            redirectAttributes.addFlashAttribute("locationError",
                    "Ogiltiga koordinater. Latituden måste vara mellan -90 och 90.");
            return "redirect:/map";
        }
        double normalizedLongitude = normalizeLongitude(longitude);

        PhotoLocationDto updated = mapLocationService.updateManualLocation(current, latitude, normalizedLongitude);
        boolean saved;
        try {
            saved = searchedImageService.updateLocation(updated);
            if (!saved) {
                logger.error("Could not update location for {}: the image is not in the database", updated.filename());
            }
        } catch (RuntimeException exception) {
            saved = false;
            logger.error("Could not update location for {} in the database", updated.filename(), exception);
        }
        session.setAttribute(SESSION_PHOTO_KEY, updated);
        if (saved) {
            redirectAttributes.addFlashAttribute("uploadSuccess", "Bildens position på kartan har uppdaterats!");
        } else {
            redirectAttributes.addFlashAttribute("uploadWarning",
                    "Positionen visas på kartan, men den kunde inte sparas i databasen.");
        }
        return "redirect:/map";
    }

    static double normalizeLongitude(double longitude) {
        if (longitude >= -180 && longitude <= 180) {
            return longitude;
        }
        double wrapped = ((longitude + 180) % 360 + 360) % 360 - 180;
        return wrapped == -180 && longitude > 0 ? 180 : wrapped;
    }
}
