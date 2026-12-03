package com.example.smartSearch;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.MockMultipartFile;

class ImageStorageServiceTests {
    @TempDir
    Path tempDirectory;

    @Test
    void storesValidImageWithGeneratedFilename() throws IOException {
        byte[] imageBytes = createPng();
        ImageStorageService service = new ImageStorageService(tempDirectory.toString());
        MockMultipartFile image = new MockMultipartFile("image", "my-photo.png", "image/png", imageBytes);

        String filename = service.store(image);

        assertTrue(filename.endsWith(".png"));
        assertArrayEquals(imageBytes, Files.readAllBytes(tempDirectory.resolve(filename)));
    }

    @Test
    void rejectsNonImageFiles() {
        ImageStorageService service = new ImageStorageService(tempDirectory.toString());
        MockMultipartFile image = new MockMultipartFile("image", "not-image.png", "image/png",
                "not an image".getBytes());

        assertThrows(IllegalArgumentException.class, () -> service.store(image));
    }

    private byte[] createPng() throws IOException {
        BufferedImage bufferedImage = new BufferedImage(1, 1, BufferedImage.TYPE_INT_RGB);
        try (ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            ImageIO.write(bufferedImage, "png", output);
            return output.toByteArray();
        }
    }
}
