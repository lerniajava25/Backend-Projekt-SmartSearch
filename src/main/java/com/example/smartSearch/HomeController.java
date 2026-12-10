package com.example.smartSearch;

import java.io.IOException;
import java.util.Map;

import com.example.smartSearch.controller.MapLocationController;
import com.example.smartSearch.dto.PhotoLocationDto;
import com.example.smartSearch.service.MapLocationService;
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

    public HomeController(
            ImageStorageService imageStorageService,
            ExifMetadataReader exifMetadataReader,
            MapLocationService mapLocationService) {
        this.imageStorageService = imageStorageService;
        this.exifMetadataReader = exifMetadataReader;
        this.mapLocationService = mapLocationService;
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
            Map<String, String> imageMetadata;
            try (var input = image.getInputStream()) {
                imageMetadata = exifMetadataReader.read(input);
            }
            String storedFilename = imageStorageService.store(image);

            PhotoLocationDto photoLocation = mapLocationService.buildFromMetadata(storedFilename, imageMetadata);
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
