package com.example.smartSearch;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockMultipartFile;

import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;

class ImageStorageServiceTests {
    @TempDir
    Path tempDirectory;

    private S3Client s3Client;

    @BeforeEach
    void setUp() {
        s3Client = mock(S3Client.class);
    }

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
    void storesValidImageInS3WhenConfigured() throws IOException {
        ImageStorageService service = new ImageStorageService(tempDirectory.toString(), s3Client, "a045f2");
        MockMultipartFile image = new MockMultipartFile("image", "my-photo.png", "image/png", createPng());

        String key = service.store(image);

        assertTrue(key.endsWith(".png"));
        ArgumentCaptor<PutObjectRequest> request = ArgumentCaptor.forClass(PutObjectRequest.class);
        verify(s3Client).putObject(request.capture(), any(RequestBody.class));
        assertEquals("a045f2", request.getValue().bucket());
        assertEquals("image/png", request.getValue().contentType());
        assertTrue(Files.notExists(tempDirectory.resolve(key)));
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
