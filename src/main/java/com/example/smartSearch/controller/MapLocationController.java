package com.example.smartSearch.controller;

import java.io.IOException;
import java.util.Map;

import com.example.smartSearch.ImageStorageService;
import com.example.smartSearch.dto.PhotoLocationDto;
import com.example.smartSearch.service.MapLocationService;
import jakarta.servlet.http.HttpSession;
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

    public static final String SESSION_PHOTO_KEY = "currentPhotoLocation";
    public static final String SESSION_METADATA_KEY = "currentPhotoMetadata";

    private final ImageStorageService imageStorageService;
    private final MapLocationService mapLocationService;

    public MapLocationController(
            ImageStorageService imageStorageService,
            MapLocationService mapLocationService) {
        this.imageStorageService = imageStorageService;
        this.mapLocationService = mapLocationService;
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

        PhotoLocationDto updated = mapLocationService.updateManualLocation(current, latitude, longitude);
        session.setAttribute(SESSION_PHOTO_KEY, updated);
        redirectAttributes.addFlashAttribute("uploadSuccess", "Bildens position på kartan har uppdaterats!");
        return "redirect:/map";
    }
}
