package com.example.smartSearch;

import java.io.IOException;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
public class HomeController {
    private static final Logger logger = LoggerFactory.getLogger(HomeController.class);
    private final ImageStorageService imageStorageService;
    private final ExifMetadataReader exifMetadataReader;

    public HomeController(ImageStorageService imageStorageService, ExifMetadataReader exifMetadataReader) {
        this.imageStorageService = imageStorageService;
        this.exifMetadataReader = exifMetadataReader;
    }

    @GetMapping("/")
    public String home() {
        return "index";
    }

    @PostMapping("/upload")
    public String upload(@RequestParam("image") MultipartFile image, RedirectAttributes redirectAttributes) {
        try {
            Map<String, String> imageMetadata;
            try (var input = image.getInputStream()) {
                imageMetadata = exifMetadataReader.read(input);
            }
            imageStorageService.store(image);
            redirectAttributes.addFlashAttribute("imageMetadata", imageMetadata);
            redirectAttributes.addFlashAttribute("uploadSuccess", "Bilden laddades upp.");
        } catch (IllegalArgumentException exception) {
            redirectAttributes.addFlashAttribute("uploadError", exception.getMessage());
        } catch (IOException exception) {
            logger.error("Could not save uploaded image", exception);
            redirectAttributes.addFlashAttribute("uploadError", "Bilden kunde inte sparas. Försök igen.");
        }
        return "redirect:/";
    }
}
